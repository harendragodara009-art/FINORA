package com.example.core.backend

/**
 * Strongly typed Android client contracts matching FINORA's Phase 4 Cloud Functions v2
 * (functions/src/deviceRegistry.ts, functions/src/notifications.ts, functions/src/accountDeletion.ts).
 *
 * Deployment-independent by design:
 * - Validates inputs client-side before dispatch.
 * - Maps all server error codes honestly (including resource-exhausted 3-device limit,
 *   DEVICE_REVOKED, RECENT_AUTH_REQUIRED, SHARED_WORKSPACE_OWNERSHIP_TRANSFER_REQUIRED).
 * - Never fakes backend success when Cloud Functions are not deployed.
 */
object FinoraFunctionNames {
    const val FUNCTIONS_REGION = "asia-south1"
    const val REGISTER_DEVICE_SESSION = "registerDeviceSession"
    const val HEARTBEAT_DEVICE_SESSION = "heartbeatDeviceSession"
    const val REVOKE_DEVICE_SESSION = "revokeDeviceSession"
    const val REGISTER_FCM_TOKEN = "registerFcmToken"
    const val REVOKE_FCM_TOKEN = "revokeFcmToken"
    const val DELETE_USER_ACCOUNT = "deleteUserAccount"
    const val REQUEST_STORAGE_UPLOAD_URL = "requestStorageUploadUrl"
    const val CONFIRM_STORAGE_UPLOAD = "confirmStorageUpload"
    const val REQUEST_STORAGE_DOWNLOAD_URL = "requestStorageDownloadUrl"
    const val CREATE_WORKSPACE_INVITATION = "createWorkspaceInvitation"
    const val ACCEPT_WORKSPACE_INVITATION = "acceptWorkspaceInvitation"
    const val REVOKE_WORKSPACE_INVITATION = "revokeWorkspaceInvitation"
    const val ACCOUNT_DELETION_CONFIRMATION_PHRASE = "DELETE FINORA ACCOUNT"
    const val MAX_ACTIVE_DEVICES = 3
}

enum class DevicePlatformWire(val wireValue: String) {
    ANDROID("ANDROID"),
    IOS("IOS"),
    WEB("WEB")
}

data class RegisterDeviceRequest(
    val deviceId: String? = null,
    val platform: DevicePlatformWire = DevicePlatformWire.ANDROID,
    val deviceLabel: String,
    val osVersion: String,
    val appVersion: String,
    val modelName: String
) {
    fun toWireMap(): Map<String, Any?> = mapOf(
        "deviceId" to deviceId?.takeIf { it.isNotBlank() },
        "platform" to platform.wireValue,
        "deviceLabel" to deviceLabel.trim().take(80),
        "osVersion" to osVersion.trim().take(40),
        "appVersion" to appVersion.trim().take(32),
        "modelName" to modelName.trim().take(64)
    ).filterValues { it != null }
}

data class RegisterDeviceResponse(
    val deviceId: String,
    val platform: DevicePlatformWire,
    val sessionStatus: String,
    val activeDeviceCount: Int,
    val maxActiveDevices: Int,
    val reRegisteredExisting: Boolean
)

data class HeartbeatDeviceRequest(
    val deviceId: String,
    val appVersion: String? = null
) {
    fun toWireMap(): Map<String, Any?> = mapOf(
        "deviceId" to deviceId.trim(),
        "appVersion" to appVersion?.trim()?.take(32)
    ).filterValues { it != null }
}

data class HeartbeatDeviceResponse(
    val deviceId: String,
    val sessionStatus: String
)

data class RevokeDeviceRequest(
    val deviceId: String? = null,
    val revokeAll: Boolean = false
) {
    fun toWireMap(): Map<String, Any?> = mapOf(
        "deviceId" to deviceId?.trim()?.takeIf { it.isNotEmpty() },
        "revokeAll" to revokeAll
    ).filterValues { it != null }
}

data class RevokeDeviceResponse(
    val revokedCount: Int,
    val revokedDeviceId: String?,
    val allRevoked: Boolean,
    val tokensInvalidatedCount: Int
)

data class RegisterFcmTokenRequest(
    val token: String,
    val deviceId: String,
    val platform: DevicePlatformWire = DevicePlatformWire.ANDROID,
    val appVersion: String? = null
) {
    fun toWireMap(): Map<String, Any?> = mapOf(
        "token" to token.trim(),
        "deviceId" to deviceId.trim(),
        "platform" to platform.wireValue,
        "appVersion" to appVersion?.trim()?.take(32)
    ).filterValues { it != null }
}

data class RegisterFcmTokenResponse(
    val tokenHash: String,
    val deviceId: String,
    val status: String
)

data class RevokeFcmTokenRequest(
    val token: String? = null,
    val deviceId: String? = null
) {
    fun toWireMap(): Map<String, Any?> = mapOf(
        "token" to token?.trim()?.takeIf { it.isNotEmpty() },
        "deviceId" to deviceId?.trim()?.takeIf { it.isNotEmpty() }
    ).filterValues { it != null }
}

data class RevokeFcmTokenResponse(
    val revokedCount: Int
)

data class DeleteAccountRequest(
    val targetUid: String,
    val confirmationPhrase: String,
    val ownershipTransfers: Map<String, String> = emptyMap()
) {
    fun toWireMap(): Map<String, Any?> = buildMap {
        put("targetUid", targetUid.trim())
        put("confirmationPhrase", confirmationPhrase.trim())
        if (ownershipTransfers.isNotEmpty()) {
            put("ownershipTransfers", ownershipTransfers)
        }
    }
}

data class DeleteAccountResponse(
    val deleted: Boolean,
    val auditId: String,
    val deletedSoloWorkspacesCount: Int,
    val transferredWorkspacesCount: Int,
    val leftSharedWorkspacesCount: Int,
    val revokedDevicesCount: Int,
    val revokedTokensCount: Int,
    val deletedStorageFilesCount: Int
)

data class RequestStorageUploadUrlRequest(
    val bucketCategory: String,
    val workspaceId: String? = null,
    val invoiceId: String? = null,
    val fileName: String,
    val mimeType: String,
    val sizeBytes: Long
) {
    fun toWireMap(): Map<String, Any?> = mapOf(
        "bucketCategory" to bucketCategory.trim(),
        "workspaceId" to workspaceId?.trim()?.takeIf { it.isNotEmpty() },
        "invoiceId" to invoiceId?.trim()?.takeIf { it.isNotEmpty() },
        "fileName" to fileName.trim(),
        "mimeType" to mimeType.trim().lowercase(),
        "sizeBytes" to sizeBytes
    ).filterValues { it != null }
}

data class RequestStorageUploadUrlResponse(
    val attachmentId: String,
    val objectPath: String,
    val uploadUrl: String,
    val requiredHeaders: Map<String, String>,
    val expiresAtEpochMs: Long,
    val maxBytes: Long,
    val mimeType: String
)

data class ConfirmStorageUploadRequest(
    val attachmentId: String,
    val workspaceId: String? = null
) {
    fun toWireMap(): Map<String, Any?> = mapOf(
        "attachmentId" to attachmentId.trim(),
        "workspaceId" to workspaceId?.trim()?.takeIf { it.isNotEmpty() }
    ).filterValues { it != null }
}

data class ConfirmStorageUploadResponse(
    val attachmentId: String,
    val objectPath: String,
    val status: String,
    val sizeBytes: Long,
    val mimeType: String
)

data class RequestStorageDownloadUrlRequest(
    val attachmentId: String? = null,
    val objectPath: String? = null,
    val workspaceId: String? = null
) {
    fun toWireMap(): Map<String, Any?> = mapOf(
        "attachmentId" to attachmentId?.trim()?.takeIf { it.isNotEmpty() },
        "objectPath" to objectPath?.trim()?.takeIf { it.isNotEmpty() },
        "workspaceId" to workspaceId?.trim()?.takeIf { it.isNotEmpty() }
    ).filterValues { it != null }
}

data class RequestStorageDownloadUrlResponse(
    val attachmentId: String?,
    val objectPath: String,
    val downloadUrl: String,
    val expiresAtEpochMs: Long,
    val mimeType: String
)

data class CreateWorkspaceInvitationRequest(
    val workspaceId: String,
    val targetEmail: String,
    val role: String,
    val expiresInHours: Int = 168
) {
    fun toWireMap(): Map<String, Any?> = mapOf(
        "workspaceId" to workspaceId.trim(),
        "targetEmail" to targetEmail.trim().lowercase(),
        "role" to role.trim().uppercase(),
        "expiresInHours" to expiresInHours
    )
}

data class CreateWorkspaceInvitationResponse(
    val invitationId: String,
    val inviteCode: String,
    val workspaceId: String,
    val role: String,
    val targetEmailMasked: String,
    val status: String,
    val expiresAtEpochMs: Long,
    val deliveryStatus: String
)

data class AcceptWorkspaceInvitationRequest(
    val invitationId: String,
    val inviteCode: String
) {
    fun toWireMap(): Map<String, Any?> = mapOf(
        "invitationId" to invitationId.trim(),
        "inviteCode" to inviteCode.trim()
    )
}

data class AcceptWorkspaceInvitationResponse(
    val invitationId: String,
    val workspaceId: String,
    val role: String,
    val status: String
)

data class RevokeWorkspaceInvitationRequest(
    val invitationId: String
) {
    fun toWireMap(): Map<String, Any?> = mapOf(
        "invitationId" to invitationId.trim()
    )
}

data class RevokeWorkspaceInvitationResponse(
    val invitationId: String,
    val workspaceId: String,
    val status: String,
    val alreadyRevoked: Boolean
)

sealed interface BackendCallResult<out T> {
    data class Success<T>(val data: T) : BackendCallResult<T>
    data class DeviceLimitReached(val maxDevices: Int, val message: String) : BackendCallResult<Nothing>
    data class DeviceRevoked(val message: String) : BackendCallResult<Nothing>
    data class RecentAuthRequired(val message: String) : BackendCallResult<Nothing>
    data class SharedWorkspaceTransferRequired(
        val workspaceIds: List<String>,
        val message: String
    ) : BackendCallResult<Nothing>
    data class ValidationRejected(val message: String) : BackendCallResult<Nothing>
    data class Unauthenticated(val message: String) : BackendCallResult<Nothing>
    data class BackendNotDeployed(val functionName: String, val message: String) : BackendCallResult<Nothing>
    data class Error(val code: String, val message: String) : BackendCallResult<Nothing>
}

data class RawCallableException(
    val code: String,
    val serverMessage: String,
    val details: Map<String, Any?> = emptyMap()
) : Exception(serverMessage)

/**
 * Pluggable transport abstraction so Cloud Functions calls can be exercised in isolated
 * contract tests without deploying to production, while production builds without deployed
 * functions return an honest BackendNotDeployed state.
 */
interface FinoraCallableTransport {
    suspend fun call(functionName: String, payload: Map<String, Any?>): Map<String, Any?>
}

class UndeployedFinoraCallableTransport : FinoraCallableTransport {
    override suspend fun call(functionName: String, payload: Map<String, Any?>): Map<String, Any?> {
        throw RawCallableException(
            code = "unimplemented",
            serverMessage = "Cloud Function '$functionName' is not deployed in this build. Local validation succeeded, and server execution is blocked until Cloud Functions deployment."
        )
    }
}

class FinoraBackendClient(
    private val transport: FinoraCallableTransport = UndeployedFinoraCallableTransport()
) {
    private val deviceIdRegex = Regex("^[a-zA-Z0-9_\\-]{12,128}$")

    suspend fun registerDeviceSession(request: RegisterDeviceRequest): BackendCallResult<RegisterDeviceResponse> {
        if (request.deviceId != null && request.deviceId.isNotBlank() && !deviceIdRegex.matches(request.deviceId)) {
            return BackendCallResult.ValidationRejected("deviceId must be 12–128 alphanumeric, underscore, or hyphen characters.")
        }
        return execute(FinoraFunctionNames.REGISTER_DEVICE_SESSION, request.toWireMap()) { raw ->
            RegisterDeviceResponse(
                deviceId = raw["deviceId"] as? String ?: "",
                platform = DevicePlatformWire.entries.firstOrNull { it.wireValue == raw["platform"] }
                    ?: request.platform,
                sessionStatus = raw["sessionStatus"] as? String ?: "ACTIVE",
                activeDeviceCount = (raw["activeDeviceCount"] as? Number)?.toInt() ?: 0,
                maxActiveDevices = (raw["maxActiveDevices"] as? Number)?.toInt()
                    ?: FinoraFunctionNames.MAX_ACTIVE_DEVICES,
                reRegisteredExisting = raw["reRegisteredExisting"] as? Boolean ?: false
            )
        }
    }

    suspend fun heartbeatDeviceSession(request: HeartbeatDeviceRequest): BackendCallResult<HeartbeatDeviceResponse> {
        if (!deviceIdRegex.matches(request.deviceId)) {
            return BackendCallResult.ValidationRejected("Valid deviceId is required for heartbeat.")
        }
        return execute(FinoraFunctionNames.HEARTBEAT_DEVICE_SESSION, request.toWireMap()) { raw ->
            HeartbeatDeviceResponse(
                deviceId = raw["deviceId"] as? String ?: request.deviceId,
                sessionStatus = (raw["sessionStatus"] as? String)
                    ?: (raw["status"] as? String)
                    ?: "ACTIVE"
            )
        }
    }

    suspend fun revokeDeviceSession(request: RevokeDeviceRequest): BackendCallResult<RevokeDeviceResponse> {
        if (!request.revokeAll && (request.deviceId.isNullOrBlank() || !deviceIdRegex.matches(request.deviceId))) {
            return BackendCallResult.ValidationRejected("Specify a valid deviceId or set revokeAll = true.")
        }
        return execute(FinoraFunctionNames.REVOKE_DEVICE_SESSION, request.toWireMap()) { raw ->
            RevokeDeviceResponse(
                revokedCount = (raw["revokedCount"] as? Number)?.toInt() ?: 0,
                revokedDeviceId = raw["revokedDeviceId"] as? String,
                allRevoked = raw["allRevoked"] as? Boolean ?: request.revokeAll,
                tokensInvalidatedCount = (raw["tokensInvalidatedCount"] as? Number)?.toInt() ?: 0
            )
        }
    }

    suspend fun registerFcmToken(request: RegisterFcmTokenRequest): BackendCallResult<RegisterFcmTokenResponse> {
        if (request.token.trim().length !in 32..4096) {
            return BackendCallResult.ValidationRejected("FCM registration token length is invalid.")
        }
        if (!deviceIdRegex.matches(request.deviceId)) {
            return BackendCallResult.ValidationRejected("A registered deviceId is required to bind an FCM token.")
        }
        return execute(FinoraFunctionNames.REGISTER_FCM_TOKEN, request.toWireMap()) { raw ->
            val resolvedStatus = (raw["status"] as? String)
                ?: if (raw["active"] == true) "ACTIVE" else "INACTIVE"
            RegisterFcmTokenResponse(
                tokenHash = (raw["tokenId"] as? String) ?: (raw["tokenHash"] as? String) ?: "",
                deviceId = raw["deviceId"] as? String ?: request.deviceId,
                status = resolvedStatus
            )
        }
    }

    suspend fun revokeFcmToken(request: RevokeFcmTokenRequest): BackendCallResult<RevokeFcmTokenResponse> {
        if (request.token.isNullOrBlank() && request.deviceId.isNullOrBlank()) {
            return BackendCallResult.ValidationRejected("Provide a token or deviceId to revoke FCM registration.")
        }
        return execute(FinoraFunctionNames.REVOKE_FCM_TOKEN, request.toWireMap()) { raw ->
            RevokeFcmTokenResponse(
                revokedCount = (raw["revokedCount"] as? Number)?.toInt() ?: 0
            )
        }
    }

    suspend fun deleteUserAccount(request: DeleteAccountRequest): BackendCallResult<DeleteAccountResponse> {
        if (request.targetUid.isBlank()) {
            return BackendCallResult.ValidationRejected("Authenticated target UID is required.")
        }
        if (request.confirmationPhrase.trim() != FinoraFunctionNames.ACCOUNT_DELETION_CONFIRMATION_PHRASE) {
            return BackendCallResult.ValidationRejected(
                "Type '${FinoraFunctionNames.ACCOUNT_DELETION_CONFIRMATION_PHRASE}' exactly to confirm permanent deletion."
            )
        }
        return execute(FinoraFunctionNames.DELETE_USER_ACCOUNT, request.toWireMap()) { raw ->
            DeleteAccountResponse(
                deleted = raw["deleted"] as? Boolean ?: false,
                auditId = raw["auditId"] as? String ?: "",
                deletedSoloWorkspacesCount = (raw["deletedSoloWorkspacesCount"] as? Number)?.toInt() ?: 0,
                transferredWorkspacesCount = (raw["transferredWorkspacesCount"] as? Number)?.toInt() ?: 0,
                leftSharedWorkspacesCount = (raw["leftSharedWorkspacesCount"] as? Number)?.toInt() ?: 0,
                revokedDevicesCount = (raw["revokedDevicesCount"] as? Number)?.toInt() ?: 0,
                revokedTokensCount = (raw["revokedTokensCount"] as? Number)?.toInt() ?: 0,
                deletedStorageFilesCount = (raw["deletedStorageFilesCount"] as? Number)?.toInt() ?: 0
            )
        }
    }

    suspend fun requestStorageUploadUrl(
        request: RequestStorageUploadUrlRequest
    ): BackendCallResult<RequestStorageUploadUrlResponse> {
        if (request.fileName.isBlank() || request.sizeBytes <= 0L) {
            return BackendCallResult.ValidationRejected("Valid fileName and positive sizeBytes are required.")
        }
        return execute(FinoraFunctionNames.REQUEST_STORAGE_UPLOAD_URL, request.toWireMap()) { raw ->
            val headersRaw = raw["requiredHeaders"] as? Map<*, *>
            val headers = headersRaw?.entries
                ?.mapNotNull { (k, v) ->
                    val ks = k as? String
                    val vs = v as? String
                    if (ks != null && vs != null) ks to vs else null
                }?.toMap().orEmpty()
            RequestStorageUploadUrlResponse(
                attachmentId = raw["attachmentId"] as? String ?: "",
                objectPath = raw["objectPath"] as? String ?: "",
                uploadUrl = raw["uploadUrl"] as? String ?: "",
                requiredHeaders = headers,
                expiresAtEpochMs = (raw["expiresAtEpochMs"] as? Number)?.toLong() ?: 0L,
                maxBytes = (raw["maxBytes"] as? Number)?.toLong() ?: 0L,
                mimeType = raw["mimeType"] as? String ?: request.mimeType
            )
        }
    }

    suspend fun confirmStorageUpload(
        request: ConfirmStorageUploadRequest
    ): BackendCallResult<ConfirmStorageUploadResponse> {
        if (request.attachmentId.isBlank()) {
            return BackendCallResult.ValidationRejected("attachmentId is required to confirm upload.")
        }
        return execute(FinoraFunctionNames.CONFIRM_STORAGE_UPLOAD, request.toWireMap()) { raw ->
            ConfirmStorageUploadResponse(
                attachmentId = raw["attachmentId"] as? String ?: request.attachmentId,
                objectPath = raw["objectPath"] as? String ?: "",
                status = raw["status"] as? String ?: "CONFIRMED",
                sizeBytes = (raw["sizeBytes"] as? Number)?.toLong() ?: 0L,
                mimeType = raw["mimeType"] as? String ?: ""
            )
        }
    }

    suspend fun requestStorageDownloadUrl(
        request: RequestStorageDownloadUrlRequest
    ): BackendCallResult<RequestStorageDownloadUrlResponse> {
        if (request.attachmentId.isNullOrBlank() && request.objectPath.isNullOrBlank()) {
            return BackendCallResult.ValidationRejected("Provide attachmentId or objectPath.")
        }
        return execute(FinoraFunctionNames.REQUEST_STORAGE_DOWNLOAD_URL, request.toWireMap()) { raw ->
            RequestStorageDownloadUrlResponse(
                attachmentId = raw["attachmentId"] as? String,
                objectPath = raw["objectPath"] as? String ?: request.objectPath.orEmpty(),
                downloadUrl = raw["downloadUrl"] as? String ?: "",
                expiresAtEpochMs = (raw["expiresAtEpochMs"] as? Number)?.toLong() ?: 0L,
                mimeType = raw["mimeType"] as? String ?: ""
            )
        }
    }

    suspend fun createWorkspaceInvitation(
        request: CreateWorkspaceInvitationRequest
    ): BackendCallResult<CreateWorkspaceInvitationResponse> {
        val role = request.role.trim().uppercase()
        if (request.workspaceId.isBlank() || !request.targetEmail.contains("@")) {
            return BackendCallResult.ValidationRejected("Valid workspaceId and targetEmail are required.")
        }
        if (role !in setOf("ADMIN", "MEMBER", "VIEWER")) {
            return BackendCallResult.ValidationRejected("Role must be ADMIN, MEMBER, or VIEWER.")
        }
        return execute(FinoraFunctionNames.CREATE_WORKSPACE_INVITATION, request.toWireMap()) { raw ->
            CreateWorkspaceInvitationResponse(
                invitationId = raw["invitationId"] as? String ?: "",
                inviteCode = raw["inviteCode"] as? String ?: "",
                workspaceId = raw["workspaceId"] as? String ?: request.workspaceId,
                role = raw["role"] as? String ?: role,
                targetEmailMasked = raw["targetEmailMasked"] as? String ?: "",
                status = raw["status"] as? String ?: "PENDING",
                expiresAtEpochMs = (raw["expiresAtEpochMs"] as? Number)?.toLong() ?: 0L,
                deliveryStatus = raw["deliveryStatus"] as? String ?: "DELIVERY_PROVIDER_NOT_CONFIGURED"
            )
        }
    }

    suspend fun acceptWorkspaceInvitation(
        request: AcceptWorkspaceInvitationRequest
    ): BackendCallResult<AcceptWorkspaceInvitationResponse> {
        if (request.invitationId.isBlank() || request.inviteCode.trim().length < 12) {
            return BackendCallResult.ValidationRejected("Valid invitationId and inviteCode are required.")
        }
        return execute(FinoraFunctionNames.ACCEPT_WORKSPACE_INVITATION, request.toWireMap()) { raw ->
            AcceptWorkspaceInvitationResponse(
                invitationId = raw["invitationId"] as? String ?: request.invitationId,
                workspaceId = raw["workspaceId"] as? String ?: "",
                role = raw["role"] as? String ?: "",
                status = raw["status"] as? String ?: "ACCEPTED"
            )
        }
    }

    suspend fun revokeWorkspaceInvitation(
        request: RevokeWorkspaceInvitationRequest
    ): BackendCallResult<RevokeWorkspaceInvitationResponse> {
        if (request.invitationId.isBlank()) {
            return BackendCallResult.ValidationRejected("Valid invitationId is required.")
        }
        return execute(FinoraFunctionNames.REVOKE_WORKSPACE_INVITATION, request.toWireMap()) { raw ->
            RevokeWorkspaceInvitationResponse(
                invitationId = raw["invitationId"] as? String ?: request.invitationId,
                workspaceId = raw["workspaceId"] as? String ?: "",
                status = raw["status"] as? String ?: "REVOKED",
                alreadyRevoked = raw["alreadyRevoked"] as? Boolean ?: false
            )
        }
    }

    private suspend fun <T> execute(
        functionName: String,
        payload: Map<String, Any?>,
        mapper: (Map<String, Any?>) -> T
    ): BackendCallResult<T> {
        return try {
            val raw = transport.call(functionName, payload)
            BackendCallResult.Success(mapper(raw))
        } catch (ex: RawCallableException) {
            mapServerException(functionName, ex)
        } catch (ex: Exception) {
            BackendCallResult.Error("internal", ex.message ?: "Unexpected backend error.")
        }
    }

    private fun mapServerException(
        functionName: String,
        ex: RawCallableException
    ): BackendCallResult<Nothing> {
        val code = ex.code.lowercase()
        val reason = ex.details["reason"] as? String ?: ""
        return when {
            reason == "DEVICE_REVOKED" ||
                ex.serverMessage.contains("DEVICE_REVOKED", ignoreCase = true) ->
                BackendCallResult.DeviceRevoked(ex.serverMessage)

            reason == "DEVICE_NOT_REGISTERED" ||
                ex.serverMessage.contains("DEVICE_NOT_REGISTERED", ignoreCase = true) ->
                BackendCallResult.Error("device_not_registered", ex.serverMessage)

            code == "unimplemented" || (
                code == "not-found" &&
                    reason.isBlank() &&
                    !ex.serverMessage.contains("invitation", ignoreCase = true) &&
                    !ex.serverMessage.contains("attachment", ignoreCase = true) &&
                    !ex.serverMessage.contains("workspace", ignoreCase = true) &&
                    !ex.serverMessage.contains("device", ignoreCase = true) &&
                    !ex.serverMessage.contains("object", ignoreCase = true)
                ) ->
                BackendCallResult.BackendNotDeployed(functionName, ex.serverMessage)

            code == "unauthenticated" ->
                BackendCallResult.Unauthenticated(ex.serverMessage)

            code == "invalid-argument" ->
                BackendCallResult.ValidationRejected(ex.serverMessage)

            code == "resource-exhausted" && (
                reason == "DEVICE_LIMIT_EXCEEDED" ||
                    ex.serverMessage.contains("device", ignoreCase = true)
                ) -> BackendCallResult.DeviceLimitReached(
                maxDevices = (ex.details["maxActiveDevices"] as? Number)?.toInt()
                    ?: FinoraFunctionNames.MAX_ACTIVE_DEVICES,
                message = ex.serverMessage
            )

            reason == "RECENT_AUTH_REQUIRED" ||
                ex.serverMessage.contains("RECENT_AUTH_REQUIRED", ignoreCase = true) ||
                ex.serverMessage.contains("re-authenticate", ignoreCase = true) ->
                BackendCallResult.RecentAuthRequired(ex.serverMessage)

            reason == "SHARED_WORKSPACE_OWNERSHIP_TRANSFER_REQUIRED" ||
                ex.serverMessage.contains("SHARED_WORKSPACE_OWNERSHIP_TRANSFER_REQUIRED", ignoreCase = true) -> {
                @Suppress("UNCHECKED_CAST")
                val wsIds = (ex.details["workspaceIds"] as? List<*>)
                    ?.mapNotNull { it as? String }
                    .orEmpty()
                BackendCallResult.SharedWorkspaceTransferRequired(wsIds, ex.serverMessage)
            }

            else -> BackendCallResult.Error(code, ex.serverMessage)
        }
    }
}
