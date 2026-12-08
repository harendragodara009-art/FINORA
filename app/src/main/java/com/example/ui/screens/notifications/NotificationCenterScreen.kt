package com.example.ui.screens.notifications

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import com.example.ui.icons.VolumeUp
import com.example.ui.icons.ArrowDownward
import com.example.ui.icons.ArrowUpward
import com.example.ui.icons.AutoAwesome
import com.example.ui.icons.DeleteOutline
import com.example.ui.icons.DoneAll
import com.example.ui.icons.EventRepeat
import androidx.compose.material.icons.rounded.Info
import com.example.ui.icons.NotificationsActive
import com.example.ui.icons.NotificationsOff
import androidx.compose.material.icons.rounded.Settings
import com.example.ui.icons.Vibration
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.example.core.feedback.FinoraFeedbackEvent
import com.example.core.feedback.LocalFinoraFeedback
import com.example.core.firebase.NotificationDoc
import com.example.core.notifications.FinoraNotificationManager
import com.example.core.notifications.NotificationCategory
import com.example.core.notifications.NotificationVibrationEnvironment
import com.example.core.preferences.UserUiPreferences
import com.example.ui.components.AurevaButton
import com.example.ui.components.AurevaButtonSize
import com.example.ui.components.AurevaButtonVariant
import com.example.ui.components.AurevaFilterChips
import com.example.ui.components.EditorialEmptyState
import com.example.ui.components.EditorialLedgerSection
import com.example.ui.components.EditorialPageHeader
import com.example.ui.components.EditorialSectionHeader
import com.example.ui.components.NoticeBanner
import com.example.ui.components.StatusPill
import com.example.ui.components.StatusPillTone
import com.example.ui.tokens.AurevaSpacing
import com.example.ui.tokens.LocalAurevaColors

private val QUIET_HOURS_PRESETS = listOf(
    "22:00 – 07:00",
    "23:00 – 07:00",
    "21:00 – 08:00",
    "22:00 – 08:00"
)

/**
 * Single canonical Notification Management & Inbox screen used by both Settings -> Notifications
 * and the Notifications icon. Avoids duplicate notification settings screens.
 */
@Composable
fun NotificationCenterScreen(
    preferences: UserUiPreferences,
    notifications: List<NotificationDoc>,
    onToggleCategory: (NotificationCategory, Boolean) -> Unit,
    onToggleHideAmounts: (Boolean) -> Unit,
    onToggleQuietHours: (Boolean) -> Unit,
    onMarkRead: (String, Boolean) -> Unit,
    onDeleteNotification: (String) -> Unit,
    onBack: () -> Unit,
    onToggleNotificationVibration: ((Boolean) -> Unit)? = null,
    onToggleNotificationSound: ((Boolean) -> Unit)? = null,
    onToggleIncomeReminders: ((Boolean) -> Unit)? = null,
    onToggleExpenseReminders: ((Boolean) -> Unit)? = null,
    onToggleDailyExpenseReminder: ((Boolean) -> Unit)? = null,
    onToggleGeneralActivityReminders: ((Boolean) -> Unit)? = null,
    onSelectQuietHoursWindow: ((String) -> Unit)? = null,
    environmentOverride: NotificationVibrationEnvironment? = null
) {
    val extended = LocalAurevaColors.current
    val context = LocalContext.current
    val feedback = LocalFinoraFeedback.current

    val initialGranted = remember(environmentOverride) {
        environmentOverride?.hasNotificationPermission ?: if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
        } else true
    }
    var permissionGranted by remember(initialGranted) { mutableStateOf(initialGranted) }
    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted -> permissionGranted = granted }

    val env = remember(context, permissionGranted, environmentOverride) {
        environmentOverride ?: FinoraNotificationManager.inspectVibrationEnvironment(context)
    }
    val effectivePermissionGranted = environmentOverride?.hasNotificationPermission ?: permissionGranted
    val envRestriction = remember(env) { env.restrictionSummary() }

    val switchColors = SwitchDefaults.colors(
        checkedThumbColor = Color.White,
        checkedTrackColor = extended.brandEmerald,
        checkedBorderColor = extended.brandEmerald,
        uncheckedThumbColor = extended.textSecondary,
        uncheckedTrackColor = extended.elevatedSurface,
        uncheckedBorderColor = extended.textMuted.copy(alpha = 0.5f)
    )

    fun openAndroidNotificationSettings() {
        runCatching {
            val intent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
                    putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                }
            } else {
                Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                    data = android.net.Uri.fromParts("package", context.packageName, null)
                }
            }.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(intent)
        }
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .testTag("notification_center_screen"),
        contentPadding = PaddingValues(AurevaSpacing.md),
        verticalArrangement = Arrangement.spacedBy(AurevaSpacing.md)
    ) {
        item {
            EditorialPageHeader(
                eyebrow = "ALERTS & REMINDERS",
                title = "Notification Center",
                subtitle = "Smart activity reminders, quiet hours, sound, vibration & inbox",
                onBack = onBack
            )
        }

        // 1. Live Android Notification Permission Status
        item {
            EditorialSectionHeader(eyebrow = "SYSTEM PERMISSION", title = "Notification Permission Status")
            EditorialLedgerSection {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(AurevaSpacing.md),
                    verticalArrangement = Arrangement.spacedBy(AurevaSpacing.sm)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            modifier = Modifier.weight(1f),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(AurevaSpacing.sm)
                        ) {
                            Icon(
                                imageVector = if (effectivePermissionGranted) Icons.Rounded.NotificationsActive else Icons.Rounded.NotificationsOff,
                                contentDescription = null,
                                tint = if (effectivePermissionGranted) extended.brandEmerald else extended.destructive,
                                modifier = Modifier.size(22.dp)
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Android Notifications",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = extended.textPrimary
                                )
                                Text(
                                    text = if (effectivePermissionGranted) {
                                        "Allowed • Local reminders and quiet-hours scheduling are active."
                                    } else {
                                        "Denied • Enable notifications in Android Settings (Apps → FINORA → Notifications) to receive reminders."
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = extended.textSecondary
                                )
                            }
                        }
                        StatusPill(
                            text = if (effectivePermissionGranted) "ALLOWED" else "DENIED",
                            tone = if (effectivePermissionGranted) StatusPillTone.EMERALD else StatusPillTone.DESTRUCTIVE,
                            modifier = Modifier.testTag("notification_permission_status_pill")
                        )
                    }

                    if (!effectivePermissionGranted) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(AurevaSpacing.sm)
                        ) {
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                AurevaButton(
                                    text = "Allow Notifications",
                                    onClick = { permissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS) },
                                    size = AurevaButtonSize.SMALL,
                                    leadingIcon = Icons.Rounded.NotificationsActive,
                                    modifier = Modifier.weight(1f),
                                    testTag = "notification_request_permission_button"
                                )
                            }
                            AurevaButton(
                                text = "System Settings",
                                onClick = { openAndroidNotificationSettings() },
                                variant = AurevaButtonVariant.OUTLINE,
                                size = AurevaButtonSize.SMALL,
                                leadingIcon = Icons.Rounded.Settings,
                                modifier = Modifier.weight(1f),
                                testTag = "notification_open_system_settings_button"
                            )
                        }
                    }
                }
            }
        }

        if (!envRestriction.isNullOrBlank()) {
            item {
                NoticeBanner(
                    title = "System Notification & Vibration Status",
                    message = envRestriction,
                    icon = Icons.Rounded.Warning,
                    tone = StatusPillTone.GOLD,
                    modifier = Modifier.testTag("notification_env_restriction_banner")
                )
            }
        }

        // 2. Smart Financial Activity Reminders (Context-aware, zero-spam, lock-screen safe)
        item {
            EditorialSectionHeader(eyebrow = "SMART REMINDERS", title = "Financial Activity Reminders")
            EditorialLedgerSection {
                SmartReminderToggleRow(
                    icon = Icons.Rounded.ArrowDownward,
                    title = "Income Reminders",
                    description = "Gentle reminder if you haven't recorded your first income entry yet.",
                    checked = preferences.incomeRemindersEnabled,
                    switchColors = switchColors,
                    testTag = "smart_notif_income_switch",
                    onToggle = { enabled ->
                        feedback.playHapticOnly(FinoraFeedbackEvent.SELECTION)
                        onToggleIncomeReminders?.invoke(enabled)
                    }
                )
                HorizontalDivider(color = extended.subtleBorder)
                SmartReminderToggleRow(
                    icon = Icons.Rounded.ArrowUpward,
                    title = "Expense Reminders",
                    description = "Prompt to record your first expense after setup or after adding income.",
                    checked = preferences.expenseRemindersEnabled,
                    switchColors = switchColors,
                    testTag = "smart_notif_expense_switch",
                    onToggle = { enabled ->
                        feedback.playHapticOnly(FinoraFeedbackEvent.SELECTION)
                        onToggleExpenseReminders?.invoke(enabled)
                    }
                )
                HorizontalDivider(color = extended.subtleBorder)
                SmartReminderToggleRow(
                    icon = Icons.Rounded.EventRepeat,
                    title = "Daily Expense Reminder",
                    description = "Evening check-in if today's expenses aren't recorded yet. Stops automatically once logged.",
                    checked = preferences.dailyExpenseReminderEnabled,
                    switchColors = switchColors,
                    testTag = "smart_notif_daily_expense_switch",
                    onToggle = { enabled ->
                        feedback.playHapticOnly(FinoraFeedbackEvent.SELECTION)
                        onToggleDailyExpenseReminder?.invoke(enabled)
                    }
                )
                HorizontalDivider(color = extended.subtleBorder)
                SmartReminderToggleRow(
                    icon = Icons.Rounded.AutoAwesome,
                    title = "General Activity Reminders",
                    description = "Occasional reminder after 3+ days with no financial activity (max 1 reminder per day).",
                    checked = preferences.generalActivityRemindersEnabled,
                    switchColors = switchColors,
                    testTag = "smart_notif_general_activity_switch",
                    onToggle = { enabled ->
                        feedback.playHapticOnly(FinoraFeedbackEvent.SELECTION)
                        onToggleGeneralActivityReminders?.invoke(enabled)
                    }
                )
            }
        }

        // 3. Sound & Vibration Controls
        item {
            EditorialSectionHeader(eyebrow = "DELIVERY FEEDBACK", title = "Notification Sound & Vibration")
            EditorialLedgerSection {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(AurevaSpacing.md),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    val vibHardwareAvailable = env.hasVibratorHardware
                    val effectiveVibrationOn = vibHardwareAvailable && preferences.notificationVibrationEnabled
                    Row(
                        modifier = Modifier.weight(1f),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(AurevaSpacing.sm)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Vibration,
                            contentDescription = null,
                            tint = if (effectiveVibrationOn) extended.brandEmerald else extended.textMuted,
                            modifier = Modifier.size(22.dp)
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text("Notification Vibration", style = MaterialTheme.typography.titleSmall, color = extended.textPrimary)
                                StatusPill(
                                    text = when {
                                        !vibHardwareAvailable -> "UNAVAILABLE"
                                        preferences.notificationVibrationEnabled -> "ON"
                                        else -> "OFF"
                                    },
                                    tone = if (effectiveVibrationOn) StatusPillTone.EMERALD else StatusPillTone.NEUTRAL
                                )
                            }
                            Text(
                                text = if (vibHardwareAvailable) {
                                    "Short double-pulse vibration on financial reminders & alerts (respects Android DND/Silent)."
                                } else {
                                    "Vibration hardware is unavailable on this device."
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = extended.textSecondary
                            )
                        }
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Switch(
                        checked = effectiveVibrationOn,
                        enabled = vibHardwareAvailable,
                        onCheckedChange = { enabled ->
                            feedback.playHapticOnly(FinoraFeedbackEvent.SELECTION)
                            onToggleNotificationVibration?.invoke(enabled)
                        },
                        colors = switchColors,
                        modifier = Modifier
                            .semantics {
                                contentDescription = when {
                                    !vibHardwareAvailable -> "Notification vibration unavailable on this device"
                                    preferences.notificationVibrationEnabled -> "Notification vibration enabled"
                                    else -> "Notification vibration disabled"
                                }
                            }
                            .testTag("notification_vibration_switch")
                    )
                }
                HorizontalDivider(color = extended.subtleBorder)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(AurevaSpacing.md),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        modifier = Modifier.weight(1f),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(AurevaSpacing.sm)
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.VolumeUp,
                            contentDescription = null,
                            tint = if (preferences.notificationSoundEnabled) extended.brandEmerald else extended.textMuted,
                            modifier = Modifier.size(22.dp)
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text("Notification Sound", style = MaterialTheme.typography.titleSmall, color = extended.textPrimary)
                                StatusPill(
                                    text = if (preferences.notificationSoundEnabled) "ON" else "OFF",
                                    tone = if (preferences.notificationSoundEnabled) StatusPillTone.EMERALD else StatusPillTone.NEUTRAL
                                )
                            }
                            Text(
                                text = "Play default Android notification tone when financial alerts arrive.",
                                style = MaterialTheme.typography.bodySmall,
                                color = extended.textSecondary
                            )
                        }
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Switch(
                        checked = preferences.notificationSoundEnabled,
                        onCheckedChange = { enabled ->
                            feedback.playHapticOnly(FinoraFeedbackEvent.SELECTION)
                            onToggleNotificationSound?.invoke(enabled)
                        },
                        colors = switchColors,
                        modifier = Modifier
                            .semantics {
                                contentDescription = if (preferences.notificationSoundEnabled) {
                                    "Notification sound enabled"
                                } else {
                                    "Notification sound disabled"
                                }
                            }
                            .testTag("notification_sound_switch")
                    )
                }
            }
        }

        // 4. Privacy & Quiet Hours
        item {
            EditorialSectionHeader(eyebrow = "CONTROLS", title = "Privacy & Quiet Hours")
            EditorialLedgerSection {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(AurevaSpacing.md),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text("Hide Sensitive Amounts on Lock Screen", style = MaterialTheme.typography.titleSmall, color = extended.textPrimary)
                            StatusPill(
                                text = if (preferences.hideLockScreenAmounts) "ON" else "OFF",
                                tone = if (preferences.hideLockScreenAmounts) StatusPillTone.EMERALD else StatusPillTone.NEUTRAL
                            )
                        }
                        Text("Default ON — protects balances and amounts on lock screens.", style = MaterialTheme.typography.bodySmall, color = extended.textSecondary)
                    }
                    Switch(
                        checked = preferences.hideLockScreenAmounts,
                        onCheckedChange = {
                            feedback.playHapticOnly(FinoraFeedbackEvent.SELECTION)
                            onToggleHideAmounts(it)
                        },
                        colors = switchColors,
                        modifier = Modifier.testTag("notification_hide_amounts_switch")
                    )
                }
                HorizontalDivider(color = extended.subtleBorder)
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(AurevaSpacing.md),
                    verticalArrangement = Arrangement.spacedBy(AurevaSpacing.sm)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text("Quiet Hours (${preferences.quietHoursWindow})", style = MaterialTheme.typography.titleSmall, color = extended.textPrimary)
                                StatusPill(
                                    text = if (preferences.quietHoursEnabled) "ON" else "OFF",
                                    tone = if (preferences.quietHoursEnabled) StatusPillTone.EMERALD else StatusPillTone.NEUTRAL
                                )
                            }
                            Text(
                                "Silence and defer non-security reminders in your local timezone (${preferences.resolvedTimeZoneId()}).",
                                style = MaterialTheme.typography.bodySmall,
                                color = extended.textSecondary
                            )
                        }
                        Switch(
                            checked = preferences.quietHoursEnabled,
                            onCheckedChange = {
                                feedback.playHapticOnly(FinoraFeedbackEvent.SELECTION)
                                onToggleQuietHours(it)
                            },
                            colors = switchColors,
                            modifier = Modifier.testTag("notification_quiet_hours_switch")
                        )
                    }
                    if (preferences.quietHoursEnabled && onSelectQuietHoursWindow != null) {
                        AurevaFilterChips(
                            options = QUIET_HOURS_PRESETS,
                            selectedOption = preferences.quietHoursWindow,
                            onSelect = { window ->
                                feedback.playHapticOnly(FinoraFeedbackEvent.SELECTION)
                                onSelectQuietHoursWindow(window)
                            }
                        )
                    }
                }
            }
        }

        // 5. Read / Unread Notification History
        item {
            EditorialSectionHeader(eyebrow = "INBOX", title = "Notification History (${notifications.size})")
        }
        if (notifications.isEmpty()) {
            item {
                EditorialEmptyState(
                    title = "No notifications yet",
                    message = "When you log bill or Khata reminders, they appear here with read/unread tracking."
                )
            }
        } else {
            item {
                EditorialLedgerSection {
                    notifications.forEachIndexed { idx, notif ->
                        Column(modifier = Modifier.padding(AurevaSpacing.md)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.Top
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(notif.title, style = MaterialTheme.typography.titleSmall, color = extended.textPrimary)
                                    Text(notif.message, style = MaterialTheme.typography.bodySmall, color = extended.textSecondary)
                                }
                                StatusPill(
                                    text = if (notif.readState) "READ" else "UNREAD",
                                    tone = if (notif.readState) StatusPillTone.NEUTRAL else StatusPillTone.EMERALD
                                )
                            }
                            Spacer(modifier = Modifier.height(AurevaSpacing.xs))
                            Row(horizontalArrangement = Arrangement.spacedBy(AurevaSpacing.xs)) {
                                AurevaButton(
                                    text = if (notif.readState) "Mark Unread" else "Mark Read",
                                    onClick = {
                                        feedback.playHapticOnly(FinoraFeedbackEvent.TAP)
                                        onMarkRead(notif.id, !notif.readState)
                                    },
                                    variant = AurevaButtonVariant.GHOST,
                                    size = AurevaButtonSize.SMALL,
                                    leadingIcon = Icons.Rounded.DoneAll
                                )
                                IconButton(onClick = { onDeleteNotification(notif.id) }) {
                                    Icon(Icons.Rounded.DeleteOutline, contentDescription = "Delete notification", tint = extended.destructive)
                                }
                            }
                        }
                        if (idx < notifications.lastIndex) HorizontalDivider(color = extended.subtleBorder)
                    }
                }
            }
        }

        // 6. All 9 Cloud-Synced Notification Categories
        item {
            EditorialSectionHeader(eyebrow = "PREFERENCES", title = "Notification Categories (9)")
            EditorialLedgerSection {
                NotificationCategory.entries.forEachIndexed { idx, category ->
                    val enabled = category.isMandatorySecurity || category.id !in preferences.disabledNotificationIds
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(AurevaSpacing.md),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(category.title, style = MaterialTheme.typography.titleSmall, color = extended.textPrimary)
                                StatusPill(
                                    text = when {
                                        category.isMandatorySecurity -> "REQUIRED"
                                        enabled -> "ON"
                                        else -> "OFF"
                                    },
                                    tone = if (enabled) StatusPillTone.EMERALD else StatusPillTone.NEUTRAL
                                )
                            }
                            Text(category.description, style = MaterialTheme.typography.bodySmall, color = extended.textSecondary)
                        }
                        Switch(
                            checked = enabled,
                            enabled = !category.isMandatorySecurity,
                            onCheckedChange = {
                                feedback.playHapticOnly(FinoraFeedbackEvent.SELECTION)
                                onToggleCategory(category, it)
                            },
                            colors = switchColors,
                            modifier = Modifier.testTag("notif_switch_${category.id}")
                        )
                    }
                    if (idx < NotificationCategory.entries.lastIndex) HorizontalDivider(color = extended.subtleBorder)
                }
            }
        }

        item {
            NoticeBanner(
                title = "Local Reminders Active • Cloud Push Synced",
                message = "Smart financial activity reminders and scheduled due-date alerts run reliably on-device across restarts and timezone changes. All 9 category preferences sync in Cloud Firestore.",
                icon = Icons.Rounded.Info,
                tone = StatusPillTone.EMERALD
            )
        }
    }
}

@Composable
private fun SmartReminderToggleRow(
    icon: ImageVector,
    title: String,
    description: String,
    checked: Boolean,
    switchColors: androidx.compose.material3.SwitchColors,
    testTag: String,
    onToggle: (Boolean) -> Unit
) {
    val extended = LocalAurevaColors.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(AurevaSpacing.md),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(
            modifier = Modifier.weight(1f),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(AurevaSpacing.sm)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (checked) extended.brandEmerald else extended.textMuted,
                modifier = Modifier.size(22.dp)
            )
            Column(modifier = Modifier.weight(1f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(title, style = MaterialTheme.typography.titleSmall, color = extended.textPrimary)
                    StatusPill(
                        text = if (checked) "ON" else "OFF",
                        tone = if (checked) StatusPillTone.EMERALD else StatusPillTone.NEUTRAL
                    )
                }
                Text(description, style = MaterialTheme.typography.bodySmall, color = extended.textSecondary)
            }
        }
        Spacer(modifier = Modifier.width(8.dp))
        Switch(
            checked = checked,
            onCheckedChange = onToggle,
            colors = switchColors,
            modifier = Modifier
                .semantics {
                    contentDescription = "$title ${if (checked) "enabled" else "disabled"}"
                }
                .testTag(testTag)
        )
    }
}
