package com.example

import com.example.core.domain.FinoraDomainEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FinoraDomainEngineTest {

    @Test
    fun `phone normalization strips formatting and validates real ranges`() {
        val normalized = FinoraDomainEngine.normalizePhoneNumber("  +91 (987) 654-3210 ")
        assertEquals("+919876543210", normalized)
        assertTrue(FinoraDomainEngine.isValidPhoneNumber(normalized))

        assertEquals("9876543210", FinoraDomainEngine.normalizePhoneNumber("98765-43210"))
        assertFalse(FinoraDomainEngine.isValidPhoneNumber("12345"))
        assertFalse(FinoraDomainEngine.isValidPhoneNumber(""))
    }

    @Test
    fun `parseMajorToMinorUnits avoids floating point errors and rejects invalid strings`() {
        assertEquals(125050L, FinoraDomainEngine.parseMajorToMinorUnits("1,250.50"))
        assertEquals(50000L, FinoraDomainEngine.parseMajorToMinorUnits("500"))
        assertEquals(1010L, FinoraDomainEngine.parseMajorToMinorUnits("10.1"))
        assertEquals(0L, FinoraDomainEngine.parseMajorToMinorUnits("0"))
        assertNull(FinoraDomainEngine.parseMajorToMinorUnits("-100"))
        assertNull(FinoraDomainEngine.parseMajorToMinorUnits("12.345"))
        assertNull(FinoraDomainEngine.parseMajorToMinorUnits("abc"))
        assertNull(FinoraDomainEngine.parseMajorToMinorUnits(""))
    }

    @Test
    fun `computeInvoiceTotals calculates GST and gross total accurately in minor units`() {
        val (gst, total) = FinoraDomainEngine.computeInvoiceTotals(subtotalMinor = 1000000L, gstPercent = 18)
        assertEquals(180000L, gst)
        assertEquals(1180000L, total)

        val (zeroGst, zeroTotal) = FinoraDomainEngine.computeInvoiceTotals(subtotalMinor = 50000L, gstPercent = 0)
        assertEquals(0L, zeroGst)
        assertEquals(50000L, zeroTotal)
    }

    @Test
    fun `computeKhataRunningBalances tracks receivable and payable balances chronologically`() {
        val entries = listOf(
            FinoraDomainEngine.KhataLedgerEntryInput("k2", "RECEIVED", 40000L, 2000L),
            FinoraDomainEngine.KhataLedgerEntryInput("k1", "GIVEN", 150000L, 1000L),
            FinoraDomainEngine.KhataLedgerEntryInput("k3", "SETTLEMENT", 110000L, 3000L)
        )
        val running = FinoraDomainEngine.computeKhataRunningBalances(entries)
        assertEquals(150000L, running["k1"])
        assertEquals(110000L, running["k2"])
        assertEquals(0L, running["k3"])
        assertEquals(0L, FinoraDomainEngine.computeKhataNetBalance(entries))
    }

    @Test
    fun `computeRealCashflow excludes TRANSFER and offsets REFUND against expense`() {
        val empty = FinoraDomainEngine.computeRealCashflow(emptyList())
        assertFalse(empty.hasTransactions)
        assertEquals(0L, empty.totalIncomeMinor)
        assertEquals(0L, empty.totalExpenseMinor)
        assertTrue(empty.categorySpendMinor.isEmpty())

        val summary = FinoraDomainEngine.computeRealCashflow(
            listOf(
                FinoraDomainEngine.TxCalculationInput("INCOME", 5000000L, "Salary"),
                FinoraDomainEngine.TxCalculationInput("EXPENSE", 1200000L, "Housing & Rent"),
                FinoraDomainEngine.TxCalculationInput("EXPENSE", 300000L, "Shopping"),
                FinoraDomainEngine.TxCalculationInput("REFUND", 100000L, "Shopping"),
                FinoraDomainEngine.TxCalculationInput("TRANSFER", 2000000L, "Internal Transfer")
            )
        )
        assertTrue(summary.hasTransactions)
        assertEquals(5000000L, summary.totalIncomeMinor)
        assertEquals(1400000L, summary.totalExpenseMinor)
        assertEquals(3600000L, summary.netCashflowMinor)
        assertEquals(1200000L, summary.categorySpendMinor["Housing & Rent"])
        assertEquals(200000L, summary.categorySpendMinor["Shopping"])
        assertFalse(summary.categorySpendMinor.containsKey("Internal Transfer"))
    }

    @Test
    fun `formatAmountOrNotSetUp distinguishes unconfigured account from genuine zero balance`() {
        assertEquals(
            "Not set up",
            FinoraDomainEngine.formatAmountOrNotSetUp(hasRecords = false, minorUnits = 0L, currency = "INR")
        )
        val realZero = FinoraDomainEngine.formatAmountOrNotSetUp(hasRecords = true, minorUnits = 0L, currency = "INR")
        assertTrue(realZero.contains("0.00"))
        assertFalse(realZero == "Not set up")
    }
}
