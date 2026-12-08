package com.example.ui.screens.family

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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import com.example.ui.icons.AdminPanelSettings
import androidx.compose.material.icons.rounded.CheckCircle
import com.example.ui.icons.DeleteOutline
import com.example.ui.icons.Groups
import com.example.ui.icons.History
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.MailOutline
import com.example.ui.icons.PieChart
import com.example.ui.icons.ReceiptLong
import com.example.ui.icons.Savings
import com.example.ui.icons.Shield
import com.example.ui.icons.Splitscreen
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.core.domain.FinoraDomainEngine
import com.example.core.domain.FinoraFamilyEngine
import com.example.core.firebase.BudgetDoc
import com.example.core.firebase.DebtOrBillDoc
import com.example.core.firebase.FamilySplitDoc
import com.example.core.firebase.RecurringPaymentDoc
import com.example.core.firebase.SavingsContributionDoc
import com.example.core.firebase.SavingsGoalDoc
import com.example.core.firebase.TransactionDoc
import com.example.core.firebase.WorkspaceDoc
import com.example.core.firebase.WorkspaceMembershipDoc
import com.example.core.firebase.WorkspaceRole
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
import com.example.ui.components.NoticeBanner
import com.example.ui.components.RealBudgetProgressBar
import com.example.ui.components.RealCategoryBreakdownView
import com.example.ui.components.StatusPill
import com.example.ui.components.StatusPillTone
import com.example.ui.theme.FinancialTextStyles
import com.example.ui.tokens.AurevaSpacing
import com.example.ui.tokens.LocalAurevaColors
import java.util.TimeZone

internal fun formatFamilyMoney(minor: Long, currency: String, prefs: UserUiPreferences, hidden: Boolean = false): String {
    if (hidden) return FinoraFamilyEngine.privacySafeAmountText(minor, currency, true)
    return MoneyAmount(minor, currency).formatWithConfig(
        grouping = prefs.digitGrouping,
        placement = prefs.currencyPlacement,
        precisionOverride = CountryRegionCatalog.currencyScale(currency)
    )
}

@Composable
fun FamilyOverviewScreen(
    activeWorkspace: WorkspaceDoc?,
    memberships: List<WorkspaceMembershipDoc>,
    splits: List<FamilySplitDoc>,
    onOpenCreateFamilyWorkspace: () -> Unit,
    onNavigate: (String) -> Unit,
    onBack: () -> Unit,
    transactions: List<TransactionDoc> = emptyList(),
    budgets: List<BudgetDoc> = emptyList(),
    goals: List<SavingsGoalDoc> = emptyList(),
    contributions: List<SavingsContributionDoc> = emptyList(),
    debtsAndBills: List<DebtOrBillDoc> = emptyList(),
    recurringPayments: List<RecurringPaymentDoc> = emptyList(),
    currentUserId: String = "",
    currentUserDisplayName: String? = null,
    effectiveRole: WorkspaceRole = WorkspaceRole.OWNER,
    prefs: UserUiPreferences = UserUiPreferences()
) {
    val extended = LocalAurevaColors.current
    val strings = LocalAppStrings.current
    val isFamilyWorkspace = activeWorkspace?.resolvedType() == WorkspaceType.FAMILY
    val currency = activeWorkspace?.currency ?: prefs.primaryCurrency
    val tz = remember(prefs.timeZoneId) { TimeZone.getTimeZone(prefs.resolvedTimeZoneId()) }

    val dashboard = remember(
        currency,
        transactions,
        budgets,
        goals,
        contributions,
        debtsAndBills,
        recurringPayments,
        splits,
        memberships,
        currentUserId,
        currentUserDisplayName,
        tz
    ) {
        FinoraFamilyEngine.computeFamilyDashboard(
            workspaceCurrency = currency,
            transactions = transactions,
            budgets = budgets,
            goals = goals,
            contributions = contributions,
            debtsAndBills = debtsAndBills,
            recurringPayments = recurringPayments,
            splits = splits,
            memberships = memberships,
            currentUid = currentUserId,
            currentUserDisplayName = currentUserDisplayName,
            timeZone = tz
        )
    }
    val hideAmt = prefs.hideBalanceOnDashboard

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .testTag("family_overview_screen"),
        contentPadding = PaddingValues(AurevaSpacing.md),
        verticalArrangement = Arrangement.spacedBy(AurevaSpacing.md)
    ) {
        item {
            EditorialPageHeader(
                eyebrow = strings["family.eyebrow"],
                title = strings["family.overview_title"],
                subtitle = "${activeWorkspace?.name ?: "Household Collaboration"} • ${effectiveRole.name}",
                onBack = onBack
            )
        }

        if (!isFamilyWorkspace) {
            item {
                NoticeBanner(
                    title = "Currently Viewing ${activeWorkspace?.type ?: "PERSONAL"} Workspace",
                    message = "Create or switch to a dedicated FAMILY workspace so household budgets, shared expenses, and family roles remain strictly isolated from personal records.",
                    icon = Icons.Rounded.Groups,
                    tone = StatusPillTone.GOLD
                )
            }
            item {
                AurevaButton(
                    text = "Create Dedicated Family Workspace",
                    onClick = onOpenCreateFamilyWorkspace,
                    variant = AurevaButtonVariant.PRIMARY,
                    size = AurevaButtonSize.SMALL,
                    leadingIcon = Icons.Rounded.Add,
                    testTag = "family_create_workspace_button"
                )
            }
        } else {
            item {
                NoticeBanner(
                    title = "Isolated Household Ledger",
                    message = "Family data is strictly isolated from Personal and Business workspaces. Access role: ${effectiveRole.name}.",
                    icon = Icons.Rounded.Shield,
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
                        Column {
                            Text("HOUSEHOLD NET SAVINGS ($currency)", style = MaterialTheme.typography.labelSmall, color = extended.textMuted)
                            Text(
                                text = formatFamilyMoney(dashboard.familyNetSavingsMinor, currency, prefs, hideAmt),
                                style = FinancialTextStyles.heroAmount,
                                color = if (dashboard.familyNetSavingsMinor >= 0L) extended.positive else extended.destructive
                            )
                        }
                        StatusPill("${memberships.size.coerceAtLeast(activeWorkspace?.memberUids?.size ?: 1)} Members", tone = StatusPillTone.EMERALD)
                    }
                    HorizontalDivider(color = extended.subtleBorder)
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Column {
                            Text("Family Income", style = MaterialTheme.typography.labelSmall, color = extended.textSecondary)
                            Text(formatFamilyMoney(dashboard.familyIncomeMinor, currency, prefs, hideAmt), style = FinancialTextStyles.tableAmount, color = extended.positive)
                        }
                        Column(horizontalAlignment = Alignment.End) {
                            Text("Family Expenses", style = MaterialTheme.typography.labelSmall, color = extended.textSecondary)
                            Text(formatFamilyMoney(dashboard.familyExpenseMinor, currency, prefs, hideAmt), style = FinancialTextStyles.tableAmount, color = extended.textPrimary)
                        }
                    }
                    if (dashboard.otherCurrenciesPresent.isNotEmpty()) {
                        Text(
                            text = "Note: Records in ${dashboard.otherCurrenciesPresent.joinToString(", ")} are shown separately in Savings/Transactions without silent conversion.",
                            style = MaterialTheme.typography.labelSmall,
                            color = extended.textMuted
                        )
                    }
                }
            }
        }

        item {
            EditorialMetricStrip(
                items = listOf(
                    EditorialMetricItem("Budgets", "${dashboard.overallBudgetUtilizationPercent}% used"),
                    EditorialMetricItem("Upcoming Bills", "${dashboard.upcomingBillsCount}"),
                    EditorialMetricItem("Open Splits", "${dashboard.openSplitsCount}")
                )
            )
        }

        if (dashboard.budgetItems.isNotEmpty()) {
            item {
                EditorialSectionHeader(eyebrow = "BUDGETS", title = "Family Budget Utilization")
                EditorialLedgerSection {
                    Column(
                        modifier = Modifier.padding(AurevaSpacing.md),
                        verticalArrangement = Arrangement.spacedBy(AurevaSpacing.sm)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                "${formatFamilyMoney(dashboard.totalBudgetSpentMinor, currency, prefs, hideAmt)} of ${formatFamilyMoney(dashboard.totalBudgetLimitMinor, currency, prefs, hideAmt)}",
                                style = MaterialTheme.typography.titleSmall,
                                color = extended.textPrimary
                            )
                            Text("${dashboard.budgetItems.size} active/tracked", style = MaterialTheme.typography.bodySmall, color = extended.textSecondary)
                        }
                        LinearProgressIndicator(
                            progress = { (dashboard.overallBudgetUtilizationPercent / 100f).coerceIn(0f, 1f) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(8.dp)
                                .clip(RoundedCornerShape(4.dp)),
                            color = if (dashboard.overallBudgetUtilizationPercent > 100) extended.destructive else extended.brandEmerald,
                            trackColor = extended.subtleBorder
                        )
                        AurevaButton(
                            text = "Open Family Budgets",
                            onClick = { onNavigate(FinoraRoutes.FAMILY_BUDGETS) },
                            variant = AurevaButtonVariant.OUTLINE,
                            size = AurevaButtonSize.SMALL
                        )
                    }
                }
            }
        }

        item {
            EditorialSectionHeader(eyebrow = "SHARED SAVINGS", title = "Family Goals (${dashboard.activeGoalsCount} active)")
            EditorialLedgerSection {
                Column(
                    modifier = Modifier.padding(AurevaSpacing.md),
                    verticalArrangement = Arrangement.spacedBy(AurevaSpacing.xs)
                ) {
                    Text(
                        text = if (dashboard.totalGoalsTargetMinor > 0L) {
                            "${formatFamilyMoney(dashboard.totalGoalsSavedMinor, currency, prefs, hideAmt)} saved toward ${formatFamilyMoney(dashboard.totalGoalsTargetMinor, currency, prefs, hideAmt)} target"
                        } else {
                            "Set household savings goals with member contribution attribution."
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = extended.textSecondary
                    )
                    RealBudgetProgressBar(spentMinor = dashboard.totalGoalsSavedMinor, limitMinor = dashboard.totalGoalsTargetMinor.coerceAtLeast(1L))
                    AurevaButton(
                        text = "Open Family Savings Mode",
                        onClick = { onNavigate(FinoraRoutes.FAMILY_SAVINGS) },
                        variant = AurevaButtonVariant.OUTLINE,
                        size = AurevaButtonSize.SMALL,
                        leadingIcon = Icons.Rounded.Savings
                    )
                }
            }
        }

        if (dashboard.memberContributions.isNotEmpty()) {
            item {
                EditorialSectionHeader(eyebrow = "HOUSEHOLD MEMBERS", title = "Member Activity & Contributions")
                EditorialLedgerSection {
                    dashboard.memberContributions.take(5).forEachIndexed { idx, m ->
                        val contribParts = buildList {
                            if (m.expenseMinor > 0L) add("Spent ${formatFamilyMoney(m.expenseMinor, currency, prefs, hideAmt)}")
                            if (m.savingsContributionMinor > 0L) add("Saved ${formatFamilyMoney(m.savingsContributionMinor, currency, prefs, hideAmt)}")
                            if (m.splitPaidMinor > 0L) add("Splits ${formatFamilyMoney(m.splitPaidMinor, currency, prefs, hideAmt)}")
                        }.ifEmpty { listOf("${m.role.name} • No activity recorded yet") }
                        EditorialListRow(
                            title = m.displayName,
                            subtitle = contribParts.joinToString(" • "),
                            trailingPrimary = m.role.name,
                            showBottomDivider = idx < minOf(4, dashboard.memberContributions.lastIndex)
                        )
                    }
                }
            }
        }

        item {
            EditorialSectionHeader(eyebrow = "RECENT FAMILY LEDGER", title = "Recent Transactions")
            if (dashboard.recentTransactions.isEmpty()) {
                EditorialEmptyState(
                    title = "No family transactions yet",
                    message = "Record household income or shared expenses inside this Family workspace."
                )
            } else {
                EditorialLedgerSection {
                    dashboard.recentTransactions.take(5).forEachIndexed { idx, tx ->
                        EditorialListRow(
                            title = tx.title,
                            subtitle = "${tx.category} • ${FinoraDomainEngine.formatDateWithPattern(tx.dateEpochMs, prefs.dateFormatPattern, prefs.resolvedTimeZoneId())}",
                            trailingPrimary = formatFamilyMoney(tx.amountMinor, tx.currency, prefs, hideAmt),
                            showChevron = true,
                            showBottomDivider = idx < minOf(4, dashboard.recentTransactions.lastIndex),
                            onClick = { onNavigate(FinoraRoutes.transactionDetail(tx.id)) }
                        )
                    }
                }
            }
        }

        item {
            EditorialSectionHeader(eyebrow = "FAMILY MODULES", title = "Dedicated Family Pages")
            EditorialLedgerSection {
                EditorialListRow("Members & Roles", "Manage authorized members, avatars & RBAC roles", leadingIcon = Icons.Rounded.Groups, showChevron = true, onClick = { onNavigate(FinoraRoutes.FAMILY_MEMBERS) })
                EditorialListRow("Invitations", "Pending, Accepted, Expired & Revoked invitations", leadingIcon = Icons.Rounded.MailOutline, showChevron = true, onClick = { onNavigate(FinoraRoutes.FAMILY_INVITATIONS) })
                EditorialListRow("Family Activity Feed", "Unified household chronological timeline", leadingIcon = Icons.Rounded.History, showChevron = true, onClick = { onNavigate(FinoraRoutes.FAMILY_ACTIVITY) })
                EditorialListRow("Shared Expenses & Splitting", "Log equal or custom household splits", leadingIcon = Icons.Rounded.Splitscreen, showChevron = true, onClick = { onNavigate(FinoraRoutes.FAMILY_SHARED_EXPENSES) })
                EditorialListRow("Contribution Tracking", "Real member share across expenses, splits & goals", leadingIcon = Icons.Rounded.CheckCircle, showChevron = true, onClick = { onNavigate(FinoraRoutes.FAMILY_CONTRIBUTIONS) })
                EditorialListRow("Family Budgets", "Shared household budgets with pause & archive controls", leadingIcon = Icons.Rounded.PieChart, showChevron = true, onClick = { onNavigate(FinoraRoutes.FAMILY_BUDGETS) })
                EditorialListRow("Shared Savings Goals", "Savings Mode for collective household goals", leadingIcon = Icons.Rounded.Savings, showChevron = true, onClick = { onNavigate(FinoraRoutes.FAMILY_SAVINGS) })
                EditorialListRow("Family Bills", "Shared rent, utility & household bill reminders", leadingIcon = Icons.Rounded.ReceiptLong, showChevron = true, onClick = { onNavigate(FinoraRoutes.FAMILY_BILLS) })
                EditorialListRow("Permissions & Roles Matrix", "OWNER, ADMIN, MEMBER & VIEWER enforcement", leadingIcon = Icons.Rounded.AdminPanelSettings, showChevron = true, onClick = { onNavigate(FinoraRoutes.FAMILY_ROLES) })
                EditorialListRow("Family Reports", "Category & member analytics from real family data", leadingIcon = Icons.Rounded.Info, showChevron = true, showBottomDivider = false, onClick = { onNavigate(FinoraRoutes.FAMILY_REPORTS) })
            }
        }
    }
}

@Composable
fun FamilySharedExpensesScreen(
    title: String,
    splits: List<FamilySplitDoc>,
    defaultPaidBy: String,
    canWrite: Boolean,
    onAddSplit: (String, String, String, String, String, (String?) -> Unit) -> Unit,
    onToggleSettled: (FamilySplitDoc, Boolean) -> Unit,
    onDeleteSplit: (FamilySplitDoc) -> Unit,
    onBack: () -> Unit,
    prefs: UserUiPreferences = UserUiPreferences()
) {
    val extended = LocalAurevaColors.current
    var showAdd by remember { mutableStateOf(false) }
    var expenseTitle by remember { mutableStateOf("") }
    var amount by remember { mutableStateOf("") }
    var paidBy by remember(defaultPaidBy) { mutableStateOf(defaultPaidBy.ifBlank { "Me" }) }
    var splitMode by remember { mutableStateOf("EQUAL") }
    var participants by remember { mutableStateOf("") }
    var errMsg by remember { mutableStateOf<String?>(null) }
    var submitting by remember { mutableStateOf(false) }
    var pendingDeleteSplit by remember { mutableStateOf<FamilySplitDoc?>(null) }

    if (pendingDeleteSplit != null) {
        val target = pendingDeleteSplit!!
        EditorialDestructiveConfirmDialog(
            title = "Delete Shared Expense?",
            message = "This permanently removes '${target.title}' from your shared family expenses.",
            onConfirm = {
                pendingDeleteSplit = null
                onDeleteSplit(target)
            },
            onDismiss = { pendingDeleteSplit = null }
        )
    }

    if (showAdd) {
        AurevaModalDialog(
            title = "Add Shared Family Expense",
            icon = Icons.Rounded.Splitscreen,
            onDismiss = { showAdd = false },
            primaryActionLabel = "Save Split",
            primaryLoading = submitting,
            onPrimaryAction = {
                if (submitting) return@AurevaModalDialog
                submitting = true
                onAddSplit(expenseTitle, amount, paidBy, splitMode, participants) { err ->
                    submitting = false
                    if (err == null) {
                        showAdd = false
                        expenseTitle = ""
                        amount = ""
                        participants = ""
                        errMsg = null
                    } else errMsg = err
                }
            },
            secondaryActionLabel = "Cancel",
            onSecondaryAction = { showAdd = false }
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(AurevaSpacing.sm)) {
                AurevaTextField(value = expenseTitle, onValueChange = { expenseTitle = it; errMsg = null }, label = "Expense Title *", placeholder = "e.g., Monthly Groceries")
                AurevaTextField(
                    value = amount,
                    onValueChange = { amount = it; errMsg = null },
                    label = "Total Amount *",
                    placeholder = "0.00",
                    errorText = errMsg,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal)
                )
                AurevaTextField(value = paidBy, onValueChange = { paidBy = it }, label = "Paid By *", placeholder = "Member name")
                AurevaFilterChips(options = listOf("EQUAL", "CUSTOM"), selectedOption = splitMode, onSelect = { splitMode = it })
                AurevaTextField(
                    value = participants,
                    onValueChange = { participants = it.take(200) },
                    label = "Split Details / Participants *",
                    placeholder = "e.g., Split 50/50 between Ananya & Rohit"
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
                eyebrow = "FAMILY FINANCE",
                title = title,
                subtitle = "Real shared expenses stored in Cloud Firestore",
                onBack = onBack,
                trailing = if (canWrite) {
                    { AurevaButton("Add Split", { showAdd = true }, size = AurevaButtonSize.SMALL, leadingIcon = Icons.Rounded.Add) }
                } else null
            )
        }
        if (splits.isEmpty()) {
            item {
                EditorialEmptyState(
                    title = "No shared family expenses yet",
                    message = "Record shared household expenses with Equal or Custom splits to track contributions transparently.",
                    primaryActionLabel = if (canWrite) "Add First Split" else null,
                    onPrimaryAction = if (canWrite) ({ showAdd = true }) else null
                )
            }
        } else {
            item {
                EditorialLedgerSection {
                    splits.forEachIndexed { idx, split ->
                        Column(modifier = Modifier.padding(AurevaSpacing.md)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.Top
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(split.title, style = MaterialTheme.typography.titleSmall, color = extended.textPrimary)
                                    Text("Paid by ${split.paidByName} • ${split.splitMode}", style = MaterialTheme.typography.bodySmall, color = extended.textSecondary)
                                    Text(split.participantsSummary, style = MaterialTheme.typography.bodySmall, color = extended.textMuted)
                                }
                                Column(horizontalAlignment = Alignment.End) {
                                    Text(
                                        formatFamilyMoney(split.totalMinor, split.currency, prefs, prefs.hideBalanceOnDashboard),
                                        style = FinancialTextStyles.tableAmount,
                                        color = extended.textPrimary
                                    )
                                    StatusPill(if (split.settled) "SETTLED" else "OPEN", tone = if (split.settled) StatusPillTone.EMERALD else StatusPillTone.GOLD)
                                }
                            }
                            if (canWrite) {
                                Spacer(modifier = Modifier.height(AurevaSpacing.xs))
                                Row(horizontalArrangement = Arrangement.spacedBy(AurevaSpacing.xs)) {
                                    AurevaButton(
                                        text = if (split.settled) "Reopen" else "Mark Settled",
                                        onClick = { onToggleSettled(split, !split.settled) },
                                        variant = AurevaButtonVariant.OUTLINE,
                                        size = AurevaButtonSize.SMALL
                                    )
                                    IconButton(onClick = { pendingDeleteSplit = split }) {
                                        Icon(Icons.Rounded.DeleteOutline, contentDescription = "Delete split", tint = extended.destructive)
                                    }
                                }
                            }
                        }
                        if (idx < splits.lastIndex) HorizontalDivider(color = extended.subtleBorder)
                    }
                }
            }
        }
    }
}

@Composable
fun FamilyContributionsAndReportsScreen(
    title: String,
    splits: List<FamilySplitDoc>,
    currency: String,
    onBack: () -> Unit,
    transactions: List<TransactionDoc> = emptyList(),
    contributions: List<SavingsContributionDoc> = emptyList(),
    memberships: List<WorkspaceMembershipDoc> = emptyList(),
    currentUserId: String = "",
    currentUserDisplayName: String? = null,
    prefs: UserUiPreferences = UserUiPreferences()
) {
    val splitByPayer = remember(splits) {
        splits.groupBy { it.paidByName.ifBlank { "Member" } }
            .mapValues { (_, list) -> list.sumOf { it.totalMinor } }
    }
    val goalContribByMember = remember(contributions, memberships, currentUserId, currentUserDisplayName, currency) {
        contributions.filter { it.currency.equals(currency, ignoreCase = true) }
            .groupBy {
                FinoraFamilyEngine.resolveMemberDisplayName(it.createdByUid, memberships, currentUserId, currentUserDisplayName)
            }
            .mapValues { (_, list) -> list.sumOf { it.amountMinor } }
    }
    val expenseByCat = remember(transactions, currency) {
        transactions.filter {
            it.resolvedKind() == com.example.core.firebase.TransactionKind.EXPENSE &&
                it.currency.equals(currency, ignoreCase = true)
        }.groupBy { it.category }.mapValues { (_, l) -> l.sumOf { it.amountMinor } }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(AurevaSpacing.md),
        verticalArrangement = Arrangement.spacedBy(AurevaSpacing.md)
    ) {
        item {
            EditorialPageHeader(
                eyebrow = "FAMILY FINANCE",
                title = title,
                subtitle = "Calculated strictly from real recorded household data ($currency)",
                onBack = onBack
            )
        }
        item {
            RealCategoryBreakdownView(
                title = "Shared Expense Split Share",
                categoryTotalsMinor = splitByPayer,
                currencyCode = currency,
                emptyMessage = "Add shared family expenses to track real member split contributions."
            )
        }
        if (goalContribByMember.isNotEmpty()) {
            item {
                RealCategoryBreakdownView(
                    title = "Savings Goal Contributions by Member",
                    categoryTotalsMinor = goalContribByMember,
                    currencyCode = currency,
                    emptyMessage = "Contribute to shared family goals to see member attribution."
                )
            }
        }
        if (expenseByCat.isNotEmpty()) {
            item {
                RealCategoryBreakdownView(
                    title = "Household Expense Categories",
                    categoryTotalsMinor = expenseByCat,
                    currencyCode = currency,
                    emptyMessage = "Record family expenses to analyze category spend."
                )
            }
        }
    }
}
