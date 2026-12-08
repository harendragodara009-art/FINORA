package com.example.ui.screens.export

import android.content.Intent
import android.graphics.Bitmap
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import com.example.ui.icons.Download
import androidx.compose.material.icons.rounded.Info
import com.example.ui.icons.OpenInNew
import com.example.ui.icons.PictureAsPdf
import com.example.ui.icons.SaveAlt
import androidx.compose.material.icons.rounded.Share
import com.example.ui.icons.Shield
import com.example.ui.icons.Visibility
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.core.export.ExportDateRangePreset
import com.example.core.export.FinoraDataExporter
import com.example.core.export.FinoraExportFileHelper
import com.example.core.export.FinoraPdfReportGenerator
import com.example.core.export.PdfReportConfig
import com.example.core.export.PdfReportType
import com.example.core.export.WorkspaceExportSnapshot
import com.example.core.feedback.FinoraFeedbackEvent
import com.example.core.feedback.LocalFinoraFeedback
import com.example.core.firebase.WorkspaceDoc
import com.example.ui.components.AurevaButton
import com.example.ui.components.AurevaButtonSize
import com.example.ui.components.AurevaButtonVariant
import com.example.ui.components.AurevaFilterChips
import com.example.ui.components.AurevaModalDialog
import com.example.ui.components.EditorialLedgerSection
import com.example.ui.components.EditorialListRow
import com.example.ui.components.EditorialPageHeader
import com.example.ui.components.EditorialSectionHeader
import com.example.ui.components.NoticeBanner
import com.example.ui.components.StatusPillTone
import com.example.ui.tokens.AurevaRadii
import com.example.ui.tokens.AurevaSpacing
import com.example.ui.tokens.LocalAurevaColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.nio.charset.StandardCharsets

private enum class ExportFormatOption(val label: String, val mimeType: String, val ext: String) {
    JSON("JSON", "application/json", "json"),
    CSV("CSV", "text/csv", "csv"),
    PDF("PDF", "application/pdf", "pdf")
}

/**
 * Dedicated Export My Data screen with workspace switching, date range selector,
 * format selector (JSON / CSV / PDF), live authorized-record preview, permission-exclusion notice,
 * safe FileProvider sharing, and Storage Access Framework (SAF) saving.
 */
@Composable
fun ExportMyDataScreen(
    snapshot: WorkspaceExportSnapshot,
    workspaces: List<WorkspaceDoc>,
    onSelectWorkspace: (WorkspaceDoc) -> Unit,
    onOpenPdfBuilder: () -> Unit,
    onBack: () -> Unit
) {
    val extended = LocalAurevaColors.current
    val context = LocalContext.current
    val feedback = LocalFinoraFeedback.current

    var selectedRange by remember { mutableStateOf(ExportDateRangePreset.ALL_TIME) }
    var selectedFormat by remember { mutableStateOf(ExportFormatOption.JSON) }
    var generatedFileName by remember { mutableStateOf<String?>(null) }
    var generatedBytes by remember { mutableStateOf<ByteArray?>(null) }
    var generatedSummary by remember { mutableStateOf<String?>(null) }
    var generatedTextPreview by remember { mutableStateOf<String?>(null) }
    var saveStatusMessage by remember { mutableStateOf<String?>(null) }

    val (startMs, endMs) = remember(selectedRange) { selectedRange.resolveBoundsEpochMs() }
    val filteredSnapshot = remember(snapshot, startMs, endMs) {
        snapshot.filteredByDateRange(startMs, endMs)
    }

    val saveFileLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("*/*")
    ) { uri ->
        val bytes = generatedBytes
        if (uri != null && bytes != null) {
            val saved = runCatching {
                context.contentResolver.openOutputStream(uri)?.use { out ->
                    out.write(bytes)
                }
            }.isSuccess
            saveStatusMessage = if (saved) {
                "Export saved to your chosen folder successfully."
            } else {
                "Could not write to the selected destination."
            }
        }
    }

    fun generateExport() {
        saveStatusMessage = null
        val wsSlug = (filteredSnapshot.workspace?.name ?: "workspace")
            .lowercase().replace(Regex("[^a-z0-9]+"), "_").take(24).ifBlank { "workspace" }
        when (selectedFormat) {
            ExportFormatOption.JSON -> {
                val json = FinoraDataExporter.exportWorkspaceJson(filteredSnapshot)
                generatedFileName = "finora_${wsSlug}_export.json"
                generatedBytes = json.toByteArray(StandardCharsets.UTF_8)
                generatedSummary = "JSON export ready (${filteredSnapshot.totalRecords} authorized records, ${json.length} chars)"
                generatedTextPreview = json.take(650) + if (json.length > 650) "\n…" else ""
            }
            ExportFormatOption.CSV -> {
                val csv = FinoraDataExporter.exportCompleteCsvBundle(filteredSnapshot)
                generatedFileName = "finora_${wsSlug}_export.csv"
                generatedBytes = csv.toByteArray(StandardCharsets.UTF_8)
                generatedSummary = "CSV export ready (${filteredSnapshot.transactions.size} transactions, ${filteredSnapshot.khataEntries.size} Khata entries, ${filteredSnapshot.invoices.size} invoices)"
                generatedTextPreview = csv.take(650) + if (csv.length > 650) "\n…" else ""
            }
            ExportFormatOption.PDF -> {
                val defaultType = when (filteredSnapshot.workspace?.type) {
                    "FAMILY" -> PdfReportType.FAMILY
                    "BUSINESS" -> PdfReportType.BUSINESS
                    else -> PdfReportType.PERSONAL
                }
                val report = FinoraPdfReportGenerator.generate(
                    rawSnapshot = snapshot,
                    config = PdfReportConfig(
                        reportType = defaultType,
                        dateRangePreset = selectedRange,
                        currency = filteredSnapshot.workspace?.currency ?: "INR"
                    )
                )
                generatedFileName = report.fileName
                generatedBytes = report.pdfBytes
                generatedSummary = "PDF report ready (${report.pageCount} page(s), ${report.pdfBytes.size / 1024} KB, ${report.currency})"
                generatedTextPreview = null
            }
        }
        feedback.trigger(FinoraFeedbackEvent.SAVE_SUCCESS)
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .testTag("export_my_data_screen"),
        contentPadding = PaddingValues(AurevaSpacing.md),
        verticalArrangement = Arrangement.spacedBy(AurevaSpacing.md)
    ) {
        item {
            EditorialPageHeader(
                eyebrow = "DATA PORTABILITY",
                title = "Export My Data",
                subtitle = "Download your authorized financial records in JSON, CSV, or PDF",
                onBack = onBack
            )
        }

        item {
            NoticeBanner(
                title = "Security & Scope Notice",
                message = filteredSnapshot.permissionScopeNotice(),
                icon = Icons.Rounded.Shield,
                tone = StatusPillTone.EMERALD
            )
        }

        if (workspaces.size > 1) {
            item {
                EditorialSectionHeader(eyebrow = "WORKSPACE", title = "Select Workspace to Export")
                EditorialLedgerSection {
                    Column(modifier = Modifier.padding(AurevaSpacing.md), verticalArrangement = Arrangement.spacedBy(AurevaSpacing.xs)) {
                        AurevaFilterChips(
                            options = workspaces.map { it.name },
                            selectedOption = filteredSnapshot.workspace?.name ?: workspaces.first().name,
                            onSelect = { chosenName ->
                                workspaces.firstOrNull { it.name == chosenName }?.let {
                                    onSelectWorkspace(it)
                                    generatedBytes = null
                                    generatedSummary = null
                                }
                            }
                        )
                    }
                }
            }
        }

        item {
            EditorialSectionHeader(eyebrow = "OPTIONS", title = "Date Range & Format")
            EditorialLedgerSection {
                Column(modifier = Modifier.padding(AurevaSpacing.md), verticalArrangement = Arrangement.spacedBy(AurevaSpacing.sm)) {
                    Text("Date Range", style = MaterialTheme.typography.titleSmall, color = extended.textPrimary)
                    AurevaFilterChips(
                        options = ExportDateRangePreset.entries.map { it.label },
                        selectedOption = selectedRange.label,
                        onSelect = { label ->
                            selectedRange = ExportDateRangePreset.entries.first { it.label == label }
                            generatedBytes = null
                            generatedSummary = null
                        }
                    )
                    Text("Export Format", style = MaterialTheme.typography.titleSmall, color = extended.textPrimary)
                    AurevaFilterChips(
                        options = ExportFormatOption.entries.map { it.label },
                        selectedOption = selectedFormat.label,
                        onSelect = { label ->
                            selectedFormat = ExportFormatOption.entries.first { it.label == label }
                            generatedBytes = null
                            generatedSummary = null
                        }
                    )
                }
            }
        }

        item {
            EditorialSectionHeader(eyebrow = "INCLUDED DATA PREVIEW", title = "Authorized Records (${filteredSnapshot.totalRecords})")
            EditorialLedgerSection {
                EditorialListRow("Active Workspace", trailingPrimary = filteredSnapshot.workspace?.name ?: "Personal")
                EditorialListRow("Accounts & Transactions", trailingPrimary = "${filteredSnapshot.accounts.size} / ${filteredSnapshot.transactions.size}")
                EditorialListRow("Budgets, Goals & Contributions", trailingPrimary = "${filteredSnapshot.budgets.size} / ${filteredSnapshot.savingsGoals.size} / ${filteredSnapshot.savingsContributions.size}")
                EditorialListRow("Recurring, Reminders & Debts", trailingPrimary = "${filteredSnapshot.recurringPayments.size} / ${filteredSnapshot.financialReminders.size} / ${filteredSnapshot.debts.size}")
                EditorialListRow("Khata Contacts & Entries", trailingPrimary = "${filteredSnapshot.contacts.size} / ${filteredSnapshot.khataEntries.size}")
                EditorialListRow("Invoices, Splits & Inventory", trailingPrimary = "${filteredSnapshot.invoices.size} / ${filteredSnapshot.familySplits.size} / ${filteredSnapshot.inventory.size}", showBottomDivider = false)
            }
        }

        item {
            Column(verticalArrangement = Arrangement.spacedBy(AurevaSpacing.sm)) {
                AurevaButton(
                    text = "Generate ${selectedFormat.label} Export",
                    onClick = { generateExport() },
                    variant = AurevaButtonVariant.PRIMARY,
                    size = AurevaButtonSize.MEDIUM,
                    leadingIcon = Icons.Rounded.Download,
                    modifier = Modifier.fillMaxWidth(),
                    testTag = "export_generate_primary_button"
                )
                AurevaButton(
                    text = "Open Custom PDF Financial Report Builder",
                    onClick = onOpenPdfBuilder,
                    variant = AurevaButtonVariant.OUTLINE,
                    size = AurevaButtonSize.MEDIUM,
                    leadingIcon = Icons.Rounded.PictureAsPdf,
                    modifier = Modifier.fillMaxWidth(),
                    testTag = "export_open_pdf_builder_button"
                )
            }
        }

        if (generatedBytes != null && generatedFileName != null) {
            item {
                EditorialLedgerSection {
                    Column(
                        modifier = Modifier.padding(AurevaSpacing.md),
                        verticalArrangement = Arrangement.spacedBy(AurevaSpacing.sm)
                    ) {
                        Text(
                            text = generatedSummary ?: "Export Ready",
                            style = MaterialTheme.typography.titleSmall,
                            color = extended.brandEmerald,
                            modifier = Modifier.testTag("export_preview_status")
                        )
                        if (!generatedTextPreview.isNullOrBlank()) {
                            Text(
                                text = generatedTextPreview.orEmpty(),
                                style = MaterialTheme.typography.bodySmall,
                                color = extended.textSecondary
                            )
                        }
                        if (!saveStatusMessage.isNullOrBlank()) {
                            NoticeBanner(
                                title = "File Save",
                                message = saveStatusMessage.orEmpty(),
                                icon = Icons.Rounded.CheckCircle,
                                tone = StatusPillTone.EMERALD
                            )
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(AurevaSpacing.sm)
                        ) {
                            AurevaButton(
                                text = "Share File",
                                onClick = {
                                    runCatching {
                                        val file = FinoraExportFileHelper.writeBytesToScopedCache(
                                            context = context,
                                            fileName = generatedFileName!!,
                                            ext = selectedFormat.ext,
                                            bytes = generatedBytes!!
                                        )
                                        val uri = FinoraExportFileHelper.fileProviderUri(context, file)
                                        val intent = Intent(Intent.ACTION_SEND).apply {
                                            type = selectedFormat.mimeType
                                            putExtra(Intent.EXTRA_SUBJECT, "FINORA Data Export")
                                            putExtra(Intent.EXTRA_STREAM, uri)
                                            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                        }
                                        context.startActivity(Intent.createChooser(intent, "Share FINORA Export"))
                                    }
                                },
                                variant = AurevaButtonVariant.PRIMARY,
                                size = AurevaButtonSize.SMALL,
                                leadingIcon = Icons.Rounded.Share,
                                modifier = Modifier.weight(1f),
                                testTag = "export_share_button"
                            )
                            AurevaButton(
                                text = "Save to Device",
                                onClick = { saveFileLauncher.launch(generatedFileName!!) },
                                variant = AurevaButtonVariant.OUTLINE,
                                size = AurevaButtonSize.SMALL,
                                leadingIcon = Icons.Rounded.SaveAlt,
                                modifier = Modifier.weight(1f),
                                testTag = "export_save_device_button"
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * Dedicated Professional PDF Financial Report Builder screen.
 * Supports Personal, Family, Business (with bookkeeping-only tax disclaimer), and Digital Khata reports.
 */
@Composable
fun PdfFinancialReportsScreen(
    snapshot: WorkspaceExportSnapshot,
    onBack: () -> Unit,
    onOpenInteractiveAnalytics: (() -> Unit)? = null,
    pdfGeneratorOverride: ((WorkspaceExportSnapshot, PdfReportConfig) -> com.example.core.export.GeneratedPdfReport)? = null
) {
    val extended = LocalAurevaColors.current
    val context = LocalContext.current
    val feedback = LocalFinoraFeedback.current
    val scope = rememberCoroutineScope()

    val initialType = remember(snapshot.workspace?.type) {
        when (snapshot.workspace?.type) {
            "FAMILY" -> PdfReportType.FAMILY
            "BUSINESS" -> PdfReportType.BUSINESS
            else -> PdfReportType.PERSONAL
        }
    }
    val currencies = remember(snapshot) { FinoraPdfReportGenerator.availableCurrencies(snapshot) }

    var reportType by remember { mutableStateOf(initialType) }
    var dateRange by remember { mutableStateOf(ExportDateRangePreset.THIS_MONTH) }
    var selectedCurrency by remember(currencies) { mutableStateOf(currencies.first()) }
    var selectedContactId by remember { mutableStateOf<String?>(null) }
    var includeSummary by remember { mutableStateOf(true) }
    var includeCharts by remember { mutableStateOf(true) }
    var includeSecondary by remember { mutableStateOf(true) }
    var includeDetails by remember { mutableStateOf(true) }
    var isGenerating by remember { mutableStateOf(false) }
    var generatedReport by remember { mutableStateOf<com.example.core.export.GeneratedPdfReport?>(null) }
    var verifiedCachedPdfFile by remember { mutableStateOf<java.io.File?>(null) }
    var showPdfReadyModal by remember { mutableStateOf(false) }
    var statusNotice by remember { mutableStateOf<String?>(null) }
    var errorNotice by remember { mutableStateOf<String?>(null) }
    var showPreviewDialog by remember { mutableStateOf(false) }
    var previewBitmap by remember { mutableStateOf<Bitmap?>(null) }

    fun shareGeneratedPdf(report: com.example.core.export.GeneratedPdfReport) {
        val shared = runCatching {
            val file = verifiedCachedPdfFile?.takeIf { it.exists() && it.length() > 0L }
                ?: FinoraExportFileHelper.writeBytesToScopedCache(
                    context = context,
                    fileName = report.fileName,
                    ext = "pdf",
                    bytes = report.pdfBytes
                )
            val uri = FinoraExportFileHelper.fileProviderUri(context, file)
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = "application/pdf"
                putExtra(Intent.EXTRA_SUBJECT, "FINORA ${reportType.label} Report")
                putExtra(Intent.EXTRA_STREAM, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            context.startActivity(Intent.createChooser(intent, "Share FINORA PDF Report"))
        }.isSuccess
        if (!shared) {
            errorNotice = "Unable to open share sheet on this device. Try Save PDF instead."
        }
    }

    fun triggerPdfGeneration() {
        if (isGenerating) return
        isGenerating = true
        errorNotice = null
        statusNotice = null
        val cfg = PdfReportConfig(
            reportType = reportType,
            dateRangePreset = dateRange,
            currency = selectedCurrency,
            selectedKhataContactId = selectedContactId,
            includeSummary = includeSummary,
            includeBreakdownAndCharts = includeCharts,
            includeSecondarySections = includeSecondary,
            includeTransactionDetails = includeDetails
        )
        scope.launch {
            val result = runCatching {
                val report = withContext(Dispatchers.Default) {
                    if (pdfGeneratorOverride != null) {
                        pdfGeneratorOverride(snapshot, cfg)
                    } else {
                        FinoraPdfReportGenerator.generate(rawSnapshot = snapshot, config = cfg)
                    }
                }
                check(report.pdfBytes.isNotEmpty()) { "Generated PDF file was empty." }
                val cachedFile = withContext(Dispatchers.IO) {
                    FinoraExportFileHelper.writeBytesToScopedCache(
                        context = context,
                        fileName = report.fileName,
                        ext = "pdf",
                        bytes = report.pdfBytes
                    )
                }
                check(cachedFile.exists() && cachedFile.length() > 0L) {
                    "PDF file could not be verified in local app storage."
                }
                report to cachedFile
            }
            isGenerating = false
            result.onSuccess { (report, cachedFile) ->
                generatedReport = report
                verifiedCachedPdfFile = cachedFile
                previewBitmap = null
                showPdfReadyModal = true
                feedback.trigger(FinoraFeedbackEvent.SAVE_SUCCESS)
            }.onFailure { err ->
                showPdfReadyModal = false
                errorNotice = err.message ?: "Unable to generate PDF report right now. Please try again."
                feedback.trigger(FinoraFeedbackEvent.ERROR)
            }
        }
    }

    val savePdfLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/pdf")
    ) { uri ->
        val bytes = generatedReport?.pdfBytes
        if (uri != null && bytes != null) {
            val ok = runCatching {
                context.contentResolver.openOutputStream(uri)?.use { it.write(bytes) }
            }.isSuccess
            if (ok) {
                errorNotice = null
                statusNotice = "PDF statement saved to your chosen folder."
            } else {
                errorNotice = "Unable to save PDF to that location. Please choose another folder."
            }
        }
    }

    LaunchedEffect(showPreviewDialog, generatedReport?.fileName) {
        if (showPreviewDialog && generatedReport != null) {
            val report = generatedReport!!
            previewBitmap = withContext(Dispatchers.IO) {
                runCatching {
                    val file = FinoraExportFileHelper.writeBytesToScopedCache(
                        context = context,
                        fileName = report.fileName,
                        ext = "pdf",
                        bytes = report.pdfBytes
                    )
                    ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
                        PdfRenderer(pfd).use { renderer ->
                            if (renderer.pageCount > 0) {
                                renderer.openPage(0).use { page ->
                                    val targetW = (page.width * 2).coerceIn(480, 1190)
                                    val targetH = (page.height * 2).coerceIn(680, 1684)
                                    val bmp = Bitmap.createBitmap(targetW, targetH, Bitmap.Config.ARGB_8888)
                                    bmp.eraseColor(android.graphics.Color.WHITE)
                                    page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                                    bmp
                                }
                            } else null
                        }
                    }
                }.getOrNull()
            }
        }
    }

    if (showPreviewDialog && generatedReport != null) {
        val report = generatedReport!!
        AurevaModalDialog(
            title = "PDF Preview",
            subtitle = "${report.fileName} • ${report.pageCount} page(s)",
            icon = Icons.Rounded.PictureAsPdf,
            onDismiss = { showPreviewDialog = false },
            primaryActionLabel = "Open in PDF Viewer",
            onPrimaryAction = {
                val opened = runCatching {
                    val file = FinoraExportFileHelper.writeBytesToScopedCache(
                        context = context,
                        fileName = report.fileName,
                        ext = "pdf",
                        bytes = report.pdfBytes
                    )
                    val uri = FinoraExportFileHelper.fileProviderUri(context, file)
                    val viewIntent = Intent(Intent.ACTION_VIEW).apply {
                        setDataAndType(uri, "application/pdf")
                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    }
                    context.startActivity(Intent.createChooser(viewIntent, "Open FINORA PDF"))
                }.isSuccess
                if (!opened) {
                    errorNotice = "No external PDF viewer app was found. You can still Save or Share this PDF."
                }
                showPreviewDialog = false
            },
            secondaryActionLabel = "Close",
            onSecondaryAction = { showPreviewDialog = false }
        ) {
            Column(
                modifier = Modifier.testTag("pdf_preview_dialog"),
                verticalArrangement = Arrangement.spacedBy(AurevaSpacing.sm)
            ) {
                val bmp = previewBitmap
                if (bmp != null) {
                    Surface(
                        shape = RoundedCornerShape(AurevaRadii.md),
                        border = BorderStroke(1.dp, extended.subtleBorder),
                        color = Color.White,
                        modifier = Modifier
                            .fillMaxWidth()
                            .aspectRatio(595f / 842f)
                    ) {
                        Image(
                            bitmap = bmp.asImageBitmap(),
                            contentDescription = "First page preview of ${report.fileName}",
                            contentScale = ContentScale.Fit,
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                } else {
                    Surface(
                        shape = RoundedCornerShape(AurevaRadii.md),
                        color = extended.elevatedSurface,
                        border = BorderStroke(1.dp, extended.subtleBorder),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(AurevaSpacing.md),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(
                                text = "FINORA ${reportType.label} Statement",
                                style = MaterialTheme.typography.titleSmall,
                                color = extended.textPrimary
                            )
                            Text(
                                text = "Workspace: ${snapshot.workspace?.name ?: "Personal"} • Currency: ${report.currency}",
                                style = MaterialTheme.typography.bodySmall,
                                color = extended.textSecondary
                            )
                            Text(
                                text = "${report.pageCount} page(s) • ${(report.pdfBytes.size / 1024).coerceAtLeast(1)} KB • ${report.totalRecordsIncluded} record(s)",
                                style = MaterialTheme.typography.bodySmall,
                                color = extended.textSecondary
                            )
                            if (report.hasGrowthComparison) {
                                Text(
                                    text = "Includes period-over-period financial growth comparison.",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = extended.brandEmerald
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (showPdfReadyModal && generatedReport != null) {
        val report = generatedReport!!
        AurevaModalDialog(
            title = "PDF Report Ready",
            subtitle = "${reportType.label} • ${dateRange.label}",
            icon = Icons.Rounded.CheckCircle,
            onDismiss = { showPdfReadyModal = false },
            primaryActionLabel = "Done",
            onPrimaryAction = { showPdfReadyModal = false },
            primaryVariant = AurevaButtonVariant.SECONDARY
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("pdf_ready_modal"),
                verticalArrangement = Arrangement.spacedBy(AurevaSpacing.sm)
            ) {
                Surface(
                    shape = RoundedCornerShape(AurevaRadii.md),
                    color = extended.elevatedSurface,
                    border = BorderStroke(1.dp, extended.brandEmerald.copy(alpha = 0.35f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(AurevaSpacing.md),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = report.fileName,
                            style = MaterialTheme.typography.titleSmall,
                            color = extended.textPrimary,
                            modifier = Modifier.testTag("pdf_ready_filename")
                        )
                        Text(
                            text = "${report.pageCount} page(s) • ${(report.pdfBytes.size / 1024).coerceAtLeast(1)} KB • ${report.totalRecordsIncluded} record(s) in ${report.currency}",
                            style = MaterialTheme.typography.bodySmall,
                            color = extended.textSecondary
                        )
                        if (report.hasGrowthComparison) {
                            Text(
                                text = "Includes real period-over-period growth comparison",
                                style = MaterialTheme.typography.labelSmall,
                                color = extended.brandEmerald
                            )
                        }
                    }
                }

                AurevaButton(
                    text = "Preview / Open PDF",
                    onClick = {
                        showPdfReadyModal = false
                        showPreviewDialog = true
                    },
                    variant = AurevaButtonVariant.PRIMARY,
                    size = AurevaButtonSize.MEDIUM,
                    leadingIcon = Icons.Rounded.Visibility,
                    modifier = Modifier.fillMaxWidth(),
                    testTag = "pdf_ready_preview_button"
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(AurevaSpacing.sm)
                ) {
                    AurevaButton(
                        text = "Share PDF",
                        onClick = { shareGeneratedPdf(report) },
                        variant = AurevaButtonVariant.SECONDARY,
                        size = AurevaButtonSize.MEDIUM,
                        leadingIcon = Icons.Rounded.Share,
                        modifier = Modifier.weight(1f),
                        testTag = "pdf_ready_share_button"
                    )
                    AurevaButton(
                        text = "Save PDF",
                        onClick = { savePdfLauncher.launch(report.fileName) },
                        variant = AurevaButtonVariant.OUTLINE,
                        size = AurevaButtonSize.MEDIUM,
                        leadingIcon = Icons.Rounded.SaveAlt,
                        modifier = Modifier.weight(1f),
                        testTag = "pdf_ready_save_button"
                    )
                }
            }
        }
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .testTag("pdf_reports_screen"),
        contentPadding = PaddingValues(AurevaSpacing.md),
        verticalArrangement = Arrangement.spacedBy(AurevaSpacing.md)
    ) {
        item {
            EditorialPageHeader(
                eyebrow = "ANALYTICS & PDF STATEMENTS",
                title = "Reports & Growth",
                subtitle = "Generate Personal, Family, Business & Khata PDF statements with real growth insights",
                onBack = onBack,
                trailing = if (onOpenInteractiveAnalytics != null) {
                    {
                        AurevaButton(
                            text = "Analytics",
                            onClick = onOpenInteractiveAnalytics,
                            variant = AurevaButtonVariant.OUTLINE,
                            size = AurevaButtonSize.SMALL,
                            leadingIcon = Icons.Rounded.Visibility,
                            testTag = "reports_growth_open_analytics_button"
                        )
                    }
                } else null
            )
        }

        item {
            EditorialSectionHeader(eyebrow = "REPORT TYPE", title = "Choose Statement")
            EditorialLedgerSection {
                Column(modifier = Modifier.padding(AurevaSpacing.md), verticalArrangement = Arrangement.spacedBy(AurevaSpacing.sm)) {
                    AurevaFilterChips(
                        options = PdfReportType.entries.map { it.label },
                        selectedOption = reportType.label,
                        onSelect = { label ->
                            reportType = PdfReportType.entries.first { it.label == label }
                            generatedReport = null
                            statusNotice = null
                        }
                    )
                    Text(reportType.subtitle, style = MaterialTheme.typography.bodySmall, color = extended.textSecondary)
                }
            }
        }

        item {
            EditorialSectionHeader(eyebrow = "SCOPE", title = "Date Range & Currency")
            EditorialLedgerSection {
                Column(modifier = Modifier.padding(AurevaSpacing.md), verticalArrangement = Arrangement.spacedBy(AurevaSpacing.sm)) {
                    Text("Date Range", style = MaterialTheme.typography.titleSmall, color = extended.textPrimary)
                    AurevaFilterChips(
                        options = ExportDateRangePreset.entries.map { it.label },
                        selectedOption = dateRange.label,
                        onSelect = { label ->
                            dateRange = ExportDateRangePreset.entries.first { it.label == label }
                            generatedReport = null
                        }
                    )
                    Text("Report Currency (Mixed currencies are never silently combined)", style = MaterialTheme.typography.titleSmall, color = extended.textPrimary)
                    AurevaFilterChips(
                        options = currencies,
                        selectedOption = selectedCurrency,
                        onSelect = { code ->
                            selectedCurrency = code
                            generatedReport = null
                        }
                    )
                    if (reportType == PdfReportType.KHATA && snapshot.contacts.isNotEmpty()) {
                        Text("Khata Customer Filter", style = MaterialTheme.typography.titleSmall, color = extended.textPrimary)
                        val options = listOf("All Customers") + snapshot.contacts.map { it.fullName }
                        val currentLabel = snapshot.contacts.firstOrNull { it.id == selectedContactId }?.fullName ?: "All Customers"
                        AurevaFilterChips(
                            options = options,
                            selectedOption = currentLabel,
                            onSelect = { chosen ->
                                selectedContactId = if (chosen == "All Customers") null
                                else snapshot.contacts.firstOrNull { it.fullName == chosen }?.id
                                generatedReport = null
                            }
                        )
                    }
                }
            }
        }

        item {
            EditorialSectionHeader(eyebrow = "SECTIONS", title = "Customize Report Content")
            EditorialLedgerSection {
                Column(modifier = Modifier.padding(AurevaSpacing.md), verticalArrangement = Arrangement.spacedBy(AurevaSpacing.xs)) {
                    ReportToggleRow("Summary & KPI Cards", includeSummary) { includeSummary = it }
                    HorizontalDivider(color = extended.subtleBorder)
                    ReportToggleRow("Vector Charts & Category Breakdown", includeCharts) { includeCharts = it }
                    HorizontalDivider(color = extended.subtleBorder)
                    ReportToggleRow(
                        label = when (reportType) {
                            PdfReportType.BUSINESS -> "Bookkeeping Tax Summary & Invoices"
                            PdfReportType.FAMILY -> "Shared Splits, Goals & Obligations"
                            PdfReportType.KHATA -> "Customer Totals Breakdown"
                            PdfReportType.PERSONAL -> "Accounts, Savings Goals & Recurring"
                        },
                        checked = includeSecondary
                    ) { includeSecondary = it }
                    HorizontalDivider(color = extended.subtleBorder)
                    ReportToggleRow("Detailed Transaction History Table", includeDetails) { includeDetails = it }
                }
            }
        }

        item {
            AurevaButton(
                text = if (isGenerating) "Generating PDF Report..." else "Generate Branded PDF Report",
                onClick = { triggerPdfGeneration() },
                loading = isGenerating,
                enabled = !isGenerating,
                variant = AurevaButtonVariant.PRIMARY,
                size = AurevaButtonSize.MEDIUM,
                leadingIcon = Icons.Rounded.PictureAsPdf,
                modifier = Modifier.fillMaxWidth(),
                testTag = "pdf_generate_button"
            )
        }

        if (isGenerating) {
            item(key = "pdf_generating_progress") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 4.dp)
                        .testTag("pdf_generating_progress"),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        strokeWidth = 2.dp,
                        color = extended.brandEmerald
                    )
                    Spacer(modifier = Modifier.size(8.dp))
                    Text(
                        text = "Building vector charts & multi-page PDF statement...",
                        style = MaterialTheme.typography.bodySmall,
                        color = extended.textSecondary
                    )
                }
            }
        }

        if (!errorNotice.isNullOrBlank()) {
            item(key = "pdf_error_banner") {
                Column(verticalArrangement = Arrangement.spacedBy(AurevaSpacing.xs)) {
                    NoticeBanner(
                        title = "PDF Generation Issue",
                        message = errorNotice!!,
                        icon = Icons.Rounded.Info,
                        tone = StatusPillTone.DESTRUCTIVE,
                        modifier = Modifier.testTag("pdf_error_banner")
                    )
                    AurevaButton(
                        text = "Retry PDF Generation",
                        onClick = { triggerPdfGeneration() },
                        enabled = !isGenerating,
                        variant = AurevaButtonVariant.OUTLINE,
                        size = AurevaButtonSize.SMALL,
                        leadingIcon = Icons.Rounded.PictureAsPdf,
                        modifier = Modifier.fillMaxWidth(),
                        testTag = "pdf_retry_button"
                    )
                }
            }
        }

        if (generatedReport != null) {
            val report = generatedReport!!
            item {
                EditorialLedgerSection {
                    Column(
                        modifier = Modifier.padding(AurevaSpacing.md),
                        verticalArrangement = Arrangement.spacedBy(AurevaSpacing.sm)
                    ) {
                        Text(
                            text = "PDF Statement Ready: ${report.fileName}",
                            style = MaterialTheme.typography.titleSmall,
                            color = extended.brandEmerald,
                            modifier = Modifier.testTag("pdf_generated_status")
                        )
                        Text(
                            text = buildString {
                                append("${report.pageCount} page(s) • ${(report.pdfBytes.size / 1024).coerceAtLeast(1)} KB • ${report.totalRecordsIncluded} record(s) in ${report.currency}")
                                if (report.hasGrowthComparison) append(" • Includes Growth Comparison")
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = extended.textSecondary
                        )
                        if (!statusNotice.isNullOrBlank()) {
                            NoticeBanner(
                                title = "PDF Saved",
                                message = statusNotice.orEmpty(),
                                icon = Icons.Rounded.CheckCircle,
                                tone = StatusPillTone.EMERALD
                            )
                        }
                        AurevaButton(
                            text = "Preview / Open PDF",
                            onClick = { showPreviewDialog = true },
                            variant = AurevaButtonVariant.SECONDARY,
                            size = AurevaButtonSize.SMALL,
                            leadingIcon = Icons.Rounded.Visibility,
                            modifier = Modifier.fillMaxWidth(),
                            testTag = "pdf_preview_button"
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(AurevaSpacing.sm)
                        ) {
                            AurevaButton(
                                text = "Share PDF",
                                onClick = { shareGeneratedPdf(report) },
                                variant = AurevaButtonVariant.PRIMARY,
                                size = AurevaButtonSize.SMALL,
                                leadingIcon = Icons.Rounded.Share,
                                modifier = Modifier.weight(1f),
                                testTag = "pdf_share_button"
                            )
                            AurevaButton(
                                text = "Save PDF",
                                onClick = { savePdfLauncher.launch(report.fileName) },
                                variant = AurevaButtonVariant.OUTLINE,
                                size = AurevaButtonSize.SMALL,
                                leadingIcon = Icons.Rounded.SaveAlt,
                                modifier = Modifier.weight(1f),
                                testTag = "pdf_save_button"
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ReportToggleRow(
    label: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    val extended = LocalAurevaColors.current
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = extended.textPrimary,
            modifier = Modifier.weight(1f)
        )
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}
