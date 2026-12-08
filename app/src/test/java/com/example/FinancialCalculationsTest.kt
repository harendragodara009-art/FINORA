package com.example

import com.example.core.domain.FinoraDomainEngine
import com.example.core.firebase.FinoraLedgerRepository
import com.example.core.money.MoneyAmount
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Prompt 05 §15: Exhaustive verification of exact BigDecimal / minor-unit financial precision,
 * edge cases, multi-currency FX conversion, zero vs "Not set up", atomic balance deltas &
 * reversals, itemized GST invoices, budgets, savings goals, net worth, exact family splits,
 * Digital Udhar Khata balances/settlements/partial payments, and date-range filtering.
 */
class FinancialCalculationsTest {

    // --- 1. Currency parsing, formatting, FX & enterprise-scale amounts ---

    @Test
    fun `parses valid major decimals and rejects negative or malformed inputs`() {
        assertEquals(0L, FinoraDomainEngine.parseMajorToMinorUnits("0"))
        assertEquals(0L, FinoraDomainEngine.parseMajorToMinorUnits("0.00"))
        assertEquals(125050L, FinoraDomainEngine.parseMajorToMinorUnits("1,250.50"))
        assertEquals(10_000_000_000_00L, FinoraDomainEngine.parseMajorToMinorUnits("10000000000.00"))
        assertEquals(9990L, FinoraDomainEngine.parseMajorToMinorUnits("99.9"))
        assertNull(FinoraDomainEngine.parseMajorToMinorUnits(""))
        assertNull(FinoraDomainEngine.parseMajorToMinorUnits("-100.00"))
        assertNull(FinoraDomainEngine.parseMajorToMinorUnits("12.345"))
        assertNull(FinoraDomainEngine.parseMajorToMinorUnits("abc"))
    }

    @Test
    fun `formats all five supported currencies and uses BigDecimal HALF_UP for FX conversion`() {
        assertEquals("₹1,250.50", MoneyAmount(125050L, "INR").format())
        assertEquals("$100.00", MoneyAmount(10000L, "USD").format())
        assertEquals("€42.25", MoneyAmount(4225L, "EUR").format())
        assertEquals("£9.99", MoneyAmount(999L, "GBP").format())
        assertEquals("AED 500.00", MoneyAmount(50000L, "AED").format())

        // Exact BigDecimal HALF_UP conversion using fixed-point micros without floating-point drift
        // $333.33 * 83.505 (83_505_000 micros) = 2783472.165 -> rounds HALF_UP to 2783472 paise
        val usd = MoneyAmount(33333L, "USD")
        val converted = usd.toReportingInr(83_505_000L)
        assertEquals("INR", converted.currencyCode)
        assertEquals(2783472L, converted.minorUnits)

        // INR passthrough stays untouched
        val inr = MoneyAmount(50000L, "INR")
        assertEquals(50000L, inr.toReportingInr(84_000_000L).minorUnits)

        // Large enterprise amount (₹8.4 Crore = 8_400_000_000 paise)
        val enterpriseUsd = MoneyAmount(100_000_000L, "USD") // $1,000,000.00
        assertEquals(8_400_000_000L, enterpriseUsd.toReportingInr(84_000_000L).minorUnits)
    }

    @Test
    fun `distinguishes blank Not set up state from genuine zero balance`() {
        assertEquals(
            "Not set up",
            FinoraDomainEngine.formatAmountOrNotSetUp(hasRecords = false, minorUnits = 0L, currency = "INR")
        )
        assertEquals(
            "₹0.00",
            FinoraDomainEngine.formatAmountOrNotSetUp(hasRecords = true, minorUnits = 0L, currency = "INR")
        )
        assertEquals("+₹500.00", FinoraDomainEngine.formatSignedMinor(50000L, "INR"))
        assertEquals("-₹500.00", FinoraDomainEngine.formatSignedMinor(-50000L, "INR"))
        assertEquals("₹0.00", FinoraDomainEngine.formatSignedMinor(0L, "INR"))
    }

    // --- 2. Account balance deltas & atomic transaction deletion reversal ---

    @Test
    fun `computes exact forward and reversal account balance deltas for every transaction kind`() {
        // INCOME: +amount on create, -amount on delete reversal
        assertEquals(50000L to 0L, FinoraDomainEngine.computeAccountBalanceDeltas("INCOME", 50000L, false))
        assertEquals(-50000L to 0L, FinoraDomainEngine.computeAccountBalanceDeltas("INCOME", 50000L, true))

        // EXPENSE: -amount on create, +amount on delete reversal
        assertEquals(-12500L to 0L, FinoraDomainEngine.computeAccountBalanceDeltas("EXPENSE", 12500L, false))
        assertEquals(12500L to 0L, FinoraDomainEngine.computeAccountBalanceDeltas("EXPENSE", 12500L, true))

        // REFUND: +amount on create, -amount on delete reversal
        assertEquals(8000L to 0L, FinoraDomainEngine.computeAccountBalanceDeltas("REFUND", 8000L, false))
        assertEquals(-8000L to 0L, FinoraDomainEngine.computeAccountBalanceDeltas("REFUND", 8000L, true))

        // TRANSFER: -from/+to on create, +from/-to on delete reversal (net sum across accounts == 0)
        val (fCreate, tCreate) = FinoraDomainEngine.computeAccountBalanceDeltas("TRANSFER", 25000L, false)
        val (fRev, tRev) = FinoraDomainEngine.computeAccountBalanceDeltas("TRANSFER", 25000L, true)
        assertEquals(-25000L, fCreate)
        assertEquals(25000L, tCreate)
        assertEquals(25000L, fRev)
        assertEquals(-25000L, tRev)
        assertEquals(0L, fCreate + fRev)
        assertEquals(0L, tCreate + tRev)
    }

    @Test(expected = IllegalArgumentException::class)
    fun `rejects non-positive transaction amount in balance delta calculation`() {
        FinoraDomainEngine.computeAccountBalanceDeltas("EXPENSE", 0L, false)
    }

    // --- 3. Real cashflow & date-range filtering ---

    @Test
    fun `real cashflow excludes transfers and applies refunds accurately without going negative`() {
        val txs = listOf(
            FinoraDomainEngine.TxCalculationInput("INCOME", 150000L, "Salary", 1_000L),
            FinoraDomainEngine.TxCalculationInput("EXPENSE", 40000L, "Groceries & Essentials", 2_000L),
            FinoraDomainEngine.TxCalculationInput("EXPENSE", 10000L, "Transport & Fuel", 3_000L),
            FinoraDomainEngine.TxCalculationInput("TRANSFER", 75000L, "Internal Transfer", 4_000L),
            FinoraDomainEngine.TxCalculationInput("REFUND", 5000L, "Groceries & Essentials", 5_000L)
        )
        val summary = FinoraDomainEngine.computeRealCashflow(txs)
        assertTrue(summary.hasTransactions)
        assertEquals(150000L, summary.totalIncomeMinor)
        assertEquals(45000L, summary.totalExpenseMinor) // 40000 + 10000 - 5000
        assertEquals(105000L, summary.netCashflowMinor)
        assertEquals(35000L, summary.categorySpendMinor["Groceries & Essentials"])
        assertEquals(10000L, summary.categorySpendMinor["Transport & Fuel"])
        assertNull(summary.categorySpendMinor["Internal Transfer"])
    }

    @Test
    fun `date-range filter respects inclusive bounds and rejects inverted dates`() {
        val txs = listOf(
            FinoraDomainEngine.TxCalculationInput("EXPENSE", 1000L, "A", 100L),
            FinoraDomainEngine.TxCalculationInput("EXPENSE", 2000L, "B", 200L),
            FinoraDomainEngine.TxCalculationInput("EXPENSE", 3000L, "C", 300L)
        )
        val ranged = FinoraDomainEngine.filterTransactionsByDateRange(txs, 100L, 200L)
        assertEquals(2, ranged.size)
        assertEquals(listOf("A", "B"), ranged.map { it.category })

        val empty = FinoraDomainEngine.filterTransactionsByDateRange(txs, 400L, 500L)
        assertTrue(empty.isEmpty())
    }

    @Test(expected = IllegalArgumentException::class)
    fun `date-range filter throws when end date precedes start date`() {
        FinoraDomainEngine.filterTransactionsByDateRange(emptyList(), 500L, 100L)
    }

    // --- 4. GST & Itemized Business Invoice Math ---

    @Test
    fun `computes exact HALF_UP GST on awkward paise totals and full itemized invoices`() {
        // ₹333.33 @ 18% GST = 5999.94 paise -> rounds HALF_UP to 6000 paise (₹60.00)
        val (gst, total) = FinoraDomainEngine.computeInvoiceTotals(33333L, 18)
        assertEquals(6000L, gst)
        assertEquals(39333L, total)

        // Exact half boundary: 50 paise @ 5% = 2.5 paise -> rounds HALF_UP to 3 paise
        val (halfGst, halfTotal) = FinoraDomainEngine.computeInvoiceTotals(50L, 5)
        assertEquals(3L, halfGst)
        assertEquals(53L, halfTotal)

        // Itemized invoice with discount + GST + partial payment
        val itemized = FinoraDomainEngine.computeItemizedInvoice(
            lineItems = listOf(
                FinoraDomainEngine.InvoiceLineItemInput("Accounting Retainer", 2L, 50000L),
                FinoraDomainEngine.InvoiceLineItemInput("Audit Support", 1L, 25000L)
            ),
            discountMinor = 5000L,
            gstPercent = 18,
            paidMinor = 60000L
        )
        assertEquals(125000L, itemized.subtotalMinor)
        assertEquals(5000L, itemized.discountMinor)
        assertEquals(120000L, itemized.taxableSubtotalMinor)
        assertEquals(21600L, itemized.gstMinor)
        assertEquals(141600L, itemized.grandTotalMinor)
        assertEquals(60000L, itemized.paidMinor)
        assertEquals(81600L, itemized.outstandingMinor)
    }

    @Test(expected = IllegalArgumentException::class)
    fun `rejects invoice discount exceeding subtotal`() {
        FinoraDomainEngine.computeItemizedInvoice(
            lineItems = listOf(FinoraDomainEngine.InvoiceLineItemInput("Item", 1L, 1000L)),
            discountMinor = 1500L
        )
    }

    // --- 5. Budgets, Savings Goals, Net Worth ---

    @Test
    fun `computes budget utilization under, warning, exact, and over-budget states`() {
        val under = FinoraDomainEngine.computeBudgetUtilization(100000L, 40000L)
        assertEquals(40, under.percentUsed)
        assertEquals(60000L, under.remainingMinor)
        assertFalse(under.isWarning)
        assertFalse(under.isOverBudget)

        val warn = FinoraDomainEngine.computeBudgetUtilization(100000L, 85000L)
        assertEquals(85, warn.percentUsed)
        assertTrue(warn.isWarning)
        assertFalse(warn.isOverBudget)

        val over = FinoraDomainEngine.computeBudgetUtilization(100000L, 125000L)
        assertEquals(125, over.percentUsed)
        assertEquals(-25000L, over.remainingMinor)
        assertFalse(over.isWarning)
        assertTrue(over.isOverBudget)
    }

    @Test
    fun `computes savings goal progress including zero, partial, and over-funded completion`() {
        val zero = FinoraDomainEngine.computeSavingsGoalProgress(500000L, 0L)
        assertEquals(0, zero.percentComplete)
        assertEquals(500000L, zero.remainingMinor)
        assertFalse(zero.isCompleted)

        val partial = FinoraDomainEngine.computeSavingsGoalProgress(500000L, 250000L)
        assertEquals(50, partial.percentComplete)
        assertEquals(250000L, partial.remainingMinor)
        assertFalse(partial.isCompleted)

        val overFunded = FinoraDomainEngine.computeSavingsGoalProgress(500000L, 650000L)
        assertEquals(100, overFunded.percentComplete)
        assertEquals(0L, overFunded.remainingMinor)
        assertTrue(overFunded.isCompleted)
    }

    @Test
    fun `computes net worth across assets, negative overdraft cards, debts, and Khata net`() {
        val empty = FinoraDomainEngine.computeNetWorth(emptyList(), emptyList(), emptyList(), emptyList())
        assertFalse(empty.hasAnyRecord)
        assertEquals(0L, empty.netWorthMinor)

        val summary = FinoraDomainEngine.computeNetWorth(
            accountBalancesMinor = listOf(200000L, -30000L), // ₹2000 bank + ₹300 credit card liability
            savingsSavedMinor = listOf(100000L),             // ₹1000 savings
            activeDebtRemainingMinor = listOf(50000L),       // ₹500 loan liability
            khataEntries = listOf(
                FinoraDomainEngine.KhataLedgerEntryInput("k1", "GIVEN", 25000L, 100L) // ₹250 receivable asset
            )
        )
        assertTrue(summary.hasAnyRecord)
        assertEquals(325000L, summary.totalAssetsMinor)      // 2000 + 1000 + 250
        assertEquals(80000L, summary.totalLiabilitiesMinor)  // 300 + 500
        assertEquals(245000L, summary.netWorthMinor)         // 3250 - 800
    }

    // --- 6. Family Splits (Exact Minor-Unit Distribution) ---

    @Test
    fun `equal split distributes remainder paise deterministically with zero rounding loss`() {
        val threeWay = FinoraDomainEngine.computeEqualSplitShares(1000L, 3)
        assertEquals(listOf(334L, 333L, 333L), threeWay)
        assertEquals(1000L, threeWay.sum())

        val sevenWay = FinoraDomainEngine.computeEqualSplitShares(10000L, 7)
        assertEquals(7, sevenWay.size)
        assertEquals(10000L, sevenWay.sum())
        assertEquals(1429L, sevenWay.first())
        assertEquals(1428L, sevenWay.last())

        assertTrue(FinoraDomainEngine.validateCustomSplitShares(1000L, listOf(600L, 400L)).isSuccess)
        assertTrue(FinoraDomainEngine.validateCustomSplitShares(1000L, listOf(600L, 399L)).isFailure)
        assertTrue(FinoraDomainEngine.validateCustomSplitShares(1000L, listOf(-100L, 1100L)).isFailure)
    }

    // --- 7. Digital Udhar Khata & Partial Payments ---

    @Test
    fun `khata aggregate summary and partial payments preserve exact balances and block overpayment`() {
        val entries = listOf(
            FinoraDomainEngine.KhataLedgerEntryInput("e1", "GIVEN", 50000L, 100L),
            FinoraDomainEngine.KhataLedgerEntryInput("e2", "RECEIVED", 15000L, 200L),
            FinoraDomainEngine.KhataLedgerEntryInput("e3", "SETTLEMENT", 10000L, 300L)
        )
        val agg = FinoraDomainEngine.computeKhataAggregateSummary(entries)
        assertEquals(50000L, agg.totalGivenMinor)
        assertEquals(15000L, agg.totalReceivedMinor)
        assertEquals(10000L, agg.totalSettlementsMinor)
        assertEquals(25000L, agg.netBalanceMinor)
        assertEquals(25000L, agg.receivableMinor)
        assertEquals(0L, agg.payableMinor)

        val partial = FinoraDomainEngine.computePartialPayment(25000L, 10000L)
        assertTrue(partial.isSuccess)
        assertEquals(15000L to false, partial.getOrNull())

        val finalPay = FinoraDomainEngine.computePartialPayment(15000L, 15000L)
        assertTrue(finalPay.isSuccess)
        assertEquals(0L to true, finalPay.getOrNull())

        assertTrue(FinoraDomainEngine.computePartialPayment(15000L, 0L).isFailure)
        assertTrue(FinoraDomainEngine.computePartialPayment(15000L, -500L).isFailure)
        assertTrue(FinoraDomainEngine.computePartialPayment(15000L, 15001L).isFailure)
        assertTrue(FinoraDomainEngine.computePartialPayment(0L, 100L).isFailure)
    }

    // --- 8. Deterministic Idempotent Firestore Document IDs ---

    @Test
    fun `stableDocId maps same idempotency key to identical Firestore doc ID for retry deduplication`() {
        val key = "tx_op_1234567890abcdef"
        val id1 = FinoraLedgerRepository.stableDocId("tx", key)
        val id2 = FinoraLedgerRepository.stableDocId("tx", key)
        assertEquals(id1, id2)
        assertEquals("tx_tx_op_1234567890abcdef", id1)

        // Blank/short keys fall back to unique random IDs
        val random1 = FinoraLedgerRepository.stableDocId("tx", null)
        val random2 = FinoraLedgerRepository.stableDocId("tx", "")
        assertTrue(random1.startsWith("tx_"))
        assertTrue(random2.startsWith("tx_"))
        assertTrue(random1 != random2)
    }
}
