package com.example

import com.example.core.money.LedgerEntryKind
import com.example.core.money.MoneyAmount
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MoneyAmountTest {

    @Test
    fun `formats INR using Indian lakh and crore grouping with tabular decimals`() {
        val amount = MoneyAmount.ofMajor(1482540, 50, "INR")
        assertEquals("₹14,82,540.50", amount.format())

        val small = MoneyAmount.ofMajor(950, 5, "INR")
        assertEquals("₹950.05", small.format())

        val negative = MoneyAmount.ofMajor(-125000, 0, "INR")
        assertEquals("-₹1,25,000.00", negative.format())
    }

    @Test
    fun `avoids floating point drift in minor unit arithmetic`() {
        val a = MoneyAmount.ofInrPaise(10L) // ₹0.10
        val b = MoneyAmount.ofInrPaise(20L) // ₹0.20
        val sum = a + b
        assertEquals(30L, sum.minorUnits)
        assertEquals("₹0.30", sum.format())
    }

    @Test
    fun `converts multi-currency amount to INR using locked FX snapshot micros`() {
        val usd = MoneyAmount(
            minorUnits = 2000L, // $20.00
            currencyCode = "USD",
            exchangeRateToInrMicros = 84_250_000L // 1 USD = 84.25 INR
        )
        assertEquals("$20.00", usd.format())
        val inr = usd.toReportingInr()
        assertEquals("INR", inr.currencyCode)
        assertEquals(168500L, inr.minorUnits)
        assertEquals("₹1,685.00", inr.format())
    }

    @Test
    fun `transfers and refunds are never classified as expenses`() {
        assertFalse(LedgerEntryKind.TRANSFER.countsAsExpense)
        assertFalse(LedgerEntryKind.TRANSFER.countsAsIncome)
        assertFalse(LedgerEntryKind.REFUND.countsAsExpense)
        assertTrue(LedgerEntryKind.EXPENSE.countsAsExpense)
        assertTrue(LedgerEntryKind.INCOME.countsAsIncome)
    }
}
