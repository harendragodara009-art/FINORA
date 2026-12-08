package com.example.core.firebase

import android.app.Activity
import android.content.Context
import android.util.Log
import androidx.credentials.ClearCredentialStateRequest
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.NoCredentialException
import com.example.BuildConfig
import com.example.R
import com.google.android.libraries.identity.googleid.GetGoogleIdOption
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential.Companion.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.GoogleAuthProvider
import com.google.firebase.auth.auth
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext

/**
 * Observes FirebaseAuth state reactively for Compose root auth gating.
 */
fun FirebaseAuth.authStateFlow(): Flow<FirebaseUser?> = callbackFlow {
    val listener = FirebaseAuth.AuthStateListener { authInstance ->
        trySend(authInstance.currentUser)
    }
    addAuthStateListener(listener)
    awaitClose { removeAuthStateListener(listener) }
}

/**
 * Silent startup credential restoration using GetGoogleIdOption ONLY
 * (strictly one credential option per GetCredentialRequest for Android API 36 stability).
 */
fun attemptAutoSignIn(
    context: Context,
    credentialManager: CredentialManager,
    onAuthSuccess: () -> Unit,
    onUnauthenticated: () -> Unit,
    scope: CoroutineScope
) {
    val auth = try {
        Firebase.auth
    } catch (_: Exception) {
        onUnauthenticated()
        return
    }

    if (auth.currentUser != null) {
        onAuthSuccess()
        return
    }

    val clientId = try {
        context.getString(R.string.default_web_client_id)
    } catch (_: Exception) {
        onUnauthenticated()
        return
    }

    val googleIdOption = GetGoogleIdOption.Builder()
        .setFilterByAuthorizedAccounts(true)
        .setServerClientId(clientId)
        .setAutoSelectEnabled(true)
        .build()

    val request = GetCredentialRequest.Builder()
        .addCredentialOption(googleIdOption)
        .build()

    scope.launch {
        try {
            val credential = credentialManager.getCredential(context, request).credential
            if (credential is CustomCredential && credential.type == TYPE_GOOGLE_ID_TOKEN_CREDENTIAL) {
                val idToken = GoogleIdTokenCredential.createFrom(credential.data).idToken
                auth.signInWithCredential(GoogleAuthProvider.getCredential(idToken, null)).await()
                onAuthSuccess()
            } else {
                onUnauthenticated()
            }
        } catch (_: NoCredentialException) {
            onUnauthenticated()
        } catch (e: Exception) {
            if (BuildConfig.DEBUG) {
                Log.d("Auth", "Silent auto sign-in not available: ${e.message}")
            }
            onUnauthenticated()
        }
    }
}

/**
 * Interactive Google Sign-In using GetSignInWithGoogleOption ONLY
 * (strictly one credential option per GetCredentialRequest).
 */
fun onGoogleSignInClicked(
    context: Context,
    credentialManager: CredentialManager,
    onAuthSuccess: () -> Unit,
    onAuthError: (String) -> Unit,
    scope: CoroutineScope,
    onAuthCancelled: () -> Unit = {}
) {
    val clientId = try {
        context.getString(R.string.default_web_client_id)
    } catch (_: Exception) {
        onAuthError("Google Sign-In configuration missing: default_web_client_id not found.")
        return
    }

    val activityContext = context as? Activity
    if (activityContext == null) {
        onAuthError("Unable to launch Google Sign-In without an active screen.")
        return
    }

    val signInOption = GetSignInWithGoogleOption.Builder(serverClientId = clientId).build()
    val request = GetCredentialRequest.Builder()
        .addCredentialOption(signInOption)
        .build()

    scope.launch {
        try {
            val credential = credentialManager.getCredential(activityContext, request).credential
            if (credential is CustomCredential && credential.type == TYPE_GOOGLE_ID_TOKEN_CREDENTIAL) {
                val idToken = GoogleIdTokenCredential.createFrom(credential.data).idToken
                Firebase.auth.signInWithCredential(GoogleAuthProvider.getCredential(idToken, null)).await()
                onAuthSuccess()
            } else {
                onAuthError("Unexpected credential type received from Google Sign-In.")
            }
        } catch (e: GetCredentialCancellationException) {
            if (BuildConfig.DEBUG) {
                Log.w("Auth", "Google Sign-In flow cancelled or dismissed: ${e.message}")
            } else {
                Log.w("Auth", "Google Sign-In flow cancelled: ${e.javaClass.simpleName}")
            }
            onAuthCancelled()
        } catch (e: NoCredentialException) {
            if (BuildConfig.DEBUG) {
                Log.w("Auth", "No Google account available on device: ${e.message}")
            } else {
                Log.w("Auth", "No Google credential available: ${e.javaClass.simpleName}")
            }
            onAuthError("No Google account is configured on this device. Please add a Google account in device settings and try again.")
        } catch (e: Exception) {
            if (BuildConfig.DEBUG) {
                Log.e("Auth", "Google Sign-In failed", e)
            } else {
                Log.e("Auth", "Google Sign-In failed: ${e.javaClass.simpleName}")
            }
            onAuthError("Sign-in could not be completed. Please check your connection and try again.")
        }
    }
}

/**
 * Safe sign-out wrapped in NonCancellable so UI unmount cannot interrupt credential cleanup.
 * Clears Credential Manager state and sensitive in-memory state BEFORE Firebase.auth.signOut(),
 * while preserving all user cloud records in Firestore.
 */
fun performSafeSignOut(
    credentialManager: CredentialManager,
    scope: CoroutineScope,
    onClearLocalState: () -> Unit,
    onSignOutComplete: () -> Unit = {},
    onBeforeSignOut: suspend () -> Unit = {}
) {
    scope.launch {
        withContext(NonCancellable) {
            try {
                onBeforeSignOut()
            } catch (e: Exception) {
                if (BuildConfig.DEBUG) {
                    Log.w("Auth", "Pre-signout backend cleanup deferred: ${e.javaClass.simpleName}")
                }
            }
            try {
                onClearLocalState()
                credentialManager.clearCredentialState(ClearCredentialStateRequest())
            } catch (e: Exception) {
                if (BuildConfig.DEBUG) {
                    Log.w("Auth", "Failed to clear credential state cleanly: ${e.javaClass.simpleName}")
                }
            } finally {
                try {
                    Firebase.auth.signOut()
                } catch (e: Exception) {
                    if (BuildConfig.DEBUG) {
                        Log.w("Auth", "Firebase signOut encountered error: ${e.javaClass.simpleName}")
                    }
                }
                onSignOutComplete()
            }
        }
    }
}

/**
 * Re-authenticates the currently signed-in Google user in-place via Jetpack Credential Manager
 * WITHOUT signing out or deleting any local/cloud financial data. Used for safe Forgot PIN recovery.
 */
fun reauthenticateCurrentUserWithGoogle(
    context: Context,
    credentialManager: CredentialManager,
    onReauthSuccess: () -> Unit,
    onReauthError: (String) -> Unit,
    scope: CoroutineScope,
    onReauthCancelled: () -> Unit = {}
) {
    val currentUser = runCatching { Firebase.auth.currentUser }.getOrNull()
    if (currentUser == null) {
        onReauthError("No signed-in FINORA account found.")
        return
    }
    val clientId = try {
        context.getString(R.string.default_web_client_id)
    } catch (_: Exception) {
        onReauthError("Google Sign-In configuration missing: default_web_client_id not found.")
        return
    }
    val activityContext = context as? Activity
    if (activityContext == null) {
        onReauthError("Unable to verify Google account without an active screen.")
        return
    }

    val signInOption = GetSignInWithGoogleOption.Builder(serverClientId = clientId).build()
    val request = GetCredentialRequest.Builder()
        .addCredentialOption(signInOption)
        .build()

    scope.launch {
        try {
            val credential = credentialManager.getCredential(activityContext, request).credential
            if (credential is CustomCredential && credential.type == TYPE_GOOGLE_ID_TOKEN_CREDENTIAL) {
                val idToken = GoogleIdTokenCredential.createFrom(credential.data).idToken
                currentUser.reauthenticate(GoogleAuthProvider.getCredential(idToken, null)).await()
                onReauthSuccess()
            } else {
                onReauthError("Unexpected credential type received during Google verification.")
            }
        } catch (_: GetCredentialCancellationException) {
            onReauthCancelled()
        } catch (_: NoCredentialException) {
            onReauthError("No Google account is available on this device.")
        } catch (e: Exception) {
            if (BuildConfig.DEBUG) {
                Log.w("Auth", "Google re-authentication failed: ${e.javaClass.simpleName}")
            }
            onReauthError("Google verification failed. Make sure you select the same account (${currentUser.email ?: "signed-in account"}) and try again.")
        }
    }
}
