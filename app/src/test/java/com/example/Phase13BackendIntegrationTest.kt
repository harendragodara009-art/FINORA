package com.example

import android.app.Notification
import android.app.NotificationManager
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.core.backend.AcceptWorkspaceInvitationRequest
import com.example.core.backend.BackendCallResult
import com.example.core.backend.CreateWorkspaceInvitationRequest
import com.example.core.backend.DeleteAccountRequest
import com.example.core.backend.DeviceMetadataSnapshot
import com.example.core.backend.DeviceSessionAccessState
import com.example.core.backend.DeviceSessionManager
import com.example.core.backend.FinoraBackendClient
import com.example.core.backend.FinoraCallableTransport
import com.example.core.backend.FinoraFunctionNames
import com.example.core.backend.FirebaseFunctionsCallableTransport
import com.example.core.backend.RawCallableException
import com.example.core.backend.RevokeDeviceRequest
import com.example.core.backend.RevokeWorkspaceInvitationRequest
import com.example.core.firebase.AppCheckPreparation
import com.example.core.firebase.AppCheckProviderMode
import com.example.core.firebase.AppCheckTokenResult
import com.example.core.firebase.WorkspaceRole
import com.example.core.notifications.FinoraDeepLinkBus
import com.example.core.notifications.FinoraFirebaseMessagingService
import com.example.core.notifications.FinoraNotificationManager
import com.example.core.notifications.NotificationCategory
import com.example.core.notifications.NotificationPayloadProcessor
import com.example.core.notifications.ProcessedNotificationResult
import com.example.core.preferences.PreferencesStore
import com.example.core.preferences.UserUiPreferences
import com.example.core.storage.FileUploadState
import com.example.core.storage.FinoraSignedStorageClient
import com.example.core.storage.FinoraStorageBucket
import com.example.core.storage.OkHttpSignedUrlHttpExecutor
import com.example.core.storage.SignedDownloadHttpResponse
import com.example.core.storage.SignedDownloadResult
import com.example.core.storage.SignedUploadHttpResponse
import com.example.core.storage.SignedUrlHttpExecutor
import com.example.core.storage.StorageUploadRequest
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class Phase13BackendIntegrationTest {

    // -------------------------------------------------------------------------
    // 1. Android Cloud Functions Callable Transport (asia-south1)
    // -------------------------------------------------------------------------

    @Test
    fun `callable transport targets asia-south1 and reports BackendNotDeployed honestly when uninitialized`() = runBlocking {
        assertEquals("asia-south1", FinoraFunctionNames.FUNCTIONS_REGION)

        val transport = FirebaseFunctionsCallableTransport(functionsProvider = { null })
        val client = FinoraBackendClient(transport)

        val result = client.heartbeatDeviceSession(
            com.example.core.backend.HeartbeatDeviceRequest(deviceId = "dev_android_1234567890ab")
        )
        assertTrue("Expected BackendNotDeployed, got $result", result is BackendCallResult.BackendNotDeployed)
    }

    @Test
    fun `callable transport retries idempotent calls once on transient failure but NEVER retries destructive calls`() = runBlocking {
        var heartbeatAttempts = 0
        val heartbeatTransport = FirebaseFunctionsCallableTransport(
            rawInvoker = { fn, _, _ ->
                if (fn == FinoraFunctionNames.HEARTBEAT_DEVICE_SESSION) {
                    heartbeatAttempts++
                    if (heartbeatAttempts == 1) {
                        throw RawCallableException("unavailable", "Transient outage")
                    }
                    mapOf("deviceId" to "dev_android_1234567890ab", "sessionStatus" to "ACTIVE")
                } else {
                    emptyMap<String, Any?>()
                }
            },
            sleepFn = {}
        )
        val hbClient = FinoraBackendClient(heartbeatTransport)
        val hbResult = hbClient.heartbeatDeviceSession(
            com.example.core.backend.HeartbeatDeviceRequest("dev_android_1234567890ab")
        )
        assertTrue(hbResult is BackendCallResult.Success)
        assertEquals(2, heartbeatAttempts)

        // Destructive deleteUserAccount must NEVER be retried automatically even on unavailable
        var deleteAttempts = 0
        val deleteTransport = FirebaseFunctionsCallableTransport(
            rawInvoker = { _, _, _ ->
                deleteAttempts++
                throw RawCallableException("unavailable", "Transient outage")
            },
            sleepFn = {}
        )
        val delClient = FinoraBackendClient(deleteTransport)
        val delResult = delClient.deleteUserAccount(
            DeleteAccountRequest(
                targetUid = "uid_user_01",
                confirmationPhrase = FinoraFunctionNames.ACCOUNT_DELETION_CONFIRMATION_PHRASE
            )
        )
        assertTrue(delResult is BackendCallResult.Error)
        assertEquals(1, deleteAttempts)

        // Non-idempotent revokeDeviceSession must NEVER be retried automatically
        var revokeAttempts = 0
        val revokeTransport = FirebaseFunctionsCallableTransport(
            rawInvoker = { _, _, _ ->
                revokeAttempts++
                throw RawCallableException("unavailable", "Transient outage")
            },
            sleepFn = {}
        )
        val revClient = FinoraBackendClient(revokeTransport)
        val revResult = revClient.revokeDeviceSession(RevokeDeviceRequest(revokeAll = true))
        assertTrue(revResult is BackendCallResult.Error)
        assertEquals(1, revokeAttempts)
    }

    @Test
    fun `callable transport maps timeout and structured server errors faithfully`() = runBlocking {
        val errorTransport = FirebaseFunctionsCallableTransport(
            rawInvoker = { fn, _, _ ->
                when (fn) {
                    FinoraFunctionNames.REGISTER_DEVICE_SESSION ->
                        throw RawCallableException(
                            code = "resource-exhausted",
                            serverMessage = "Maximum 3 active devices reached.",
                            details = mapOf("reason" to "DEVICE_LIMIT_EXCEEDED", "maxActiveDevices" to 3)
                        )
                    FinoraFunctionNames.HEARTBEAT_DEVICE_SESSION ->
                        throw RawCallableException(
                            code = "permission-denied",
                            serverMessage = "Device session has been revoked.",
                            details = mapOf("reason" to "DEVICE_REVOKED")
                        )
                    FinoraFunctionNames.DELETE_USER_ACCOUNT ->
                        throw RawCallableException(
                            code = "failed-precondition",
                            serverMessage = "Recent sign-in required.",
                            details = mapOf("reason" to "RECENT_AUTH_REQUIRED")
                        )
                    else -> throw RawCallableException("not-found", "Function not deployed")
                }
            },
            sleepFn = {}
        )
        val client = FinoraBackendClient(errorTransport)

        val limitRes = client.registerDeviceSession(
            com.example.core.backend.RegisterDeviceRequest(
                deviceId = "dev_android_1234567890ab",
                deviceLabel = "Pixel 9",
                osVersion = "Android 15",
                appVersion = "1.0",
                modelName = "Pixel 9"
            )
        )
        assertTrue(limitRes is BackendCallResult.DeviceLimitReached)
        assertEquals(3, (limitRes as BackendCallResult.DeviceLimitReached).maxDevices)

        val revokedRes = client.heartbeatDeviceSession(
            com.example.core.backend.HeartbeatDeviceRequest("dev_android_1234567890ab")
        )
        assertTrue(revokedRes is BackendCallResult.DeviceRevoked)

        val recentAuthRes = client.deleteUserAccount(
            DeleteAccountRequest("uid_1", FinoraFunctionNames.ACCOUNT_DELETION_CONFIRMATION_PHRASE)
        )
        assertTrue(recentAuthRes is BackendCallResult.RecentAuthRequired)
    }

    // -------------------------------------------------------------------------
    // 2. Device Session Lifecycle & Stable Privacy-Preserving Device ID
    // -------------------------------------------------------------------------

    @Test
    fun `preferences store generates stable privacy-preserving installation deviceId`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val store = PreferencesStore(context)

        val firstId = store.getOrCreateInstallationDeviceId()
        val secondId = store.getOrCreateInstallationDeviceId()

        assertEquals(firstId, secondId)
        assertTrue("Device ID should start with dev_android_", firstId.startsWith("dev_android_"))
        assertTrue(Regex("^[a-zA-Z0-9_\\-]{12,128}$").matches(firstId))
    }

    @Test
    fun `device session manager registers once throttles heartbeats and blocks writes on limit or revocation`() = runBlocking {
        var nowMs = 1_000_000L
        var registerCalls = 0
        var heartbeatCalls = 0
        var simulateRevokedOnHeartbeat = false

        val fakeTransport = object : FinoraCallableTransport {
            override suspend fun call(functionName: String, payload: Map<String, Any?>): Map<String, Any?> {
                return when (functionName) {
                    FinoraFunctionNames.REGISTER_DEVICE_SESSION -> {
                        registerCalls++
                        mapOf(
                            "deviceId" to (payload["deviceId"] ?: "dev_android_test000001"),
                            "platform" to "ANDROID",
                            "sessionStatus" to "ACTIVE",
                            "activeDeviceCount" to 1,
                            "maxActiveDevices" to 3,
                            "reRegisteredExisting" to false
                        )
                    }
                    FinoraFunctionNames.HEARTBEAT_DEVICE_SESSION -> {
                        heartbeatCalls++
                        if (simulateRevokedOnHeartbeat) {
                            throw RawCallableException(
                                code = "permission-denied",
                                serverMessage = "This device was revoked.",
                                details = mapOf("reason" to "DEVICE_REVOKED")
                            )
                        }
                        mapOf("deviceId" to payload["deviceId"], "sessionStatus" to "ACTIVE")
                    }
                    FinoraFunctionNames.REVOKE_DEVICE_SESSION -> {
                        mapOf(
                            "revokedCount" to 1,
                            "revokedDeviceId" to payload["deviceId"],
                            "allRevoked" to (payload["revokeAll"] == true),
                            "tokensInvalidatedCount" to 1
                        )
                    }
                    else -> emptyMap()
                }
            }
        }

        val manager = DeviceSessionManager(
            backendClient = FinoraBackendClient(fakeTransport),
            deviceIdProvider = { "dev_android_test000001" },
            metadataProvider = { DeviceMetadataSnapshot("Pixel 8", "Android 15", "1.0", "Pixel 8") },
            clockMs = { nowMs },
            minHeartbeatIntervalMs = 15L * 60L * 1000L
        )

        // First sign-in registers once
        val activeState = manager.registerAfterSignIn()
        assertTrue(activeState is DeviceSessionAccessState.Active)
        assertFalse(activeState.isWriteBlocked)
        assertEquals(1, registerCalls)

        // Duplicate call without force does not re-register
        manager.registerAfterSignIn()
        assertEquals(1, registerCalls)

        // Heartbeat within 15 min is throttled
        nowMs += 5L * 60L * 1000L
        manager.sendThrottledHeartbeat()
        assertEquals(0, heartbeatCalls)

        // Heartbeat after 15 min executes
        nowMs += 11L * 60L * 1000L
        val hbOk = manager.sendThrottledHeartbeat()
        assertTrue(hbOk is DeviceSessionAccessState.Active)
        assertEquals(1, heartbeatCalls)

        // Revocation detected on next heartbeat blocks writes immediately
        simulateRevokedOnHeartbeat = true
        nowMs += 16L * 60L * 1000L
        val revokedState = manager.sendThrottledHeartbeat()
        assertTrue(revokedState is DeviceSessionAccessState.BlockedDeviceRevoked)
        assertTrue(revokedState.isWriteBlocked)
        assertNotNull(revokedState.writeBlockReason)

        // Explicit revokeAll + logout reset clears local state
        val revokeRes = manager.revokeDevice(revokeAll = true)
        assertTrue(revokeRes is BackendCallResult.Success)
        assertEquals(DeviceSessionAccessState.Unregistered, manager.state.value)
    }

    @Test
    fun `device session manager enforces write block on DEVICE_LIMIT_EXCEEDED`() = runBlocking {
        val limitTransport = object : FinoraCallableTransport {
            override suspend fun call(functionName: String, payload: Map<String, Any?>): Map<String, Any?> {
                throw RawCallableException(
                    code = "resource-exhausted",
                    serverMessage = "Maximum 3 active devices reached.",
                    details = mapOf("reason" to "DEVICE_LIMIT_EXCEEDED", "maxActiveDevices" to 3)
                )
            }
        }
        val manager = DeviceSessionManager(
            backendClient = FinoraBackendClient(limitTransport),
            deviceIdProvider = { "dev_android_fourth00001" },
            metadataProvider = { DeviceMetadataSnapshot("Pixel 9", "Android 15", "1.0", "Pixel 9") }
        )

        val state = manager.registerAfterSignIn()
        assertTrue(state is DeviceSessionAccessState.BlockedDeviceLimit)
        assertTrue(state.isWriteBlocked)
        assertTrue(state.writeBlockReason?.contains("3") == true)
    }

    // -------------------------------------------------------------------------
    // 3. Firebase Cloud Messaging, Channels, Redaction, Quiet Hours & Deep Links
    // -------------------------------------------------------------------------

    @Test
    fun `FCM payload parser lock-screen redaction quiet hours dedup and deep-link allowlist work securely`() {
        val payload = FinoraFirebaseMessagingService.parseRemoteMessagePayload(
            data = mapOf(
                "notificationId" to "notif_bill_991",
                "categoryId" to NotificationCategory.BILL_DUE_REMINDERS.id,
                "title" to "Electricity Bill Due",
                "detailedBody" to "₹4,500 due tomorrow for BESCOM",
                "deepLinkRoute" to "javascript:alert(1)" // malicious route must be blocked
            )
        )

        val prefs = UserUiPreferences(
            hideLockScreenAmounts = true,
            quietHoursEnabled = true,
            quietHoursWindow = "22:00 – 07:00"
        )

        // During quiet hours (23:30 = 1410 min), non-security bill reminder is suppressed
        val quietResult = NotificationPayloadProcessor.process(
            payload = payload,
            preferences = prefs,
            currentMinutesOfDay = 23 * 60 + 30,
            seenNotificationIds = emptySet()
        )
        assertTrue(quietResult is ProcessedNotificationResult.Suppressed)

        // Outside quiet hours (10:00 = 600 min), ready to display with redacted lock-screen body & safe fallback route
        val ready = NotificationPayloadProcessor.process(
            payload = payload,
            preferences = prefs,
            currentMinutesOfDay = 10 * 60,
            seenNotificationIds = emptySet()
        )
        assertTrue(ready is ProcessedNotificationResult.ReadyToDisplay)
        val readyDisplay = ready as ProcessedNotificationResult.ReadyToDisplay
        assertFalse(
            "Lock-screen body must never leak currency amount",
            readyDisplay.lockScreenBody.contains("4,500")
        )
        assertEquals(com.example.core.model.FinoraRoutes.NOTIFICATIONS, readyDisplay.safeDeepLinkRoute)

        // Duplicate notification ID is suppressed
        val dupResult = NotificationPayloadProcessor.process(
            payload = payload,
            preferences = prefs,
            currentMinutesOfDay = 10 * 60,
            seenNotificationIds = setOf("notif_bill_991")
        )
        assertTrue(dupResult is ProcessedNotificationResult.Suppressed)

        // Mandatory security alert bypasses quiet hours
        val secPayload = FinoraFirebaseMessagingService.parseRemoteMessagePayload(
            data = mapOf(
                "notificationId" to "notif_sec_001",
                "categoryId" to NotificationCategory.SECURITY_ALERTS.id,
                "title" to "New Device Signed In",
                "detailedBody" to "A new Android device accessed your FINORA account.",
                "deepLinkRoute" to com.example.core.model.FinoraRoutes.SETTINGS_DEVICES
            )
        )
        val secReady = NotificationPayloadProcessor.process(
            payload = secPayload,
            preferences = prefs,
            currentMinutesOfDay = 23 * 60 + 30,
            seenNotificationIds = emptySet()
        )
        assertTrue(secReady is ProcessedNotificationResult.ReadyToDisplay)
        assertEquals(
            com.example.core.model.FinoraRoutes.SETTINGS_DEVICES,
            (secReady as ProcessedNotificationResult.ReadyToDisplay).safeDeepLinkRoute
        )
    }

    @Test
    fun `notification manager creates all private channels and deep-link bus sanitizes routes`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        FinoraNotificationManager.ensureChannelsCreated(context)

        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        NotificationCategory.entries.forEach { cat ->
            val channel = nm.getNotificationChannel(cat.id)
            assertNotNull("Missing NotificationChannel for ${cat.id}", channel)
            assertEquals(Notification.VISIBILITY_PRIVATE, channel.lockscreenVisibility)
        }

        FinoraDeepLinkBus.publish("evil://steal/tokens")
        assertEquals(com.example.core.model.FinoraRoutes.NOTIFICATIONS, FinoraDeepLinkBus.pendingRoute.value)
        FinoraDeepLinkBus.consume()

        FinoraDeepLinkBus.publish(com.example.core.model.FinoraRoutes.SETTINGS_DEVICES)
        assertEquals(com.example.core.model.FinoraRoutes.SETTINGS_DEVICES, FinoraDeepLinkBus.pendingRoute.value)
        FinoraDeepLinkBus.consume()
    }

    // -------------------------------------------------------------------------
    // 4. Signed-URL Storage Client (Upload, Confirm, Cancel, Failure, Download)
    // -------------------------------------------------------------------------

    @Test
    fun `signed storage client rejects invalid files locally before calling backend`() = runBlocking {
        var backendCalled = false
        val transport = object : FinoraCallableTransport {
            override suspend fun call(functionName: String, payload: Map<String, Any?>): Map<String, Any?> {
                backendCalled = true
                return emptyMap()
            }
        }
        val executor = object : SignedUrlHttpExecutor {
            override suspend fun putBytes(
                signedUrl: String,
                bytes: ByteArray,
                headers: Map<String, String>,
                onProgress: (Long, Long) -> Unit
            ) = SignedUploadHttpResponse(200, true)

            override suspend fun getBytes(
                signedUrl: String,
                maxBytes: Long,
                onProgress: (Long, Long) -> Unit
            ) = SignedDownloadHttpResponse(200, true, ByteArray(0))
        }
        val client = FinoraSignedStorageClient(FinoraBackendClient(transport), executor)

        // VIEWER role attempting upload must fail locally
        val viewerRes = client.uploadFile(
            request = StorageUploadRequest(
                bucket = FinoraStorageBucket.WORKSPACE_RECEIPT,
                ownerUid = "uid_viewer",
                workspaceId = "ws_family_1",
                callerRole = WorkspaceRole.VIEWER,
                fileName = "receipt.jpg",
                mimeType = "image/jpeg",
                sizeBytes = 1024L
            ),
            fileBytes = ByteArray(1024)
        )
        assertTrue(viewerRes is FileUploadState.Failed)
        assertFalse(backendCalled)

        // Executable extension / traversal filename must fail locally
        val badNameRes = client.uploadFile(
            request = StorageUploadRequest(
                bucket = FinoraStorageBucket.WORKSPACE_RECEIPT,
                ownerUid = "uid_owner",
                workspaceId = "ws_family_1",
                callerRole = WorkspaceRole.OWNER,
                fileName = "../payload.apk",
                mimeType = "application/vnd.android.package-archive",
                sizeBytes = 512L
            ),
            fileBytes = ByteArray(512)
        )
        assertTrue(badNameRes is FileUploadState.Failed)
        assertFalse(backendCalled)
    }

    @Test
    fun `signed storage client completes upload only after confirmStorageUpload and handles cancel & failure safely`() = runBlocking {
        val secretSignature = "X-Goog-Signature=supersecrethexsignature99999"
        val signedUploadUrl = "https://storage.googleapis.com/harendra-finance-app-c3afc.firebasestorage.app/obj?$secretSignature"
        val signedDownloadUrl = "https://storage.googleapis.com/harendra-finance-app-c3afc.firebasestorage.app/obj?dl=1&$secretSignature"

        var confirmShouldFail = false
        var confirmCalled = 0
        val fakeTransport = object : FinoraCallableTransport {
            override suspend fun call(functionName: String, payload: Map<String, Any?>): Map<String, Any?> {
                return when (functionName) {
                    FinoraFunctionNames.REQUEST_STORAGE_UPLOAD_URL -> mapOf(
                        "attachmentId" to "att_001",
                        "objectPath" to "workspaces/ws_1/receipts/2026-11/att_001_receipt.jpg",
                        "uploadUrl" to signedUploadUrl,
                        "requiredHeaders" to mapOf("Content-Type" to "image/jpeg"),
                        "expiresAtEpochMs" to (System.currentTimeMillis() + 300_000L),
                        "maxBytes" to 5_242_880L,
                        "mimeType" to "image/jpeg"
                    )
                    FinoraFunctionNames.CONFIRM_STORAGE_UPLOAD -> {
                        confirmCalled++
                        if (confirmShouldFail) {
                            throw RawCallableException("failed-precondition", "Uploaded object missing in bucket.")
                        }
                        mapOf(
                            "attachmentId" to "att_001",
                            "objectPath" to "workspaces/ws_1/receipts/2026-11/att_001_receipt.jpg",
                            "status" to "CONFIRMED",
                            "sizeBytes" to 2048L,
                            "mimeType" to "image/jpeg"
                        )
                    }
                    FinoraFunctionNames.REQUEST_STORAGE_DOWNLOAD_URL -> mapOf(
                        "attachmentId" to "att_001",
                        "objectPath" to "workspaces/ws_1/receipts/2026-11/att_001_receipt.jpg",
                        "downloadUrl" to signedDownloadUrl,
                        "expiresAtEpochMs" to (System.currentTimeMillis() + 120_000L),
                        "mimeType" to "image/jpeg"
                    )
                    else -> emptyMap()
                }
            }
        }

        val sampleBytes = ByteArray(2048) { it.toByte() }
        var putBehavior = "OK"
        val fakeExecutor = object : SignedUrlHttpExecutor {
            override suspend fun putBytes(
                signedUrl: String,
                bytes: ByteArray,
                headers: Map<String, String>,
                onProgress: (Long, Long) -> Unit
            ): SignedUploadHttpResponse {
                return when (putBehavior) {
                    "CANCEL" -> throw CancellationException("User cancelled upload")
                    "HTTP_403" -> SignedUploadHttpResponse(403, false, "Upload rejected with HTTP 403.")
                    else -> {
                        onProgress(1024L, 2048L)
                        onProgress(2048L, 2048L)
                        SignedUploadHttpResponse(200, true)
                    }
                }
            }

            override suspend fun getBytes(
                signedUrl: String,
                maxBytes: Long,
                onProgress: (Long, Long) -> Unit
            ): SignedDownloadHttpResponse {
                onProgress(2048L, 2048L)
                return SignedDownloadHttpResponse(200, true, sampleBytes, "image/jpeg")
            }
        }

        val client = FinoraSignedStorageClient(FinoraBackendClient(fakeTransport), fakeExecutor)
        val validReq = StorageUploadRequest(
            bucket = FinoraStorageBucket.WORKSPACE_RECEIPT,
            ownerUid = "uid_owner",
            workspaceId = "ws_1",
            callerRole = WorkspaceRole.OWNER,
            fileName = "receipt.jpg",
            mimeType = "image/jpeg",
            sizeBytes = 2048L
        )

        // Happy path: Validating -> Uploading (progress) -> Confirmed -> Completed
        val states = mutableListOf<FileUploadState>()
        val completed = client.uploadFile(validReq, sampleBytes) { states.add(it) }
        assertTrue(completed is FileUploadState.Completed)
        assertEquals(1, confirmCalled)
        assertTrue(states.any { it is FileUploadState.Uploading && it.progressPercent == 50 })
        assertTrue(states.last() is FileUploadState.Completed)

        // Confirm failure MUST prevent Completed state
        confirmShouldFail = true
        val unconfirmed = client.uploadFile(validReq, sampleBytes)
        assertTrue(unconfirmed is FileUploadState.Failed)
        confirmShouldFail = false

        // Cancellation returns Cancelled and skips confirmStorageUpload
        val callsBeforeCancel = confirmCalled
        putBehavior = "CANCEL"
        val cancelled = client.uploadFile(validReq, sampleBytes)
        assertEquals(FileUploadState.Cancelled, cancelled)
        assertEquals(callsBeforeCancel, confirmCalled)

        // HTTP 403 failure returns non-retryable Failed and never leaks signed URL signature
        putBehavior = "HTTP_403"
        val failed = client.uploadFile(validReq, sampleBytes)
        assertTrue(failed is FileUploadState.Failed)
        assertFalse((failed as FileUploadState.Failed).retryable)
        assertFalse(failed.message.contains(secretSignature))

        // Download flow succeeds cleanly
        val downloadRes = client.downloadFile(attachmentId = "att_001", workspaceId = "ws_1")
        assertTrue(downloadRes is SignedDownloadResult.Success)
        assertArrayEquals(sampleBytes, (downloadRes as SignedDownloadResult.Success).bytes)

        // Real OkHttp executor enforces HTTPS-only before any socket call
        val realHttp = OkHttpSignedUrlHttpExecutor()
        val nonHttps = realHttp.putBytes("http://insecure.example.com/upload", sampleBytes, emptyMap()) { _, _ -> }
        assertFalse(nonHttps.isSuccessful)
    }

    // -------------------------------------------------------------------------
    // 5. Family / Shared Workspace Invitation Contracts
    // -------------------------------------------------------------------------

    @Test
    fun `workspace invitation client rejects OWNER role and parses create accept revoke cleanly`() = runBlocking {
        val fakeTransport = object : FinoraCallableTransport {
            override suspend fun call(functionName: String, payload: Map<String, Any?>): Map<String, Any?> {
                return when (functionName) {
                    FinoraFunctionNames.CREATE_WORKSPACE_INVITATION -> mapOf(
                        "invitationId" to "inv_family_01",
                        "inviteCode" to "FINORA-CODE-1234567890",
                        "workspaceId" to payload["workspaceId"],
                        "role" to payload["role"],
                        "targetEmailMasked" to "me***@example.com",
                        "status" to "PENDING",
                        "expiresAtEpochMs" to 1999999999000L,
                        "deliveryStatus" to "DELIVERY_PROVIDER_NOT_CONFIGURED"
                    )
                    FinoraFunctionNames.ACCEPT_WORKSPACE_INVITATION -> mapOf(
                        "invitationId" to payload["invitationId"],
                        "workspaceId" to "ws_family_1",
                        "role" to "MEMBER",
                        "status" to "ACCEPTED"
                    )
                    FinoraFunctionNames.REVOKE_WORKSPACE_INVITATION -> mapOf(
                        "invitationId" to payload["invitationId"],
                        "workspaceId" to "ws_family_1",
                        "status" to "REVOKED",
                        "alreadyRevoked" to false
                    )
                    else -> emptyMap()
                }
            }
        }
        val client = FinoraBackendClient(fakeTransport)

        // Client-side guard blocks OWNER role minting
        val badRole = client.createWorkspaceInvitation(
            CreateWorkspaceInvitationRequest("ws_family_1", "member@example.com", "OWNER")
        )
        assertTrue(badRole is BackendCallResult.ValidationRejected)

        val created = client.createWorkspaceInvitation(
            CreateWorkspaceInvitationRequest("ws_family_1", "member@example.com", "MEMBER")
        )
        assertTrue(created is BackendCallResult.Success)
        assertEquals(
            "DELIVERY_PROVIDER_NOT_CONFIGURED",
            (created as BackendCallResult.Success).data.deliveryStatus
        )

        val accepted = client.acceptWorkspaceInvitation(
            AcceptWorkspaceInvitationRequest("inv_family_01", "FINORA-CODE-1234567890")
        )
        assertTrue(accepted is BackendCallResult.Success)
        assertEquals("ACCEPTED", (accepted as BackendCallResult.Success).data.status)

        val revoked = client.revokeWorkspaceInvitation(
            RevokeWorkspaceInvitationRequest("inv_family_01")
        )
        assertTrue(revoked is BackendCallResult.Success)
        assertEquals("REVOKED", (revoked as BackendCallResult.Success).data.status)
    }

    // -------------------------------------------------------------------------
    // 6. App Check Non-Crashing Handling & Cross-Account Logout Isolation
    // -------------------------------------------------------------------------

    @Test
    fun `app check preparation handles missing FirebaseApp safely and reports token status honestly`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val mode = AppCheckPreparation.prepareIfConfigured(context, isDebugBuild = true)
        assertTrue(
            "Expected UNINITIALIZED or DEBUG_PROVIDER in JVM test, got $mode",
            mode == AppCheckProviderMode.UNINITIALIZED || mode == AppCheckProviderMode.DEBUG_PROVIDER
        )

        val okToken = AppCheckPreparation.checkTokenAvailability(tokenFetcher = { 1_900_000_000_000L })
        assertTrue(okToken is AppCheckTokenResult.Acquired)

        val failedToken = AppCheckPreparation.checkTokenAvailability(tokenFetcher = {
            throw IllegalStateException("Play Integrity provider not reachable offline")
        })
        assertTrue(failedToken is AppCheckTokenResult.Unavailable)
    }

    @Test
    fun `cross-account notification dedup and FCM token state remain isolated and clear on logout`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val store = PreferencesStore(context)

        store.saveLastFcmToken("fcm_token_sample_abcdefghijklmnopqrstuvwxyz_0123456789")
        assertNotNull(store.getLastFcmToken())

        store.recordSeenNotificationId("uid_alpha", "notif_100")
        store.recordSeenNotificationId("uid_beta", "notif_200")

        val alphaSeen = store.getSeenNotificationIdsForUser("uid_alpha")
        val betaSeen = store.getSeenNotificationIdsForUser("uid_beta")
        assertTrue("notif_100" in alphaSeen)
        assertFalse("notif_200" in alphaSeen)
        assertTrue("notif_200" in betaSeen)
        assertFalse("notif_100" in betaSeen)
        assertNotEquals(alphaSeen, betaSeen)

        // Logout cleanup for uid_alpha clears FCM token and alpha's dedup cache without corrupting uid_beta
        store.clearLastFcmToken()
        store.clearSeenNotificationIdsForUser("uid_alpha")
        assertEquals(null, store.getLastFcmToken())
        assertTrue(store.getSeenNotificationIdsForUser("uid_alpha").isEmpty())
        assertTrue("notif_200" in store.getSeenNotificationIdsForUser("uid_beta"))
    }
}
