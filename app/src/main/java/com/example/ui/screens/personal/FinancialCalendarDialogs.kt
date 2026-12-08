package com.example.ui.screens.personal

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import com.example.ui.icons.Alarm
import androidx.compose.material.icons.rounded.CheckCircle
import com.example.ui.icons.DeleteOutline
import com.example.ui.icons.Repeat
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.example.core.domain.FinoraCalendarEngine
import com.example.core.domain.FinoraSavingsEngine
import com.example.core.firebase.AccountDoc
import com.example.core.firebase.FinancialReminderDoc
import com.example.core.firebase.RecurringPaymentDoc
import com.example.core.preferences.UserUiPreferences
import com.example.ui.components.AurevaButton
import com.example.ui.components.AurevaButtonSize
import com.example.ui.components.AurevaButtonVariant
import com.example.ui.components.AurevaFilterChips
import com.example.ui.components.AurevaModalDialog
import com.example.ui.components.AurevaTextField
import com.example.ui.tokens.AurevaSpacing
import com.example.ui.tokens.LocalAurevaColors
import java.util.Calendar
import java.util.TimeZone

data class ReminderDraft(
    val id: String? = null,
    val title: String,
    val notes: String?,
    val dueEpochMs: Long,
    val leadMinutes: Long,
    val enabled: Boolean,
    val completed: Boolean
)

@Composable
internal fun FinancialReminderDialog(
    existing: FinancialReminderDoc?,
    defaultDayKey: Long,
    timeZone: TimeZone,
    onDismiss: () -> Unit,
    onSave: (ReminderDraft, (String?) -> Unit) -> Unit,
    onDelete: ((FinancialReminderDoc) -> Unit)? = null
) {
    val extended = LocalAurevaColors.current
    val initialEpoch = existing?.dueEpochMs?.takeIf { it > 0L }
        ?: FinoraCalendarEngine.epochForDayKeyNoon(defaultDayKey, timeZone)

    var title by remember(existing?.id) { mutableStateOf(existing?.title.orEmpty()) }
    var notes by remember(existing?.id) { mutableStateOf(existing?.notes.orEmpty()) }
    var dateInput by remember(existing?.id, defaultDayKey) {
        mutableStateOf(FinoraSavingsEngine.formatEpochDate(initialEpoch, "yyyy-MM-dd", timeZone))
    }
    var leadMinutes by remember(existing?.id) { mutableLongStateOf(existing?.leadMinutes ?: 60L) }
    var enabled by remember(existing?.id) { mutableStateOf(existing?.enabled ?: true) }
    var completed by remember(existing?.id) { mutableStateOf(existing?.completed ?: false) }
    var errMsg by remember { mutableStateOf<String?>(null) }
    var submitting by remember { mutableStateOf(false) }

    AurevaModalDialog(
        title = if (existing != null) "Edit Financial Reminder" else "New Financial Reminder",
        icon = Icons.Rounded.Alarm,
        onDismiss = onDismiss,
        primaryActionLabel = if (existing != null) "Save Changes" else "Save Reminder",
        primaryLoading = submitting,
        onPrimaryAction = {
            if (submitting) return@AurevaModalDialog
            val cleanTitle = title.trim()
            if (cleanTitle.isEmpty()) {
                errMsg = "Please enter a reminder title."
                return@AurevaModalDialog
            }
            val parsedEpoch = FinoraSavingsEngine.parseStrictDateEpochMs(dateInput, timeZone)
            if (parsedEpoch == null) {
                errMsg = "Enter a valid date (YYYY-MM-DD, e.g., 2026-12-31)."
                return@AurevaModalDialog
            }
            submitting = true
            onSave(
                ReminderDraft(
                    id = existing?.id,
                    title = cleanTitle,
                    notes = notes.trim().ifBlank { null },
                    dueEpochMs = parsedEpoch,
                    leadMinutes = leadMinutes,
                    enabled = enabled,
                    completed = completed
                )
            ) { err ->
                submitting = false
                if (err == null) onDismiss() else errMsg = err
            }
        },
        secondaryActionLabel = "Cancel",
        onSecondaryAction = onDismiss
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(AurevaSpacing.sm)
        ) {
            AurevaTextField(
                value = title,
                onValueChange = { title = it.take(120); errMsg = null },
                label = "Title *",
                placeholder = "e.g., Pay quarterly advance tax",
                testTag = "calendar_reminder_title_input"
            )
            AurevaTextField(
                value = dateInput,
                onValueChange = { dateInput = it.take(20); errMsg = null },
                label = "Due Date (YYYY-MM-DD) *",
                placeholder = "2026-12-31",
                errorText = errMsg,
                testTag = "calendar_reminder_date_input"
            )
            Text("Notify Timing", style = MaterialTheme.typography.labelMedium, color = extended.textSecondary)
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf("On time" to 0L, "1 hr early" to 60L, "1 day early" to 1440L).forEach { (label, mins) ->
                    FilterChip(
                        selected = leadMinutes == mins,
                        onClick = { leadMinutes = mins },
                        label = { Text(label) }
                    )
                }
            }
            AurevaTextField(
                value = notes,
                onValueChange = { notes = it.take(300) },
                label = "Notes (Optional)",
                placeholder = "Account or reference details",
                testTag = "calendar_reminder_notes_input"
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Reminder Alerts Enabled", style = MaterialTheme.typography.bodyMedium, color = extended.textPrimary)
                Switch(checked = enabled, onCheckedChange = { enabled = it })
            }
            if (existing != null) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Mark Completed", style = MaterialTheme.typography.bodyMedium, color = extended.textPrimary)
                    Switch(checked = completed, onCheckedChange = { completed = it })
                }
                if (onDelete != null) {
                    AurevaButton(
                        text = "Delete Reminder",
                        onClick = {
                            onDelete(existing)
                            onDismiss()
                        },
                        variant = AurevaButtonVariant.DESTRUCTIVE,
                        size = AurevaButtonSize.SMALL,
                        leadingIcon = Icons.Rounded.DeleteOutline,
                        modifier = Modifier.fillMaxWidth(),
                        testTag = "calendar_delete_reminder_button"
                    )
                }
            }
        }
    }
}

@Composable
internal fun RecurringMarkPaidDialog(
    payment: RecurringPaymentDoc,
    accounts: List<AccountDoc>,
    prefs: UserUiPreferences,
    onDismiss: () -> Unit,
    onOpenRecurringSchedule: () -> Unit,
    onConfirmMarkPaid: (RecurringPaymentDoc, AccountDoc?, (String?) -> Unit) -> Unit
) {
    val extended = LocalAurevaColors.current
    val tz = remember(prefs.timeZoneId) { TimeZone.getTimeZone(prefs.resolvedTimeZoneId()) }
    val matchingAccounts = remember(accounts, payment.currency) {
        accounts.filter { it.currency.equals(payment.currency, ignoreCase = true) }
    }
    var selectedAccount by remember(matchingAccounts) { mutableStateOf(matchingAccounts.firstOrNull()) }
    var recordExpenseTx by remember(matchingAccounts) { mutableStateOf(matchingAccounts.isNotEmpty()) }
    var errMsg by remember { mutableStateOf<String?>(null) }
    var submitting by remember { mutableStateOf(false) }

    AurevaModalDialog(
        title = "Confirm Recurring Payment",
        subtitle = payment.name,
        icon = Icons.Rounded.Repeat,
        onDismiss = onDismiss,
        primaryActionLabel = "Confirm Paid",
        primaryLoading = submitting,
        onPrimaryAction = {
            if (submitting) return@AurevaModalDialog
            if (recordExpenseTx && selectedAccount == null) {
                errMsg = "Select a ${payment.currency} account or turn off transaction recording."
                return@AurevaModalDialog
            }
            submitting = true
            onConfirmMarkPaid(payment, if (recordExpenseTx) selectedAccount else null) { err ->
                submitting = false
                if (err == null) onDismiss() else errMsg = err
            }
        },
        secondaryActionLabel = "Manage Schedule",
        onSecondaryAction = {
            onDismiss()
            onOpenRecurringSchedule()
        }
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(AurevaSpacing.sm)) {
            val formattedAmt = formatGoalMoney(payment.amountMinor, payment.currency, prefs)
            val dueStr = FinoraSavingsEngine.formatEpochDate(payment.nextDueEpochMs, prefs.dateFormatPattern, tz)
            Text(
                text = "Mark $formattedAmt (${payment.resolvedFrequency().label}, due $dueStr) as paid and advance next due date.",
                style = MaterialTheme.typography.bodySmall,
                color = extended.textSecondary
            )
            if (matchingAccounts.isNotEmpty()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Record expense transaction", style = MaterialTheme.typography.bodyMedium, color = extended.textPrimary)
                    Switch(checked = recordExpenseTx, onCheckedChange = { recordExpenseTx = it; errMsg = null })
                }
                if (recordExpenseTx) {
                    AurevaFilterChips(
                        options = matchingAccounts.map { it.name },
                        selectedOption = selectedAccount?.name ?: matchingAccounts.first().name,
                        onSelect = { name -> selectedAccount = matchingAccounts.firstOrNull { it.name == name } }
                    )
                }
            }
            if (!errMsg.isNullOrBlank()) {
                Text(errMsg!!, style = MaterialTheme.typography.bodySmall, color = extended.destructive)
            }
        }
    }
}
