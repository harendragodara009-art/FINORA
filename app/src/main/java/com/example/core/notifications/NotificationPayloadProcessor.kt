package com.example.core.notifications

import com.example.core.model.FinoraRoutes
import com.example.core.preferences.UserUiPreferences

data class IncomingNotificationPayload(
    val notificationId: String?,
    val categoryId: String?,
    val title: String?,
    val detailedBody: String?,
    val lockScreenSafeBody: String? = null,
    val deepLinkRoute: String? = null,
    val workspaceId: String? = null
)

sealed interface ProcessedNotificationResult {
    data class ReadyToDisplay(
        val notificationId: String,
        val category: NotificationCategory,
        val title: String,
        val inAppBody: String,
        val lockScreenBody: String,
        val safeDeepLinkRoute: String,
        val workspaceId: String?
    ) : ProcessedNotificationResult

    data class Suppressed(
        val reason: String,
        val category: NotificationCategory
    ) : ProcessedNotificationResult

    data class RejectedInvalidPayload(val reason: String) : ProcessedNotificationResult
}

/**
 * Deterministic Android-side FCM / Notification payload processor:
 * - Validates required fields and rejects malformed/empty payloads cleanly without crashing.
 * - Enforces user category preferences & quiet hours (Security alerts always bypass suppression).
 * - Redacts sensitive currency amounts on lock-screen previews when hideLockScreenAmounts is ON.
 * - Resolves and allowlists deep-link routes against FinoraRoutes to prevent route injection.
 * - Deduplicates repeated notification IDs cleanly.
 */
object NotificationPayloadProcessor {

    private val currencyAmountRegex = Regex(
        pattern = """(?i)(?:₹|Rs\.?\s*|\$|€|£|INR\s*|USD\s*|EUR\s*|GBP\s*|AED\s*)\s*[0-9]+(?:,[0-9]{2,3})*(?:\.[0-9]{1,2})?"""
    )

    private val staticAllowedRoutes: Set<String> = setOf(
        FinoraRoutes.PERSONAL_OVERVIEW,
        FinoraRoutes.PERSONAL_INCOME,
        FinoraRoutes.PERSONAL_EXPENSES,
        FinoraRoutes.PERSONAL_ACCOUNTS,
        FinoraRoutes.PERSONAL_TRANSACTIONS,
        FinoraRoutes.PERSONAL_RECURRING,
        FinoraRoutes.PERSONAL_BILLS,
        FinoraRoutes.PERSONAL_BUDGETS,
        FinoraRoutes.PERSONAL_SAVINGS,
        FinoraRoutes.PERSONAL_CALENDAR,
        FinoraRoutes.PERSONAL_DEBTS,
        FinoraRoutes.PERSONAL_REPORTS,
        FinoraRoutes.PERSONAL_NET_WORTH,
        FinoraRoutes.KHATA_OVERVIEW,
        FinoraRoutes.KHATA_PEOPLE,
        FinoraRoutes.KHATA_REMINDERS,
        FinoraRoutes.FAMILY_OVERVIEW,
        FinoraRoutes.FAMILY_SHARED_EXPENSES,
        FinoraRoutes.BUSINESS_OVERVIEW,
        FinoraRoutes.BUSINESS_INVOICES,
        FinoraRoutes.BUSINESS_OUTSTANDING,
        FinoraRoutes.NOTIFICATIONS,
        FinoraRoutes.SETTINGS_DEVICES,
        FinoraRoutes.SETTINGS_SECURITY,
        FinoraRoutes.SETTINGS_NOTIFICATIONS
    )

    private val dynamicRoutePatterns: List<Regex> = listOf(
        Regex("^personal/accounts/[a-zA-Z0-9_\\-]{1,128}$"),
        Regex("^personal/transactions/[a-zA-Z0-9_\\-]{1,128}$"),
        Regex("^personal/savings/[a-zA-Z0-9_\\-]{1,128}$"),
        Regex("^business/invoices/[a-zA-Z0-9_\\-]{1,128}$"),
        Regex("^khata/ledger/[a-zA-Z0-9_\\-]{1,128}$")
    )

    fun resolveSafeDeepLink(rawRoute: String?): String {
        val candidate = rawRoute?.trim().orEmpty()
        if (candidate.isEmpty()) return FinoraRoutes.NOTIFICATIONS
        if (candidate in staticAllowedRoutes) return candidate
        if (dynamicRoutePatterns.any { it.matches(candidate) }) return candidate
        return FinoraRoutes.NOTIFICATIONS
    }

    fun redactFinancialAmounts(text: String): String {
        if (text.isBlank()) return "Open FINORA to view details."
        val redacted = currencyAmountRegex.replace(text, "•••")
        return if (redacted == text) text else redacted
    }

    /**
     * Evaluates whether [currentMinutesOfDay] (0..1439) falls within a quiet-hours window such as "22:00 – 07:00".
     */
    fun isWithinQuietHours(window: String, currentMinutesOfDay: Int): Boolean {
        if (currentMinutesOfDay !in 0..1439) return false
        val parts = window.split("–", "-").map { it.trim() }
        if (parts.size != 2) return false
        val start = parseHhMm(parts[0]) ?: return false
        val end = parseHhMm(parts[1]) ?: return false
        if (start == end) return false
        return if (start < end) {
            currentMinutesOfDay in start until end
        } else {
            // Overnight range (e.g., 22:00 -> 07:00)
            currentMinutesOfDay >= start || currentMinutesOfDay < end
        }
    }

    fun process(
        payload: IncomingNotificationPayload,
        preferences: UserUiPreferences,
        currentMinutesOfDay: Int,
        seenNotificationIds: Set<String> = emptySet()
    ): ProcessedNotificationResult {
        val id = payload.notificationId?.trim().orEmpty()
        if (id.isEmpty() || id.length > 128) {
            return ProcessedNotificationResult.RejectedInvalidPayload("Missing or invalid notificationId.")
        }
        val title = payload.title?.trim().orEmpty()
        val detailed = payload.detailedBody?.trim().orEmpty()
        if (title.isEmpty() || detailed.isEmpty()) {
            return ProcessedNotificationResult.RejectedInvalidPayload("Notification title and body are required.")
        }
        val category = NotificationCategory.entries.firstOrNull { it.id == payload.categoryId?.trim() }
            ?: return ProcessedNotificationResult.RejectedInvalidPayload("Unsupported notification category '${payload.categoryId}'.")

        if (id in seenNotificationIds) {
            return ProcessedNotificationResult.Suppressed("DUPLICATE_NOTIFICATION_ID", category)
        }

        if (!category.isMandatorySecurity) {
            if (category.id in preferences.disabledNotificationIds) {
                return ProcessedNotificationResult.Suppressed("CATEGORY_DISABLED", category)
            }
            if (preferences.quietHoursEnabled && isWithinQuietHours(preferences.quietHoursWindow, currentMinutesOfDay)) {
                return ProcessedNotificationResult.Suppressed("QUIET_HOURS_ACTIVE", category)
            }
        }

        val lockScreenText = if (preferences.hideLockScreenAmounts) {
            payload.lockScreenSafeBody?.trim()?.takeIf { it.isNotEmpty() }
                ?: redactFinancialAmounts(detailed)
        } else {
            detailed
        }

        return ProcessedNotificationResult.ReadyToDisplay(
            notificationId = id,
            category = category,
            title = title.take(120),
            inAppBody = detailed.take(400),
            lockScreenBody = lockScreenText.take(240),
            safeDeepLinkRoute = resolveSafeDeepLink(payload.deepLinkRoute),
            workspaceId = payload.workspaceId?.trim()?.takeIf { it.isNotEmpty() }
        )
    }

    private fun parseHhMm(value: String): Int? {
        val match = Regex("^([01]\\d|2[0-3]):([0-5]\\d)$").matchEntire(value) ?: return null
        val h = match.groupValues[1].toInt()
        val m = match.groupValues[2].toInt()
        return h * 60 + m
    }
}
