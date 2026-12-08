package com.example.ui.screens.business

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import com.example.ui.icons.BusinessCenter
import androidx.compose.material.icons.rounded.CheckCircle
import com.example.ui.icons.DeleteOutline
import androidx.compose.material.icons.rounded.Info
import com.example.ui.icons.Payments
import com.example.ui.icons.ReceiptLong
import androidx.compose.material.icons.rounded.Settings
import com.example.ui.icons.Shield
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.KeyboardType
import com.example.core.domain.FinoraBusinessEngine
import com.example.core.domain.FinoraDomainEngine
import com.example.core.domain.FinoraSavingsEngine
import com.example.core.firebase.AccountDoc
import com.example.core.firebase.DebtOrBillDoc
import com.example.core.firebase.InvoiceDoc
import com.example.core.firebase.KhataEntryDoc
import com.example.core.firebase.PaymentStatus
import com.example.core.firebase.TransactionDoc
import com.example.core.firebase.TransactionKind
import com.example.core.firebase.WorkspaceContactDoc
import com.example.core.firebase.WorkspaceDoc
import com.example.core.localization.CountryRegionCatalog
import com.example.core.localization.LocalAppStrings
import com.example.core.money.MoneyAmount
import com.example.core.preferences.UserUiPreferences
import com.example.ui.components.AurevaButton
import com.example.ui.components.AurevaButtonSize
import com.example.ui.components.AurevaButtonVariant
import com.example.ui.components.AurevaFilterChips
import com.example.ui.components.AurevaHeroCard
import com.example.ui.components.AurevaModalDialog
import com.example.ui.components.AurevaTextField
import com.example.ui.components.EditorialDestructiveConfirmDialog
import com.example.ui.components.EditorialEmptyState
import com.example.ui.components.EditorialLedgerSection
import com.example.ui.components.EditorialListRow
import com.example.ui.components.EditorialMetricItem
import com.example.ui.components.EditorialMetricStrip
import com.example.ui.components.EditorialPageHeader
import com.example.ui.components.EditorialSectionHeader
import com.example.ui.components.NoticeBanner
import com.example.ui.components.RealCategoryBreakdownView
import com.example.ui.components.StatusPill
import com.example.ui.components.StatusPillTone
import com.example.ui.theme.FinancialTextStyles
import com.example.ui.tokens.AurevaSpacing
import com.example.ui.tokens.LocalAurevaColors
import java.util.TimeZone
import kotlin.math.abs

internal fun formatBizMoney(minor: Long, currency: String, prefs: UserUiPreferences, hidden: Boolean = false): String {
    if (hidden) return "••••••"
    return MoneyAmount(minor, currency).formatWithConfig(
        grouping = prefs.digitGrouping,
        placement = prefs.currencyPlacement,
        precisionOverride = CountryRegionCatalog.currencyScale(currency)
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun BusinessReceivablesPayablesScreen(
    activeWorkspace: WorkspaceDoc?,
    records: List<DebtOrBillDoc>,
    transactions: List<TransactionDoc>,
    invoices: List<InvoiceDoc>,
    khataContacts: List<WorkspaceContactDoc>,
    khataEntries: List<KhataEntryDoc>,
    canWrite: Boolean,
    prefs: UserUiPreferences = UserUiPreferences(),
    onAddRecord: (
        title: String,
        recordType: String,
        amountInput: String,
        dueDate: String?,
        onResult: (String?) -> Unit,
        dueEpochMs: Long?,
        contactId: String?,
        partyName: String?,
        notes: String?
    ) -> Unit,
    onRecordPayment: (DebtOrBillDoc, String, (String?) -> Unit) -> Unit,
    onMarkPaid: (DebtOrBillDoc) -> Unit,
    onDeleteRecord: (DebtOrBillDoc) -> Unit,
    onToggleTxPaymentStatus: (TransactionDoc, PaymentStatus, (String?) -> Unit) -> Unit,
    onOpenTransaction: (String) -> Unit,
    onOpenKhataLedger: (String) -> Unit,
    onOpenInvoices: () -> Unit,
    onBack: () -> Unit
) {
    val extended = LocalAurevaColors.current
    val strings = LocalAppStrings.current
    val currency = activeWorkspace?.currency ?: prefs.primaryCurrency
    val hideAmt = prefs.hideBalanceOnDashboard
    val tz = remember(prefs.timeZoneId) { TimeZone.getTimeZone(prefs.resolvedTimeZoneId()) }

    var filterTab by remember { mutableStateOf("All") }
    var showAddDialog by remember { mutableStateOf(false) }
    var recordType by remember { mutableStateOf("RECEIVABLE") }
    var titleInput by remember { mutableStateOf("") }
    var amountInput by remember { mutableStateOf("") }
    var dueDateInput by remember { mutableStateOf("") }
    var selectedContactId by remember { mutableStateOf<String?>(null) }
    var partyNameInput by remember { mutableStateOf("") }
    var notesInput by remember { mutableStateOf("") }
    var addErr by remember { mutableStateOf<String?>(null) }
    var submitting by remember { mutableStateOf(false) }

    var payingRecord by remember { mutableStateOf<DebtOrBillDoc?>(null) }
    var payAmountInput by remember { mutableStateOf("") }
    var payErr by remember { mutableStateOf<String?>(null) }
    var paySubmitting by remember { mutableStateOf(false) }
    var pendingDelete by remember { mutableStateOf<DebtOrBillDoc?>(null) }

    val activeCommercialRecords = remember(records) {
        records.filter { it.recordType in listOf("RECEIVABLE", "PAYABLE", "CREDIT_DUE", "LOAN", "BILL_REMINDER") }
    }
    val pendingSales = remember(transactions) {
        transactions.filter { it.resolvedKind() == TransactionKind.INCOME && it.resolvedPaymentStatus() == PaymentStatus.PENDING }
    }
    val pendingPurchases = remember(transactions) {
        transactions.filter { it.resolvedKind() == TransactionKind.EXPENSE && it.resolvedPaymentStatus() == PaymentStatus.PENDING }
    }
    val khataPositions: List<Pair<WorkspaceContactDoc, Long>> = remember(khataContacts, khataEntries, currency) {
        khataContacts.mapNotNull { contact ->
            val list = khataEntries.filter { it.contactId == contact.id && it.currency.equals(currency, ignoreCase = true) }
            if (list.isEmpty()) null else {
                val net = FinoraDomainEngine.computeKhataAggregateSummary(
                    list.map {
                        FinoraDomainEngine.KhataLedgerEntryInput(
                            id = it.id,
                            direction = it.direction,
                            amountMinor = it.amountMinor,
                            dateEpochMs = it.dateEpochMs
                        )
                    }
                ).netBalanceMinor
                contact to net
            }
        }
    }

    val receivablesDueMinor = remember(activeCommercialRecords, pendingSales, khataPositions, currency) {
        activeCommercialRecords.filter { it.status == "ACTIVE" && it.recordType in listOf("RECEIVABLE", "CREDIT_DUE") && it.currency.equals(currency, true) }
            .sumOf { it.remainingMinor } +
            pendingSales.filter { it.currency.equals(currency, true) }.sumOf { it.amountMinor } +
            khataPositions.filter { it.second > 0L }.sumOf { it.second }
    }
    val payablesDueMinor = remember(activeCommercialRecords, pendingPurchases, khataPositions, currency) {
        activeCommercialRecords.filter { it.status == "ACTIVE" && it.recordType in listOf("PAYABLE", "LOAN", "BILL_REMINDER") && it.currency.equals(currency, true) }
            .sumOf { it.remainingMinor } +
            pendingPurchases.filter { it.currency.equals(currency, true) }.sumOf { it.amountMinor } +
            khataPositions.filter { it.second < 0L }.sumOf { abs(it.second) }
    }
    val unpaidInvoicesMinor = remember(invoices, currency) {
        invoices.filter { it.status != "PAID" && it.currency.equals(currency, true) }.sumOf { it.totalMinor }
    }

    if (pendingDelete != null) {
        val target = pendingDelete!!
        EditorialDestructiveConfirmDialog(
            title = "Delete Record?",
            message = "Permanently removes '${target.title}' from Business Receivables & Payables.",
            onConfirm = {
                pendingDelete = null
                onDeleteRecord(target)
            },
            onDismiss = { pendingDelete = null }
        )
    }

    if (payingRecord != null) {
        val target = payingRecord!!
        AurevaModalDialog(
            title = "Record Payment",
            subtitle = "${target.title} • Remaining ${formatBizMoney(target.remainingMinor, target.currency, prefs)}",
            icon = Icons.Rounded.Payments,
            onDismiss = { payingRecord = null },
            primaryActionLabel = "Confirm Payment",
            primaryLoading = paySubmitting,
            onPrimaryAction = {
                if (paySubmitting) return@AurevaModalDialog
                val scale = CountryRegionCatalog.currencyScale(target.currency)
                val payMinor = FinoraDomainEngine.parseMajorToMinorUnits(payAmountInput, scale)
                if (payMinor == null) {
                    payErr = "Enter a valid positive amount."
                    return@AurevaModalDialog
                }
                val check = FinoraBusinessEngine.validateReceivablePayableSettlement(target, payMinor, "")
                if (check.isFailure) {
                    payErr = check.exceptionOrNull()?.message ?: "Invalid payment amount."
                    return@AurevaModalDialog
                }
                paySubmitting = true
                onRecordPayment(target, payAmountInput) { err ->
                    paySubmitting = false
                    if (err == null) payingRecord = null else payErr = err
                }
            },
            secondaryActionLabel = "Cancel",
            onSecondaryAction = { payingRecord = null }
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(AurevaSpacing.sm)) {
                AurevaTextField(
                    value = payAmountInput,
                    onValueChange = { payAmountInput = it; payErr = null },
                    label = "Payment Amount (${target.currency}) *",
                    placeholder = "0.00",
                    errorText = payErr,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    testTag = "business_rp_payment_input"
                )
            }
        }
    }

    if (showAddDialog) {
        AurevaModalDialog(
            title = "Add Receivable / Payable",
            subtitle = "Track pending commercial dues with partial settlement",
            icon = Icons.Rounded.Add,
            onDismiss = { showAddDialog = false },
            primaryActionLabel = "Save",
            primaryLoading = submitting,
            onPrimaryAction = {
                if (submitting) return@AurevaModalDialog
                val dueMs = dueDateInput.trim().takeIf { it.isNotEmpty() }?.let { raw ->
                    FinoraSavingsEngine.parseStrictDateEpochMs(raw, tz) ?: run {
                        addErr = "Enter Due Date as YYYY-MM-DD."
                        return@AurevaModalDialog
                    }
                }
                submitting = true
                onAddRecord(
                    titleInput,
                    recordType,
                    amountInput,
                    dueDateInput.trim().ifBlank { null },
                    { err ->
                        submitting = false
                        if (err == null) {
                            showAddDialog = false
                            titleInput = ""
                            amountInput = ""
                            dueDateInput = ""
                            partyNameInput = ""
                            notesInput = ""
                            selectedContactId = null
                            addErr = null
                        } else addErr = err
                    },
                    dueMs,
                    selectedContactId,
                    partyNameInput.trim().ifBlank { null },
                    notesInput.trim().ifBlank { null }
                )
            },
            secondaryActionLabel = "Cancel",
            onSecondaryAction = { showAddDialog = false }
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(AurevaSpacing.sm)) {
                AurevaFilterChips(
                    options = listOf("Receivable (To Collect)", "Payable (To Pay)"),
                    selectedOption = if (recordType == "RECEIVABLE") "Receivable (To Collect)" else "Payable (To Pay)",
                    onSelect = { recordType = if (it.startsWith("Receivable")) "RECEIVABLE" else "PAYABLE" }
                )
                AurevaTextField(
                    value = titleInput,
                    onValueChange = { titleInput = it; addErr = null },
                    label = "Description / Reference *",
                    placeholder = "e.g., Client Retainer or Vendor Restock",
                    testTag = "business_rp_title_input"
                )
                AurevaTextField(
                    value = amountInput,
                    onValueChange = { amountInput = it; addErr = null },
                    label = "Amount ($currency) *",
                    placeholder = "0.00",
                    errorText = addErr,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    testTag = "business_rp_amount_input"
                )
                if (khataContacts.isNotEmpty()) {
                    Text("Link Saved Party (Optional)", style = MaterialTheme.typography.labelMedium, color = extended.textSecondary)
                    AurevaFilterChips(
                        options = listOf("None") + khataContacts.take(6).map { it.fullName },
                        selectedOption = khataContacts.firstOrNull { it.id == selectedContactId }?.fullName ?: "None",
                        onSelect = { lbl ->
                            val picked = khataContacts.firstOrNull { it.fullName == lbl }
                            selectedContactId = picked?.id
                            partyNameInput = picked?.fullName.orEmpty()
                        }
                    )
                }
                AurevaTextField(
                    value = partyNameInput,
                    onValueChange = { partyNameInput = it.take(80) },
                    label = "Customer / Supplier Name (Optional)"
                )
                AurevaTextField(
                    value = dueDateInput,
                    onValueChange = { dueDateInput = it; addErr = null },
                    label = "Due Date (YYYY-MM-DD, Optional)",
                    placeholder = "e.g., 2026-12-31"
                )
                AurevaTextField(
                    value = notesInput,
                    onValueChange = { notesInput = it.take(240) },
                    label = "Notes (Optional)"
                )
            }
        }
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .testTag("business_receivables_payables_screen"),
        contentPadding = PaddingValues(AurevaSpacing.md),
        verticalArrangement = Arrangement.spacedBy(AurevaSpacing.md)
    ) {
        item {
            EditorialPageHeader(
                eyebrow = strings["business.eyebrow"],
                title = strings["business.receivables_payables_title"],
                subtitle = "Unified commercial dues, pending entries & Khata party balances",
                onBack = onBack,
                trailing = if (canWrite) {
                    {
                        AurevaButton(
                            text = "Add Due",
                            onClick = { showAddDialog = true },
                            size = AurevaButtonSize.SMALL,
                            leadingIcon = Icons.Rounded.Add,
                            testTag = "business_rp_add_button"
                        )
                    }
                } else null
            )
        }

        item {
            EditorialMetricStrip(
                items = listOf(
                    EditorialMetricItem("Receivables Due", formatBizMoney(receivablesDueMinor, currency, prefs, hideAmt), extended.positive),
                    EditorialMetricItem("Payables Due", formatBizMoney(payablesDueMinor, currency, prefs, hideAmt), extended.brandGoldInk),
                    EditorialMetricItem("Unpaid Invoices", formatBizMoney(unpaidInvoicesMinor, currency, prefs, hideAmt))
                )
            )
        }

        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                AurevaFilterChips(
                    options = listOf("All", "Receivables", "Payables"),
                    selectedOption = filterTab,
                    onSelect = { filterTab = it }
                )
                AurevaButton(
                    text = "Invoices (${invoices.size})",
                    onClick = onOpenInvoices,
                    variant = AurevaButtonVariant.OUTLINE,
                    size = AurevaButtonSize.SMALL
                )
            }
        }

        val showRec = filterTab == "All" || filterTab == "Receivables"
        val showPay = filterTab == "All" || filterTab == "Payables"

        val visibleCommercial = activeCommercialRecords.filter {
            val isRec = it.recordType in listOf("RECEIVABLE", "CREDIT_DUE")
            (isRec && showRec) || (!isRec && showPay)
        }

        if (visibleCommercial.isNotEmpty()) {
            item {
                EditorialSectionHeader(eyebrow = "COMMERCIAL DUES", title = "Tracked Receivables & Payables (${visibleCommercial.size})")
                EditorialLedgerSection {
                    visibleCommercial.forEachIndexed { idx, rec ->
                        val isRec = rec.recordType in listOf("RECEIVABLE", "CREDIT_DUE")
                        val isPaid = rec.status == "PAID" || rec.remainingMinor <= 0L
                        Column(modifier = Modifier.padding(AurevaSpacing.md)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.Top
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(rec.title, style = MaterialTheme.typography.titleSmall, color = extended.textPrimary)
                                    val sub = listOfNotNull(
                                        if (isRec) "Receivable" else "Payable",
                                        rec.partyName,
                                        rec.dueDateLabel?.let { "Due $it" }
                                    ).joinToString(" • ")
                                    Text(sub, style = MaterialTheme.typography.bodySmall, color = extended.textSecondary)
                                }
                                Column(horizontalAlignment = Alignment.End) {
                                    Text(
                                        formatBizMoney(rec.remainingMinor, rec.currency, prefs, hideAmt),
                                        style = FinancialTextStyles.tableAmount,
                                        color = if (isPaid) extended.textMuted else if (isRec) extended.positive else extended.brandGoldInk
                                    )
                                    StatusPill(
                                        text = if (isPaid) "SETTLED" else "OPEN",
                                        tone = if (isPaid) StatusPillTone.EMERALD else StatusPillTone.GOLD
                                    )
                                }
                            }
                            if (canWrite) {
                                Spacer(modifier = Modifier.height(AurevaSpacing.xs))
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(AurevaSpacing.xs),
                                    verticalArrangement = Arrangement.spacedBy(AurevaSpacing.xs)
                                ) {
                                    if (!isPaid) {
                                        AurevaButton(
                                            text = "Record Payment",
                                            onClick = {
                                                payingRecord = rec
                                                payAmountInput = ""
                                                payErr = null
                                            },
                                            variant = AurevaButtonVariant.OUTLINE,
                                            size = AurevaButtonSize.SMALL
                                        )
                                        AurevaButton(
                                            text = "Mark Settled",
                                            onClick = { onMarkPaid(rec) },
                                            variant = AurevaButtonVariant.OUTLINE,
                                            size = AurevaButtonSize.SMALL
                                        )
                                    }
                                    IconButton(onClick = { pendingDelete = rec }) {
                                        Icon(Icons.Rounded.DeleteOutline, contentDescription = "Delete record", tint = extended.destructive)
                                    }
                                }
                            }
                        }
                        if (idx < visibleCommercial.lastIndex) HorizontalDivider(color = extended.subtleBorder)
                    }
                }
            }
        }

        val visiblePendingTxs = buildList {
            if (showRec) addAll(pendingSales)
            if (showPay) addAll(pendingPurchases)
        }.sortedByDescending { it.dateEpochMs }

        if (visiblePendingTxs.isNotEmpty()) {
            item {
                EditorialSectionHeader(eyebrow = "PENDING LEDGER ENTRIES", title = "Pending Sales & Purchases (${visiblePendingTxs.size})")
                EditorialLedgerSection {
                    visiblePendingTxs.forEachIndexed { idx, tx ->
                        val isSale = tx.resolvedKind() == TransactionKind.INCOME
                        Column(modifier = Modifier.padding(AurevaSpacing.md)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(tx.title, style = MaterialTheme.typography.titleSmall, color = extended.textPrimary)
                                    Text(
                                        listOfNotNull(
                                            if (isSale) "Pending Sale" else "Pending Purchase",
                                            tx.partyName,
                                            FinoraDomainEngine.formatDateWithPattern(tx.dateEpochMs, prefs.dateFormatPattern, prefs.resolvedTimeZoneId())
                                        ).joinToString(" • "),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = extended.textSecondary
                                    )
                                }
                                Text(
                                    formatBizMoney(tx.amountMinor, tx.currency, prefs, hideAmt),
                                    style = FinancialTextStyles.tableAmount,
                                    color = if (isSale) extended.positive else extended.brandGoldInk
                                )
                            }
                            if (canWrite) {
                                Spacer(modifier = Modifier.height(AurevaSpacing.xs))
                                Row(horizontalArrangement = Arrangement.spacedBy(AurevaSpacing.xs)) {
                                    AurevaButton(
                                        text = "Mark Paid",
                                        onClick = { onToggleTxPaymentStatus(tx, PaymentStatus.PAID) {} },
                                        variant = AurevaButtonVariant.OUTLINE,
                                        size = AurevaButtonSize.SMALL,
                                        leadingIcon = Icons.Rounded.CheckCircle
                                    )
                                    AurevaButton(
                                        text = "Details",
                                        onClick = { onOpenTransaction(tx.id) },
                                        variant = AurevaButtonVariant.OUTLINE,
                                        size = AurevaButtonSize.SMALL
                                    )
                                }
                            }
                        }
                        if (idx < visiblePendingTxs.lastIndex) HorizontalDivider(color = extended.subtleBorder)
                    }
                }
            }
        }

        val visibleKhata = khataPositions.filter { (_, netMinor) ->
            (netMinor > 0L && showRec) || (netMinor < 0L && showPay)
        }
        if (visibleKhata.isNotEmpty()) {
            item {
                EditorialSectionHeader(eyebrow = "KHATA COMMERCIAL BALANCES", title = "Linked Khata Parties (${visibleKhata.size})")
                EditorialLedgerSection {
                    visibleKhata.forEachIndexed { idx, (contact, netMinor) ->
                        val isRec = netMinor > 0L
                        EditorialListRow(
                            title = contact.fullName,
                            subtitle = "${contact.phoneNumber} • ${if (isRec) "Customer owes you" else "You owe supplier"}",
                            trailingPrimary = formatBizMoney(abs(netMinor), currency, prefs, hideAmt),
                            trailingColor = if (isRec) extended.positive else extended.brandGoldInk,
                            showChevron = true,
                            showBottomDivider = idx < visibleKhata.lastIndex,
                            onClick = { onOpenKhataLedger(contact.id) }
                        )
                    }
                }
            }
        }

        if (visibleCommercial.isEmpty() && visiblePendingTxs.isEmpty() && visibleKhata.isEmpty()) {
            item {
                EditorialEmptyState(
                    title = "No open receivables or payables",
                    message = "Pending sales/purchases, commercial dues, and Khata party balances appear here automatically without duplicate contacts.",
                    primaryActionLabel = if (canWrite) "Add Receivable / Payable" else null,
                    onPrimaryAction = if (canWrite) ({ showAddDialog = true }) else null
                )
            }
        }
    }
}

@Composable
fun BusinessMetaSubscreen(
    title: String,
    subtitle: String,
    mode: String, // TEMPLATES, GST, REPORTS, SETTINGS
    invoices: List<InvoiceDoc>,
    cashflow: FinoraDomainEngine.RealCashflowSummary,
    currency: String,
    onBack: () -> Unit,
    activeWorkspace: WorkspaceDoc? = null,
    transactions: List<TransactionDoc> = emptyList(),
    accounts: List<AccountDoc> = emptyList(),
    debtsAndBills: List<DebtOrBillDoc> = emptyList(),
    khataContacts: List<WorkspaceContactDoc> = emptyList(),
    khataEntries: List<KhataEntryDoc> = emptyList(),
    prefs: UserUiPreferences = UserUiPreferences(),
    canEditSettings: Boolean = false,
    onUpdateWorkspaceProfile: ((
        workspace: WorkspaceDoc,
        name: String,
        currency: String,
        businessType: String?,
        countryCode: String?,
        timeZoneId: String?,
        dateFormatPattern: String?,
        businessAddress: String?,
        taxRegistrationNumber: String?,
        taxSystemLabel: String?,
        defaultTaxPercent: Double?,
        onComplete: (String?) -> Unit
    ) -> Unit)? = null,
    onOpenCreateBusinessWorkspace: (() -> Unit)? = null
) {
    val extended = LocalAurevaColors.current
    val hideAmt = prefs.hideBalanceOnDashboard
    val tz = remember(prefs.timeZoneId) { TimeZone.getTimeZone(prefs.resolvedTimeZoneId()) }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .testTag("business_meta_subscreen_${mode.lowercase()}"),
        contentPadding = PaddingValues(AurevaSpacing.md),
        verticalArrangement = Arrangement.spacedBy(AurevaSpacing.md)
    ) {
        item {
            EditorialPageHeader(eyebrow = "BUSINESS FINANCE", title = title, subtitle = subtitle, onBack = onBack)
        }
        when (mode) {
            "REPORTS" -> {
                val dashboard = FinoraBusinessEngine.computeBusinessDashboard(
                    workspace = activeWorkspace,
                    accounts = accounts,
                    transactions = transactions,
                    debtsAndBills = debtsAndBills,
                    khataContacts = khataContacts,
                    khataEntries = khataEntries,
                    timeZone = tz
                )
                val periodComp = FinoraBusinessEngine.computePeriodComparison(transactions, currency)
                item {
                    AurevaHeroCard {
                        Column(verticalArrangement = Arrangement.spacedBy(AurevaSpacing.xs)) {
                            Text("30-DAY NET CASH FLOW ($currency)", style = MaterialTheme.typography.labelSmall, color = extended.textMuted)
                            Text(
                                text = formatBizMoney(periodComp.currentNetMinor, currency, prefs, hideAmt),
                                style = FinancialTextStyles.heroAmount,
                                color = if (periodComp.currentNetMinor >= 0L) extended.positive else extended.destructive
                            )
                            Text(
                                text = "Current 30d: ${formatBizMoney(periodComp.currentIncomeMinor, currency, prefs, hideAmt)} in / ${formatBizMoney(periodComp.currentExpenseMinor, currency, prefs, hideAmt)} out • Prev 30d net: ${formatBizMoney(periodComp.previousNetMinor, currency, prefs, hideAmt)}",
                                style = MaterialTheme.typography.bodySmall,
                                color = extended.textSecondary
                            )
                        }
                    }
                }
                item {
                    EditorialMetricStrip(
                        items = listOf(
                            EditorialMetricItem("Paid Sales", formatBizMoney(dashboard.paidSalesIncomeMinor, currency, prefs, hideAmt), extended.positive),
                            EditorialMetricItem("Pending Sales", formatBizMoney(dashboard.pendingSalesIncomeMinor, currency, prefs, hideAmt), extended.brandGoldInk),
                            EditorialMetricItem("Net Purchases", formatBizMoney(dashboard.totalPurchaseExpenseMinor, currency, prefs, hideAmt))
                        )
                    )
                }
                item {
                    EditorialMetricStrip(
                        items = listOf(
                            EditorialMetricItem("Receivables Due", formatBizMoney(dashboard.receivablesDueMinor, currency, prefs, hideAmt)),
                            EditorialMetricItem("Payables Due", formatBizMoney(dashboard.payablesDueMinor, currency, prefs, hideAmt)),
                            EditorialMetricItem("Invoiced Billed", if (invoices.isEmpty()) "No data" else formatBizMoney(invoices.sumOf { it.totalMinor }, currency, prefs, hideAmt))
                        )
                    )
                }
                item {
                    RealCategoryBreakdownView(
                        title = "Business Expense Categories",
                        categoryTotalsMinor = if (dashboard.categoryExpenseMinor.isNotEmpty()) dashboard.categoryExpenseMinor else cashflow.categorySpendMinor,
                        currencyCode = currency,
                        emptyMessage = "Add real business expense entries to generate commercial analytics."
                    )
                }
                if (dashboard.categoryIncomeMinor.isNotEmpty()) {
                    item {
                        RealCategoryBreakdownView(
                            title = "Business Sales Categories",
                            categoryTotalsMinor = dashboard.categoryIncomeMinor,
                            currencyCode = currency,
                            emptyMessage = "Record sales entries to inspect revenue sources."
                        )
                    }
                }
            }

            "GST" -> {
                val taxSummaries = FinoraBusinessEngine.summarizeTaxByCurrency(transactions, currency)
                item {
                    NoticeBanner(
                        title = "Transparent Tax / GST Bookkeeping",
                        message = FinoraBusinessEngine.taxFilingDisclosure(activeWorkspace?.countryCode),
                        icon = Icons.Rounded.Info,
                        tone = StatusPillTone.GOLD
                    )
                }
                if (taxSummaries.isEmpty()) {
                    item {
                        EditorialEmptyState(
                            title = "No taxed transactions recorded yet",
                            message = "Enable tax calculation while recording Business Sales or Purchases to build a collected vs paid tax summary."
                        )
                    }
                } else {
                    taxSummaries.values.forEach { summary ->
                        item {
                            EditorialLedgerSection {
                                EditorialListRow("Tax Collected on Sales (${summary.currency})", trailingPrimary = formatBizMoney(summary.taxCollectedOnSalesMinor, summary.currency, prefs, hideAmt), trailingColor = extended.positive)
                                EditorialListRow("Tax Paid on Purchases (${summary.currency})", trailingPrimary = formatBizMoney(summary.taxPaidOnPurchasesMinor, summary.currency, prefs, hideAmt))
                                EditorialListRow(
                                    "Net Bookkeeping Tax Position (${summary.currency})",
                                    trailingPrimary = formatBizMoney(summary.netTaxPositionMinor, summary.currency, prefs, hideAmt),
                                    showBottomDivider = false
                                )
                            }
                        }
                    }
                }
                item {
                    EditorialLedgerSection {
                        EditorialListRow("Active Tax System", trailingPrimary = activeWorkspace?.taxSystemLabel ?: FinoraBusinessEngine.defaultTaxSystemForCountry(activeWorkspace?.countryCode))
                        EditorialListRow("Tax Reg / GSTIN", trailingPrimary = activeWorkspace?.taxRegistrationNumber ?: "Not configured")
                        EditorialListRow("Default Tax %", trailingPrimary = activeWorkspace?.defaultTaxPercent?.let { "$it%" } ?: "Optional", showBottomDivider = false)
                    }
                }
            }

            "SETTINGS" -> {
                val ws = activeWorkspace
                if (ws != null && canEditSettings && onUpdateWorkspaceProfile != null) {
                    item {
                        var name by remember(ws.id) { mutableStateOf(ws.name) }
                        var businessType by remember(ws.id) { mutableStateOf(ws.businessType ?: "Retail") }
                        var countryIso by remember(ws.id) { mutableStateOf(ws.countryCode ?: "IN") }
                        var curr by remember(ws.id) { mutableStateOf(ws.currency) }
                        var tzId by remember(ws.id) { mutableStateOf(ws.timeZoneId ?: CountryRegionCatalog.findByIso(countryIso).defaultTimeZoneId) }
                        var datePat by remember(ws.id) { mutableStateOf(ws.dateFormatPattern ?: CountryRegionCatalog.findByIso(countryIso).dateFormatPattern.pattern) }
                        var taxSys by remember(ws.id) { mutableStateOf(ws.taxSystemLabel ?: FinoraBusinessEngine.defaultTaxSystemForCountry(countryIso)) }
                        var taxReg by remember(ws.id) { mutableStateOf(ws.taxRegistrationNumber.orEmpty()) }
                        var taxPct by remember(ws.id) { mutableStateOf(ws.defaultTaxPercent?.let { if (it % 1.0 == 0.0) it.toInt().toString() else it.toString() }.orEmpty()) }
                        var addr by remember(ws.id) { mutableStateOf(ws.businessAddress.orEmpty()) }
                        var saveMsg by remember { mutableStateOf<String?>(null) }
                        var saving by remember { mutableStateOf(false) }

                        EditorialLedgerSection {
                            Column(
                                modifier = Modifier.padding(AurevaSpacing.md),
                                verticalArrangement = Arrangement.spacedBy(AurevaSpacing.sm)
                            ) {
                                Text("Business Profile (Owner Only)", style = MaterialTheme.typography.titleSmall, color = extended.textPrimary)
                                AurevaTextField(value = name, onValueChange = { name = it; saveMsg = null }, label = "Business Name *")
                                AurevaTextField(value = curr, onValueChange = { curr = it.uppercase().take(3); saveMsg = null }, label = "Primary Currency *")
                                AurevaFilterChips(
                                    options = listOf("IN", "US", "GB", "AE", "FR", "SA", "KW", "JP"),
                                    selectedOption = countryIso,
                                    onSelect = { iso ->
                                        val cfg = CountryRegionCatalog.findByIso(iso)
                                        countryIso = cfg.isoCode
                                        tzId = cfg.defaultTimeZoneId
                                        datePat = cfg.dateFormatPattern.pattern
                                        taxSys = FinoraBusinessEngine.defaultTaxSystemForCountry(cfg.isoCode)
                                    }
                                )
                                AurevaFilterChips(
                                    options = listOf("Retail", "Services", "Freelance", "Wholesale", "Agency", "Other"),
                                    selectedOption = businessType,
                                    onSelect = { businessType = it }
                                )
                                Row(horizontalArrangement = Arrangement.spacedBy(AurevaSpacing.xs)) {
                                    AurevaTextField(value = taxSys, onValueChange = { taxSys = it.take(30) }, label = "Tax Label", modifier = Modifier.weight(1f))
                                    AurevaTextField(
                                        value = taxPct,
                                        onValueChange = { taxPct = it; saveMsg = null },
                                        label = "Default Tax %",
                                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                                AurevaTextField(value = taxReg, onValueChange = { taxReg = it.uppercase().take(40) }, label = "Tax Reg / GSTIN / VAT No.")
                                AurevaTextField(value = addr, onValueChange = { addr = it.take(240) }, label = "Business Address")
                                if (!saveMsg.isNullOrBlank()) {
                                    Text(saveMsg!!, style = MaterialTheme.typography.bodySmall, color = extended.destructive)
                                }
                                AurevaButton(
                                    text = "Save Business Profile",
                                    onClick = {
                                        val parsedTax = taxPct.trim().takeIf { it.isNotEmpty() }?.let { raw ->
                                            raw.toDoubleOrNull()?.takeIf { it in 0.0..100.0 } ?: run {
                                                saveMsg = "Tax rate must be between 0 and 100%."
                                                return@AurevaButton
                                            }
                                        }
                                        saving = true
                                        onUpdateWorkspaceProfile(
                                            ws, name, curr, businessType, countryIso, tzId, datePat,
                                            addr.trim().ifBlank { null }, taxReg.trim().ifBlank { null }, taxSys.trim().ifBlank { null }, parsedTax
                                        ) { err ->
                                            saving = false
                                            saveMsg = err
                                        }
                                    },
                                    loading = saving,
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                        }
                    }
                } else {
                    item {
                        NoticeBanner(
                            title = "Owner-Protected Workspace Settings",
                            message = "Only the Business Workspace Owner can modify legal name, currency, tax ID, or business profile fields.",
                            icon = Icons.Rounded.Shield,
                            tone = StatusPillTone.GOLD
                        )
                    }
                    item {
                        EditorialLedgerSection {
                            EditorialListRow("Business Name", trailingPrimary = activeWorkspace?.name ?: "Commercial Workspace")
                            EditorialListRow("Type", trailingPrimary = activeWorkspace?.businessType ?: "Not specified")
                            EditorialListRow("Currency", trailingPrimary = currency)
                            EditorialListRow("Tax ID / Reg No.", trailingPrimary = activeWorkspace?.taxRegistrationNumber ?: "Not set", showBottomDivider = false)
                        }
                    }
                }
                if (onOpenCreateBusinessWorkspace != null) {
                    item {
                        AurevaButton(
                            text = "Create Another Business Workspace",
                            onClick = onOpenCreateBusinessWorkspace,
                            variant = AurevaButtonVariant.OUTLINE,
                            leadingIcon = Icons.Rounded.Add,
                            modifier = Modifier.fillMaxWidth(),
                            testTag = "create_another_business_workspace_button"
                        )
                    }
                }
            }

            else -> {
                item {
                    EditorialLedgerSection {
                        EditorialListRow("Editorial Invoice Layout", "Clean typographic header, itemized GST summary, and due-date tracking.")
                        EditorialListRow("Workspace Currency", "Active reporting currency: $currency.", showBottomDivider = false)
                    }
                }
            }
        }
    }
}
