package com.example

import com.example.core.backend.BackendCallResult
import com.example.core.backend.DeleteAccountRequest
import com.example.core.backend.DevicePlatformWire
import com.example.core.backend.FinoraBackendClient
import com.example.core.backend.FinoraCallableTransport
import com.example.core.backend.FinoraFunctionNames
import com.example.core.backend.HeartbeatDeviceRequest
import com.example.core.backend.RawCallableException
import com.example.core.backend.RegisterDeviceRequest
import com.example.core.backend.RegisterFcmTokenRequest
import com.example.core.backend.RevokeDeviceRequest
import com.example.core.backend.RevokeFcmTokenRequest
import com.example.core.export.FinoraDataExporter
import com.example.core.export.WorkspaceExportSnapshot
import com.example.core.firebase.AccountDoc
import com.example.core.firebase.KhataEntryDoc
import com.example.core.firebase.TransactionDoc
import com.example.core.firebase.WorkspaceContactDoc
import com.example.core.firebase.WorkspaceDoc
import com.example.core.firebase.WorkspaceRole
import com.example.core.model.FinoraRoutes
import com.example.core.notifications.IncomingNotificationPayload
import com.example.core.notifications.NotificationCategory
import com.example.core.notifications.NotificationPayloadProcessor
import com.example.core.notifications.ProcessedNotificationResult
import com.example.core.preferences.UserUiPreferences
import com.example.core.storage.FileUploadState
import com.example.core.storage.FinoraStorageBucket
import com.example.core.storage.StorageFileValidator
import com.example.core.storage.StorageUploadRequest
import com.example.core.storage.StorageValidationResult
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Deployment-independent contract tests covering:
 * - Phase 4 Cloud Functions Android Client Contracts (3-device cap, revocation, FCM tokens, account deletion)
 * - Notification payload validation, deep-link route allowlist, lock-screen redaction, quiet hours, dedup
 * - Firebase Storage Rules client-side validator (all 5 buckets, MIME, size caps, RBAC, traversal, upload state)
 * - Real-data JSON & RFC-4180 CSV exporter with spreadsheet formula-injection neutralization.
 */
class BackendContractsAndStorageTest {

    // --- 1. Cloud Functions Android Client Contracts ---

    @Test
    fun `default undeployed transport honestly reports BackendNotDeployed and never fakes success`() = runBlocking {
        val client = FinoraBackendClient() // Default UndeployedFinoraCallableTransport

        val regResult = client.registerDeviceSession(
            RegisterDeviceRequest(
                deviceLabel = "Pixel 9",
                osVersion = "Android 15",
                appVersion = "1.0.0",
                modelName = "Pixel 9"
            )
        )
        assertTrue(regResult is BackendCallResult.BackendNotDeployed)
        assertEquals(
            FinoraFunctionNames.REGISTER_DEVICE_SESSION,
            (regResult as BackendCallResult.BackendNotDeployed).functionName
        )

        val delResult = client.deleteUserAccount(
            DeleteAccountRequest(
                targetUid = "uid_123",
                confirmationPhrase = FinoraFunctionNames.ACCOUNT_DELETION_CONFIRMATION_PHRASE
            )
        )
        assertTrue(delResult is BackendCallResult.BackendNotDeployed)
        assertEquals(
            FinoraFunctionNames.DELETE_USER_ACCOUNT,
            (delResult as BackendCallResult.BackendNotDeployed).functionName
        )
    }

    @Test
    fun `device registry contracts parse success, 4th-device limit, revocation, and validation`() = runBlocking {
        val transport = object : FinoraCallableTransport {
            override suspend fun call(functionName: String, payload: Map<String, Any?>): Map<String, Any?> {
                return when (functionName) {
                    FinoraFunctionNames.REGISTER_DEVICE_SESSION -> {
                        if (payload["deviceLabel"] == "Fourth Phone") {
                            throw RawCallableException(
                                code = "resource-exhausted",
                                serverMessage = "Maximum of 3 active devices reached.",
                                details = mapOf("reason" to "DEVICE_LIMIT_EXCEEDED", "maxActiveDevices" to 3)
                            )
                        }
                        mapOf(
                            "deviceId" to "dev_android_12345678",
                            "platform" to "ANDROID",
                            "sessionStatus" to "ACTIVE",
                            "activeDeviceCount" to 2,
                            "maxActiveDevices" to 3,
                            "reRegisteredExisting" to false
                        )
                    }
                    FinoraFunctionNames.HEARTBEAT_DEVICE_SESSION -> {
                        if (payload["deviceId"] == "dev_revoked_123456") {
                            throw RawCallableException(
                                code = "permission-denied",
                                serverMessage = "This device session has been revoked.",
                                details = mapOf("reason" to "DEVICE_REVOKED")
                            )
                        }
                        mapOf("deviceId" to payload["deviceId"], "sessionStatus" to "ACTIVE")
                    }
                    FinoraFunctionNames.REVOKE_DEVICE_SESSION -> mapOf(
                        "revokedCount" to 1,
                        "revokedDeviceId" to payload["deviceId"],
                        "allRevoked" to false,
                        "tokensInvalidatedCount" to 2
                    )
                    else -> emptyMap()
                }
            }
        }
        val client = FinoraBackendClient(transport)

        // Successful registration
        val ok = client.registerDeviceSession(
            RegisterDeviceRequest(deviceLabel = "Pixel 9", osVersion = "15", appVersion = "1.0", modelName = "Pixel")
        )
        assertTrue(ok is BackendCallResult.Success)
        val okData = (ok as BackendCallResult.Success).data
        assertEquals("dev_android_12345678", okData.deviceId)
        assertEquals(2, okData.activeDeviceCount)
        assertEquals(DevicePlatformWire.ANDROID, okData.platform)

        // 4th device rejected cleanly
        val limitHit = client.registerDeviceSession(
            RegisterDeviceRequest(deviceLabel = "Fourth Phone", osVersion = "15", appVersion = "1.0", modelName = "Phone")
        )
        assertTrue(limitHit is BackendCallResult.DeviceLimitReached)
        assertEquals(3, (limitHit as BackendCallResult.DeviceLimitReached).maxDevices)

        // Revoked device heartbeat rejected cleanly
        val revokedBeat = client.heartbeatDeviceSession(HeartbeatDeviceRequest(deviceId = "dev_revoked_123456"))
        assertTrue(revokedBeat is BackendCallResult.DeviceRevoked)

        // Device revocation response
        val revoked = client.revokeDeviceSession(RevokeDeviceRequest(deviceId = "dev_android_12345678"))
        assertTrue(revoked is BackendCallResult.Success)
        assertEquals(2, (revoked as BackendCallResult.Success).data.tokensInvalidatedCount)

        // Client-side validation rejects malformed short deviceId without calling server
        val invalid = client.heartbeatDeviceSession(HeartbeatDeviceRequest(deviceId = "short"))
        assertTrue(invalid is BackendCallResult.ValidationRejected)
    }

    @Test
    fun `fcm token and account deletion contracts enforce validation and map server errors`() = runBlocking {
        val transport = object : FinoraCallableTransport {
            override suspend fun call(functionName: String, payload: Map<String, Any?>): Map<String, Any?> {
                return when (functionName) {
                    FinoraFunctionNames.REGISTER_FCM_TOKEN -> mapOf(
                        "tokenHash" to "sha256_hash_abc",
                        "deviceId" to payload["deviceId"],
                        "status" to "ACTIVE"
                    )
                    FinoraFunctionNames.REVOKE_FCM_TOKEN -> mapOf("revokedCount" to 1)
                    FinoraFunctionNames.DELETE_USER_ACCOUNT -> when (payload["targetUid"]) {
                        "uid_stale_auth" -> throw RawCallableException(
                            code = "failed-precondition",
                            serverMessage = "Please re-authenticate before deleting your account.",
                            details = mapOf("reason" to "RECENT_AUTH_REQUIRED")
                        )
                        "uid_shared_owner" -> throw RawCallableException(
                            code = "failed-precondition",
                            serverMessage = "Transfer ownership of shared workspaces first.",
                            details = mapOf(
                                "reason" to "SHARED_WORKSPACE_OWNERSHIP_TRANSFER_REQUIRED",
                                "workspaceIds" to listOf("ws_fam_1", "ws_biz_2")
                            )
                        )
                        else -> mapOf(
                            "deleted" to true,
                            "auditId" to "del_audit_99",
                            "deletedSoloWorkspacesCount" to 1,
                            "transferredWorkspacesCount" to 1,
                            "leftSharedWorkspacesCount" to 0,
                            "revokedDevicesCount" to 2,
                            "revokedTokensCount" to 2,
                            "deletedStorageFilesCount" to 4
                        )
                    }
                    else -> emptyMap()
                }
            }
        }
        val client = FinoraBackendClient(transport)

        // FCM validation rejects tiny fake token
        assertTrue(
            client.registerFcmToken(RegisterFcmTokenRequest("tiny", "dev_android_12345678"))
                is BackendCallResult.ValidationRejected
        )

        val fcmOk = client.registerFcmToken(
            RegisterFcmTokenRequest(
                token = "fcm_valid_registration_token_sample_1234567890",
                deviceId = "dev_android_12345678"
            )
        )
        assertTrue(fcmOk is BackendCallResult.Success)
        assertEquals("sha256_hash_abc", (fcmOk as BackendCallResult.Success).data.tokenHash)

        val fcmRevoke = client.revokeFcmToken(RevokeFcmTokenRequest(deviceId = "dev_android_12345678"))
        assertTrue(fcmRevoke is BackendCallResult.Success)
        assertEquals(1, (fcmRevoke as BackendCallResult.Success).data.revokedCount)

        // Account deletion wrong phrase blocked client-side
        assertTrue(
            client.deleteUserAccount(DeleteAccountRequest("uid_1", "DELETE"))
                is BackendCallResult.ValidationRejected
        )

        // Stale auth mapped to RecentAuthRequired
        assertTrue(
            client.deleteUserAccount(
                DeleteAccountRequest("uid_stale_auth", FinoraFunctionNames.ACCOUNT_DELETION_CONFIRMATION_PHRASE)
            ) is BackendCallResult.RecentAuthRequired
        )

        // Shared workspace ownership transfer mapped accurately
        val transferReq = client.deleteUserAccount(
            DeleteAccountRequest("uid_shared_owner", FinoraFunctionNames.ACCOUNT_DELETION_CONFIRMATION_PHRASE)
        )
        assertTrue(transferReq is BackendCallResult.SharedWorkspaceTransferRequired)
        assertEquals(
            listOf("ws_fam_1", "ws_biz_2"),
            (transferReq as BackendCallResult.SharedWorkspaceTransferRequired).workspaceIds
        )

        // Successful cascaded deletion response
        val deleted = client.deleteUserAccount(
            DeleteAccountRequest("uid_ok", FinoraFunctionNames.ACCOUNT_DELETION_CONFIRMATION_PHRASE)
        )
        assertTrue(deleted is BackendCallResult.Success)
        val summary = (deleted as BackendCallResult.Success).data
        assertTrue(summary.deleted)
        assertEquals("del_audit_99", summary.auditId)
        assertEquals(4, summary.deletedStorageFilesCount)
    }

    @Test
    fun `Phase 12 wire parity maps exact Cloud Functions v2 payloads and error prefixes without misclassification`() = runBlocking {
        val transport = object : FinoraCallableTransport {
            override suspend fun call(functionName: String, payload: Map<String, Any?>): Map<String, Any?> {
                return when (functionName) {
                    FinoraFunctionNames.REGISTER_FCM_TOKEN -> mapOf(
                        "tokenId" to "sha256_token_id_from_v2_server",
                        "deviceId" to payload["deviceId"],
                        "active" to true
                    )
                    FinoraFunctionNames.HEARTBEAT_DEVICE_SESSION -> when (payload["deviceId"]) {
                        "dev_unregistered_1234" -> throw RawCallableException(
                            code = "not-found",
                            serverMessage = "DEVICE_NOT_REGISTERED: Device session is not registered.",
                            details = mapOf("reason" to "DEVICE_NOT_REGISTERED")
                        )
                        else -> mapOf("status" to "ACTIVE", "deviceId" to payload["deviceId"])
                    }
                    FinoraFunctionNames.DELETE_USER_ACCOUNT -> when (payload["targetUid"]) {
                        "uid_msg_only_stale" -> throw RawCallableException(
                            code = "failed-precondition",
                            serverMessage = "RECENT_AUTH_REQUIRED: Please sign in again recently before permanently deleting your account."
                        )
                        "uid_msg_only_transfer" -> throw RawCallableException(
                            code = "failed-precondition",
                            serverMessage = "SHARED_WORKSPACE_OWNERSHIP_TRANSFER_REQUIRED: Transfer ownership first."
                        )
                        else -> emptyMap()
                    }
                    else -> emptyMap()
                }
            }
        }
        val client = FinoraBackendClient(transport)

        // 25-char token rejected client-side (matching server 32-char minimum)
        assertTrue(
            client.registerFcmToken(
                RegisterFcmTokenRequest("fcm_too_short_25_chars_ab", "dev_android_12345678")
            ) is BackendCallResult.ValidationRejected
        )

        // Exact server { tokenId, deviceId, active } response parses cleanly
        val fcmRes = client.registerFcmToken(
            RegisterFcmTokenRequest(
                token = "fcm_valid_32_plus_char_token_1234567890abcdef",
                deviceId = "dev_android_12345678"
            )
        )
        assertTrue(fcmRes is BackendCallResult.Success)
        val fcmData = (fcmRes as BackendCallResult.Success).data
        assertEquals("sha256_token_id_from_v2_server", fcmData.tokenHash)
        assertEquals("ACTIVE", fcmData.status)

        // Exact server { status, deviceId } heartbeat response parses cleanly
        val hbOk = client.heartbeatDeviceSession(HeartbeatDeviceRequest("dev_android_12345678"))
        assertTrue(hbOk is BackendCallResult.Success)
        assertEquals("ACTIVE", (hbOk as BackendCallResult.Success).data.sessionStatus)

        // DEVICE_NOT_REGISTERED (not-found) must NOT be misclassified as BackendNotDeployed
        val hbMissing = client.heartbeatDeviceSession(HeartbeatDeviceRequest("dev_unregistered_1234"))
        assertTrue(hbMissing is BackendCallResult.Error)
        assertEquals("device_not_registered", (hbMissing as BackendCallResult.Error).code)

        // Message-prefix fallback maps RECENT_AUTH_REQUIRED and SHARED_WORKSPACE_OWNERSHIP_TRANSFER_REQUIRED
        assertTrue(
            client.deleteUserAccount(
                DeleteAccountRequest("uid_msg_only_stale", FinoraFunctionNames.ACCOUNT_DELETION_CONFIRMATION_PHRASE)
            ) is BackendCallResult.RecentAuthRequired
        )
        assertTrue(
            client.deleteUserAccount(
                DeleteAccountRequest("uid_msg_only_transfer", FinoraFunctionNames.ACCOUNT_DELETION_CONFIRMATION_PHRASE)
            ) is BackendCallResult.SharedWorkspaceTransferRequired
        )
    }

    // --- 2. Notification Payload Processor ---

    @Test
    fun `notification processor validates payloads, redacts amounts, allowlists routes, and enforces quiet hours`() {
        val prefs = UserUiPreferences(
            hideLockScreenAmounts = true,
            quietHoursEnabled = true,
            quietHoursWindow = "22:00 – 07:00",
            disabledNotificationIds = setOf(NotificationCategory.SAVINGS_GOAL_UPDATES.id)
        )

        // Malformed payload rejected cleanly without crash
        assertTrue(
            NotificationPayloadProcessor.process(
                IncomingNotificationPayload(null, "bill_reminders", "Title", "Body"),
                prefs,
                currentMinutesOfDay = 10 * 60
            ) is ProcessedNotificationResult.RejectedInvalidPayload
        )

        // Valid daytime payload redacts currency amounts on lock screen & allowlists dynamic route
        val daytime = NotificationPayloadProcessor.process(
            IncomingNotificationPayload(
                notificationId = "notif_01",
                categoryId = NotificationCategory.BILL_DUE_REMINDERS.id,
                title = "Electricity Bill Due",
                detailedBody = "Payment of ₹4,250.50 is due tomorrow.",
                deepLinkRoute = "personal/transactions/tx_99"
            ),
            prefs,
            currentMinutesOfDay = 14 * 60 // 14:00
        )
        assertTrue(daytime is ProcessedNotificationResult.ReadyToDisplay)
        val ready = daytime as ProcessedNotificationResult.ReadyToDisplay
        assertTrue(ready.inAppBody.contains("₹4,250.50"))
        assertFalse(ready.lockScreenBody.contains("4,250.50"))
        assertTrue(ready.lockScreenBody.contains("•••"))
        assertEquals("personal/transactions/tx_99", ready.safeDeepLinkRoute)

        // Injected / unknown deep-link route falls back safely to NOTIFICATIONS
        assertEquals(
            FinoraRoutes.NOTIFICATIONS,
            NotificationPayloadProcessor.resolveSafeDeepLink("javascript://evil/alert")
        )
        assertEquals(
            FinoraRoutes.NOTIFICATIONS,
            NotificationPayloadProcessor.resolveSafeDeepLink("personal/transactions/../../etc/passwd")
        )

        // Disabled category is suppressed
        val disabled = NotificationPayloadProcessor.process(
            IncomingNotificationPayload("notif_02", NotificationCategory.SAVINGS_GOAL_UPDATES.id, "Goal!", "Saved $500.00"),
            prefs,
            currentMinutesOfDay = 14 * 60
        )
        assertTrue(disabled is ProcessedNotificationResult.Suppressed)
        assertEquals("CATEGORY_DISABLED", (disabled as ProcessedNotificationResult.Suppressed).reason)

        // Overnight quiet hours suppresses non-security alert at 23:30 and 02:15
        val quietSuppressed = NotificationPayloadProcessor.process(
            IncomingNotificationPayload("notif_03", NotificationCategory.UDHAR_PAYMENT_REMINDERS.id, "Udhar", "₹500 due"),
            prefs,
            currentMinutesOfDay = 23 * 60 + 30
        )
        assertTrue(quietSuppressed is ProcessedNotificationResult.Suppressed)
        assertEquals("QUIET_HOURS_ACTIVE", (quietSuppressed as ProcessedNotificationResult.Suppressed).reason)

        // Mandatory SECURITY_ALERTS ALWAYS bypass quiet hours & category disables
        val securityBypass = NotificationPayloadProcessor.process(
            IncomingNotificationPayload("notif_sec_01", NotificationCategory.SECURITY_ALERTS.id, "New Login", "Device added"),
            prefs.copy(disabledNotificationIds = setOf(NotificationCategory.SECURITY_ALERTS.id)),
            currentMinutesOfDay = 2 * 60 + 15
        )
        assertTrue(securityBypass is ProcessedNotificationResult.ReadyToDisplay)

        // Duplicate notification ID suppressed cleanly
        val dup = NotificationPayloadProcessor.process(
            IncomingNotificationPayload("notif_01", NotificationCategory.BILL_DUE_REMINDERS.id, "Bill", "Due"),
            prefs,
            currentMinutesOfDay = 14 * 60,
            seenNotificationIds = setOf("notif_01")
        )
        assertTrue(dup is ProcessedNotificationResult.Suppressed)
        assertEquals("DUPLICATE_NOTIFICATION_ID", (dup as ProcessedNotificationResult.Suppressed).reason)
    }

    // --- 3. Firebase Storage File Validator (1:1 mirror of /storage.rules) ---

    @Test
    fun `storage validator enforces bucket size caps, MIME allowlists, dangerous filenames, and RBAC`() {
        // Valid 2MB profile image passes
        val validAvatar = StorageFileValidator.validateUpload(
            StorageUploadRequest(
                bucket = FinoraStorageBucket.USER_PROFILE,
                ownerUid = "uid_123",
                fileName = "avatar_2026.webp",
                mimeType = "image/webp",
                sizeBytes = 2L * 1024L * 1024L
            )
        )
        assertTrue(validAvatar is StorageValidationResult.Valid)
        assertEquals("users/uid_123/profile/avatar_2026.webp", (validAvatar as StorageValidationResult.Valid).storagePath)

        // 2MB + 1 byte fails
        val oversizedAvatar = StorageFileValidator.validateUpload(
            StorageUploadRequest(
                bucket = FinoraStorageBucket.USER_PROFILE,
                ownerUid = "uid_123",
                fileName = "avatar.png",
                mimeType = "image/png",
                sizeBytes = 2L * 1024L * 1024L + 1L
            )
        )
        assertTrue(oversizedAvatar is StorageValidationResult.Invalid)
        assertEquals("FILE_TOO_LARGE", (oversizedAvatar as StorageValidationResult.Invalid).code)

        // Blocked extensions (.apk, .svg, .exe, .html) & path traversal rejected
        listOf("payload.apk", "xss.svg", "malware.exe", "../secret.pdf", "a/b.png").forEach { badName ->
            val res = StorageFileValidator.validateUpload(
                StorageUploadRequest(
                    bucket = FinoraStorageBucket.WORKSPACE_RECEIPT,
                    ownerUid = "uid_123",
                    workspaceId = "ws_1",
                    callerRole = WorkspaceRole.OWNER,
                    fileName = badName,
                    mimeType = "application/pdf",
                    sizeBytes = 1024L
                )
            )
            assertTrue("Expected $badName to be rejected", res is StorageValidationResult.Invalid)
            assertEquals("UNSAFE_FILENAME", (res as StorageValidationResult.Invalid).code)
        }

        // VIEWER role cannot upload workspace receipts
        val viewerBlocked = StorageFileValidator.validateUpload(
            StorageUploadRequest(
                bucket = FinoraStorageBucket.WORKSPACE_RECEIPT,
                ownerUid = "uid_123",
                workspaceId = "ws_1",
                callerRole = WorkspaceRole.VIEWER,
                fileName = "receipt_01.pdf",
                mimeType = "application/pdf",
                sizeBytes = 2048L
            )
        )
        assertTrue(viewerBlocked is StorageValidationResult.Invalid)
        assertEquals("FORBIDDEN_ROLE", (viewerBlocked as StorageValidationResult.Invalid).code)

        // MEMBER blocked on BUSINESS_DOCUMENT (OWNER/ADMIN only)
        val memberBizBlocked = StorageFileValidator.validateUpload(
            StorageUploadRequest(
                bucket = FinoraStorageBucket.BUSINESS_DOCUMENT,
                ownerUid = "uid_123",
                workspaceId = "ws_biz",
                callerRole = WorkspaceRole.MEMBER,
                fileName = "ledger_2026.csv",
                mimeType = "text/csv",
                sizeBytes = 4096L
            )
        )
        assertTrue(memberBizBlocked is StorageValidationResult.Invalid)
        assertEquals("FORBIDDEN_ROLE", (memberBizBlocked as StorageValidationResult.Invalid).code)

        // ADMIN allowed on BUSINESS_DOCUMENT & invoice attachment path validated
        val adminBizOk = StorageFileValidator.validateUpload(
            StorageUploadRequest(
                bucket = FinoraStorageBucket.BUSINESS_DOCUMENT,
                ownerUid = "uid_123",
                workspaceId = "ws_biz",
                callerRole = WorkspaceRole.ADMIN,
                fileName = "ledger_2026.csv",
                mimeType = "text/csv",
                sizeBytes = 4096L
            )
        )
        assertEquals(
            StorageValidationResult.Valid("workspaces/ws_biz/businessDocs/ledger_2026.csv"),
            adminBizOk
        )

        val invOk = StorageFileValidator.validateUpload(
            StorageUploadRequest(
                bucket = FinoraStorageBucket.INVOICE_ATTACHMENT,
                ownerUid = "uid_123",
                workspaceId = "ws_biz",
                invoiceId = "inv_42",
                callerRole = WorkspaceRole.MEMBER,
                fileName = "invoice_42.pdf",
                mimeType = "application/pdf",
                sizeBytes = 50_000L
            )
        )
        assertEquals(
            StorageValidationResult.Valid("workspaces/ws_biz/invoices/inv_42/invoice_42.pdf"),
            invOk
        )

        // Delete RBAC + Upload progress state machine
        assertTrue(StorageFileValidator.canDeleteFile(FinoraStorageBucket.USER_PROFILE, null, isOwnerOfProfile = true))
        assertFalse(StorageFileValidator.canDeleteFile(FinoraStorageBucket.USER_PROFILE, null, isOwnerOfProfile = false))
        assertTrue(StorageFileValidator.canDeleteFile(FinoraStorageBucket.WORKSPACE_RECEIPT, WorkspaceRole.ADMIN, false))
        assertFalse(StorageFileValidator.canDeleteFile(FinoraStorageBucket.WORKSPACE_RECEIPT, WorkspaceRole.MEMBER, false))
        assertEquals(50, FileUploadState.Uploading(500L, 1000L).progressPercent)
        assertEquals(0, FileUploadState.Uploading(0L, 0L).progressPercent)
    }

    // --- 4. Real-Data JSON & RFC-4180 CSV Exporter ---

    @Test
    fun `exporter handles empty workspaces honestly and neutralizes CSV formula injection`() {
        val emptySnapshot = WorkspaceExportSnapshot(
            workspace = WorkspaceDoc(id = "ws_empty", name = "My Personal Space", type = "PERSONAL", currency = "INR"),
            exportedByUid = "uid_test",
            exportedAtEpochMs = 1_700_000_000_000L
        )
        assertEquals(0, emptySnapshot.totalRecords)
        val emptyJson = FinoraDataExporter.exportWorkspaceJson(emptySnapshot)
        assertTrue(emptyJson.contains("\"format\": \"finora_workspace_export_v1\""))
        assertTrue(emptyJson.contains("\"accounts\": 0"))
        assertTrue(emptyJson.contains("\"transactions\": []"))

        val emptyCsvLines = FinoraDataExporter.exportTransactionsCsv(emptySnapshot).trim().lines()
        assertEquals(1, emptyCsvLines.size) // Header row only — zero fake rows

        // Populated export with dangerous spreadsheet formulas and commas/quotes
        val populated = emptySnapshot.copy(
            accounts = listOf(AccountDoc(id = "acc_1", name = "HDFC, \"Primary\"", accountType = "BANK", currency = "INR", balanceMinor = 50000L, openingBalanceMinor = 50000L)),
            transactions = listOf(
                TransactionDoc(
                    id = "tx_1",
                    kind = "EXPENSE",
                    title = "=CMD|' /C calc'!A0",
                    category = "Groceries & Essentials",
                    accountId = "acc_1",
                    amountMinor = 12550L,
                    currency = "INR",
                    dateEpochMs = 1_700_000_000_000L,
                    notes = "+100, \"quoted\""
                )
            ),
            contacts = listOf(WorkspaceContactDoc(id = "ct_1", fullName = "Ramesh Kirana")),
            khataEntries = listOf(
                KhataEntryDoc(
                    id = "kh_1",
                    contactId = "ct_1",
                    direction = "GIVEN",
                    amountMinor = 25000L,
                    currency = "INR",
                    dateEpochMs = 1_700_000_000_000L,
                    note = "@SUM(A1:A5)"
                )
            )
        )
        val txCsv = FinoraDataExporter.exportTransactionsCsv(populated)
        assertTrue(txCsv.contains("'=CMD|' /C calc'!A0"))
        assertTrue(txCsv.contains("\"'+100, \"\"quoted\"\"\""))
        assertTrue(txCsv.contains("2023-11-14T22:13:20Z"))

        val khataCsv = FinoraDataExporter.exportKhataCsv(populated)
        assertTrue(khataCsv.contains("Ramesh Kirana"))
        assertTrue(khataCsv.contains("'@SUM(A1:A5)"))

        val json = FinoraDataExporter.exportWorkspaceJson(populated)
        assertTrue(json.contains("\"accounts\": 1"))
        assertTrue(json.contains("\"transactions\": 1"))
        assertTrue(json.contains("HDFC, \\\"Primary\\\""))
    }
}
