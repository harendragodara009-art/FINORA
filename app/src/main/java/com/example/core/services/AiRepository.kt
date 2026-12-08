package com.example.core.services

import android.util.Log
import com.example.core.model.WorkspaceType
import com.google.firebase.Firebase
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.mapNotNull
import kotlinx.coroutines.withTimeout

enum class AiErrorCategory {
    VALIDATION,
    UNAUTHENTICATED,
    APP_CHECK_OR_CONFIG,
    NETWORK,
    QUOTA,
    TIMEOUT,
    UNKNOWN
}

data class AiChatMessage(
    val id: String,
    val isUser: Boolean,
    val text: String,
    val timestampEpochMs: Long = System.currentTimeMillis(),
    val isStreaming: Boolean = false,
    val isError: Boolean = false,
    val errorCategory: AiErrorCategory? = null
)

sealed interface AiResponseState {
    data object Idle : AiResponseState
    data object Loading : AiResponseState
    data class Streaming(val partialText: String) : AiResponseState
    data class Success(
        val prompt: String,
        val responseText: String,
        val workspace: WorkspaceType,
        val modelId: String
    ) : AiResponseState
    data class SamplePreview(
        val prompt: String,
        val responseText: String,
        val workspace: WorkspaceType,
        val requiresFirebaseNotice: String
    ) : AiResponseState
    data class Error(
        val message: String,
        val category: AiErrorCategory = AiErrorCategory.UNKNOWN,
        val isConfigurationIssue: Boolean = false
    ) : AiResponseState
}

/**
 * Single AI boundary interface for FINORA.
 * Supports real streaming Firebase AI Logic inference with strict workspace-scoped context
 * and zero hardcoded client API keys.
 */
interface AiRepository {
    val isLiveBackendConnected: Boolean
    val modelName: String
    suspend fun askAssistant(
        prompt: String,
        activeWorkspace: WorkspaceType,
        scopedFinancialContext: String = "",
        onStreamChunk: (String) -> Unit = {}
    ): AiResponseState
}

/**
 * Pluggable streaming transport for [FirebaseAiLogicRepository].
 * Production uses [FirebaseAiModelStreamTransport]; unit tests inject a deterministic mock
 * transport to verify streaming, empty responses, timeouts, network/quota/auth/config failures,
 * cancellation, and anti-fabrication behavior without fabricating live AI calls.
 */
fun interface AiModelStreamTransport {
    fun generateContentStream(fullPrompt: String): Flow<String>
}

private class FirebaseAiModelStreamTransport(
    private val modelName: String
) : AiModelStreamTransport {
    private val generativeModel by lazy {
        Firebase.ai.generativeModel(
            modelName = modelName,
            generationConfig = generationConfig {
                // Required for gemini-3.8-flash: prevents unbounded MEDIUM thinking
                // that causes 60s request timeouts (MINIMAL is unsupported on 3.8-flash).
                thinkingConfig = thinkingConfig {
                    thinkingLevel = ThinkingLevel.LOW
                }
            },
            systemInstruction = content { text(FinoraAiContextBuilder.SYSTEM_INSTRUCTION) }
        )
    }

    override fun generateContentStream(fullPrompt: String): Flow<String> =
        generativeModel.generateContentStream(fullPrompt).mapNotNull { chunk ->
            chunk.text?.takeIf { it.isNotEmpty() }
        }
}

/**
 * Production Firebase AI Logic implementation using Gemini via Firebase AI SDK + App Check.
 * - Zero hardcoded API keys.
 * - Model: `gemini-3.8-flash` with `ThinkingLevel.LOW` explicitly configured.
 * - Lazy model instantiation (never crashes app startup or Robolectric tests).
 * - Uses streaming (`generateContentStream`) with a 60s timeout and cooperative cancellation.
 * - Surfaces transparent, honest error messages when `ai_logic` provisioning, App Check
 *   attestation, authentication, network connectivity, or quota prevents live inference
 *   (NEVER fabricates financial answers).
 */
class FirebaseAiLogicRepository(
    override val modelName: String = DEFAULT_MODEL_NAME,
    private val transport: AiModelStreamTransport = FirebaseAiModelStreamTransport(modelName),
    private val requestTimeoutMs: Long = REQUEST_TIMEOUT_MS
) : AiRepository {

    companion object {
        private const val TAG = "FinoraAiLogic"
        const val DEFAULT_MODEL_NAME = "gemini-3.8-flash"
        const val REQUEST_TIMEOUT_MS = 60_000L

        internal fun classifyError(error: Throwable): AiResponseState.Error {
            val raw = buildString {
                append(error.javaClass.simpleName)
                append(": ")
                append(error.message.orEmpty())
                error.cause?.let { c ->
                    append(" | ")
                    append(c.javaClass.simpleName)
                    append(": ")
                    append(c.message.orEmpty())
                }
            }.lowercase()

            return when {
                error is kotlinx.coroutines.TimeoutCancellationException ||
                    raw.contains("timeout") || raw.contains("timed out") || raw.contains("deadline_exceeded") -> {
                    AiResponseState.Error(
                        message = "The AI request timed out after 60 seconds. Please check your connection and try again.",
                        category = AiErrorCategory.TIMEOUT,
                        isConfigurationIssue = false
                    )
                }
                raw.contains("401") || raw.contains("unauthenticated") ||
                    raw.contains("invalid id token") || raw.contains("auth token") ||
                    raw.contains("user not signed in") -> {
                    AiResponseState.Error(
                        message = "Your authentication session is invalid or expired. Sign in again to use FINORA AI.",
                        category = AiErrorCategory.UNAUTHENTICATED,
                        isConfigurationIssue = false
                    )
                }
                raw.contains("403") || raw.contains("app check") || raw.contains("appcheck") ||
                    raw.contains("attestation") || raw.contains("firebaseai") ||
                    raw.contains("api has not been used") || raw.contains("not enabled") ||
                    raw.contains("permission_denied") || raw.contains("permission denied") ||
                    raw.contains("firebaseapp is not initialized") -> {
                    AiResponseState.Error(
                        message = "Live Gemini AI requires Firebase AI Logic (ai_logic) and App Check attestation to be enabled for this Firebase project. No fabricated response was generated.",
                        category = AiErrorCategory.APP_CHECK_OR_CONFIG,
                        isConfigurationIssue = true
                    )
                }
                raw.contains("429") || raw.contains("quota") || raw.contains("resource_exhausted") || raw.contains("rate limit") -> {
                    AiResponseState.Error(
                        message = "AI service quota is temporarily reached. Please wait a moment and try again.",
                        category = AiErrorCategory.QUOTA,
                        isConfigurationIssue = false
                    )
                }
                raw.contains("unable to resolve host") || raw.contains("unknownhost") ||
                    raw.contains("network") || raw.contains("offline") ||
                    raw.contains("failed to connect") || raw.contains("ioexception") -> {
                    AiResponseState.Error(
                        message = "You appear to be offline or have an unstable connection. Reconnect to use FINORA AI.",
                        category = AiErrorCategory.NETWORK,
                        isConfigurationIssue = false
                    )
                }
                else -> {
                    AiResponseState.Error(
                        message = "FINORA AI could not complete your request right now. Please try again shortly.",
                        category = AiErrorCategory.UNKNOWN,
                        isConfigurationIssue = false
                    )
                }
            }
        }
    }

    override val isLiveBackendConnected: Boolean = true

    override suspend fun askAssistant(
        prompt: String,
        activeWorkspace: WorkspaceType,
        scopedFinancialContext: String,
        onStreamChunk: (String) -> Unit
    ): AiResponseState {
        val cleaned = prompt.trim()
        if (cleaned.isEmpty()) {
            return AiResponseState.Error(
                message = "Please enter a financial question for FINORA AI.",
                category = AiErrorCategory.VALIDATION
            )
        }
        if (cleaned.length > 1500) {
            return AiResponseState.Error(
                message = "Please keep your question under 1,500 characters.",
                category = AiErrorCategory.VALIDATION
            )
        }
        if (scopedFinancialContext.isBlank()) {
            return AiResponseState.Error(
                message = "Sign in to an active workspace before asking FINORA AI about your financial data.",
                category = AiErrorCategory.UNAUTHENTICATED
            )
        }

        val fullPrompt = buildString {
            appendLine(scopedFinancialContext)
            appendLine()
            appendLine("=== USER QUESTION ===")
            appendLine(cleaned)
        }

        return try {
            val accumulated = StringBuilder()
            withTimeout(requestTimeoutMs) {
                transport.generateContentStream(fullPrompt).collect { piece ->
                    if (piece.isNotEmpty()) {
                        accumulated.append(piece)
                        onStreamChunk(accumulated.toString())
                    }
                }
            }
            val finalResponse = accumulated.toString().trim()
            if (finalResponse.isEmpty()) {
                AiResponseState.Error(
                    message = "FINORA AI returned an empty response. Please rephrase your question and try again.",
                    category = AiErrorCategory.UNKNOWN
                )
            } else {
                AiResponseState.Success(
                    prompt = cleaned,
                    responseText = finalResponse,
                    workspace = activeWorkspace,
                    modelId = modelName
                )
            }
        } catch (e: kotlinx.coroutines.TimeoutCancellationException) {
            classifyError(e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Firebase AI Logic request failed: ${e.javaClass.simpleName}")
            classifyError(e)
        }
    }
}

/**
 * Explicit placeholder implementation retained strictly for offline contract testing.
 * Clearly labels every output as a sample preview and never claims live AI connectivity.
 */
class PlaceholderAiRepository : AiRepository {
    override val isLiveBackendConnected: Boolean = false
    override val modelName: String = "contract-preview"

    override suspend fun askAssistant(
        prompt: String,
        activeWorkspace: WorkspaceType,
        scopedFinancialContext: String,
        onStreamChunk: (String) -> Unit
    ): AiResponseState {
        val cleaned = prompt.trim()
        if (cleaned.isEmpty()) {
            return AiResponseState.Error(
                message = "Please enter a financial question to preview the AI contract.",
                category = AiErrorCategory.VALIDATION
            )
        }
        delay(120L)
        val workspaceName = activeWorkspace.name.lowercase().replaceFirstChar { it.uppercase() }
        val sampleAnswer = buildString {
            appendLine("[SAMPLE PREVIEW — NOT LIVE AI]")
            appendLine()
            appendLine("Scoped Workspace: $workspaceName (${activeWorkspace.id})")
            appendLine("Query Received: \"$cleaned\"")
        }
        return AiResponseState.SamplePreview(
            prompt = cleaned,
            responseText = sampleAnswer,
            workspace = activeWorkspace,
            requiresFirebaseNotice = "AI features require enabling Firebase AI Logic to connect to live Gemini models."
        )
    }
}
