package com.example.core.domain

import com.example.core.firebase.BudgetDoc
import com.example.core.firebase.SavingsGoalDoc
import com.example.core.firebase.TransactionDoc
import com.example.core.localization.CurrencySymbolPlacement
import com.example.core.localization.DigitGroupingStyle
import com.example.core.money.MoneyAmount
import java.math.BigDecimal
import java.math.RoundingMode
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import kotlin.math.abs

/**
 * Pure Kotlin rule-based Smart Expense Analytics Engine.
 * Zero LLM / Gemini dependency — every metric, trend, comparison, and insight is computed
 * deterministically from real user transactions, budgets, and savings goals.
 */
object FinoraAnalyticsEngine {

    data class AnalyticsTransactionInput(
        val id: String,
        val kind: String,
        val title: String,
        val category: String,
        val accountId: String,
        val amountMinor: Long,
        val reportingMinor: Long,
        val currency: String,
        val dateEpochMs: Long,
        val idempotencyKey: String = "",
        val revision: Long = 1L,
        val excluded: Boolean = false
    )

    data class AnalyticsBudgetInput(
        val category: String,
        val limitMinor: Long,
        val period: String
    )

    data class AnalyticsGoalInput(
        val name: String,
        val targetMinor: Long,
        val savedMinor: Long
    )

    data class CategoryAnalyticsItem(
        val category: String,
        val amountMinor: Long,
        val percentOfTotal: Int,
        val transactionCount: Int,
        val previousAmountMinor: Long,
        val deltaMinor: Long,
        val deltaPercent: Int?
    )

    data class HighestExpenseSummary(
        val txId: String,
        val title: String,
        val category: String,
        val amountMinor: Long,
        val currency: String,
        val dateEpochMs: Long
    )

    data class PeriodComparisonSummary(
        val previousIncomeMinor: Long,
        val previousExpenseMinor: Long,
        val hasPreviousPeriodData: Boolean,
        val expenseDeltaMinor: Long,
        val expenseDeltaPercent: Int?,
        val incomeDeltaMinor: Long,
        val incomeDeltaPercent: Int?
    )

    data class AnalyticsTrendBucket(
        val label: String,
        val incomeMinor: Long,
        val expenseMinor: Long
    )

    enum class InsightTone {
        POSITIVE,
        WARNING,
        NEUTRAL,
        DESTRUCTIVE
    }

    data class FinancialInsightItem(
        val id: String,
        val title: String,
        val message: String,
        val tone: InsightTone
    )

    data class SmartAnalyticsSnapshot(
        val period: FinoraDomainEngine.CashflowPeriodFilter,
        val windowStartEpochMs: Long?,
        val windowEndEpochMs: Long?,
        val hasTransactions: Boolean,
        val totalIncomeMinor: Long,
        val totalExpenseMinor: Long,
        val netCashflowMinor: Long,
        val totalBudgetLimitMinor: Long,
        val budgetSpentOnTrackedCategoriesMinor: Long,
        val budgetUtilizationPercent: Int,
        val hasBudgetData: Boolean,
        val avgDailyExpenseMinor: Long,
        val avgWeeklyExpenseMinor: Long,
        val activeDaysInPeriod: Int,
        val transactionCount: Int,
        val incomeCount: Int,
        val expenseCount: Int,
        val highestExpense: HighestExpenseSummary?,
        val expenseBreakdown: List<CategoryAnalyticsItem>,
        val incomeSources: List<CategoryAnalyticsItem>,
        val periodComparison: PeriodComparisonSummary,
        val trendBuckets: List<AnalyticsTrendBucket>,
        val insights: List<FinancialInsightItem>
    )

    fun fromTransactions(transactions: List<TransactionDoc>): List<AnalyticsTransactionInput> =
        transactions.map { tx ->
            AnalyticsTransactionInput(
                id = tx.id,
                kind = tx.kind,
                title = tx.title,
                category = tx.category,
                accountId = tx.accountId,
                amountMinor = tx.amountMinor,
                reportingMinor = tx.reportingInrMinor,
                currency = tx.currency,
                dateEpochMs = tx.dateEpochMs,
                idempotencyKey = tx.idempotencyKey,
                revision = tx.revision,
                excluded = false
            )
        }

    fun deduplicateTransactions(raw: List<AnalyticsTransactionInput>): List<AnalyticsTransactionInput> {
        if (raw.isEmpty()) return emptyList()
        val seenByIdempotency = linkedMapOf<String, AnalyticsTransactionInput>()
        val result = mutableListOf<AnalyticsTransactionInput>()

        for (tx in raw) {
            if (tx.excluded || tx.reportingMinor <= 0L) continue
            val key = tx.idempotencyKey.trim()
            if (key.isEmpty()) {
                result.add(tx)
            } else {
                val existing = seenByIdempotency[key]
                if (existing == null || tx.revision >= existing.revision) {
                    seenByIdempotency[key] = tx
                }
            }
        }
        result.addAll(seenByIdempotency.values)
        return result.sortedByDescending { it.dateEpochMs }
    }

    fun analyze(
        transactions: List<AnalyticsTransactionInput>,
        budgets: List<AnalyticsBudgetInput> = emptyList(),
        goals: List<AnalyticsGoalInput> = emptyList(),
        period: FinoraDomainEngine.CashflowPeriodFilter = FinoraDomainEngine.CashflowPeriodFilter.THIS_MONTH,
        currencyCode: String = "INR",
        digitGrouping: DigitGroupingStyle = DigitGroupingStyle.INDIAN,
        currencyPlacement: CurrencySymbolPlacement = CurrencySymbolPlacement.PREFIX,
        decimalPrecision: Int? = null,
        nowEpochMs: Long = System.currentTimeMillis(),
        timeZone: TimeZone = TimeZone.getDefault(),
        firstDayOfWeek: Int = Calendar.MONDAY,
        customStartEpochMs: Long? = null,
        customEndEpochMs: Long? = null
    ): SmartAnalyticsSnapshot {
        val cleanTx = deduplicateTransactions(transactions)
        val window = FinoraDomainEngine.computePeriodWindow(
            period = period,
            nowEpochMs = nowEpochMs,
            timeZone = timeZone,
            firstDayOfWeek = firstDayOfWeek,
            customStartEpochMs = customStartEpochMs,
            customEndEpochMs = customEndEpochMs
        )
        val currentTx = filterByBounds(cleanTx, window.startInclusiveEpochMs, window.endInclusiveEpochMs)

        val previousBounds = computePreviousBounds(
            period = period,
            currentStartMs = window.startInclusiveEpochMs,
            currentEndMs = window.endInclusiveEpochMs,
            nowEpochMs = nowEpochMs,
            timeZone = timeZone
        )
        val previousTx = if (previousBounds != null) {
            filterByBounds(cleanTx, previousBounds.first, previousBounds.second)
        } else {
            emptyList()
        }

        val currentAgg = aggregateTotals(currentTx)
        val previousAgg = aggregateTotals(previousTx)

        val expenseBreakdown = buildCategoryItems(
            currentTotals = currentAgg.netCategoryExpenseMinor,
            currentCounts = currentAgg.categoryExpenseCount,
            previousTotals = previousAgg.netCategoryExpenseMinor,
            grandTotal = currentAgg.totalExpenseMinor
        )
        val incomeSources = buildCategoryItems(
            currentTotals = currentAgg.categoryIncomeMinor,
            currentCounts = currentAgg.categoryIncomeCount,
            previousTotals = previousAgg.categoryIncomeMinor,
            grandTotal = currentAgg.totalIncomeMinor
        )

        val spanDays = computeSpanDays(
            period = period,
            startMs = window.startInclusiveEpochMs,
            endMs = window.endInclusiveEpochMs,
            transactions = currentTx,
            nowEpochMs = nowEpochMs
        )
        val avgDailyExpense = if (spanDays > 0 && currentAgg.totalExpenseMinor > 0L) {
            BigDecimal.valueOf(currentAgg.totalExpenseMinor)
                .divide(BigDecimal.valueOf(spanDays.toLong()), 0, RoundingMode.HALF_UP)
                .longValueExact()
        } else 0L

        val spanWeeks = ((spanDays + 6) / 7).coerceAtLeast(1)
        val avgWeeklyExpense = if (currentAgg.totalExpenseMinor > 0L) {
            BigDecimal.valueOf(currentAgg.totalExpenseMinor)
                .divide(BigDecimal.valueOf(spanWeeks.toLong()), 0, RoundingMode.HALF_UP)
                .longValueExact()
        } else 0L

        val totalBudgetLimit = budgets.filter { it.limitMinor > 0L }.fold(0L) { acc, b ->
            safeAdd(acc, b.limitMinor)
        }
        val budgetTrackedSpend = budgets.fold(0L) { acc, b ->
            safeAdd(acc, currentAgg.netCategoryExpenseMinor[b.category] ?: 0L)
        }
        val budgetUtilization = if (totalBudgetLimit > 0L) {
            safePercent(budgetTrackedSpend, totalBudgetLimit)
        } else 0

        val hasPreviousData = previousTx.any { it.kind != "TRANSFER" }
        val expenseDelta = currentAgg.totalExpenseMinor - previousAgg.totalExpenseMinor
        val incomeDelta = currentAgg.totalIncomeMinor - previousAgg.totalIncomeMinor
        val comparison = PeriodComparisonSummary(
            previousIncomeMinor = previousAgg.totalIncomeMinor,
            previousExpenseMinor = previousAgg.totalExpenseMinor,
            hasPreviousPeriodData = hasPreviousData,
            expenseDeltaMinor = expenseDelta,
            expenseDeltaPercent = if (hasPreviousData && previousAgg.totalExpenseMinor > 0L) {
                safeSignedPercent(expenseDelta, previousAgg.totalExpenseMinor)
            } else null,
            incomeDeltaMinor = incomeDelta,
            incomeDeltaPercent = if (hasPreviousData && previousAgg.totalIncomeMinor > 0L) {
                safeSignedPercent(incomeDelta, previousAgg.totalIncomeMinor)
            } else null
        )

        val trendBuckets = buildTrendBuckets(
            transactions = currentTx,
            period = period,
            startMs = window.startInclusiveEpochMs,
            endMs = window.endInclusiveEpochMs ?: nowEpochMs,
            timeZone = timeZone
        )

        val highestExpense = currentTx
            .filter { it.kind == "EXPENSE" }
            .maxByOrNull { it.reportingMinor }
            ?.let {
                HighestExpenseSummary(
                    txId = it.id,
                    title = it.title,
                    category = it.category,
                    amountMinor = it.reportingMinor,
                    currency = currencyCode,
                    dateEpochMs = it.dateEpochMs
                )
            }

        val insights = generateRuleBasedInsights(
            period = period,
            totalIncomeMinor = currentAgg.totalIncomeMinor,
            totalExpenseMinor = currentAgg.totalExpenseMinor,
            expenseBreakdown = expenseBreakdown,
            highestExpense = highestExpense,
            comparison = comparison,
            goals = goals,
            totalBudgetLimitMinor = totalBudgetLimit,
            budgetUtilizationPercent = budgetUtilization,
            currencyCode = currencyCode,
            digitGrouping = digitGrouping,
            currencyPlacement = currencyPlacement,
            decimalPrecision = decimalPrecision
        )

        return SmartAnalyticsSnapshot(
            period = period,
            windowStartEpochMs = window.startInclusiveEpochMs,
            windowEndEpochMs = window.endInclusiveEpochMs,
            hasTransactions = currentTx.any { it.kind != "TRANSFER" },
            totalIncomeMinor = currentAgg.totalIncomeMinor,
            totalExpenseMinor = currentAgg.totalExpenseMinor,
            netCashflowMinor = currentAgg.totalIncomeMinor - currentAgg.totalExpenseMinor,
            totalBudgetLimitMinor = totalBudgetLimit,
            budgetSpentOnTrackedCategoriesMinor = budgetTrackedSpend,
            budgetUtilizationPercent = budgetUtilization,
            hasBudgetData = totalBudgetLimit > 0L,
            avgDailyExpenseMinor = avgDailyExpense,
            avgWeeklyExpenseMinor = avgWeeklyExpense,
            activeDaysInPeriod = spanDays,
            transactionCount = currentTx.count { it.kind != "TRANSFER" },
            incomeCount = currentAgg.incomeCount,
            expenseCount = currentAgg.expenseCount,
            highestExpense = highestExpense,
            expenseBreakdown = expenseBreakdown,
            incomeSources = incomeSources,
            periodComparison = comparison,
            trendBuckets = trendBuckets,
            insights = insights
        )
    }

    fun analyzeDocs(
        transactions: List<TransactionDoc>,
        budgets: List<BudgetDoc> = emptyList(),
        goals: List<SavingsGoalDoc> = emptyList(),
        period: FinoraDomainEngine.CashflowPeriodFilter = FinoraDomainEngine.CashflowPeriodFilter.THIS_MONTH,
        currencyCode: String = "INR",
        digitGrouping: DigitGroupingStyle = DigitGroupingStyle.INDIAN,
        currencyPlacement: CurrencySymbolPlacement = CurrencySymbolPlacement.PREFIX,
        decimalPrecision: Int? = null,
        nowEpochMs: Long = System.currentTimeMillis(),
        timeZone: TimeZone = TimeZone.getDefault(),
        firstDayOfWeek: Int = Calendar.MONDAY,
        customStartEpochMs: Long? = null,
        customEndEpochMs: Long? = null
    ): SmartAnalyticsSnapshot {
        return analyze(
            transactions = fromTransactions(transactions),
            budgets = budgets.map { AnalyticsBudgetInput(it.category, it.limitMinor, it.period) },
            goals = goals.map { AnalyticsGoalInput(it.name, it.targetMinor, it.savedMinor) },
            period = period,
            currencyCode = currencyCode,
            digitGrouping = digitGrouping,
            currencyPlacement = currencyPlacement,
            decimalPrecision = decimalPrecision,
            nowEpochMs = nowEpochMs,
            timeZone = timeZone,
            firstDayOfWeek = firstDayOfWeek,
            customStartEpochMs = customStartEpochMs,
            customEndEpochMs = customEndEpochMs
        )
    }

    private data class AggregatedTotals(
        val totalIncomeMinor: Long,
        val totalExpenseMinor: Long,
        val incomeCount: Int,
        val expenseCount: Int,
        val netCategoryExpenseMinor: Map<String, Long>,
        val categoryExpenseCount: Map<String, Int>,
        val categoryIncomeMinor: Map<String, Long>,
        val categoryIncomeCount: Map<String, Int>
    )

    private fun aggregateTotals(txs: List<AnalyticsTransactionInput>): AggregatedTotals {
        var income = 0L
        var grossExpense = 0L
        var totalRefunds = 0L
        var incomeCount = 0
        var expenseCount = 0
        val grossByCategory = linkedMapOf<String, Long>()
        val refundByCategory = linkedMapOf<String, Long>()
        val expenseCountByCategory = linkedMapOf<String, Int>()
        val incomeByCategory = linkedMapOf<String, Long>()
        val incomeCountByCategory = linkedMapOf<String, Int>()

        for (tx in txs) {
            when (tx.kind) {
                "INCOME" -> {
                    income = safeAdd(income, tx.reportingMinor)
                    incomeCount++
                    incomeByCategory[tx.category] = safeAdd(incomeByCategory[tx.category] ?: 0L, tx.reportingMinor)
                    incomeCountByCategory[tx.category] = (incomeCountByCategory[tx.category] ?: 0) + 1
                }
                "EXPENSE" -> {
                    grossExpense = safeAdd(grossExpense, tx.reportingMinor)
                    expenseCount++
                    grossByCategory[tx.category] = safeAdd(grossByCategory[tx.category] ?: 0L, tx.reportingMinor)
                    expenseCountByCategory[tx.category] = (expenseCountByCategory[tx.category] ?: 0) + 1
                }
                "REFUND" -> {
                    totalRefunds = safeAdd(totalRefunds, tx.reportingMinor)
                    refundByCategory[tx.category] = safeAdd(refundByCategory[tx.category] ?: 0L, tx.reportingMinor)
                }
                // TRANSFER excluded from income/expense analytics
            }
        }
        val netExpense = (grossExpense - totalRefunds).coerceAtLeast(0L)
        val netByCategory = linkedMapOf<String, Long>()
        grossByCategory.forEach { (cat, spent) ->
            val netCat = (spent - (refundByCategory[cat] ?: 0L)).coerceAtLeast(0L)
            if (netCat > 0L) netByCategory[cat] = netCat
        }
        return AggregatedTotals(
            totalIncomeMinor = income,
            totalExpenseMinor = netExpense,
            incomeCount = incomeCount,
            expenseCount = expenseCount,
            netCategoryExpenseMinor = netByCategory,
            categoryExpenseCount = expenseCountByCategory,
            categoryIncomeMinor = incomeByCategory,
            categoryIncomeCount = incomeCountByCategory
        )
    }

    private fun buildCategoryItems(
        currentTotals: Map<String, Long>,
        currentCounts: Map<String, Int>,
        previousTotals: Map<String, Long>,
        grandTotal: Long
    ): List<CategoryAnalyticsItem> {
        return currentTotals.entries
            .sortedByDescending { it.value }
            .map { (cat, amt) ->
                val prev = previousTotals[cat] ?: 0L
                val delta = amt - prev
                CategoryAnalyticsItem(
                    category = cat,
                    amountMinor = amt,
                    percentOfTotal = if (grandTotal > 0L) safePercent(amt, grandTotal).coerceIn(0, 100) else 0,
                    transactionCount = currentCounts[cat] ?: 0,
                    previousAmountMinor = prev,
                    deltaMinor = delta,
                    deltaPercent = if (prev > 0L) safeSignedPercent(delta, prev) else null
                )
            }
    }

    private fun filterByBounds(
        txs: List<AnalyticsTransactionInput>,
        startMs: Long?,
        endMs: Long?
    ): List<AnalyticsTransactionInput> {
        return txs.filter { tx ->
            val okStart = startMs == null || tx.dateEpochMs >= startMs
            val okEnd = endMs == null || tx.dateEpochMs <= endMs
            okStart && okEnd
        }
    }

    private fun computePreviousBounds(
        period: FinoraDomainEngine.CashflowPeriodFilter,
        currentStartMs: Long?,
        currentEndMs: Long?,
        nowEpochMs: Long,
        timeZone: TimeZone
    ): Pair<Long, Long>? {
        if (period == FinoraDomainEngine.CashflowPeriodFilter.ALL_TIME) return null
        val start = currentStartMs ?: return null
        val end = currentEndMs ?: nowEpochMs
        return when (period) {
            FinoraDomainEngine.CashflowPeriodFilter.THIS_WEEK -> {
                val prevEnd = start - 1L
                val prevStart = Calendar.getInstance(timeZone).apply {
                    timeInMillis = start
                    add(Calendar.WEEK_OF_YEAR, -1)
                }.timeInMillis
                prevStart to prevEnd
            }
            FinoraDomainEngine.CashflowPeriodFilter.THIS_MONTH -> {
                val prevEnd = start - 1L
                val prevStart = Calendar.getInstance(timeZone).apply {
                    timeInMillis = start
                    add(Calendar.MONTH, -1)
                }.timeInMillis
                prevStart to prevEnd
            }
            FinoraDomainEngine.CashflowPeriodFilter.THIS_YEAR -> {
                val prevEnd = start - 1L
                val prevStart = Calendar.getInstance(timeZone).apply {
                    timeInMillis = start
                    add(Calendar.YEAR, -1)
                }.timeInMillis
                prevStart to prevEnd
            }
            FinoraDomainEngine.CashflowPeriodFilter.CUSTOM_RANGE -> {
                val span = (end - start).coerceAtLeast(1L)
                val prevEnd = start - 1L
                val prevStart = (prevEnd - span).coerceAtLeast(0L)
                prevStart to prevEnd
            }
            FinoraDomainEngine.CashflowPeriodFilter.ALL_TIME -> null
        }
    }

    private fun computeSpanDays(
        period: FinoraDomainEngine.CashflowPeriodFilter,
        startMs: Long?,
        endMs: Long?,
        transactions: List<AnalyticsTransactionInput>,
        nowEpochMs: Long
    ): Int {
        val msPerDay = 86_400_000L
        return if (period == FinoraDomainEngine.CashflowPeriodFilter.ALL_TIME) {
            val minTs = transactions.minOfOrNull { it.dateEpochMs } ?: return 0
            val maxTs = (transactions.maxOfOrNull { it.dateEpochMs } ?: nowEpochMs).coerceAtLeast(minTs)
            (((maxTs - minTs) / msPerDay).toInt() + 1).coerceAtLeast(1)
        } else {
            val s = startMs ?: return 1
            val e = (endMs ?: nowEpochMs).coerceAtLeast(s)
            (((e - s) / msPerDay).toInt() + 1).coerceAtLeast(1)
        }
    }

    private fun buildTrendBuckets(
        transactions: List<AnalyticsTransactionInput>,
        period: FinoraDomainEngine.CashflowPeriodFilter,
        startMs: Long?,
        endMs: Long,
        timeZone: TimeZone
    ): List<AnalyticsTrendBucket> {
        val nonTransfer = transactions.filter { it.kind == "INCOME" || it.kind == "EXPENSE" || it.kind == "REFUND" }
        if (nonTransfer.isEmpty()) return emptyList()

        val useMonthlyBuckets = period == FinoraDomainEngine.CashflowPeriodFilter.THIS_YEAR ||
            period == FinoraDomainEngine.CashflowPeriodFilter.ALL_TIME ||
            (startMs != null && (endMs - startMs) > 45L * 86_400_000L)

        val fmtPattern = if (useMonthlyBuckets) "MMM yy" else "dd MMM"
        val formatter = SimpleDateFormat(fmtPattern, Locale.ENGLISH).apply { this.timeZone = timeZone }
        val keyFmt = SimpleDateFormat(if (useMonthlyBuckets) "yyyy-MM" else "yyyy-MM-dd", Locale.ENGLISH).apply {
            this.timeZone = timeZone
        }

        val grouped = linkedMapOf<String, Pair<String, MutableList<AnalyticsTransactionInput>>>()
        nonTransfer.sortedBy { it.dateEpochMs }.forEach { tx ->
            val dt = Date(tx.dateEpochMs)
            val key = keyFmt.format(dt)
            val label = formatter.format(dt)
            grouped.getOrPut(key) { label to mutableListOf() }.second.add(tx)
        }

        return grouped.values.toList().takeLast(8).map { (label, txs) ->
            val agg = aggregateTotals(txs)
            AnalyticsTrendBucket(
                label = label,
                incomeMinor = agg.totalIncomeMinor,
                expenseMinor = agg.totalExpenseMinor
            )
        }
    }

    private fun generateRuleBasedInsights(
        period: FinoraDomainEngine.CashflowPeriodFilter,
        totalIncomeMinor: Long,
        totalExpenseMinor: Long,
        expenseBreakdown: List<CategoryAnalyticsItem>,
        highestExpense: HighestExpenseSummary?,
        comparison: PeriodComparisonSummary,
        goals: List<AnalyticsGoalInput>,
        totalBudgetLimitMinor: Long,
        budgetUtilizationPercent: Int,
        currencyCode: String,
        digitGrouping: DigitGroupingStyle,
        currencyPlacement: CurrencySymbolPlacement,
        decimalPrecision: Int?
    ): List<FinancialInsightItem> {
        val list = mutableListOf<FinancialInsightItem>()
        fun fmt(minor: Long): String = MoneyAmount(minor, currencyCode).formatWithConfig(
            grouping = digitGrouping,
            placement = currencyPlacement,
            precisionOverride = decimalPrecision
        )

        val topCat = expenseBreakdown.firstOrNull()
        if (topCat != null && totalExpenseMinor > 0L) {
            list.add(
                FinancialInsightItem(
                    id = "insight_top_category",
                    title = "Top Spending Category",
                    message = "${topCat.category} leads ${period.label.lowercase()} spending at ${fmt(topCat.amountMinor)} (${topCat.percentOfTotal}% of total expenses).",
                    tone = InsightTone.NEUTRAL
                )
            )
        }

        if (highestExpense != null && highestExpense.amountMinor > 0L) {
            list.add(
                FinancialInsightItem(
                    id = "insight_highest_expense",
                    title = "Largest Single Expense",
                    message = "'${highestExpense.title}' (${highestExpense.category}) was ${fmt(highestExpense.amountMinor)}.",
                    tone = InsightTone.NEUTRAL
                )
            )
        }

        val expPct = comparison.expenseDeltaPercent
        if (comparison.hasPreviousPeriodData && expPct != null) {
            when {
                comparison.expenseDeltaMinor > 0L -> list.add(
                    FinancialInsightItem(
                        id = "insight_expense_trend",
                        title = "Spending Up vs Prior Period",
                        message = "Expenses increased by ${abs(expPct)}% (+${fmt(comparison.expenseDeltaMinor)}) compared to the previous period.",
                        tone = if (expPct >= 20) InsightTone.WARNING else InsightTone.NEUTRAL
                    )
                )
                comparison.expenseDeltaMinor < 0L -> list.add(
                    FinancialInsightItem(
                        id = "insight_expense_trend",
                        title = "Spending Down vs Prior Period",
                        message = "You spent ${abs(expPct)}% less (-${fmt(abs(comparison.expenseDeltaMinor))}) than in the previous period.",
                        tone = InsightTone.POSITIVE
                    )
                )
                else -> list.add(
                    FinancialInsightItem(
                        id = "insight_expense_trend",
                        title = "Steady Spending",
                        message = "Expenses match the prior period (${fmt(totalExpenseMinor)}).",
                        tone = InsightTone.NEUTRAL
                    )
                )
            }
        }

        val incPct = comparison.incomeDeltaPercent
        if (comparison.hasPreviousPeriodData && incPct != null && comparison.incomeDeltaMinor != 0L) {
            val up = comparison.incomeDeltaMinor > 0L
            list.add(
                FinancialInsightItem(
                    id = "insight_income_trend",
                    title = if (up) "Income Growth" else "Lower Income vs Prior Period",
                    message = if (up) {
                        "Income rose ${abs(incPct)}% (+${fmt(comparison.incomeDeltaMinor)}) over the previous period."
                    } else {
                        "Income is ${abs(incPct)}% lower (-${fmt(abs(comparison.incomeDeltaMinor))}) than the previous period."
                    },
                    tone = if (up) InsightTone.POSITIVE else InsightTone.WARNING
                )
            )
        } else if (totalIncomeMinor > 0L && totalExpenseMinor > 0L) {
            val savedMinor = totalIncomeMinor - totalExpenseMinor
            val savingsRate = safeSignedPercent(savedMinor, totalIncomeMinor)
            list.add(
                FinancialInsightItem(
                    id = "insight_cashflow_rate",
                    title = if (savedMinor >= 0L) "Positive Cash Flow" else "Expenses Exceed Income",
                    message = if (savedMinor >= 0L) {
                        "You retained $savingsRate% of ${period.label.lowercase()} income (${fmt(savedMinor)} net surplus)."
                    } else {
                        "Outflows exceeded income by ${fmt(abs(savedMinor))} during ${period.label.lowercase()}."
                    },
                    tone = if (savedMinor >= 0L) InsightTone.POSITIVE else InsightTone.DESTRUCTIVE
                )
            )
        }

        if (totalBudgetLimitMinor > 0L) {
            val tone = when {
                budgetUtilizationPercent >= 100 -> InsightTone.DESTRUCTIVE
                budgetUtilizationPercent >= 80 -> InsightTone.WARNING
                else -> InsightTone.POSITIVE
            }
            list.add(
                FinancialInsightItem(
                    id = "insight_budget_health",
                    title = "Budget Utilization",
                    message = "You have used $budgetUtilizationPercent% of your ${fmt(totalBudgetLimitMinor)} configured category budgets.",
                    tone = tone
                )
            )
        }

        val activeGoals = goals.filter { it.targetMinor > 0L && it.savedMinor < it.targetMinor }
        if (activeGoals.isNotEmpty()) {
            val totalTarget = activeGoals.fold(0L) { acc, g -> safeAdd(acc, g.targetMinor) }
            val totalSaved = activeGoals.fold(0L) { acc, g -> safeAdd(acc, g.savedMinor.coerceAtLeast(0L)) }
            val pct = if (totalTarget > 0L) safePercent(totalSaved, totalTarget).coerceIn(0, 100) else 0
            list.add(
                FinancialInsightItem(
                    id = "insight_savings_goals",
                    title = "Savings Goal Progress",
                    message = "${activeGoals.size} active goal${if (activeGoals.size == 1) "" else "s"} at $pct% combined (${fmt(totalSaved)} of ${fmt(totalTarget)}).",
                    tone = InsightTone.POSITIVE
                )
            )
        }

        return list
    }

    private fun safeAdd(a: Long, b: Long): Long =
        BigDecimal.valueOf(a).add(BigDecimal.valueOf(b))
            .coerceIn(BigDecimal.valueOf(Long.MIN_VALUE), BigDecimal.valueOf(Long.MAX_VALUE))
            .longValueExact()

    private fun safePercent(numerator: Long, denominator: Long): Int {
        if (denominator <= 0L) return 0
        return BigDecimal.valueOf(numerator)
            .multiply(BigDecimal.valueOf(100L))
            .divide(BigDecimal.valueOf(denominator), 0, RoundingMode.HALF_UP)
            .toInt()
    }

    private fun safeSignedPercent(delta: Long, base: Long): Int? {
        if (base <= 0L) return null
        return BigDecimal.valueOf(delta)
            .multiply(BigDecimal.valueOf(100L))
            .divide(BigDecimal.valueOf(base), 0, RoundingMode.HALF_UP)
            .toInt()
    }
}
