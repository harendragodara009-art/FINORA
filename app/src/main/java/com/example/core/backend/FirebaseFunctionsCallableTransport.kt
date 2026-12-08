package com.example.core.backend

import android.util.Log
import com.google.firebase.Firebase
import com.google.firebase.FirebaseApp
import com.google.firebase.functions.FirebaseFunctions
import com.google.firebase.functions.FirebaseFunctionsException
import com.google.firebase.functions.functions
import kotlinx.coroutines.delay
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeout
import java.io.IOException
import java.util.concurrent.TimeUnit

/**
 * Production Android Cloud Functions v2 callable transport using the official Firebase Functions SDK.
 *
 * Security & Reliability Guarantees:
 * - Strictly bound to FINORA's configured region (`asia-south1`).
 * - Bounded per-operation timeouts (15s standard, 30s account deletion).
 * - Never blindly retries destructive or non-idempotent mutations.
 * - Maps FirebaseFunctionsException codes, messages, and structured `details` faithfully
 *   into [RawCallableException] for [FinoraBackendClient] classification.
 * - Never logs sensitive tokens, signed URLs, or credentials.
 */
class FirebaseFunctionsCallableTransport(
    private val region: String = FinoraFunctionNames.FUNCTIONS_REGION,
    private val functionsProvider: (() -> FirebaseFunctions?) = {
        runCatching {
            FirebaseApp.getInstance()
            Firebase.functions(region)
        }.getOrNull()
    },
    private val rawInvoker: (suspend (functionName: String, payload: Map<String, Any?>, timeoutMs: Long) -> Any?)? = null,
    private val sleepFn: suspend (Long) -> Unit = { ms -> delay(ms) }
) : FinoraCallableTransport {

    companion object {
        private const val TAG = "FinoraFunctionsTx"
        const val DEFAULT_TIMEOUT_MS = 15_000L
        const val DESTRUCTIVE_TIMEOUT_MS = 30_000L
        private const val RETRY_BACKOFF_MS = 600L

        /**
         * Strictly idempotent read/heartbeat/confirmation operations eligible for 1 transient retry.
         * Destructive/state-creating calls (deleteUserAccount, revokeDeviceSession,
         * createWorkspaceInvitation, acceptWorkspaceInvitation, revokeWorkspaceInvitation,
         * registerDeviceSession, requestStorageUploadUrl) are NEVER blindly retried.
         */
        val IDEMPOTENT_RETRYABLE_FUNCTIONS: Set<String> = setOf(
            FinoraFunctionNames.HEARTBEAT_DEVICE_SESSION,
            FinoraFunctionNames.REGISTER_FCM_TOKEN,
            FinoraFunctionNames.REQUEST_STORAGE_DOWNLOAD_URL,
            FinoraFunctionNames.CONFIRM_STORAGE_UPLOAD
        )

        private val TRANSIENT_CODES: Set<String> = setOf(
            "unavailable",
            "deadline-exceeded"
        )

        fun mapFunctionsCode(code: FirebaseFunctionsException.Code): String = when (code) {
            FirebaseFunctionsException.Code.OK -> "ok"
            FirebaseFunctionsException.Code.CANCELLED -> "cancelled"
            FirebaseFunctionsException.Code.UNKNOWN -> "unknown"
            FirebaseFunctionsException.Code.INVALID_ARGUMENT -> "invalid-argument"
            FirebaseFunctionsException.Code.DEADLINE_EXCEEDED -> "deadline-exceeded"
            FirebaseFunctionsException.Code.NOT_FOUND -> "not-found"
            FirebaseFunctionsException.Code.ALREADY_EXISTS -> "already-exists"
            FirebaseFunctionsException.Code.PERMISSION_DENIED -> "permission-denied"
            FirebaseFunctionsException.Code.RESOURCE_EXHAUSTED -> "resource-exhausted"
            FirebaseFunctionsException.Code.FAILED_PRECONDITION -> "failed-precondition"
            FirebaseFunctionsException.Code.ABORTED -> "aborted"
            FirebaseFunctionsException.Code.OUT_OF_RANGE -> "out-of-range"
            FirebaseFunctionsException.Code.UNIMPLEMENTED -> "unimplemented"
            FirebaseFunctionsException.Code.INTERNAL -> "internal"
            FirebaseFunctionsException.Code.UNAVAILABLE -> "unavailable"
            FirebaseFunctionsException.Code.DATA_LOSS -> "data-loss"
            FirebaseFunctionsException.Code.UNAUTHENTICATED -> "unauthenticated"
        }

        @Suppress("UNCHECKED_CAST")
        fun extractDetailsMap(details: Any?): Map<String, Any?> {
            return when (details) {
                is Map<*, *> -> details.entries
                    .filter { it.key is String }
                    .associate { (k, v) -> k as String to v }
                else -> emptyMap()
            }
        }
    }

    override suspend fun call(functionName: String, payload: Map<String, Any?>): Map<String, Any?> {
        val timeoutMs = if (functionName == FinoraFunctionNames.DELETE_USER_ACCOUNT) {
            DESTRUCTIVE_TIMEOUT_MS
        } else {
            DEFAULT_TIMEOUT_MS
        }
        val maxAttempts = if (functionName in IDEMPOTENT_RETRYABLE_FUNCTIONS) 2 else 1

        var attempt = 0
        var lastError: RawCallableException? = null

        while (attempt < maxAttempts) {
            attempt++
            try {
                val rawData = invokeOnce(functionName, payload, timeoutMs)
                return coerceToResponseMap(rawData)
            } catch (ex: RawCallableException) {
                lastError = ex
                val canRetry = attempt < maxAttempts && ex.code.lowercase() in TRANSIENT_CODES
                if (canRetry) {
                    sleepFn(RETRY_BACKOFF_MS * attempt)
                } else {
                    throw ex
                }
            }
        }

        throw lastError ?: RawCallableException(
            code = "internal",
            serverMessage = "Cloud Function '$functionName' failed without response."
        )
    }

    private suspend fun invokeOnce(
        functionName: String,
        payload: Map<String, Any?>,
        timeoutMs: Long
    ): Any? {
        return try {
            withTimeout(timeoutMs) {
                val customInvoker = rawInvoker
                if (customInvoker != null) {
                    customInvoker.invoke(functionName, payload, timeoutMs)
                } else {
                    val functions = functionsProvider()
                        ?: throw RawCallableException(
                            code = "unimplemented",
                            serverMessage = "Cloud Function '$functionName' is unavailable because Firebase is not initialized in this environment."
                        )
                    val callable = functions.getHttpsCallable(functionName)
                    callable.setTimeout(timeoutMs, TimeUnit.MILLISECONDS)
                    val result = callable.call(payload).await()
                    result.getData()
                }
            }
        } catch (ex: RawCallableException) {
            throw ex
        } catch (ex: FirebaseFunctionsException) {
            val mappedCode = mapFunctionsCode(ex.code)
            val detailsMap = extractDetailsMap(ex.details)
            Log.w(TAG, "Callable '$functionName' rejected with code=$mappedCode")
            throw RawCallableException(
                code = mappedCode,
                serverMessage = ex.message?.takeIf { it.isNotBlank() }
                    ?: "Cloud Function '$functionName' returned $mappedCode.",
                details = detailsMap
            )
        } catch (ex: kotlinx.coroutines.TimeoutCancellationException) {
            throw RawCallableException(
                code = "deadline-exceeded",
                serverMessage = "Cloud Function '$functionName' timed out after ${timeoutMs / 1000}s. Check your network connection."
            )
        } catch (ex: IOException) {
            throw RawCallableException(
                code = "unavailable",
                serverMessage = "Network error while contacting FINORA backend. Please check your connection."
            )
        } catch (ex: Exception) {
            Log.w(TAG, "Callable '$functionName' failed with ${ex.javaClass.simpleName}")
            throw RawCallableException(
                code = "internal",
                serverMessage = ex.message?.takeIf { it.isNotBlank() }
                    ?: "Unexpected error calling '$functionName'."
            )
        }
    }

    private fun coerceToResponseMap(rawData: Any?): Map<String, Any?> {
        if (rawData == null) return emptyMap()
        if (rawData is Map<*, *>) {
            return rawData.entries
                .filter { it.key is String }
                .associate { (k, v) -> k as String to v }
        }
        throw RawCallableException(
            code = "internal",
            serverMessage = "Malformed callable response payload (expected JSON object)."
        )
    }
}
