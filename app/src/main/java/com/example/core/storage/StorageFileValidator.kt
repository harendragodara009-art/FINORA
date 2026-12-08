package com.example.core.storage

import com.example.core.firebase.WorkspaceRole

/**
 * Exact 1:1 Android client-side validation & upload state machine mirroring /storage.rules.
 * Enforces safe filenames, MIME allowlists, size caps (2 MB / 5 MB / 10 MB),
 * workspace ownership paths, and RBAC pre-checks before attempting any upload.
 */
enum class FinoraStorageBucket(
    val maxBytes: Long,
    val allowedMimeTypes: Set<String>,
    val ownerOrAdminOnlyWrite: Boolean
) {
    USER_PROFILE(
        maxBytes = 2L * 1024L * 1024L,
        allowedMimeTypes = setOf("image/jpeg", "image/png", "image/webp"),
        ownerOrAdminOnlyWrite = false
    ),
    WORKSPACE_RECEIPT(
        maxBytes = 5L * 1024L * 1024L,
        allowedMimeTypes = setOf("image/jpeg", "image/png", "image/webp", "application/pdf"),
        ownerOrAdminOnlyWrite = false
    ),
    WORKSPACE_DOCUMENT(
        maxBytes = 10L * 1024L * 1024L,
        allowedMimeTypes = setOf("image/jpeg", "image/png", "image/webp", "application/pdf"),
        ownerOrAdminOnlyWrite = false
    ),
    INVOICE_ATTACHMENT(
        maxBytes = 10L * 1024L * 1024L,
        allowedMimeTypes = setOf("image/jpeg", "image/png", "image/webp", "application/pdf"),
        ownerOrAdminOnlyWrite = false
    ),
    BUSINESS_DOCUMENT(
        maxBytes = 10L * 1024L * 1024L,
        allowedMimeTypes = setOf("image/jpeg", "image/png", "image/webp", "application/pdf", "text/csv"),
        ownerOrAdminOnlyWrite = true
    )
}

data class StorageUploadRequest(
    val bucket: FinoraStorageBucket,
    val ownerUid: String,
    val workspaceId: String? = null,
    val invoiceId: String? = null,
    val callerRole: WorkspaceRole? = null,
    val fileName: String,
    val mimeType: String,
    val sizeBytes: Long
)

sealed interface StorageValidationResult {
    data class Valid(val storagePath: String) : StorageValidationResult
    data class Invalid(val code: String, val message: String) : StorageValidationResult
}

sealed interface FileUploadState {
    data object Idle : FileUploadState
    data object Validating : FileUploadState
    data class Uploading(
        val bytesTransferred: Long,
        val totalBytes: Long
    ) : FileUploadState {
        val progressPercent: Int
            get() = if (totalBytes <= 0L) 0 else ((bytesTransferred * 100L) / totalBytes).toInt().coerceIn(0, 100)
    }
    data class Completed(val storagePath: String) : FileUploadState
    data object Cancelled : FileUploadState
    data class Failed(val message: String, val retryable: Boolean) : FileUploadState
}

object StorageFileValidator {

    private val idRegex = Regex("^[a-zA-Z0-9_\\-]{1,128}$")
    private val safeFileNameRegex = Regex("^[a-zA-Z0-9][a-zA-Z0-9._\\-]{1,118}[a-zA-Z0-9]$")
    private val blockedExtensionRegex = Regex(
        "(?i).*\\.(exe|apk|sh|bat|cmd|ps1|js|mjs|cjs|html|htm|svg|php|jar|dex|so|dll|msi|vbs|scr|com)$"
    )

    fun isValidId(id: String?): Boolean = !id.isNullOrBlank() && idRegex.matches(id)

    fun isSafeFileName(fileName: String): Boolean {
        if (fileName.length !in 3..120) return false
        if (fileName.contains("..") || fileName.contains("/") || fileName.contains("\\")) return false
        if (!safeFileNameRegex.matches(fileName)) return false
        if (blockedExtensionRegex.matches(fileName)) return false
        return true
    }

    fun validateUpload(request: StorageUploadRequest): StorageValidationResult {
        if (!isValidId(request.ownerUid)) {
            return StorageValidationResult.Invalid("UNAUTHENTICATED", "Authenticated user ID is required.")
        }

        val cleanName = request.fileName.trim()
        if (!isSafeFileName(cleanName)) {
            return StorageValidationResult.Invalid(
                "UNSAFE_FILENAME",
                "Filename contains disallowed characters, traversal segments, or a blocked executable/script extension."
            )
        }

        val normalizedMime = request.mimeType.trim().lowercase()
        if (normalizedMime !in request.bucket.allowedMimeTypes) {
            return StorageValidationResult.Invalid(
                "UNSUPPORTED_MIME",
                "File type '$normalizedMime' is not allowed for ${request.bucket.name}."
            )
        }

        if (request.sizeBytes <= 0L) {
            return StorageValidationResult.Invalid("EMPTY_FILE", "File must not be empty.")
        }
        if (request.sizeBytes > request.bucket.maxBytes) {
            val maxMb = request.bucket.maxBytes / (1024L * 1024L)
            return StorageValidationResult.Invalid(
                "FILE_TOO_LARGE",
                "File exceeds the ${maxMb} MB limit for ${request.bucket.name}."
            )
        }

        val path = when (request.bucket) {
            FinoraStorageBucket.USER_PROFILE -> "users/${request.ownerUid}/profile/$cleanName"
            FinoraStorageBucket.WORKSPACE_RECEIPT,
            FinoraStorageBucket.WORKSPACE_DOCUMENT,
            FinoraStorageBucket.INVOICE_ATTACHMENT,
            FinoraStorageBucket.BUSINESS_DOCUMENT -> {
                val wsId = request.workspaceId
                if (!isValidId(wsId)) {
                    return StorageValidationResult.Invalid("INVALID_WORKSPACE", "A valid workspaceId is required.")
                }
                val role = request.callerRole
                    ?: return StorageValidationResult.Invalid("FORBIDDEN", "Active workspace membership is required.")
                if (request.bucket.ownerOrAdminOnlyWrite) {
                    if (role != WorkspaceRole.OWNER && role != WorkspaceRole.ADMIN) {
                        return StorageValidationResult.Invalid(
                            "FORBIDDEN_ROLE",
                            "Only workspace OWNER or ADMIN can upload business documents."
                        )
                    }
                } else if (!role.canWriteRecords) {
                    return StorageValidationResult.Invalid(
                        "FORBIDDEN_ROLE",
                        "VIEWER role cannot upload workspace files."
                    )
                }

                when (request.bucket) {
                    FinoraStorageBucket.WORKSPACE_RECEIPT -> "workspaces/$wsId/receipts/$cleanName"
                    FinoraStorageBucket.WORKSPACE_DOCUMENT -> "workspaces/$wsId/documents/$cleanName"
                    FinoraStorageBucket.BUSINESS_DOCUMENT -> "workspaces/$wsId/businessDocs/$cleanName"
                    FinoraStorageBucket.INVOICE_ATTACHMENT -> {
                        val invId = request.invoiceId
                        if (!isValidId(invId)) {
                            return StorageValidationResult.Invalid("INVALID_INVOICE", "A valid invoiceId is required.")
                        }
                        "workspaces/$wsId/invoices/$invId/$cleanName"
                    }
                    FinoraStorageBucket.USER_PROFILE -> "users/${request.ownerUid}/profile/$cleanName"
                }
            }
        }

        return StorageValidationResult.Valid(path)
    }

    fun canDeleteFile(bucket: FinoraStorageBucket, callerRole: WorkspaceRole?, isOwnerOfProfile: Boolean): Boolean {
        return when (bucket) {
            FinoraStorageBucket.USER_PROFILE -> isOwnerOfProfile
            else -> callerRole == WorkspaceRole.OWNER || callerRole == WorkspaceRole.ADMIN
        }
    }
}
