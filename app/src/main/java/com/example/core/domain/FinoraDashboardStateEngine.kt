package com.example.core.domain

import com.example.core.firebase.AccountDoc
import com.example.core.firebase.BudgetDoc
import com.example.core.firebase.SavingsGoalDoc
import com.example.core.firebase.TransactionDoc
import com.example.core.sync.SyncMutationRecord
import com.example.core.sync.SyncMutationStatus
import com.example.ui.viewmodel.CloudUiState

/**
 * Explicit three-state dashboard classification + startup loading separation.
 * Prevents brand-new users from seeing empty charts or fabricated analytics,
 * and prevents active users from ever seeing a "Not set up" flash during startup.
 */
enum class DashboardUserTier {
    LOADING,
    BRAND_NEW,
    PARTIALLY_SET_UP,
    ACTIVE
}

/**
 * Explicit startup and balance rendering states for the FINORA Dashboard.
 * Guarantees deterministic distinction between loading, unconfigured accounts,
 * zero-balance accounts, non-zero balances, offline cached data, pending sync, and errors.
 */
sealed interface DashboardBalanceRenderState {
    data object Loading : DashboardBalanceRenderState
    data object NoAccountConfigured : DashboardBalanceRenderState
    data class ZeroBalance(val accountCount: Int, val currency: String) : DashboardBalanceRenderState
    data class NonZeroBalance(
        val primaryBalanceMinor: Long,
        val accountCount: Int,
        val currency: String,
        val otherCurrencyTotalsMinor: Map<String, Long> = emptyMap()
    ) : DashboardBalanceRenderState
    data class OfflineDataAvailable(
        val primaryBalanceMinor: Long,
        val accountCount: Int,
        val currency: String
    ) : DashboardBalanceRenderState
    data class SyncPending(
        val primaryBalanceMinor: Long,
        val accountCount: Int,
        val currency: String,
        val pendingCount: Int
    ) : DashboardBalanceRenderState
    data class LoadFailure(val message: String) : DashboardBalanceRenderState
}

/**
 * Transparent, deterministic eligibility flags controlling which secondary analytics
 * appear on the main Dashboard for each user tier.
 */
data class DashboardAnalyticsEligibility(
    val userTier: DashboardUserTier,
    val balanceState: DashboardBalanceRenderState,
    val setupStepsCompleted: Int,
    val setupStepsTotal: Int = 3,
    val showCashFlowSection: Boolean,
    val showTopSpendingCategories: Boolean,
    val showIncomeSources: Boolean,
    val showBudgetProgress: Boolean,
    val showSavingsSection: Boolean,
    val showRecentTransactions: Boolean,
    val nextRecommendedPrompt: String?
)

object FinoraDashboardStateEngine {

    /**
     * Resolves the exact Dashboard user tier, balance render state, and analytical
     * card eligibility from real CloudUiState streams — zero invented values.
     */
    fun resolve(
        workspacesLoading: Boolean,
        accountsState: CloudUiState<List<AccountDoc>>,
        transactionsState: CloudUiState<List<TransactionDoc>>,
        budgets: List<BudgetDoc>,
        goals: List<SavingsGoalDoc>,
        primaryCurrency: String,
        syncMutations: List<SyncMutationRecord> = emptyList(),
        isOnline: Boolean = true
    ): DashboardAnalyticsEligibility {
        val pendingSyncCount = syncMutations.count {
            it.status == SyncMutationStatus.PENDING ||
                it.status == SyncMutationStatus.IN_FLIGHT ||
                it.status == SyncMutationStatus.FAILED_RETRYABLE
        }

        // Gate 1: Never flash "No account" or stale balance while workspace or accounts are loading.
        if (workspacesLoading || accountsState is CloudUiState.Loading) {
            return DashboardAnalyticsEligibility(
                userTier = DashboardUserTier.LOADING,
                balanceState = DashboardBalanceRenderState.Loading,
                setupStepsCompleted = 0,
                showCashFlowSection = false,
                showTopSpendingCategories = false,
                showIncomeSources = false,
                showBudgetProgress = false,
                showSavingsSection = false,
                showRecentTransactions = false,
                nextRecommendedPrompt = null
            )
        }

        // Gate 2: Genuine loading/sync error with no data
        if (accountsState is CloudUiState.Error) {
            return DashboardAnalyticsEligibility(
                userTier = DashboardUserTier.PARTIALLY_SET_UP,
                balanceState = DashboardBalanceRenderState.LoadFailure(accountsState.message),
                setupStepsCompleted = 0,
                showCashFlowSection = false,
                showTopSpendingCategories = false,
                showIncomeSources = false,
                showBudgetProgress = budgets.isNotEmpty(),
                showSavingsSection = goals.isNotEmpty(),
                showRecentTransactions = false,
                nextRecommendedPrompt = "Retry syncing your workspace or add an account."
            )
        }

        val accounts = (accountsState as? CloudUiState.Success)?.data.orEmpty()
        val transactions = (transactionsState as? CloudUiState.Success)?.data.orEmpty()
        val transactionsStillLoading = transactionsState is CloudUiState.Loading && transactions.isEmpty()

        val isolated = FinoraDomainEngine.computeCurrencyIsolatedBalances(
            accountBalances = accounts.map { it.currency to it.balanceMinor },
            primaryCurrency = primaryCurrency
        )

        val balanceState: DashboardBalanceRenderState = when {
            accounts.isEmpty() -> DashboardBalanceRenderState.NoAccountConfigured
            pendingSyncCount > 0 -> DashboardBalanceRenderState.SyncPending(
                primaryBalanceMinor = isolated.primaryBalanceMinor,
                accountCount = accounts.size,
                currency = primaryCurrency,
                pendingCount = pendingSyncCount
            )
            !isOnline -> DashboardBalanceRenderState.OfflineDataAvailable(
                primaryBalanceMinor = isolated.primaryBalanceMinor,
                accountCount = accounts.size,
                currency = primaryCurrency
            )
            isolated.primaryBalanceMinor == 0L && isolated.otherCurrencyTotalsMinor.values.all { it == 0L } ->
                DashboardBalanceRenderState.ZeroBalance(
                    accountCount = accounts.size,
                    currency = primaryCurrency
                )
            else -> DashboardBalanceRenderState.NonZeroBalance(
                primaryBalanceMinor = isolated.primaryBalanceMinor,
                accountCount = accounts.size,
                currency = primaryCurrency,
                otherCurrencyTotalsMinor = isolated.otherCurrencyTotalsMinor
            )
        }

        if (transactionsStillLoading && accounts.isNotEmpty()) {
            return DashboardAnalyticsEligibility(
                userTier = DashboardUserTier.LOADING,
                balanceState = balanceState,
                setupStepsCompleted = 1,
                showCashFlowSection = false,
                showTopSpendingCategories = false,
                showIncomeSources = false,
                showBudgetProgress = false,
                showSavingsSection = false,
                showRecentTransactions = false,
                nextRecommendedPrompt = null
            )
        }

        val hasAccounts = accounts.isNotEmpty()
        val hasTransactions = transactions.isNotEmpty()
        val hasPlanning = budgets.isNotEmpty() || goals.isNotEmpty()
        val stepsCompleted = listOf(hasAccounts, hasTransactions, hasPlanning).count { it }

        val expenseTxs = transactions.filter { it.kind.equals("EXPENSE", ignoreCase = true) }
        val incomeTxs = transactions.filter { it.kind.equals("INCOME", ignoreCase = true) }
        val nonTransferCount = expenseTxs.size + incomeTxs.size

        // Transparent eligibility rules:
        // - BRAND_NEW: zero accounts AND zero transactions AND zero budgets AND zero goals.
        // - ACTIVE: at least 1 account AND at least 2 real income/expense records AND (at least 1 expense or planning item).
        // - PARTIALLY_SET_UP: everything in between.
        val tier = when {
            !hasAccounts && !hasTransactions && !hasPlanning -> DashboardUserTier.BRAND_NEW
            hasAccounts && nonTransferCount >= 2 && (expenseTxs.isNotEmpty() || hasPlanning) -> DashboardUserTier.ACTIVE
            else -> DashboardUserTier.PARTIALLY_SET_UP
        }

        val showCashFlow = tier != DashboardUserTier.BRAND_NEW && nonTransferCount >= 2
        val showTopSpending = tier == DashboardUserTier.ACTIVE && expenseTxs.isNotEmpty()
        val showIncomeSources = tier == DashboardUserTier.ACTIVE && incomeTxs.isNotEmpty()

        val nextPrompt = when {
            !hasAccounts -> "Add your first bank, cash, or wallet account to start tracking."
            !hasTransactions -> "Record your first income or expense to unlock cash flow tracking."
            budgets.isEmpty() -> "Set a monthly category budget to keep spending on track."
            goals.isEmpty() -> "Create a savings goal to measure progress automatically."
            else -> null
        }

        return DashboardAnalyticsEligibility(
            userTier = tier,
            balanceState = balanceState,
            setupStepsCompleted = stepsCompleted,
            showCashFlowSection = showCashFlow,
            showTopSpendingCategories = showTopSpending,
            showIncomeSources = showIncomeSources,
            showBudgetProgress = tier != DashboardUserTier.BRAND_NEW || budgets.isNotEmpty(),
            showSavingsSection = tier != DashboardUserTier.BRAND_NEW || goals.isNotEmpty(),
            showRecentTransactions = hasTransactions,
            nextRecommendedPrompt = nextPrompt
        )
    }
}
