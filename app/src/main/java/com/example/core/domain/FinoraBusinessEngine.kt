package com.example.core.domain

import com.example.core.firebase.AccountDoc
import com.example.core.firebase.DebtOrBillDoc
import com.example.core.firebase.KhataEntryDoc
import com.example.core.firebase.PaymentStatus
import com.example.core.firebase.TransactionDoc
import com.example.core.firebase.TransactionKind
import com.example.core.firebase.WorkspaceContactDoc
import com.example.core.firebase.WorkspaceDoc
import com.example.core.localization.CountryRegionCatalog
import java.math.BigDecimal
import java.math.RoundingMode
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/**
 * Pure Kotlin domain engine for Business Finance 2.0:
 * - Workspace-isolated Sales/Income & Purchase/Expense cash flow KPIs
 * - Paid vs Pending status differentiation (no duplicate counting)
 * - BigDecimal tax-inclusive & tax-exclusive GST/VAT calculations
 * - Receivables & Payables aggregation with Khata linkage & partial-payment guards
 */
object FinoraBusinessEngine {

    data class TaxBreakdown(
        val baseMinor: Long,
        val taxMinor: Long,
        val totalMinor: Long,
        val taxPercent: Double,
        val taxInclusive: Boolean
    )

    data class TaxCurrencySummary(
        val currency: String,
        val taxCollectedOnSalesMinor: Long,
        val taxPaidOnPurchasesMinor: Long,
        val netTaxPositionMinor: Long
    )

    data class PeriodComparisonSummary(
        val currentIncomeMinor: Long,
        val previousIncomeMinor: Long,
        val currentExpenseMinor: Long,
        val previousExpenseMinor: Long,
        val currentNetMinor: Long,
        val previousNetMinor: Long
    )

    data class BusinessDashboardSummary(
        val workspaceCurrency: String,
        val totalSalesIncomeMinor: Long,
        val paidSalesIncomeMinor: Long,
        val pendingSalesIncomeMinor: Long,
        val totalPurchaseExpenseMinor: Long,
        val paidPurchaseExpenseMinor: Long,
        val pendingPurchaseExpenseMinor: Long,
        val netCashFlowMinor: Long,
        val receivablesDueMinor: Long,
        val payablesDueMinor: Long,
        val activeReceivablesCount: Int,
        val activePayablesCount: Int,
        val balancesSummary: FinoraDomainEngine.CurrencyIsolatedBalanceSummary,
        val categoryExpenseMinor: Map<String, Long>,
        val categoryIncomeMinor: Map<String, Long>,
        val monthlyBuckets: List<FinoraAnalyticsEngine.AnalyticsTrendBucket>,
        val recentTransactions: List<TransactionDoc>,
        val otherCurrenciesPresent: Set<String>
    )

    /**
     * Computes exact tax breakdown in integer minor units using BigDecimal HALF_UP rounding.
     * Supports both Tax-Exclusive (tax added on top of entered amount) and Tax-Inclusive
     * (tax extracted cleanly from entered gross amount so base + tax == total).
     */
    fun calculateTaxBreakdown(
        enteredAmountMinor: Long,
        taxPercent: Double,
        taxInclusive: Boolean
    ): TaxBreakdown {
        require(enteredAmountMinor >= 0L) { "Amount cannot be negative" }
        val safeRate = taxPercent.coerceIn(0.0, 100.0)
        if (enteredAmountMinor == 0L || safeRate <= 0.0) {
            return TaxBreakdown(
                baseMinor = enteredAmountMinor,
                taxMinor = 0L,
                totalMinor = enteredAmountMinor,
                taxPercent = safeRate,
                taxInclusive = taxInclusive
            )
        }
        val amtBd = BigDecimal.valueOf(enteredAmountMinor)
        val rateBd = BigDecimal.valueOf(safeRate)
        val hundred = BigDecimal.valueOf(100L)

        return if (taxInclusive) {
            val divisor = hundred.add(rateBd)
            val baseBd = amtBd.multiply(hundred).divide(divisor, 0, RoundingMode.HALF_UP)
            val baseMinor = baseBd.longValueExact()
            val taxMinor = (enteredAmountMinor - baseMinor).coerceAtLeast(0L)
            TaxBreakdown(
                baseMinor = baseMinor,
                taxMinor = taxMinor,
                totalMinor = enteredAmountMinor,
                taxPercent = safeRate,
                taxInclusive = true
            )
        } else {
            val taxBd = amtBd.multiply(rateBd).divide(hundred, 0, RoundingMode.HALF_UP)
            val taxMinor = taxBd.longValueExact()
            TaxBreakdown(
                baseMinor = enteredAmountMinor,
                taxMinor = taxMinor,
                totalMinor = Math.addExact(enteredAmountMinor, taxMinor),
                taxPercent = safeRate,
                taxInclusive = false
            )
        }
    }

    fun summarizeTaxByCurrency(
        transactions: List<TransactionDoc>,
        defaultCurrency: String
    ): Map<String, TaxCurrencySummary> {
        val acc = linkedMapOf<String, Pair<Long, Long>>()
        transactions.forEach { tx ->
            val tax = tx.taxMinor ?: 0L
            if (tax > 0L) {
                val curr = tx.currency.trim().uppercase().ifBlank { defaultCurrency }
                val prev = acc[curr] ?: (0L to 0L)
                when (tx.resolvedKind()) {
                    TransactionKind.INCOME -> acc[curr] = Math.addExact(prev.first, tax) to prev.second
                    TransactionKind.EXPENSE -> acc[curr] = prev.first to Math.addExact(prev.second, tax)
                    TransactionKind.REFUND, TransactionKind.TRANSFER -> Unit
                }
            }
        }
        return acc.mapValues { (curr, pair) ->
            TaxCurrencySummary(
                currency = curr,
                taxCollectedOnSalesMinor = pair.first,
                taxPaidOnPurchasesMinor = pair.second,
                netTaxPositionMinor = pair.first - pair.second
            )
        }
    }

    fun defaultTaxSystemForCountry(countryIso: String?): String = when (countryIso?.trim()?.uppercase()) {
        "IN" -> "GST"
        "GB", "DE", "FR", "AE", "SA", "CH" -> "VAT"
        "AU", "SG" -> "GST"
        "CA" -> "GST / HST"
        "JP" -> "Consumption Tax"
        "US" -> "Sales Tax"
        else -> "Tax / VAT"
    }

    fun taxFilingDisclosure(countryIso: String?): String {
        val system = defaultTaxSystemForCountry(countryIso)
        return "FINORA tracks $system amounts on transactions for bookkeeping and reports only. " +
            "Official government $system portal filing and automated statutory returns are not built in."
    }

    fun computeBusinessDashboard(
        workspace: WorkspaceDoc?,
        accounts: List<AccountDoc>,
        transactions: List<TransactionDoc>,
        debtsAndBills: List<DebtOrBillDoc>,
        khataContacts: List<WorkspaceContactDoc>,
        khataEntries: List<KhataEntryDoc>,
        timeZone: TimeZone = TimeZone.getDefault(),
        nowEpochMs: Long = System.currentTimeMillis()
    ): BusinessDashboardSummary {
        val baseCurr = workspace?.currency?.trim()?.uppercase()?.ifBlank { "INR" } ?: "INR"
        val otherCurrencies = linkedSetOf<String>()

        var totalSales = 0L
        var paidSales = 0L
        var pendingSales = 0L
        var grossPurchase = 0L
        var paidPurchase = 0L
        var pendingPurchase = 0L
        var refundOffset = 0L

        val catExpense = linkedMapOf<String, Long>()
        val catIncome = linkedMapOf<String, Long>()
        val monthlyInputs = mutableListOf<FinoraDomainEngine.TxCalculationInput>()

        transactions.forEach { tx ->
            val curr = tx.currency.trim().uppercase().ifBlank { baseCurr }
            if (curr != baseCurr) {
                otherCurrencies += curr
            } else {
                val paid = tx.resolvedPaymentStatus() == PaymentStatus.PAID
                when (tx.resolvedKind()) {
                    TransactionKind.INCOME -> {
                        totalSales = Math.addExact(totalSales, tx.amountMinor)
                        if (paid) paidSales = Math.addExact(paidSales, tx.amountMinor)
                        else pendingSales = Math.addExact(pendingSales, tx.amountMinor)
                        catIncome[tx.category] = Math.addExact(catIncome[tx.category] ?: 0L, tx.amountMinor)
                        if (paid) {
                            monthlyInputs += FinoraDomainEngine.TxCalculationInput(tx.kind, tx.amountMinor, tx.category, tx.dateEpochMs)
                        }
                    }
                    TransactionKind.EXPENSE -> {
                        grossPurchase = Math.addExact(grossPurchase, tx.amountMinor)
                        if (paid) paidPurchase = Math.addExact(paidPurchase, tx.amountMinor)
                        else pendingPurchase = Math.addExact(pendingPurchase, tx.amountMinor)
                        catExpense[tx.category] = Math.addExact(catExpense[tx.category] ?: 0L, tx.amountMinor)
                        if (paid) {
                            monthlyInputs += FinoraDomainEngine.TxCalculationInput(tx.kind, tx.amountMinor, tx.category, tx.dateEpochMs)
                        }
                    }
                    TransactionKind.REFUND -> {
                        refundOffset = Math.addExact(refundOffset, tx.amountMinor)
                        monthlyInputs += FinoraDomainEngine.TxCalculationInput(tx.kind, tx.amountMinor, tx.category, tx.dateEpochMs)
                    }
                    TransactionKind.TRANSFER -> Unit
                }
            }
        }

        val netPurchase = (grossPurchase - refundOffset).coerceAtLeast(0L)
        val netCashFlow = paidSales - (paidPurchase - refundOffset).coerceAtLeast(0L)

        // Receivables & Payables from dedicated records + pending business transactions + Khata balances
        val activeReceivables = debtsAndBills.filter {
            it.status == "ACTIVE" && it.remainingMinor > 0L &&
                it.recordType in listOf("RECEIVABLE", "CREDIT_DUE") &&
                it.currency.trim().uppercase().ifBlank { baseCurr } == baseCurr
        }
        val activePayables = debtsAndBills.filter {
            it.status == "ACTIVE" && it.remainingMinor > 0L &&
                it.recordType in listOf("PAYABLE", "LOAN", "BILL_REMINDER") &&
                it.currency.trim().uppercase().ifBlank { baseCurr } == baseCurr
        }

        // Also aggregate Khata net positions by contact
        val khataNetBalances: List<Long> = khataContacts.mapNotNull { contact ->
            val entries = khataEntries.filter {
                it.contactId == contact.id && it.currency.trim().uppercase().ifBlank { baseCurr } == baseCurr
            }
            if (entries.isEmpty()) null else {
                FinoraDomainEngine.computeKhataAggregateSummary(
                    entries.map {
                        FinoraDomainEngine.KhataLedgerEntryInput(
                            id = it.id,
                            direction = it.direction,
                            amountMinor = it.amountMinor,
                            dateEpochMs = it.dateEpochMs
                        )
                    }
                ).netBalanceMinor
            }
        }
        val khataReceivable = khataNetBalances.filter { it > 0L }.sum()
        val khataPayable = khataNetBalances.filter { it < 0L }.sumOf { kotlin.math.abs(it) }

        val receivablesDue = Math.addExact(
            Math.addExact(activeReceivables.sumOf { it.remainingMinor }, pendingSales),
            khataReceivable
        )
        val payablesDue = Math.addExact(
            Math.addExact(activePayables.sumOf { it.remainingMinor }, pendingPurchase),
            khataPayable
        )

        val balancesSummary = FinoraDomainEngine.computeCurrencyIsolatedBalances(
            accountBalances = accounts.map { it.currency to it.balanceMinor },
            primaryCurrency = baseCurr
        )
        balancesSummary.otherCurrencyTotalsMinor.keys.forEach { otherCurrencies += it }

        val monthlyBuckets = computeMonthlyTrendBuckets(
            transactions = monthlyInputs,
            monthsCount = 6,
            timeZone = timeZone
        )

        return BusinessDashboardSummary(
            workspaceCurrency = baseCurr,
            totalSalesIncomeMinor = totalSales,
            paidSalesIncomeMinor = paidSales,
            pendingSalesIncomeMinor = pendingSales,
            totalPurchaseExpenseMinor = netPurchase,
            paidPurchaseExpenseMinor = (paidPurchase - refundOffset).coerceAtLeast(0L),
            pendingPurchaseExpenseMinor = pendingPurchase,
            netCashFlowMinor = netCashFlow,
            receivablesDueMinor = receivablesDue,
            payablesDueMinor = payablesDue,
            activeReceivablesCount = activeReceivables.size + transactions.count {
                it.resolvedKind() == TransactionKind.INCOME && it.resolvedPaymentStatus() == PaymentStatus.PENDING &&
                    it.currency.trim().uppercase().ifBlank { baseCurr } == baseCurr
            } + khataNetBalances.count { it > 0L },
            activePayablesCount = activePayables.size + transactions.count {
                it.resolvedKind() == TransactionKind.EXPENSE && it.resolvedPaymentStatus() == PaymentStatus.PENDING &&
                    it.currency.trim().uppercase().ifBlank { baseCurr } == baseCurr
            } + khataNetBalances.count { it < 0L },
            balancesSummary = balancesSummary,
            categoryExpenseMinor = catExpense,
            categoryIncomeMinor = catIncome,
            monthlyBuckets = monthlyBuckets,
            recentTransactions = transactions.sortedByDescending { it.dateEpochMs }.take(8),
            otherCurrenciesPresent = otherCurrencies
        )
    }

    private fun computeMonthlyTrendBuckets(
        transactions: List<FinoraDomainEngine.TxCalculationInput>,
        monthsCount: Int,
        timeZone: TimeZone
    ): List<FinoraAnalyticsEngine.AnalyticsTrendBucket> {
        if (transactions.isEmpty()) return emptyList()
        val keyFmt = SimpleDateFormat("yyyy-MM", Locale.ENGLISH).apply { this.timeZone = timeZone }
        val labelFmt = SimpleDateFormat("MMM yy", Locale.ENGLISH).apply { this.timeZone = timeZone }
        val grouped = linkedMapOf<String, MutableList<FinoraDomainEngine.TxCalculationInput>>()
        val labels = linkedMapOf<String, String>()
        transactions.filter { it.dateEpochMs > 0L }.sortedBy { it.dateEpochMs }.forEach { tx ->
            val dt = Date(tx.dateEpochMs)
            val key = keyFmt.format(dt)
            labels[key] = labelFmt.format(dt)
            grouped.getOrPut(key) { mutableListOf() }.add(tx)
        }
        return grouped.entries.toList().takeLast(monthsCount).map { (key, txs) ->
            var inc = 0L
            var exp = 0L
            var ref = 0L
            txs.forEach { tx ->
                when (tx.kind) {
                    "INCOME" -> inc = Math.addExact(inc, tx.reportingInrMinor)
                    "EXPENSE" -> exp = Math.addExact(exp, tx.reportingInrMinor)
                    "REFUND" -> ref = Math.addExact(ref, tx.reportingInrMinor)
                }
            }
            FinoraAnalyticsEngine.AnalyticsTrendBucket(
                label = labels[key] ?: key,
                incomeMinor = inc,
                expenseMinor = (exp - ref).coerceAtLeast(0L)
            )
        }
    }

    fun computePeriodComparison(
        transactions: List<TransactionDoc>,
        workspaceCurrency: String,
        windowDays: Int = 30,
        nowEpochMs: Long = System.currentTimeMillis()
    ): PeriodComparisonSummary {
        val baseCurr = workspaceCurrency.trim().uppercase().ifBlank { "INR" }
        val spanMs = windowDays.toLong() * 86_400_000L
        val currStart = nowEpochMs - spanMs
        val prevStart = currStart - spanMs

        fun sumWindow(fromMs: Long, toMs: Long): Triple<Long, Long, Long> {
            var inc = 0L
            var exp = 0L
            var ref = 0L
            transactions.forEach { tx ->
                val c = tx.currency.trim().uppercase().ifBlank { baseCurr }
                if (c == baseCurr && tx.dateEpochMs in fromMs..toMs) {
                    when (tx.resolvedKind()) {
                        TransactionKind.INCOME -> inc = Math.addExact(inc, tx.amountMinor)
                        TransactionKind.EXPENSE -> exp = Math.addExact(exp, tx.amountMinor)
                        TransactionKind.REFUND -> ref = Math.addExact(ref, tx.amountMinor)
                        TransactionKind.TRANSFER -> Unit
                    }
                }
            }
            val netExp = (exp - ref).coerceAtLeast(0L)
            return Triple(inc, netExp, inc - netExp)
        }

        val current = sumWindow(currStart, nowEpochMs)
        val previous = sumWindow(prevStart, currStart - 1L)
        return PeriodComparisonSummary(
            currentIncomeMinor = current.first,
            previousIncomeMinor = previous.first,
            currentExpenseMinor = current.second,
            previousExpenseMinor = previous.second,
            currentNetMinor = current.third,
            previousNetMinor = previous.third
        )
    }

    fun validateReceivablePayableSettlement(
        record: DebtOrBillDoc,
        paymentMinor: Long,
        idempotencyKey: String
    ): Result<Pair<Long, Boolean>> {
        if (record.status == "PAID" || record.remainingMinor <= 0L) {
            return Result.failure(IllegalStateException("This record is already settled."))
        }
        if (idempotencyKey.isNotBlank() && record.lastSettlementIdempotencyKey == idempotencyKey) {
            return Result.failure(IllegalStateException("Duplicate settlement request prevented."))
        }
        return FinoraDomainEngine.computePartialPayment(record.remainingMinor, paymentMinor)
    }
}
