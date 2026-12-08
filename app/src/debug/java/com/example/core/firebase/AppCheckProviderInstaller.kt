package com.example.core.firebase

import android.content.Context
import android.content.Intent
import android.util.Log
import com.google.firebase.Firebase
import com.google.firebase.FirebaseApp
import com.google.firebase.appcheck.appCheck
import com.google.firebase.appcheck.debug.DebugAppCheckProviderFactory
import com.google.firebase.appcheck.playintegrity.PlayIntegrityAppCheckProviderFactory

/**
 * Debug-variant App Check provider installer.
 * Compiled ONLY into debug builds (`src/debug`), keeping `firebase-appcheck-debug`
 * completely out of release artifacts.
 */
internal object AppCheckProviderInstaller {
    private const val TAG = "FinoraAppCheck"
    internal const val STANDARD_DEBUG_TOKEN_EXTRA = "FIREBASE_APPCHECK_DEBUG_TOKEN"
    internal const val LEGACY_DEBUG_SECRET_EXTRA = "firebase_appcheck_debug_secret"
    internal const val DEBUG_SECRET_PREF_KEY = "com.google.firebase.appcheck.debug.DEBUG_SECRET"
    private val UUID_PATTERN = Regex(
        "^[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}$"
    )

    fun isValidDebugSecret(secret: String?): Boolean {
        val trimmed = secret?.trim() ?: return false
        return UUID_PATTERN.matches(trimmed)
    }

    internal fun extractDebugSecret(intent: Intent?): String? {
        val standard = intent?.getStringExtra(STANDARD_DEBUG_TOKEN_EXTRA)?.trim()
        if (!standard.isNullOrEmpty()) return standard
        val legacy = intent?.getStringExtra(LEGACY_DEBUG_SECRET_EXTRA)?.trim()
        return legacy?.takeIf { it.isNotEmpty() }
    }

    internal fun persistDebugSecretSync(
        context: Context,
        persistenceKey: String,
        debugSecret: String
    ): Boolean {
        if (!isValidDebugSecret(debugSecret)) return false
        val prefsName = "com.google.firebase.appcheck.debug.store.$persistenceKey"
        // Synchronous commit() is required before installAppCheckProviderFactory() so
        // DebugAppCheckProviderFactory always reads the injected token on first initialization.
        return context.getSharedPreferences(prefsName, Context.MODE_PRIVATE)
            .edit()
            .putString(DEBUG_SECRET_PREF_KEY, debugSecret.trim())
            .commit()
    }

    fun install(
        context: Context,
        intent: Intent?,
        isDebugBuild: Boolean
    ): AppCheckProviderMode {
        return if (isDebugBuild) {
            // Optional QA debug-secret injection via launch intent only — strictly UUID-validated, NEVER hardcoded.
            val debugSecret = extractDebugSecret(intent)
            if (!debugSecret.isNullOrEmpty()) {
                if (!persistDebugSecretSync(context, FirebaseApp.getInstance().persistenceKey, debugSecret)) {
                    Log.w(TAG, "Ignored malformed App Check debug secret launch extra.")
                }
            }
            Firebase.appCheck.installAppCheckProviderFactory(
                DebugAppCheckProviderFactory.getInstance()
            )
            Log.i(TAG, "App Check Debug provider installed (non-enforced mode).")
            AppCheckProviderMode.DEBUG_PROVIDER
        } else {
            Firebase.appCheck.installAppCheckProviderFactory(
                PlayIntegrityAppCheckProviderFactory.getInstance()
            )
            Log.i(TAG, "App Check Play Integrity provider installed (enforcement controlled in Firebase Console).")
            AppCheckProviderMode.PLAY_INTEGRITY_PROVIDER
        }
    }
}
