package com.example.core.export

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import com.example.core.money.MoneyAmount
import java.io.ByteArrayOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

enum class PdfReportType(val label: String, val subtitle: String) {
    PERSONAL("Personal Finance", "Income, expenses, categories, accounts, savings & recurring payments"),
    FAMILY("Family Finance", "Shared cash flow, budgets, savings goals, member splits & obligations"),
    BUSINESS("Business Finance", "Sales, purchases, paid/pending invoices, receivables, payables & tax bookkeeping"),
    KHATA("Digital Khata", "Customer ledger, money given, money received & net outstanding balance")
}

data class PdfReportConfig(
    val reportType: PdfReportType = PdfReportType.PERSONAL,
    val dateRangePreset: ExportDateRangePreset = ExportDateRangePreset.THIS_MONTH,
    val currency: String = "INR",
    val selectedKhataContactId: String? = null,
    val includeSummary: Boolean = true,
    val includeBreakdownAndCharts: Boolean = true,
    val includeSecondarySections: Boolean = true,
    val includeTransactionDetails: Boolean = true
)

data class GeneratedPdfReport(
    val fileName: String,
    val pdfBytes: ByteArray,
    val pageCount: Int,
    val currency: String,
    val totalRecordsIncluded: Int,
    val hasGrowthComparison: Boolean = false
)

/**
 * Production-grade multi-page vector PDF generator built directly on Android's [PdfDocument].
 * - Renders real selectable vector text via [Canvas] & [StaticLayout] (NOT dashboard screenshots!).
 * - Supports Unicode, Hindi Devanagari, Arabic RTL, long customer/category names, and large numeric values.
 * - Never silently mixes multiple currencies — strictly filters financial sums to [PdfReportConfig.currency].
 * - Draws vector charts (Income vs Expense bars & Category spending distribution).
 * - Adds branded FINORA header, structured tables, automatic pagination, and "Page X of Y" footers.
 * - Clearly marks Business tax summaries as Bookkeeping Estimates Only (NOT official statutory filing).
 */
object FinoraPdfReportGenerator {
    private const val PAGE_WIDTH = 595   // A4 portrait at 72 DPI
    private const val PAGE_HEIGHT = 842
    private const val MARGIN_H = 36f
    private const val CONTENT_WIDTH = PAGE_WIDTH - (MARGIN_H * 2)
    private const val FOOTER_Y = PAGE_HEIGHT - 28f
    private const val SAFE_BOTTOM_Y = PAGE_HEIGHT - 54f

    private val colorEmerald = Color.rgb(11, 107, 79)
    private val colorEmeraldSoft = Color.rgb(233, 244, 240)
    private val colorGold = Color.rgb(184, 134, 11)
    private val colorInk = Color.rgb(22, 28, 36)
    private val colorMuted = Color.rgb(94, 107, 122)
    private val colorBorder = Color.rgb(216, 224, 232)
    private val colorPositive = Color.rgb(16, 132, 92)
    private val colorNegative = Color.rgb(186, 45, 56)
    private val colorSurface = Color.rgb(248, 250, 252)

    private fun fmtMoney(minor: Long, currency: String): String = MoneyAmount(minor, currency).format()

    private fun fmtDate(epochMs: Long): String {
        if (epochMs <= 0L) return "—"
        return SimpleDateFormat("dd MMM yyyy", Locale.US).format(Date(epochMs))
    }

    fun availableCurrencies(snapshot: WorkspaceExportSnapshot): List<String> {
        val codes = linkedSetOf<String>()
        snapshot.workspace?.currency?.takeIf { it.length == 3 }?.let { codes.add(it.uppercase(Locale.US)) }
        snapshot.accounts.forEach { if (it.currency.length == 3) codes.add(it.currency.uppercase(Locale.US)) }
        snapshot.transactions.forEach { if (it.currency.length == 3) codes.add(it.currency.uppercase(Locale.US)) }
        snapshot.khataEntries.forEach { if (it.currency.length == 3) codes.add(it.currency.uppercase(Locale.US)) }
        snapshot.invoices.forEach { if (it.currency.length == 3) codes.add(it.currency.uppercase(Locale.US)) }
        if (codes.isEmpty()) codes.add("INR")
        return codes.toList()
    }

    fun generate(
        rawSnapshot: WorkspaceExportSnapshot,
        config: PdfReportConfig,
        nowEpochMs: Long = System.currentTimeMillis()
    ): GeneratedPdfReport {
        val (startMs, endMs) = config.dateRangePreset.resolveBoundsEpochMs(nowEpochMs)
        val filtered = rawSnapshot.filteredByDateRange(startMs, endMs)
        val currency = config.currency.trim().uppercase(Locale.US).ifBlank {
            filtered.workspace?.currency ?: "INR"
        }

        // First render blocks into a lightweight layout plan so we know exact total pages for "Page X of Y"
        val blocks = buildReportBlocks(filtered, config, currency, startMs, endMs, nowEpochMs)
        val totalPages = measureTotalPages(blocks)

        val workspaceName = filtered.workspace?.name ?: "FINORA Workspace"
        val reportTitle = "${config.reportType.label} Report"
        val dateRangeLabel = if (config.dateRangePreset == ExportDateRangePreset.ALL_TIME) {
            "All Available Dates"
        } else {
            "${fmtDate(startMs)} – ${fmtDate(endMs)}"
        }
        val generatedDateLabel = fmtDate(nowEpochMs)

        val (pdfBytes, renderedPageCount) = try {
            val document = PdfDocument()
            val state = PdfRenderContext(
                document = document,
                workspaceName = workspaceName,
                reportTitle = reportTitle,
                dateRangeLabel = dateRangeLabel,
                generatedDateLabel = generatedDateLabel,
                currency = currency,
                totalPages = totalPages
            )

            state.startNextPage(isFirstPage = true)
            blocks.forEach { block ->
                state.renderBlock(block)
            }
            state.finishCurrentPage()

            val out = ByteArrayOutputStream()
            try {
                document.writeTo(out)
            } finally {
                document.close()
            }
            val bytes = out.toByteArray()
            if (bytes.size >= 5 && String(bytes, 0, 5, Charsets.ISO_8859_1).startsWith("%PDF-")) {
                bytes to state.pageNumber
            } else {
                renderPortablePdf14(
                    blocks = blocks,
                    workspaceName = workspaceName,
                    reportTitle = reportTitle,
                    dateRangeLabel = dateRangeLabel,
                    generatedDateLabel = generatedDateLabel,
                    currency = currency
                )
            }
        } catch (_: Throwable) {
            renderPortablePdf14(
                blocks = blocks,
                workspaceName = workspaceName,
                reportTitle = reportTitle,
                dateRangeLabel = dateRangeLabel,
                generatedDateLabel = generatedDateLabel,
                currency = currency
            )
        }

        val slug = config.reportType.name.lowercase(Locale.US)
        val dateStamp = SimpleDateFormat("yyyyMMdd", Locale.US).format(Date(nowEpochMs))
        val fileName = "finora_${slug}_report_${currency.lowercase(Locale.US)}_$dateStamp.pdf"

        val includedCount = when (config.reportType) {
            PdfReportType.KHATA -> filtered.khataEntries.count {
                it.currency.equals(currency, true) &&
                    (config.selectedKhataContactId == null || it.contactId == config.selectedKhataContactId)
            }
            PdfReportType.BUSINESS -> filtered.transactions.count { it.currency.equals(currency, true) } +
                filtered.invoices.count { it.currency.equals(currency, true) }
            else -> filtered.transactions.count { it.currency.equals(currency, true) }
        }

        val txsInCurrency = filtered.transactions.filter { it.currency.equals(currency, true) }
        val distinctMonthsCount = txsInCurrency
            .filter { it.dateEpochMs > 0L && (it.kind == "INCOME" || it.kind == "EXPENSE") }
            .map { monthBucketKey(it.dateEpochMs) }
            .distinct()
            .size

        return GeneratedPdfReport(
            fileName = fileName,
            pdfBytes = pdfBytes,
            pageCount = renderedPageCount,
            currency = currency,
            totalRecordsIncluded = includedCount,
            hasGrowthComparison = config.reportType != PdfReportType.KHATA && distinctMonthsCount >= 2
        )
    }

    private fun monthBucketKey(epochMs: Long): String =
        SimpleDateFormat("yyyy-MM", Locale.US).format(Date(epochMs))

    private fun monthDisplayLabel(epochMs: Long): String =
        SimpleDateFormat("MMM yyyy", Locale.US).format(Date(epochMs))

    private fun appendGrowthComparisonBlocks(
        blocks: MutableList<ReportBlock>,
        txs: List<com.example.core.firebase.TransactionDoc>,
        currency: String
    ) {
        val grouped = txs
            .filter { it.dateEpochMs > 0L && (it.kind == "INCOME" || it.kind == "EXPENSE") }
            .groupBy { monthBucketKey(it.dateEpochMs) }
            .toSortedMap()
        if (grouped.size < 2) return

        val keys = grouped.keys.toList()
        val prevKey = keys[keys.lastIndex - 1]
        val currKey = keys.last()
        val prevList = grouped[prevKey].orEmpty()
        val currList = grouped[currKey].orEmpty()

        val prevIncome = prevList.filter { it.kind == "INCOME" }.sumOf { it.amountMinor }
        val currIncome = currList.filter { it.kind == "INCOME" }.sumOf { it.amountMinor }
        val prevExpense = prevList.filter { it.kind == "EXPENSE" }.sumOf { it.amountMinor }
        val currExpense = currList.filter { it.kind == "EXPENSE" }.sumOf { it.amountMinor }
        val prevNet = prevIncome - prevExpense
        val currNet = currIncome - currExpense
        val netDelta = currNet - prevNet

        val prevLabel = prevList.firstOrNull()?.let { monthDisplayLabel(it.dateEpochMs) } ?: prevKey
        val currLabel = currList.firstOrNull()?.let { monthDisplayLabel(it.dateEpochMs) } ?: currKey

        fun deltaSummary(previous: Long, current: Long): String {
            val diff = current - previous
            val sign = if (diff > 0L) "+" else if (diff < 0L) "-" else ""
            val absFmt = fmtMoney(kotlin.math.abs(diff), currency)
            return if (previous > 0L) {
                val pct = ((diff * 100L) / previous)
                "$sign$absFmt (${if (pct > 0) "+" else ""}$pct%)"
            } else {
                "$sign$absFmt"
            }
        }

        blocks += ReportBlock.SectionHeading(
            title = "Financial Growth & Period Comparison",
            subtitle = "Real monthly change from $prevLabel to $currLabel ($currency)"
        )
        blocks += ReportBlock.KpiRow(
            listOf(
                Triple("Income Change", deltaSummary(prevIncome, currIncome), if (currIncome >= prevIncome) colorPositive else colorNegative),
                Triple("Expense Change", deltaSummary(prevExpense, currExpense), if (currExpense <= prevExpense) colorPositive else colorNegative),
                Triple("Net Growth", deltaSummary(prevNet, currNet), if (netDelta >= 0L) colorPositive else colorNegative)
            )
        )
        blocks += ReportBlock.TableHeader(
            listOf("Month" to 0.25f, "Income" to 0.25f, "Expenses" to 0.25f, "Net Flow" to 0.25f)
        )
        grouped.entries.toList().takeLast(6).forEachIndexed { idx, (_, list) ->
            val mIncome = list.filter { it.kind == "INCOME" }.sumOf { it.amountMinor }
            val mExpense = list.filter { it.kind == "EXPENSE" }.sumOf { it.amountMinor }
            val mNet = mIncome - mExpense
            val label = list.firstOrNull()?.let { monthDisplayLabel(it.dateEpochMs) } ?: "—"
            blocks += ReportBlock.TableRow(
                cells = listOf(
                    label to 0.25f,
                    fmtMoney(mIncome, currency) to 0.25f,
                    fmtMoney(mExpense, currency) to 0.25f,
                    fmtMoney(mNet, currency) to 0.25f
                ),
                shaded = idx % 2 == 1,
                accentLastCellColor = if (mNet >= 0L) colorPositive else colorNegative
            )
        }
    }

    private sealed interface ReportBlock {
        data class SectionHeading(val title: String, val subtitle: String? = null) : ReportBlock
        data class NoticeBox(val title: String, val body: String, val isWarning: Boolean = false) : ReportBlock
        data class KpiRow(val items: List<Triple<String, String, Int>>) : ReportBlock
        data class BarChart(val title: String, val bars: List<Triple<String, Long, Int>>, val currency: String) : ReportBlock
        data class TableHeader(val columns: List<Pair<String, Float>>) : ReportBlock
        data class TableRow(val cells: List<Pair<String, Float>>, val shaded: Boolean = false, val accentLastCellColor: Int? = null) : ReportBlock
        data class Paragraph(val text: String, val muted: Boolean = false) : ReportBlock
    }

    private fun buildReportBlocks(
        snapshot: WorkspaceExportSnapshot,
        config: PdfReportConfig,
        currency: String,
        startMs: Long,
        endMs: Long,
        nowEpochMs: Long
    ): List<ReportBlock> {
        val blocks = mutableListOf<ReportBlock>()
        val txsInCurrency = snapshot.transactions
            .filter { it.currency.equals(currency, ignoreCase = true) }
            .sortedByDescending { it.dateEpochMs }
        val otherCurrenciesCount = snapshot.transactions.count { !it.currency.equals(currency, ignoreCase = true) }

        blocks += ReportBlock.NoticeBox(
            title = "Report Scope & Currency Isolation",
            body = buildString {
                append(snapshot.permissionScopeNotice())
                if (otherCurrenciesCount > 0) {
                    append(" Note: $otherCurrenciesCount transaction(s) in other currencies are excluded from $currency totals so mixed currencies are never silently combined.")
                }
            }
        )

        when (config.reportType) {
            PdfReportType.PERSONAL -> appendPersonalBlocks(blocks, snapshot, txsInCurrency, config, currency)
            PdfReportType.FAMILY -> appendFamilyBlocks(blocks, snapshot, txsInCurrency, config, currency)
            PdfReportType.BUSINESS -> appendBusinessBlocks(blocks, snapshot, txsInCurrency, config, currency)
            PdfReportType.KHATA -> appendKhataBlocks(blocks, snapshot, config, currency)
        }

        if (blocks.size == 1) {
            blocks += ReportBlock.Paragraph(
                text = "No matching $currency records were found for the selected period (${fmtDate(startMs)} – ${fmtDate(endMs)}). Generated on ${fmtDate(nowEpochMs)}.",
                muted = true
            )
        }
        return blocks
    }

    private fun appendPersonalBlocks(
        blocks: MutableList<ReportBlock>,
        snapshot: WorkspaceExportSnapshot,
        txs: List<com.example.core.firebase.TransactionDoc>,
        config: PdfReportConfig,
        currency: String
    ) {
        val income = txs.filter { it.kind == "INCOME" }.sumOf { it.amountMinor }
        val expense = txs.filter { it.kind == "EXPENSE" }.sumOf { it.amountMinor }
        val refunds = txs.filter { it.kind == "REFUND" }.sumOf { it.amountMinor }
        val netExpense = (expense - refunds).coerceAtLeast(0L)
        val netFlow = income - netExpense
        val accountsInCurrency = snapshot.accounts.filter { it.currency.equals(currency, true) }
        val totalBalance = accountsInCurrency.sumOf { it.balanceMinor }

        if (config.includeSummary) {
            blocks += ReportBlock.SectionHeading("Cash Flow & Net Position", "Real transactions in $currency (transfers excluded from income/expense)")
            blocks += ReportBlock.KpiRow(
                listOf(
                    Triple("Total Income", fmtMoney(income, currency), colorPositive),
                    Triple("Net Expenses", fmtMoney(netExpense, currency), colorNegative),
                    Triple("Net Cash Flow", fmtMoney(netFlow, currency), if (netFlow >= 0L) colorPositive else colorNegative)
                )
            )
            blocks += ReportBlock.KpiRow(
                listOf(
                    Triple("Accounts Balance", fmtMoney(totalBalance, currency), colorEmerald),
                    Triple("Transactions", "${txs.size}", colorInk),
                    Triple("Active Accounts", "${accountsInCurrency.size}", colorInk)
                )
            )
        }

        if (config.includeBreakdownAndCharts) {
            val categoryTotals = txs.filter { it.kind == "EXPENSE" }
                .groupBy { it.category.ifBlank { "General" } }
                .mapValues { (_, list) -> list.sumOf { it.amountMinor } }
                .entries
                .sortedByDescending { it.value }
                .take(8)

            blocks += ReportBlock.SectionHeading("Cash Flow & Category Breakdown")
            blocks += ReportBlock.BarChart(
                title = "Income vs Net Expenses ($currency)",
                bars = listOf(
                    Triple("Income", income, colorPositive),
                    Triple("Expenses", netExpense, colorNegative)
                ),
                currency = currency
            )
            if (categoryTotals.isNotEmpty()) {
                blocks += ReportBlock.BarChart(
                    title = "Top Spending Categories",
                    bars = categoryTotals.map { (cat, amt) -> Triple(cat, amt, colorEmerald) },
                    currency = currency
                )
            } else {
                blocks += ReportBlock.Paragraph("No expense transactions recorded in $currency for this period.", muted = true)
            }
            appendGrowthComparisonBlocks(blocks, txs, currency)
        }

        if (config.includeSecondarySections) {
            if (accountsInCurrency.isNotEmpty()) {
                blocks += ReportBlock.SectionHeading("Accounts Summary")
                blocks += ReportBlock.TableHeader(listOf("Account Name" to 0.45f, "Type" to 0.25f, "Balance" to 0.30f))
                accountsInCurrency.forEachIndexed { idx, acc ->
                    blocks += ReportBlock.TableRow(
                        cells = listOf(acc.name to 0.45f, acc.accountType to 0.25f, fmtMoney(acc.balanceMinor, currency) to 0.30f),
                        shaded = idx % 2 == 1
                    )
                }
            }

            val goals = snapshot.savingsGoals.filter { it.currency.equals(currency, true) }
            if (goals.isNotEmpty()) {
                blocks += ReportBlock.SectionHeading("Savings Goals Progress")
                blocks += ReportBlock.TableHeader(listOf("Goal" to 0.40f, "Saved" to 0.22f, "Target" to 0.22f, "Progress" to 0.16f))
                goals.forEachIndexed { idx, g ->
                    val pct = if (g.targetMinor > 0L) ((g.savedMinor * 100L) / g.targetMinor).coerceIn(0L, 100L) else 0L
                    blocks += ReportBlock.TableRow(
                        cells = listOf(
                            g.name to 0.40f,
                            fmtMoney(g.savedMinor, currency) to 0.22f,
                            fmtMoney(g.targetMinor, currency) to 0.22f,
                            "$pct%" to 0.16f
                        ),
                        shaded = idx % 2 == 1
                    )
                }
            }

            val recurring = snapshot.recurringPayments.filter { it.currency.equals(currency, true) && it.active }
            if (recurring.isNotEmpty()) {
                blocks += ReportBlock.SectionHeading("Recurring Payments")
                blocks += ReportBlock.TableHeader(listOf("Payment" to 0.40f, "Frequency" to 0.20f, "Next Due" to 0.20f, "Amount" to 0.20f))
                recurring.forEachIndexed { idx, r ->
                    blocks += ReportBlock.TableRow(
                        cells = listOf(
                            r.name to 0.40f,
                            r.frequency to 0.20f,
                            fmtDate(r.nextDueEpochMs) to 0.20f,
                            fmtMoney(r.amountMinor, currency) to 0.20f
                        ),
                        shaded = idx % 2 == 1
                    )
                }
            }
        }

        if (config.includeTransactionDetails) {
            appendTransactionTable(blocks, txs, currency)
        }
    }

    private fun appendFamilyBlocks(
        blocks: MutableList<ReportBlock>,
        snapshot: WorkspaceExportSnapshot,
        txs: List<com.example.core.firebase.TransactionDoc>,
        config: PdfReportConfig,
        currency: String
    ) {
        val income = txs.filter { it.kind == "INCOME" }.sumOf { it.amountMinor }
        val expense = txs.filter { it.kind == "EXPENSE" }.sumOf { it.amountMinor }
        val splits = snapshot.familySplits.filter { it.currency.equals(currency, true) }
        val goals = snapshot.savingsGoals.filter { it.currency.equals(currency, true) }
        val budgets = snapshot.budgets.filter { it.currency.equals(currency, true) }

        if (config.includeSummary) {
            blocks += ReportBlock.SectionHeading("Family Shared Cash Flow", "Authorized records for role: ${snapshot.activeWorkspaceRole}")
            blocks += ReportBlock.KpiRow(
                listOf(
                    Triple("Shared Income", fmtMoney(income, currency), colorPositive),
                    Triple("Shared Expenses", fmtMoney(expense, currency), colorNegative),
                    Triple("Shared Net", fmtMoney(income - expense, currency), if (income >= expense) colorPositive else colorNegative)
                )
            )
        }

        if (config.includeBreakdownAndCharts) {
            if (budgets.isNotEmpty()) {
                blocks += ReportBlock.SectionHeading("Shared Budgets")
                blocks += ReportBlock.TableHeader(listOf("Category" to 0.35f, "Spent" to 0.22f, "Budget Limit" to 0.23f, "Usage" to 0.20f))
                budgets.forEachIndexed { idx, b ->
                    val spent = txs.filter { it.kind == "EXPENSE" && it.category.equals(b.category, true) }.sumOf { it.amountMinor }
                    val pct = if (b.limitMinor > 0L) ((spent * 100L) / b.limitMinor).coerceAtMost(999L) else 0L
                    blocks += ReportBlock.TableRow(
                        cells = listOf(
                            b.category to 0.35f,
                            fmtMoney(spent, currency) to 0.22f,
                            fmtMoney(b.limitMinor, currency) to 0.23f,
                            "$pct%" to 0.20f
                        ),
                        shaded = idx % 2 == 1,
                        accentLastCellColor = if (spent > b.limitMinor) colorNegative else colorPositive
                    )
                }
            }
            appendGrowthComparisonBlocks(blocks, txs, currency)
        }

        if (config.includeSecondarySections) {
            if (splits.isNotEmpty()) {
                blocks += ReportBlock.SectionHeading("Member Contributions & Shared Splits")
                blocks += ReportBlock.TableHeader(listOf("Expense" to 0.34f, "Paid By" to 0.26f, "Status" to 0.16f, "Total" to 0.24f))
                splits.forEachIndexed { idx, s ->
                    blocks += ReportBlock.TableRow(
                        cells = listOf(
                            s.title to 0.34f,
                            s.paidByName to 0.26f,
                            (if (s.settled) "Settled" else "Open") to 0.16f,
                            fmtMoney(s.totalMinor, currency) to 0.24f
                        ),
                        shaded = idx % 2 == 1
                    )
                }
            }
            if (goals.isNotEmpty()) {
                blocks += ReportBlock.SectionHeading("Shared Savings Goals")
                blocks += ReportBlock.TableHeader(listOf("Goal" to 0.44f, "Saved" to 0.28f, "Target" to 0.28f))
                goals.forEachIndexed { idx, g ->
                    blocks += ReportBlock.TableRow(
                        cells = listOf(g.name to 0.44f, fmtMoney(g.savedMinor, currency) to 0.28f, fmtMoney(g.targetMinor, currency) to 0.28f),
                        shaded = idx % 2 == 1
                    )
                }
            }
            val bills = snapshot.debts.filter { it.currency.equals(currency, true) && it.status == "ACTIVE" }
            if (bills.isNotEmpty()) {
                blocks += ReportBlock.SectionHeading("Upcoming Shared Obligations")
                blocks += ReportBlock.TableHeader(listOf("Obligation" to 0.45f, "Due Date" to 0.25f, "Remaining" to 0.30f))
                bills.forEachIndexed { idx, d ->
                    blocks += ReportBlock.TableRow(
                        cells = listOf(d.title to 0.45f, d.dueDateLabel.orEmpty().ifBlank { "—" } to 0.25f, fmtMoney(d.remainingMinor, currency) to 0.30f),
                        shaded = idx % 2 == 1
                    )
                }
            }
        }

        if (config.includeTransactionDetails) {
            appendTransactionTable(blocks, txs, currency)
        }
    }

    private fun appendBusinessBlocks(
        blocks: MutableList<ReportBlock>,
        snapshot: WorkspaceExportSnapshot,
        txs: List<com.example.core.firebase.TransactionDoc>,
        config: PdfReportConfig,
        currency: String
    ) {
        val sales = txs.filter { it.kind == "INCOME" }.sumOf { it.amountMinor }
        val expenses = txs.filter { it.kind == "EXPENSE" }.sumOf { it.amountMinor }
        val invoices = snapshot.invoices.filter { it.currency.equals(currency, true) }
        val paidInvoices = invoices.filter { it.status == "PAID" }.sumOf { it.totalMinor }
        val pendingInvoices = invoices.filter { it.status != "PAID" }.sumOf { it.totalMinor }
        val totalTaxRecorded = invoices.sumOf { it.gstMinor } + txs.sumOf { it.taxMinor ?: 0L }
        val receivables = snapshot.debts.filter { it.currency.equals(currency, true) && it.recordType == "RECEIVABLE" && it.status == "ACTIVE" }.sumOf { it.remainingMinor }
        val payables = snapshot.debts.filter { it.currency.equals(currency, true) && it.recordType == "PAYABLE" && it.status == "ACTIVE" }.sumOf { it.remainingMinor }

        if (config.includeSummary) {
            blocks += ReportBlock.SectionHeading("Business Cash Flow & Operating Summary")
            blocks += ReportBlock.KpiRow(
                listOf(
                    Triple("Sales / Inflow", fmtMoney(sales, currency), colorPositive),
                    Triple("Operating Expenses", fmtMoney(expenses, currency), colorNegative),
                    Triple("Net Cash Flow", fmtMoney(sales - expenses, currency), if (sales >= expenses) colorPositive else colorNegative)
                )
            )
            blocks += ReportBlock.KpiRow(
                listOf(
                    Triple("Paid Invoices", fmtMoney(paidInvoices, currency), colorPositive),
                    Triple("Pending Invoices", fmtMoney(pendingInvoices, currency), colorGold),
                    Triple("Receivables / Payables", "${fmtMoney(receivables, currency)} / ${fmtMoney(payables, currency)}", colorInk)
                )
            )
        }

        if (config.includeBreakdownAndCharts) {
            blocks += ReportBlock.BarChart(
                title = "Business Inflow vs Operating Expenses ($currency)",
                bars = listOf(
                    Triple("Sales / Inflow", sales, colorPositive),
                    Triple("Operating Expenses", expenses, colorNegative),
                    Triple("Pending Invoices", pendingInvoices, colorGold)
                ),
                currency = currency
            )
            appendGrowthComparisonBlocks(blocks, txs, currency)
        }

        if (config.includeSecondarySections) {
            blocks += ReportBlock.SectionHeading("Bookkeeping Tax Summary", "Internal bookkeeping register only")
            blocks += ReportBlock.NoticeBox(
                title = "Bookkeeping Estimate Only — Not an Official Statutory Tax Filing",
                body = "Recorded GST/VAT/Sales tax across ${invoices.size} invoice(s) and business entries totals ${fmtMoney(totalTaxRecorded, currency)}. This summary is strictly for internal bookkeeping and must be reviewed with a qualified accountant before statutory filing.",
                isWarning = true
            )

            if (invoices.isNotEmpty()) {
                blocks += ReportBlock.SectionHeading("Invoices Register")
                blocks += ReportBlock.TableHeader(listOf("Invoice #" to 0.20f, "Customer" to 0.34f, "Status" to 0.18f, "Total" to 0.28f))
                invoices.forEachIndexed { idx, inv ->
                    blocks += ReportBlock.TableRow(
                        cells = listOf(
                            inv.invoiceNumber to 0.20f,
                            inv.customerName to 0.34f,
                            inv.status to 0.18f,
                            fmtMoney(inv.totalMinor, currency) to 0.28f
                        ),
                        shaded = idx % 2 == 1
                    )
                }
            }
        }

        if (config.includeTransactionDetails) {
            appendTransactionTable(blocks, txs, currency)
        }
    }

    private fun appendKhataBlocks(
        blocks: MutableList<ReportBlock>,
        snapshot: WorkspaceExportSnapshot,
        config: PdfReportConfig,
        currency: String
    ) {
        val contactsById = snapshot.contacts.associateBy { it.id }
        val entries = snapshot.khataEntries
            .filter { it.currency.equals(currency, true) }
            .filter { config.selectedKhataContactId == null || it.contactId == config.selectedKhataContactId }
            .sortedByDescending { it.dateEpochMs }

        val givenTotal = entries.filter { it.direction == "GIVEN" }.sumOf { it.amountMinor }
        val receivedTotal = entries.filter { it.direction == "RECEIVED" || it.direction == "SETTLEMENT" }.sumOf { it.amountMinor }
        val netOutstanding = givenTotal - receivedTotal
        val selectedContact = config.selectedKhataContactId?.let { contactsById[it] }

        if (config.includeSummary) {
            val subtitle = if (selectedContact != null) {
                "Customer: ${selectedContact.fullName} (${selectedContact.phoneNumber})"
            } else {
                "All Khata Customers (${snapshot.contacts.size} registered)"
            }
            blocks += ReportBlock.SectionHeading("Digital Khata Ledger Summary", subtitle)
            blocks += ReportBlock.KpiRow(
                listOf(
                    Triple("I Gave Them", fmtMoney(givenTotal, currency), colorNegative),
                    Triple("They Gave Me", fmtMoney(receivedTotal, currency), colorPositive),
                    Triple(
                        if (netOutstanding >= 0L) "Net Receivable" else "Net Payable",
                        fmtMoney(kotlin.math.abs(netOutstanding), currency),
                        if (netOutstanding >= 0L) colorPositive else colorNegative
                    )
                )
            )
        }

        if (config.includeBreakdownAndCharts) {
            blocks += ReportBlock.BarChart(
                title = "Khata Credit Given vs Received ($currency)",
                bars = listOf(
                    Triple("I Gave Them", givenTotal, colorNegative),
                    Triple("They Gave Me", receivedTotal, colorPositive)
                ),
                currency = currency
            )
        }

        if (config.includeTransactionDetails) {
            blocks += ReportBlock.SectionHeading("Khata Transaction History (${entries.size})")
            if (entries.isEmpty()) {
                blocks += ReportBlock.Paragraph("No Khata entries found in $currency for the selected criteria.", muted = true)
            } else {
                blocks += ReportBlock.TableHeader(listOf("Date" to 0.18f, "Customer" to 0.30f, "Direction" to 0.24f, "Amount" to 0.28f))
                entries.forEachIndexed { idx, e ->
                    val name = contactsById[e.contactId]?.fullName ?: e.contactId
                    val dirLabel = when (e.direction) {
                        "GIVEN" -> "I Gave Them"
                        "RECEIVED" -> "They Gave Me"
                        else -> "Settlement"
                    }
                    blocks += ReportBlock.TableRow(
                        cells = listOf(
                            fmtDate(e.dateEpochMs) to 0.18f,
                            name to 0.30f,
                            dirLabel to 0.24f,
                            fmtMoney(e.amountMinor, currency) to 0.28f
                        ),
                        shaded = idx % 2 == 1,
                        accentLastCellColor = if (e.direction == "GIVEN") colorNegative else colorPositive
                    )
                }
            }
        }
    }

    private fun appendTransactionTable(
        blocks: MutableList<ReportBlock>,
        txs: List<com.example.core.firebase.TransactionDoc>,
        currency: String
    ) {
        blocks += ReportBlock.SectionHeading("Transaction Details (${txs.size})")
        if (txs.isEmpty()) {
            blocks += ReportBlock.Paragraph("No transactions found in $currency for this date range.", muted = true)
            return
        }
        blocks += ReportBlock.TableHeader(listOf("Date" to 0.18f, "Title" to 0.34f, "Category" to 0.22f, "Amount" to 0.26f))
        txs.forEachIndexed { idx, tx ->
            val sign = when (tx.kind) {
                "INCOME", "REFUND" -> "+"
                "EXPENSE" -> "-"
                else -> ""
            }
            blocks += ReportBlock.TableRow(
                cells = listOf(
                    fmtDate(tx.dateEpochMs) to 0.18f,
                    tx.title to 0.34f,
                    tx.category to 0.22f,
                    "$sign${fmtMoney(tx.amountMinor, currency)}" to 0.26f
                ),
                shaded = idx % 2 == 1,
                accentLastCellColor = when (tx.kind) {
                    "INCOME", "REFUND" -> colorPositive
                    "EXPENSE" -> colorNegative
                    else -> colorInk
                }
            )
        }
    }

    private fun estimateBlockHeight(block: ReportBlock): Float = when (block) {
        is ReportBlock.SectionHeading -> if (block.subtitle != null) 42f else 28f
        is ReportBlock.NoticeBox -> 68f
        is ReportBlock.KpiRow -> 64f
        is ReportBlock.BarChart -> 34f + (block.bars.size * 24f) + 12f
        is ReportBlock.TableHeader -> 26f
        is ReportBlock.TableRow -> 28f
        is ReportBlock.Paragraph -> 36f
    }

    private fun measureTotalPages(blocks: List<ReportBlock>): Int {
        var pages = 1
        var y = 132f // space after first-page hero header
        blocks.forEach { block ->
            val h = estimateBlockHeight(block)
            if (y + h > SAFE_BOTTOM_Y) {
                pages++
                y = 66f // compact running header on subsequent pages
            }
            y += h + 6f
        }
        return pages.coerceAtLeast(1)
    }

    private class PdfRenderContext(
        private val document: PdfDocument,
        private val workspaceName: String,
        private val reportTitle: String,
        private val dateRangeLabel: String,
        private val generatedDateLabel: String,
        private val currency: String,
        private val totalPages: Int
    ) {
        var pageNumber: Int = 0
            private set
        private var currentPage: PdfDocument.Page? = null
        private var canvas: Canvas? = null
        private var cursorY: Float = 0f

        private val paintFill = Paint(Paint.ANTI_ALIAS_FLAG)
        private val paintStroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 1f
        }
        private val textPaintTitle = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = 18f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        private val textPaintSection = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = colorEmerald
            textSize = 12.5f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        private val textPaintBody = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = colorInk
            textSize = 9.5f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
        }
        private val textPaintBold = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = colorInk
            textSize = 9.5f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        private val textPaintMuted = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = colorMuted
            textSize = 8.5f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
        }

        fun startNextPage(isFirstPage: Boolean) {
            finishCurrentPage()
            pageNumber++
            val info = PdfDocument.PageInfo.Builder(PAGE_WIDTH, PAGE_HEIGHT, pageNumber).create()
            val page = document.startPage(info)
            currentPage = page
            val c = page.canvas
            canvas = c

            if (isFirstPage) {
                // Branded FINORA full header banner
                paintFill.color = colorEmerald
                c.drawRect(0f, 0f, PAGE_WIDTH.toFloat(), 112f, paintFill)
                paintFill.color = colorGold
                c.drawRect(0f, 108f, PAGE_WIDTH.toFloat(), 112f, paintFill)

                val brandPaint = TextPaint(textPaintTitle).apply { textSize = 11f; color = Color.rgb(218, 240, 232) }
                c.drawText("FINORA  •  YOUR MONEY. YOUR CONTROL.", MARGIN_H, 28f, brandPaint)
                c.drawText(reportTitle, MARGIN_H, 54f, textPaintTitle)

                val metaPaint = TextPaint(textPaintMuted).apply { color = Color.rgb(235, 246, 242); textSize = 9f }
                c.drawText("Workspace: ${workspaceName.take(44)}   |   Currency: $currency", MARGIN_H, 76f, metaPaint)
                c.drawText("Period: $dateRangeLabel   |   Generated: $generatedDateLabel", MARGIN_H, 92f, metaPaint)
                cursorY = 128f
            } else {
                // Compact continuation header
                paintFill.color = colorEmeraldSoft
                c.drawRect(0f, 0f, PAGE_WIDTH.toFloat(), 48f, paintFill)
                val runningTitle = TextPaint(textPaintBold).apply { color = colorEmerald; textSize = 10.5f }
                c.drawText("FINORA • $reportTitle ($currency)", MARGIN_H, 29f, runningTitle)
                val rightMeta = TextPaint(textPaintMuted).apply { textAlign = Paint.Align.RIGHT }
                c.drawText(dateRangeLabel, PAGE_WIDTH - MARGIN_H, 29f, rightMeta)
                cursorY = 64f
            }
        }

        fun finishCurrentPage() {
            val page = currentPage ?: return
            val c = canvas ?: return
            paintStroke.color = colorBorder
            c.drawLine(MARGIN_H, FOOTER_Y - 14f, PAGE_WIDTH - MARGIN_H, FOOTER_Y - 14f, paintStroke)
            c.drawText("FINORA — Personal, Family, Business & Digital Khata", MARGIN_H, FOOTER_Y, textPaintMuted)
            val pageLabelPaint = TextPaint(textPaintMuted).apply { textAlign = Paint.Align.RIGHT }
            val totalLabel = maxOf(totalPages, pageNumber)
            c.drawText("Page $pageNumber of $totalLabel", PAGE_WIDTH - MARGIN_H, FOOTER_Y, pageLabelPaint)
            document.finishPage(page)
            currentPage = null
            canvas = null
        }

        private fun ensureSpace(heightNeeded: Float) {
            if (cursorY + heightNeeded > SAFE_BOTTOM_Y) {
                startNextPage(isFirstPage = false)
            }
        }

        fun renderBlock(block: ReportBlock) {
            when (block) {
                is ReportBlock.SectionHeading -> {
                    val h = if (block.subtitle != null) 38f else 24f
                    ensureSpace(h + 24f)
                    val c = canvas ?: return
                    cursorY += 4f
                    c.drawText(block.title, MARGIN_H, cursorY + 12f, textPaintSection)
                    cursorY += 16f
                    if (!block.subtitle.isNullOrBlank()) {
                        cursorY += drawWrappedText(c, block.subtitle, MARGIN_H, cursorY + 2f, CONTENT_WIDTH, textPaintMuted) + 4f
                    }
                    paintStroke.color = colorBorder
                    c.drawLine(MARGIN_H, cursorY + 2f, PAGE_WIDTH - MARGIN_H, cursorY + 2f, paintStroke)
                    cursorY += 8f
                }

                is ReportBlock.NoticeBox -> {
                    val bodyLayout = buildStaticLayout(block.body, (CONTENT_WIDTH - 20f).toInt(), textPaintMuted)
                    val boxH = 26f + bodyLayout.height + 10f
                    ensureSpace(boxH + 6f)
                    val c = canvas ?: return
                    val rect = RectF(MARGIN_H, cursorY, PAGE_WIDTH - MARGIN_H, cursorY + boxH)
                    paintFill.color = if (block.isWarning) Color.rgb(255, 248, 232) else colorSurface
                    c.drawRoundRect(rect, 6f, 6f, paintFill)
                    paintStroke.color = if (block.isWarning) colorGold else colorBorder
                    c.drawRoundRect(rect, 6f, 6f, paintStroke)
                    val titlePaint = TextPaint(textPaintBold).apply {
                        color = if (block.isWarning) colorGold else colorEmerald
                    }
                    c.drawText(block.title, MARGIN_H + 10f, cursorY + 16f, titlePaint)
                    c.save()
                    c.translate(MARGIN_H + 10f, cursorY + 22f)
                    bodyLayout.draw(c)
                    c.restore()
                    cursorY += boxH + 8f
                }

                is ReportBlock.KpiRow -> {
                    val cardH = 54f
                    ensureSpace(cardH + 8f)
                    val c = canvas ?: return
                    val count = block.items.size.coerceAtLeast(1)
                    val gap = 8f
                    val cardW = (CONTENT_WIDTH - gap * (count - 1)) / count
                    block.items.forEachIndexed { idx, (label, value, accent) ->
                        val left = MARGIN_H + idx * (cardW + gap)
                        val rect = RectF(left, cursorY, left + cardW, cursorY + cardH)
                        paintFill.color = colorSurface
                        c.drawRoundRect(rect, 6f, 6f, paintFill)
                        paintStroke.color = colorBorder
                        c.drawRoundRect(rect, 6f, 6f, paintStroke)

                        c.drawText(label.take(24), left + 10f, cursorY + 18f, textPaintMuted)
                        val valPaint = TextPaint(textPaintBold).apply {
                            color = accent
                            textSize = if (value.length > 16) 9.5f else 12f
                        }
                        c.drawText(value.take(26), left + 10f, cursorY + 39f, valPaint)
                    }
                    cursorY += cardH + 8f
                }

                is ReportBlock.BarChart -> {
                    val chartH = 26f + (block.bars.size * 22f) + 12f
                    ensureSpace(chartH + 8f)
                    val c = canvas ?: return
                    val rect = RectF(MARGIN_H, cursorY, PAGE_WIDTH - MARGIN_H, cursorY + chartH)
                    paintFill.color = colorSurface
                    c.drawRoundRect(rect, 6f, 6f, paintFill)
                    paintStroke.color = colorBorder
                    c.drawRoundRect(rect, 6f, 6f, paintStroke)

                    c.drawText(block.title, MARGIN_H + 10f, cursorY + 16f, textPaintBold)
                    val maxVal = (block.bars.maxOfOrNull { it.second } ?: 0L).coerceAtLeast(1L)
                    var rowY = cursorY + 26f
                    val labelW = 140f
                    val valW = 110f
                    val barMaxW = (CONTENT_WIDTH - 24f - labelW - valW).coerceAtLeast(60f)

                    block.bars.forEach { (label, amt, barColor) ->
                        c.drawText(label.take(22), MARGIN_H + 10f, rowY + 11f, textPaintBody)
                        val barLeft = MARGIN_H + 10f + labelW
                        paintFill.color = Color.rgb(230, 236, 242)
                        c.drawRoundRect(RectF(barLeft, rowY + 3f, barLeft + barMaxW, rowY + 13f), 4f, 4f, paintFill)
                        val frac = (amt.toFloat() / maxVal.toFloat()).coerceIn(0f, 1f)
                        if (frac > 0f) {
                            paintFill.color = barColor
                            c.drawRoundRect(RectF(barLeft, rowY + 3f, barLeft + (barMaxW * frac).coerceAtLeast(4f), rowY + 13f), 4f, 4f, paintFill)
                        }
                        val rightVal = TextPaint(textPaintBold).apply { textAlign = Paint.Align.RIGHT; textSize = 8.5f }
                        c.drawText(fmtMoney(amt, block.currency), PAGE_WIDTH - MARGIN_H - 10f, rowY + 11f, rightVal)
                        rowY += 22f
                    }
                    cursorY += chartH + 8f
                }

                is ReportBlock.TableHeader -> {
                    ensureSpace(50f)
                    val c = canvas ?: return
                    val headerH = 22f
                    paintFill.color = colorEmeraldSoft
                    c.drawRect(MARGIN_H, cursorY, PAGE_WIDTH - MARGIN_H, cursorY + headerH, paintFill)
                    var x = MARGIN_H + 6f
                    val headerPaint = TextPaint(textPaintBold).apply { color = colorEmerald; textSize = 8.5f }
                    block.columns.forEach { (title, weight) ->
                        val colW = (CONTENT_WIDTH - 12f) * weight
                        c.drawText(title, x, cursorY + 14.5f, headerPaint)
                        x += colW
                    }
                    cursorY += headerH
                }

                is ReportBlock.TableRow -> {
                    val layouts = block.cells.mapIndexed { idx, (text, weight) ->
                        val colW = ((CONTENT_WIDTH - 12f) * weight - 6f).toInt().coerceAtLeast(36)
                        val tp = if (idx == block.cells.lastIndex && block.accentLastCellColor != null) {
                            TextPaint(textPaintBold).apply { color = block.accentLastCellColor; textSize = 8.5f }
                        } else {
                            TextPaint(textPaintBody).apply { textSize = 8.5f }
                        }
                        buildStaticLayout(text.ifBlank { "—" }, colW, tp) to weight
                    }
                    val rowH = (layouts.maxOfOrNull { it.first.height } ?: 12) + 10f
                    ensureSpace(rowH + 4f)
                    val c = canvas ?: return
                    if (block.shaded) {
                        paintFill.color = colorSurface
                        c.drawRect(MARGIN_H, cursorY, PAGE_WIDTH - MARGIN_H, cursorY + rowH, paintFill)
                    }
                    var x = MARGIN_H + 6f
                    layouts.forEach { (layout, weight) ->
                        c.save()
                        c.translate(x, cursorY + 5f)
                        layout.draw(c)
                        c.restore()
                        x += (CONTENT_WIDTH - 12f) * weight
                    }
                    paintStroke.color = Color.rgb(236, 240, 244)
                    c.drawLine(MARGIN_H, cursorY + rowH, PAGE_WIDTH - MARGIN_H, cursorY + rowH, paintStroke)
                    cursorY += rowH
                }

                is ReportBlock.Paragraph -> {
                    val tp = if (block.muted) textPaintMuted else textPaintBody
                    val layout = buildStaticLayout(block.text, CONTENT_WIDTH.toInt(), tp)
                    ensureSpace(layout.height + 10f)
                    val c = canvas ?: return
                    c.save()
                    c.translate(MARGIN_H, cursorY + 2f)
                    layout.draw(c)
                    c.restore()
                    cursorY += layout.height + 8f
                }
            }
        }

        private fun buildStaticLayout(text: String, widthPx: Int, paint: TextPaint): StaticLayout {
            return StaticLayout.Builder.obtain(text, 0, text.length, paint, widthPx.coerceAtLeast(24))
                .setAlignment(Layout.Alignment.ALIGN_NORMAL)
                .setLineSpacing(1.5f, 1.0f)
                .setIncludePad(false)
                .build()
        }

        private fun drawWrappedText(
            c: Canvas,
            text: String,
            x: Float,
            y: Float,
            width: Float,
            paint: TextPaint
        ): Float {
            val layout = buildStaticLayout(text, width.toInt(), paint)
            c.save()
            c.translate(x, y)
            layout.draw(c)
            c.restore()
            return layout.height.toFloat()
        }
    }

    /**
     * Standards-compliant pure-Kotlin PDF 1.4 fallback renderer used only when native Android
     * libpdfium/PdfDocument is unavailable (e.g., JVM/Robolectric verification or stripped ROMs).
     * Emits valid multi-page A4 %PDF-1.4 documents with FINORA headers, tables, notices, and footers.
     */
    private fun renderPortablePdf14(
        blocks: List<ReportBlock>,
        workspaceName: String,
        reportTitle: String,
        dateRangeLabel: String,
        generatedDateLabel: String,
        currency: String
    ): Pair<ByteArray, Int> {
        fun pdfEscape(raw: String): String {
            val sb = StringBuilder(raw.length)
            raw.forEach { ch ->
                val safe = if (ch.code in 32..126) ch else ' '
                when (safe) {
                    '\\' -> sb.append("\\\\")
                    '(' -> sb.append("\\(")
                    ')' -> sb.append("\\)")
                    else -> sb.append(safe)
                }
            }
            return sb.toString()
        }

        val lines = mutableListOf<String>()
        lines.add("FINORA - YOUR MONEY. YOUR CONTROL.")
        lines.add("$reportTitle ($currency)")
        lines.add("Workspace: $workspaceName | Period: $dateRangeLabel | Generated: $generatedDateLabel")
        lines.add("--------------------------------------------------------------------------------")

        blocks.forEach { block ->
            when (block) {
                is ReportBlock.SectionHeading -> {
                    lines.add("")
                    lines.add(block.title.uppercase(Locale.US))
                    block.subtitle?.let { lines.add(it) }
                }
                is ReportBlock.NoticeBox -> {
                    lines.add("[${block.title}] ${block.body}")
                }
                is ReportBlock.KpiRow -> {
                    lines.add(block.items.joinToString("   |   ") { "${it.first}: ${it.second}" })
                }
                is ReportBlock.BarChart -> {
                    lines.add(block.title)
                    block.bars.forEach { (label, minor, _) ->
                        lines.add("  - $label: ${fmtMoney(minor, block.currency)}")
                    }
                }
                is ReportBlock.TableHeader -> {
                    lines.add(block.columns.joinToString(" | ") { it.first })
                }
                is ReportBlock.TableRow -> {
                    lines.add(block.cells.joinToString(" | ") { it.first.take(40) })
                }
                is ReportBlock.Paragraph -> {
                    lines.add(block.text)
                }
            }
        }

        val linesPerPage = 44
        val pages = lines.chunked(linesPerPage).ifEmpty { listOf(listOf("No records available.")) }
        val totalPages = pages.size

        // Build PDF 1.4 objects:
        // 1 = Catalog, 2 = Pages, 3 = Helvetica Font, then per page: (pageObj, contentObj)
        val out = ByteArrayOutputStream()
        val offsets = mutableListOf<Int>()

        fun writeAscii(s: String) {
            out.write(s.toByteArray(Charsets.ISO_8859_1))
        }

        fun beginObj(objNum: Int) {
            offsets.add(out.size())
            writeAscii("$objNum 0 obj\n")
        }

        writeAscii("%PDF-1.4\n")

        val pageObjNums = (0 until totalPages).map { 4 + it * 2 }

        // Object 1: Catalog
        beginObj(1)
        writeAscii("<< /Type /Catalog /Pages 2 0 R >>\nendobj\n")

        // Object 2: Pages
        beginObj(2)
        val kids = pageObjNums.joinToString(" ") { "$it 0 R" }
        writeAscii("<< /Type /Pages /Kids [ $kids ] /Count $totalPages >>\nendobj\n")

        // Object 3: Font
        beginObj(3)
        writeAscii("<< /Type /Font /Subtype /Type1 /BaseFont /Helvetica >>\nendobj\n")

        pages.forEachIndexed { idx, pageLines ->
            val pageObjNum = 4 + idx * 2
            val contentObjNum = pageObjNum + 1

            val streamBuilder = StringBuilder()
            streamBuilder.append("BT\n/F1 9.5 Tf\n36 806 Td\n15 TL\n")
            pageLines.forEachIndexed { lineIdx, line ->
                val escaped = pdfEscape(line.take(105))
                if (lineIdx == 0) {
                    streamBuilder.append("($escaped) Tj\n")
                } else {
                    streamBuilder.append("T* ($escaped) Tj\n")
                }
            }
            streamBuilder.append("ET\n")
            val footer = pdfEscape("FINORA - Page ${idx + 1} of $totalPages")
            streamBuilder.append("BT\n/F1 8 Tf\n36 28 Td\n($footer) Tj\nET\n")
            val streamBytes = streamBuilder.toString().toByteArray(Charsets.ISO_8859_1)

            beginObj(pageObjNum)
            writeAscii(
                "<< /Type /Page /Parent 2 0 R /MediaBox [0 0 $PAGE_WIDTH $PAGE_HEIGHT] " +
                    "/Resources << /Font << /F1 3 0 R >> >> /Contents $contentObjNum 0 R >>\nendobj\n"
            )

            beginObj(contentObjNum)
            writeAscii("<< /Length ${streamBytes.size} >>\nstream\n")
            out.write(streamBytes)
            writeAscii("\nendstream\nendobj\n")
        }

        val xrefOffset = out.size()
        val totalObjects = offsets.size + 1
        writeAscii("xref\n0 $totalObjects\n")
        writeAscii("0000000000 65535 f \n")
        offsets.forEach { offset ->
            writeAscii(String.format(Locale.US, "%010d 00000 n \n", offset))
        }
        writeAscii("trailer\n<< /Size $totalObjects /Root 1 0 R >>\nstartxref\n$xrefOffset\n%%EOF\n")

        return out.toByteArray() to totalPages
    }
}
