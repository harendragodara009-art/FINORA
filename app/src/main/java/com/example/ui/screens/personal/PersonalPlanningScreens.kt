package com.example.ui.screens.personal

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import com.example.ui.icons.Archive
import com.example.ui.icons.CalendarMonth
import androidx.compose.material.icons.rounded.CheckCircle
import com.example.ui.icons.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Info
import com.example.ui.icons.Insights
import com.example.ui.icons.NotificationsActive
import com.example.ui.icons.PauseCircleOutline
import com.example.ui.icons.PictureAsPdf
import com.example.ui.icons.PieChart
import com.example.ui.icons.PlayCircleOutline
import com.example.ui.icons.ReceiptLong
import com.example.ui.icons.Repeat
import com.example.ui.icons.Savings
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import java.math.BigDecimal
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import com.example.core.domain.FinoraAnalyticsEngine
import com.example.core.domain.FinoraDomainEngine
import com.example.core.domain.FinoraFamilyEngine
import com.example.core.domain.FinoraSavingsEngine
import com.example.core.validation.FinoraFormValidator
import com.example.core.firebase.AccountDoc
import com.example.core.firebase.BudgetDoc
import com.example.core.firebase.BudgetStatus
import com.example.core.firebase.DebtOrBillDoc
import com.example.core.firebase.KhataEntryDoc
import com.example.core.firebase.RecurringFrequency
import com.example.core.firebase.RecurringPaymentDoc
import com.example.core.firebase.SavingsGoalDoc
import com.example.core.firebase.TransactionDoc
import com.example.core.localization.CountryRegionCatalog
import com.example.core.localization.DateFormatPattern
import com.example.core.localization.LocalAppStrings
import com.example.core.money.MoneyAmount
import com.example.core.preferences.UserUiPreferences
import com.example.ui.components.AurevaButton
import com.example.ui.components.AurevaButtonSize
import com.example.ui.components.AurevaButtonVariant
import com.example.ui.components.AurevaFilterChips
import com.example.ui.components.AurevaModalDialog
import com.example.ui.components.AurevaSearchField
import com.example.ui.components.AurevaTextField
import com.example.ui.components.EditorialDestructiveConfirmDialog
import com.example.ui.components.EditorialEmptyState
import com.example.ui.components.EditorialLedgerSection
import com.example.ui.components.EditorialListRow
import com.example.ui.components.EditorialMetricItem
import com.example.ui.components.EditorialMetricStrip
import com.example.ui.components.EditorialPageHeader
import com.example.ui.components.EditorialSectionHeader
import com.example.ui.components.FinoraCashflowComparisonChart
import com.example.ui.components.FinoraExpenseRingGraphic
import com.example.ui.components.NoticeBanner
import com.example.ui.components.RealBudgetProgressBar
import com.example.ui.components.RealCategoryBreakdownView
import com.example.ui.components.StatusPill
import com.example.ui.components.StatusPillTone
import com.example.ui.theme.FinancialTextStyles
import com.example.ui.tokens.AurevaSpacing
import com.example.ui.tokens.LocalAurevaColors

@Composable
fun RecurringPaymentsScreen(
    transactions: List<TransactionDoc>,
    onAddRecurringExpense: () -> Unit,
    onOpenDetail: (String) -> Unit,
    onBack: () -> Unit,
    recurringPayments: List<RecurringPaymentDoc> = emptyList(),
    currency: String = "INR",
    canWrite: Boolean = true,
    prefs: UserUiPreferences = UserUiPreferences(),
    onAddRecurringPayment: ((
        name: String,
        amountInput: String,
        category: String,
        frequency: RecurringFrequency,
        nextDueEpochMs: Long,
        reminderEnabled: Boolean,
        notes: String?,
        onResult: (String?) -> Unit
    ) -> Unit)? = null,
    onUpdateRecurringPayment: ((
        payment: RecurringPaymentDoc,
        name: String,
        amountInput: String,
        category: String,
        frequency: RecurringFrequency,
        nextDueEpochMs: Long,
        reminderEnabled: Boolean,
        active: Boolean,
        notes: String?,
        onResult: (String?) -> Unit
    ) -> Unit)? = null,
    onToggleActive: ((RecurringPaymentDoc) -> Unit)? = null,
    onDeleteRecurringPayment: ((RecurringPaymentDoc) -> Unit)? = null,
    onSendReminder: ((RecurringPaymentDoc) -> Unit)? = null
) {
    val extended = LocalAurevaColors.current
    val resolvedTz = remember(prefs.timeZoneId) {
        if (prefs.timeZoneId.isBlank()) TimeZone.getDefault() else TimeZone.getTimeZone(prefs.timeZoneId)
    }
    val datePattern = remember(prefs.dateFormatPattern) {
        DateFormatPattern.fromCodeOrPattern(prefs.dateFormatPattern).pattern
    }
    val isoFormatter = remember(resolvedTz) {
        SimpleDateFormat("yyyy-MM-dd", Locale.ENGLISH).apply { timeZone = resolvedTz }
    }

    var showEditorDialog by remember { mutableStateOf(false) }
    var editingDoc by remember { mutableStateOf<RecurringPaymentDoc?>(null) }
    var formName by remember { mutableStateOf("") }
    var formAmount by remember { mutableStateOf("") }
    var formCategory by remember { mutableStateOf("Subscriptions") }
    var formFrequency by remember { mutableStateOf(RecurringFrequency.MONTHLY) }
    var formDueDateIso by remember { mutableStateOf(isoFormatter.format(Date(System.currentTimeMillis() + 7L * 86_400_000L))) }
    var formReminderEnabled by remember { mutableStateOf(true) }
    var formNotes by remember { mutableStateOf("") }
    var formErr by remember { mutableStateOf<String?>(null) }
    var formSubmitting by remember { mutableStateOf(false) }
    var pendingDelete by remember { mutableStateOf<RecurringPaymentDoc?>(null) }

    fun openAddForm() {
        editingDoc = null
        formName = ""
        formAmount = ""
        formCategory = "Subscriptions"
        formFrequency = RecurringFrequency.MONTHLY
        formDueDateIso = isoFormatter.format(Date(System.currentTimeMillis() + 7L * 86_400_000L))
        formReminderEnabled = true
        formNotes = ""
        formErr = null
        showEditorDialog = true
    }

    fun openEditForm(doc: RecurringPaymentDoc) {
        editingDoc = doc
        formName = doc.name
        val factor = when (com.example.core.localization.CountryRegionCatalog.currencyScale(doc.currency)) {
            0 -> 1.0
            3 -> 1000.0
            else -> 100.0
        }
        formAmount = if (factor == 1.0) doc.amountMinor.toString() else String.format(Locale.ENGLISH, "%.2f", doc.amountMinor / factor)
        formCategory = doc.category
        formFrequency = doc.resolvedFrequency()
        formDueDateIso = isoFormatter.format(Date(doc.nextDueEpochMs.coerceAtLeast(System.currentTimeMillis())))
        formReminderEnabled = doc.reminderEnabled
        formNotes = doc.notes.orEmpty()
        formErr = null
        showEditorDialog = true
    }

    if (pendingDelete != null && onDeleteRecurringPayment != null) {
        val target = pendingDelete!!
        EditorialDestructiveConfirmDialog(
            title = "Delete Recurring Schedule?",
            message = "Removes '${target.name}' from recurring reminders. Past ledger entries stay untouched.",
            onConfirm = {
                pendingDelete = null
                onDeleteRecurringPayment(target)
            },
            onDismiss = { pendingDelete = null }
        )
    }

    if (showEditorDialog) {
        AurevaModalDialog(
            title = if (editingDoc == null) "Add Manual Recurring Schedule" else "Edit Recurring Schedule",
            subtitle = "Manual reminders only — never auto-debits accounts",
            icon = Icons.Rounded.Repeat,
            onDismiss = { showEditorDialog = false },
            primaryActionLabel = if (editingDoc == null) "Save Schedule" else "Update",
            primaryLoading = formSubmitting,
            onPrimaryAction = {
                if (formSubmitting) return@AurevaModalDialog
                val dueMs = runCatching { isoFormatter.parse(formDueDateIso.trim())?.time }.getOrNull()
                if (dueMs == null) {
                    formErr = "Enter valid YYYY-MM-DD due date."
                    return@AurevaModalDialog
                }
                val targetEdit = editingDoc
                if (targetEdit == null && onAddRecurringPayment != null) {
                    formSubmitting = true
                    onAddRecurringPayment(
                        formName,
                        formAmount,
                        formCategory,
                        formFrequency,
                        dueMs,
                        formReminderEnabled,
                        formNotes
                    ) { err ->
                        formSubmitting = false
                        if (err == null) showEditorDialog = false else formErr = err
                    }
                } else if (targetEdit != null && onUpdateRecurringPayment != null) {
                    formSubmitting = true
                    onUpdateRecurringPayment(
                        targetEdit,
                        formName,
                        formAmount,
                        formCategory,
                        formFrequency,
                        dueMs,
                        formReminderEnabled,
                        targetEdit.active,
                        formNotes
                    ) { err ->
                        formSubmitting = false
                        if (err == null) showEditorDialog = false else formErr = err
                    }
                } else {
                    showEditorDialog = false
                }
            },
            secondaryActionLabel = "Cancel",
            onSecondaryAction = { showEditorDialog = false }
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(AurevaSpacing.sm)) {
                AurevaTextField(
                    value = formName,
                    onValueChange = { formName = it; formErr = null },
                    label = "Name *",
                    placeholder = "e.g., Broadband, Home Rent, SIP",
                    testTag = "recurring_name_input"
                )
                AurevaTextField(
                    value = formAmount,
                    onValueChange = { formAmount = it; formErr = null },
                    label = "Amount ($currency) *",
                    placeholder = "0.00",
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    errorText = formErr,
                    testTag = "recurring_amount_input"
                )
                Text("Category", style = MaterialTheme.typography.labelMedium, color = extended.textSecondary)
                AurevaFilterChips(
                    options = listOf("Subscriptions", "Housing & Rent", "Utilities & Bills", "Health & Medical", "Other"),
                    selectedOption = formCategory,
                    onSelect = { formCategory = it }
                )
                Text("Frequency", style = MaterialTheme.typography.labelMedium, color = extended.textSecondary)
                AurevaFilterChips(
                    options = RecurringFrequency.entries.map { it.label },
                    selectedOption = formFrequency.label,
                    onSelect = { label ->
                        formFrequency = RecurringFrequency.entries.first { it.label == label }
                    }
                )
                AurevaTextField(
                    value = formDueDateIso,
                    onValueChange = { formDueDateIso = it; formErr = null },
                    label = "Next Due Date (YYYY-MM-DD)",
                    placeholder = "2026-04-01",
                    testTag = "recurring_due_date_input"
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Enable due reminders", style = MaterialTheme.typography.bodyMedium, color = extended.textPrimary)
                    Switch(
                        checked = formReminderEnabled,
                        onCheckedChange = { formReminderEnabled = it },
                        modifier = Modifier.testTag("recurring_reminder_switch")
                    )
                }
                AurevaTextField(
                    value = formNotes,
                    onValueChange = { formNotes = it },
                    label = "Notes (optional)",
                    placeholder = "e.g., Paid manually via UPI",
                    testTag = "recurring_notes_input"
                )
            }
        }
    }

    val ledgerRecurring = remember(transactions) { transactions.filter { it.recurring } }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .testTag("recurring_payments_screen"),
        contentPadding = PaddingValues(AurevaSpacing.md),
        verticalArrangement = Arrangement.spacedBy(AurevaSpacing.md)
    ) {
        item {
            EditorialPageHeader(
                eyebrow = "OPTIONAL MANUAL TRACKER",
                title = "Recurring Payments",
                subtitle = "Manage manual recurring reminders (zero auto-debit or SMS scan)",
                onBack = onBack,
                trailing = if (canWrite) {
                    {
                        AurevaButton(
                            text = "Add",
                            onClick = { if (onAddRecurringPayment != null) openAddForm() else onAddRecurringExpense() },
                            size = AurevaButtonSize.SMALL,
                            leadingIcon = Icons.Rounded.Add,
                            testTag = "recurring_add_button"
                        )
                    }
                } else null
            )
        }

        item {
            NoticeBanner(
                title = "Full Manual Control",
                message = "FINORA never scans SMS/emails or creates automatic ledger charges. Schedules here only track due dates and optional reminders.",
                icon = Icons.Rounded.Info,
                tone = StatusPillTone.EMERALD
            )
        }

        item {
            EditorialSectionHeader(
                eyebrow = "SCHEDULES",
                title = "Manual Schedules (${recurringPayments.size})"
            )
        }

        if (recurringPayments.isEmpty()) {
            item {
                EditorialEmptyState(
                    title = "No recurring schedules added",
                    message = "Add rent, subscriptions, or utility reminders here when you want manual tracking.",
                    primaryActionLabel = if (canWrite && onAddRecurringPayment != null) "Add Manual Schedule" else null,
                    onPrimaryAction = if (canWrite && onAddRecurringPayment != null) ::openAddForm else null,
                    actionTestTag = "recurring_empty_add_button"
                )
            }
        } else {
            items(recurringPayments, key = { it.id }) { doc ->
                val formattedAmount = MoneyAmount(doc.amountMinor, doc.currency).formatWithConfig(
                    grouping = prefs.digitGrouping,
                    placement = prefs.currencyPlacement,
                    precisionOverride = prefs.decimalPrecision
                )
                val formattedDue = FinoraDomainEngine.formatDateWithPattern(
                    epochMs = doc.nextDueEpochMs,
                    pattern = datePattern,
                    timeZoneId = prefs.resolvedTimeZoneId()
                )
                EditorialLedgerSection(modifier = Modifier.testTag("recurring_card_${doc.id}")) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(AurevaSpacing.md),
                        verticalArrangement = Arrangement.spacedBy(AurevaSpacing.xs)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(doc.name, style = MaterialTheme.typography.titleSmall, color = extended.textPrimary)
                                Text(
                                    text = "${doc.category} • ${doc.resolvedFrequency().label} • Next: $formattedDue",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = extended.textSecondary
                                )
                            }
                            Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(formattedAmount, style = FinancialTextStyles.tableAmount, color = extended.textPrimary)
                                StatusPill(
                                    text = if (doc.active) "Active" else "Paused",
                                    tone = if (doc.active) StatusPillTone.EMERALD else StatusPillTone.NEUTRAL
                                )
                            }
                        }
                        if (!doc.notes.isNullOrBlank()) {
                            Text(doc.notes, style = MaterialTheme.typography.labelSmall, color = extended.textMuted)
                        }
                        if (canWrite) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(horizontalArrangement = Arrangement.spacedBy(AurevaSpacing.xs)) {
                                    if (onToggleActive != null) {
                                        AurevaButton(
                                            text = if (doc.active) "Pause" else "Resume",
                                            onClick = { onToggleActive(doc) },
                                            variant = AurevaButtonVariant.OUTLINE,
                                            size = AurevaButtonSize.SMALL,
                                            leadingIcon = if (doc.active) Icons.Rounded.PauseCircleOutline else Icons.Rounded.PlayCircleOutline,
                                            testTag = "recurring_toggle_${doc.id}"
                                        )
                                    }
                                    if (doc.reminderEnabled && doc.active && onSendReminder != null) {
                                        AurevaButton(
                                            text = "Remind",
                                            onClick = { onSendReminder(doc) },
                                            variant = AurevaButtonVariant.GHOST,
                                            size = AurevaButtonSize.SMALL,
                                            leadingIcon = Icons.Rounded.NotificationsActive,
                                            testTag = "recurring_remind_${doc.id}"
                                        )
                                    }
                                }
                                Row {
                                    if (onUpdateRecurringPayment != null) {
                                        IconButton(onClick = { openEditForm(doc) }) {
                                            Icon(Icons.Rounded.Edit, contentDescription = "Edit schedule", tint = extended.textSecondary)
                                        }
                                    }
                                    if (onDeleteRecurringPayment != null) {
                                        IconButton(onClick = { pendingDelete = doc }) {
                                            Icon(Icons.Rounded.DeleteOutline, contentDescription = "Delete schedule", tint = extended.destructive)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        if (ledgerRecurring.isNotEmpty()) {
            item {
                EditorialSectionHeader(
                    eyebrow = "LEDGER HISTORY",
                    title = "Marked Recurring Transactions (${ledgerRecurring.size})"
                )
                EditorialLedgerSection {
                    ledgerRecurring.forEachIndexed { idx, tx ->
                        EditorialListRow(
                            title = tx.title,
                            subtitle = "${tx.category} • ${tx.resolvedKind().label}",
                            trailingPrimary = MoneyAmount(tx.amountMinor, tx.currency).formatWithConfig(
                                grouping = prefs.digitGrouping,
                                placement = prefs.currencyPlacement
                            ),
                            showChevron = true,
                            showBottomDivider = idx < ledgerRecurring.lastIndex,
                            onClick = { onOpenDetail(tx.id) }
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun BillsAndDebtsScreen(
    isDebtTrackerMode: Boolean,
    records: List<DebtOrBillDoc>,
    canWrite: Boolean,
    onAddRecord: (String, String, String, String?, (String?) -> Unit) -> Unit,
    onMarkPaid: (DebtOrBillDoc) -> Unit,
    onDelete: (DebtOrBillDoc) -> Unit,
    onRecordPayment: ((DebtOrBillDoc, String, (String?) -> Unit) -> Unit)? = null,
    onLogReminder: ((DebtOrBillDoc) -> Unit)? = null,
    onBack: () -> Unit
) {
    val extended = LocalAurevaColors.current
    val filtered = remember(records, isDebtTrackerMode) {
        if (isDebtTrackerMode) records.filter { it.recordType == "LOAN" || it.recordType == "CREDIT_DUE" }
        else records.filter { it.recordType == "BILL_REMINDER" }
    }

    var showDialog by remember { mutableStateOf(false) }
    var title by remember { mutableStateOf("") }
    var amount by remember { mutableStateOf("") }
    var dueDate by remember { mutableStateOf("") }
    var debtType by remember { mutableStateOf(if (isDebtTrackerMode) "LOAN" else "BILL_REMINDER") }
    var errMsg by remember { mutableStateOf<String?>(null) }
    var submittingAdd by remember { mutableStateOf(false) }

    var activePaymentRecord by remember { mutableStateOf<DebtOrBillDoc?>(null) }
    var paymentAmount by remember { mutableStateOf("") }
    var paymentErr by remember { mutableStateOf<String?>(null) }
    var submittingPayment by remember { mutableStateOf(false) }
    var pendingDeleteRecord by remember { mutableStateOf<DebtOrBillDoc?>(null) }

    if (pendingDeleteRecord != null) {
        val target = pendingDeleteRecord!!
        EditorialDestructiveConfirmDialog(
            title = if (isDebtTrackerMode) "Delete Debt Record?" else "Delete Bill Reminder?",
            message = "This permanently removes '${target.title}' from your workspace ledger.",
            onConfirm = {
                pendingDeleteRecord = null
                onDelete(target)
            },
            onDismiss = { pendingDeleteRecord = null }
        )
    }

    if (activePaymentRecord != null && onRecordPayment != null) {
        val rec = activePaymentRecord!!
        AurevaModalDialog(
            title = "Record Partial Payment",
            subtitle = "${rec.title} • Remaining: ${MoneyAmount(rec.remainingMinor, rec.currency).format()}",
            icon = Icons.Rounded.ReceiptLong,
            onDismiss = { activePaymentRecord = null },
            primaryActionLabel = "Apply Payment",
            primaryLoading = submittingPayment,
            onPrimaryAction = {
                if (submittingPayment) return@AurevaModalDialog
                submittingPayment = true
                onRecordPayment(rec, paymentAmount) { err ->
                    submittingPayment = false
                    if (err == null) {
                        activePaymentRecord = null
                        paymentAmount = ""
                        paymentErr = null
                    } else paymentErr = err
                }
            },
            secondaryActionLabel = "Cancel",
            onSecondaryAction = { activePaymentRecord = null }
        ) {
            AurevaTextField(
                value = paymentAmount,
                onValueChange = { paymentAmount = it; paymentErr = null },
                label = "Payment Amount (${rec.currency}) *",
                placeholder = "0.00",
                errorText = paymentErr,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                testTag = "partial_payment_amount_input"
            )
        }
    }

    if (showDialog) {
        AurevaModalDialog(
            title = if (isDebtTrackerMode) "Add Loan or Credit Due" else "Add Bill Reminder",
            icon = Icons.Rounded.ReceiptLong,
            onDismiss = { showDialog = false },
            primaryActionLabel = "Save",
            primaryLoading = submittingAdd,
            onPrimaryAction = {
                if (submittingAdd) return@AurevaModalDialog
                submittingAdd = true
                onAddRecord(title, debtType, amount, dueDate) { err ->
                    submittingAdd = false
                    if (err == null) {
                        showDialog = false
                        title = ""
                        amount = ""
                        dueDate = ""
                        errMsg = null
                    } else errMsg = err
                }
            },
            secondaryActionLabel = "Cancel",
            onSecondaryAction = { showDialog = false }
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(AurevaSpacing.sm)) {
                if (isDebtTrackerMode) {
                    AurevaFilterChips(
                        options = listOf("LOAN", "CREDIT_DUE"),
                        selectedOption = debtType,
                        onSelect = { debtType = it }
                    )
                }
                AurevaTextField(
                    value = title,
                    onValueChange = { title = it; errMsg = null },
                    label = "Title *",
                    placeholder = if (isDebtTrackerMode) "e.g., Home Loan EMI" else "e.g., Electricity Bill"
                )
                AurevaTextField(
                    value = amount,
                    onValueChange = { amount = it; errMsg = null },
                    label = "Amount *",
                    placeholder = "0.00",
                    errorText = errMsg,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal)
                )
                AurevaTextField(
                    value = dueDate,
                    onValueChange = { dueDate = it.take(40) },
                    label = "Due Date (Optional)",
                    placeholder = "e.g., 5th of every month"
                )
            }
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(AurevaSpacing.md),
        verticalArrangement = Arrangement.spacedBy(AurevaSpacing.md)
    ) {
        item {
            EditorialPageHeader(
                eyebrow = "PERSONAL FINANCE",
                title = if (isDebtTrackerMode) "Debt Tracker" else "Bills & Reminders",
                subtitle = if (filtered.isEmpty()) "No records yet" else "${filtered.size} tracked item(s)",
                onBack = onBack,
                trailing = if (canWrite) {
                    {
                        AurevaButton(
                            text = "Add",
                            onClick = { showDialog = true },
                            size = AurevaButtonSize.SMALL,
                            leadingIcon = Icons.Rounded.Add
                        )
                    }
                } else null
            )
        }

        if (filtered.isEmpty()) {
            item {
                EditorialEmptyState(
                    title = if (isDebtTrackerMode) "No debts tracked" else "No bills scheduled yet",
                    message = if (isDebtTrackerMode) {
                        "Track real loans, EMIs, and credit dues to reflect accurate liabilities in your Net Worth."
                    } else {
                        "Add upcoming utility, rent, or subscription bills to stay ahead of due dates."
                    },
                    primaryActionLabel = if (canWrite) (if (isDebtTrackerMode) "Add Debt" else "Add Bill Reminder") else null,
                    onPrimaryAction = if (canWrite) ({ showDialog = true }) else null
                )
            }
        } else {
            item {
                EditorialLedgerSection {
                    filtered.forEachIndexed { idx, rec ->
                        Column(modifier = Modifier.padding(AurevaSpacing.md)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(rec.title, style = MaterialTheme.typography.titleSmall, color = extended.textPrimary)
                                    Text(
                                        text = listOfNotNull(rec.recordType.replace("_", " "), rec.dueDateLabel).joinToString(" • "),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = extended.textSecondary
                                    )
                                }
                                Column(horizontalAlignment = Alignment.End) {
                                    Text(
                                        text = MoneyAmount(rec.remainingMinor, rec.currency).format(),
                                        style = FinancialTextStyles.tableAmount,
                                        color = if (rec.status == "PAID") extended.positive else extended.textPrimary
                                    )
                                    StatusPill(
                                        text = rec.status,
                                        tone = if (rec.status == "PAID") StatusPillTone.EMERALD else StatusPillTone.GOLD
                                    )
                                }
                            }
                            if (canWrite) {
                                Spacer(modifier = Modifier.height(AurevaSpacing.xs))
                                Row(horizontalArrangement = Arrangement.spacedBy(AurevaSpacing.xs)) {
                                    if (rec.status != "PAID") {
                                        if (onRecordPayment != null) {
                                            AurevaButton(
                                                text = "Pay Partial",
                                                onClick = {
                                                    activePaymentRecord = rec
                                                    paymentAmount = ""
                                                    paymentErr = null
                                                },
                                                variant = AurevaButtonVariant.OUTLINE,
                                                size = AurevaButtonSize.SMALL
                                            )
                                        }
                                        AurevaButton(
                                            text = "Mark Paid",
                                            onClick = { onMarkPaid(rec) },
                                            variant = AurevaButtonVariant.OUTLINE,
                                            size = AurevaButtonSize.SMALL,
                                            leadingIcon = Icons.Rounded.CheckCircle
                                        )
                                        if (onLogReminder != null) {
                                            AurevaButton(
                                                text = "Remind",
                                                onClick = { onLogReminder(rec) },
                                                variant = AurevaButtonVariant.GHOST,
                                                size = AurevaButtonSize.SMALL,
                                                leadingIcon = Icons.Rounded.NotificationsActive
                                            )
                                        }
                                    }
                                    IconButton(onClick = { pendingDeleteRecord = rec }) {
                                        Icon(
                                            imageVector = Icons.Rounded.DeleteOutline,
                                            contentDescription = "Delete record",
                                            tint = extended.destructive
                                        )
                                    }
                                }
                            }
                        }
                        if (idx < filtered.lastIndex) HorizontalDivider(color = extended.subtleBorder)
                    }
                }
            }
        }
    }
}

@Composable
fun SpendingCategoriesScreen(
    cashflow: FinoraDomainEngine.RealCashflowSummary,
    currency: String,
    onBack: () -> Unit
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(AurevaSpacing.md),
        verticalArrangement = Arrangement.spacedBy(AurevaSpacing.md)
    ) {
        item {
            EditorialPageHeader(
                eyebrow = "PERSONAL FINANCE",
                title = "Spending Categories",
                subtitle = "Predefined categories paired with your real recorded spend",
                onBack = onBack
            )
        }
        item {
            EditorialSectionHeader(eyebrow = "EXPENSE CATEGORIES", title = "Tracked Categories")
            EditorialLedgerSection {
                FinoraDomainEngine.expenseCategories.forEachIndexed { idx, cat ->
                    val spent = cashflow.categorySpendMinor[cat] ?: 0L
                    EditorialListRow(
                        title = cat,
                        subtitle = if (spent > 0L) "Recorded real spend" else "No spend recorded yet",
                        trailingPrimary = if (spent > 0L) MoneyAmount(spent, currency).format() else "—",
                        showBottomDivider = idx < FinoraDomainEngine.expenseCategories.lastIndex
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun BudgetsScreen(
    budgets: List<BudgetDoc>,
    cashflow: FinoraDomainEngine.RealCashflowSummary,
    canWrite: Boolean,
    onAddBudget: (String, String, String, (String?) -> Unit) -> Unit,
    onUpdateBudget: (BudgetDoc, String, String, String, (String?) -> Unit) -> Unit = { _, _, _, _, cb -> cb(null) },
    onDeleteBudget: (BudgetDoc) -> Unit,
    onBack: () -> Unit,
    transactions: List<TransactionDoc> = emptyList(),
    prefs: UserUiPreferences = UserUiPreferences(),
    workspaceCurrency: String = prefs.primaryCurrency,
    isFamilyMode: Boolean = false,
    onAddRichBudget: ((name: String?, category: String, limitInput: String, period: String, startEpochMs: Long?, endEpochMs: Long?, notes: String?, onResult: (String?) -> Unit) -> Unit)? = null,
    onUpdateRichBudget: ((BudgetDoc, String?, String, String, String, BudgetStatus, Long?, Long?, String?, (String?) -> Unit) -> Unit)? = null,
    onUpdateBudgetStatus: ((BudgetDoc, BudgetStatus) -> Unit)? = null
) {
    val extended = LocalAurevaColors.current
    val strings = LocalAppStrings.current
    val tz = remember(prefs.timeZoneId) { TimeZone.getTimeZone(prefs.resolvedTimeZoneId()) }
    val isoFormatter = remember(tz) {
        SimpleDateFormat("yyyy-MM-dd", Locale.ENGLISH).apply { timeZone = tz }
    }

    var statusFilter by remember { mutableStateOf("Active") }
    var showAdd by remember { mutableStateOf(false) }
    var editingBudget by remember { mutableStateOf<BudgetDoc?>(null) }
    var budgetName by remember { mutableStateOf("") }
    var category by remember { mutableStateOf(FinoraDomainEngine.expenseCategories.first()) }
    var limitInput by remember { mutableStateOf("") }
    var period by remember { mutableStateOf("MONTHLY") }
    var startDateInput by remember { mutableStateOf("") }
    var endDateInput by remember { mutableStateOf("") }
    var notesInput by remember { mutableStateOf("") }
    var categoryError by remember { mutableStateOf<String?>(null) }
    var limitError by remember { mutableStateOf<String?>(null) }
    var startDateError by remember { mutableStateOf<String?>(null) }
    var endDateError by remember { mutableStateOf<String?>(null) }
    var errMsg by remember { mutableStateOf<String?>(null) }
    var submitting by remember { mutableStateOf(false) }
    var pendingDeleteBudget by remember { mutableStateOf<BudgetDoc?>(null) }

    val utilizationsById = remember(budgets, transactions, workspaceCurrency, cashflow, tz) {
        if (transactions.isNotEmpty()) {
            FinoraFamilyEngine.computeBudgetUtilizations(
                budgets = budgets,
                transactions = transactions,
                workspaceCurrency = workspaceCurrency,
                timeZone = tz
            ).associateBy { it.budget.id }
        } else {
            budgets.associate { b ->
                val spent = cashflow.categorySpendMinor[b.category] ?: 0L
                val rem = (b.limitMinor - spent).coerceAtLeast(0L)
                val frac = if (b.limitMinor > 0L) (spent.toFloat() / b.limitMinor.toFloat()) else 0f
                val pct = (frac * 100f).toInt().coerceAtLeast(0)
                b.id to FinoraFamilyEngine.BudgetUtilizationItem(
                    budget = b,
                    spentMinor = spent,
                    remainingMinor = rem,
                    progressFraction = frac.coerceIn(0f, 1f),
                    percentUsed = pct,
                    isOverBudget = spent > b.limitMinor,
                    isWarning = spent <= b.limitMinor && pct >= 80
                )
            }
        }
    }

    val filteredBudgets = remember(budgets, statusFilter) {
        when (statusFilter) {
            "Active" -> budgets.filter { it.resolvedStatus() == BudgetStatus.ACTIVE }
            "Paused" -> budgets.filter { it.resolvedStatus() == BudgetStatus.PAUSED }
            "Archived" -> budgets.filter { it.resolvedStatus() == BudgetStatus.ARCHIVED }
            else -> budgets
        }
    }

    fun formatMajorForEdit(minor: Long, curr: String): String {
        val scale = CountryRegionCatalog.currencyScale(curr)
        return BigDecimal.valueOf(minor).movePointLeft(scale).stripTrailingZeros().toPlainString()
    }

    fun resetForm() {
        budgetName = ""
        category = FinoraDomainEngine.expenseCategories.first()
        limitInput = ""
        period = "MONTHLY"
        startDateInput = ""
        endDateInput = ""
        notesInput = ""
        categoryError = null
        limitError = null
        startDateError = null
        endDateError = null
        errMsg = null
    }

    if (pendingDeleteBudget != null) {
        val target = pendingDeleteBudget!!
        EditorialDestructiveConfirmDialog(
            title = "Delete Budget?",
            message = "This removes '${target.resolvedTitle()}' (${target.period}) from your workspace.",
            onConfirm = {
                pendingDeleteBudget = null
                onDeleteBudget(target)
            },
            onDismiss = { pendingDeleteBudget = null }
        )
    }

    if (showAdd || editingBudget != null) {
        val isEditing = editingBudget != null
        AurevaModalDialog(
            title = if (isEditing) "Edit Budget" else if (isFamilyMode) "Create Family Budget" else "Create Budget",
            icon = Icons.Rounded.PieChart,
            onDismiss = { showAdd = false; editingBudget = null },
            primaryActionLabel = if (isEditing) "Update Budget" else "Save Budget",
            primaryLoading = submitting,
            onPrimaryAction = {
                if (submitting) return@AurevaModalDialog
                val validation = FinoraFormValidator.validateBudgetForm(
                    category = category,
                    limitInput = limitInput,
                    currency = editingBudget?.currency ?: workspaceCurrency
                )
                categoryError = validation.categoryError
                limitError = validation.limitError
                startDateError = null
                endDateError = null
                errMsg = null
                if (!validation.isValid) {
                    return@AurevaModalDialog
                }
                val startEpoch = startDateInput.trim().takeIf { it.isNotEmpty() }?.let { raw ->
                    val parsed = FinoraSavingsEngine.parseStrictDateEpochMs(raw, tz)
                    if (parsed == null) {
                        startDateError = "Start date must use YYYY-MM-DD."
                        return@AurevaModalDialog
                    }
                    parsed
                }
                val endEpoch = endDateInput.trim().takeIf { it.isNotEmpty() }?.let { raw ->
                    val parsed = FinoraSavingsEngine.parseStrictDateEpochMs(raw, tz)
                    if (parsed == null) {
                        endDateError = "End date must use YYYY-MM-DD."
                        return@AurevaModalDialog
                    }
                    parsed + 86_399_999L
                }
                if (startEpoch != null && endEpoch != null && endEpoch < startEpoch) {
                    endDateError = "End date cannot be earlier than start date."
                    return@AurevaModalDialog
                }

                submitting = true
                if (isEditing) {
                    val target = editingBudget!!
                    if (onUpdateRichBudget != null) {
                        onUpdateRichBudget(
                            target,
                            budgetName.trim().ifBlank { null },
                            category,
                            limitInput,
                            period,
                            target.resolvedStatus(),
                            startEpoch,
                            endEpoch,
                            notesInput.trim().ifBlank { null }
                        ) { err ->
                            submitting = false
                            if (err == null) {
                                editingBudget = null
                                resetForm()
                            } else errMsg = err
                        }
                    } else {
                        onUpdateBudget(target, category, limitInput, period) { err ->
                            submitting = false
                            if (err == null) {
                                editingBudget = null
                                resetForm()
                            } else errMsg = err
                        }
                    }
                } else {
                    if (onAddRichBudget != null) {
                        onAddRichBudget(
                            budgetName.trim().ifBlank { null },
                            category,
                            limitInput,
                            period,
                            startEpoch,
                            endEpoch,
                            notesInput.trim().ifBlank { null }
                        ) { err ->
                            submitting = false
                            if (err == null) {
                                showAdd = false
                                resetForm()
                            } else errMsg = err
                        }
                    } else {
                        onAddBudget(category, limitInput, period) { err ->
                            submitting = false
                            if (err == null) {
                                showAdd = false
                                resetForm()
                            } else errMsg = err
                        }
                    }
                }
            },
            secondaryActionLabel = "Cancel",
            onSecondaryAction = { showAdd = false; editingBudget = null }
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(AurevaSpacing.sm)) {
                AurevaTextField(
                    value = budgetName,
                    onValueChange = { budgetName = it.take(80); errMsg = null },
                    label = "Budget Name / Title (Optional)",
                    placeholder = if (isFamilyMode) "e.g., Household Groceries" else "e.g., Monthly Food",
                    testTag = "budget_name_input"
                )
                Text("Category *", style = MaterialTheme.typography.labelMedium, color = extended.textSecondary)
                AurevaFilterChips(
                    options = FinoraDomainEngine.expenseCategories,
                    selectedOption = category,
                    onSelect = { category = it; categoryError = null }
                )
                if (!categoryError.isNullOrBlank()) {
                    Text(
                        text = categoryError.orEmpty(),
                        style = MaterialTheme.typography.bodySmall,
                        color = extended.destructive,
                        modifier = Modifier.testTag("budget_category_error")
                    )
                }
                AurevaTextField(
                    value = limitInput,
                    onValueChange = { limitInput = it; limitError = null; errMsg = null },
                    label = "Budget Limit (${editingBudget?.currency ?: workspaceCurrency}) *",
                    placeholder = "e.g., 10000",
                    errorText = limitError ?: errMsg,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    testTag = "budget_limit_input"
                )
                AurevaFilterChips(
                    options = listOf("MONTHLY", "WEEKLY"),
                    selectedOption = period,
                    onSelect = { period = it }
                )
                if (onAddRichBudget != null || onUpdateRichBudget != null) {
                    Row(horizontalArrangement = Arrangement.spacedBy(AurevaSpacing.xs)) {
                        AurevaTextField(
                            value = startDateInput,
                            onValueChange = { startDateInput = it; startDateError = null; errMsg = null },
                            label = "Start (YYYY-MM-DD)",
                            placeholder = "Optional",
                            errorText = startDateError,
                            modifier = Modifier.weight(1f),
                            testTag = "budget_start_input"
                        )
                        AurevaTextField(
                            value = endDateInput,
                            onValueChange = { endDateInput = it; endDateError = null; errMsg = null },
                            label = "End (YYYY-MM-DD)",
                            placeholder = "Optional",
                            errorText = endDateError,
                            modifier = Modifier.weight(1f),
                            testTag = "budget_end_input"
                        )
                    }
                    AurevaTextField(
                        value = notesInput,
                        onValueChange = { notesInput = it.take(240) },
                        label = "Notes (Optional)",
                        placeholder = "Scope or family guideline",
                        testTag = "budget_notes_input"
                    )
                }
            }
        }
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .testTag("budgets_screen"),
        contentPadding = PaddingValues(AurevaSpacing.md),
        verticalArrangement = Arrangement.spacedBy(AurevaSpacing.md)
    ) {
        item {
            EditorialPageHeader(
                eyebrow = if (isFamilyMode) strings["family.eyebrow"] else "PLANNING",
                title = if (isFamilyMode) strings["family.budgets_title"] else strings["nav.budgets"],
                subtitle = if (isFamilyMode) {
                    "Isolated household limits ($workspaceCurrency) excluding transfers & net of refunds"
                } else {
                    "Compare category limits against real recorded expenses"
                },
                onBack = onBack,
                trailing = if (canWrite) {
                    {
                        AurevaButton(
                            text = "New Budget",
                            onClick = { resetForm(); showAdd = true },
                            size = AurevaButtonSize.SMALL,
                            leadingIcon = Icons.Rounded.Add,
                            testTag = "budgets_add_button"
                        )
                    }
                } else null
            )
        }

        if (budgets.isNotEmpty()) {
            item {
                AurevaFilterChips(
                    options = listOf("Active", "Paused", "Archived", "All"),
                    selectedOption = statusFilter,
                    onSelect = { statusFilter = it }
                )
            }
        }

        if (filteredBudgets.isEmpty()) {
            item {
                EditorialEmptyState(
                    title = if (budgets.isEmpty()) "Create your first budget" else "No $statusFilter budgets",
                    message = "Set monthly or weekly spending limits per category. Progress updates live from real expense transactions.",
                    primaryActionLabel = if (canWrite && budgets.isEmpty()) "Create Budget" else null,
                    onPrimaryAction = if (canWrite && budgets.isEmpty()) ({ resetForm(); showAdd = true }) else null
                )
            }
        } else {
            item {
                EditorialLedgerSection {
                    filteredBudgets.forEachIndexed { idx, budget ->
                        val util = utilizationsById[budget.id]
                        val spent = util?.spentMinor ?: (cashflow.categorySpendMinor[budget.category] ?: 0L)
                        val bStatus = budget.resolvedStatus()
                        val spentLabel = MoneyAmount(spent, budget.currency).formatWithConfig(
                            grouping = prefs.digitGrouping,
                            placement = prefs.currencyPlacement,
                            precisionOverride = CountryRegionCatalog.currencyScale(budget.currency)
                        )
                        val limitLabel = MoneyAmount(budget.limitMinor, budget.currency).formatWithConfig(
                            grouping = prefs.digitGrouping,
                            placement = prefs.currencyPlacement,
                            precisionOverride = CountryRegionCatalog.currencyScale(budget.currency)
                        )
                        val dateWindowText = if (budget.startDateEpochMs != null || budget.endDateEpochMs != null) {
                            val sTxt = budget.startDateEpochMs?.let {
                                FinoraDomainEngine.formatDateWithPattern(it, prefs.dateFormatPattern, prefs.resolvedTimeZoneId())
                            } ?: "Start"
                            val eTxt = budget.endDateEpochMs?.let {
                                FinoraDomainEngine.formatDateWithPattern(it, prefs.dateFormatPattern, prefs.resolvedTimeZoneId())
                            } ?: "Ongoing"
                            "$sTxt – $eTxt"
                        } else null

                        Column(modifier = Modifier.padding(AurevaSpacing.md)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.Top
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(AurevaSpacing.xs)
                                    ) {
                                        Text(
                                            budget.resolvedTitle(),
                                            style = MaterialTheme.typography.titleSmall,
                                            color = extended.textPrimary
                                        )
                                        if (bStatus != BudgetStatus.ACTIVE) {
                                            StatusPill(
                                                text = bStatus.label,
                                                tone = if (bStatus == BudgetStatus.PAUSED) StatusPillTone.GOLD else StatusPillTone.NEUTRAL
                                            )
                                        } else if (util?.isOverBudget == true) {
                                            StatusPill("Over ${util.percentUsed}%", tone = StatusPillTone.DESTRUCTIVE)
                                        } else if (util?.isWarning == true) {
                                            StatusPill("${util.percentUsed}%", tone = StatusPillTone.GOLD)
                                        }
                                    }
                                    Text(
                                        text = "$spentLabel of $limitLabel • ${budget.category} (${budget.period})",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = extended.textSecondary
                                    )
                                    if (!dateWindowText.isNullOrBlank()) {
                                        Text(dateWindowText, style = MaterialTheme.typography.labelSmall, color = extended.textMuted)
                                    }
                                    if (!budget.notes.isNullOrBlank()) {
                                        Text(budget.notes, style = MaterialTheme.typography.bodySmall, color = extended.textMuted)
                                    }
                                }
                                if (canWrite) {
                                    Row {
                                        IconButton(
                                            onClick = {
                                                editingBudget = budget
                                                budgetName = budget.name.orEmpty()
                                                category = budget.category
                                                limitInput = formatMajorForEdit(budget.limitMinor, budget.currency)
                                                period = budget.period
                                                startDateInput = budget.startDateEpochMs?.let { isoFormatter.format(Date(it)) }.orEmpty()
                                                endDateInput = budget.endDateEpochMs?.let { isoFormatter.format(Date(it)) }.orEmpty()
                                                notesInput = budget.notes.orEmpty()
                                                errMsg = null
                                            },
                                            modifier = Modifier.testTag("edit_budget_${budget.id}")
                                        ) {
                                            Icon(Icons.Rounded.Edit, contentDescription = "Edit budget", tint = extended.textSecondary)
                                        }
                                        IconButton(onClick = { pendingDeleteBudget = budget }) {
                                            Icon(Icons.Rounded.DeleteOutline, contentDescription = "Delete budget", tint = extended.destructive)
                                        }
                                    }
                                }
                            }
                            Spacer(modifier = Modifier.height(AurevaSpacing.xs))
                            RealBudgetProgressBar(spentMinor = spent, limitMinor = budget.limitMinor)
                            if (canWrite && onUpdateBudgetStatus != null) {
                                Spacer(modifier = Modifier.height(AurevaSpacing.xs))
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(AurevaSpacing.xs),
                                    verticalArrangement = Arrangement.spacedBy(AurevaSpacing.xs)
                                ) {
                                    if (bStatus == BudgetStatus.ACTIVE) {
                                        AurevaButton(
                                            text = "Pause",
                                            onClick = { onUpdateBudgetStatus(budget, BudgetStatus.PAUSED) },
                                            variant = AurevaButtonVariant.OUTLINE,
                                            size = AurevaButtonSize.SMALL,
                                            leadingIcon = Icons.Rounded.PauseCircleOutline,
                                            testTag = "pause_budget_${budget.id}"
                                        )
                                    } else {
                                        AurevaButton(
                                            text = "Resume",
                                            onClick = { onUpdateBudgetStatus(budget, BudgetStatus.ACTIVE) },
                                            variant = AurevaButtonVariant.OUTLINE,
                                            size = AurevaButtonSize.SMALL,
                                            leadingIcon = Icons.Rounded.PlayCircleOutline,
                                            testTag = "resume_budget_${budget.id}"
                                        )
                                    }
                                    if (bStatus != BudgetStatus.ARCHIVED) {
                                        AurevaButton(
                                            text = "Archive",
                                            onClick = { onUpdateBudgetStatus(budget, BudgetStatus.ARCHIVED) },
                                            variant = AurevaButtonVariant.OUTLINE,
                                            size = AurevaButtonSize.SMALL,
                                            leadingIcon = Icons.Rounded.Archive,
                                            testTag = "archive_budget_${budget.id}"
                                        )
                                    }
                                }
                            }
                        }
                        if (idx < filteredBudgets.lastIndex) HorizontalDivider(color = extended.subtleBorder)
                    }
                }
            }
        }
    }
}

// SavingsGoalsScreen is now implemented in SavingsModeScreen.kt (Prompt 2 Savings Mode)

@Composable
fun PersonalReportsScreen(
    cashflow: FinoraDomainEngine.RealCashflowSummary,
    transactions: List<TransactionDoc> = emptyList(),
    currency: String,
    onAddExpense: () -> Unit,
    onBack: () -> Unit,
    hideBalance: Boolean = false,
    accounts: List<AccountDoc> = emptyList(),
    budgets: List<BudgetDoc> = emptyList(),
    goals: List<SavingsGoalDoc> = emptyList(),
    prefs: UserUiPreferences = UserUiPreferences(),
    onOpenTransactionDetail: (String) -> Unit = {},
    onOpenCategoryExpenses: (String) -> Unit = {},
    onOpenPdfReports: (() -> Unit)? = null
) {
    val extended = LocalAurevaColors.current
    val resolvedTz = remember(prefs.timeZoneId) {
        if (prefs.timeZoneId.isBlank()) TimeZone.getDefault() else TimeZone.getTimeZone(prefs.timeZoneId)
    }
    var selectedPeriod by remember { mutableStateOf(FinoraDomainEngine.CashflowPeriodFilter.ALL_TIME) }
    var selectedCategory by remember { mutableStateOf("All") }
    var selectedAccountId by remember { mutableStateOf("ALL") }
    var selectedType by remember { mutableStateOf("All") }
    var searchQuery by remember { mutableStateOf("") }
    var customStartEpochMs by remember { mutableLongStateOf(System.currentTimeMillis() - 30L * 86_400_000L) }
    var customEndEpochMs by remember { mutableLongStateOf(System.currentTimeMillis()) }
    var showCustomDialog by remember { mutableStateOf(false) }

    fun fmtMoney(minorUnits: Long, includeSign: Boolean = false): String =
        MoneyAmount(minorUnits, currency).formatWithConfig(
            grouping = prefs.digitGrouping,
            placement = prefs.currencyPlacement,
            precisionOverride = prefs.decimalPrecision,
            includeSign = includeSign
        )

    if (showCustomDialog) {
        val isoFormatter = remember(resolvedTz) {
            SimpleDateFormat("yyyy-MM-dd", Locale.ENGLISH).apply { timeZone = resolvedTz }
        }
        var startIn by remember(showCustomDialog) { mutableStateOf(isoFormatter.format(Date(customStartEpochMs))) }
        var endIn by remember(showCustomDialog) { mutableStateOf(isoFormatter.format(Date(customEndEpochMs))) }
        var err by remember(showCustomDialog) { mutableStateOf<String?>(null) }

        AurevaModalDialog(
            title = "Custom Analytics Range",
            subtitle = "Filter Smart Expense Analytics between two dates",
            icon = Icons.Rounded.CalendarMonth,
            onDismiss = { showCustomDialog = false },
            primaryActionLabel = "Apply",
            onPrimaryAction = {
                val s = runCatching { isoFormatter.parse(startIn.trim())?.time }.getOrNull()
                val e = runCatching { isoFormatter.parse(endIn.trim())?.time }.getOrNull()
                if (s == null || e == null || e < s) {
                    err = "Enter valid YYYY-MM-DD start and end dates."
                } else {
                    customStartEpochMs = s
                    customEndEpochMs = e + 86_399_999L
                    selectedPeriod = FinoraDomainEngine.CashflowPeriodFilter.CUSTOM_RANGE
                    showCustomDialog = false
                }
            },
            secondaryActionLabel = "Cancel",
            onSecondaryAction = { showCustomDialog = false }
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(AurevaSpacing.sm)) {
                AurevaTextField(value = startIn, onValueChange = { startIn = it; err = null }, label = "Start Date (YYYY-MM-DD)")
                AurevaTextField(value = endIn, onValueChange = { endIn = it; err = null }, label = "End Date (YYYY-MM-DD)", errorText = err)
            }
        }
    }

    val filteredTransactions = remember(transactions, selectedCategory, selectedAccountId, selectedType, searchQuery) {
        transactions.filter { tx ->
            val catOk = selectedCategory == "All" || tx.category.equals(selectedCategory, ignoreCase = true)
            val accOk = selectedAccountId == "ALL" || tx.accountId == selectedAccountId || tx.toAccountId == selectedAccountId
            val typeOk = selectedType == "All" || tx.kind.equals(selectedType, ignoreCase = true)
            val qOk = searchQuery.isBlank() ||
                tx.title.contains(searchQuery, ignoreCase = true) ||
                tx.category.contains(searchQuery, ignoreCase = true) ||
                (tx.notes?.contains(searchQuery, ignoreCase = true) == true)
            catOk && accOk && typeOk && qOk
        }
    }

    val analytics = remember(
        filteredTransactions,
        budgets,
        goals,
        selectedPeriod,
        currency,
        prefs.digitGrouping,
        prefs.currencyPlacement,
        prefs.decimalPrecision,
        prefs.firstDayOfWeek,
        resolvedTz,
        customStartEpochMs,
        customEndEpochMs
    ) {
        FinoraAnalyticsEngine.analyzeDocs(
            transactions = filteredTransactions,
            budgets = budgets,
            goals = goals,
            period = selectedPeriod,
            currencyCode = currency,
            digitGrouping = prefs.digitGrouping,
            currencyPlacement = prefs.currencyPlacement,
            decimalPrecision = prefs.decimalPrecision,
            timeZone = resolvedTz,
            firstDayOfWeek = prefs.firstDayOfWeek,
            customStartEpochMs = customStartEpochMs,
            customEndEpochMs = customEndEpochMs
        )
    }

    val availableCategories = remember(transactions) {
        listOf("All") + transactions.map { it.category }.filter { it.isNotBlank() }.distinct()
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .testTag("personal_reports_screen"),
        contentPadding = PaddingValues(AurevaSpacing.md),
        verticalArrangement = Arrangement.spacedBy(AurevaSpacing.md)
    ) {
        item {
            EditorialPageHeader(
                eyebrow = "ANALYTICS & GROWTH",
                title = "Reports & Growth",
                subtitle = "100% derived from your real recorded transactions",
                onBack = onBack,
                trailing = if (onOpenPdfReports != null) {
                    {
                        AurevaButton(
                            text = "PDF Statement",
                            onClick = onOpenPdfReports,
                            variant = AurevaButtonVariant.OUTLINE,
                            size = AurevaButtonSize.SMALL,
                            leadingIcon = Icons.Rounded.PictureAsPdf,
                            testTag = "reports_open_pdf_button"
                        )
                    }
                } else null
            )
        }

        if (!cashflow.hasTransactions && transactions.isEmpty()) {
            item {
                EditorialEmptyState(
                    title = "Add transactions to generate reports",
                    message = "FINORA never displays fabricated charts. Once you record real income or expenses, your cashflow and category breakdowns appear here automatically.",
                    primaryActionLabel = "Record First Expense",
                    onPrimaryAction = onAddExpense
                )
            }
        } else {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(AurevaSpacing.xs)) {
                    AurevaSearchField(
                        query = searchQuery,
                        onQueryChange = { searchQuery = it },
                        placeholder = "Search reports by title, category, or note",
                        testTag = "reports_search_input"
                    )
                    AurevaFilterChips(
                        options = FinoraDomainEngine.CashflowPeriodFilter.entries.map { it.label },
                        selectedOption = selectedPeriod.label,
                        onSelect = { label ->
                            val chosen = FinoraDomainEngine.CashflowPeriodFilter.entries.first { it.label == label }
                            if (chosen == FinoraDomainEngine.CashflowPeriodFilter.CUSTOM_RANGE) {
                                showCustomDialog = true
                            } else {
                                selectedPeriod = chosen
                            }
                        }
                    )
                    AurevaFilterChips(
                        options = listOf("All", "EXPENSE", "INCOME", "REFUND", "TRANSFER"),
                        selectedOption = selectedType,
                        onSelect = { selectedType = it }
                    )
                    if (availableCategories.size > 1) {
                        AurevaFilterChips(
                            options = availableCategories,
                            selectedOption = selectedCategory,
                            onSelect = { selectedCategory = it }
                        )
                    }
                    if (accounts.isNotEmpty()) {
                        val accOptions = listOf("ALL" to "All Accounts") + accounts.map { it.id to it.name }
                        val selectedLabel = accOptions.firstOrNull { it.first == selectedAccountId }?.second ?: "All Accounts"
                        AurevaFilterChips(
                            options = accOptions.map { it.second },
                            selectedOption = selectedLabel,
                            onSelect = { chosenLabel ->
                                selectedAccountId = accOptions.first { it.second == chosenLabel }.first
                            }
                        )
                    }
                }
            }

            if (!analytics.hasTransactions) {
                item {
                    EditorialEmptyState(
                        title = "No transactions in ${selectedPeriod.label}",
                        message = "Switch filters or record an entry to see ${selectedPeriod.label.lowercase()} analytics.",
                        primaryActionLabel = "View All Time",
                        onPrimaryAction = {
                            selectedPeriod = FinoraDomainEngine.CashflowPeriodFilter.ALL_TIME
                            selectedCategory = "All"
                            selectedType = "All"
                            selectedAccountId = "ALL"
                            searchQuery = ""
                        }
                    )
                }
            } else {
                item {
                    EditorialMetricStrip(
                        items = listOf(
                            EditorialMetricItem(
                                "Income (${selectedPeriod.label})",
                                if (hideBalance) "••••" else fmtMoney(analytics.totalIncomeMinor),
                                extended.positive
                            ),
                            EditorialMetricItem(
                                "Expenses (${selectedPeriod.label})",
                                if (hideBalance) "••••" else fmtMoney(analytics.totalExpenseMinor),
                                extended.textPrimary
                            ),
                            EditorialMetricItem(
                                "Net",
                                if (hideBalance) "••••" else fmtMoney(analytics.netCashflowMinor, includeSign = analytics.netCashflowMinor != 0L),
                                if (analytics.netCashflowMinor >= 0L) extended.positive else extended.destructive
                            )
                        )
                    )
                }

                item {
                    EditorialMetricStrip(
                        items = listOf(
                            EditorialMetricItem(
                                "Avg Daily Spend",
                                if (hideBalance) "••••" else fmtMoney(analytics.avgDailyExpenseMinor),
                                extended.textPrimary
                            ),
                            EditorialMetricItem(
                                "Avg Weekly Spend",
                                if (hideBalance) "••••" else fmtMoney(analytics.avgWeeklyExpenseMinor),
                                extended.textPrimary
                            ),
                            EditorialMetricItem(
                                "Transactions",
                                "${analytics.transactionCount}",
                                extended.brandEmerald
                            )
                        )
                    )
                }

                item {
                    EditorialLedgerSection {
                        Column(
                            modifier = Modifier.padding(AurevaSpacing.md),
                            verticalArrangement = Arrangement.spacedBy(AurevaSpacing.md)
                        ) {
                            Text("Cash Flow Comparison", style = MaterialTheme.typography.titleMedium, color = extended.textPrimary)
                            FinoraCashflowComparisonChart(
                                buckets = analytics.trendBuckets,
                                currencyCode = currency,
                                digitGrouping = prefs.digitGrouping,
                                currencyPlacement = prefs.currencyPlacement,
                                decimalPrecision = prefs.decimalPrecision,
                                hideValues = hideBalance
                            )
                        }
                    }
                }

                val highest = analytics.highestExpense
                if (highest != null) {
                    item {
                        EditorialSectionHeader(eyebrow = "PEAK EXPENSE", title = "Highest Expense in Period")
                        EditorialLedgerSection {
                            EditorialListRow(
                                title = highest.title,
                                subtitle = "${highest.category} • ${FinoraDomainEngine.formatDateWithPattern(highest.dateEpochMs, DateFormatPattern.fromCodeOrPattern(prefs.dateFormatPattern).pattern, prefs.resolvedTimeZoneId())}",
                                trailingPrimary = if (hideBalance) "••••" else fmtMoney(highest.amountMinor),
                                trailingColor = extended.destructive,
                                showChevron = true,
                                showBottomDivider = false,
                                testTag = "reports_highest_expense_row",
                                onClick = { onOpenTransactionDetail(highest.txId) }
                            )
                        }
                    }
                }

                item {
                    EditorialSectionHeader(eyebrow = "COMPARISON", title = "Previous Period Comparison")
                    val comp = analytics.periodComparison
                    if (selectedPeriod == FinoraDomainEngine.CashflowPeriodFilter.ALL_TIME) {
                        NoticeBanner(
                            title = "Select a bounded period",
                            message = "Choose This Week, This Month, This Year, or Custom Range to compare against the prior window.",
                            icon = Icons.Rounded.Info,
                            tone = StatusPillTone.NEUTRAL
                        )
                    } else if (!comp.hasPreviousPeriodData) {
                        NoticeBanner(
                            title = "No prior period history yet",
                            message = "Once earlier records exist for the preceding period, spending and income deltas appear automatically.",
                            icon = Icons.Rounded.Info,
                            tone = StatusPillTone.NEUTRAL,
                            modifier = Modifier.testTag("reports_previous_period_empty")
                        )
                    } else {
                        EditorialMetricStrip(
                            items = listOf(
                                EditorialMetricItem(
                                    "Prev Expenses",
                                    if (hideBalance) "••••" else fmtMoney(comp.previousExpenseMinor),
                                    extended.textSecondary
                                ),
                                EditorialMetricItem(
                                    "Expense Change",
                                    comp.expenseDeltaPercent?.let { "${if (it > 0) "+" else ""}$it%" } ?: "—",
                                    if (comp.expenseDeltaMinor > 0L) extended.destructive else extended.positive
                                ),
                                EditorialMetricItem(
                                    "Prev Income",
                                    if (hideBalance) "••••" else fmtMoney(comp.previousIncomeMinor),
                                    extended.textSecondary
                                )
                            )
                        )
                    }
                }

                if (analytics.expenseBreakdown.isNotEmpty() && analytics.totalExpenseMinor > 0L) {
                    item {
                        EditorialSectionHeader(eyebrow = "CATEGORY DISTRIBUTION", title = "Expense Breakdown (${selectedPeriod.label})")
                        EditorialLedgerSection {
                            Column(
                                modifier = Modifier.padding(AurevaSpacing.md),
                                verticalArrangement = Arrangement.spacedBy(AurevaSpacing.md)
                            ) {
                                FinoraExpenseRingGraphic(
                                    items = analytics.expenseBreakdown,
                                    totalExpenseMinor = analytics.totalExpenseMinor,
                                    currencyCode = currency,
                                    digitGrouping = prefs.digitGrouping,
                                    currencyPlacement = prefs.currencyPlacement,
                                    decimalPrecision = prefs.decimalPrecision,
                                    hideValues = hideBalance
                                )
                                HorizontalDivider(color = extended.subtleBorder)
                                analytics.expenseBreakdown.forEachIndexed { idx, catItem ->
                                    EditorialListRow(
                                        title = catItem.category,
                                        subtitle = "${catItem.transactionCount} transaction(s) • ${catItem.percentOfTotal}%",
                                        trailingPrimary = if (hideBalance) "••••" else fmtMoney(catItem.amountMinor),
                                        showChevron = true,
                                        showBottomDivider = idx < analytics.expenseBreakdown.lastIndex,
                                        testTag = "reports_category_${catItem.category}",
                                        onClick = { onOpenCategoryExpenses(catItem.category) }
                                    )
                                }
                            }
                        }
                    }
                }

                if (analytics.insights.isNotEmpty()) {
                    item {
                        EditorialSectionHeader(eyebrow = "DETERMINISTIC INSIGHTS", title = "Period Highlights")
                        Column(verticalArrangement = Arrangement.spacedBy(AurevaSpacing.sm)) {
                            analytics.insights.forEach { insight ->
                                val tone = when (insight.tone) {
                                    FinoraAnalyticsEngine.InsightTone.POSITIVE -> StatusPillTone.EMERALD
                                    FinoraAnalyticsEngine.InsightTone.WARNING -> StatusPillTone.GOLD
                                    FinoraAnalyticsEngine.InsightTone.DESTRUCTIVE -> StatusPillTone.DESTRUCTIVE
                                    FinoraAnalyticsEngine.InsightTone.NEUTRAL -> StatusPillTone.NEUTRAL
                                }
                                NoticeBanner(
                                    title = insight.title,
                                    message = insight.message,
                                    icon = Icons.Rounded.Insights,
                                    tone = tone
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun NetWorthTrackerScreen(
    accounts: List<AccountDoc>,
    goals: List<SavingsGoalDoc>,
    debts: List<DebtOrBillDoc>,
    khataEntries: List<KhataEntryDoc>,
    currency: String,
    onBack: () -> Unit,
    hideBalance: Boolean = false
) {
    val extended = LocalAurevaColors.current
    val hasAnyRecord = accounts.isNotEmpty() || goals.isNotEmpty() || debts.isNotEmpty() || khataEntries.isNotEmpty()
    val isolatedAccounts = remember(accounts, currency) {
        FinoraDomainEngine.computeCurrencyIsolatedBalances(
            accountBalances = accounts.map { it.currency to it.balanceMinor },
            primaryCurrency = currency
        )
    }
    val positiveAccounts = isolatedAccounts.primaryPositiveMinor
    val negativeAccounts = isolatedAccounts.primaryNegativeMinor
    val savingsAssets = goals.filter { it.currency.equals(currency, ignoreCase = true) }.sumOf { it.savedMinor }
    val khataNet = FinoraDomainEngine.computeKhataNetBalance(
        khataEntries.filter { it.currency.equals(currency, ignoreCase = true) }
            .map { FinoraDomainEngine.KhataLedgerEntryInput(it.id, it.direction, it.amountMinor, it.dateEpochMs) }
    )
    val khataReceivable = if (khataNet > 0L) khataNet else 0L
    val khataPayable = if (khataNet < 0L) -khataNet else 0L
    val activeDebts = debts.filter {
        it.status == "ACTIVE" &&
            (it.recordType == "LOAN" || it.recordType == "CREDIT_DUE") &&
            it.currency.equals(currency, ignoreCase = true)
    }.sumOf { it.remainingMinor }

    val totalAssets = positiveAccounts + savingsAssets + khataReceivable
    val totalLiabilities = negativeAccounts + activeDebts + khataPayable
    val netWorth = totalAssets - totalLiabilities

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .testTag("net_worth_tracker_screen"),
        contentPadding = PaddingValues(AurevaSpacing.md),
        verticalArrangement = Arrangement.spacedBy(AurevaSpacing.md)
    ) {
        item {
            EditorialPageHeader(
                eyebrow = "WEALTH POSITION",
                title = "Net Worth Tracker",
                subtitle = "Assets minus liabilities in $currency from real workspace records",
                onBack = onBack
            )
        }
        if (!hasAnyRecord) {
            item {
                EditorialEmptyState(
                    title = "Not set up",
                    message = "Add real accounts, savings goals, debts, or Khata entries to compute your real net worth."
                )
            }
        } else {
            item {
                EditorialMetricStrip(
                    items = listOf(
                        EditorialMetricItem("Assets", if (hideBalance) "••••••" else MoneyAmount(totalAssets, currency).format(), extended.positive),
                        EditorialMetricItem("Liabilities", if (hideBalance) "••••••" else MoneyAmount(totalLiabilities, currency).format(), extended.destructive),
                        EditorialMetricItem(
                            "Net Worth",
                            if (hideBalance) "••••••" else FinoraDomainEngine.formatSignedMinor(netWorth, currency),
                            if (netWorth >= 0L) extended.positive else extended.destructive
                        )
                    )
                )
            }
            if (isolatedAccounts.otherCurrencyTotalsMinor.isNotEmpty()) {
                item {
                    NoticeBanner(
                        title = "Other Currencies Kept Separate",
                        message = if (hideBalance) {
                            "${isolatedAccounts.otherCurrencyTotalsMinor.size} other currency account(s) are hidden and excluded from $currency total."
                        } else {
                            isolatedAccounts.otherCurrencyTotalsMinor.entries.joinToString(" • ") { (curr, amt) ->
                                "$curr: ${MoneyAmount(amt, curr).format()}"
                            } + " (excluded from $currency total to avoid mixing currencies without FX conversion)."
                        },
                        icon = Icons.Rounded.Info,
                        tone = StatusPillTone.GOLD
                    )
                }
            }
            item {
                EditorialLedgerSection {
                    EditorialListRow("Positive Account Balances", trailingPrimary = if (hideBalance) "••••" else MoneyAmount(positiveAccounts, currency).format())
                    EditorialListRow("Recorded Savings Goals", trailingPrimary = if (hideBalance) "••••" else MoneyAmount(savingsAssets, currency).format())
                    EditorialListRow("Net Udhar Receivables", trailingPrimary = if (hideBalance) "••••" else MoneyAmount(khataReceivable, currency).format())
                    EditorialListRow("Active Loans & Credit Dues", trailingPrimary = if (hideBalance) "••••" else MoneyAmount(activeDebts, currency).format())
                    EditorialListRow(
                        "Net Udhar Payables & Overdrafts",
                        trailingPrimary = if (hideBalance) "••••" else MoneyAmount(khataPayable + negativeAccounts, currency).format(),
                        showBottomDivider = false
                    )
                }
            }
        }
    }
}
