package com.example.core.firebase

import android.util.Log
import com.example.BuildConfig
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import org.json.JSONArray
import org.json.JSONObject

enum class OperationType(val value: String) {
    CREATE("create"),
    UPDATE("update"),
    DELETE("delete"),
    LIST("list"),
    GET("get"),
    WRITE("write"),
}

internal fun maskUidForDiagnostics(uid: String?): String? {
    val trimmed = uid?.trim().orEmpty()
    if (trimmed.isEmpty()) return null
    return if (trimmed.length > 4) "***${trimmed.takeLast(4)}" else "***"
}

/**
 * Structured Firestore error logger matching FINORA security diagnostics.
 * Unwraps nested CancellationException / FirebaseFirestoreException chains and logs a
 * PII-redacted JSON payload to Logcat without exposing emails, full UIDs, or credentials.
 */
fun handleFirestoreError(
    exception: Throwable,
    operationType: OperationType,
    path: String?
): String {
    val causes = generateSequence(exception) { it.cause }
    val rootError = causes.firstOrNull { it is FirebaseFirestoreException }
        ?: causes.firstOrNull { it !is CancellationException }
        ?: exception

    val currentUser = try {
        FirebaseAuth.getInstance().currentUser
    } catch (_: Exception) {
        null
    }

    val providerIds = currentUser?.providerData
        ?.mapNotNull { it.providerId.takeIf(String::isNotBlank) }
        ?.distinct()
        ?: emptyList()

    val authInfoJson = JSONObject().apply {
        put("isSignedIn", currentUser != null)
        put("uidSuffix", maskUidForDiagnostics(currentUser?.uid))
        put("emailVerified", currentUser?.isEmailVerified)
        put("providerIds", JSONArray(providerIds))
    }

    val errorCode = (rootError as? FirebaseFirestoreException)?.code?.name
        ?: rootError::class.java.simpleName

    val errorInfoJson = JSONObject().apply {
        put("errorCode", errorCode)
        if (BuildConfig.DEBUG) {
            put("error", rootError.message?.take(200) ?: errorCode)
        }
        put("operationType", operationType.value)
        put("path", path)
        put("authInfo", authInfoJson)
    }

    val jsonString = errorInfoJson.toString()
    if (BuildConfig.DEBUG) {
        Log.e("FirestoreError", "Firestore Error: $jsonString")
    } else {
        Log.w("FirestoreError", "Firestore op=${operationType.value} code=$errorCode")
    }
    return jsonString
}

/**
 * Maps Firestore and network exceptions to user-friendly, non-technical messages.
 */
fun friendlyFirestoreErrorMessage(exception: Throwable, fallback: String): String {
    val firestoreException = generateSequence(exception) { it.cause }
        .filterIsInstance<FirebaseFirestoreException>()
        .firstOrNull()
    return when (firestoreException?.code) {
        FirebaseFirestoreException.Code.PERMISSION_DENIED ->
            "You do not have permission to perform this action in the selected workspace."
        FirebaseFirestoreException.Code.UNAVAILABLE ->
            "Cloud database is temporarily unavailable. Your changes will sync when connectivity resumes."
        FirebaseFirestoreException.Code.FAILED_PRECONDITION ->
            "This record changed on another device. Refresh and review before retrying."
        FirebaseFirestoreException.Code.RESOURCE_EXHAUSTED ->
            "Cloud database daily quota reached. Please try again later or upgrade your Firebase plan."
        FirebaseFirestoreException.Code.UNAUTHENTICATED ->
            "Your session expired. Please sign in again to continue."
        else -> fallback
    }
}
