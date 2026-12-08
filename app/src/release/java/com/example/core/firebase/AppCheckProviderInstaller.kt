package com.example.core.firebase

import android.content.Context
import android.content.Intent
import android.util.Log
import com.google.firebase.Firebase
import com.google.firebase.appcheck.appCheck
import com.google.firebase.appcheck.playintegrity.PlayIntegrityAppCheckProviderFactory

/**
 * Release-variant App Check provider installer.
 * Strictly installs PlayIntegrityAppCheckProviderFactory ONLY — zero references to
 * DebugAppCheckProviderFactory and ignores any launch intent extras.
 */
internal object AppCheckProviderInstaller {
    private const val TAG = "FinoraAppCheck"

    fun isValidDebugSecret(secret: String?): Boolean = false

    fun install(
        context: Context,
        intent: Intent?,
        isDebugBuild: Boolean
    ): AppCheckProviderMode {
        Firebase.appCheck.installAppCheckProviderFactory(
            PlayIntegrityAppCheckProviderFactory.getInstance()
        )
        Log.i(TAG, "App Check Play Integrity provider installed (enforcement controlled in Firebase Console).")
        return AppCheckProviderMode.PLAY_INTEGRITY_PROVIDER
    }
}
