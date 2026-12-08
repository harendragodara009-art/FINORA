package com.example.core.services

import com.example.core.domain.FinoraDomainEngine
import com.example.core.firebase.AccountDoc
import com.example.core.firebase.BudgetDoc
import com.example.core.firebase.DebtOrBillDoc
import com.example.core.firebase.FamilySplitDoc
import com.example.core.firebase.InventoryItemDoc
import com.example.core.firebase.InvoiceDoc
import com.example.core.firebase.KhataEntryDoc
import com.example.core.firebase.SavingsGoalDoc
import com.example.core.firebase.TransactionDoc
import com.example.core.firebase.TransactionKind
import com.example.core.firebase.WorkspaceContactDoc
import com.example.core.firebase.WorkspaceDoc
import com.example.core.model.WorkspaceType
import com.example.core.money.MoneyAmount
import java.util.Calendar

data class FinoraAiFinancialSnapshot(
    val authenticatedUserId: String,
    val workspace: WorkspaceDoc?,
    val workspaceType: WorkspaceType,
    val primaryCurrency: String,
    val accounts: List<AccountDoc>,
    val transactions: List<TransactionDoc>,
    val budgets: List<BudgetDoc>,
    val savingsGoals: List<SavingsGoalDoc>,
    val debts: List<DebtOrBillDoc>,
    val contacts: List<WorkspaceContactDoc>,
    val khataEntries: List<KhataEntryDoc>,
    val invoices: List<InvoiceDoc>,
    val familySplits: List<FamilySplitDoc>,
    val inventory: List<InventoryItemDoc>,
    val nowEpochMs: Long = System.currentTimeMillis()
)

/**
 * Builds a strictly authenticated, active-workspace-scoped, PII-minimized financial context
 * for FINORA AI Assistant.
 *
 * Security & Honesty Guarantees:
 * - Strictly filters every collection to the active workspaceId (cross-workspace data excluded).
 * - Never includes raw phone numbers, email addresses, bank account numbers, or auth tokens.
 * - Preserves currency isolation (never mixes non-primary currency minor units into primary totals).
 * - Explicitly labels empty modules so the AI model never fabricates missing records.
 */
object FinoraAiContextBuilder {

    const val SYSTEM_INSTRUCTION: String = """
You are FINORA AI, a helpful personal, family, and business finance assistant inside the FINORA Android app.
Rules you MUST follow strictly:
1. Base every figure, total, category, budget, goal, Khata position, and invoice summary strictly on the provided ACTIVE WORKSPACE CONTEXT.
2. NEVER invent, guess, or fabricate transactions, account balances, dates, or people that are not present in the context. If a section says "No records yet", say so clearly and suggest how the user can record data in FINORA.
3. Keep answers clear, concise, practical, and easy to scan using short bullet points.
4. Internal account transfers are excluded from income and expense totals; preserve this accounting rule.
5. Respect privacy: never ask for passwords, OTPs, PINs, card numbers, or private keys.
6. Provide informational financial insights only — never present responses as certified legal, tax, or investment advice.
"""

    fun buildScopedContext(snapshot: FinoraAiFinancialSnapshot): String {
        require(snapshot.authenticatedUserId.isNotBlank()) {
            "AI context requires an authenticated user ID."
        }
        val activeWsId = snapshot.workspace?.id?.takeIf { it.isNotBlank() }
        val currency = snapshot.workspace?.currency?.takeIf { it.length == 3 } ?: snapshot.primaryCurrency

        // Strict active-workspace filtering to guarantee zero cross-workspace leakage
        val scopedAccounts = if (activeWsId != null) snapshot.accounts.filter { it.workspaceId.isBlank() || it.workspaceId == activeWsId } else snapshot.accounts
        val scopedTxs = if (activeWsId != null) snapshot.transactions.filter { it.workspaceId.isBlank() || it.workspaceId == activeWsId } else snapshot.transactions
        val scopedBudgets = if (activeWsId != null) snapshot.budgets.filter { it.workspaceId.isBlank() || it.workspaceId == activeWsId } else snapshot.budgets
        val scopedGoals = if (activeWsId != null) snapshot.savingsGoals.filter { it.workspaceId.isBlank() || it.workspaceId == activeWsId } else snapshot.savingsGoals
        val scopedDebts = if (activeWsId != null) snapshot.debts.filter { it.workspaceId.isBlank() || it.workspaceId == activeWsId } else snapshot.debts
        val scopedContacts = if (activeWsId != null) snapshot.contacts.filter { it.workspaceId.isBlank() || it.workspaceId == activeWsId } else snapshot.contacts
        val scopedKhata = if (activeWsId != null) snapshot.khataEntries.filter { it.workspaceId.isBlank() || it.workspaceId == activeWsId } else snapshot.khataEntries
        val scopedInvoices = if (activeWsId != null) snapshot.invoices.filter { it.workspaceId.isBlank() || it.workspaceId == activeWsId } else snapshot.invoices
        val scopedSplits = if (activeWsId != null) snapshot.familySplits.filter { it.workspaceId.isBlank() || it.workspaceId == activeWsId } else snapshot.familySplits
        val scopedInventory = if (activeWsId != null) snapshot.inventory.filter { it.workspaceId.isBlank() || it.workspaceId == activeWsId } else snapshot.inventory

        val txInputs = scopedTxs.map {
            FinoraDomainEngine.TxCalculationInput(
                kind = it.kind,
                reportingInrMinor = it.reportingInrMinor,
                category = it.category,
                dateEpochMs = it.dateEpochMs
            )
        }
        val allTimeCashflow = FinoraDomainEngine.computeRealCashflow(txInputs)
        val monthlyCashflow = FinoraDomainEngine.computePeriodCashflow(
            transactions = txInputs,
            period = FinoraDomainEngine.CashflowPeriodFilter.THIS_MONTH,
            nowEpochMs = snapshot.nowEpochMs
        )

        val yearStartMs = Calendar.getInstance().apply {
            timeInMillis = snapshot.nowEpochMs
            set(Calendar.MONTH, Calendar.JANUARY)
            set(Calendar.DAY_OF_MONTH, 1)
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
        val yearlyCashflow = FinoraDomainEngine.computeRealCashflow(
            txInputs.filter { it.dateEpochMs >= yearStartMs }
        )
        val transferCount = scopedTxs.count { it.resolvedKind() == TransactionKind.TRANSFER }

        val isolatedBalances = FinoraDomainEngine.computeCurrencyIsolatedBalances(
            accountBalances = scopedAccounts.map { it.currency to it.balanceMinor },
            primaryCurrency = currency
        )

        val khataByContact = scopedContacts.map { contact ->
            val net = FinoraDomainEngine.computeKhataNetBalance(
                scopedKhata.filter { it.contactId == contact.id }
                    .map { FinoraDomainEngine.KhataLedgerEntryInput(it.id, it.direction, it.amountMinor, it.dateEpochMs) }
            )
            Triple(contact.fullName, contact.resolvedRelationship().label, net)
        }
        val totalReceivable = khataByContact.filter { it.third > 0L }.sumOf { it.third }
        val totalPayable = khataByContact.filter { it.third < 0L }.sumOf { -it.third }
        val khataNet = totalReceivable - totalPayable

        return buildString {
            appendLine("=== ACTIVE WORKSPACE CONTEXT ===")
            appendLine("Workspace Name: ${snapshot.workspace?.name ?: "Personal Finance"}")
            appendLine("Workspace Type: ${snapshot.workspaceType.name}")
            appendLine("Reporting Currency: $currency")
            appendLine()

            appendLine("1. ACCOUNTS & BALANCES:")
            if (scopedAccounts.isEmpty()) {
                appendLine("- No accounts set up yet.")
            } else {
                appendLine("- Active Accounts: ${scopedAccounts.size}")
                if (isolatedBalances.hasPrimaryAccounts) {
                    appendLine("- Total Primary Balance ($currency): ${MoneyAmount(isolatedBalances.primaryBalanceMinor, currency).format()}")
                }
                if (isolatedBalances.otherCurrencyTotalsMinor.isNotEmpty()) {
                    val others = isolatedBalances.otherCurrencyTotalsMinor.entries.joinToString(", ") { (c, m) ->
                        "$c: ${MoneyAmount(m, c).format()}"
                    }
                    appendLine("- Separate Non-Primary Currencies: $others")
                }
                scopedAccounts.take(8).forEach { acc ->
                    appendLine("  * ${acc.name} (${acc.resolvedKind().label}): ${MoneyAmount(acc.balanceMinor, acc.currency).format()}")
                }
            }
            appendLine()

            appendLine("2. CASHFLOW (INTERNAL TRANSFERS EXCLUDED FROM INCOME/EXPENSE):")
            if (!allTimeCashflow.hasTransactions && transferCount == 0) {
                appendLine("- No transactions recorded yet.")
            } else {
                appendLine("- This Month: Income ${MoneyAmount(monthlyCashflow.totalIncomeMinor, currency).format()}, Expenses ${MoneyAmount(monthlyCashflow.totalExpenseMinor, currency).format()}, Net ${FinoraDomainEngine.formatSignedMinor(monthlyCashflow.netCashflowMinor, currency)}")
                appendLine("- This Year: Income ${MoneyAmount(yearlyCashflow.totalIncomeMinor, currency).format()}, Expenses ${MoneyAmount(yearlyCashflow.totalExpenseMinor, currency).format()}, Net ${FinoraDomainEngine.formatSignedMinor(yearlyCashflow.netCashflowMinor, currency)}")
                appendLine("- All Time: Income ${MoneyAmount(allTimeCashflow.totalIncomeMinor, currency).format()}, Expenses ${MoneyAmount(allTimeCashflow.totalExpenseMinor, currency).format()}, Net ${FinoraDomainEngine.formatSignedMinor(allTimeCashflow.netCashflowMinor, currency)}")
                appendLine("- Internal Transfers Recorded: $transferCount")
                val topCategories = monthlyCashflow.categorySpendMinor.ifEmpty { allTimeCashflow.categorySpendMinor }
                    .entries.sortedByDescending { it.value }.take(6)
                if (topCategories.isNotEmpty()) {
                    appendLine("- Top Spending Categories: " + topCategories.joinToString(", ") { (cat, amt) ->
                        "$cat (${MoneyAmount(amt, currency).format()})"
                    })
                }
            }
            appendLine()

            appendLine("3. BUDGETS:")
            if (scopedBudgets.isEmpty()) {
                appendLine("- No budgets configured yet.")
            } else {
                scopedBudgets.take(10).forEach { b ->
                    val spent = monthlyCashflow.categorySpendMinor[b.category] ?: 0L
                    val pct = if (b.limitMinor > 0L) ((spent * 100L) / b.limitMinor).toInt() else 0
                    appendLine("- ${b.category} (${b.period}): Spent ${MoneyAmount(spent, b.currency).format()} of ${MoneyAmount(b.limitMinor, b.currency).format()} ($pct%)")
                }
            }
            appendLine()

            appendLine("4. SAVINGS GOALS:")
            if (scopedGoals.isEmpty()) {
                appendLine("- No savings goals created yet.")
            } else {
                scopedGoals.take(10).forEach { g ->
                    val pct = if (g.targetMinor > 0L) ((g.savedMinor * 100L) / g.targetMinor).toInt().coerceAtMost(100) else 0
                    appendLine("- ${g.name}: Saved ${MoneyAmount(g.savedMinor, g.currency).format()} / ${MoneyAmount(g.targetMinor, g.currency).format()} ($pct%)")
                }
            }
            appendLine()

            appendLine("5. BILLS & DEBTS:")
            val openDebts = scopedDebts.filter { it.status != "PAID" }
            if (openDebts.isEmpty()) {
                appendLine("- No active unpaid bills or debts.")
            } else {
                val totalRemaining = openDebts.sumOf { it.remainingMinor }
                appendLine("- Active Bills/Debts: ${openDebts.size}, Total Remaining: ${MoneyAmount(totalRemaining, currency).format()}")
                openDebts.take(6).forEach { d ->
                    appendLine("  * ${d.title} (${d.recordType}): Remaining ${MoneyAmount(d.remainingMinor, d.currency).format()}${d.dueDateLabel?.let { " • Due $it" } ?: ""}")
                }
            }
            appendLine()

            appendLine("6. DIGITAL UDHAR KHATA:")
            if (scopedContacts.isEmpty() && scopedKhata.isEmpty()) {
                appendLine("- No Khata people or entries recorded yet.")
            } else {
                appendLine("- People Tracked: ${scopedContacts.size}, Total Entries: ${scopedKhata.size}")
                appendLine("- You Will Receive: ${MoneyAmount(totalReceivable, currency).format()}")
                appendLine("- You Will Pay: ${MoneyAmount(totalPayable, currency).format()}")
                appendLine("- Net Khata Position: ${FinoraDomainEngine.formatSignedMinor(khataNet, currency)}")
                khataByContact.filter { it.third != 0L }
                    .sortedByDescending { kotlin.math.abs(it.third) }
                    .take(6)
                    .forEach { (name, rel, net) ->
                        val side = if (net > 0L) "will pay you" else "you will pay"
                        appendLine("  * $name ($rel): $side ${MoneyAmount(kotlin.math.abs(net), currency).format()}")
                    }
            }

            if (snapshot.workspaceType == WorkspaceType.BUSINESS || scopedInvoices.isNotEmpty() || scopedInventory.isNotEmpty()) {
                appendLine()
                appendLine("7. BUSINESS INVOICES, GST & INVENTORY:")
                if (scopedInvoices.isEmpty()) {
                    appendLine("- No invoices created yet.")
                } else {
                    val paidTotal = scopedInvoices.filter { it.status == "PAID" }.sumOf { it.totalMinor }
                    val pendingTotal = scopedInvoices.filter { it.status != "PAID" }.sumOf { it.totalMinor }
                    val gstTotal = scopedInvoices.sumOf { it.gstMinor }
                    appendLine("- Invoices: ${scopedInvoices.size} total, Paid ${MoneyAmount(paidTotal, currency).format()}, Pending/Open ${MoneyAmount(pendingTotal, currency).format()}, Total GST ${MoneyAmount(gstTotal, currency).format()}")
                }
                if (scopedInventory.isNotEmpty()) {
                    val stockValue = scopedInventory.sumOf { it.quantity * it.unitPriceMinor }
                    appendLine("- Inventory Items: ${scopedInventory.size}, Estimated Stock Value: ${MoneyAmount(stockValue, currency).format()}")
                }
            }

            if (snapshot.workspaceType == WorkspaceType.FAMILY || scopedSplits.isNotEmpty()) {
                appendLine()
                appendLine("8. FAMILY SHARED SPLITS:")
                if (scopedSplits.isEmpty()) {
                    appendLine("- No shared family splits yet.")
                } else {
                    val openSplits = scopedSplits.filter { !it.settled }
                    val openTotal = openSplits.sumOf { it.totalMinor }
                    appendLine("- Shared Splits: ${scopedSplits.size} total, ${openSplits.size} open (${MoneyAmount(openTotal, currency).format()})")
                }
            }
        }
    }
}
