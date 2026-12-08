package com.example.ui.screens.business

import androidx.activity.compose.BackHandler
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
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import com.example.ui.icons.BusinessCenter
import com.example.ui.icons.DeleteOutline
import com.example.ui.icons.Description
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Info
import com.example.ui.icons.Inventory2
import com.example.ui.icons.Payments
import com.example.ui.icons.People
import com.example.ui.icons.PieChart
import com.example.ui.icons.ReceiptLong
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import com.example.ui.icons.Storefront
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.KeyboardType
import com.example.core.domain.FinoraAnalyticsEngine
import com.example.core.domain.FinoraBusinessEngine
import com.example.core.domain.FinoraDomainEngine
import com.example.core.firebase.AccountDoc
import com.example.core.firebase.ContactImportSource
import com.example.core.firebase.ContactRelationship
import com.example.core.firebase.DebtOrBillDoc
import com.example.core.firebase.InventoryItemDoc
import com.example.core.firebase.InvoiceDoc
import com.example.core.firebase.KhataEntryDoc
import com.example.core.firebase.PaymentMethod
import com.example.core.firebase.PaymentStatus
import com.example.core.firebase.TransactionDoc
import com.example.core.firebase.TransactionKind
import com.example.core.firebase.WorkspaceContactDoc
import com.example.core.firebase.WorkspaceDoc
import com.example.core.localization.CountryRegionCatalog
import com.example.core.localization.LocalAppStrings
import com.example.core.model.FinoraRoutes
import com.example.core.model.WorkspaceType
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
import com.example.ui.components.FinoraCashflowComparisonChart
import com.example.ui.components.NoticeBanner
import com.example.ui.components.RealCategoryBreakdownView
import com.example.ui.components.StatusPill
import com.example.ui.components.StatusPillTone
import com.example.ui.components.UnsavedChangesConfirmDialog
import com.example.ui.theme.FinancialTextStyles
import com.example.ui.tokens.AurevaSpacing
import com.example.ui.tokens.LocalAurevaColors
import java.util.TimeZone

internal fun formatBusinessMoney(
    minor: Long,
    currency: String,
    prefs: UserUiPreferences,
    hidden: Boolean = false
): String {
    if (hidden) return "••••"
    return MoneyAmount(minor, currency).formatWithConfig(
        grouping = prefs.digitGrouping,
        placement = prefs.currencyPlacement,
        precisionOverride = CountryRegionCatalog.currencyScale(currency)
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun BusinessOverviewScreen(
    activeWorkspace: WorkspaceDoc?,
    invoices: List<InvoiceDoc>,
    inventory: List<InventoryItemDoc>,
    cashflow: FinoraDomainEngine.RealCashflowSummary,
    onCreateBusinessWorkspace: () -> Unit,
    onNavigate: (String) -> Unit,
    onBack: () -> Unit,
    transactions: List<TransactionDoc> = emptyList(),
    accounts: List<AccountDoc> = emptyList(),
    debtsAndBills: List<DebtOrBillDoc> = emptyList(),
    khataContacts: List<WorkspaceContactDoc> = emptyList(),
    khataEntries: List<KhataEntryDoc> = emptyList(),
    prefs: UserUiPreferences = UserUiPreferences(),
    canEditSettings: Boolean = false,
    onEditBusinessProfile: (() -> Unit)? = null
) {
    val extended = LocalAurevaColors.current
    val strings = LocalAppStrings.current
    val isBusiness = activeWorkspace?.resolvedType() == WorkspaceType.BUSINESS
    val currency = activeWorkspace?.currency ?: prefs.primaryCurrency
    val hideAmt = prefs.hideBalanceOnDashboard
    val tz = remember(prefs.timeZoneId) { TimeZone.getTimeZone(prefs.resolvedTimeZoneId()) }

    val dashboard = remember(
        activeWorkspace,
        accounts,
        transactions,
        debtsAndBills,
        khataContacts,
        khataEntries,
        tz
    ) {
        FinoraBusinessEngine.computeBusinessDashboard(
            workspace = activeWorkspace,
            accounts = accounts,
            transactions = transactions,
            debtsAndBills = debtsAndBills,
            khataContacts = khataContacts,
            khataEntries = khataEntries,
            timeZone = tz
        )
    }

    val outstandingInvoicesMinor = invoices.filter { it.status != "PAID" }.sumOf { it.totalMinor }
    val chartBuckets = dashboard.monthlyBuckets

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .testTag("business_overview_screen"),
        contentPadding = PaddingValues(AurevaSpacing.md),
        verticalArrangement = Arrangement.spacedBy(AurevaSpacing.md)
    ) {
        item {
            EditorialPageHeader(
                eyebrow = strings["business.title"].uppercase(),
                title = activeWorkspace?.name ?: strings["business.title"],
                subtitle = buildString {
                    append(activeWorkspace?.businessType ?: "Commercial Operations")
                    append(" • ")
                    append(currency)
                },
                onBack = onBack,
                trailing = {
                    Row(horizontalArrangement = Arrangement.spacedBy(AurevaSpacing.xs)) {
                        if (isBusiness && canEditSettings && onEditBusinessProfile != null) {
                            AurevaButton(
                                text = "Edit",
                                onClick = onEditBusinessProfile,
                                variant = AurevaButtonVariant.OUTLINE,
                                size = AurevaButtonSize.SMALL,
                                leadingIcon = Icons.Rounded.Edit
                            )
                        }
                        AurevaButton(
                            text = "New",
                            onClick = onCreateBusinessWorkspace,
                            size = AurevaButtonSize.SMALL,
                            leadingIcon = Icons.Rounded.Add
                        )
                    }
                }
            )
        }

        if (!isBusiness) {
            item {
                NoticeBanner(
                    title = "Dedicated Business Workspace Recommended",
                    message = "You are currently inside your ${activeWorkspace?.type ?: "PERSONAL"} workspace. Create or switch to a BUSINESS workspace to keep business sales, taxes, and customer ledgers isolated from Personal and Family finances.",
                    icon = Icons.Rounded.BusinessCenter,
                    tone = StatusPillTone.GOLD
                )
            }
            item {
                AurevaButton(
                    text = strings["business.create_workspace"],
                    onClick = onCreateBusinessWorkspace,
                    size = AurevaButtonSize.SMALL,
                    leadingIcon = Icons.Rounded.Add
                )
            }
        } else {
            item {
                val taxLabel = activeWorkspace?.taxSystemLabel ?: FinoraBusinessEngine.defaultTaxSystemForCountry(activeWorkspace?.countryCode)
                val defaultPct = activeWorkspace?.defaultTaxPercent?.let { "$taxLabel ${it}%" } ?: "$taxLabel configured"
                val countryName = CountryRegionCatalog.findByIso(activeWorkspace?.countryCode ?: prefs.countryCode).countryName
                NoticeBanner(
                    title = "Workspace-Isolated Business Ledger",
                    message = "${activeWorkspace?.name ?: "Business"} ($countryName • $defaultPct) stays strictly isolated from Personal & Family records.",
                    icon = Icons.Rounded.BusinessCenter,
                    tone = StatusPillTone.EMERALD
                )
            }
        }

        item {
            AurevaHeroCard {
                Column(verticalArrangement = Arrangement.spacedBy(AurevaSpacing.sm)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = strings["business.net_profit"],
                                style = MaterialTheme.typography.labelLarge,
                                color = extended.heroOnGradient.copy(alpha = 0.85f)
                            )
                            Text(
                                text = formatBusinessMoney(dashboard.netCashFlowMinor, currency, prefs, hideAmt),
                                style = FinancialTextStyles.heroAmount,
                                color = extended.heroOnGradient
                            )
                        }
                        StatusPill(
                            text = if (dashboard.netCashFlowMinor >= 0L) "SURPLUS" else "DEFICIT",
                            tone = if (dashboard.netCashFlowMinor >= 0L) StatusPillTone.EMERALD else StatusPillTone.DESTRUCTIVE
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Paid Sales", style = MaterialTheme.typography.labelSmall, color = extended.heroOnGradient.copy(alpha = 0.78f))
                            Text(formatBusinessMoney(dashboard.paidSalesIncomeMinor, currency, prefs, hideAmt), style = MaterialTheme.typography.titleMedium, color = extended.heroOnGradient)
                            if (dashboard.pendingSalesIncomeMinor > 0L) {
                                Text("Pending: ${formatBusinessMoney(dashboard.pendingSalesIncomeMinor, currency, prefs, hideAmt)}", style = MaterialTheme.typography.labelSmall, color = extended.heroOnGradient.copy(alpha = 0.75f))
                            }
                        }
                        Column(modifier = Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                            Text("Net Purchases", style = MaterialTheme.typography.labelSmall, color = extended.heroOnGradient.copy(alpha = 0.78f))
                            Text(formatBusinessMoney(dashboard.paidPurchaseExpenseMinor, currency, prefs, hideAmt), style = MaterialTheme.typography.titleMedium, color = extended.heroOnGradient)
                            if (dashboard.pendingPurchaseExpenseMinor > 0L) {
                                Text("Pending: ${formatBusinessMoney(dashboard.pendingPurchaseExpenseMinor, currency, prefs, hideAmt)}", style = MaterialTheme.typography.labelSmall, color = extended.heroOnGradient.copy(alpha = 0.75f))
                            }
                        }
                        Column(modifier = Modifier.weight(1f), horizontalAlignment = Alignment.End) {
                            Text("Cash & Bank", style = MaterialTheme.typography.labelSmall, color = extended.heroOnGradient.copy(alpha = 0.78f))
                            Text(formatBusinessMoney(dashboard.balancesSummary.primaryBalanceMinor, currency, prefs, hideAmt), style = MaterialTheme.typography.titleMedium, color = extended.heroOnGradient)
                        }
                    }
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(AurevaSpacing.xs),
                        verticalArrangement = Arrangement.spacedBy(AurevaSpacing.xs)
                    ) {
                        AurevaButton("Add Sale", { onNavigate(FinoraRoutes.PERSONAL_ADD_INCOME) }, size = AurevaButtonSize.SMALL, leadingIcon = Icons.Rounded.Add)
                        AurevaButton("Add Purchase", { onNavigate(FinoraRoutes.PERSONAL_ADD_EXPENSE) }, size = AurevaButtonSize.SMALL, variant = AurevaButtonVariant.OUTLINE)
                        AurevaButton("Receivables", { onNavigate(FinoraRoutes.BUSINESS_OUTSTANDING) }, size = AurevaButtonSize.SMALL, variant = AurevaButtonVariant.OUTLINE)
                    }
                }
            }
        }

        if (dashboard.otherCurrenciesPresent.isNotEmpty() || dashboard.balancesSummary.otherCurrencyTotalsMinor.isNotEmpty()) {
            val others = (dashboard.otherCurrenciesPresent + dashboard.balancesSummary.otherCurrencyTotalsMinor.keys).sorted()
            item {
                NoticeBanner(
                    title = "Historical Multi-Currency Entries Kept Separate",
                    message = "Entries in ${others.joinToString(", ")} are preserved in their original currencies and excluded from $currency KPI totals unless explicitly converted.",
                    icon = Icons.Rounded.Info,
                    tone = StatusPillTone.GOLD
                )
            }
        }

        item {
            EditorialMetricStrip(
                items = listOf(
                    EditorialMetricItem(
                        strings["business.receivables"],
                        if (dashboard.receivablesDueMinor > 0L) formatBusinessMoney(dashboard.receivablesDueMinor, currency, prefs, hideAmt)
                        else if (invoices.isNotEmpty() && outstandingInvoicesMinor > 0L) formatBusinessMoney(outstandingInvoicesMinor, currency, prefs, hideAmt)
                        else formatBusinessMoney(0L, currency, prefs, hideAmt),
                        extended.positive
                    ),
                    EditorialMetricItem(
                        strings["business.payables"],
                        formatBusinessMoney(dashboard.payablesDueMinor, currency, prefs, hideAmt),
                        extended.destructive
                    ),
                    EditorialMetricItem("Inventory SKUs", "${inventory.size}")
                )
            )
        }

        if (chartBuckets.isNotEmpty()) {
            item {
                EditorialSectionHeader(eyebrow = "MONTHLY TREND", title = "Paid Sales vs Purchases")
                FinoraCashflowComparisonChart(
                    buckets = chartBuckets,
                    currencyCode = currency,
                    digitGrouping = prefs.digitGrouping,
                    currencyPlacement = prefs.currencyPlacement,
                    decimalPrecision = CountryRegionCatalog.currencyScale(currency),
                    hideValues = hideAmt
                )
            }
        }

        if (dashboard.categoryExpenseMinor.isNotEmpty()) {
            item {
                RealCategoryBreakdownView(
                    title = "Business Expense Breakdown ($currency)",
                    categoryTotalsMinor = dashboard.categoryExpenseMinor,
                    currencyCode = currency,
                    emptyMessage = "Record business purchases or operating expenses to inspect categories."
                )
            }
        }

        if (dashboard.recentTransactions.isNotEmpty()) {
            item {
                EditorialSectionHeader(eyebrow = "RECENT ACTIVITY", title = "Latest Business Entries")
                EditorialLedgerSection {
                    dashboard.recentTransactions.forEachIndexed { idx, tx ->
                        val party = tx.partyName?.takeIf { it.isNotBlank() }?.let { " • $it" }.orEmpty()
                        val statusTag = tx.resolvedPaymentStatus().label
                        EditorialListRow(
                            title = tx.title,
                            subtitle = "${tx.category}$party • $statusTag",
                            trailingPrimary = formatBusinessMoney(tx.amountMinor, tx.currency, prefs, hideAmt),
                            trailingSecondary = FinoraDomainEngine.formatDateWithPattern(tx.dateEpochMs, prefs.dateFormatPattern, prefs.resolvedTimeZoneId()),
                            showChevron = true,
                            showBottomDivider = idx < dashboard.recentTransactions.lastIndex,
                            onClick = { onNavigate(FinoraRoutes.transactionDetail(tx.id)) }
                        )
                    }
                }
            }
        }

        item {
            EditorialSectionHeader(eyebrow = "BUSINESS MODULES", title = "All Business Pages")
            EditorialLedgerSection {
                EditorialListRow("Sales Register", "Recorded business inflows & paid/pending status", leadingIcon = Icons.Rounded.Payments, showChevron = true, onClick = { onNavigate(FinoraRoutes.BUSINESS_SALES) })
                EditorialListRow("Purchase & Expense Register", "Vendor & operating outflows with tax breakdown", leadingIcon = Icons.Rounded.ReceiptLong, showChevron = true, onClick = { onNavigate(FinoraRoutes.BUSINESS_PURCHASES) })
                EditorialListRow("Cash Book", "Complete chronological business ledger", leadingIcon = Icons.Rounded.Description, showChevron = true, onClick = { onNavigate(FinoraRoutes.BUSINESS_CASH_BOOK) })
                EditorialListRow("Receivables & Payables", "${dashboard.activeReceivablesCount} receivable(s), ${dashboard.activePayablesCount} payable(s)", leadingIcon = Icons.Rounded.Payments, showChevron = true, onClick = { onNavigate(FinoraRoutes.BUSINESS_OUTSTANDING) })
                EditorialListRow("Customer Directory", "Manage business customers & Khata links", leadingIcon = Icons.Rounded.People, showChevron = true, onClick = { onNavigate(FinoraRoutes.BUSINESS_CUSTOMERS) })
                EditorialListRow("Supplier Directory", "Manage vendors, suppliers & Khata links", leadingIcon = Icons.Rounded.Storefront, showChevron = true, onClick = { onNavigate(FinoraRoutes.BUSINESS_SUPPLIERS) })
                EditorialListRow("Stock / Inventory Foundation", "Track item quantities & unit value", leadingIcon = Icons.Rounded.Inventory2, showChevron = true, onClick = { onNavigate(FinoraRoutes.BUSINESS_INVENTORY) })
                EditorialListRow("Invoices (${invoices.size})", "Create, track & settle client invoices", leadingIcon = Icons.Rounded.Description, showChevron = true, onClick = { onNavigate(FinoraRoutes.BUSINESS_INVOICES) })
                EditorialListRow("Tax / GST Bookkeeping", "Tax slabs, GST/VAT register & honest disclosure", leadingIcon = Icons.Rounded.Settings, showChevron = true, onClick = { onNavigate(FinoraRoutes.BUSINESS_GST_SETTINGS) })
                EditorialListRow("Business Reports", "Profit/loss, period comparison & category reports", leadingIcon = Icons.Rounded.PieChart, showChevron = true, onClick = { onNavigate(FinoraRoutes.BUSINESS_REPORTS) })
                EditorialListRow("Business Settings", "Workspace profile, currency, region & tax config", leadingIcon = Icons.Rounded.Settings, showChevron = true, showBottomDivider = false, onClick = { onNavigate(FinoraRoutes.BUSINESS_SETTINGS) })
            }
        }
    }
}

@Composable
fun BusinessDirectoryScreen(
    relationship: ContactRelationship,
    contacts: List<WorkspaceContactDoc>,
    canWrite: Boolean,
    onAddContact: (String, String, String?, ContactImportSource, ContactRelationship, (String?) -> Unit) -> Unit,
    onOpenLedger: (String) -> Unit,
    onBack: () -> Unit
) {
    val filtered = remember(contacts, relationship) {
        contacts.filter { it.resolvedRelationship() == relationship }
    }
    var showAdd by remember { mutableStateOf(false) }
    var name by remember { mutableStateOf("") }
    var phone by remember { mutableStateOf("") }
    var notes by remember { mutableStateOf("") }
    var errMsg by remember { mutableStateOf<String?>(null) }
    var submitting by remember { mutableStateOf(false) }

    if (showAdd) {
        AurevaModalDialog(
            title = "Add ${relationship.label}",
            icon = Icons.Rounded.People,
            onDismiss = { showAdd = false },
            primaryActionLabel = "Save",
            primaryLoading = submitting,
            onPrimaryAction = {
                if (submitting) return@AurevaModalDialog
                submitting = true
                onAddContact(name, phone, notes, ContactImportSource.MANUAL, relationship) { err ->
                    submitting = false
                    if (err == null) {
                        showAdd = false
                        name = ""
                        phone = ""
                        notes = ""
                        errMsg = null
                    } else errMsg = err
                }
            },
            secondaryActionLabel = "Cancel",
            onSecondaryAction = { showAdd = false }
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(AurevaSpacing.sm)) {
                AurevaTextField(value = name, onValueChange = { name = it; errMsg = null }, label = "${relationship.label} Name *")
                AurevaTextField(
                    value = phone,
                    onValueChange = { phone = it; errMsg = null },
                    label = "Phone Number *",
                    errorText = errMsg,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone)
                )
                AurevaTextField(value = notes, onValueChange = { notes = it.take(300) }, label = "Business Notes / GSTIN (Optional)")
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
                eyebrow = "BUSINESS DIRECTORY",
                title = "${relationship.label}s",
                subtitle = "${filtered.size} saved ${relationship.label.lowercase()}(s)",
                onBack = onBack,
                trailing = if (canWrite) {
                    { AurevaButton("Add", { showAdd = true }, size = AurevaButtonSize.SMALL, leadingIcon = Icons.Rounded.Add) }
                } else null
            )
        }
        if (filtered.isEmpty()) {
            item {
                EditorialEmptyState(
                    title = "No ${relationship.label.lowercase()}s added yet",
                    message = "Add real ${relationship.label.lowercase()} records to link them with invoices and Digital Udhar Khata.",
                    primaryActionLabel = if (canWrite) "Add ${relationship.label}" else null,
                    onPrimaryAction = if (canWrite) ({ showAdd = true }) else null
                )
            }
        } else {
            item {
                EditorialLedgerSection {
                    filtered.forEachIndexed { idx, c ->
                        EditorialListRow(
                            title = c.fullName,
                            subtitle = listOfNotNull(c.phoneNumber, c.notes).joinToString(" • "),
                            showChevron = true,
                            showBottomDivider = idx < filtered.lastIndex,
                            onClick = { onOpenLedger(c.id) }
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun BusinessRegisterScreen(
    title: String,
    subtitle: String,
    transactions: List<TransactionDoc>,
    filterKind: TransactionKind?, // null = all (Cash Book)
    canWrite: Boolean,
    onAddRecord: () -> Unit,
    onOpenTransaction: (String) -> Unit,
    onBack: () -> Unit,
    prefs: UserUiPreferences = UserUiPreferences(),
    onTogglePaymentStatus: ((TransactionDoc, PaymentStatus, (String?) -> Unit) -> Unit)? = null
) {
    val extended = LocalAurevaColors.current
    val hideAmt = prefs.hideBalanceOnDashboard
    var searchQuery by remember { mutableStateOf("") }
    var statusFilter by remember { mutableStateOf("All") }
    var methodFilter by remember { mutableStateOf("All") }

    val baseRows = remember(transactions, filterKind) {
        val kindFiltered = if (filterKind == null) transactions else transactions.filter { it.resolvedKind() == filterKind }
        kindFiltered.sortedByDescending { it.dateEpochMs }
    }

    val filteredRows = remember(baseRows, searchQuery, statusFilter, methodFilter) {
        val q = searchQuery.trim().lowercase()
        baseRows.filter { tx ->
            val matchesQuery = q.isEmpty() ||
                tx.title.lowercase().contains(q) ||
                tx.category.lowercase().contains(q) ||
                tx.partyName.orEmpty().lowercase().contains(q)
            val matchesStatus = when (statusFilter) {
                "Paid" -> tx.resolvedPaymentStatus() == PaymentStatus.PAID
                "Pending" -> tx.resolvedPaymentStatus() == PaymentStatus.PENDING
                else -> true
            }
            val matchesMethod = when (methodFilter) {
                "All" -> true
                else -> tx.resolvedPaymentMethod()?.name == methodFilter
            }
            matchesQuery && matchesStatus && matchesMethod
        }
    }

    val summaryCurrency = filteredRows.firstOrNull()?.currency ?: baseRows.firstOrNull()?.currency ?: prefs.primaryCurrency
    val matchingCurr = filteredRows.filter { it.currency.equals(summaryCurrency, ignoreCase = true) }
    val paidTotalMinor = matchingCurr.filter { it.resolvedPaymentStatus() == PaymentStatus.PAID }.sumOf { it.amountMinor }
    val pendingTotalMinor = matchingCurr.filter { it.resolvedPaymentStatus() == PaymentStatus.PENDING }.sumOf { it.amountMinor }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .testTag("business_register_screen"),
        contentPadding = PaddingValues(AurevaSpacing.md),
        verticalArrangement = Arrangement.spacedBy(AurevaSpacing.md)
    ) {
        item {
            EditorialPageHeader(
                eyebrow = "BUSINESS BOOKS",
                title = title,
                subtitle = subtitle,
                onBack = onBack,
                trailing = if (canWrite) {
                    { AurevaButton("Record", onAddRecord, size = AurevaButtonSize.SMALL, leadingIcon = Icons.Rounded.Add) }
                } else null
            )
        }
        item {
            AurevaTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                label = "Search entries, category or party",
                leadingIcon = Icons.Rounded.Search
            )
        }
        item {
            AurevaFilterChips(
                options = listOf("All", "Paid", "Pending"),
                selectedOption = statusFilter,
                onSelect = { statusFilter = it }
            )
        }
        item {
            AurevaFilterChips(
                options = listOf("All", "CASH", "BANK_TRANSFER", "CARD", "UPI", "CHEQUE", "OTHER"),
                selectedOption = methodFilter,
                onSelect = { methodFilter = it }
            )
        }
        if (filteredRows.isNotEmpty()) {
            item {
                EditorialMetricStrip(
                    items = listOf(
                        EditorialMetricItem("Entries", "${filteredRows.size}"),
                        EditorialMetricItem("Paid ($summaryCurrency)", formatBusinessMoney(paidTotalMinor, summaryCurrency, prefs, hideAmt), extended.positive),
                        EditorialMetricItem("Pending ($summaryCurrency)", formatBusinessMoney(pendingTotalMinor, summaryCurrency, prefs, hideAmt), extended.brandGoldInk)
                    )
                )
            }
        }
        if (filteredRows.isEmpty()) {
            item {
                EditorialEmptyState(
                    title = if (baseRows.isEmpty()) "No entries in $title yet" else "No matching entries",
                    message = if (baseRows.isEmpty()) {
                        "All entries here are backed strictly by your real Firestore workspace transactions."
                    } else {
                        "Try adjusting your search query, payment status, or payment method filter."
                    },
                    primaryActionLabel = if (canWrite && baseRows.isEmpty()) "Add Entry" else null,
                    onPrimaryAction = if (canWrite && baseRows.isEmpty()) onAddRecord else null
                )
            }
        } else {
            item {
                EditorialLedgerSection {
                    filteredRows.forEachIndexed { idx, tx ->
                        val payStatus = tx.resolvedPaymentStatus()
                        val isPending = payStatus == PaymentStatus.PENDING
                        val nextTarget = if (isPending) PaymentStatus.PAID else PaymentStatus.PENDING
                        val meta = buildList {
                            add(tx.category)
                            tx.partyName?.takeIf { it.isNotBlank() }?.let { add(it) }
                            tx.paymentMethod?.let { add(PaymentMethod.fromWire(it).label) }
                            add(FinoraDomainEngine.formatDateWithPattern(tx.dateEpochMs, prefs.dateFormatPattern, prefs.resolvedTimeZoneId()))
                            if ((tx.taxMinor ?: 0L) > 0L) {
                                add("Tax: ${formatBusinessMoney(tx.taxMinor!!, tx.currency, prefs, hideAmt)}")
                            }
                        }.joinToString(" • ")
                        EditorialListRow(
                            title = tx.title,
                            subtitle = meta,
                            trailingPrimary = formatBusinessMoney(tx.amountMinor, tx.currency, prefs, hideAmt),
                            trailingSecondary = payStatus.label,
                            showChevron = true,
                            showBottomDivider = idx < filteredRows.lastIndex || (canWrite && onTogglePaymentStatus != null && tx.resolvedKind() != TransactionKind.TRANSFER),
                            onClick = { onOpenTransaction(tx.id) }
                        )
                        if (canWrite && onTogglePaymentStatus != null && tx.resolvedKind() != TransactionKind.TRANSFER) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = AurevaSpacing.md, vertical = AurevaSpacing.xs),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                StatusPill(
                                    text = payStatus.label.uppercase(),
                                    tone = if (isPending) StatusPillTone.GOLD else StatusPillTone.EMERALD
                                )
                                AurevaButton(
                                    text = if (isPending) "Mark Paid" else "Mark Pending",
                                    onClick = { onTogglePaymentStatus(tx, nextTarget) { } },
                                    variant = AurevaButtonVariant.OUTLINE,
                                    size = AurevaButtonSize.SMALL
                                )
                            }
                            if (idx < filteredRows.lastIndex) {
                                HorizontalDivider(color = extended.subtleBorder.copy(alpha = 0.6f))
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun BusinessInventoryScreen(
    items: List<InventoryItemDoc>,
    canWrite: Boolean,
    onAddItem: (String, String?, String, String, (String?) -> Unit) -> Unit,
    onUpdateQty: (InventoryItemDoc, Long) -> Unit,
    onDeleteItem: (InventoryItemDoc) -> Unit,
    onBack: () -> Unit
) {
    val extended = LocalAurevaColors.current
    var showAdd by remember { mutableStateOf(false) }
    var name by remember { mutableStateOf("") }
    var sku by remember { mutableStateOf("") }
    var qty by remember { mutableStateOf("1") }
    var price by remember { mutableStateOf("") }
    var errMsg by remember { mutableStateOf<String?>(null) }
    var submitting by remember { mutableStateOf(false) }
    var pendingDeleteItem by remember { mutableStateOf<InventoryItemDoc?>(null) }

    if (pendingDeleteItem != null) {
        val target = pendingDeleteItem!!
        EditorialDestructiveConfirmDialog(
            title = "Delete Inventory SKU?",
            message = "This permanently removes '${target.name}' from your business inventory.",
            onConfirm = {
                pendingDeleteItem = null
                onDeleteItem(target)
            },
            onDismiss = { pendingDeleteItem = null }
        )
    }

    if (showAdd) {
        AurevaModalDialog(
            title = "Add Inventory Item",
            icon = Icons.Rounded.Inventory2,
            onDismiss = { showAdd = false },
            primaryActionLabel = "Save Item",
            primaryLoading = submitting,
            onPrimaryAction = {
                if (submitting) return@AurevaModalDialog
                submitting = true
                onAddItem(name, sku, qty, price) { err ->
                    submitting = false
                    if (err == null) {
                        showAdd = false; name = ""; sku = ""; qty = "1"; price = ""; errMsg = null
                    } else errMsg = err
                }
            },
            secondaryActionLabel = "Cancel",
            onSecondaryAction = { showAdd = false }
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(AurevaSpacing.sm)) {
                AurevaTextField(value = name, onValueChange = { name = it; errMsg = null }, label = "Item Name *")
                AurevaTextField(value = sku, onValueChange = { sku = it.take(40) }, label = "SKU / Code (Optional)")
                AurevaTextField(value = qty, onValueChange = { qty = it.filter(Char::isDigit) }, label = "Opening Quantity *", keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
                AurevaTextField(value = price, onValueChange = { price = it; errMsg = null }, label = "Unit Price *", placeholder = "0.00", errorText = errMsg, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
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
                eyebrow = "BUSINESS OPERATIONS",
                title = "Stock & Inventory",
                subtitle = "${items.size} tracked SKU(s)",
                onBack = onBack,
                trailing = if (canWrite) {
                    { AurevaButton("Add SKU", { showAdd = true }, size = AurevaButtonSize.SMALL, leadingIcon = Icons.Rounded.Add) }
                } else null
            )
        }
        if (items.isEmpty()) {
            item {
                EditorialEmptyState(
                    title = "Inventory is empty",
                    message = "Add real products or stock items to monitor on-hand quantities and stock valuation.",
                    primaryActionLabel = if (canWrite) "Add First Item" else null,
                    onPrimaryAction = if (canWrite) ({ showAdd = true }) else null
                )
            }
        } else {
            item {
                EditorialLedgerSection {
                    items.forEachIndexed { idx, item ->
                        Column(modifier = Modifier.padding(AurevaSpacing.md)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(item.name, style = MaterialTheme.typography.titleSmall, color = extended.textPrimary)
                                    Text(
                                        text = listOfNotNull(item.sku?.let { "SKU: $it" }, "Unit: ${MoneyAmount(item.unitPriceMinor, item.currency).format()}").joinToString(" • "),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = extended.textSecondary
                                    )
                                }
                                Text("Qty: ${item.quantity}", style = FinancialTextStyles.tableAmount, color = extended.brandEmerald)
                            }
                            if (canWrite) {
                                Spacer(modifier = Modifier.height(AurevaSpacing.xs))
                                Row(horizontalArrangement = Arrangement.spacedBy(AurevaSpacing.xs)) {
                                    AurevaButton("+1 Stock", { onUpdateQty(item, item.quantity + 1L) }, variant = AurevaButtonVariant.OUTLINE, size = AurevaButtonSize.SMALL)
                                    AurevaButton("-1 Stock", { if (item.quantity > 0L) onUpdateQty(item, item.quantity - 1L) }, variant = AurevaButtonVariant.OUTLINE, size = AurevaButtonSize.SMALL, enabled = item.quantity > 0L)
                                    IconButton(onClick = { pendingDeleteItem = item }) {
                                        Icon(Icons.Rounded.DeleteOutline, contentDescription = "Delete SKU", tint = extended.destructive)
                                    }
                                }
                            }
                        }
                        if (idx < items.lastIndex) HorizontalDivider(color = extended.subtleBorder)
                    }
                }
            }
        }
    }
}

@Composable
fun BusinessInvoicesScreen(
    onlyOutstanding: Boolean,
    invoices: List<InvoiceDoc>,
    canWrite: Boolean,
    onCreateInvoice: () -> Unit,
    onOpenInvoice: (String) -> Unit,
    onBack: () -> Unit
) {
    val extended = LocalAurevaColors.current
    val shown = remember(invoices, onlyOutstanding) {
        if (onlyOutstanding) invoices.filter { it.status != "PAID" } else invoices
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .testTag("business_invoices_screen"),
        contentPadding = PaddingValues(AurevaSpacing.md),
        verticalArrangement = Arrangement.spacedBy(AurevaSpacing.md)
    ) {
        item {
            EditorialPageHeader(
                eyebrow = "BUSINESS BILLING",
                title = if (onlyOutstanding) "Outstanding Payments" else "Invoices",
                subtitle = "${shown.size} invoice(s)",
                onBack = onBack,
                trailing = if (canWrite) {
                    { AurevaButton("New Invoice", onCreateInvoice, size = AurevaButtonSize.SMALL, leadingIcon = Icons.Rounded.Add, testTag = "create_invoice_nav_button") }
                } else null
            )
        }
        if (shown.isEmpty()) {
            item {
                EditorialEmptyState(
                    title = if (onlyOutstanding) "No outstanding invoices" else "No invoices created yet",
                    message = "Create real client invoices with optional GST calculation and payment status tracking.",
                    primaryActionLabel = if (canWrite) "Create First Invoice" else null,
                    onPrimaryAction = if (canWrite) onCreateInvoice else null
                )
            }
        } else {
            item {
                EditorialLedgerSection {
                    shown.forEachIndexed { idx, inv ->
                        EditorialListRow(
                            title = "${inv.invoiceNumber} • ${inv.customerName}",
                            subtitle = "GST ${inv.gstPercent}%${inv.dueDateLabel?.let { " • Due $it" } ?: ""}",
                            trailingPrimary = MoneyAmount(inv.totalMinor, inv.currency).format(),
                            trailingSecondary = inv.status,
                            trailingColor = if (inv.status == "PAID") extended.positive else extended.brandGoldInk,
                            showChevron = true,
                            showBottomDivider = idx < shown.lastIndex,
                            onClick = { onOpenInvoice(inv.id) }
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun BusinessCreateInvoiceScreen(
    currency: String,
    onSaveInvoice: (String, String, String?, String, Int, String?, String?, String?, (String?) -> Unit) -> Unit,
    onBack: () -> Unit
) {
    val extended = LocalAurevaColors.current
    var invoiceNo by remember { mutableStateOf("INV-001") }
    var customerName by remember { mutableStateOf("") }
    var subtotalInput by remember { mutableStateOf("") }
    var gstPercent by remember { mutableIntStateOf(18) }
    var dueDate by remember { mutableStateOf("") }
    var gstin by remember { mutableStateOf("") }
    var notes by remember { mutableStateOf("") }
    var errMsg by remember { mutableStateOf<String?>(null) }
    var submitting by remember { mutableStateOf(false) }
    var showDiscardDialog by remember { mutableStateOf(false) }

    val hasUnsavedChanges = !submitting && (
        customerName.isNotBlank() || subtotalInput.isNotBlank() || gstin.isNotBlank() || dueDate.isNotBlank() || notes.isNotBlank()
    )
    val handleBack: () -> Unit = {
        if (hasUnsavedChanges) showDiscardDialog = true else onBack()
    }
    BackHandler(enabled = hasUnsavedChanges) { showDiscardDialog = true }

    if (showDiscardDialog) {
        UnsavedChangesConfirmDialog(
            title = "Discard Draft Invoice?",
            message = "You have unsaved fields on this invoice. Leaving now will discard them.",
            onKeepEditing = { showDiscardDialog = false },
            onDiscard = {
                showDiscardDialog = false
                onBack()
            }
        )
    }

    val parsedSub = FinoraDomainEngine.parseMajorToMinorUnits(subtotalInput) ?: 0L
    val (gstMinor, totalMinor) = FinoraDomainEngine.computeInvoiceTotals(parsedSub, gstPercent)

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .testTag("business_create_invoice_screen"),
        contentPadding = PaddingValues(AurevaSpacing.md),
        verticalArrangement = Arrangement.spacedBy(AurevaSpacing.md)
    ) {
        item {
            EditorialPageHeader(
                eyebrow = "BUSINESS BILLING",
                title = "Create Invoice",
                subtitle = "Real GST arithmetic with transparent compliance disclosure",
                onBack = handleBack
            )
        }
        item {
            NoticeBanner(
                title = "GST Field Disclaimer",
                message = "FINORA supports GST rate calculation and optional GSTIN fields for clean business bookkeeping. Automated government GST return filing and official IRP e-invoicing are not provided in this release.",
                icon = Icons.Rounded.Info,
                tone = StatusPillTone.GOLD
            )
        }
        item { AurevaTextField(value = invoiceNo, onValueChange = { invoiceNo = it.take(40) }, label = "Invoice Number *") }
        item { AurevaTextField(value = customerName, onValueChange = { customerName = it; errMsg = null }, label = "Customer Name *") }
        item {
            AurevaTextField(
                value = subtotalInput,
                onValueChange = { subtotalInput = it; errMsg = null },
                label = "Subtotal ($currency) *",
                placeholder = "0.00",
                errorText = errMsg,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal)
            )
        }
        item {
            Text("GST Rate (%)", style = MaterialTheme.typography.labelLarge, color = extended.textPrimary)
            Spacer(modifier = Modifier.height(AurevaSpacing.xs))
            AurevaFilterChips(
                options = listOf("0%", "5%", "12%", "18%", "28%"),
                selectedOption = "$gstPercent%",
                onSelect = { gstPercent = it.removeSuffix("%").toIntOrNull() ?: 0 }
            )
        }
        item {
            EditorialMetricStrip(
                items = listOf(
                    EditorialMetricItem("Subtotal", MoneyAmount(parsedSub, currency).format()),
                    EditorialMetricItem("GST ($gstPercent%)", MoneyAmount(gstMinor, currency).format()),
                    EditorialMetricItem("Total", MoneyAmount(totalMinor, currency).format(), extended.positive)
                )
            )
        }
        item { AurevaTextField(value = gstin, onValueChange = { gstin = it.uppercase().take(20) }, label = "GSTIN (Optional)") }
        item { AurevaTextField(value = dueDate, onValueChange = { dueDate = it.take(40) }, label = "Due Date (Optional)", placeholder = "e.g., 30 Nov 2026") }
        item { AurevaTextField(value = notes, onValueChange = { notes = it.take(300) }, label = "Line Items / Notes (Optional)") }
        item {
            AurevaButton(
                text = "Save Invoice",
                onClick = {
                    submitting = true
                    onSaveInvoice(invoiceNo, customerName, null, subtotalInput, gstPercent, dueDate, gstin, notes) { err ->
                        submitting = false
                        if (err == null) onBack() else errMsg = err
                    }
                },
                loading = submitting,
                size = AurevaButtonSize.LARGE,
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

@Composable
fun BusinessInvoiceDetailScreen(
    invoice: InvoiceDoc?,
    canWrite: Boolean,
    onUpdateStatus: (InvoiceDoc, String) -> Unit,
    onDeleteInvoice: (InvoiceDoc) -> Unit,
    onBack: () -> Unit
) {
    var confirmDelete by remember { mutableStateOf(false) }
    if (invoice != null && confirmDelete) {
        EditorialDestructiveConfirmDialog(
            title = "Delete Invoice ${invoice.invoiceNumber}?",
            message = "This permanently removes the invoice from Cloud Firestore.",
            onConfirm = {
                confirmDelete = false
                onDeleteInvoice(invoice)
                onBack()
            },
            onDismiss = { confirmDelete = false }
        )
    }
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(AurevaSpacing.md),
        verticalArrangement = Arrangement.spacedBy(AurevaSpacing.md)
    ) {
        item {
            EditorialPageHeader(
                eyebrow = "INVOICE DETAIL",
                title = invoice?.invoiceNumber ?: "Invoice Not Found",
                subtitle = invoice?.customerName,
                onBack = onBack,
                trailing = if (invoice != null && canWrite) {
                    { AurevaButton("Delete", { confirmDelete = true }, variant = AurevaButtonVariant.DESTRUCTIVE, size = AurevaButtonSize.SMALL) }
                } else null
            )
        }
        if (invoice != null) {
            item {
                EditorialLedgerSection {
                    EditorialListRow("Status", trailingPrimary = invoice.status)
                    EditorialListRow("Subtotal", trailingPrimary = MoneyAmount(invoice.subtotalMinor, invoice.currency).format())
                    EditorialListRow("GST (${invoice.gstPercent}%)", trailingPrimary = MoneyAmount(invoice.gstMinor, invoice.currency).format())
                    EditorialListRow("Total Due", trailingPrimary = MoneyAmount(invoice.totalMinor, invoice.currency).format())
                    EditorialListRow("GSTIN", trailingPrimary = invoice.gstinOptional ?: "Not specified")
                    EditorialListRow("Due Date", trailingPrimary = invoice.dueDateLabel ?: "Not specified")
                    EditorialListRow("Notes", subtitle = invoice.notes ?: "None", showBottomDivider = false)
                }
            }
            if (canWrite) {
                item {
                    AurevaFilterChips(
                        options = listOf("DRAFT", "SENT", "PARTIAL", "PAID", "OVERDUE"),
                        selectedOption = invoice.status,
                        onSelect = { status -> onUpdateStatus(invoice, status) }
                    )
                }
            }
        }
    }
}

