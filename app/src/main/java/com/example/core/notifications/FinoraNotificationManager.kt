package com.example.core.notifications

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.RingtoneManager
import android.os.Build
import android.os.Vibrator
import android.os.VibratorManager
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * In-process safe deep-link bus populated when a user taps a FINORA notification.
 * Strictly validates routes through [NotificationPayloadProcessor.resolveSafeDeepLink].
 */
object FinoraDeepLinkBus {
    private val _pendingRoute = MutableStateFlow<String?>(null)
    val pendingRoute: StateFlow<String?> = _pendingRoute.asStateFlow()

    fun publish(rawRoute: String?) {
        val safe = NotificationPayloadProcessor.resolveSafeDeepLink(rawRoute)
        _pendingRoute.value = safe
    }

    fun consume() {
        _pendingRoute.value = null
    }
}

data class NotificationChannelSpec(
    val id: String,
    val name: String,
    val description: String,
    val importance: Int,
    val enableVibration: Boolean = true,
    val enableSound: Boolean = true
)

/**
 * Honest runtime snapshot of Android notification & vibration environment.
 * Surfaces OS-level restrictions (permission denied, Do Not Disturb, silent mode,
 * or missing vibrator hardware) without pretending vibration works when blocked.
 */
data class NotificationVibrationEnvironment(
    val hasNotificationPermission: Boolean,
    val hasVibratorHardware: Boolean,
    val isDoNotDisturbActive: Boolean,
    val isRingerSilent: Boolean
) {
    val canVibrateNormally: Boolean
        get() = hasNotificationPermission && hasVibratorHardware && !isDoNotDisturbActive && !isRingerSilent

    fun restrictionSummary(): String? = when {
        !hasNotificationPermission ->
            "Notification permission is currently denied in Android Settings. Allow notifications to receive sound and vibration alerts."
        !hasVibratorHardware ->
            "This device does not report a vibration motor. Notifications will use sound/visual alerts only."
        isDoNotDisturbActive ->
            "Android Do Not Disturb is active and may silence notification sound and vibration."
        isRingerSilent ->
            "Device ringer is set to Silent. Android may suppress notification sound and vibration until ringer/vibrate mode is restored."
        else -> null
    }
}

/**
 * Manages Android 8+ NotificationChannels for all 9 FINORA categories, preference-aware
 * vibration/sound channel routing, Android 13+ POST_NOTIFICATIONS permission checks,
 * lock-screen redaction, and safe deep-link intents.
 */
object FinoraNotificationManager {
    const val EXTRA_DEEP_LINK_ROUTE = "finora_deep_link_route"
    const val EXTRA_NOTIFICATION_ID = "finora_notification_id"

    /**
     * Clean, short, double-pulse vibration pattern (0ms delay, 120ms pulse, 80ms pause, 120ms pulse).
     */
    val FINORA_VIBRATION_PATTERN: LongArray = longArrayOf(0L, 120L, 80L, 120L)

    fun channelSpecs(): List<NotificationChannelSpec> = listOf(
        NotificationChannelSpec(
            id = NotificationCategory.SECURITY_ALERTS.id,
            name = NotificationCategory.SECURITY_ALERTS.title,
            description = NotificationCategory.SECURITY_ALERTS.description,
            importance = NotificationManager.IMPORTANCE_HIGH
        ),
        NotificationChannelSpec(
            id = NotificationCategory.BILL_DUE_REMINDERS.id,
            name = NotificationCategory.BILL_DUE_REMINDERS.title,
            description = NotificationCategory.BILL_DUE_REMINDERS.description,
            importance = NotificationManager.IMPORTANCE_DEFAULT
        ),
        NotificationChannelSpec(
            id = NotificationCategory.BUDGET_WARNINGS.id,
            name = NotificationCategory.BUDGET_WARNINGS.title,
            description = NotificationCategory.BUDGET_WARNINGS.description,
            importance = NotificationManager.IMPORTANCE_DEFAULT
        ),
        NotificationChannelSpec(
            id = NotificationCategory.UDHAR_PAYMENT_REMINDERS.id,
            name = NotificationCategory.UDHAR_PAYMENT_REMINDERS.title,
            description = NotificationCategory.UDHAR_PAYMENT_REMINDERS.description,
            importance = NotificationManager.IMPORTANCE_DEFAULT
        ),
        NotificationChannelSpec(
            id = NotificationCategory.INVOICE_DUE_REMINDERS.id,
            name = NotificationCategory.INVOICE_DUE_REMINDERS.title,
            description = NotificationCategory.INVOICE_DUE_REMINDERS.description,
            importance = NotificationManager.IMPORTANCE_DEFAULT
        ),
        NotificationChannelSpec(
            id = NotificationCategory.FAMILY_WORKSPACE_ACTIVITY.id,
            name = NotificationCategory.FAMILY_WORKSPACE_ACTIVITY.title,
            description = NotificationCategory.FAMILY_WORKSPACE_ACTIVITY.description,
            importance = NotificationManager.IMPORTANCE_DEFAULT
        ),
        NotificationChannelSpec(
            id = NotificationCategory.BUSINESS_PAYMENT_REMINDERS.id,
            name = NotificationCategory.BUSINESS_PAYMENT_REMINDERS.title,
            description = NotificationCategory.BUSINESS_PAYMENT_REMINDERS.description,
            importance = NotificationManager.IMPORTANCE_DEFAULT
        ),
        NotificationChannelSpec(
            id = NotificationCategory.SAVINGS_GOAL_UPDATES.id,
            name = NotificationCategory.SAVINGS_GOAL_UPDATES.title,
            description = NotificationCategory.SAVINGS_GOAL_UPDATES.description,
            importance = NotificationManager.IMPORTANCE_LOW
        ),
        NotificationChannelSpec(
            id = NotificationCategory.SYNC_STATUS.id,
            name = NotificationCategory.SYNC_STATUS.title,
            description = NotificationCategory.SYNC_STATUS.description,
            importance = NotificationManager.IMPORTANCE_LOW
        ),
        NotificationChannelSpec(
            id = SmartFinancialActivityReminderEngine.SMART_CHANNEL_CATEGORY_ID,
            name = "Financial Activity Reminders",
            description = "Smart, low-frequency reminders for logging income, expenses, and daily activity.",
            importance = NotificationManager.IMPORTANCE_DEFAULT
        )
    )

    /**
     * Resolves an immutable Android O+ channel ID matching the user's sound & vibration preferences.
     * Preserves original channel IDs when both sound and vibration are ON.
     */
    fun channelIdFor(
        category: NotificationCategory,
        soundEnabled: Boolean = true,
        vibrationEnabled: Boolean = true
    ): String = channelIdForBase(category.id, soundEnabled, vibrationEnabled)

    fun channelIdForBase(
        baseChannelId: String,
        soundEnabled: Boolean = true,
        vibrationEnabled: Boolean = true
    ): String = when {
        soundEnabled && vibrationEnabled -> baseChannelId
        soundEnabled && !vibrationEnabled -> "${baseChannelId}_novib"
        !soundEnabled && vibrationEnabled -> "${baseChannelId}_vibonly"
        else -> "${baseChannelId}_silent"
    }

    fun ensureChannelsCreated(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        val defaultSoundUri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
        val audioAttrs = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_NOTIFICATION)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .build()

        channelSpecs().forEach { spec ->
            val channel = NotificationChannel(spec.id, spec.name, spec.importance).apply {
                description = spec.description
                enableVibration(spec.enableVibration)
                if (spec.enableVibration) {
                    vibrationPattern = FINORA_VIBRATION_PATTERN
                }
                setSound(defaultSoundUri, audioAttrs)
                lockscreenVisibility = NotificationCompat.VISIBILITY_PRIVATE
            }
            manager.createNotificationChannel(channel)
        }
    }

    fun ensureChannelForPreferences(
        context: Context,
        category: NotificationCategory,
        soundEnabled: Boolean,
        vibrationEnabled: Boolean
    ): String {
        val targetId = channelIdFor(category, soundEnabled, vibrationEnabled)
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return targetId
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return targetId
        val baseSpec = channelSpecs().firstOrNull { it.id == category.id } ?: NotificationChannelSpec(
            id = category.id,
            name = category.title,
            description = category.description,
            importance = NotificationManager.IMPORTANCE_DEFAULT
        )
        val suffixLabel = when {
            soundEnabled && vibrationEnabled -> ""
            soundEnabled && !vibrationEnabled -> " (No Vibration)"
            !soundEnabled && vibrationEnabled -> " (Vibrate Only)"
            else -> " (Silent)"
        }
        val effectiveImportance = if (!soundEnabled && !vibrationEnabled) {
            NotificationManager.IMPORTANCE_LOW
        } else {
            baseSpec.importance
        }
        val defaultSoundUri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
        val audioAttrs = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_NOTIFICATION)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .build()

        val channel = NotificationChannel(targetId, "${baseSpec.name}$suffixLabel", effectiveImportance).apply {
            description = baseSpec.description
            if (vibrationEnabled) {
                enableVibration(true)
                vibrationPattern = FINORA_VIBRATION_PATTERN
            } else {
                vibrationPattern = null
                enableVibration(false)
            }
            if (soundEnabled) {
                setSound(defaultSoundUri, audioAttrs)
            } else {
                setSound(null, null)
            }
            lockscreenVisibility = NotificationCompat.VISIBILITY_PRIVATE
        }
        manager.createNotificationChannel(channel)
        return targetId
    }

    fun hasPostNotificationPermission(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            NotificationManagerCompat.from(context).areNotificationsEnabled()
        }
    }

    fun inspectVibrationEnvironment(context: Context): NotificationVibrationEnvironment {
        val hasPermission = hasPostNotificationPermission(context)
        val hasVibrator = runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val vm = context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
                vm?.defaultVibrator?.hasVibrator() ?: false
            } else {
                @Suppress("DEPRECATION")
                val v = context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
                v?.hasVibrator() ?: false
            }
        }.getOrDefault(false)

        val isDnd = runCatching {
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
            val filter = nm?.currentInterruptionFilter ?: NotificationManager.INTERRUPTION_FILTER_ALL
            filter == NotificationManager.INTERRUPTION_FILTER_NONE ||
                filter == NotificationManager.INTERRUPTION_FILTER_ALARMS ||
                filter == NotificationManager.INTERRUPTION_FILTER_PRIORITY
        }.getOrDefault(false)

        val isSilent = runCatching {
            val am = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
            am?.ringerMode == AudioManager.RINGER_MODE_SILENT
        }.getOrDefault(false)

        return NotificationVibrationEnvironment(
            hasNotificationPermission = hasPermission,
            hasVibratorHardware = hasVibrator,
            isDoNotDisturbActive = isDnd,
            isRingerSilent = isSilent
        )
    }

    fun postIfPermitted(
        context: Context,
        processed: ProcessedNotificationResult.ReadyToDisplay,
        vibrationEnabled: Boolean = true,
        soundEnabled: Boolean = true
    ): Boolean {
        if (!hasPostNotificationPermission(context)) return false
        ensureChannelsCreated(context)
        val channelId = ensureChannelForPreferences(
            context = context,
            category = processed.category,
            soundEnabled = soundEnabled,
            vibrationEnabled = vibrationEnabled
        )

        val launchIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(EXTRA_DEEP_LINK_ROUTE, processed.safeDeepLinkRoute)
            putExtra(EXTRA_NOTIFICATION_ID, processed.notificationId)
        }
        val pendingIntent = PendingIntent.getActivity(
            context,
            processed.notificationId.hashCode(),
            launchIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val publicVersion = NotificationCompat.Builder(context, channelId)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(processed.title)
            .setContentText(processed.lockScreenBody)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .build()

        val priority = when (processed.category) {
            NotificationCategory.SECURITY_ALERTS -> NotificationCompat.PRIORITY_HIGH
            NotificationCategory.SYNC_STATUS,
            NotificationCategory.SAVINGS_GOAL_UPDATES -> NotificationCompat.PRIORITY_LOW
            else -> NotificationCompat.PRIORITY_DEFAULT
        }

        val builder = NotificationCompat.Builder(context, channelId)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(processed.title)
            .setContentText(processed.inAppBody)
            .setStyle(NotificationCompat.BigTextStyle().bigText(processed.inAppBody))
            .setPriority(priority)
            .setAutoCancel(true)
            .setContentIntent(pendingIntent)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setPublicVersion(publicVersion)

        if (vibrationEnabled) {
            builder.setVibrate(FINORA_VIBRATION_PATTERN)
        } else {
            builder.setVibrate(longArrayOf(0L))
        }
        if (soundEnabled) {
            builder.setSound(RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION))
        } else {
            builder.setSound(null)
        }
        if (!soundEnabled && !vibrationEnabled) {
            builder.setSilent(true)
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) != PackageManager.PERMISSION_GRANTED
        ) {
            return false
        }

        return try {
            NotificationManagerCompat.from(context).notify(processed.notificationId.hashCode(), builder.build())
            true
        } catch (_: SecurityException) {
            false
        } catch (_: Throwable) {
            false
        }
    }

    /**
     * Posts a smart financial activity reminder using the dedicated Financial Activity channel,
     * respecting POST_NOTIFICATIONS permission, sound/vibration preferences, and lock-screen privacy.
     */
    fun postSmartReminderIfPermitted(
        context: Context,
        spec: ScheduledReminderSpec,
        vibrationEnabled: Boolean = true,
        soundEnabled: Boolean = true
    ): Boolean {
        if (!hasPostNotificationPermission(context)) return false
        ensureChannelsCreated(context)
        val baseId = SmartFinancialActivityReminderEngine.SMART_CHANNEL_CATEGORY_ID
        val channelId = channelIdForBase(baseId, soundEnabled, vibrationEnabled)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
            if (manager != null) {
                val suffixLabel = when {
                    soundEnabled && vibrationEnabled -> ""
                    soundEnabled && !vibrationEnabled -> " (No Vibration)"
                    !soundEnabled && vibrationEnabled -> " (Vibrate Only)"
                    else -> " (Silent)"
                }
                val importance = if (!soundEnabled && !vibrationEnabled) {
                    NotificationManager.IMPORTANCE_LOW
                } else {
                    NotificationManager.IMPORTANCE_DEFAULT
                }
                val defaultSoundUri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
                val audioAttrs = AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_NOTIFICATION)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build()
                val channel = NotificationChannel(
                    channelId,
                    "Financial Activity Reminders$suffixLabel",
                    importance
                ).apply {
                    description = "Smart, low-frequency reminders for logging income, expenses, and daily activity."
                    if (vibrationEnabled) {
                        enableVibration(true)
                        vibrationPattern = FINORA_VIBRATION_PATTERN
                    } else {
                        vibrationPattern = null
                        enableVibration(false)
                    }
                    if (soundEnabled) setSound(defaultSoundUri, audioAttrs) else setSound(null, null)
                    lockscreenVisibility = NotificationCompat.VISIBILITY_PRIVATE
                }
                manager.createNotificationChannel(channel)
            }
        }

        val safeRoute = NotificationPayloadProcessor.resolveSafeDeepLink(spec.deepLinkRoute)
        val safePublicText = NotificationPayloadProcessor.redactFinancialAmounts(
            spec.lockScreenSafeBody.ifBlank { spec.detailedBody }
        )
        val safeBody = NotificationPayloadProcessor.redactFinancialAmounts(spec.detailedBody)

        val launchIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(EXTRA_DEEP_LINK_ROUTE, safeRoute)
            putExtra(EXTRA_NOTIFICATION_ID, spec.id)
        }
        val pendingIntent = PendingIntent.getActivity(
            context,
            spec.id.hashCode(),
            launchIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val publicVersion = NotificationCompat.Builder(context, channelId)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(spec.title.take(120))
            .setContentText(safePublicText.take(240))
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .build()

        val builder = NotificationCompat.Builder(context, channelId)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(spec.title.take(120))
            .setContentText(safeBody.take(240))
            .setStyle(NotificationCompat.BigTextStyle().bigText(safeBody.take(400)))
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setAutoCancel(true)
            .setContentIntent(pendingIntent)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setPublicVersion(publicVersion)

        if (vibrationEnabled) builder.setVibrate(FINORA_VIBRATION_PATTERN) else builder.setVibrate(longArrayOf(0L))
        if (soundEnabled) builder.setSound(RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)) else builder.setSound(null)
        if (!soundEnabled && !vibrationEnabled) builder.setSilent(true)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            return false
        }

        return try {
            NotificationManagerCompat.from(context).notify(spec.id.hashCode(), builder.build())
            true
        } catch (_: SecurityException) {
            false
        } catch (_: Throwable) {
            false
        }
    }
}
