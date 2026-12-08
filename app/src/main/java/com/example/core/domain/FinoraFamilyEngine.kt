package com.example.core.domain

import com.example.core.firebase.BudgetDoc
import com.example.core.firebase.BudgetStatus
import com.example.core.firebase.DebtOrBillDoc
import com.example.core.firebase.FamilySplitDoc
import com.example.core.firebase.MembershipStatus
import com.example.core.firebase.RecurringPaymentDoc
import com.example.core.firebase.SavingsContributionDoc
import com.example.core.firebase.SavingsGoalDoc
import com.example.core.firebase.SavingsGoalStatus
import com.example.core.firebase.TransactionDoc
import com.example.core.firebase.TransactionKind
import com.example.core.firebase.WorkspaceMembershipDoc
import com.example.core.firebase.WorkspaceRole
import com.example.core.localization.CountryRegionCatalog
import com.example.core.money.MoneyAmount
import java.util.TimeZone

/**
 * Pure Kotlin domain engine for Family Workspace 2.0 calculations:
 * - Strictly workspace-isolated (Personal & Business records never leak here)
 * - Strictly currency-matched for budgets & savings (never converts 1:1 across currencies)
 * - Excludes TRANSFER from expenses and subtracts category-matching REFUND records
 * - Never counts savings goal contributions as income
 */
object FinoraFamilyEngine {

    data class BudgetUtilizationItem(
        val budget: BudgetDoc,
        val spentMinor: Long,
        val remainingMinor: Long,
        val progressFraction: Float,
        val percentUsed: Int,
        val isOverBudget: Boolean,
        val isWarning: Boolean
    )

    data class MemberContributionSummary(
        val uid: String,
        val displayName: String,
        val role: WorkspaceRole,
        val expenseMinor: Long,
        val savingsContributionMinor: Long,
        val splitPaidMinor: Long,
        val activityCount: Int
    )

    enum class FamilyActivityKind(val label: String) {
        TRANSACTION("Transaction"),
        SHARED_SPLIT("Shared Split"),
        SAVINGS_CONTRIBUTION("Goal Contribution"),
        UPCOMING_BILL("Bill / Debt"),
        BUDGET_ALERT("Budget Alert")
    }

    data class FamilyActivityItem(
        val id: String,
        val kind: FamilyActivityKind,
        val title: String,
        val subtitle: String,
        val actorLabel: String,
        val amountMinor: Long?,
        val currency: String,
        val timestampEpochMs: Long,
        val isAlert: Boolean = false
    )

    data class FamilyDashboardSummary(
        val currency: String,
        val familyIncomeMinor: Long,
        val familyExpenseMinor: Long,
        val familyNetSavingsMinor: Long,
        val totalGoalsSavedMinor: Long,
        val totalGoalsTargetMinor: Long,
        val activeGoalsCount: Int,
        val totalBudgetLimitMinor: Long,
        val totalBudgetSpentMinor: Long,
        val overallBudgetUtilizationPercent: Int,
        val budgetItems: List<BudgetUtilizationItem>,
        val upcomingBillsCount: Int,
        val upcomingBillsMinor: Long,
        val openSplitsCount: Int,
        val openSplitsMinor: Long,
        val memberContributions: List<MemberContributionSummary>,
        val recentTransactions: List<TransactionDoc>,
        val otherCurrenciesPresent: Set<String>
    )

    fun computeBudgetUtilizations(
        budgets: List<BudgetDoc>,
        transactions: List<TransactionDoc>,
        workspaceCurrency: String,
        nowEpochMs: Long = System.currentTimeMillis(),
        timeZone: TimeZone = TimeZone.getDefault()
    ): List<BudgetUtilizationItem> {
        val defaultCurr = workspaceCurrency.trim().uppercase().ifBlank { "INR" }
        return budgets.map { budget ->
            val budgetCurrency = budget.currency.trim().uppercase().ifBlank { defaultCurr }
            val windowBounds = if (budget.startDateEpochMs != null && budget.endDateEpochMs != null && budget.endDateEpochMs >= budget.startDateEpochMs) {
                FinoraDomainEngine.PeriodWindowBounds(budget.startDateEpochMs, budget.endDateEpochMs)
            } else {
                val periodFilter = if (budget.period.equals("WEEKLY", ignoreCase = true)) {
                    FinoraDomainEngine.CashflowPeriodFilter.THIS_WEEK
                } else {
                    FinoraDomainEngine.CashflowPeriodFilter.THIS_MONTH
                }
                FinoraDomainEngine.computePeriodWindow(periodFilter, nowEpochMs, timeZone)
            }

            var grossSpent = 0L
            var refundOffset = 0L
            transactions.forEach { tx ->
                val txCurr = tx.currency.trim().uppercase().ifBlank { defaultCurr }
                val inWindow = (windowBounds.startInclusiveEpochMs == null || tx.dateEpochMs >= windowBounds.startInclusiveEpochMs) &&
                    (windowBounds.endInclusiveEpochMs == null || tx.dateEpochMs <= windowBounds.endInclusiveEpochMs)
                if (txCurr == budgetCurrency && inWindow && tx.category.equals(budget.category, ignoreCase = true)) {
                    when (tx.resolvedKind()) {
                        TransactionKind.EXPENSE -> grossSpent = Math.addExact(grossSpent, tx.amountMinor)
                        TransactionKind.REFUND -> refundOffset = Math.addExact(refundOffset, tx.amountMinor)
                        TransactionKind.INCOME, TransactionKind.TRANSFER -> Unit
                    }
                }
            }
            val netSpent = (grossSpent - refundOffset).coerceAtLeast(0L)
            val remaining = (budget.limitMinor - netSpent).coerceAtLeast(0L)
            val fraction = if (budget.limitMinor > 0L) (netSpent.toFloat() / budget.limitMinor.toFloat()) else 0f
            val percent = (fraction * 100f).toInt().coerceAtLeast(0)
            BudgetUtilizationItem(
                budget = budget,
                spentMinor = netSpent,
                remainingMinor = remaining,
                progressFraction = fraction.coerceIn(0f, 1f),
                percentUsed = percent,
                isOverBudget = netSpent > budget.limitMinor,
                isWarning = netSpent <= budget.limitMinor && percent >= 80
            )
        }
    }

    fun resolveMemberDisplayName(
        uid: String,
        memberships: List<WorkspaceMembershipDoc>,
        fallbackCurrentUid: String? = null,
        currentUserDisplayName: String? = null
    ): String {
        val mem = memberships.firstOrNull { it.userId == uid }
        val explicit = mem?.memberDisplayName?.trim()?.takeIf { it.isNotEmpty() }
        if (explicit != null) return explicit
        if (fallbackCurrentUid != null && uid == fallbackCurrentUid) {
            currentUserDisplayName?.trim()?.takeIf { it.isNotEmpty() }?.let { return it }
            return "You"
        }
        val emailHint = mem?.memberEmailMasked?.substringBefore("@")?.trim()?.takeIf { it.isNotEmpty() }
        if (emailHint != null) return emailHint
        val roleLabel = mem?.resolvedRole()?.name?.lowercase()?.replaceFirstChar { it.uppercase() } ?: "Member"
        return "$roleLabel (${uid.take(6)})"
    }

    fun computeFamilyDashboard(
        workspaceCurrency: String,
        transactions: List<TransactionDoc>,
        budgets: List<BudgetDoc>,
        goals: List<SavingsGoalDoc>,
        contributions: List<SavingsContributionDoc>,
        debtsAndBills: List<DebtOrBillDoc>,
        recurringPayments: List<RecurringPaymentDoc>,
        splits: List<FamilySplitDoc>,
        memberships: List<WorkspaceMembershipDoc>,
        currentUid: String,
        currentUserDisplayName: String?,
        nowEpochMs: Long = System.currentTimeMillis(),
        timeZone: TimeZone = TimeZone.getDefault()
    ): FamilyDashboardSummary {
        val baseCurr = workspaceCurrency.trim().uppercase().ifBlank { "INR" }
        val otherCurrencies = linkedSetOf<String>()

        var incomeMinor = 0L
        var grossExpenseMinor = 0L
        var refundMinor = 0L
        transactions.forEach { tx ->
            val txCurr = tx.currency.trim().uppercase().ifBlank { baseCurr }
            if (txCurr != baseCurr) {
                otherCurrencies += txCurr
            } else {
                when (tx.resolvedKind()) {
                    TransactionKind.INCOME -> incomeMinor = Math.addExact(incomeMinor, tx.amountMinor)
                    TransactionKind.EXPENSE -> grossExpenseMinor = Math.addExact(grossExpenseMinor, tx.amountMinor)
                    TransactionKind.REFUND -> refundMinor = Math.addExact(refundMinor, tx.amountMinor)
                    TransactionKind.TRANSFER -> Unit
                }
            }
        }
        val netExpenseMinor = (grossExpenseMinor - refundMinor).coerceAtLeast(0L)
        val netSavingsMinor = incomeMinor - netExpenseMinor

        val activeGoals = goals.filter { it.resolvedStatus() == SavingsGoalStatus.ACTIVE || it.resolvedStatus() == SavingsGoalStatus.COMPLETED }
        val matchingCurrencyGoals = activeGoals.filter { it.currency.trim().uppercase().ifBlank { baseCurr } == baseCurr }
        activeGoals.filter { it.currency.trim().uppercase().ifBlank { baseCurr } != baseCurr }.forEach {
            otherCurrencies += it.currency.trim().uppercase()
        }
        val totalGoalsSaved = matchingCurrencyGoals.sumOf { it.savedMinor }
        val totalGoalsTarget = matchingCurrencyGoals.sumOf { it.targetMinor }

        val budgetItems = computeBudgetUtilizations(
            budgets = budgets,
            transactions = transactions,
            workspaceCurrency = baseCurr,
            nowEpochMs = nowEpochMs,
            timeZone = timeZone
        )
        val activeBudgets = budgetItems.filter {
            it.budget.resolvedStatus() == BudgetStatus.ACTIVE &&
                it.budget.currency.trim().uppercase().ifBlank { baseCurr } == baseCurr
        }
        val totalBudgetLimit = activeBudgets.sumOf { it.budget.limitMinor }
        val totalBudgetSpent = activeBudgets.sumOf { it.spentMinor }
        val budgetPercent = if (totalBudgetLimit > 0L) ((totalBudgetSpent.toFloat() / totalBudgetLimit.toFloat()) * 100f).toInt() else 0

        val openBills = debtsAndBills.filter {
            it.status == "ACTIVE" && it.remainingMinor > 0L && it.currency.trim().uppercase().ifBlank { baseCurr } == baseCurr
        }
        val activeRecurring = recurringPayments.filter {
            it.active && it.currency.trim().uppercase().ifBlank { baseCurr } == baseCurr
        }
        val upcomingBillsCount = openBills.size + activeRecurring.size
        val upcomingBillsMinor = openBills.sumOf { it.remainingMinor } + activeRecurring.sumOf { it.amountMinor }

        val openSplits = splits.filter { !it.settled && it.currency.trim().uppercase().ifBlank { baseCurr } == baseCurr }
        val openSplitsMinor = openSplits.sumOf { it.totalMinor }

        val activeMembers = memberships.filter { it.resolvedStatus() == MembershipStatus.ACTIVE }
        val memberUids = (activeMembers.map { it.userId } +
            transactions.map { it.createdByUid } +
            contributions.map { it.createdByUid }).filter { it.isNotBlank() }.distinct()

        val memberSummaries = memberUids.map { uid ->
            val mem = activeMembers.firstOrNull { it.userId == uid }
            val name = resolveMemberDisplayName(uid, activeMembers, currentUid, currentUserDisplayName)
            val memTx = transactions.filter { it.createdByUid == uid && it.currency.trim().uppercase().ifBlank { baseCurr } == baseCurr }
            val memExp = memTx.filter { it.resolvedKind() == TransactionKind.EXPENSE }.sumOf { it.amountMinor }
            val memContrib = contributions
                .filter { it.createdByUid == uid && it.currency.trim().uppercase().ifBlank { baseCurr } == baseCurr }
                .sumOf { it.amountMinor }
            val memSplits = splits
                .filter { it.createdByUid == uid && it.currency.trim().uppercase().ifBlank { baseCurr } == baseCurr }
                .sumOf { it.totalMinor }
            MemberContributionSummary(
                uid = uid,
                displayName = name,
                role = mem?.resolvedRole() ?: WorkspaceRole.MEMBER,
                expenseMinor = memExp,
                savingsContributionMinor = memContrib,
                splitPaidMinor = memSplits,
                activityCount = memTx.size + contributions.count { it.createdByUid == uid } + splits.count { it.createdByUid == uid }
            )
        }.sortedByDescending { it.expenseMinor + it.savingsContributionMinor + it.splitPaidMinor }

        return FamilyDashboardSummary(
            currency = baseCurr,
            familyIncomeMinor = incomeMinor,
            familyExpenseMinor = netExpenseMinor,
            familyNetSavingsMinor = netSavingsMinor,
            totalGoalsSavedMinor = totalGoalsSaved,
            totalGoalsTargetMinor = totalGoalsTarget,
            activeGoalsCount = activeGoals.count { it.resolvedStatus() == SavingsGoalStatus.ACTIVE },
            totalBudgetLimitMinor = totalBudgetLimit,
            totalBudgetSpentMinor = totalBudgetSpent,
            overallBudgetUtilizationPercent = budgetPercent,
            budgetItems = budgetItems,
            upcomingBillsCount = upcomingBillsCount,
            upcomingBillsMinor = upcomingBillsMinor,
            openSplitsCount = openSplits.size,
            openSplitsMinor = openSplitsMinor,
            memberContributions = memberSummaries,
            recentTransactions = transactions.sortedByDescending { it.dateEpochMs }.take(8),
            otherCurrenciesPresent = otherCurrencies
        )
    }

    fun buildActivityFeed(
        workspaceCurrency: String,
        transactions: List<TransactionDoc>,
        splits: List<FamilySplitDoc>,
        contributions: List<SavingsContributionDoc>,
        goals: List<SavingsGoalDoc>,
        debtsAndBills: List<DebtOrBillDoc>,
        budgetItems: List<BudgetUtilizationItem>,
        memberships: List<WorkspaceMembershipDoc>,
        currentUid: String,
        currentUserDisplayName: String?
    ): List<FamilyActivityItem> {
        val goalsById = goals.associateBy { it.id }
        val items = mutableListOf<FamilyActivityItem>()

        transactions.forEach { tx ->
            val actor = resolveMemberDisplayName(tx.createdByUid, memberships, currentUid, currentUserDisplayName)
            items += FamilyActivityItem(
                id = "tx_${tx.id}",
                kind = FamilyActivityKind.TRANSACTION,
                title = tx.title,
                subtitle = "${tx.resolvedKind().label} • ${tx.category}",
                actorLabel = actor,
                amountMinor = tx.amountMinor,
                currency = tx.currency.ifBlank { workspaceCurrency },
                timestampEpochMs = tx.dateEpochMs.takeIf { it > 0L } ?: (tx.createdAt?.toDate()?.time ?: 0L)
            )
        }

        splits.forEach { sp ->
            items += FamilyActivityItem(
                id = "spl_${sp.id}",
                kind = FamilyActivityKind.SHARED_SPLIT,
                title = sp.title,
                subtitle = "Paid by ${sp.paidByName} • ${if (sp.settled) "Settled" else "Open"}",
                actorLabel = sp.paidByName,
                amountMinor = sp.totalMinor,
                currency = sp.currency.ifBlank { workspaceCurrency },
                timestampEpochMs = sp.dateEpochMs.takeIf { it > 0L } ?: (sp.createdAt?.toDate()?.time ?: 0L)
            )
        }

        contributions.forEach { contrib ->
            val goalName = goalsById[contrib.goalId]?.name ?: "Shared Goal"
            val actor = resolveMemberDisplayName(contrib.createdByUid, memberships, currentUid, currentUserDisplayName)
            items += FamilyActivityItem(
                id = "sc_${contrib.id}",
                kind = FamilyActivityKind.SAVINGS_CONTRIBUTION,
                title = "Saved toward $goalName",
                subtitle = contrib.note ?: contrib.resolvedFundingMode().label,
                actorLabel = actor,
                amountMinor = contrib.amountMinor,
                currency = contrib.currency.ifBlank { workspaceCurrency },
                timestampEpochMs = contrib.dateEpochMs.takeIf { it > 0L } ?: (contrib.createdAt?.toDate()?.time ?: 0L)
            )
        }

        debtsAndBills.filter { it.status == "ACTIVE" }.forEach { bill ->
            val actor = resolveMemberDisplayName(bill.createdByUid, memberships, currentUid, currentUserDisplayName)
            items += FamilyActivityItem(
                id = "bill_${bill.id}",
                kind = FamilyActivityKind.UPCOMING_BILL,
                title = bill.title,
                subtitle = bill.dueDateLabel?.let { "Due $it" } ?: "Active shared bill",
                actorLabel = actor,
                amountMinor = bill.remainingMinor,
                currency = bill.currency.ifBlank { workspaceCurrency },
                timestampEpochMs = bill.dueEpochMs ?: (bill.createdAt?.toDate()?.time ?: 0L)
            )
        }

        budgetItems.filter { (it.isOverBudget || it.isWarning) && it.budget.resolvedStatus() == BudgetStatus.ACTIVE }.forEach { b ->
            val alertText = if (b.isOverBudget) {
                "Over budget (${b.percentUsed}%)"
            } else {
                "Approaching limit (${b.percentUsed}%)"
            }
            items += FamilyActivityItem(
                id = "bdg_${b.budget.id}",
                kind = FamilyActivityKind.BUDGET_ALERT,
                title = "${b.budget.resolvedTitle()} Budget Alert",
                subtitle = alertText,
                actorLabel = "Budget Monitor",
                amountMinor = b.spentMinor,
                currency = b.budget.currency.ifBlank { workspaceCurrency },
                timestampEpochMs = b.budget.updatedAt?.toDate()?.time ?: System.currentTimeMillis(),
                isAlert = true
            )
        }

        return items.sortedByDescending { it.timestampEpochMs }
    }

    fun privacySafeAmountText(
        amountMinor: Long,
        currency: String,
        hideSensitiveAmounts: Boolean
    ): String {
        if (hideSensitiveAmounts) return "${MoneyAmount.symbolForCurrency(currency).trim()} ••••"
        return MoneyAmount(
            minorUnits = amountMinor,
            currencyCode = currency.trim().uppercase().ifBlank { "INR" },
            minorUnitScale = CountryRegionCatalog.currencyScale(currency)
        ).format()
    }
}
