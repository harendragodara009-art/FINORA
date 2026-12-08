package com.example.core.storage

import com.example.core.backend.BackendCallResult
import com.example.core.backend.ConfirmStorageUploadRequest
import com.example.core.backend.FinoraBackendClient
import com.example.core.backend.RequestStorageDownloadUrlRequest
import com.example.core.backend.RequestStorageUploadUrlRequest
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okio.BufferedSink
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlin.coroutines.coroutineContext

data class SignedUploadHttpResponse(
    val statusCode: Int,
    val isSuccessful: Boolean,
    val errorSummary: String? = null
)

data class SignedDownloadHttpResponse(
    val statusCode: Int,
    val isSuccessful: Boolean,
    val bytes: ByteArray? = null,
    val contentType: String? = null,
    val errorSummary: String? = null
)

interface SignedUrlHttpExecutor {
    suspend fun putBytes(
        signedUrl: String,
        bytes: ByteArray,
        headers: Map<String, String>,
        onProgress: (bytesTransferred: Long, totalBytes: Long) -> Unit
    ): SignedUploadHttpResponse

    suspend fun getBytes(
        signedUrl: String,
        maxBytes: Long,
        onProgress: (bytesTransferred: Long, totalBytes: Long) -> Unit
    ): SignedDownloadHttpResponse
}

/**
 * Production OkHttp executor for short-lived GCS V4 Signed URLs.
 * - Streaming progress reporting in 8 KB chunks with cooperative coroutine cancellation.
 * - Enforces HTTPS scheme and bounded timeouts.
 * - Never logs signed URLs or query signatures.
 */
class OkHttpSignedUrlHttpExecutor(
    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .followRedirects(false)
        .followSslRedirects(false)
        .retryOnConnectionFailure(false)
        .build()
) : SignedUrlHttpExecutor {

    companion object {
        private val ALLOWED_EXACT_HOSTS = setOf(
            "storage.googleapis.com",
            "firebasestorage.googleapis.com"
        )

        /**
         * Strictly allowlists HTTPS Google Cloud Storage / Firebase Storage hosts
         * and rejects cleartext URLs, embedded credentials (userinfo), or untrusted hosts.
         */
        fun isAllowedSignedStorageUrl(rawUrl: String): Boolean {
            val parsed = rawUrl.trim().toHttpUrlOrNull() ?: return false
            if (!parsed.isHttps) return false
            if (parsed.username.isNotEmpty() || parsed.password.isNotEmpty()) return false
            val host = parsed.host.lowercase()
            return host in ALLOWED_EXACT_HOSTS || host.endsWith(".storage.googleapis.com")
        }
    }

    override suspend fun putBytes(
        signedUrl: String,
        bytes: ByteArray,
        headers: Map<String, String>,
        onProgress: (bytesTransferred: Long, totalBytes: Long) -> Unit
    ): SignedUploadHttpResponse = withContext(Dispatchers.IO) {
        if (!isAllowedSignedStorageUrl(signedUrl)) {
            return@withContext SignedUploadHttpResponse(
                statusCode = 0,
                isSuccessful = false,
                errorSummary = "Signed upload URL must target an authorized HTTPS Cloud Storage host."
            )
        }
        val mediaType = headers["Content-Type"]?.toMediaTypeOrNull()
        val total = bytes.size.toLong()
        val requestBody = object : RequestBody() {
            override fun contentType() = mediaType
            override fun contentLength(): Long = total
            override fun writeTo(sink: BufferedSink) {
                var offset = 0
                val chunkSize = 8192
                while (offset < bytes.size) {
                    val len = minOf(chunkSize, bytes.size - offset)
                    sink.write(bytes, offset, len)
                    offset += len
                    onProgress(offset.toLong(), total)
                }
            }
        }

        val reqBuilder = Request.Builder().url(signedUrl).put(requestBody)
        headers.forEach { (k, v) ->
            if (!k.equals("Content-Type", ignoreCase = true)) {
                reqBuilder.header(k, v)
            }
        }

        val call = client.newCall(reqBuilder.build())
        try {
            coroutineContext.ensureActive()
            call.execute().use { resp ->
                SignedUploadHttpResponse(
                    statusCode = resp.code,
                    isSuccessful = resp.isSuccessful,
                    errorSummary = if (resp.isSuccessful) null else "Upload rejected with HTTP ${resp.code}."
                )
            }
        } catch (ce: CancellationException) {
            call.cancel()
            throw ce
        } catch (io: IOException) {
            SignedUploadHttpResponse(
                statusCode = 0,
                isSuccessful = false,
                errorSummary = "Network interruption during file upload."
            )
        }
    }

    override suspend fun getBytes(
        signedUrl: String,
        maxBytes: Long,
        onProgress: (bytesTransferred: Long, totalBytes: Long) -> Unit
    ): SignedDownloadHttpResponse = withContext(Dispatchers.IO) {
        if (!isAllowedSignedStorageUrl(signedUrl)) {
            return@withContext SignedDownloadHttpResponse(
                statusCode = 0,
                isSuccessful = false,
                errorSummary = "Signed download URL must target an authorized HTTPS Cloud Storage host."
            )
        }
        val call = client.newCall(Request.Builder().url(signedUrl).get().build())
        try {
            coroutineContext.ensureActive()
            call.execute().use { resp ->
                if (!resp.isSuccessful) {
                    return@withContext SignedDownloadHttpResponse(
                        statusCode = resp.code,
                        isSuccessful = false,
                        errorSummary = "Download rejected with HTTP ${resp.code}."
                    )
                }
                val body = resp.body
                    ?: return@withContext SignedDownloadHttpResponse(
                        statusCode = resp.code,
                        isSuccessful = false,
                        errorSummary = "Empty response body."
                    )
                val expectedLength = body.contentLength().coerceAtLeast(0L)
                if (expectedLength > maxBytes) {
                    return@withContext SignedDownloadHttpResponse(
                        statusCode = 413,
                        isSuccessful = false,
                        errorSummary = "Downloaded file exceeds allowed maximum size."
                    )
                }
                val out = java.io.ByteArrayOutputStream()
                val buf = ByteArray(8192)
                var totalRead = 0L
                body.byteStream().use { input ->
                    while (true) {
                        coroutineContext.ensureActive()
                        val read = input.read(buf)
                        if (read == -1) break
                        totalRead += read
                        if (totalRead > maxBytes) {
                            return@withContext SignedDownloadHttpResponse(
                                statusCode = 413,
                                isSuccessful = false,
                                errorSummary = "Downloaded file exceeded maximum allowed size."
                            )
                        }
                        out.write(buf, 0, read)
                        onProgress(totalRead, if (expectedLength > 0L) expectedLength else totalRead)
                    }
                }
                SignedDownloadHttpResponse(
                    statusCode = resp.code,
                    isSuccessful = true,
                    bytes = out.toByteArray(),
                    contentType = body.contentType()?.toString()
                )
            }
        } catch (ce: CancellationException) {
            call.cancel()
            throw ce
        } catch (_: IOException) {
            SignedDownloadHttpResponse(
                statusCode = 0,
                isSuccessful = false,
                errorSummary = "Network interruption during file download."
            )
        }
    }
}

sealed interface SignedDownloadResult {
    data class Success(
        val objectPath: String,
        val mimeType: String,
        val bytes: ByteArray
    ) : SignedDownloadResult

    data class Failed(
        val message: String,
        val retryable: Boolean
    ) : SignedDownloadResult

    data object Cancelled : SignedDownloadResult
}

/**
 * Android Signed-URL Storage Client implementing FINORA's Phase 13 server-brokered architecture:
 * 1. Validates files locally with [StorageFileValidator] before touching the network.
 * 2. Requests a short-lived upload URL via Cloud Functions v2 (`requestStorageUploadUrl`).
 * 3. Streams bytes via HTTP PUT with progress callbacks & cancellation support.
 * 4. Confirms completion via Cloud Functions v2 (`confirmStorageUpload`) BEFORE reporting Completed.
 * 5. Downloads files via a separate `requestStorageDownloadUrl` call + HTTP GET.
 * 6. Never logs, caches, or persists signed URLs.
 */
class FinoraSignedStorageClient(
    private val backendClient: FinoraBackendClient,
    private val httpExecutor: SignedUrlHttpExecutor = OkHttpSignedUrlHttpExecutor(),
    private val clockMs: () -> Long = { System.currentTimeMillis() }
) {
    suspend fun uploadFile(
        request: StorageUploadRequest,
        fileBytes: ByteArray,
        onStateChange: (FileUploadState) -> Unit = {}
    ): FileUploadState {
        onStateChange(FileUploadState.Validating)

        if (fileBytes.size.toLong() != request.sizeBytes) {
            val failed = FileUploadState.Failed("File byte length does not match declared size.", retryable = false)
            onStateChange(failed)
            return failed
        }

        when (val validation = StorageFileValidator.validateUpload(request)) {
            is StorageValidationResult.Invalid -> {
                val failed = FileUploadState.Failed(validation.message, retryable = false)
                onStateChange(failed)
                return failed
            }
            is StorageValidationResult.Valid -> Unit
        }

        val ticketResult = backendClient.requestStorageUploadUrl(
            RequestStorageUploadUrlRequest(
                bucketCategory = request.bucket.name,
                workspaceId = request.workspaceId,
                invoiceId = request.invoiceId,
                fileName = request.fileName,
                mimeType = request.mimeType,
                sizeBytes = request.sizeBytes
            )
        )

        val ticket = when (ticketResult) {
            is BackendCallResult.Success -> ticketResult.data
            is BackendCallResult.BackendNotDeployed -> {
                val failed = FileUploadState.Failed(ticketResult.message, retryable = false)
                onStateChange(failed)
                return failed
            }
            is BackendCallResult.ValidationRejected -> {
                val failed = FileUploadState.Failed(ticketResult.message, retryable = false)
                onStateChange(failed)
                return failed
            }
            is BackendCallResult.Unauthenticated -> {
                val failed = FileUploadState.Failed(ticketResult.message, retryable = false)
                onStateChange(failed)
                return failed
            }
            is BackendCallResult.DeviceRevoked -> {
                val failed = FileUploadState.Failed(ticketResult.message, retryable = false)
                onStateChange(failed)
                return failed
            }
            is BackendCallResult.DeviceLimitReached -> {
                val failed = FileUploadState.Failed(ticketResult.message, retryable = false)
                onStateChange(failed)
                return failed
            }
            is BackendCallResult.RecentAuthRequired -> {
                val failed = FileUploadState.Failed(ticketResult.message, retryable = false)
                onStateChange(failed)
                return failed
            }
            is BackendCallResult.SharedWorkspaceTransferRequired -> {
                val failed = FileUploadState.Failed(ticketResult.message, retryable = false)
                onStateChange(failed)
                return failed
            }
            is BackendCallResult.Error -> {
                val retryable = ticketResult.code in setOf("unavailable", "deadline-exceeded")
                val failed = FileUploadState.Failed(ticketResult.message, retryable = retryable)
                onStateChange(failed)
                return failed
            }
        }

        if (ticket.uploadUrl.isBlank() || ticket.attachmentId.isBlank() || ticket.objectPath.isBlank()) {
            val failed = FileUploadState.Failed("Backend returned an incomplete upload authorization.", retryable = true)
            onStateChange(failed)
            return failed
        }
        if (ticket.expiresAtEpochMs in 1..clockMs()) {
            val failed = FileUploadState.Failed("Upload authorization expired before transfer started.", retryable = true)
            onStateChange(failed)
            return failed
        }

        onStateChange(FileUploadState.Uploading(bytesTransferred = 0L, totalBytes = request.sizeBytes))
        val putResponse = try {
            httpExecutor.putBytes(
                signedUrl = ticket.uploadUrl,
                bytes = fileBytes,
                headers = ticket.requiredHeaders,
                onProgress = { transferred, total ->
                    onStateChange(FileUploadState.Uploading(transferred, total))
                }
            )
        } catch (_: CancellationException) {
            onStateChange(FileUploadState.Cancelled)
            return FileUploadState.Cancelled
        }

        if (!putResponse.isSuccessful) {
            val retryable = putResponse.statusCode == 0 || putResponse.statusCode == 408 || putResponse.statusCode >= 500
            val failed = FileUploadState.Failed(
                message = putResponse.errorSummary ?: "File upload failed.",
                retryable = retryable
            )
            onStateChange(failed)
            return failed
        }

        // CRITICAL: Never report Completed until server-side confirmStorageUpload verifies object existence & policy!
        val confirmResult = backendClient.confirmStorageUpload(
            ConfirmStorageUploadRequest(
                attachmentId = ticket.attachmentId,
                workspaceId = request.workspaceId
            )
        )

        val finalState = when (confirmResult) {
            is BackendCallResult.Success -> FileUploadState.Completed(confirmResult.data.objectPath)
            is BackendCallResult.Error -> FileUploadState.Failed(
                message = confirmResult.message,
                retryable = confirmResult.code in setOf("unavailable", "deadline-exceeded")
            )
            is BackendCallResult.BackendNotDeployed -> FileUploadState.Failed(confirmResult.message, retryable = false)
            is BackendCallResult.ValidationRejected -> FileUploadState.Failed(confirmResult.message, retryable = false)
            is BackendCallResult.Unauthenticated -> FileUploadState.Failed(confirmResult.message, retryable = false)
            is BackendCallResult.DeviceRevoked -> FileUploadState.Failed(confirmResult.message, retryable = false)
            is BackendCallResult.DeviceLimitReached -> FileUploadState.Failed(confirmResult.message, retryable = false)
            is BackendCallResult.RecentAuthRequired -> FileUploadState.Failed(confirmResult.message, retryable = false)
            is BackendCallResult.SharedWorkspaceTransferRequired -> FileUploadState.Failed(confirmResult.message, retryable = false)
        }
        onStateChange(finalState)
        return finalState
    }

    suspend fun downloadFile(
        attachmentId: String? = null,
        objectPath: String? = null,
        workspaceId: String? = null,
        maxBytes: Long = 10L * 1024L * 1024L,
        onProgress: (bytesTransferred: Long, totalBytes: Long) -> Unit = { _, _ -> }
    ): SignedDownloadResult {
        val dlTicketRes = backendClient.requestStorageDownloadUrl(
            RequestStorageDownloadUrlRequest(
                attachmentId = attachmentId,
                objectPath = objectPath,
                workspaceId = workspaceId
            )
        )
        val ticket = when (dlTicketRes) {
            is BackendCallResult.Success -> dlTicketRes.data
            is BackendCallResult.BackendNotDeployed -> return SignedDownloadResult.Failed(dlTicketRes.message, retryable = false)
            is BackendCallResult.ValidationRejected -> return SignedDownloadResult.Failed(dlTicketRes.message, retryable = false)
            is BackendCallResult.Unauthenticated -> return SignedDownloadResult.Failed(dlTicketRes.message, retryable = false)
            is BackendCallResult.DeviceRevoked -> return SignedDownloadResult.Failed(dlTicketRes.message, retryable = false)
            is BackendCallResult.DeviceLimitReached -> return SignedDownloadResult.Failed(dlTicketRes.message, retryable = false)
            is BackendCallResult.RecentAuthRequired -> return SignedDownloadResult.Failed(dlTicketRes.message, retryable = false)
            is BackendCallResult.SharedWorkspaceTransferRequired -> return SignedDownloadResult.Failed(dlTicketRes.message, retryable = false)
            is BackendCallResult.Error -> return SignedDownloadResult.Failed(
                message = dlTicketRes.message,
                retryable = dlTicketRes.code in setOf("unavailable", "deadline-exceeded")
            )
        }

        if (ticket.downloadUrl.isBlank()) {
            return SignedDownloadResult.Failed("Backend did not return a download URL.", retryable = true)
        }
        if (ticket.expiresAtEpochMs in 1..clockMs()) {
            return SignedDownloadResult.Failed("Download authorization expired. Please retry.", retryable = true)
        }

        val httpRes = try {
            httpExecutor.getBytes(ticket.downloadUrl, maxBytes, onProgress)
        } catch (_: CancellationException) {
            return SignedDownloadResult.Cancelled
        }

        if (!httpRes.isSuccessful || httpRes.bytes == null) {
            val retryable = httpRes.statusCode == 0 || httpRes.statusCode == 403 || httpRes.statusCode >= 500
            return SignedDownloadResult.Failed(
                message = httpRes.errorSummary ?: "Could not download file.",
                retryable = retryable
            )
        }

        return SignedDownloadResult.Success(
            objectPath = ticket.objectPath,
            mimeType = ticket.mimeType.ifBlank { httpRes.contentType.orEmpty() },
            bytes = httpRes.bytes
        )
    }
}
