package com.example

import com.example.core.backend.AcceptWorkspaceInvitationRequest
import com.example.core.backend.BackendCallResult
import com.example.core.backend.FinoraBackendClient
import com.example.core.backend.FinoraCallableTransport
import com.example.core.backend.FinoraFunctionNames
import com.example.core.backend.HeartbeatDeviceRequest
import com.example.core.backend.RawCallableException
import com.example.core.backend.RequestStorageDownloadUrlRequest
import com.example.core.firebase.AppCheckPreparation
import com.example.core.notifications.FinoraFirebaseMessagingService
import com.example.core.notifications.NotificationPayloadProcessor
import com.example.core.storage.OkHttpSignedUrlHttpExecutor
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.security.MessageDigest

/**
 * Phase 14 Independent Security Audit — Android Adversarial Regression Tests.
 * Covers all code-level client security fixes verified locally without backend deployment.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class Phase14SecurityAuditTest {

    @Test
    fun `backend error mapping never misclassifies invitation revocation as DeviceRevoked or domain 404 as BackendNotDeployed`() = runBlocking {
        val transport = object : FinoraCallableTransport {
            override suspend fun call(functionName: String, payload: Map<String, Any?>): Map<String, Any?> {
                return when (functionName) {
                    FinoraFunctionNames.ACCEPT_WORKSPACE_INVITATION -> when (payload["invitationId"]) {
                        "inv_revoked" -> throw RawCallableException(
                            code = "failed-precondition",
                            serverMessage = "Invitation cannot be accepted (status is REVOKED)."
                        )
                        "inv_missing" -> throw RawCallableException(
                            code = "not-found",
                            serverMessage = "Workspace invitation not found.",
                            details = mapOf("reason" to "INVITATION_NOT_FOUND")
                        )
                        else -> emptyMap()
                    }
                    FinoraFunctionNames.REQUEST_STORAGE_DOWNLOAD_URL -> throw RawCallableException(
                        code = "not-found",
                        serverMessage = "Attachment not found.",
                        details = mapOf("reason" to "ATTACHMENT_NOT_FOUND")
                    )
                    FinoraFunctionNames.HEARTBEAT_DEVICE_SESSION -> when (payload["deviceId"]) {
                        "dev_revoked_000001" -> throw RawCallableException(
                            code = "permission-denied",
                            serverMessage = "DEVICE_REVOKED: This device session has been revoked.",
                            details = mapOf("reason" to "DEVICE_REVOKED")
                        )
                        else -> throw RawCallableException(
                            code = "not-found",
                            serverMessage = "NOT_FOUND"
                        )
                    }
                    else -> emptyMap()
                }
            }
        }
        val client = FinoraBackendClient(transport)

        // Invitation REVOKED error must map to Error, NEVER DeviceRevoked!
        val revInv = client.acceptWorkspaceInvitation(
            AcceptWorkspaceInvitationRequest("inv_revoked", "FIN-1234567890abcdef")
        )
        assertTrue("Expected Error, got $revInv", revInv is BackendCallResult.Error)
        assertEquals("failed-precondition", (revInv as BackendCallResult.Error).code)

        // Domain not-found with reason=INVITATION_NOT_FOUND must map to Error("not-found"), NEVER BackendNotDeployed!
        val missingInv = client.acceptWorkspaceInvitation(
            AcceptWorkspaceInvitationRequest("inv_missing", "FIN-1234567890abcdef")
        )
        assertTrue("Expected Error, got $missingInv", missingInv is BackendCallResult.Error)
        assertEquals("not-found", (missingInv as BackendCallResult.Error).code)

        // Attachment not-found must map to Error("not-found"), NEVER BackendNotDeployed!
        val missingAtt = client.requestStorageDownloadUrl(
            RequestStorageDownloadUrlRequest(attachmentId = "att_missing", workspaceId = "ws_1")
        )
        assertTrue("Expected Error, got $missingAtt", missingAtt is BackendCallResult.Error)
        assertEquals("not-found", (missingAtt as BackendCallResult.Error).code)

        // True DEVICE_REVOKED still maps cleanly to DeviceRevoked
        val trueRevoked = client.heartbeatDeviceSession(HeartbeatDeviceRequest("dev_revoked_000001"))
        assertTrue(trueRevoked is BackendCallResult.DeviceRevoked)

        // Bare undeployed Cloud Function 404 (no reason, no domain entity message) still maps to BackendNotDeployed
        val undeployed = client.heartbeatDeviceSession(HeartbeatDeviceRequest("dev_undeployed_0001"))
        assertTrue(undeployed is BackendCallResult.BackendNotDeployed)
    }

    @Test
    fun `signed URL executor strictly allowlists HTTPS Cloud Storage hosts and blocks SSRF or userinfo spoofing`() = runBlocking {
        // Allowed GCS / Firebase Storage HTTPS hosts
        assertTrue(
            OkHttpSignedUrlHttpExecutor.isAllowedSignedStorageUrl(
                "https://storage.googleapis.com/harendra-finance-app-c3afc.firebasestorage.app/workspaces/ws1/receipts/a.jpg?X-Goog-Signature=abc"
            )
        )
        assertTrue(
            OkHttpSignedUrlHttpExecutor.isAllowedSignedStorageUrl(
                "https://firebasestorage.googleapis.com/v0/b/harendra-finance-app-c3afc.firebasestorage.app/o/test"
            )
        )
        assertTrue(
            OkHttpSignedUrlHttpExecutor.isAllowedSignedStorageUrl(
                "https://harendra-finance-app-c3afc.storage.googleapis.com/obj"
            )
        )

        // Blocked cleartext, untrusted hosts, suffix spoofing, userinfo spoofing, and schemes
        val maliciousUrls = listOf(
            "http://storage.googleapis.com/bucket/obj",
            "https://evil.example.com/storage.googleapis.com/obj",
            "https://storage.googleapis.com.evil.example.com/obj",
            "https://storage.googleapis.com@evil.example.com/obj",
            "https://user:pass@storage.googleapis.com/obj",
            "https://169.254.169.254/latest/meta-data/",
            "file:///etc/passwd",
            ""
        )
        val executor = OkHttpSignedUrlHttpExecutor()
        maliciousUrls.forEach { badUrl ->
            assertFalse("Expected URL to be blocked: $badUrl", OkHttpSignedUrlHttpExecutor.isAllowedSignedStorageUrl(badUrl))
            val putRes = executor.putBytes(badUrl, byteArrayOf(1, 2, 3), emptyMap()) { _, _ -> }
            assertFalse("Expected putBytes blocked for $badUrl", putRes.isSuccessful)
            val getRes = executor.getBytes(badUrl, 1024L) { _, _ -> }
            assertFalse("Expected getBytes blocked for $badUrl", getRes.isSuccessful)
        }
    }

    @Test
    fun `lock-screen redaction completely masks unformatted 5-digit amounts and Rs currency variants`() {
        val sample = "Paid ₹50000 to vendor, Rs. 4,500 electricity, Rs 999.50 water, INR 120000 rent, and $12500.75 software."
        val redacted = NotificationPayloadProcessor.redactFinancialAmounts(sample)

        listOf("50000", "4,500", "999", "120000", "12500", "00", "75").forEach { leaked ->
            assertFalse("Expected '$leaked' to be redacted from: $redacted", redacted.contains(leaked))
        }
        assertTrue(redacted.contains("•••"))
    }

    @Test
    fun `FCM targetUidHash guard blocks cross-account notifications on shared devices`() {
        val uidA = "uid_account_alpha_123"
        val uidB = "uid_account_beta_456"
        val hashA = MessageDigest.getInstance("SHA-256")
            .digest(uidA.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }
            .take(16)

        assertTrue(FinoraFirebaseMessagingService.matchesTargetUidHash(uidA, hashA))
        assertTrue(FinoraFirebaseMessagingService.matchesTargetUidHash(uidA, hashA.uppercase()))
        assertFalse(FinoraFirebaseMessagingService.matchesTargetUidHash(uidB, hashA))
        assertFalse(FinoraFirebaseMessagingService.matchesTargetUidHash("", hashA))
        // Backward compatibility when older payloads omit targetUidHash
        assertTrue(FinoraFirebaseMessagingService.matchesTargetUidHash(uidB, null))
        assertTrue(FinoraFirebaseMessagingService.matchesTargetUidHash(uidB, ""))
    }

    @Test
    fun `App Check debug secret validator accepts strict UUIDs only and rejects malformed extras`() {
        assertTrue(AppCheckPreparation.isValidDebugSecretFormat("123e4567-e89b-12d3-a456-426614174000"))
        assertTrue(AppCheckPreparation.isValidDebugSecretFormat("ABCDEF01-2345-6789-ABCD-EF0123456789"))
        assertFalse(AppCheckPreparation.isValidDebugSecretFormat(null))
        assertFalse(AppCheckPreparation.isValidDebugSecretFormat(""))
        assertFalse(AppCheckPreparation.isValidDebugSecretFormat("not-a-valid-uuid"))
        assertFalse(AppCheckPreparation.isValidDebugSecretFormat("../../../etc/passwd"))
        assertFalse(AppCheckPreparation.isValidDebugSecretFormat("123e4567-e89b-12d3-a456-426614174000;rm -rf /"))
    }
}
