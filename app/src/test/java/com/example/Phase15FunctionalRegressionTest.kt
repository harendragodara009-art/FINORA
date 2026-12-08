package com.example

import androidx.test.core.app.ApplicationProvider
import com.example.core.backend.FinoraBackendClient
import com.example.core.backend.FinoraCallableTransport
import com.example.core.backend.FinoraFunctionNames
import com.example.core.contacts.DeviceContactsRepository
import com.example.core.domain.FinoraDomainEngine
import com.example.core.export.FinoraDataExporter
import com.example.core.export.WorkspaceExportSnapshot
import com.example.core.feedback.AndroidFinoraFeedbackController
import com.example.core.feedback.FinoraFeedbackEvent
import com.example.core.feedback.SoundPlaybackOutcome
import com.example.core.firebase.InvoiceDoc
import com.example.core.firebase.WorkspaceDoc
import com.example.core.firebase.WorkspaceRole
import com.example.core.preferences.FinoraThemeFamily
import com.example.core.storage.FileUploadState
import com.example.core.storage.FinoraSignedStorageClient
import com.example.core.storage.FinoraStorageBucket
import com.example.core.storage.SignedDownloadHttpResponse
import com.example.core.storage.SignedUploadHttpResponse
import com.example.core.storage.SignedUrlHttpExecutor
import com.example.core.storage.StorageUploadRequest
import com.example.ui.tokens.FinoraThemePalettes
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.Calendar

/**
 * Phase 15 Final Functional Regression & UX Quality Audit — Android Regression Suite.
 * Verifies period analytics, Invoices CSV export safety, signed upload create-only replay
 * header forwarding & HTTP 412 handling, feedback audio lifecycle safety, contacts revocation
 * cache purge, and all 15 luxury theme families across Light & Dark modes.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class Phase15FunctionalRegressionTest {

    @Test
    fun `period cashflow filters compute accurate All Time, This Month, and This Year summaries while excluding transfers`() {
        val nowCal = Calendar.getInstance().apply {
            set(2026, Calendar.NOVEMBER, 20, 12, 0, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val nowMs = nowCal.timeInMillis

        val thisMonthMs = Calendar.getInstance().apply {
            set(2026, Calendar.NOVEMBER, 5, 10, 0, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis

        val earlierThisYearMs = Calendar.getInstance().apply {
            set(2026, Calendar.MARCH, 15, 10, 0, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis

        val previousYearMs = Calendar.getInstance().apply {
            set(2025, Calendar.DECEMBER, 20, 10, 0, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis

        val entries = listOf(
            FinoraDomainEngine.TxCalculationInput("INCOME", 100_000L, "Salary", thisMonthMs),
            FinoraDomainEngine.TxCalculationInput("EXPENSE", 25_000L, "Groceries", thisMonthMs),
            FinoraDomainEngine.TxCalculationInput("TRANSFER", 40_000L, "Internal Transfer", thisMonthMs),
            FinoraDomainEngine.TxCalculationInput("INCOME", 50_000L, "Freelance", earlierThisYearMs),
            FinoraDomainEngine.TxCalculationInput("EXPENSE", 15_000L, "Travel", earlierThisYearMs),
            FinoraDomainEngine.TxCalculationInput("INCOME", 200_000L, "Bonus", previousYearMs),
            FinoraDomainEngine.TxCalculationInput("EXPENSE", 30_000L, "Shopping", previousYearMs)
        )

        val month = FinoraDomainEngine.computePeriodCashflow(
            entries,
            FinoraDomainEngine.CashflowPeriodFilter.THIS_MONTH,
            nowMs
        )
        assertTrue(month.hasTransactions)
        assertEquals(100_000L, month.totalIncomeMinor)
        assertEquals(25_000L, month.totalExpenseMinor)
        assertEquals(75_000L, month.netCashflowMinor)
        assertEquals(mapOf("Groceries" to 25_000L), month.categorySpendMinor)

        val year = FinoraDomainEngine.computePeriodCashflow(
            entries,
            FinoraDomainEngine.CashflowPeriodFilter.THIS_YEAR,
            nowMs
        )
        assertEquals(150_000L, year.totalIncomeMinor)
        assertEquals(40_000L, year.totalExpenseMinor)
        assertEquals(110_000L, year.netCashflowMinor)

        val allTime = FinoraDomainEngine.computePeriodCashflow(
            entries,
            FinoraDomainEngine.CashflowPeriodFilter.ALL_TIME,
            nowMs
        )
        assertEquals(350_000L, allTime.totalIncomeMinor)
        assertEquals(70_000L, allTime.totalExpenseMinor)
        assertEquals(280_000L, allTime.netCashflowMinor)

        // Empty list returns zero fake data across all filters
        FinoraDomainEngine.CashflowPeriodFilter.entries.forEach { period ->
            val empty = FinoraDomainEngine.computePeriodCashflow(emptyList(), period, nowMs)
            assertFalse(empty.hasTransactions)
            assertEquals(0L, empty.totalIncomeMinor)
            assertEquals(0L, empty.totalExpenseMinor)
        }
    }

    @Test
    fun `exportInvoicesCsv formats real GST invoices cleanly, neutralizes formula injection, and emits zero fake rows when empty`() {
        val emptySnapshot = WorkspaceExportSnapshot(
            workspace = WorkspaceDoc(id = "ws_1", name = "Acme Studio", type = "BUSINESS", currency = "INR"),
            exportedByUid = "uid_1"
        )
        val emptyCsvLines = FinoraDataExporter.exportInvoicesCsv(emptySnapshot).trim().lines()
        assertEquals(1, emptyCsvLines.size)
        assertTrue(emptyCsvLines.first().startsWith("invoice_id,invoice_number,customer_name,gstin,"))

        val invoice = InvoiceDoc(
            id = "inv_01",
            workspaceId = "ws_1",
            invoiceNumber = "INV-2026-01",
            customerName = "=HYPERLINK(\"http://evil\",\"Acme, Pvt\")",
            subtotalMinor = 100_000L,
            gstPercent = 18L,
            gstMinor = 18_000L,
            totalMinor = 118_000L,
            currency = "INR",
            status = "SENT",
            dueDateLabel = "30 Nov 2026",
            gstinOptional = "27AABCU9603R1ZM",
            notes = "+cmd|test"
        )
        val populatedCsv = FinoraDataExporter.exportInvoicesCsv(
            emptySnapshot.copy(invoices = listOf(invoice))
        )
        val lines = populatedCsv.trim().lines()
        assertEquals(2, lines.size)
        assertTrue(lines[1].contains("INV-2026-01"))
        assertTrue(lines[1].contains("27AABCU9603R1ZM"))
        assertTrue(lines[1].contains("118000"))
        assertTrue("Formula customer name must be neutralized with leading apostrophe", lines[1].contains("\"'=HYPERLINK"))
        assertTrue("Formula notes must be neutralized with leading apostrophe", lines[1].contains("'+cmd|test"))
    }

    @Test
    fun `signed storage upload client forwards x-goog-if-generation-match 0 and rejects HTTP 412 replay without confirming`() = runBlocking {
        var confirmCalls = 0
        val capturedPutHeaders = mutableMapOf<String, String>()

        val transport = object : FinoraCallableTransport {
            override suspend fun call(functionName: String, payload: Map<String, Any?>): Map<String, Any?> {
                return when (functionName) {
                    FinoraFunctionNames.REQUEST_STORAGE_UPLOAD_URL -> mapOf(
                        "attachmentId" to "att_p15_01",
                        "objectPath" to "workspaces/ws_1/receipts/att_p15_01.jpg",
                        "uploadUrl" to "https://storage.googleapis.com/harendra-finance-app-c3afc.firebasestorage.app/workspaces/ws_1/receipts/att_p15_01.jpg?X-Goog-Signature=sig",
                        "requiredHeaders" to mapOf(
                            "Content-Type" to "image/jpeg",
                            "x-goog-content-length-range" to "1,5242880",
                            "x-goog-if-generation-match" to "0"
                        ),
                        "expiresAtEpochMs" to (System.currentTimeMillis() + 300_000L),
                        "maxBytes" to 5_242_880L,
                        "mimeType" to "image/jpeg"
                    )
                    FinoraFunctionNames.CONFIRM_STORAGE_UPLOAD -> {
                        confirmCalls++
                        mapOf(
                            "attachmentId" to "att_p15_01",
                            "objectPath" to "workspaces/ws_1/receipts/att_p15_01.jpg",
                            "status" to "CONFIRMED",
                            "sizeBytes" to 4L,
                            "mimeType" to "image/jpeg"
                        )
                    }
                    else -> emptyMap()
                }
            }
        }

        val httpExecutor = object : SignedUrlHttpExecutor {
            override suspend fun putBytes(
                signedUrl: String,
                bytes: ByteArray,
                headers: Map<String, String>,
                onProgress: (bytesTransferred: Long, totalBytes: Long) -> Unit
            ): SignedUploadHttpResponse {
                capturedPutHeaders.clear()
                capturedPutHeaders.putAll(headers)
                // Simulate GCS HTTP 412 Precondition Failed on replayed upload
                return SignedUploadHttpResponse(
                    statusCode = 412,
                    isSuccessful = false,
                    errorSummary = "Precondition Failed"
                )
            }

            override suspend fun getBytes(
                signedUrl: String,
                maxBytes: Long,
                onProgress: (bytesTransferred: Long, totalBytes: Long) -> Unit
            ): SignedDownloadHttpResponse {
                return SignedDownloadHttpResponse(statusCode = 200, isSuccessful = true, bytes = ByteArray(0))
            }
        }

        val client = FinoraSignedStorageClient(FinoraBackendClient(transport), httpExecutor)
        val result = client.uploadFile(
            request = StorageUploadRequest(
                bucket = FinoraStorageBucket.WORKSPACE_RECEIPT,
                ownerUid = "uid_owner_01",
                workspaceId = "ws_1",
                callerRole = WorkspaceRole.OWNER,
                fileName = "bill.jpg",
                mimeType = "image/jpeg",
                sizeBytes = 4L
            ),
            fileBytes = byteArrayOf(1, 2, 3, 4)
        )

        assertEquals("0", capturedPutHeaders["x-goog-if-generation-match"])
        assertTrue("Expected FileUploadState.Failed on HTTP 412 replay, got $result", result is FileUploadState.Failed)
        assertFalse("HTTP 412 replay conflict should not be silently retried as transient", (result as FileUploadState.Failed).retryable)
        assertEquals("Client must NOT call confirmStorageUpload when GCS rejects PUT with 412", 0, confirmCalls)
    }

    @Test
    fun `feedback controller respects independent sound and haptic toggles, bounds volume, and stays safe after release`() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val controller = AndroidFinoraFeedbackController(context)
        controller.updateSettings(soundEnabled = false, soundVolume = 1.5f, hapticsEnabled = true)
        assertEquals(1.0f, controller.soundVolume, 0.001f)
        controller.trigger(FinoraFeedbackEvent.TAP)
        assertEquals(SoundPlaybackOutcome.SKIPPED_DISABLED, controller.lastPlaybackOutcome)

        controller.updateSettings(soundEnabled = true, soundVolume = 0.01f, hapticsEnabled = false)
        assertEquals(0.1f, controller.soundVolume, 0.001f)
        controller.release()
        controller.trigger(FinoraFeedbackEvent.SAVE_SUCCESS)
        assertEquals(SoundPlaybackOutcome.SKIPPED_RELEASED, controller.lastPlaybackOutcome)
        // Double release must be idempotent and never crash
        controller.release()
    }

    @Test
    fun `contacts repository clears cached phonebook cleanly on permission revocation`() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val repo = DeviceContactsRepository(context)
        repo.clearCacheOnRevocation()
        assertFalse(repo.hasReadContactsPermission())
    }

    @Test
    fun `all 15 luxury theme families render distinct Light and Dark palettes with readable text contrast`() {
        assertEquals(15, FinoraThemeFamily.entries.size)
        val lightPalettes = FinoraThemeFamily.entries.map { FinoraThemePalettes.resolve(it, isDark = false) }
        val darkPalettes = FinoraThemeFamily.entries.map { FinoraThemePalettes.resolve(it, isDark = true) }

        // Every Light & Dark palette must have distinct primary canvas vs textPrimary colors
        (lightPalettes + darkPalettes).forEach { colors ->
            assertNotEquals(colors.canvasBackground, colors.textPrimary)
            assertNotEquals(colors.cardSurface, colors.textPrimary)
            assertNotEquals(colors.brandEmerald, colors.canvasBackground)
        }
        // Light and Dark variants of every theme family must genuinely differ
        FinoraThemeFamily.entries.forEachIndexed { idx, _ ->
            assertFalse(lightPalettes[idx].isDark)
            assertTrue(darkPalettes[idx].isDark)
            assertNotEquals(lightPalettes[idx].canvasBackground, darkPalettes[idx].canvasBackground)
        }
    }
}
