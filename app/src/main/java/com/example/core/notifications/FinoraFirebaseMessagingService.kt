package com.example.core.notifications

import android.util.Log
import com.example.BuildConfig
import com.example.core.backend.DevicePlatformWire
import com.example.core.backend.FinoraBackendClient
import com.example.core.backend.FirebaseFunctionsCallableTransport
import com.example.core.backend.RegisterFcmTokenRequest
import com.example.core.preferences.PreferencesStore
import com.google.firebase.Firebase
import com.google.firebase.FirebaseApp
import com.google.firebase.auth.auth
import com.google.firebase.messaging.FirebaseMessaging
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import java.security.MessageDigest
import java.util.Calendar

/**
 * Production Firebase Cloud Messaging service for FINORA.
 *
 * Security & Privacy Guarantees:
 * - Never logs raw FCM tokens or sensitive financial amounts.
 * - Registers refreshed FCM tokens securely through Cloud Functions v2 bound to the installation deviceId.
 * - Drops financial push payloads when no authenticated user session is active.
 * - Enforces category preferences, quiet hours, lock-screen redaction, allowlisted deep links,
 *   and per-user duplicate notification ID suppression before showing any system notification.
 */
class FinoraFirebaseMessagingService : FirebaseMessagingService() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onNewToken(token: String) {
        super.onNewToken(token)
        val cleanToken = token.trim()
        if (cleanToken.length !in 32..4096) return

        serviceScope.launch {
            runCatching {
                val appContext = applicationContext
                val prefsStore = PreferencesStore(appContext)
                prefsStore.saveLastFcmToken(cleanToken)

                val currentUser = runCatching { Firebase.auth.currentUser }.getOrNull()
                if (currentUser != null) {
                    val deviceId = prefsStore.getOrCreateInstallationDeviceId()
                    val backendClient = FinoraBackendClient(FirebaseFunctionsCallableTransport())
                    backendClient.registerFcmToken(
                        RegisterFcmTokenRequest(
                            token = cleanToken,
                            deviceId = deviceId,
                            platform = DevicePlatformWire.ANDROID,
                            appVersion = BuildConfig.VERSION_NAME
                        )
                    )
                }
            }.onFailure { err ->
                Log.w(TAG, "FCM token sync deferred: ${err.javaClass.simpleName}")
            }
        }
    }

    override fun onMessageReceived(message: RemoteMessage) {
        super.onMessageReceived(message)
        serviceScope.launch {
            runCatching {
                val currentUid = runCatching { Firebase.auth.currentUser?.uid }.getOrNull()
                if (currentUid.isNullOrBlank()) {
                    // Never display account financial notifications when signed out
                    return@launch
                }

                val targetUidHash = message.data["targetUidHash"]
                if (!matchesTargetUidHash(currentUid, targetUidHash)) {
                    Log.w(TAG, "Dropped FCM payload intended for a different account.")
                    return@launch
                }

                val appContext = applicationContext
                val prefsStore = PreferencesStore(appContext)
                val prefs = prefsStore.preferencesFlow.first()
                val seenIds = prefsStore.getSeenNotificationIdsForUser(currentUid)

                val payload = parseRemoteMessagePayload(
                    data = message.data,
                    fallbackMessageId = message.messageId,
                    fallbackTitle = message.notification?.title,
                    fallbackBody = message.notification?.body
                )

                val cal = Calendar.getInstance()
                val minutesOfDay = cal.get(Calendar.HOUR_OF_DAY) * 60 + cal.get(Calendar.MINUTE)

                when (
                    val processed = NotificationPayloadProcessor.process(
                        payload = payload,
                        preferences = prefs,
                        currentMinutesOfDay = minutesOfDay,
                        seenNotificationIds = seenIds
                    )
                ) {
                    is ProcessedNotificationResult.ReadyToDisplay -> {
                        prefsStore.recordSeenNotificationId(currentUid, processed.notificationId)
                        FinoraNotificationManager.postIfPermitted(
                            context = appContext,
                            processed = processed,
                            vibrationEnabled = prefs.notificationVibrationEnabled,
                            soundEnabled = prefs.notificationSoundEnabled
                        )
                    }
                    is ProcessedNotificationResult.Suppressed -> {
                        Log.i(TAG, "Notification suppressed: ${processed.reason}")
                    }
                    is ProcessedNotificationResult.RejectedInvalidPayload -> {
                        Log.w(TAG, "Rejected malformed FCM payload: ${processed.reason}")
                    }
                }
            }.onFailure { err ->
                Log.w(TAG, "Failed handling FCM message safely: ${err.javaClass.simpleName}")
            }
        }
    }

    override fun onDestroy() {
        serviceScope.cancel()
        super.onDestroy()
    }

    companion object {
        private const val TAG = "FinoraFcmService"

        /**
         * Verifies the 16-char lowercase SHA-256 prefix emitted by Cloud Functions (`targetUidHash`)
         * so a shared device never displays an account A notification after account B signs in.
         * Returns true when `targetUidHash` is absent/blank for backward compatibility.
         */
        fun matchesTargetUidHash(currentUid: String, targetUidHash: String?): Boolean {
            val expected = targetUidHash?.trim()?.lowercase().orEmpty()
            if (expected.isEmpty()) return true
            if (currentUid.isBlank()) return false
            val digest = MessageDigest.getInstance("SHA-256")
                .digest(currentUid.toByteArray(Charsets.UTF_8))
                .joinToString("") { "%02x".format(it) }
                .take(16)
            return digest == expected
        }

        fun parseRemoteMessagePayload(
            data: Map<String, String>,
            fallbackMessageId: String? = null,
            fallbackTitle: String? = null,
            fallbackBody: String? = null
        ): IncomingNotificationPayload {
            val id = data["notificationId"]?.takeIf { it.isNotBlank() }
                ?: data["idempotencyKey"]?.takeIf { it.isNotBlank() }
                ?: fallbackMessageId
            val categoryId = data["categoryId"] ?: data["channelId"]
            val title = data["title"]?.takeIf { it.isNotBlank() } ?: fallbackTitle
            val detailedBody = data["detailedBody"]?.takeIf { it.isNotBlank() }
                ?: data["body"]?.takeIf { it.isNotBlank() }
                ?: fallbackBody
            val lockScreenSafeBody = data["lockScreenSafeBody"]?.takeIf { it.isNotBlank() }
                ?: data["safeBody"]?.takeIf { it.isNotBlank() }
            val deepLinkRoute = data["deepLinkRoute"] ?: data["route"]
            val workspaceId = data["workspaceId"]

            return IncomingNotificationPayload(
                notificationId = id,
                categoryId = categoryId,
                title = title,
                detailedBody = detailedBody,
                lockScreenSafeBody = lockScreenSafeBody,
                deepLinkRoute = deepLinkRoute,
                workspaceId = workspaceId
            )
        }

        /**
         * Fetches the current FCM registration token safely without ever logging the token value.
         */
        suspend fun fetchCurrentTokenSafely(): String? {
            return try {
                FirebaseApp.getInstance()
                FirebaseMessaging.getInstance().token.await()?.trim()?.takeIf { it.length in 32..4096 }
            } catch (_: Exception) {
                null
            }
        }
    }
}
