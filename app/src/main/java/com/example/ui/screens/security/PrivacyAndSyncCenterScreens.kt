package com.example.ui.screens.security

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import com.example.ui.icons.CloudDone
import com.example.ui.icons.CloudOff
import com.example.ui.icons.CloudSync
import com.example.ui.icons.ContactPhone
import com.example.ui.icons.DeleteForever
import com.example.ui.icons.Devices
import com.example.ui.icons.Download
import com.example.ui.icons.Fingerprint
import com.example.ui.icons.Key
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Notifications
import com.example.ui.icons.PictureAsPdf
import androidx.compose.material.icons.rounded.Refresh
import com.example.ui.icons.Shield
import com.example.ui.icons.SyncProblem
import com.example.ui.icons.Timer
import com.example.ui.icons.VisibilityOff
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.core.ads.FinoraAdManager
import com.example.core.backend.DeviceSessionAccessState
import com.example.core.contacts.DeviceContactParser
import com.example.core.feedback.FinoraFeedbackEvent
import com.example.core.feedback.LocalFinoraFeedback
import com.example.core.firebase.DeviceSessionDoc
import com.example.core.firebase.WorkspaceDoc
import com.example.core.model.FinoraRoutes
import com.example.core.preferences.UserUiPreferences
import com.example.core.sync.SyncMutationRecord
import com.example.core.sync.SyncMutationStatus
import com.example.ui.components.AurevaButton
import com.example.ui.components.AurevaButtonSize
import com.example.ui.components.AurevaButtonVariant
import com.example.ui.components.EditorialDestructiveConfirmDialog
import com.example.ui.components.EditorialEmptyState
import com.example.ui.components.EditorialLedgerSection
import com.example.ui.components.EditorialListRow
import com.example.ui.components.EditorialPageHeader
import com.example.ui.components.EditorialSectionHeader
import com.example.ui.components.NoticeBanner
import com.example.ui.components.StatusPill
import com.example.ui.components.StatusPillTone
import com.example.ui.tokens.AurevaPalette
import com.example.ui.tokens.AurevaSpacing
import com.example.ui.tokens.LocalAurevaColors
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

enum class SyncOverallState(val label: String, val tone: StatusPillTone) {
    SYNCED("Synced", StatusPillTone.EMERALD),
    SYNCING("Syncing Changes", StatusPillTone.GOLD),
    PENDING_LOCAL("Pending Local Changes", StatusPillTone.GOLD),
    NEEDS_ATTENTION("Retry Required", StatusPillTone.DESTRUCTIVE),
    OFFLINE("Offline — Local Queue Protected", StatusPillTone.GOLD)
}

data class WorkspaceSyncRowSummary(
    val workspaceId: String,
    val workspaceName: String,
    val workspaceType: String,
    val pendingCount: Int,
    val failedCount: Int,
    val conflictCount: Int
) {
    val statusLabel: String
        get() = when {
            conflictCount > 0 -> "$conflictCount conflict(s) to review"
            failedCount > 0 -> "$failedCount pending retry"
            pendingCount > 0 -> "$pendingCount awaiting cloud sync"
            else -> "Up to date"
        }
}

/**
 * Pure, testable Sync Health summary evaluator.
 * Invariant: NEVER reports [SyncOverallState.SYNCED] when any pending, in-flight,
 * failed, or conflicted local mutation exists.
 */
data class SyncHealthSummary(
    val overallState: SyncOverallState,
    val isOnline: Boolean,
    val pendingCount: Int,
    val inFlightCount: Int,
    val failedCount: Int,
    val conflictCount: Int,
    val lastSuccessfulSyncEpochMs: Long,
    val workspaceBreakdown: List<WorkspaceSyncRowSummary>
) {
    val totalUnsynced: Int get() = pendingCount + inFlightCount + failedCount + conflictCount

    companion object {
        fun compute(
            isOnline: Boolean,
            mutations: List<SyncMutationRecord>,
            lastSuccessfulSyncEpochMs: Long,
            workspaces: List<WorkspaceDoc>
        ): SyncHealthSummary {
            val pending = mutations.count { it.status == SyncMutationStatus.PENDING }
            val inFlight = mutations.count { it.status == SyncMutationStatus.IN_FLIGHT }
            val failed = mutations.count { it.status == SyncMutationStatus.FAILED_RETRYABLE }
            val conflict = mutations.count { it.status == SyncMutationStatus.CONFLICT_DETECTED }

            val state = when {
                !isOnline -> SyncOverallState.OFFLINE
                failed > 0 || conflict > 0 -> SyncOverallState.NEEDS_ATTENTION
                inFlight > 0 -> SyncOverallState.SYNCING
                pending > 0 -> SyncOverallState.PENDING_LOCAL
                else -> SyncOverallState.SYNCED
            }

            val breakdown = workspaces.map { ws ->
                val wsRecs = mutations.filter { it.workspaceId == ws.id }
                WorkspaceSyncRowSummary(
                    workspaceId = ws.id,
                    workspaceName = ws.name,
                    workspaceType = ws.type,
                    pendingCount = wsRecs.count {
                        it.status == SyncMutationStatus.PENDING || it.status == SyncMutationStatus.IN_FLIGHT
                    },
                    failedCount = wsRecs.count { it.status == SyncMutationStatus.FAILED_RETRYABLE },
                    conflictCount = wsRecs.count { it.status == SyncMutationStatus.CONFLICT_DETECTED }
                )
            }

            return SyncHealthSummary(
                overallState = state,
                isOnline = isOnline,
                pendingCount = pending,
                inFlightCount = inFlight,
                failedCount = failed,
                conflictCount = conflict,
                lastSuccessfulSyncEpochMs = lastSuccessfulSyncEpochMs,
                workspaceBreakdown = breakdown
            )
        }
    }
}

fun isDeviceNetworkOnline(context: Context): Boolean {
    return runCatching {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            ?: return@runCatching true
        val network = cm.activeNetwork ?: return@runCatching false
        val caps = cm.getNetworkCapabilities(network) ?: return@runCatching false
        caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
    }.getOrDefault(true)
}

fun hasLiveContactsPermission(context: Context): Boolean =
    ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CONTACTS) == PackageManager.PERMISSION_GRANTED

fun hasLiveNotificationsPermission(context: Context): Boolean {
    return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
    } else {
        runCatching { NotificationManagerCompat.from(context).areNotificationsEnabled() }.getOrDefault(true)
    }
}

private fun formatEpochTimestamp(epochMs: Long): String {
    if (epochMs <= 0L) return "Not synced yet"
    return SimpleDateFormat("dd MMM yyyy, hh:mm a", Locale.getDefault()).format(Date(epochMs))
}

/**
 * Complete Privacy & Security Center inside Settings.
 * Live real-time dashboard covering App Lock, PIN, Auto-lock, Balance masking, Notification privacy,
 * live Android runtime permissions, Active device count, Cloud Sync state, Ad privacy,
 * Permission rationale/management, and honest 7-category Data Transparency.
 */
@Composable
fun PrivacySecurityCenterScreen(
    preferences: UserUiPreferences,
    hasActivePin: Boolean,
    signedInEmail: String?,
    devices: List<DeviceSessionDoc>,
    syncSummary: SyncHealthSummary,
    onToggleHideDashboardBalance: (Boolean) -> Unit,
    onToggleHideKhataBalance: (Boolean) -> Unit,
    onToggleHideLockScreenAmounts: (Boolean) -> Unit,
    onNavigate: (String) -> Unit,
    onBack: () -> Unit
) {
    val extended = LocalAurevaColors.current
    val context = LocalContext.current
    val feedback = LocalFinoraFeedback.current
    val adConsentState by FinoraAdManager.state.collectAsStateWithLifecycle()

    var contactsGranted by remember { mutableStateOf(hasLiveContactsPermission(context)) }
    var notificationsGranted by remember { mutableStateOf(hasLiveNotificationsPermission(context)) }
    var showContactsRationale by remember { mutableStateOf(false) }
    var showNotificationsRationale by remember { mutableStateOf(false) }

    val contactsLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted -> contactsGranted = granted }

    val notifLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted -> notificationsGranted = granted }

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                contactsGranted = hasLiveContactsPermission(context)
                notificationsGranted = hasLiveNotificationsPermission(context)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val activeDeviceCount = devices.count { it.sessionStatus == "ACTIVE" }
    val appLockSummary = when {
        preferences.biometricLockEnabled && hasActivePin -> "Biometrics + PIN Active"
        preferences.biometricLockEnabled -> "Biometrics Active"
        hasActivePin -> "FINORA PIN Active"
        else -> "Not Configured"
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .testTag("privacy_security_center_screen"),
        contentPadding = PaddingValues(AurevaSpacing.md),
        verticalArrangement = Arrangement.spacedBy(AurevaSpacing.md)
    ) {
        item {
            EditorialPageHeader(
                eyebrow = "PRIVACY & SECURITY CENTER",
                title = "Privacy & Security",
                subtitle = "Real-time protection status, permissions & transparent data controls",
                onBack = onBack
            )
        }

        // 1. Live Security & Privacy Dashboard (all 10 required controls)
        item {
            EditorialSectionHeader(eyebrow = "LIVE STATUS", title = "Protection Dashboard")
            EditorialLedgerSection {
                EditorialListRow(
                    title = "Biometric Lock",
                    subtitle = if (preferences.biometricLockEnabled) "Android BiometricPrompt enabled" else "Tap to configure fingerprint or face unlock",
                    leadingIcon = Icons.Rounded.Fingerprint,
                    leadingTint = extended.brandEmerald,
                    trailingPrimary = if (preferences.biometricLockEnabled) "On" else "Off",
                    trailingColor = if (preferences.biometricLockEnabled) extended.positive else extended.textMuted,
                    showChevron = true,
                    testTag = "privacy_center_biometric_row",
                    onClick = { onNavigate(FinoraRoutes.SETTINGS_APP_LOCK) }
                )
                EditorialListRow(
                    title = "App PIN Lock",
                    subtitle = if (hasActivePin) "Keystore-encrypted PIN active ($appLockSummary)" else "Set an optional 4–6 digit FINORA PIN",
                    leadingIcon = Icons.Rounded.Key,
                    leadingTint = AurevaPalette.AccentBlue,
                    trailingPrimary = if (hasActivePin) "Set" else "Off",
                    trailingColor = if (hasActivePin) extended.positive else extended.textMuted,
                    showChevron = true,
                    testTag = "privacy_center_pin_row",
                    onClick = { onNavigate(FinoraRoutes.SETTINGS_APP_LOCK) }
                )
                EditorialListRow(
                    title = "Auto-Lock Timeout",
                    subtitle = "Background re-lock & recent-apps screen shield",
                    leadingIcon = Icons.Rounded.Timer,
                    leadingTint = AurevaPalette.AccentPurple,
                    trailingPrimary = preferences.autoLockTimeout.label,
                    showChevron = true,
                    testTag = "privacy_center_autolock_row",
                    onClick = { onNavigate(FinoraRoutes.SETTINGS_APP_LOCK) }
                )
                EditorialListRow(
                    title = "Notification Privacy",
                    subtitle = if (preferences.hideLockScreenAmounts) "Amounts masked on lock screen" else "Amounts may appear in reminders",
                    leadingIcon = Icons.Rounded.Notifications,
                    leadingTint = AurevaPalette.AccentRose,
                    trailingPrimary = if (preferences.hideLockScreenAmounts) "Masked" else "Visible",
                    showChevron = true,
                    testTag = "privacy_center_notif_privacy_row",
                    onClick = { onNavigate(FinoraRoutes.SETTINGS_NOTIFICATIONS) }
                )
                EditorialListRow(
                    title = "Active Device Sessions",
                    subtitle = "Review trusted devices & revoke access remotely",
                    leadingIcon = Icons.Rounded.Devices,
                    leadingTint = AurevaPalette.AccentTeal,
                    trailingPrimary = if (activeDeviceCount > 0) "$activeDeviceCount active" else "View",
                    showChevron = true,
                    testTag = "privacy_center_devices_row",
                    onClick = { onNavigate(FinoraRoutes.SETTINGS_DEVICES) }
                )
                EditorialListRow(
                    title = "Cloud Synchronization",
                    subtitle = "Last sync: ${formatEpochTimestamp(syncSummary.lastSuccessfulSyncEpochMs)}",
                    leadingIcon = Icons.Rounded.CloudSync,
                    leadingTint = AurevaPalette.AccentBlue,
                    trailingPrimary = syncSummary.overallState.label,
                    trailingColor = if (syncSummary.overallState == SyncOverallState.SYNCED) extended.positive else extended.brandGold,
                    showChevron = true,
                    testTag = "privacy_center_sync_row",
                    onClick = { onNavigate(FinoraRoutes.SETTINGS_SYNC_STATUS) }
                )
                EditorialListRow(
                    title = "Account Security",
                    subtitle = signedInEmail ?: "Manage Google & Email/Password sign-in methods",
                    leadingIcon = Icons.Rounded.Lock,
                    leadingTint = extended.brandEmerald,
                    trailingPrimary = "Verified",
                    showChevron = true,
                    showBottomDivider = false,
                    testTag = "privacy_center_account_security_row",
                    onClick = { onNavigate(FinoraRoutes.SETTINGS_SECURITY) }
                )
            }
        }

        // 2. Balance & Screen Masking Quick Controls
        item {
            EditorialSectionHeader(eyebrow = "DISPLAY PRIVACY", title = "Hidden Balances & Lock Screen")
            EditorialLedgerSection {
                Column(modifier = Modifier.padding(AurevaSpacing.md), verticalArrangement = Arrangement.spacedBy(AurevaSpacing.sm)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Hide Dashboard Balances", style = MaterialTheme.typography.titleSmall, color = extended.textPrimary)
                            Text("Masks net balance totals on Overview until revealed", style = MaterialTheme.typography.bodySmall, color = extended.textSecondary)
                        }
                        Switch(
                            checked = preferences.hideBalanceOnDashboard,
                            onCheckedChange = {
                                feedback.trigger(FinoraFeedbackEvent.SELECTION)
                                onToggleHideDashboardBalance(it)
                            },
                            modifier = Modifier.testTag("privacy_hide_dashboard_balance_switch")
                        )
                    }
                    HorizontalDivider(color = extended.subtleBorder)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Hide Khata Balances", style = MaterialTheme.typography.titleSmall, color = extended.textPrimary)
                            Text("Masks customer give/receive totals in Digital Khata", style = MaterialTheme.typography.bodySmall, color = extended.textSecondary)
                        }
                        Switch(
                            checked = preferences.hideKhataBalances,
                            onCheckedChange = {
                                feedback.trigger(FinoraFeedbackEvent.SELECTION)
                                onToggleHideKhataBalance(it)
                            },
                            modifier = Modifier.testTag("privacy_hide_khata_balance_switch")
                        )
                    }
                    HorizontalDivider(color = extended.subtleBorder)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Mask Amounts on Lock Screen", style = MaterialTheme.typography.titleSmall, color = extended.textPrimary)
                            Text("Prevents reminder notifications from displaying currency totals", style = MaterialTheme.typography.bodySmall, color = extended.textSecondary)
                        }
                        Switch(
                            checked = preferences.hideLockScreenAmounts,
                            onCheckedChange = {
                                feedback.trigger(FinoraFeedbackEvent.SELECTION)
                                onToggleHideLockScreenAmounts(it)
                            },
                            modifier = Modifier.testTag("privacy_hide_lockscreen_switch")
                        )
                    }
                }
            }
        }

        // 3. Permission Management (Optional Contacts & Notifications with Rationale)
        item {
            EditorialSectionHeader(eyebrow = "PERMISSIONS", title = "Android Permission Controls")
            EditorialLedgerSection {
                Column(modifier = Modifier.padding(AurevaSpacing.md), verticalArrangement = Arrangement.spacedBy(AurevaSpacing.sm)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Contacts Permission (Optional)", style = MaterialTheme.typography.titleSmall, color = extended.textPrimary)
                            Text(
                                text = "Used strictly on-device to pick a name & phone when adding a Khata customer. Full address book is NEVER uploaded.",
                                style = MaterialTheme.typography.bodySmall,
                                color = extended.textSecondary
                            )
                        }
                        StatusPill(
                            text = if (contactsGranted) "Granted" else "Not Granted",
                            tone = if (contactsGranted) StatusPillTone.EMERALD else StatusPillTone.NEUTRAL
                        )
                    }
                    if (!contactsGranted) {
                        if (showContactsRationale) {
                            NoticeBanner(
                                title = "Why Contacts Access Is Optional",
                                message = DeviceContactParser.PERMISSION_RATIONALE + " You can always enter customer details manually if you decline.",
                                icon = Icons.Rounded.ContactPhone,
                                tone = StatusPillTone.GOLD
                            )
                        }
                        AurevaButton(
                            text = if (showContactsRationale) "Continue to Android Prompt" else "Grant Contacts Access",
                            onClick = {
                                if (!showContactsRationale) {
                                    showContactsRationale = true
                                } else {
                                    contactsLauncher.launch(Manifest.permission.READ_CONTACTS)
                                }
                            },
                            variant = AurevaButtonVariant.OUTLINE,
                            size = AurevaButtonSize.SMALL,
                            testTag = "privacy_request_contacts_button"
                        )
                    } else {
                        AurevaButton(
                            text = "Manage Contacts Permission",
                            onClick = { onNavigate(FinoraRoutes.SETTINGS_CONTACTS) },
                            variant = AurevaButtonVariant.OUTLINE,
                            size = AurevaButtonSize.SMALL
                        )
                    }

                    HorizontalDivider(color = extended.subtleBorder)

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Notifications Permission (Optional)", style = MaterialTheme.typography.titleSmall, color = extended.textPrimary)
                            Text(
                                text = "Delivers bill, recurring payment, savings, and security alerts. FINORA works normally if disabled.",
                                style = MaterialTheme.typography.bodySmall,
                                color = extended.textSecondary
                            )
                        }
                        StatusPill(
                            text = if (notificationsGranted) "Granted" else "Not Granted",
                            tone = if (notificationsGranted) StatusPillTone.EMERALD else StatusPillTone.NEUTRAL
                        )
                    }
                    if (!notificationsGranted) {
                        if (showNotificationsRationale) {
                            NoticeBanner(
                                title = "Optional Reminder Notifications",
                                message = "Enable notifications to receive due-bill and security reminders. Sensitive amounts stay hidden on your lock screen by default.",
                                icon = Icons.Rounded.Notifications,
                                tone = StatusPillTone.GOLD
                            )
                        }
                        AurevaButton(
                            text = if (showNotificationsRationale && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                "Continue to Android Prompt"
                            } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                "Enable Notifications"
                            } else {
                                "Open Android Notification Settings"
                            },
                            onClick = {
                                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                    if (!showNotificationsRationale) {
                                        showNotificationsRationale = true
                                    } else {
                                        notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                    }
                                } else {
                                    val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                                        data = Uri.fromParts("package", context.packageName, null)
                                    }
                                    runCatching { context.startActivity(intent) }
                                }
                            },
                            variant = AurevaButtonVariant.OUTLINE,
                            size = AurevaButtonSize.SMALL,
                            testTag = "privacy_request_notifications_button"
                        )
                    }

                    HorizontalDivider(color = extended.subtleBorder)
                    Text(
                        text = "Zero invasive permissions: FINORA never requests SMS reading, call logs, Gmail inbox access, background location, or bank-login credentials.",
                        style = MaterialTheme.typography.bodySmall,
                        color = extended.textMuted
                    )
                }
            }
        }

        // 4. Data Transparency (7 clear categories + honest storage/encryption/deletion disclosures)
        item {
            EditorialSectionHeader(eyebrow = "TRANSPARENCY", title = "What Data FINORA Stores & Where")
            EditorialLedgerSection {
                EditorialListRow("1. Profile Information", "Display name, email, language, currency, and country format stored in your private user profile.")
                EditorialListRow("2. Financial Records", "Accounts, transactions, budgets, savings goals, recurring bills, invoices, and inventory scoped strictly to your workspaces.")
                EditorialListRow("3. Workspace & Membership Info", "Shared Family/Business workspace names, member roles (OWNER/ADMIN/MEMBER/VIEWER), and invitations.")
                EditorialListRow("4. Selected Khata Contacts", "Only the individual customers or suppliers you explicitly add to Khata — never your full device phonebook.")
                EditorialListRow("5. App Preferences", "Theme family, Light/Dark mode, sound/haptics, balance masking, and regional display settings.")
                EditorialListRow("6. Notification Settings", "Category toggles, quiet hours, timezone, and lock-screen amount redaction rules.")
                EditorialListRow("7. Authentication & Session Info", "Firebase Authentication identity, active installation device IDs, and push token metadata.")
                EditorialListRow(
                    title = "Local Cache vs Cloud Storage",
                    subtitle = "Records sync via HTTPS/TLS to Google Cloud Firestore (encrypted at rest by Google Cloud) and cache locally for offline access. Local App PIN hashes are encrypted with Android Keystore AES-256-GCM and excluded from Android Auto Backup. Cloud Firestore data is access-controlled per workspace role and is NOT end-to-end zero-knowledge encrypted.",
                    showBottomDivider = adConsentState.privacyOptionsRequired
                )
                if (adConsentState.privacyOptionsRequired) {
                    val hostActivity = context as? android.app.Activity
                    EditorialListRow(
                        title = "Ad Privacy & Consent Options",
                        subtitle = if (!adConsentState.nonPersonalizedOnly) "Personalized ads active • tap to manage UMP consent" else "Non-personalized ads active • tap to manage UMP consent",
                        leadingIcon = Icons.Rounded.Shield,
                        leadingTint = extended.brandEmerald,
                        showChevron = true,
                        showBottomDivider = false,
                        testTag = "privacy_center_ad_consent_row",
                        onClick = { hostActivity?.let { FinoraAdManager.showPrivacyOptionsForm(it) } }
                    )
                }
            }
        }

        // 5. Data Rights & Actions
        item {
            EditorialSectionHeader(eyebrow = "YOUR DATA CONTROLS", title = "Export, Reports & Deletion")
            EditorialLedgerSection {
                EditorialListRow(
                    title = "Export My Data (CSV / JSON / PDF)",
                    subtitle = "Download or share your authorized workspace records with zero secrets",
                    leadingIcon = Icons.Rounded.Download,
                    leadingTint = AurevaPalette.AccentBlue,
                    showChevron = true,
                    testTag = "privacy_center_export_row",
                    onClick = { onNavigate(FinoraRoutes.SETTINGS_EXPORT) }
                )
                EditorialListRow(
                    title = "Professional PDF Financial Reports",
                    subtitle = "Generate Personal, Family, Business, or Khata multi-page PDF statements",
                    leadingIcon = Icons.Rounded.PictureAsPdf,
                    leadingTint = extended.brandEmerald,
                    showChevron = true,
                    testTag = "privacy_center_pdf_row",
                    onClick = { onNavigate(FinoraRoutes.SETTINGS_PDF_REPORTS) }
                )
                EditorialListRow(
                    title = "Delete Account & Records",
                    subtitle = "Review what is deleted vs retained before submitting permanent deletion",
                    leadingIcon = Icons.Rounded.DeleteForever,
                    leadingTint = extended.destructive,
                    showChevron = true,
                    showBottomDivider = false,
                    testTag = "privacy_center_delete_row",
                    onClick = { onNavigate(FinoraRoutes.SETTINGS_DELETE_ACCOUNT) }
                )
            }
        }
    }
}

/**
 * Dedicated Active Device Management Screen with current-device badge, formatted last-active time,
 * single-device and revoke-all-other confirmations, and honest refresh-token & Cloud Functions disclosures.
 */
@Composable
fun ActiveDevicesManagementScreen(
    currentDeviceId: String?,
    devices: List<DeviceSessionDoc>,
    deviceSessionAccessState: DeviceSessionAccessState,
    onRevokeDeviceSession: ((targetDeviceId: String?, revokeAll: Boolean, onResult: (String, Boolean) -> Unit) -> Unit)?,
    onOpenSyncStatus: () -> Unit,
    onBack: () -> Unit
) {
    val extended = LocalAurevaColors.current
    var revokeFeedback by remember { mutableStateOf<String?>(null) }
    var revokeIsError by remember { mutableStateOf(false) }
    var revokeSubmitting by remember { mutableStateOf(false) }
    var pendingRevokeDevice by remember { mutableStateOf<DeviceSessionDoc?>(null) }
    var pendingRevokeAll by remember { mutableStateOf(false) }

    if (pendingRevokeDevice != null && onRevokeDeviceSession != null) {
        val target = pendingRevokeDevice!!
        val isSelf = !currentDeviceId.isNullOrBlank() && target.deviceId == currentDeviceId
        EditorialDestructiveConfirmDialog(
            title = if (isSelf) "Revoke This Device?" else "Revoke '${target.deviceLabel.ifBlank { "FINORA Device" }}'?",
            message = "This immediately blocks '${target.deviceLabel.ifBlank { "this device" }}' from FINORA. " +
                "Honest security note: Firebase Authentication refresh-token revocation is account-wide, so all your active devices (including this one) will be asked to re-authenticate when their token refreshes.",
            confirmLabel = "Revoke Device",
            onConfirm = {
                pendingRevokeDevice = null
                if (!revokeSubmitting) {
                    revokeSubmitting = true
                    onRevokeDeviceSession(target.deviceId, false) { msg, isErr ->
                        revokeSubmitting = false
                        revokeFeedback = msg
                        revokeIsError = isErr
                    }
                }
            },
            onDismiss = { pendingRevokeDevice = null }
        )
    }

    if (pendingRevokeAll && onRevokeDeviceSession != null) {
        EditorialDestructiveConfirmDialog(
            title = "Revoke All Active Sessions?",
            message = "This blocks every registered device on your account, invalidates push notification tokens, and rotates Firebase Auth refresh tokens account-wide. You will need to sign in again to continue.",
            confirmLabel = "Revoke All Sessions",
            onConfirm = {
                pendingRevokeAll = false
                if (!revokeSubmitting) {
                    revokeSubmitting = true
                    onRevokeDeviceSession(null, true) { msg, isErr ->
                        revokeSubmitting = false
                        revokeFeedback = msg
                        revokeIsError = isErr
                    }
                }
            },
            onDismiss = { pendingRevokeAll = false }
        )
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .testTag("active_devices_screen"),
        contentPadding = PaddingValues(AurevaSpacing.md),
        verticalArrangement = Arrangement.spacedBy(AurevaSpacing.md)
    ) {
        item {
            EditorialPageHeader(
                eyebrow = "ACTIVE SESSIONS",
                title = "Active Devices",
                subtitle = "Monitor signed-in installations (up to 3 active devices per account)",
                onBack = onBack
            )
        }

        item {
            val (statusTitle, statusMsg, statusTone) = when (deviceSessionAccessState) {
                is DeviceSessionAccessState.Active -> Triple(
                    "Verified Active Session (${deviceSessionAccessState.activeDeviceCount}/${deviceSessionAccessState.maxActiveDevices})",
                    "This installation is registered with FINORA's server-controlled device registry.",
                    StatusPillTone.EMERALD
                )
                is DeviceSessionAccessState.BlockedDeviceLimit -> Triple(
                    "3-Device Limit Reached",
                    deviceSessionAccessState.message,
                    StatusPillTone.DESTRUCTIVE
                )
                is DeviceSessionAccessState.BlockedDeviceRevoked -> Triple(
                    "Device Session Revoked",
                    deviceSessionAccessState.message,
                    StatusPillTone.DESTRUCTIVE
                )
                is DeviceSessionAccessState.BackendUnavailable -> Triple(
                    "Cloud Functions Backend Unavailable",
                    "Remote device registration and revocation require FINORA Cloud Functions (asia-south1) to be deployed live. ${deviceSessionAccessState.message}",
                    StatusPillTone.GOLD
                )
                is DeviceSessionAccessState.Unauthenticated -> Triple(
                    "Authentication Required",
                    deviceSessionAccessState.message,
                    StatusPillTone.DESTRUCTIVE
                )
                DeviceSessionAccessState.Unregistered -> Triple(
                    "Device Registry Pending",
                    "Server-side device tracking activates automatically once Cloud Functions are deployed and reachable.",
                    StatusPillTone.GOLD
                )
            }
            NoticeBanner(
                title = statusTitle,
                message = statusMsg,
                icon = Icons.Rounded.Devices,
                tone = statusTone
            )
        }

        if (!revokeFeedback.isNullOrBlank()) {
            item {
                NoticeBanner(
                    title = if (revokeIsError) "Device Revocation Notice" else "Session Revoked",
                    message = revokeFeedback.orEmpty(),
                    icon = Icons.Rounded.Devices,
                    tone = if (revokeIsError) StatusPillTone.GOLD else StatusPillTone.EMERALD
                )
            }
        }

        if (devices.isEmpty()) {
            item {
                EditorialEmptyState(
                    title = "No server-registered devices yet",
                    message = "Current installation ID: ${currentDeviceId?.take(18)?.plus("…") ?: "Initializing"}. Once Cloud Functions are deployed live, active devices appear here with last-active timestamps and remote revoke controls."
                )
            }
        } else {
            item {
                EditorialSectionHeader(eyebrow = "REGISTERED INSTALLATIONS", title = "Signed-In Devices (${devices.size})")
                EditorialLedgerSection {
                    devices.forEachIndexed { idx, d ->
                        val isCurrentDevice = !currentDeviceId.isNullOrBlank() && d.deviceId == currentDeviceId
                        val lastSeenMs = d.lastActiveAt?.toDate()?.time ?: d.registeredAt?.toDate()?.time ?: 0L
                        val lastSeenText = if (lastSeenMs > 0L) formatEpochTimestamp(lastSeenMs) else "Recently active"
                        Column(
                            modifier = Modifier
                                .padding(AurevaSpacing.md)
                                .testTag("device_row_${d.deviceId}"),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Text(
                                            text = d.deviceLabel.ifBlank { "FINORA Android Device" },
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.SemiBold,
                                            color = extended.textPrimary
                                        )
                                        if (isCurrentDevice) {
                                            StatusPill(text = "This Device", tone = StatusPillTone.EMERALD)
                                        }
                                    }
                                    Text(
                                        text = "${d.platform} • Status: ${d.sessionStatus}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = extended.textSecondary
                                    )
                                    Text(
                                        text = "Last active: $lastSeenText",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = extended.textMuted
                                    )
                                }
                                if (d.sessionStatus == "ACTIVE" && onRevokeDeviceSession != null) {
                                    AurevaButton(
                                        text = "Revoke",
                                        onClick = { pendingRevokeDevice = d },
                                        enabled = !revokeSubmitting,
                                        variant = AurevaButtonVariant.OUTLINE,
                                        size = AurevaButtonSize.SMALL,
                                        testTag = "revoke_device_${d.deviceId}"
                                    )
                                }
                            }
                        }
                        if (idx < devices.lastIndex) HorizontalDivider(color = extended.subtleBorder)
                    }
                }
            }

            if (onRevokeDeviceSession != null) {
                item {
                    AurevaButton(
                        text = "Revoke All Active Sessions",
                        onClick = { pendingRevokeAll = true },
                        loading = revokeSubmitting,
                        enabled = !revokeSubmitting,
                        variant = AurevaButtonVariant.DESTRUCTIVE,
                        size = AurevaButtonSize.MEDIUM,
                        modifier = Modifier.fillMaxWidth(),
                        testTag = "revoke_all_devices_button"
                    )
                }
            }
        }

        item {
            EditorialLedgerSection {
                Column(modifier = Modifier.padding(AurevaSpacing.md), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Important Session Revocation Disclosure", style = MaterialTheme.typography.titleSmall, color = extended.textPrimary)
                    Text(
                        text = "Revoking a device immediately marks its installation ID blocked in Firestore and invalidates its push token. Because Firebase Auth refresh-token revocation operates at the account level, revoking any device also rotates tokens for your other signed-in devices. Server-side enforcement requires Cloud Functions to be deployed live.",
                        style = MaterialTheme.typography.bodySmall,
                        color = extended.textSecondary
                    )
                }
            }
        }

        item {
            AurevaButton(
                text = "Open Sync & Data Status Center",
                onClick = onOpenSyncStatus,
                variant = AurevaButtonVariant.OUTLINE,
                size = AurevaButtonSize.MEDIUM,
                leadingIcon = Icons.Rounded.CloudSync,
                modifier = Modifier.fillMaxWidth(),
                testTag = "devices_open_sync_status_button"
            )
        }
    }
}

/**
 * Dedicated Sync & Data Status Center.
 * Displays last successful sync timestamp, live online/offline connectivity, pending & failed counts,
 * workspace-specific sync health, and manual retry action. Never claims "Synced" when records are pending.
 */
@Composable
fun SyncStatusCenterScreen(
    syncSummary: SyncHealthSummary,
    syncMutations: List<SyncMutationRecord>,
    onRetrySyncNow: () -> Unit,
    onPruneSyncedHistory: () -> Unit,
    onBack: () -> Unit
) {
    val extended = LocalAurevaColors.current
    val feedback = LocalFinoraFeedback.current
    var retryNotice by remember { mutableStateOf<String?>(null) }

    val statusIcon = when (syncSummary.overallState) {
        SyncOverallState.SYNCED -> Icons.Rounded.CloudDone
        SyncOverallState.OFFLINE -> Icons.Rounded.CloudOff
        SyncOverallState.NEEDS_ATTENTION -> Icons.Rounded.SyncProblem
        else -> Icons.Rounded.CloudSync
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .testTag("sync_status_center_screen"),
        contentPadding = PaddingValues(AurevaSpacing.md),
        verticalArrangement = Arrangement.spacedBy(AurevaSpacing.md)
    ) {
        item {
            EditorialPageHeader(
                eyebrow = "CLOUD SYNCHRONIZATION",
                title = "Sync & Data Status",
                subtitle = "Offline queue protection, workspace sync health & manual retry",
                onBack = onBack
            )
        }

        item {
            val message = when (syncSummary.overallState) {
                SyncOverallState.SYNCED ->
                    "All local changes have synced cleanly with Cloud Firestore. Last confirmed sync: ${formatEpochTimestamp(syncSummary.lastSuccessfulSyncEpochMs)}."
                SyncOverallState.OFFLINE ->
                    "Your device appears offline. You can keep adding records normally — ${syncSummary.totalUnsynced} local change(s) are safely queued and will sync automatically when connectivity returns."
                SyncOverallState.PENDING_LOCAL ->
                    "${syncSummary.pendingCount} local change(s) are queued for Cloud Firestore synchronization."
                SyncOverallState.SYNCING ->
                    "Synchronizing ${syncSummary.inFlightCount} active change(s) with Cloud Firestore…"
                SyncOverallState.NEEDS_ATTENTION ->
                    "${syncSummary.failedCount} retryable change(s) and ${syncSummary.conflictCount} revision conflict(s) require attention. No offline records have been dropped."
            }
            NoticeBanner(
                title = syncSummary.overallState.label,
                message = message,
                icon = statusIcon,
                tone = syncSummary.overallState.tone
            )
        }

        if (!retryNotice.isNullOrBlank()) {
            item {
                NoticeBanner(
                    title = "Sync Triggered",
                    message = retryNotice.orEmpty(),
                    icon = Icons.Rounded.CheckCircle,
                    tone = StatusPillTone.EMERALD
                )
            }
        }

        item {
            EditorialSectionHeader(eyebrow = "CONNECTION & COUNTERS", title = "Live Sync Telemetry")
            EditorialLedgerSection {
                EditorialListRow(
                    title = "Network Connectivity",
                    trailingPrimary = if (syncSummary.isOnline) "Online" else "Offline",
                    trailingColor = if (syncSummary.isOnline) extended.positive else extended.brandGold
                )
                EditorialListRow(
                    title = "Cloud Database Status",
                    trailingPrimary = if (syncSummary.isOnline) "Connected (asia-south1)" else "Local Cache Active"
                )
                EditorialListRow(
                    title = "Last Successful Sync",
                    trailingPrimary = formatEpochTimestamp(syncSummary.lastSuccessfulSyncEpochMs)
                )
                EditorialListRow(
                    title = "Pending Local Changes",
                    trailingPrimary = "${syncSummary.pendingCount + syncSummary.inFlightCount}"
                )
                EditorialListRow(
                    title = "Failed / Retry Scheduled",
                    trailingPrimary = "${syncSummary.failedCount}",
                    trailingColor = if (syncSummary.failedCount > 0) extended.destructive else extended.textPrimary
                )
                EditorialListRow(
                    title = "Revision Conflicts",
                    trailingPrimary = "${syncSummary.conflictCount}",
                    trailingColor = if (syncSummary.conflictCount > 0) extended.destructive else extended.textPrimary,
                    showBottomDivider = false
                )
            }
        }

        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(AurevaSpacing.sm)
            ) {
                AurevaButton(
                    text = "Retry Sync Now",
                    onClick = {
                        feedback.trigger(FinoraFeedbackEvent.SELECTION)
                        onRetrySyncNow()
                        retryNotice = if (syncSummary.isOnline) {
                            "Sync refresh requested. Cloud Firestore listeners and pending retries are re-evaluating now."
                        } else {
                            "Device is currently offline. Your local entries remain protected and will sync automatically once back online."
                        }
                    },
                    variant = AurevaButtonVariant.PRIMARY,
                    size = AurevaButtonSize.MEDIUM,
                    leadingIcon = Icons.Rounded.Refresh,
                    modifier = Modifier.weight(1f),
                    testTag = "sync_status_retry_button"
                )
                if (syncMutations.any { it.status == SyncMutationStatus.SYNCED }) {
                    AurevaButton(
                        text = "Clear Synced Log",
                        onClick = {
                            feedback.trigger(FinoraFeedbackEvent.SELECTION)
                            onPruneSyncedHistory()
                        },
                        variant = AurevaButtonVariant.OUTLINE,
                        size = AurevaButtonSize.MEDIUM,
                        modifier = Modifier.weight(1f),
                        testTag = "sync_status_prune_button"
                    )
                }
            }
        }

        if (syncSummary.workspaceBreakdown.isNotEmpty()) {
            item {
                EditorialSectionHeader(eyebrow = "WORKSPACES", title = "Workspace-Specific Status")
                EditorialLedgerSection {
                    syncSummary.workspaceBreakdown.forEachIndexed { idx, row ->
                        EditorialListRow(
                            title = row.workspaceName,
                            subtitle = row.workspaceType,
                            trailingPrimary = row.statusLabel,
                            trailingColor = if (row.failedCount > 0 || row.conflictCount > 0) extended.destructive
                            else if (row.pendingCount > 0) extended.brandGold
                            else extended.positive,
                            showBottomDivider = idx < syncSummary.workspaceBreakdown.lastIndex
                        )
                    }
                }
            }
        }

        item {
            EditorialSectionHeader(eyebrow = "RECENT QUEUE", title = "Offline & Sync Activity (${syncMutations.size})")
            if (syncMutations.isEmpty()) {
                EditorialEmptyState(
                    title = "No pending offline operations",
                    message = "Every saved record has been committed safely. Any entries added offline appear here until Cloud Firestore confirms them."
                )
            } else {
                EditorialLedgerSection {
                    syncMutations.take(15).forEachIndexed { idx, rec ->
                        EditorialListRow(
                            title = rec.operationLabel,
                            subtitle = buildString {
                                append(rec.status.label)
                                if (rec.attemptCount > 0) append(" • Attempt ${rec.attemptCount}")
                                if (!rec.lastError.isNullOrBlank()) append(" • ${rec.lastError.take(90)}")
                            },
                            trailingPrimary = formatEpochTimestamp(rec.createdAtEpochMs),
                            showBottomDivider = idx < minOf(14, syncMutations.lastIndex)
                        )
                    }
                }
            }
        }
    }
}
