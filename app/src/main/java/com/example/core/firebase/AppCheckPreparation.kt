package com.example.core.firebase

import android.content.Context
import android.content.Intent
import android.util.Log
import com.example.BuildConfig
import com.google.firebase.Firebase
import com.google.firebase.FirebaseApp
import com.google.firebase.appcheck.appCheck
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeout

enum class AppCheckProviderMode {
    UNINITIALIZED,
    DEBUG_PROVIDER,
    PLAY_INTEGRITY_PROVIDER,
    FAILED
}

sealed interface AppCheckTokenResult {
    data class Acquired(val expireTimeMillis: Long) : AppCheckTokenResult
    data class Unavailable(val reason: String) : AppCheckTokenResult
}

/**
 * Production-ready, non-enforced Firebase App Check integration:
 * - Debug builds (`src/debug`) install DebugAppCheckProviderFactory (never hardcoded in source; UUID-validated extra only).
 * - Release builds (`src/release`) install PlayIntegrityAppCheckProviderFactory exclusively (`firebase-appcheck-debug` excluded).
 * - Handles token acquisition failures safely without crashing or introducing insecure bypasses.
 * - Cloud Functions keep enforceAppCheck = false until debug/release tokens & SHA-256 are verified in Console.
 */
object AppCheckPreparation {
    private const val TAG = "FinoraAppCheck"
    private const val TOKEN_FETCH_TIMEOUT_MS = 8_000L

    @Volatile
    var activeProviderMode: AppCheckProviderMode = AppCheckProviderMode.UNINITIALIZED
        private set

    fun isValidDebugSecretFormat(secret: String?): Boolean =
        AppCheckProviderInstaller.isValidDebugSecret(secret)

    fun prepareIfConfigured(
        context: Context,
        intent: Intent? = null,
        isDebugBuild: Boolean = BuildConfig.DEBUG
    ): AppCheckProviderMode {
        return try {
            if (FirebaseApp.getApps(context).isEmpty()) {
                FirebaseApp.initializeApp(context)
            }
            if (FirebaseApp.getApps(context).isEmpty()) {
                Log.i(TAG, "FirebaseApp not initialized in current environment; App Check not installed.")
                activeProviderMode = AppCheckProviderMode.UNINITIALIZED
                return activeProviderMode
            }

            activeProviderMode = AppCheckProviderInstaller.install(
                context = context,
                intent = intent,
                isDebugBuild = isDebugBuild
            )
            activeProviderMode
        } catch (e: Exception) {
            // Never crash startup; do not silently bypass security — report FAILED mode honestly
            activeProviderMode = AppCheckProviderMode.FAILED
            Log.w(TAG, "App Check provider installation failed: ${e.javaClass.simpleName}")
            activeProviderMode
        }
    }

    /**
     * Safely requests an App Check token without ever logging the token string.
     * Callers receive an explicit Acquired or Unavailable status rather than a crash or spoofed token.
     */
    suspend fun checkTokenAvailability(
        forceRefresh: Boolean = false,
        tokenFetcher: suspend (Boolean) -> Long = { refresh ->
            val token = Firebase.appCheck.getAppCheckToken(refresh).await()
            token.expireTimeMillis
        }
    ): AppCheckTokenResult {
        return try {
            val expiryMs = withTimeout(TOKEN_FETCH_TIMEOUT_MS) {
                tokenFetcher(forceRefresh)
            }
            if (expiryMs <= 0L) {
                AppCheckTokenResult.Unavailable("App Check token expiration metadata unavailable.")
            } else {
                AppCheckTokenResult.Acquired(expireTimeMillis = expiryMs)
            }
        } catch (e: Exception) {
            Log.w(TAG, "App Check token acquisition unavailable: ${e.javaClass.simpleName}")
            AppCheckTokenResult.Unavailable(
                "App Check attestation unavailable (${e.javaClass.simpleName})."
            )
        }
    }
}
