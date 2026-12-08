package com.example.core.domain

import com.example.core.money.MoneyAmount
import java.math.BigDecimal
import java.math.RoundingMode
import kotlin.math.abs

/**
 * Pure Kotlin (zero Android imports) KMP-ready domain engine for FINORA.
 * Contains shared phone normalization, decimal-safe currency parsing (BigDecimal),
 * accounting calculations (transfers excluded from income/expense),
 * running Khata balance & settlement math, GST itemized invoice totals,
 * budget utilization, savings goal progress, net worth, exact family splits,
 * date-range filtering, and predefined categories.
 */
object FinoraDomainEngine {

    val supportedCurrencies: List<String> = listOf("INR", "USD", "EUR", "GBP", "AED", "CAD", "AUD", "SGD", "JPY")

    val expenseCategories: List<String> = listOf(
        "Groceries & Essentials",
        "Housing & Rent",
        "Utilities & Bills",
        "Transport & Fuel",
        "Dining & Food",
        "Health & Medical",
        "Education",
        "Family & Care",
        "Travel",
        "Shopping",
        "Business Operations",
        "Subscriptions",
        "Other"
    )

    val incomeCategories: List<String> = listOf(
        "Salary",
        "Business Revenue",
        "Freelance & Consulting",
        "Dividends & Interest",
        "Rental Income",
        "Allowance",
        "Other Income"
    )

    /**
     * Safely normalizes user or Contact Picker phone numbers to digits + optional leading '+'.
     */
    fun normalizePhoneNumber(raw: String): String {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return ""
        val hasLeadingPlus = trimmed.startsWith("+")
        val digitsOnly = trimmed.filter { it.isDigit() }
        return if (hasLeadingPlus && digitsOnly.isNotEmpty()) "+$digitsOnly" else digitsOnly
    }

    fun isValidPhoneNumber(normalized: String): Boolean {
        val digitsCount = normalized.count { it.isDigit() }
        return normalized.length in 7..24 && digitsCount in 7..15
    }

    /**
     * Canonical comparison key so local (9876543210), trunk-prefixed (09876543210),
     * and E.164 (+919876543210) variants of the same mobile number match as one customer.
     */
    fun phoneDigitsMatchKey(raw: String): String {
        val digitsOnly = raw.filter { it.isDigit() }
        return if (digitsOnly.length >= 10) digitsOnly.takeLast(10) else digitsOnly
    }

    /**
     * Parses a user-entered decimal string (e.g., "1250.50" or "500") into exact minor units
     * without floating-point accumulation errors.
     */
    fun parseMajorToMinorUnits(rawInput: String): Long? = parseMajorToMinorUnits(rawInput, scale = 2)

    fun parseMajorToMinorUnits(rawInput: String, scale: Int): Long? {
        require(scale in 0..4) { "Currency minor unit scale must be in 0..4" }
        val clean = rawInput.trim().replace(",", "")
        if (clean.isEmpty()) return null
        if (scale == 0) {
            if (!clean.matches(Regex("^\\d+$"))) return null
            return clean.toLongOrNull()
        }
        if (!clean.matches(Regex("^\\d+(\\.\\d{1,$scale})?$"))) return null
        val parts = clean.split(".")
        val major = parts[0].toLongOrNull() ?: return null
        val minor = if (parts.size == 2) {
            parts[1].padEnd(scale, '0').toLongOrNull() ?: return null
        } else {
            0L
        }
        var factor = 1L
        repeat(scale) { factor *= 10L }
        return try {
            Math.addExact(Math.multiplyExact(major, factor), minor)
        } catch (_: ArithmeticException) {
            null
        }
    }

    /**
     * Computes GST minor units and invoice total in exact integer minor units using BigDecimal HALF_UP.
     */
    fun computeInvoiceTotals(subtotalMinor: Long, gstPercent: Int): Pair<Long, Long> {
        require(subtotalMinor >= 0L) { "Subtotal must be non-negative" }
        require(gstPercent in 0..28) { "GST percent must be 0..28" }
        val gstMinor = BigDecimal.valueOf(subtotalMinor)
            .multiply(BigDecimal.valueOf(gstPercent.toLong()))
            .divide(BigDecimal.valueOf(100L), 0, RoundingMode.HALF_UP)
            .longValueExact()
        return gstMinor to Math.addExact(subtotalMinor, gstMinor)
    }

    data class InvoiceLineItemInput(
        val description: String,
        val quantity: Long,
        val unitPriceMinor: Long
    )

    data class ItemizedInvoiceSummary(
        val subtotalMinor: Long,
        val discountMinor: Long,
        val taxableSubtotalMinor: Long,
        val gstMinor: Long,
        val grandTotalMinor: Long,
        val paidMinor: Long,
        val outstandingMinor: Long
    )

    /**
     * Computes itemized invoice subtotal, discount, GST, grand total, and outstanding balance
     * using exact integer / BigDecimal arithmetic.
     */
    fun computeItemizedInvoice(
        lineItems: List<InvoiceLineItemInput>,
        discountMinor: Long = 0L,
        gstPercent: Int = 0,
        paidMinor: Long = 0L
    ): ItemizedInvoiceSummary {
        require(discountMinor >= 0L) { "Discount must be non-negative" }
        require(gstPercent in 0..28) { "GST percent must be 0..28" }
        require(paidMinor >= 0L) { "Paid amount must be non-negative" }

        var subtotal = 0L
        lineItems.forEach { item ->
            require(item.quantity >= 0L) { "Line item quantity cannot be negative" }
            require(item.unitPriceMinor >= 0L) { "Line item unit price cannot be negative" }
            val lineTotal = Math.multiplyExact(item.quantity, item.unitPriceMinor)
            subtotal = Math.addExact(subtotal, lineTotal)
        }
        require(discountMinor <= subtotal) { "Discount cannot exceed invoice subtotal" }

        val taxable = Math.subtractExact(subtotal, discountMinor)
        val (gstMinor, grandTotal) = computeInvoiceTotals(taxable, gstPercent)
        val cappedPaid = paidMinor.coerceAtMost(grandTotal)
        val outstanding = Math.subtractExact(grandTotal, cappedPaid)

        return ItemizedInvoiceSummary(
            subtotalMinor = subtotal,
            discountMinor = discountMinor,
            taxableSubtotalMinor = taxable,
            gstMinor = gstMinor,
            grandTotalMinor = grandTotal,
            paidMinor = cappedPaid,
            outstandingMinor = outstanding
        )
    }

    // --- Budget Utilization & Savings Goal Progress ---

    data class BudgetUtilizationSummary(
        val limitMinor: Long,
        val spentMinor: Long,
        val remainingMinor: Long,
        val percentUsed: Int,
        val isWarning: Boolean,
        val isOverBudget: Boolean
    )

    fun computeBudgetUtilization(limitMinor: Long, spentMinor: Long): BudgetUtilizationSummary {
        require(limitMinor > 0L) { "Budget limit must be positive" }
        val safeSpent = spentMinor.coerceAtLeast(0L)
        val remaining = Math.subtractExact(limitMinor, safeSpent)
        val percent = BigDecimal.valueOf(safeSpent)
            .multiply(BigDecimal.valueOf(100L))
            .divide(BigDecimal.valueOf(limitMinor), 0, RoundingMode.HALF_UP)
            .intValueExact()
        return BudgetUtilizationSummary(
            limitMinor = limitMinor,
            spentMinor = safeSpent,
            remainingMinor = remaining,
            percentUsed = percent,
            isWarning = percent in 80..99,
            isOverBudget = safeSpent > limitMinor
        )
    }

    data class SavingsGoalProgressSummary(
        val targetMinor: Long,
        val savedMinor: Long,
        val remainingMinor: Long,
        val percentComplete: Int,
        val isCompleted: Boolean
    )

    fun computeSavingsGoalProgress(targetMinor: Long, savedMinor: Long): SavingsGoalProgressSummary {
        require(targetMinor > 0L) { "Savings target must be positive" }
        val safeSaved = savedMinor.coerceAtLeast(0L)
        val remaining = (targetMinor - safeSaved).coerceAtLeast(0L)
        val percent = BigDecimal.valueOf(safeSaved)
            .multiply(BigDecimal.valueOf(100L))
            .divide(BigDecimal.valueOf(targetMinor), 0, RoundingMode.HALF_UP)
            .intValueExact()
            .coerceIn(0, 100)
        return SavingsGoalProgressSummary(
            targetMinor = targetMinor,
            savedMinor = safeSaved,
            remainingMinor = remaining,
            percentComplete = percent,
            isCompleted = safeSaved >= targetMinor
        )
    }

    // --- Net Worth Calculation ---

    data class NetWorthSummary(
        val hasAnyRecord: Boolean,
        val positiveAccountsMinor: Long,
        val negativeAccountsMinor: Long,
        val savingsAssetsMinor: Long,
        val khataReceivableMinor: Long,
        val khataPayableMinor: Long,
        val activeDebtsMinor: Long,
        val totalAssetsMinor: Long,
        val totalLiabilitiesMinor: Long,
        val netWorthMinor: Long
    )

    fun computeNetWorth(
        accountBalancesMinor: List<Long>,
        savingsSavedMinor: List<Long>,
        activeDebtRemainingMinor: List<Long>,
        khataEntries: List<KhataLedgerEntryInput>
    ): NetWorthSummary {
        val hasAny = accountBalancesMinor.isNotEmpty() ||
            savingsSavedMinor.isNotEmpty() ||
            activeDebtRemainingMinor.isNotEmpty() ||
            khataEntries.isNotEmpty()

        val posAcc = accountBalancesMinor.filter { it > 0L }.fold(0L) { acc, v -> Math.addExact(acc, v) }
        val negAcc = accountBalancesMinor.filter { it < 0L }.fold(0L) { acc, v -> Math.addExact(acc, -v) }
        val savings = savingsSavedMinor.filter { it > 0L }.fold(0L) { acc, v -> Math.addExact(acc, v) }
        val activeDebts = activeDebtRemainingMinor.filter { it > 0L }.fold(0L) { acc, v -> Math.addExact(acc, v) }
        val khataNet = computeKhataNetBalance(khataEntries)
        val khataReceivable = if (khataNet > 0L) khataNet else 0L
        val khataPayable = if (khataNet < 0L) -khataNet else 0L

        val totalAssets = Math.addExact(Math.addExact(posAcc, savings), khataReceivable)
        val totalLiabilities = Math.addExact(Math.addExact(negAcc, activeDebts), khataPayable)
        val netWorth = Math.subtractExact(totalAssets, totalLiabilities)

        return NetWorthSummary(
            hasAnyRecord = hasAny,
            positiveAccountsMinor = posAcc,
            negativeAccountsMinor = negAcc,
            savingsAssetsMinor = savings,
            khataReceivableMinor = khataReceivable,
            khataPayableMinor = khataPayable,
            activeDebtsMinor = activeDebts,
            totalAssetsMinor = totalAssets,
            totalLiabilitiesMinor = totalLiabilities,
            netWorthMinor = netWorth
        )
    }

    // --- Family Expense Splits (Exact Minor-Unit Distribution) ---

    /**
     * Splits a total minor-unit amount equally across [participantCount] members,
     * distributing any 1-minor-unit remainder deterministically to the first [remainder] shares
     * so that shares.sum() == totalMinor ALWAYS (zero lost paise/cents).
     */
    fun computeEqualSplitShares(totalMinor: Long, participantCount: Int): List<Long> {
        require(totalMinor > 0L) { "Split total must be positive" }
        require(participantCount >= 2) { "At least 2 participants are required for a split" }
        val base = totalMinor / participantCount
        val remainder = (totalMinor % participantCount).toInt()
        return List(participantCount) { idx ->
            if (idx < remainder) base + 1L else base
        }
    }

    /**
     * Validates custom member split shares: every share must be >= 0 and their sum must equal totalMinor.
     */
    fun validateCustomSplitShares(totalMinor: Long, customSharesMinor: List<Long>): Result<Unit> {
        if (totalMinor <= 0L) return Result.failure(IllegalArgumentException("Split total must be positive."))
        if (customSharesMinor.size < 2) return Result.failure(IllegalArgumentException("At least 2 participants are required."))
        if (customSharesMinor.any { it < 0L }) return Result.failure(IllegalArgumentException("Custom split shares cannot be negative."))
        val sum = customSharesMinor.fold(0L) { acc, v -> Math.addExact(acc, v) }
        return if (sum == totalMinor) {
            Result.success(Unit)
        } else {
            Result.failure(
                IllegalArgumentException(
                    "Custom split shares total ($sum minor) must equal the expense total ($totalMinor minor)."
                )
            )
        }
    }

    // --- Digital Udhar Khata Math ---

    data class KhataLedgerEntryInput(
        val id: String,
        val direction: String, // GIVEN, RECEIVED, SETTLEMENT
        val amountMinor: Long,
        val dateEpochMs: Long
    )

    data class KhataAggregateSummary(
        val totalGivenMinor: Long,
        val totalReceivedMinor: Long,
        val totalSettlementsMinor: Long,
        val netBalanceMinor: Long,
        val receivableMinor: Long,
        val payableMinor: Long
    )

    fun computeKhataRunningBalances(
        entries: List<KhataLedgerEntryInput>
    ): Map<String, Long> {
        var running = 0L
        val result = linkedMapOf<String, Long>()
        entries.sortedBy { it.dateEpochMs }.forEach { entry ->
            running += when (entry.direction) {
                "GIVEN" -> entry.amountMinor
                "RECEIVED", "SETTLEMENT" -> -entry.amountMinor
                else -> 0L
            }
            result[entry.id] = running
        }
        return result
    }

    fun computeKhataNetBalance(entries: List<KhataLedgerEntryInput>): Long {
        return entries.fold(0L) { acc, entry ->
            acc + when (entry.direction) {
                "GIVEN" -> entry.amountMinor
                "RECEIVED", "SETTLEMENT" -> -entry.amountMinor
                else -> 0L
            }
        }
    }

    fun computeKhataAggregateSummary(entries: List<KhataLedgerEntryInput>): KhataAggregateSummary {
        var given = 0L
        var received = 0L
        var settled = 0L
        entries.forEach { entry ->
            when (entry.direction) {
                "GIVEN" -> given = Math.addExact(given, entry.amountMinor)
                "RECEIVED" -> received = Math.addExact(received, entry.amountMinor)
                "SETTLEMENT" -> settled = Math.addExact(settled, entry.amountMinor)
            }
        }
        val net = given - received - settled
        return KhataAggregateSummary(
            totalGivenMinor = given,
            totalReceivedMinor = received,
            totalSettlementsMinor = settled,
            netBalanceMinor = net,
            receivableMinor = if (net > 0L) net else 0L,
            payableMinor = if (net < 0L) -net else 0L
        )
    }

    /**
     * Computes remaining balance after a partial or full payment against a debt/bill/open balance.
     * Rejects zero/negative payments and overpayments exceeding the remaining balance.
     */
    fun computePartialPayment(currentRemainingMinor: Long, paymentMinor: Long): Result<Pair<Long, Boolean>> {
        if (currentRemainingMinor <= 0L) {
            return Result.failure(IllegalArgumentException("Record is already fully settled."))
        }
        if (paymentMinor <= 0L) {
            return Result.failure(IllegalArgumentException("Payment amount must be greater than zero."))
        }
        if (paymentMinor > currentRemainingMinor) {
            return Result.failure(IllegalArgumentException("Payment cannot exceed the remaining balance."))
        }
        val nextRemaining = currentRemainingMinor - paymentMinor
        return Result.success(nextRemaining to (nextRemaining == 0L))
    }

    // --- Real Cashflow & Date-Range Filtering ---

    data class TxCalculationInput(
        val kind: String, // INCOME, EXPENSE, TRANSFER, REFUND
        val reportingInrMinor: Long,
        val category: String,
        val dateEpochMs: Long = 0L
    )

    data class RealCashflowSummary(
        val hasTransactions: Boolean,
        val totalIncomeMinor: Long,
        val totalExpenseMinor: Long,
        val netCashflowMinor: Long,
        val categorySpendMinor: Map<String, Long>
    )

    fun filterTransactionsByDateRange(
        transactions: List<TxCalculationInput>,
        startInclusiveEpochMs: Long?,
        endInclusiveEpochMs: Long?
    ): List<TxCalculationInput> {
        if (startInclusiveEpochMs != null && endInclusiveEpochMs != null) {
            require(endInclusiveEpochMs >= startInclusiveEpochMs) {
                "End date must be on or after start date."
            }
        }
        return transactions.filter { tx ->
            val afterStart = startInclusiveEpochMs == null || tx.dateEpochMs >= startInclusiveEpochMs
            val beforeEnd = endInclusiveEpochMs == null || tx.dateEpochMs <= endInclusiveEpochMs
            afterStart && beforeEnd
        }
    }

    enum class CashflowPeriodFilter(val label: String) {
        THIS_WEEK("This Week"),
        THIS_MONTH("This Month"),
        THIS_YEAR("This Year"),
        ALL_TIME("All Time"),
        CUSTOM_RANGE("Custom Range")
    }

    data class PeriodWindowBounds(
        val startInclusiveEpochMs: Long?,
        val endInclusiveEpochMs: Long?
    )

    fun computePeriodWindow(
        period: CashflowPeriodFilter,
        nowEpochMs: Long = System.currentTimeMillis(),
        timeZone: java.util.TimeZone = java.util.TimeZone.getDefault(),
        firstDayOfWeek: Int = java.util.Calendar.MONDAY,
        customStartEpochMs: Long? = null,
        customEndEpochMs: Long? = null
    ): PeriodWindowBounds {
        if (period == CashflowPeriodFilter.ALL_TIME) {
            return PeriodWindowBounds(null, null)
        }
        if (period == CashflowPeriodFilter.CUSTOM_RANGE) {
            val start = customStartEpochMs ?: computeStartOfMonth(nowEpochMs, timeZone)
            val end = (customEndEpochMs ?: nowEpochMs).coerceAtLeast(start)
            val startDay = normalizeStartOfDay(start, timeZone)
            val endDay = normalizeEndOfDay(end, timeZone)
            return PeriodWindowBounds(startDay, endDay)
        }
        val cal = java.util.Calendar.getInstance(timeZone).apply {
            this.firstDayOfWeek = firstDayOfWeek
            timeInMillis = nowEpochMs
            set(java.util.Calendar.HOUR_OF_DAY, 0)
            set(java.util.Calendar.MINUTE, 0)
            set(java.util.Calendar.SECOND, 0)
            set(java.util.Calendar.MILLISECOND, 0)
            when (period) {
                CashflowPeriodFilter.THIS_WEEK -> {
                    val dow = get(java.util.Calendar.DAY_OF_WEEK)
                    val delta = (dow - firstDayOfWeek + 7) % 7
                    add(java.util.Calendar.DAY_OF_MONTH, -delta)
                }
                CashflowPeriodFilter.THIS_MONTH -> {
                    set(java.util.Calendar.DAY_OF_MONTH, 1)
                }
                CashflowPeriodFilter.THIS_YEAR -> {
                    set(java.util.Calendar.MONTH, java.util.Calendar.JANUARY)
                    set(java.util.Calendar.DAY_OF_MONTH, 1)
                }
                else -> Unit
            }
        }
        return PeriodWindowBounds(startInclusiveEpochMs = cal.timeInMillis, endInclusiveEpochMs = nowEpochMs)
    }

    private fun computeStartOfMonth(nowEpochMs: Long, timeZone: java.util.TimeZone): Long {
        return java.util.Calendar.getInstance(timeZone).apply {
            timeInMillis = nowEpochMs
            set(java.util.Calendar.DAY_OF_MONTH, 1)
            set(java.util.Calendar.HOUR_OF_DAY, 0)
            set(java.util.Calendar.MINUTE, 0)
            set(java.util.Calendar.SECOND, 0)
            set(java.util.Calendar.MILLISECOND, 0)
        }.timeInMillis
    }

    private fun normalizeStartOfDay(epochMs: Long, timeZone: java.util.TimeZone): Long {
        return java.util.Calendar.getInstance(timeZone).apply {
            timeInMillis = epochMs
            set(java.util.Calendar.HOUR_OF_DAY, 0)
            set(java.util.Calendar.MINUTE, 0)
            set(java.util.Calendar.SECOND, 0)
            set(java.util.Calendar.MILLISECOND, 0)
        }.timeInMillis
    }

    private fun normalizeEndOfDay(epochMs: Long, timeZone: java.util.TimeZone): Long {
        return java.util.Calendar.getInstance(timeZone).apply {
            timeInMillis = epochMs
            set(java.util.Calendar.HOUR_OF_DAY, 23)
            set(java.util.Calendar.MINUTE, 59)
            set(java.util.Calendar.SECOND, 59)
            set(java.util.Calendar.MILLISECOND, 999)
        }.timeInMillis
    }

    data class CurrencyIsolatedBalanceSummary(
        val primaryCurrency: String,
        val primaryBalanceMinor: Long,
        val primaryPositiveMinor: Long,
        val primaryNegativeMinor: Long,
        val hasPrimaryAccounts: Boolean,
        val otherCurrencyTotalsMinor: Map<String, Long>
    )

    /**
     * Aggregates account balances strictly per currency so foreign-currency minor units
     * (e.g., USD cents) are NEVER silently mixed 1:1 into INR paise totals.
     */
    fun computeCurrencyIsolatedBalances(
        accountBalances: List<Pair<String, Long>>,
        primaryCurrency: String
    ): CurrencyIsolatedBalanceSummary {
        val targetCurrency = primaryCurrency.trim().uppercase().ifBlank { "INR" }
        var primarySum = 0L
        var primaryPositive = 0L
        var primaryNegative = 0L
        var hasPrimary = false
        val others = linkedMapOf<String, Long>()

        accountBalances.forEach { (rawCurr, balanceMinor) ->
            val curr = rawCurr.trim().uppercase().ifBlank { targetCurrency }
            if (curr == targetCurrency) {
                hasPrimary = true
                primarySum = Math.addExact(primarySum, balanceMinor)
                if (balanceMinor > 0L) {
                    primaryPositive = Math.addExact(primaryPositive, balanceMinor)
                } else if (balanceMinor < 0L) {
                    primaryNegative = Math.addExact(primaryNegative, Math.negateExact(balanceMinor))
                }
            } else {
                others[curr] = Math.addExact(others[curr] ?: 0L, balanceMinor)
            }
        }
        return CurrencyIsolatedBalanceSummary(
            primaryCurrency = targetCurrency,
            primaryBalanceMinor = primarySum,
            primaryPositiveMinor = primaryPositive,
            primaryNegativeMinor = primaryNegative,
            hasPrimaryAccounts = hasPrimary,
            otherCurrencyTotalsMinor = others
        )
    }

    fun computePeriodCashflow(
        transactions: List<TxCalculationInput>,
        period: CashflowPeriodFilter,
        nowEpochMs: Long = System.currentTimeMillis(),
        timeZone: java.util.TimeZone = java.util.TimeZone.getDefault(),
        firstDayOfWeek: Int = java.util.Calendar.MONDAY,
        customStartEpochMs: Long? = null,
        customEndEpochMs: Long? = null
    ): RealCashflowSummary {
        if (period == CashflowPeriodFilter.ALL_TIME) {
            return computeRealCashflow(transactions)
        }
        val window = computePeriodWindow(
            period = period,
            nowEpochMs = nowEpochMs,
            timeZone = timeZone,
            firstDayOfWeek = firstDayOfWeek,
            customStartEpochMs = customStartEpochMs,
            customEndEpochMs = customEndEpochMs
        )
        val filtered = filterTransactionsByDateRange(
            transactions = transactions,
            startInclusiveEpochMs = window.startInclusiveEpochMs,
            endInclusiveEpochMs = window.endInclusiveEpochMs
        )
        return computeRealCashflow(filtered)
    }

    fun computeRealCashflow(transactions: List<TxCalculationInput>): RealCashflowSummary {
        if (transactions.isEmpty()) {
            return RealCashflowSummary(
                hasTransactions = false,
                totalIncomeMinor = 0L,
                totalExpenseMinor = 0L,
                netCashflowMinor = 0L,
                categorySpendMinor = emptyMap()
            )
        }
        var income = 0L
        var grossExpense = 0L
        var totalRefunds = 0L
        val expenseByCategory = linkedMapOf<String, Long>()
        val refundByCategory = linkedMapOf<String, Long>()
        transactions.forEach { tx ->
            when (tx.kind) {
                "INCOME" -> income = Math.addExact(income, tx.reportingInrMinor)
                "EXPENSE" -> {
                    grossExpense = Math.addExact(grossExpense, tx.reportingInrMinor)
                    expenseByCategory[tx.category] = Math.addExact(expenseByCategory[tx.category] ?: 0L, tx.reportingInrMinor)
                }
                "REFUND" -> {
                    totalRefunds = Math.addExact(totalRefunds, tx.reportingInrMinor)
                    refundByCategory[tx.category] = Math.addExact(refundByCategory[tx.category] ?: 0L, tx.reportingInrMinor)
                }
                // TRANSFER intentionally excluded from income and expense totals
            }
        }
        val netExpense = (grossExpense - totalRefunds).coerceAtLeast(0L)
        val byCategory = linkedMapOf<String, Long>()
        expenseByCategory.forEach { (cat, spent) ->
            val adjusted = (spent - (refundByCategory[cat] ?: 0L)).coerceAtLeast(0L)
            if (adjusted > 0L) byCategory[cat] = adjusted
        }
        return RealCashflowSummary(
            hasTransactions = true,
            totalIncomeMinor = income,
            totalExpenseMinor = netExpense,
            netCashflowMinor = income - netExpense,
            categorySpendMinor = byCategory
        )
    }

    /**
     * Computes the exact atomic account balance delta when creating or reversing a transaction.
     * Returns Pair(fromAccountDelta, toAccountDelta).
     */
    fun computeAccountBalanceDeltas(
        kind: String,
        amountMinor: Long,
        isReversal: Boolean = false
    ): Pair<Long, Long> {
        require(amountMinor > 0L) { "Transaction amount must be positive" }
        val sign = if (isReversal) -1L else 1L
        return when (kind) {
            "INCOME", "REFUND" -> (amountMinor * sign) to 0L
            "EXPENSE" -> (-amountMinor * sign) to 0L
            "TRANSFER" -> (-amountMinor * sign) to (amountMinor * sign)
            else -> 0L to 0L
        }
    }

    fun formatAmountOrNotSetUp(
        hasRecords: Boolean,
        minorUnits: Long,
        currency: String = "INR",
        emptyLabel: String = "Not set up"
    ): String {
        if (!hasRecords) return emptyLabel
        return MoneyAmount(minorUnits = minorUnits, currencyCode = currency).format()
    }

    fun formatSignedMinor(minorUnits: Long, currency: String = "INR"): String {
        val formatted = MoneyAmount(minorUnits = abs(minorUnits), currencyCode = currency).format()
        return when {
            minorUnits > 0L -> "+$formatted"
            minorUnits < 0L -> "-$formatted"
            else -> formatted
        }
    }

    fun formatDateWithPattern(
        epochMs: Long,
        pattern: String = "dd/MM/yyyy",
        timeZoneId: String? = null
    ): String {
        if (epochMs <= 0L) return "Recorded"
        val tz = if (timeZoneId.isNullOrBlank()) java.util.TimeZone.getDefault() else java.util.TimeZone.getTimeZone(timeZoneId)
        val formatter = java.text.SimpleDateFormat(pattern, java.util.Locale.ENGLISH).apply {
            timeZone = tz
        }
        return formatter.format(java.util.Date(epochMs))
    }

    /**
     * Advances a due date timestamp by one period (WEEKLY, MONTHLY, QUARTERLY, YEARLY)
     * in the given timezone so DST transitions and month lengths (e.g., Jan 31 -> Feb 28/29) remain accurate.
     */
    fun computeNextRecurringDueEpochMs(
        currentDueEpochMs: Long,
        frequency: String,
        timeZone: java.util.TimeZone = java.util.TimeZone.getDefault()
    ): Long {
        val cal = java.util.Calendar.getInstance(timeZone).apply {
            timeInMillis = currentDueEpochMs
            when (frequency.uppercase()) {
                "WEEKLY" -> add(java.util.Calendar.WEEK_OF_YEAR, 1)
                "QUARTERLY" -> add(java.util.Calendar.MONTH, 3)
                "YEARLY" -> add(java.util.Calendar.YEAR, 1)
                else -> add(java.util.Calendar.MONTH, 1)
            }
        }
        return cal.timeInMillis
    }
}
