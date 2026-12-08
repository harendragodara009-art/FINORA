package com.example.core.firebase

import com.google.firebase.Firebase
import com.google.firebase.FirebaseNetworkException
import com.google.firebase.auth.EmailAuthProvider
import com.google.firebase.auth.FirebaseAuthException
import com.google.firebase.auth.FirebaseAuthInvalidCredentialsException
import com.google.firebase.auth.FirebaseAuthInvalidUserException
import com.google.firebase.auth.FirebaseAuthUserCollisionException
import com.google.firebase.auth.FirebaseAuthWeakPasswordException
import com.google.firebase.auth.auth
import com.google.firebase.auth.userProfileChangeRequest
import kotlinx.coroutines.tasks.await

sealed interface EmailAuthResult {
    data object Success : EmailAuthResult
    data class Error(
        val message: String,
        val isProviderDisabled: Boolean = false,
        val isAccountCollision: Boolean = false
    ) : EmailAuthResult
}

/**
 * Pure-Kotlin email/password validation and safe FirebaseAuth error mapper.
 * Never logs or persists plaintext passwords or reset tokens.
 */
object EmailAuthValidator {
    private val EMAIL_REGEX = Regex("^[A-Za-z0-9+_.-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}$")

    fun validateEmail(email: String): String? {
        val clean = email.trim()
        if (clean.isEmpty()) return "Please enter your email address."
        if (!EMAIL_REGEX.matches(clean)) return "Please enter a valid email address."
        return null
    }

    fun validateSignInPassword(password: String): String? {
        if (password.isEmpty()) return "Please enter your password."
        if (password.length < 6) return "Password must be at least 6 characters."
        return null
    }

    fun validateRegistration(
        email: String,
        password: String,
        confirmPassword: String
    ): String? {
        validateEmail(email)?.let { return it }
        if (password.length < 8) return "Create a password with at least 8 characters."
        if (!password.any { it.isLetter() } || !password.any { it.isDigit() }) {
            return "Password should include at least one letter and one number."
        }
        if (password != confirmPassword) return "Passwords do not match."
        return null
    }

    fun mapAuthError(throwable: Throwable): EmailAuthResult.Error {
        if (throwable is FirebaseNetworkException) {
            return EmailAuthResult.Error(
                message = "No internet connection. Please check your network and try again."
            )
        }
        val code = (throwable as? FirebaseAuthException)?.errorCode.orEmpty()
        return when {
            code == "ERROR_OPERATION_NOT_ALLOWED" -> EmailAuthResult.Error(
                message = "Email/Password sign-in is not yet enabled in Firebase Authentication. Enable it in Firebase Console → Authentication → Sign-in method → Email/Password, or use Google Sign-In.",
                isProviderDisabled = true
            )
            throwable is FirebaseAuthUserCollisionException || code == "ERROR_EMAIL_ALREADY_IN_USE" -> EmailAuthResult.Error(
                message = "An account with this email already exists. Sign in with Google or your existing password, then link methods safely in Settings → Account Security.",
                isAccountCollision = true
            )
            throwable is FirebaseAuthWeakPasswordException || code == "ERROR_WEAK_PASSWORD" -> EmailAuthResult.Error(
                message = "Please choose a stronger password (at least 8 characters with letters and numbers)."
            )
            throwable is FirebaseAuthInvalidUserException || code == "ERROR_USER_NOT_FOUND" -> EmailAuthResult.Error(
                message = "No FINORA account was found for that email. Try creating a new account or signing in with Google."
            )
            throwable is FirebaseAuthInvalidCredentialsException ||
                code == "ERROR_WRONG_PASSWORD" ||
                code == "ERROR_INVALID_CREDENTIAL" -> EmailAuthResult.Error(
                message = "Incorrect email or password. Double-check your credentials or use Forgot Password."
            )
            code == "ERROR_TOO_MANY_REQUESTS" -> EmailAuthResult.Error(
                message = "Too many attempts right now. Please wait a moment and try again."
            )
            code == "ERROR_PROVIDER_ALREADY_LINKED" -> EmailAuthResult.Error(
                message = "Email/Password sign-in is already linked to this FINORA account."
            )
            code == "ERROR_REQUIRES_RECENT_LOGIN" -> EmailAuthResult.Error(
                message = "For your security, please sign out and sign back in before linking a new login method."
            )
            else -> EmailAuthResult.Error(
                message = "Authentication could not be completed right now. Please verify your connection or use Google Sign-In."
            )
        }
    }
}

/**
 * Real Firebase Authentication email/password operations.
 * Uses Firebase Auth SDK exclusively (never custom passwords, never hardcoded secrets, never password logging).
 */
object FinoraEmailAuthService {

    suspend fun signInWithEmailPassword(email: String, password: String): EmailAuthResult {
        EmailAuthValidator.validateEmail(email)?.let { return EmailAuthResult.Error(it) }
        EmailAuthValidator.validateSignInPassword(password)?.let { return EmailAuthResult.Error(it) }
        return try {
            Firebase.auth.signInWithEmailAndPassword(email.trim(), password).await()
            EmailAuthResult.Success
        } catch (t: Throwable) {
            EmailAuthValidator.mapAuthError(t)
        }
    }

    suspend fun registerWithEmailPassword(
        email: String,
        password: String,
        confirmPassword: String,
        displayName: String? = null
    ): EmailAuthResult {
        EmailAuthValidator.validateRegistration(email, password, confirmPassword)?.let {
            return EmailAuthResult.Error(it)
        }
        return try {
            val result = Firebase.auth.createUserWithEmailAndPassword(email.trim(), password).await()
            val cleanName = displayName?.trim().orEmpty()
            if (cleanName.isNotEmpty()) {
                runCatching {
                    result.user?.updateProfile(userProfileChangeRequest { this.displayName = cleanName })?.await()
                }
            }
            EmailAuthResult.Success
        } catch (t: Throwable) {
            EmailAuthValidator.mapAuthError(t)
        }
    }

    suspend fun sendPasswordReset(email: String): EmailAuthResult {
        EmailAuthValidator.validateEmail(email)?.let { return EmailAuthResult.Error(it) }
        return try {
            Firebase.auth.sendPasswordResetEmail(email.trim()).await()
            EmailAuthResult.Success
        } catch (t: Throwable) {
            EmailAuthValidator.mapAuthError(t)
        }
    }

    /**
     * Safely links an Email/Password credential to an already authenticated FirebaseUser
     * (e.g. a Google-signed-in user who also wants password sign-in on the same verified email).
     * Never silently merges separate accounts.
     */
    suspend fun linkEmailPasswordToCurrentUser(
        password: String,
        confirmPassword: String
    ): EmailAuthResult {
        val currentUser = try {
            Firebase.auth.currentUser
        } catch (_: Throwable) {
            null
        } ?: return EmailAuthResult.Error("Please sign in first before linking a password.")

        val verifiedEmail = currentUser.email?.trim().orEmpty()
        if (verifiedEmail.isEmpty()) {
            return EmailAuthResult.Error("Your current account does not have an email address to link.")
        }
        if (currentUser.providerData.any { it.providerId == EmailAuthProvider.PROVIDER_ID }) {
            return EmailAuthResult.Error("Email/Password sign-in is already linked to this account.")
        }
        EmailAuthValidator.validateRegistration(verifiedEmail, password, confirmPassword)?.let {
            return EmailAuthResult.Error(it)
        }
        return try {
            val credential = EmailAuthProvider.getCredential(verifiedEmail, password)
            currentUser.linkWithCredential(credential).await()
            EmailAuthResult.Success
        } catch (t: Throwable) {
            EmailAuthValidator.mapAuthError(t)
        }
    }

    data class SignedInAccountProviders(
        val email: String?,
        val hasPassword: Boolean,
        val hasGoogle: Boolean
    )

    fun inspectSignedInProviders(): SignedInAccountProviders {
        val user = runCatching { Firebase.auth.currentUser }.getOrNull()
        val providerIds = user?.providerData?.map { it.providerId }.orEmpty()
        return SignedInAccountProviders(
            email = user?.email,
            hasPassword = providerIds.any { it == EmailAuthProvider.PROVIDER_ID },
            hasGoogle = providerIds.any { it == com.google.firebase.auth.GoogleAuthProvider.PROVIDER_ID }
        )
    }

    /**
     * Re-authenticates the currently signed-in user with their Email/Password credential
     * in-place WITHOUT signing out or deleting any local/cloud financial data.
     */
    suspend fun reauthenticateCurrentUserWithPassword(password: String): EmailAuthResult {
        if (password.isEmpty()) {
            return EmailAuthResult.Error("Please enter your account password to verify your identity.")
        }
        val currentUser = runCatching { Firebase.auth.currentUser }.getOrNull()
            ?: return EmailAuthResult.Error("No signed-in FINORA account found.")
        val email = currentUser.email?.trim().orEmpty()
        if (email.isEmpty()) {
            return EmailAuthResult.Error("Your account does not have an email/password credential attached.")
        }
        return try {
            val credential = EmailAuthProvider.getCredential(email, password)
            currentUser.reauthenticate(credential).await()
            EmailAuthResult.Success
        } catch (t: Throwable) {
            EmailAuthValidator.mapAuthError(t)
        }
    }
}
