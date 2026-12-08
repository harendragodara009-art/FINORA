package com.example.core.notifications

import com.example.core.firebase.TransactionDoc
import com.example.core.model.FinoraRoutes
import com.example.core.preferences.UserUiPreferences
import org.json.JSONArray
import org.json.JSONObject
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone

/**
 * Distinct smart activity reminder types governed by dedicated user preferences
 * and strict anti-spam cooldown rules.
 */
enum class SmartActivityReminderType(
    val id: String,
    val title: String,
    val description: String
) {
    FIRST_INCOME(
        id = "smart_first_income",
        title = "First Income Reminder",
        description = "Gentle onboarding nudge when no income has been recorded yet."
    ),
    FIRST_EXPENSE(
        id = "smart_first_expense",
        title = "First Expense Reminder",
        description = "Helpful nudge to record your first expense."
    ),
    INCOME_NO_EXPENSE(
        id = "smart_income_no_expense",
        title = "Log Expenses After Income",
        description = "Suggests recording expenses once income has been logged."
    ),
    DAILY_EXPENSE_CHECKIN(
        id = "smart_daily_expense",
        title = "Daily Expense Check-In",
        description = "Evening prompt if no expenses have been recorded today."
    ),
    GENERAL_INACTIVITY(
        id = "smart_general_inactivity",
        title = "General Activity Reminder",
        description = "Occasional reminder when no financial activity has been logged for 3+ days."
    )
}

/**
 * Persisted local delivery ledger for smart financial activity reminders.
 * Guarantees zero duplicate milestone nudges, daily caps, and sensible cooldowns
 * across app restarts and device reboots.
 */
data class SmartActivityReminderState(
    val lastSentEpochMs: Long = 0L,
    val sentOneTimeMilestones: Set<String> = emptySet(),
    val lastDailyExpenseDayKey: String = "",
    val lastInactivitySentEpochMs: Long = 0L,
    val sentCountForDay: Int = 0,
    val countDayKey: String = ""
) {
    fun encodeJson(): String = JSONObject().apply {
        put("lastSentEpochMs", lastSentEpochMs)
        put("sentOneTimeMilestones", JSONArray(sentOneTimeMilestones.toList()))
        put("lastDailyExpenseDayKey", lastDailyExpenseDayKey)
        put("lastInactivitySentEpochMs", lastInactivitySentEpochMs)
        put("sentCountForDay", sentCountForDay)
        put("countDayKey", countDayKey)
    }.toString()

    companion object {
        fun decodeJson(raw: String): SmartActivityReminderState {
            if (raw.isBlank()) return SmartActivityReminderState()
            return runCatching {
                val obj = JSONObject(raw)
                val arr = obj.optJSONArray("sentOneTimeMilestones")
                val milestones = buildSet {
                    if (arr != null) {
                        for (i in 0 until arr.length()) {
                            val v = arr.optString(i).trim()
                            if (v.isNotEmpty()) add(v)
                        }
                    }
                }
                SmartActivityReminderState(
                    lastSentEpochMs = obj.optLong("lastSentEpochMs", 0L),
                    sentOneTimeMilestones = milestones,
                    lastDailyExpenseDayKey = obj.optString("lastDailyExpenseDayKey", ""),
                    lastInactivitySentEpochMs = obj.optLong("lastInactivitySentEpochMs", 0L),
                    sentCountForDay = obj.optInt("sentCountForDay", 0),
                    countDayKey = obj.optString("countDayKey", "")
                )
            }.getOrDefault(SmartActivityReminderState())
        }
    }
}

/**
 * Context-aware, zero-spam financial activity reminder planner.
 *
 * Rules:
 * - Strictly inspects actual recorded [TransactionDoc] records (never invents activity).
 * - Never includes sensitive balances, amounts, or account details in notification text.
 * - Schedules at most ONE smart activity reminder at a time (highest-relevance action).
 * - Enforces global cooldown (18h minimum gap), daily cap (max 1 smart reminder per local day),
 *   one-time milestone deduplication, and 72h inactivity threshold/cooldown.
 * - Respects notification permission, per-type user preferences, local timezone, and quiet hours.
 * - Immediately drops/cancels reminders once the corresponding income or expense is recorded.
 */
object SmartFinancialActivityReminderEngine {

    const val SMART_CHANNEL_CATEGORY_ID = "finora_smart_activity"
    const val MIN_GLOBAL_COOLDOWN_MS = 18L * 3_600_000L          // 18 hours between any two smart nudges
    const val INACTIVITY_THRESHOLD_MS = 72L * 3_600_000L         // 3 days without recorded activity
    const val INACTIVITY_COOLDOWN_MS = 72L * 3_600_000L          // At most once every 3 days
    const val FIRST_ACTION_DELAY_MS = 4L * 3_600_000L            // Gentle 4-hour post-setup delay
    const val DAILY_EXPENSE_CHECKIN_HOUR = 20                    // 8:00 PM local time
    const val DAILY_EXPENSE_CHECKIN_MINUTE = 0
    const val GENERAL_NUDGE_HOUR = 10                            // 10:00 AM local time

    fun localDayKey(epochMs: Long, tz: TimeZone): String {
        val cal = Calendar.getInstance(tz).apply { timeInMillis = epochMs }
        return String.format(
            Locale.US,
            "%04d-%02d-%02d",
            cal.get(Calendar.YEAR),
            cal.get(Calendar.MONTH) + 1,
            cal.get(Calendar.DAY_OF_MONTH)
        )
    }

    /**
     * Advances [candidateEpochMs] past the configured quiet-hours window in [tz] if quiet hours
     * are enabled and the candidate falls within that window.
     */
    fun shiftOutOfQuietHours(
        candidateEpochMs: Long,
        prefs: UserUiPreferences,
        tz: TimeZone
    ): Long {
        if (!prefs.quietHoursEnabled) return candidateEpochMs
        val cal = Calendar.getInstance(tz).apply { timeInMillis = candidateEpochMs }
        val minutesOfDay = cal.get(Calendar.HOUR_OF_DAY) * 60 + cal.get(Calendar.MINUTE)
        if (!NotificationPayloadProcessor.isWithinQuietHours(prefs.quietHoursWindow, minutesOfDay)) {
            return candidateEpochMs
        }

        val parts = prefs.quietHoursWindow.split("–", "-").map { it.trim() }
        if (parts.size != 2) return candidateEpochMs
        val endMinutes = parseHhMm(parts[1]) ?: return candidateEpochMs
        val endHour = endMinutes / 60
        val endMin = endMinutes % 60

        val shifted = Calendar.getInstance(tz).apply {
            timeInMillis = candidateEpochMs
            set(Calendar.HOUR_OF_DAY, endHour)
            set(Calendar.MINUTE, endMin)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
            add(Calendar.MINUTE, 5) // 5-minute buffer after quiet hours end
            if (timeInMillis <= candidateEpochMs) {
                add(Calendar.DAY_OF_YEAR, 1)
            }
        }
        return shifted.timeInMillis
    }

    /**
     * Evaluates actual financial activity and returns at most ONE smart activity [ScheduledReminderSpec],
     * or empty if notifications are disabled, permission is denied, cooldown is active, or the user
     * is already up to date.
     */
    fun buildNextSmartReminder(
        workspaceId: String,
        transactions: List<TransactionDoc>,
        prefs: UserUiPreferences,
        state: SmartActivityReminderState,
        hasNotificationPermission: Boolean,
        nowEpochMs: Long = System.currentTimeMillis()
    ): ScheduledReminderSpec? {
        if (workspaceId.isBlank() || !hasNotificationPermission) return null
        if (
            !prefs.incomeRemindersEnabled &&
            !prefs.expenseRemindersEnabled &&
            !prefs.dailyExpenseReminderEnabled &&
            !prefs.generalActivityRemindersEnabled
        ) {
            return null
        }

        val tz = TimeZone.getTimeZone(prefs.resolvedTimeZoneId())
        val todayKey = localDayKey(nowEpochMs, tz)

        val incomeTxs = transactions.filter { it.kind.equals("INCOME", ignoreCase = true) }
        val expenseTxs = transactions.filter { it.kind.equals("EXPENSE", ignoreCase = true) }
        val hasAnyIncome = incomeTxs.isNotEmpty()
        val hasAnyExpense = expenseTxs.isNotEmpty()
        val hasExpenseToday = expenseTxs.any { tx ->
            tx.dateEpochMs > 0L && localDayKey(tx.dateEpochMs, tz) == todayKey
        }
        val latestActivityMs = transactions.maxOfOrNull { it.dateEpochMs.coerceAtLeast(0L) } ?: 0L

        // Earliest allowed trigger respecting both 18h global cooldown and max-1-per-day cap
        var earliestAllowedMs = nowEpochMs + 60_000L
        if (state.lastSentEpochMs > 0L) {
            earliestAllowedMs = maxOf(earliestAllowedMs, state.lastSentEpochMs + MIN_GLOBAL_COOLDOWN_MS)
        }
        if (state.countDayKey == todayKey && state.sentCountForDay >= 1) {
            val tomorrowMorning = Calendar.getInstance(tz).apply {
                timeInMillis = nowEpochMs
                add(Calendar.DAY_OF_YEAR, 1)
                set(Calendar.HOUR_OF_DAY, GENERAL_NUDGE_HOUR)
                set(Calendar.MINUTE, 0)
                set(Calendar.SECOND, 0)
                set(Calendar.MILLISECOND, 0)
            }.timeInMillis
            earliestAllowedMs = maxOf(earliestAllowedMs, tomorrowMorning)
        }

        // Case 1: New user — no income AND no expenses yet
        if (!hasAnyIncome && !hasAnyExpense) {
            if (prefs.incomeRemindersEnabled && SmartActivityReminderType.FIRST_INCOME.id !in state.sentOneTimeMilestones) {
                val trigger = shiftOutOfQuietHours(
                    maxOf(nowEpochMs + FIRST_ACTION_DELAY_MS, earliestAllowedMs),
                    prefs,
                    tz
                )
                return ScheduledReminderSpec(
                    id = "smart_${SmartActivityReminderType.FIRST_INCOME.id}_$workspaceId",
                    categoryId = SMART_CHANNEL_CATEGORY_ID,
                    title = "Welcome to FINORA",
                    detailedBody = "Add your first income entry to get started and organize your finances.",
                    lockScreenSafeBody = "Add your first income entry on FINORA to get started.",
                    triggerEpochMs = trigger,
                    deepLinkRoute = FinoraRoutes.PERSONAL_INCOME,
                    workspaceId = workspaceId
                )
            }
            if (prefs.expenseRemindersEnabled && SmartActivityReminderType.FIRST_EXPENSE.id !in state.sentOneTimeMilestones) {
                val trigger = shiftOutOfQuietHours(
                    maxOf(nowEpochMs + FIRST_ACTION_DELAY_MS, earliestAllowedMs),
                    prefs,
                    tz
                )
                return ScheduledReminderSpec(
                    id = "smart_${SmartActivityReminderType.FIRST_EXPENSE.id}_$workspaceId",
                    categoryId = SMART_CHANNEL_CATEGORY_ID,
                    title = "Track Your First Expense",
                    detailedBody = "Record your first expense to keep your finances clear and organized.",
                    lockScreenSafeBody = "Record your first expense on FINORA.",
                    triggerEpochMs = trigger,
                    deepLinkRoute = FinoraRoutes.PERSONAL_EXPENSES,
                    workspaceId = workspaceId
                )
            }
            return null
        }

        // Case 2: Recorded income, but still zero expenses
        if (hasAnyIncome && !hasAnyExpense) {
            if (prefs.expenseRemindersEnabled && SmartActivityReminderType.INCOME_NO_EXPENSE.id !in state.sentOneTimeMilestones) {
                val eveningSlot = nextLocalTimeSlot(nowEpochMs, tz, DAILY_EXPENSE_CHECKIN_HOUR, DAILY_EXPENSE_CHECKIN_MINUTE)
                val trigger = shiftOutOfQuietHours(maxOf(eveningSlot, earliestAllowedMs), prefs, tz)
                return ScheduledReminderSpec(
                    id = "smart_${SmartActivityReminderType.INCOME_NO_EXPENSE.id}_$workspaceId",
                    categoryId = SMART_CHANNEL_CATEGORY_ID,
                    title = "Add Today's Expenses",
                    detailedBody = "You have started tracking income. Record your expenses to stay on top of your budget.",
                    lockScreenSafeBody = "Record today's expenses to keep your finances organized.",
                    triggerEpochMs = trigger,
                    deepLinkRoute = FinoraRoutes.PERSONAL_EXPENSES,
                    workspaceId = workspaceId
                )
            }
        }

        // Case 3: User has expenses but no income yet
        if (!hasAnyIncome && hasAnyExpense) {
            if (prefs.incomeRemindersEnabled && SmartActivityReminderType.FIRST_INCOME.id !in state.sentOneTimeMilestones) {
                val morningSlot = nextLocalTimeSlot(nowEpochMs, tz, GENERAL_NUDGE_HOUR, 0)
                val trigger = shiftOutOfQuietHours(maxOf(morningSlot, earliestAllowedMs), prefs, tz)
                return ScheduledReminderSpec(
                    id = "smart_${SmartActivityReminderType.FIRST_INCOME.id}_$workspaceId",
                    categoryId = SMART_CHANNEL_CATEGORY_ID,
                    title = "Record Your Income",
                    detailedBody = "Add your income entries to see your complete cashflow in FINORA.",
                    lockScreenSafeBody = "Add your income entries to see your cashflow in FINORA.",
                    triggerEpochMs = trigger,
                    deepLinkRoute = FinoraRoutes.PERSONAL_INCOME,
                    workspaceId = workspaceId
                )
            }
        }

        // Case 4: Extended inactivity (>= 3 days with no recorded financial activity)
        if (
            prefs.generalActivityRemindersEnabled &&
            latestActivityMs > 0L &&
            (nowEpochMs - latestActivityMs) >= INACTIVITY_THRESHOLD_MS &&
            (state.lastInactivitySentEpochMs == 0L || (nowEpochMs - state.lastInactivitySentEpochMs) >= INACTIVITY_COOLDOWN_MS)
        ) {
            val slot = nextLocalTimeSlot(nowEpochMs, tz, GENERAL_NUDGE_HOUR, 0)
            val trigger = shiftOutOfQuietHours(maxOf(slot, earliestAllowedMs), prefs, tz)
            val triggerDayKey = localDayKey(trigger, tz)
            return ScheduledReminderSpec(
                id = "smart_${SmartActivityReminderType.GENERAL_INACTIVITY.id}_${workspaceId}_$triggerDayKey",
                categoryId = SMART_CHANNEL_CATEGORY_ID,
                title = "Keep Your Finances Organized",
                detailedBody = "Your financial records are waiting for an update. Add your recent transactions.",
                lockScreenSafeBody = "Your financial records are waiting for an update.",
                triggerEpochMs = trigger,
                deepLinkRoute = FinoraRoutes.PERSONAL_OVERVIEW,
                workspaceId = workspaceId
            )
        }

        // Case 5: Daily evening expense check-in when today's expenses haven't been logged yet
        if (prefs.dailyExpenseReminderEnabled) {
            val baseEveningSlot = if (hasExpenseToday || state.lastDailyExpenseDayKey == todayKey) {
                // Already logged today's expense (or already reminded today) -> cancel today & schedule tomorrow evening only
                tomorrowLocalTimeSlot(nowEpochMs, tz, DAILY_EXPENSE_CHECKIN_HOUR, DAILY_EXPENSE_CHECKIN_MINUTE)
            } else {
                nextLocalTimeSlot(nowEpochMs, tz, DAILY_EXPENSE_CHECKIN_HOUR, DAILY_EXPENSE_CHECKIN_MINUTE)
            }
            val trigger = shiftOutOfQuietHours(maxOf(baseEveningSlot, earliestAllowedMs), prefs, tz)
            val triggerDayKey = localDayKey(trigger, tz)
            return ScheduledReminderSpec(
                id = "smart_${SmartActivityReminderType.DAILY_EXPENSE_CHECKIN.id}_${workspaceId}_$triggerDayKey",
                categoryId = SMART_CHANNEL_CATEGORY_ID,
                title = "Daily Expense Reminder",
                detailedBody = "Have you recorded today's expenses? Add today's transactions to stay organized.",
                lockScreenSafeBody = "Have you recorded today's expenses?",
                triggerEpochMs = trigger,
                deepLinkRoute = FinoraRoutes.PERSONAL_EXPENSES,
                workspaceId = workspaceId
            )
        }

        return null
    }

    /**
     * Checks whether a smart reminder alarm is still allowed to fire at [nowEpochMs]
     * (enforcing user toggles, quiet hours, global cooldown, and daily cap).
     */
    fun canDispatchSmartReminderNow(
        spec: ScheduledReminderSpec,
        prefs: UserUiPreferences,
        state: SmartActivityReminderState,
        nowEpochMs: Long = System.currentTimeMillis()
    ): Pair<Boolean, String> {
        val type = resolveTypeFromSpecId(spec.id)
        val typeEnabled = when (type) {
            SmartActivityReminderType.FIRST_INCOME -> prefs.incomeRemindersEnabled
            SmartActivityReminderType.FIRST_EXPENSE,
            SmartActivityReminderType.INCOME_NO_EXPENSE -> prefs.expenseRemindersEnabled
            SmartActivityReminderType.DAILY_EXPENSE_CHECKIN -> prefs.dailyExpenseReminderEnabled
            SmartActivityReminderType.GENERAL_INACTIVITY -> prefs.generalActivityRemindersEnabled
            null -> prefs.generalActivityRemindersEnabled
        }
        if (!typeEnabled) return false to "SMART_CATEGORY_DISABLED"

        val tz = TimeZone.getTimeZone(prefs.resolvedTimeZoneId())
        val cal = Calendar.getInstance(tz).apply { timeInMillis = nowEpochMs }
        val minutesOfDay = cal.get(Calendar.HOUR_OF_DAY) * 60 + cal.get(Calendar.MINUTE)
        if (prefs.quietHoursEnabled && NotificationPayloadProcessor.isWithinQuietHours(prefs.quietHoursWindow, minutesOfDay)) {
            return false to "QUIET_HOURS_ACTIVE"
        }

        val todayKey = localDayKey(nowEpochMs, tz)
        if (state.countDayKey == todayKey && state.sentCountForDay >= 1) {
            return false to "DAILY_CAP_REACHED"
        }
        if (state.lastSentEpochMs > 0L && (nowEpochMs - state.lastSentEpochMs) < MIN_GLOBAL_COOLDOWN_MS) {
            return false to "COOLDOWN_ACTIVE"
        }
        if (type != null && isOneTimeMilestone(type) && type.id in state.sentOneTimeMilestones) {
            return false to "MILESTONE_ALREADY_SENT"
        }
        if (type == SmartActivityReminderType.DAILY_EXPENSE_CHECKIN && state.lastDailyExpenseDayKey == todayKey) {
            return false to "DAILY_EXPENSE_ALREADY_SENT"
        }
        if (
            type == SmartActivityReminderType.GENERAL_INACTIVITY &&
            state.lastInactivitySentEpochMs > 0L &&
            (nowEpochMs - state.lastInactivitySentEpochMs) < INACTIVITY_COOLDOWN_MS
        ) {
            return false to "INACTIVITY_COOLDOWN_ACTIVE"
        }
        return true to "ALLOWED"
    }

    /**
     * Records a delivered smart reminder into [SmartActivityReminderState] to enforce cooldowns
     * and one-time milestone deduplication.
     */
    fun recordDelivered(
        state: SmartActivityReminderState,
        specId: String,
        tz: TimeZone,
        nowEpochMs: Long = System.currentTimeMillis()
    ): SmartActivityReminderState {
        val todayKey = localDayKey(nowEpochMs, tz)
        val type = resolveTypeFromSpecId(specId)
        val nextMilestones = state.sentOneTimeMilestones.toMutableSet().apply {
            if (type != null && isOneTimeMilestone(type)) add(type.id)
        }
        val nextDayCount = if (state.countDayKey == todayKey) state.sentCountForDay + 1 else 1
        return state.copy(
            lastSentEpochMs = nowEpochMs,
            sentOneTimeMilestones = nextMilestones,
            lastDailyExpenseDayKey = if (type == SmartActivityReminderType.DAILY_EXPENSE_CHECKIN) todayKey else state.lastDailyExpenseDayKey,
            lastInactivitySentEpochMs = if (type == SmartActivityReminderType.GENERAL_INACTIVITY) nowEpochMs else state.lastInactivitySentEpochMs,
            sentCountForDay = nextDayCount,
            countDayKey = todayKey
        )
    }

    fun isSmartReminderSpec(spec: ScheduledReminderSpec): Boolean =
        spec.categoryId == SMART_CHANNEL_CATEGORY_ID || spec.id.startsWith("smart_")

    fun resolveTypeFromSpecId(specId: String): SmartActivityReminderType? =
        SmartActivityReminderType.entries.firstOrNull { specId.contains(it.id) }

    private fun isOneTimeMilestone(type: SmartActivityReminderType): Boolean =
        type == SmartActivityReminderType.FIRST_INCOME ||
            type == SmartActivityReminderType.FIRST_EXPENSE ||
            type == SmartActivityReminderType.INCOME_NO_EXPENSE

    private fun nextLocalTimeSlot(nowEpochMs: Long, tz: TimeZone, hour: Int, minute: Int): Long {
        val cal = Calendar.getInstance(tz).apply {
            timeInMillis = nowEpochMs
            set(Calendar.HOUR_OF_DAY, hour)
            set(Calendar.MINUTE, minute)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
            if (timeInMillis <= nowEpochMs + 60_000L) {
                add(Calendar.DAY_OF_YEAR, 1)
            }
        }
        return cal.timeInMillis
    }

    private fun tomorrowLocalTimeSlot(nowEpochMs: Long, tz: TimeZone, hour: Int, minute: Int): Long {
        val cal = Calendar.getInstance(tz).apply {
            timeInMillis = nowEpochMs
            add(Calendar.DAY_OF_YEAR, 1)
            set(Calendar.HOUR_OF_DAY, hour)
            set(Calendar.MINUTE, minute)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        return cal.timeInMillis
    }

    private fun parseHhMm(value: String): Int? {
        val match = Regex("^([01]\\d|2[0-3]):([0-5]\\d)$").matchEntire(value) ?: return null
        return match.groupValues[1].toInt() * 60 + match.groupValues[2].toInt()
    }
}
