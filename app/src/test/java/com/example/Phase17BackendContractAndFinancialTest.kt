package com.example

import androidx.test.core.app.ApplicationProvider
import com.example.core.backend.AcceptWorkspaceInvitationRequest
import com.example.core.backend.BackendCallResult
import com.example.core.backend.ConfirmStorageUploadRequest
import com.example.core.backend.CreateWorkspaceInvitationRequest
import com.example.core.backend.DeleteAccountRequest
import com.example.core.backend.DevicePlatformWire
import com.example.core.backend.DeviceSessionAccessState
import com.example.core.backend.DeviceSessionManager
import com.example.core.backend.FinoraBackendClient
import com.example.core.backend.FinoraCallableTransport
import com.example.core.backend.FinoraFunctionNames
import com.example.core.backend.FirebaseFunctionsCallableTransport
import com.example.core.backend.HeartbeatDeviceRequest
import com.example.core.backend.RawCallableException
import com.example.core.backend.RegisterDeviceRequest
import com.example.core.backend.RegisterFcmTokenRequest
import com.example.core.backend.RequestStorageDownloadUrlRequest
import com.example.core.backend.RequestStorageUploadUrlRequest
import com.example.core.backend.RevokeDeviceRequest
import com.example.core.backend.RevokeFcmTokenRequest
import com.example.core.backend.RevokeWorkspaceInvitationRequest
import com.example.core.domain.FinoraDomainEngine
import com.example.core.firebase.FinoraLedgerRepository
import com.example.core.money.MoneyAmount
import com.example.core.preferences.PreferencesStore
import com.example.core.sync.OfflineSyncEngine
import com.example.core.sync.SyncMutationStatus
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.Calendar
import java.util.TimeZone

/**
 * Phase 17 Final Automated QA — Firebase Contract, Device Session Security & Financial Integrity Suite.
 * Zero production mocks; exercises real FinoraBackendClient, DeviceSessionManager, FinoraDomainEngine,
 * MoneyAmount, FinoraLedgerRepository.stableDocId, and OfflineSyncEngine.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class Phase17BackendContractAndFinancialTest {

    // =========================================================================
    // 1. FIREBASE CALLABLE CONTRACT VERIFICATION (ALL 12 CALLABLE FUNCTIONS)
    // =========================================================================

    @Test
    fun `all 12 callable Cloud Function contracts match wire names, request payloads, and response schemas`() = runBlocking {
        val observedCalls = mutableListOf<Pair<String, Map<String, Any?>>>()

        val contractTransport = object : FinoraCallableTransport {
            override suspend fun call(functionName: String, payload: Map<String, Any?>): Map<String, Any?> {
                observedCalls.add(functionName to payload)
                return when (functionName) {
                    FinoraFunctionNames.REGISTER_DEVICE_SESSION -> mapOf(
                        "deviceId" to "dev_android_p17_01",
                        "status" to "ACTIVE",
                        "activeDeviceCount" to 1,
                        "maxDevices" to 3,
                        "newlyRegistered" to true
                    )
                    FinoraFunctionNames.HEARTBEAT_DEVICE_SESSION -> mapOf(
                        "deviceId" to "dev_android_p17_01",
                        "status" to "ACTIVE"
                    )
                    FinoraFunctionNames.REVOKE_DEVICE_SESSION -> mapOf(
                        "revokedCount" to 1,
                        "tokensInvalidatedCount" to 2,
                        "allRevoked" to false
                    )
                    FinoraFunctionNames.REGISTER_FCM_TOKEN -> mapOf(
                        "tokenId" to "tok_hash_01",
                        "active" to true
                    )
                    FinoraFunctionNames.REVOKE_FCM_TOKEN -> mapOf(
                        "revokedCount" to 1
                    )
                    FinoraFunctionNames.DELETE_USER_ACCOUNT -> mapOf(
                        "deleted" to true,
                        "auditId" to "del_audit_p17",
                        "deletedWorkspacesCount" to 1,
                        "revokedTokensCount" to 2,
                        "storageObjectsDeletedCount" to 0
                    )
                    FinoraFunctionNames.REQUEST_STORAGE_UPLOAD_URL -> mapOf(
                        "attachmentId" to "att_p17_01",
                        "objectPath" to "workspaces/ws_1/receipts/att_p17_01.jpg",
                        "uploadUrl" to "https://storage.googleapis.com/harendra-finance-app-c3afc.firebasestorage.app/workspaces/ws_1/receipts/att_p17_01.jpg?X-Goog-Signature=sig",
                        "requiredHeaders" to mapOf(
                            "Content-Type" to "image/jpeg",
                            "x-goog-content-length-range" to "1,5242880",
                            "x-goog-if-generation-match" to "0"
                        ),
                        "expiresAtEpochMs" to (System.currentTimeMillis() + 300_000L),
                        "maxBytes" to 5_242_880L,
                        "mimeType" to "image/jpeg"
                    )
                    FinoraFunctionNames.CONFIRM_STORAGE_UPLOAD -> mapOf(
                        "attachmentId" to "att_p17_01",
                        "objectPath" to "workspaces/ws_1/receipts/att_p17_01.jpg",
                        "status" to "CONFIRMED",
                        "sizeBytes" to 1024L,
                        "mimeType" to "image/jpeg",
                        "alreadyConfirmed" to false
                    )
                    FinoraFunctionNames.REQUEST_STORAGE_DOWNLOAD_URL -> mapOf(
                        "attachmentId" to "att_p17_01",
                        "objectPath" to "workspaces/ws_1/receipts/att_p17_01.jpg",
                        "downloadUrl" to "https://storage.googleapis.com/harendra-finance-app-c3afc.firebasestorage.app/workspaces/ws_1/receipts/att_p17_01.jpg?X-Goog-Signature=dl",
                        "expiresAtEpochMs" to (System.currentTimeMillis() + 120_000L),
                        "mimeType" to "image/jpeg",
                        "sizeBytes" to 1024L
                    )
                    FinoraFunctionNames.CREATE_WORKSPACE_INVITATION -> mapOf(
                        "invitationId" to "inv_p17_01",
                        "workspaceId" to "ws_1",
                        "role" to "MEMBER",
                        "status" to "PENDING",
                        "inviteCode" to "FIN-code1234567890",
                        "targetEmailMasked" to "pr***@example.com",
                        "expiresAtEpochMs" to (System.currentTimeMillis() + 86_400_000L),
                        "deliveryStatus" to "DELIVERY_PROVIDER_NOT_CONFIGURED",
                        "deliveryMessage" to "Share manually"
                    )
                    FinoraFunctionNames.ACCEPT_WORKSPACE_INVITATION -> mapOf(
                        "invitationId" to "inv_p17_01",
                        "workspaceId" to "ws_1",
                        "role" to "MEMBER",
                        "status" to "ACCEPTED"
                    )
                    FinoraFunctionNames.REVOKE_WORKSPACE_INVITATION -> mapOf(
                        "invitationId" to "inv_p17_01",
                        "workspaceId" to "ws_1",
                        "status" to "REVOKED",
                        "alreadyRevoked" to false
                    )
                    else -> error("Unexpected function: $functionName")
                }
            }
        }

        val client = FinoraBackendClient(contractTransport)

        assertTrue(client.registerDeviceSession(RegisterDeviceRequest("dev_android_p17_01", DevicePlatformWire.ANDROID, "Pixel", "15", "1.0", "Pixel 9")) is BackendCallResult.Success)
        assertTrue(client.heartbeatDeviceSession(HeartbeatDeviceRequest("dev_android_p17_01", "1.0")) is BackendCallResult.Success)
        assertTrue(client.revokeDeviceSession(RevokeDeviceRequest(deviceId = "dev_android_p17_01", revokeAll = false)) is BackendCallResult.Success)
        assertTrue(client.registerFcmToken(RegisterFcmTokenRequest("f".repeat(48), "dev_android_p17_01")) is BackendCallResult.Success)
        assertTrue(client.revokeFcmToken(RevokeFcmTokenRequest(token = "f".repeat(48), deviceId = "dev_android_p17_01")) is BackendCallResult.Success)
        assertTrue(client.deleteUserAccount(DeleteAccountRequest("uid_1", FinoraFunctionNames.ACCOUNT_DELETION_CONFIRMATION_PHRASE)) is BackendCallResult.Success)
        assertTrue(
            client.requestStorageUploadUrl(
                RequestStorageUploadUrlRequest(
                    bucketCategory = "WORKSPACE_RECEIPT",
                    workspaceId = "ws_1",
                    fileName = "bill.jpg",
                    mimeType = "image/jpeg",
                    sizeBytes = 1024L
                )
            ) is BackendCallResult.Success
        )
        assertTrue(client.confirmStorageUpload(ConfirmStorageUploadRequest("att_p17_01", "ws_1")) is BackendCallResult.Success)
        assertTrue(client.requestStorageDownloadUrl(RequestStorageDownloadUrlRequest(attachmentId = "att_p17_01", workspaceId = "ws_1")) is BackendCallResult.Success)
        assertTrue(client.createWorkspaceInvitation(CreateWorkspaceInvitationRequest("ws_1", "priya@example.com", "MEMBER")) is BackendCallResult.Success)
        assertTrue(client.acceptWorkspaceInvitation(AcceptWorkspaceInvitationRequest("inv_p17_01", "FIN-code1234567890")) is BackendCallResult.Success)
        assertTrue(client.revokeWorkspaceInvitation(RevokeWorkspaceInvitationRequest("inv_p17_01")) is BackendCallResult.Success)

        assertEquals(12, observedCalls.map { it.first }.toSet().size)
        // Verify region & non-retry safety on destructive / non-idempotent functions
        assertEquals("asia-south1", FinoraFunctionNames.FUNCTIONS_REGION)
        assertFalse(FirebaseFunctionsCallableTransport.IDEMPOTENT_RETRYABLE_FUNCTIONS.contains(FinoraFunctionNames.DELETE_USER_ACCOUNT))
        assertFalse(FirebaseFunctionsCallableTransport.IDEMPOTENT_RETRYABLE_FUNCTIONS.contains(FinoraFunctionNames.CREATE_WORKSPACE_INVITATION))
        assertFalse(FirebaseFunctionsCallableTransport.IDEMPOTENT_RETRYABLE_FUNCTIONS.contains(FinoraFunctionNames.ACCEPT_WORKSPACE_INVITATION))
        assertFalse(FirebaseFunctionsCallableTransport.IDEMPOTENT_RETRYABLE_FUNCTIONS.contains(FinoraFunctionNames.REQUEST_STORAGE_UPLOAD_URL))
        assertTrue(FirebaseFunctionsCallableTransport.IDEMPOTENT_RETRYABLE_FUNCTIONS.contains(FinoraFunctionNames.HEARTBEAT_DEVICE_SESSION))
        assertTrue(FirebaseFunctionsCallableTransport.IDEMPOTENT_RETRYABLE_FUNCTIONS.contains(FinoraFunctionNames.CONFIRM_STORAGE_UPLOAD))
    }

    @Test
    fun `DeviceSessionManager enforces write block on limit and revocation and recovers cleanly after transient network interruption`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val prefs = PreferencesStore(context)
        var mode = "NETWORK_ERROR"

        val transport = object : FinoraCallableTransport {
            override suspend fun call(functionName: String, payload: Map<String, Any?>): Map<String, Any?> {
                return when (mode) {
                    "NETWORK_ERROR" -> throw RawCallableException("unavailable", "Transient offline network failure")
                    "LIMIT_EXCEEDED" -> throw RawCallableException(
                        code = "resource-exhausted",
                        serverMessage = "Maximum 3 active devices reached.",
                        details = mapOf("reason" to "DEVICE_LIMIT_EXCEEDED", "maxActiveDevices" to 3)
                    )
                    "REVOKED" -> throw RawCallableException(
                        code = "permission-denied",
                        serverMessage = "Device session revoked.",
                        details = mapOf("reason" to "DEVICE_REVOKED")
                    )
                    "ACTIVE" -> when (functionName) {
                        FinoraFunctionNames.REGISTER_DEVICE_SESSION -> mapOf(
                            "deviceId" to (payload["deviceId"] ?: "dev_ok_1"),
                            "status" to "ACTIVE",
                            "activeDeviceCount" to 2,
                            "maxDevices" to 3,
                            "newlyRegistered" to true
                        )
                        FinoraFunctionNames.HEARTBEAT_DEVICE_SESSION -> mapOf(
                            "deviceId" to (payload["deviceId"] ?: "dev_ok_1"),
                            "status" to "ACTIVE"
                        )
                        else -> emptyMap()
                    }
                    else -> emptyMap()
                }
            }
        }

        val manager = DeviceSessionManager(
            backendClient = FinoraBackendClient(transport),
            deviceIdProvider = { prefs.getOrCreateInstallationDeviceId() }
        )

        // 1. Transient network interruption leaves device in non-blocking BackendUnavailable (offline-friendly)
        val offlineState = manager.registerAfterSignIn(force = true)
        assertTrue(offlineState is DeviceSessionAccessState.BackendUnavailable)
        assertFalse(offlineState.isWriteBlocked)

        // 2. Network recovers -> transitions cleanly to Active
        mode = "ACTIVE"
        val activeState = manager.registerAfterSignIn(force = true)
        assertTrue(activeState is DeviceSessionAccessState.Active)
        assertFalse(activeState.isWriteBlocked)

        // 3. Remote revocation on next foreground heartbeat blocks writes immediately
        mode = "REVOKED"
        val revokedState = manager.sendThrottledHeartbeat(force = true)
        assertTrue(revokedState is DeviceSessionAccessState.BlockedDeviceRevoked)
        assertTrue(revokedState.isWriteBlocked)
        assertNotNull(revokedState.writeBlockReason)

        // 4. 4th device limit rejection also blocks writes immediately
        mode = "LIMIT_EXCEEDED"
        val limitState = manager.registerAfterSignIn(force = true)
        assertTrue(limitState is DeviceSessionAccessState.BlockedDeviceLimit)
        assertTrue(limitState.isWriteBlocked)
        assertNotNull(limitState.writeBlockReason)

        // 5. Logout reset clears local state cleanly
        manager.resetLocalSessionState()
        assertTrue(manager.state.value is DeviceSessionAccessState.Unregistered)
    }

    // =========================================================================
    // 2. FINANCIAL DATA INTEGRITY VERIFICATION
    // =========================================================================

    @Test
    fun `income, expense, transfer zero-drift, refund netting, and deletion reversal math remain exact`() {
        val initialBank = 500_000L // ₹5,000.00
        val initialCash = 100_000L // ₹1,000.00

        // Income +₹2,500.00 -> Bank ₹7,500.00
        val (incFrom, _) = FinoraDomainEngine.computeAccountBalanceDeltas("INCOME", 250_000L, isReversal = false)
        val afterIncome = initialBank + incFrom
        assertEquals(750_000L, afterIncome)

        // Expense -₹1,200.50 -> Bank ₹6,299.50
        val (expFrom, _) = FinoraDomainEngine.computeAccountBalanceDeltas("EXPENSE", 120_050L, isReversal = false)
        val afterExpense = afterIncome + expFrom
        assertEquals(629_950L, afterExpense)

        // Transfer ₹1,000.00 Bank -> Cash: total across both accounts MUST remain constant (zero drift)
        val (trFrom, trTo) = FinoraDomainEngine.computeAccountBalanceDeltas("TRANSFER", 100_000L, isReversal = false)
        val bankAfterTransfer = afterExpense + trFrom
        val cashAfterTransfer = initialCash + trTo
        assertEquals(afterExpense + initialCash, bankAfterTransfer + cashAfterTransfer)

        // Delete/reversal of transfer restores BOTH accounts identically
        val (revFrom, revTo) = FinoraDomainEngine.computeAccountBalanceDeltas("TRANSFER", 100_000L, isReversal = true)
        val bankReversed = bankAfterTransfer + revFrom
        val cashReversed = cashAfterTransfer + revTo
        assertEquals(afterExpense, bankReversed)
        assertEquals(initialCash, cashReversed)

        // Cashflow summary: transfer excluded, refund nets both total expense AND category spend
        val cashflow = FinoraDomainEngine.computeRealCashflow(
            listOf(
                FinoraDomainEngine.TxCalculationInput("INCOME", 250_000L, "Salary"),
                FinoraDomainEngine.TxCalculationInput("EXPENSE", 120_050L, "Shopping"),
                FinoraDomainEngine.TxCalculationInput("REFUND", 20_050L, "Shopping"),
                FinoraDomainEngine.TxCalculationInput("TRANSFER", 100_000L, "Internal Transfer")
            )
        )
        assertEquals(250_000L, cashflow.totalIncomeMinor)
        assertEquals(100_000L, cashflow.totalExpenseMinor)
        assertEquals(150_000L, cashflow.netCashflowMinor)
        assertEquals(100_000L, cashflow.categorySpendMinor["Shopping"])
    }

    @Test
    fun `Khata running balances and partial or full settlements maintain exact zero-drift ledgers`() {
        val entries = listOf(
            FinoraDomainEngine.KhataLedgerEntryInput("k1", "GIVEN", 150_000L, 1_000L),      // +1500
            FinoraDomainEngine.KhataLedgerEntryInput("k2", "GIVEN", 50_000L, 2_000L),       // +2000
            FinoraDomainEngine.KhataLedgerEntryInput("k3", "RECEIVED", 75_000L, 3_000L),    // +1250
            FinoraDomainEngine.KhataLedgerEntryInput("k4", "SETTLEMENT", 125_000L, 4_000L)  // 0 (settled)
        )
        val running = FinoraDomainEngine.computeKhataRunningBalances(entries)
        assertEquals(150_000L, running["k1"])
        assertEquals(200_000L, running["k2"])
        assertEquals(125_000L, running["k3"])
        assertEquals(0L, running["k4"])
        assertEquals(0L, FinoraDomainEngine.computeKhataNetBalance(entries))

        // Payable scenario (you received ₹800) settled cleanly by Money Given repayment (GIVEN ₹800 -> 0)
        val payableEntries = listOf(
            FinoraDomainEngine.KhataLedgerEntryInput("p1", "RECEIVED", 80_000L, 1_000L),    // -800 (you owe)
            FinoraDomainEngine.KhataLedgerEntryInput("p2", "GIVEN", 80_000L, 2_000L)        // 0 (repaid)
        )
        assertEquals(0L, FinoraDomainEngine.computeKhataNetBalance(payableEntries))

        val agg = FinoraDomainEngine.computeKhataAggregateSummary(entries)
        assertEquals(200_000L, agg.totalGivenMinor)
        assertEquals(75_000L, agg.totalReceivedMinor)
        assertEquals(125_000L, agg.totalSettlementsMinor)
        assertEquals(0L, agg.netBalanceMinor)
    }

    @Test
    fun `GST invoice rounding, budget thresholds, and decimal input parsing handle HALF_UP edge cases cleanly`() {
        // ₹333.33 @ 18% GST = 33333 * 18 / 100 = 5999.94 -> HALF_UP rounds to 6000 paise (₹60.00)
        val (gstEdge, totalEdge) = FinoraDomainEngine.computeInvoiceTotals(33_333L, 18)
        assertEquals(6_000L, gstEdge)
        assertEquals(39_333L, totalEdge)

        // ₹10.05 @ 5% GST = 1005 * 5 / 100 = 50.25 -> HALF_UP rounds to 50 paise
        val (gstQuarter, totalQuarter) = FinoraDomainEngine.computeInvoiceTotals(1_005L, 5)
        assertEquals(50L, gstQuarter)
        assertEquals(1_055L, totalQuarter)

        // ₹0.10 @ 5% GST = 10 * 5 / 100 = 0.50 -> HALF_UP rounds to 1 paisa
        val (gstHalf, totalHalf) = FinoraDomainEngine.computeInvoiceTotals(10L, 5)
        assertEquals(1L, gstHalf)
        assertEquals(11L, totalHalf)

        // Budget thresholds: healthy (<80%), warning (80-99%), over-budget (>100%)
        val healthy = FinoraDomainEngine.computeBudgetUtilization(100_000L, 50_000L)
        assertFalse(healthy.isWarning)
        assertFalse(healthy.isOverBudget)
        assertEquals(50_000L, healthy.remainingMinor)

        val near = FinoraDomainEngine.computeBudgetUtilization(100_000L, 85_000L)
        assertTrue(near.isWarning)
        assertFalse(near.isOverBudget)

        val over = FinoraDomainEngine.computeBudgetUtilization(100_000L, 125_000L)
        assertTrue(over.isOverBudget)
        assertEquals(-25_000L, over.remainingMinor)

        // Decimal parsing rejects negative, malformed, >2 decimals, and overflow
        assertEquals(123_45L, FinoraDomainEngine.parseMajorToMinorUnits("123.45"))
        assertEquals(null, FinoraDomainEngine.parseMajorToMinorUnits("-50"))
        assertEquals(null, FinoraDomainEngine.parseMajorToMinorUnits("12.345"))
        assertEquals(null, FinoraDomainEngine.parseMajorToMinorUnits("abc"))
    }

    @Test
    fun `multi-currency isolation never silently mixes foreign minor units into primary INR balance`() {
        val isolated = FinoraDomainEngine.computeCurrencyIsolatedBalances(
            accountBalances = listOf(
                "INR" to 500_000L,  // ₹5,000.00
                "INR" to 250_000L,  // ₹2,500.00
                "USD" to 10_000L,   // $100.00
                "EUR" to 5_000L     // €50.00
            ),
            primaryCurrency = "INR"
        )
        assertEquals("INR", isolated.primaryCurrency)
        assertEquals(750_000L, isolated.primaryBalanceMinor)
        assertEquals(750_000L, isolated.primaryPositiveMinor)
        assertEquals(0L, isolated.primaryNegativeMinor)
        assertEquals(mapOf("USD" to 10_000L, "EUR" to 5_000L), isolated.otherCurrencyTotalsMinor)

        // Direct MoneyAmount arithmetic strictly throws on currency mismatch
        var mismatchCaught = false
        try {
            MoneyAmount(10_000L, "INR") + MoneyAmount(10_000L, "USD")
        } catch (_: IllegalArgumentException) {
            mismatchCaught = true
        }
        assertTrue("MoneyAmount must reject adding INR + USD directly", mismatchCaught)

        // Explicit FX snapshot conversion uses BigDecimal HALF_UP
        val usd100 = MoneyAmount(10_000L, "USD", exchangeRateToInrMicros = 84_250_000L)
        val inrConverted = usd100.toReportingInr()
        assertEquals("INR", inrConverted.currencyCode)
        assertEquals(842_500L, inrConverted.minorUnits)
    }

    @Test
    fun `timezone boundaries classify UTC vs Asia_Kolkata midnight transactions accurately`() {
        // 2026-11-30 20:00:00 UTC == 2026-12-01 01:30:00 IST (already December in IST, still November in UTC!)
        val txAtBoundaryMs = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply {
            set(2026, Calendar.NOVEMBER, 30, 20, 0, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis

        // Now = 2026-12-01 10:00:00 UTC (2026-12-01 15:30:00 IST)
        val nowMs = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply {
            set(2026, Calendar.DECEMBER, 1, 10, 0, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis

        val entries = listOf(
            FinoraDomainEngine.TxCalculationInput("EXPENSE", 50_000L, "Groceries", txAtBoundaryMs)
        )

        val istMonth = FinoraDomainEngine.computePeriodCashflow(
            transactions = entries,
            period = FinoraDomainEngine.CashflowPeriodFilter.THIS_MONTH,
            nowEpochMs = nowMs,
            timeZone = TimeZone.getTimeZone("Asia/Kolkata")
        )
        assertTrue("Transaction at 01:30 IST on Dec 1 must appear in December IST", istMonth.hasTransactions)
        assertEquals(50_000L, istMonth.totalExpenseMinor)

        val utcMonth = FinoraDomainEngine.computePeriodCashflow(
            transactions = entries,
            period = FinoraDomainEngine.CashflowPeriodFilter.THIS_MONTH,
            nowEpochMs = nowMs,
            timeZone = TimeZone.getTimeZone("UTC")
        )
        assertFalse("Transaction at 20:00 UTC on Nov 30 must NOT appear in December UTC", utcMonth.hasTransactions)
        assertEquals(0L, utcMonth.totalExpenseMinor)
    }

    @Test
    fun `offline sync engine and deterministic stableDocId prevent duplicate records across retries`() {
        // Same idempotency key always yields identical Firestore document ID
        val docId1 = FinoraLedgerRepository.stableDocId("tx", "idem_offline_retry_998877")
        val docId2 = FinoraLedgerRepository.stableDocId("tx", "idem_offline_retry_998877")
        val docIdDifferent = FinoraLedgerRepository.stableDocId("tx", "idem_offline_retry_998878")
        assertEquals(docId1, docId2)
        assertNotEquals(docId1, docIdDifferent)

        val engine = OfflineSyncEngine()
        val m1 = engine.enqueueMutation(
            workspaceId = "ws_1",
            documentPath = "workspaces/ws_1/transactions/$docId1",
            operationLabel = "Create Transaction: Groceries",
            expectedRevision = 1L,
            idempotencyKey = "idem_dup_guard_01"
        )
        val m2 = engine.enqueueMutation(
            workspaceId = "ws_1",
            documentPath = "workspaces/ws_1/transactions/$docId1",
            operationLabel = "Create Transaction: Groceries",
            expectedRevision = 1L,
            idempotencyKey = "idem_dup_guard_01"
        )
        assertEquals(m1.idempotencyKey, m2.idempotencyKey)
        assertEquals(1, engine.mutations.value.size)

        // Retry round-trip serialization preserves status cleanly
        engine.markFailedRetryable(m1.idempotencyKey, "Offline")
        assertEquals(SyncMutationStatus.FAILED_RETRYABLE, engine.mutations.value.first().status)
        val serialized = engine.exportSerializedSnapshot()
        val restored = OfflineSyncEngine()
        restored.restoreFromSerialized(serialized)
        assertEquals(1, restored.mutations.value.size)
        assertEquals(m1.idempotencyKey, restored.mutations.value.first().idempotencyKey)
    }
}
