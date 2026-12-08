package com.example.core.feedback

import android.app.NotificationManager
import android.content.Context
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.MediaPlayer
import android.media.SoundPool
import android.os.Build
import android.os.PowerManager
import android.os.VibrationAttributes
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.provider.Settings
import android.util.Log
import android.view.HapticFeedbackConstants
import android.view.View
import androidx.annotation.RawRes
import androidx.compose.runtime.staticCompositionLocalOf
import com.example.BuildConfig
import com.example.R
import java.lang.ref.WeakReference
import java.util.Collections
import java.util.concurrent.ConcurrentHashMap

enum class FinoraFeedbackEvent(
    @RawRes val rawResId: Int,
    val isHighPriority: Boolean
) {
    TAP(R.raw.sfx_tap, isHighPriority = false),
    NAVIGATION(R.raw.sfx_nav, isHighPriority = false),
    SELECTION(R.raw.sfx_select, isHighPriority = false),
    SAVE_SUCCESS(R.raw.sfx_save, isHighPriority = true),
    TRANSACTION_COMPLETE(R.raw.sfx_transaction, isHighPriority = true),
    KHATA_ENTRY(R.raw.sfx_khata, isHighPriority = true),
    COMPLETION(R.raw.sfx_complete, isHighPriority = true),
    ERROR(R.raw.sfx_error, isHighPriority = true)
}

enum class SoundPlaybackOutcome {
    PLAYED_SOUND_POOL,
    QUEUED_PENDING_LOAD,
    PLAYED_MEDIA_FALLBACK,
    SKIPPED_DISABLED,
    SKIPPED_MEDIA_MUTED,
    SKIPPED_DEBOUNCED,
    SKIPPED_RELEASED,
    FAILED
}

enum class HapticPlaybackOutcome {
    PERFORMED_VIEW_HAPTIC,
    PERFORMED_VIBRATOR_EFFECT,
    SKIPPED_DISABLED,
    SKIPPED_NO_HARDWARE,
    SKIPPED_SYSTEM_RESTRICTED,
    SKIPPED_BATTERY_SAVER,
    SKIPPED_DEBOUNCED,
    SKIPPED_RELEASED,
    FAILED
}

interface FinoraFeedbackController {
    val soundEnabled: Boolean
    val soundVolume: Float
    val hapticsEnabled: Boolean
    fun attachHostView(view: View?)
    fun updateSettings(soundEnabled: Boolean, soundVolume: Float, hapticsEnabled: Boolean)
    fun trigger(event: FinoraFeedbackEvent)
    fun playSoundOnly(event: FinoraFeedbackEvent): SoundPlaybackOutcome
    fun playHapticOnly(event: FinoraFeedbackEvent)
    fun playHapticWithOutcome(event: FinoraFeedbackEvent): HapticPlaybackOutcome {
        playHapticOnly(event)
        return if (hapticsEnabled) HapticPlaybackOutcome.PERFORMED_VIEW_HAPTIC else HapticPlaybackOutcome.SKIPPED_DISABLED
    }
    fun hasVibratorHardware(): Boolean = false
    fun isSoundReady(event: FinoraFeedbackEvent): Boolean
    fun isMediaVolumeMuted(): Boolean
    fun release()
}

object NoOpFinoraFeedbackController : FinoraFeedbackController {
    override val soundEnabled: Boolean = false
    override val soundVolume: Float = 0.85f
    override val hapticsEnabled: Boolean = false
    override fun attachHostView(view: View?) = Unit
    override fun updateSettings(soundEnabled: Boolean, soundVolume: Float, hapticsEnabled: Boolean) = Unit
    override fun trigger(event: FinoraFeedbackEvent) = Unit
    override fun playSoundOnly(event: FinoraFeedbackEvent): SoundPlaybackOutcome = SoundPlaybackOutcome.SKIPPED_DISABLED
    override fun playHapticOnly(event: FinoraFeedbackEvent) = Unit
    override fun playHapticWithOutcome(event: FinoraFeedbackEvent): HapticPlaybackOutcome = HapticPlaybackOutcome.SKIPPED_DISABLED
    override fun hasVibratorHardware(): Boolean = false
    override fun isSoundReady(event: FinoraFeedbackEvent): Boolean = false
    override fun isMediaVolumeMuted(): Boolean = false
    override fun release() = Unit
}

/**
 * Reliable Android Audio (SoundPool + MediaPlayer fallback) & Platform Haptics Engine for FINORA.
 *
 * Root causes identified and resolved in Phase 09:
 * 1. Previous ringer-mode gate blocked USAGE_MEDIA audio whenever a phone was in Vibrate mode,
 *    silencing all chimes and "Test Sound" even when Media volume was turned up.
 *    Fix: Media chimes now check STREAM_MUSIC volume directly and honor FINORA's Sound Effects switch.
 * 2. Previous 60ms global debounce caused routine button TAP events to swallow semantic
 *    SAVE_SUCCESS / TRANSACTION_COMPLETE / KHATA_ENTRY / ERROR chimes triggered inside onClick().
 *    Fix: Priority-aware debouncing ensures high-priority confirmation/error sounds are never dropped
 *    by preceding low-priority taps, and routine buttons use tactile haptics instead of noisy tap spam.
 * 3. Previous SoundPool silently dropped playback if a sample had not finished loading yet.
 *    Fix: Tracks pending playback on OnLoadCompleteListener and falls back to MediaPlayer via
 *    openRawResourceFd() when SoundPool returns streamId == 0 or is still loading.
 * 4. Debug builds emit safe Audio diagnostics (event name & outcome only — zero financial data).
 */
class AndroidFinoraFeedbackController(
    context: Context,
    @Volatile override var soundEnabled: Boolean = true,
    @Volatile override var soundVolume: Float = 0.85f,
    @Volatile override var hapticsEnabled: Boolean = true
) : FinoraFeedbackController {

    private val appContext = context.applicationContext
    private var hostViewRef: WeakReference<View>? = null

    override fun updateSettings(soundEnabled: Boolean, soundVolume: Float, hapticsEnabled: Boolean) {
        this.soundEnabled = soundEnabled
        this.soundVolume = soundVolume.coerceIn(0.1f, 1.0f)
        this.hapticsEnabled = hapticsEnabled
    }

    private val soundIdByEvent = ConcurrentHashMap<FinoraFeedbackEvent, Int>()
    private val loadedSoundIds: MutableSet<Int> = Collections.newSetFromMap(ConcurrentHashMap())
    private val pendingSoundIds: MutableSet<Int> = Collections.newSetFromMap(ConcurrentHashMap())

    @Volatile
    private var lastLowPriorityMs: Long = 0L

    @Volatile
    private var lastHighPriorityMs: Long = 0L

    @Volatile
    private var lastHapticMs: Long = 0L

    @Volatile
    private var lastPlayedStreamId: Int = 0

    @Volatile
    private var released: Boolean = false

    private val fallbackPlayerLock = Any()
    private var activeFallbackPlayer: MediaPlayer? = null

    @Volatile
    var lastPlaybackOutcome: SoundPlaybackOutcome = SoundPlaybackOutcome.SKIPPED_DISABLED
        private set

    @Volatile
    var lastHapticOutcome: HapticPlaybackOutcome = HapticPlaybackOutcome.SKIPPED_DISABLED
        private set

    private val audioAttributes: AudioAttributes = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_MEDIA)
        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
        .build()

    private val soundPool: SoundPool? = createAndLoadSoundPool()

    private fun debugLog(message: String) {
        if (BuildConfig.DEBUG) {
            runCatching { Log.d(TAG, message) }
        }
    }

    private fun createAndLoadSoundPool(): SoundPool? {
        return try {
            val pool = SoundPool.Builder()
                .setMaxStreams(6)
                .setAudioAttributes(audioAttributes)
                .build()

            pool.setOnLoadCompleteListener { sp, sampleId, status ->
                if (status == 0 && sampleId > 0) {
                    loadedSoundIds.add(sampleId)
                    debugLog("SoundPool sample loaded: sampleId=$sampleId totalLoaded=${loadedSoundIds.size}")
                    if (pendingSoundIds.remove(sampleId) && soundEnabled && !released && !isMediaVolumeMuted()) {
                        val vol = normalizedVolume()
                        val sid = runCatching { sp.play(sampleId, vol, vol, 1, 0, 1.0f) }.getOrDefault(0)
                        if (sid > 0) {
                            lastPlayedStreamId = sid
                            lastPlaybackOutcome = SoundPlaybackOutcome.PLAYED_SOUND_POOL
                            debugLog("Played queued sampleId=$sampleId streamId=$sid vol=$vol")
                        }
                    }
                } else {
                    debugLog("SoundPool load failed: sampleId=$sampleId status=$status")
                }
            }

            FinoraFeedbackEvent.entries.forEach { event ->
                val soundId = pool.load(appContext, event.rawResId, 1)
                if (soundId > 0) {
                    soundIdByEvent[event] = soundId
                } else {
                    debugLog("SoundPool returned soundId=0 for event=${event.name}")
                }
            }
            debugLog("SoundPool initialized: registered=${soundIdByEvent.size}/${FinoraFeedbackEvent.entries.size}")
            pool
        } catch (t: Throwable) {
            debugLog("SoundPool init error: ${t.javaClass.simpleName}")
            null
        }
    }

    override fun attachHostView(view: View?) {
        hostViewRef = if (view != null) WeakReference(view) else null
    }

    override fun isSoundReady(event: FinoraFeedbackEvent): Boolean {
        if (released) return false
        val id = soundIdByEvent[event] ?: return false
        return id in loadedSoundIds
    }

    fun registeredSoundCount(): Int = soundIdByEvent.size

    fun loadedSoundCount(): Int = loadedSoundIds.size

    /**
     * Test-visible helper allowing JVM/Robolectric tests to confirm SoundPool ready playback path.
     */
    internal fun markLoadedForTesting(event: FinoraFeedbackEvent) {
        soundIdByEvent[event]?.let { loadedSoundIds.add(it) }
    }

    override fun isMediaVolumeMuted(): Boolean {
        return try {
            val audioManager = appContext.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
                ?: return false
            val maxVol = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
            if (maxVol <= 0) return false
            audioManager.getStreamVolume(AudioManager.STREAM_MUSIC) <= 0
        } catch (_: Throwable) {
            false
        }
    }

    override fun trigger(event: FinoraFeedbackEvent) {
        if (released) {
            lastPlaybackOutcome = SoundPlaybackOutcome.SKIPPED_RELEASED
            return
        }
        val now = System.currentTimeMillis()
        if (event.isHighPriority) {
            if (now - lastHighPriorityMs < 45L) {
                lastPlaybackOutcome = SoundPlaybackOutcome.SKIPPED_DEBOUNCED
                return
            }
            lastHighPriorityMs = now
        } else {
            if (now - lastLowPriorityMs < 70L) {
                lastPlaybackOutcome = SoundPlaybackOutcome.SKIPPED_DEBOUNCED
                return
            }
            lastLowPriorityMs = now
        }

        if (hapticsEnabled) {
            lastHapticOutcome = performPlatformHaptic(event)
        } else {
            lastHapticOutcome = HapticPlaybackOutcome.SKIPPED_DISABLED
        }
        if (soundEnabled) {
            lastPlaybackOutcome = playSoundInternal(event)
        } else {
            lastPlaybackOutcome = SoundPlaybackOutcome.SKIPPED_DISABLED
            debugLog("Sound skipped (disabled): event=${event.name}")
        }
    }

    override fun playSoundOnly(event: FinoraFeedbackEvent): SoundPlaybackOutcome {
        if (released) {
            lastPlaybackOutcome = SoundPlaybackOutcome.SKIPPED_RELEASED
            return lastPlaybackOutcome
        }
        if (!soundEnabled) {
            lastPlaybackOutcome = SoundPlaybackOutcome.SKIPPED_DISABLED
            debugLog("playSoundOnly skipped (Sound Effects OFF): event=${event.name}")
            return lastPlaybackOutcome
        }
        val outcome = playSoundInternal(event)
        lastPlaybackOutcome = outcome
        return outcome
    }

    override fun playHapticOnly(event: FinoraFeedbackEvent) {
        playHapticWithOutcome(event)
    }

    override fun playHapticWithOutcome(event: FinoraFeedbackEvent): HapticPlaybackOutcome {
        if (released) {
            lastHapticOutcome = HapticPlaybackOutcome.SKIPPED_RELEASED
            return lastHapticOutcome
        }
        if (!hapticsEnabled) {
            lastHapticOutcome = HapticPlaybackOutcome.SKIPPED_DISABLED
            return lastHapticOutcome
        }
        val outcome = performPlatformHaptic(event)
        lastHapticOutcome = outcome
        return outcome
    }

    private fun resolveVibrator(): Vibrator? {
        return runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val vm = appContext.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
                vm?.defaultVibrator
            } else {
                @Suppress("DEPRECATION")
                appContext.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
            }
        }.getOrNull()
    }

    override fun hasVibratorHardware(): Boolean = runCatching {
        resolveVibrator()?.hasVibrator() == true
    }.getOrDefault(false)

    private fun normalizedVolume(): Float = soundVolume.coerceIn(0.1f, 1.0f)

    private fun isBatterySaverActive(): Boolean {
        return try {
            val pm = appContext.getSystemService(Context.POWER_SERVICE) as? PowerManager
            pm?.isPowerSaveMode == true
        } catch (_: Throwable) {
            false
        }
    }

    private fun isSystemHapticsRestricted(): Boolean {
        val systemTouchHapticsEnabled = runCatching {
            Settings.System.getInt(appContext.contentResolver, Settings.System.HAPTIC_FEEDBACK_ENABLED, 1) != 0
        }.getOrDefault(true)
        if (!systemTouchHapticsEnabled) return true

        val ringerSilent = runCatching {
            val am = appContext.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
            am?.ringerMode == AudioManager.RINGER_MODE_SILENT
        }.getOrDefault(false)
        if (ringerSilent) return true

        val dndSuppressing = runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                val nm = appContext.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
                val filter = nm?.currentInterruptionFilter
                filter == NotificationManager.INTERRUPTION_FILTER_NONE ||
                    filter == NotificationManager.INTERRUPTION_FILTER_ALARMS
            } else {
                false
            }
        }.getOrDefault(false)
        return dndSuppressing
    }

    private fun playSoundInternal(event: FinoraFeedbackEvent): SoundPlaybackOutcome {
        if (isMediaVolumeMuted()) {
            debugLog("Sound skipped (STREAM_MUSIC volume is 0): event=${event.name}")
            return SoundPlaybackOutcome.SKIPPED_MEDIA_MUTED
        }

        val vol = normalizedVolume()
        val pool = soundPool
        val soundId = soundIdByEvent[event]

        if (pool != null && soundId != null && soundId in loadedSoundIds) {
            val streamId = runCatching {
                if (lastPlayedStreamId > 0 && !event.isHighPriority) {
                    pool.stop(lastPlayedStreamId)
                }
                pool.play(soundId, vol, vol, if (event.isHighPriority) 2 else 1, 0, 1.0f)
            }.getOrDefault(0)

            if (streamId > 0) {
                lastPlayedStreamId = streamId
                debugLog("Played SoundPool: event=${event.name} streamId=$streamId vol=$vol")
                return SoundPlaybackOutcome.PLAYED_SOUND_POOL
            }
            debugLog("SoundPool.play returned 0 for event=${event.name}; using MediaPlayer fallback")
        } else if (pool != null && soundId != null) {
            // Queue for SoundPool completion and also attempt immediate MediaPlayer fallback for high-priority/test playback
            pendingSoundIds.add(soundId)
            debugLog("Sample still loading for event=${event.name} (soundId=$soundId); attempting immediate fallback")
            if (playViaMediaPlayerFallback(event, vol)) {
                pendingSoundIds.remove(soundId)
                return SoundPlaybackOutcome.PLAYED_MEDIA_FALLBACK
            }
            return SoundPlaybackOutcome.QUEUED_PENDING_LOAD
        }

        return if (playViaMediaPlayerFallback(event, vol)) {
            SoundPlaybackOutcome.PLAYED_MEDIA_FALLBACK
        } else {
            debugLog("Playback unavailable for event=${event.name}")
            SoundPlaybackOutcome.FAILED
        }
    }

    private fun releaseActiveFallbackPlayer() {
        val prev = synchronized(fallbackPlayerLock) {
            val current = activeFallbackPlayer
            activeFallbackPlayer = null
            current
        }
        if (prev != null) {
            runCatching { if (prev.isPlaying) prev.stop() }
            runCatching { prev.release() }
        }
    }

    private fun playViaMediaPlayerFallback(event: FinoraFeedbackEvent, vol: Float): Boolean {
        if (released) return false
        var player: MediaPlayer? = null
        return try {
            // Stop/release any still-playing fallback sound so rapid taps never overlap or leak MediaPlayers
            releaseActiveFallbackPlayer()
            val afd = appContext.resources.openRawResourceFd(event.rawResId) ?: return false
            val mp = afd.use { descriptor ->
                MediaPlayer().also { created ->
                    player = created
                    created.setAudioAttributes(audioAttributes)
                    created.setVolume(vol, vol)
                    created.setDataSource(descriptor.fileDescriptor, descriptor.startOffset, descriptor.length)
                }
            }
            mp.setOnCompletionListener { completed ->
                synchronized(fallbackPlayerLock) {
                    if (activeFallbackPlayer === completed) activeFallbackPlayer = null
                }
                runCatching { completed.release() }
            }
            mp.setOnErrorListener { errored, _, _ ->
                synchronized(fallbackPlayerLock) {
                    if (activeFallbackPlayer === errored) activeFallbackPlayer = null
                }
                runCatching { errored.release() }
                true
            }
            mp.prepare()
            synchronized(fallbackPlayerLock) {
                if (released) {
                    runCatching { mp.release() }
                    return false
                }
                activeFallbackPlayer = mp
            }
            mp.start()
            debugLog("Played MediaPlayer fallback: event=${event.name} vol=$vol")
            true
        } catch (t: Throwable) {
            synchronized(fallbackPlayerLock) {
                if (activeFallbackPlayer === player) activeFallbackPlayer = null
            }
            runCatching { player?.release() }
            debugLog("MediaPlayer fallback failed for event=${event.name}: ${t.javaClass.simpleName}")
            false
        }
    }

    private fun performPlatformHaptic(event: FinoraFeedbackEvent): HapticPlaybackOutcome {
        if (!hapticsEnabled) return HapticPlaybackOutcome.SKIPPED_DISABLED
        if (!hasVibratorHardware()) return HapticPlaybackOutcome.SKIPPED_NO_HARDWARE
        if (isBatterySaverActive()) return HapticPlaybackOutcome.SKIPPED_BATTERY_SAVER
        if (isSystemHapticsRestricted()) return HapticPlaybackOutcome.SKIPPED_SYSTEM_RESTRICTED

        val now = System.currentTimeMillis()
        val minGapMs = if (event.isHighPriority) 40L else 65L
        if (now - lastHapticMs < minGapMs) {
            return HapticPlaybackOutcome.SKIPPED_DEBOUNCED
        }
        lastHapticMs = now

        val view = hostViewRef?.get()
        if (view != null) {
            val constant = mapHapticConstant(event)
            val performed = runCatching { view.performHapticFeedback(constant) }.getOrDefault(false)
            if (performed) {
                return HapticPlaybackOutcome.PERFORMED_VIEW_HAPTIC
            }
        }

        // Fallback to native Android VibrationEffect when host view cannot deliver feedback
        return runCatching {
            val vibrator = resolveVibrator() ?: return HapticPlaybackOutcome.SKIPPED_NO_HARDWARE
            if (!vibrator.hasVibrator()) return HapticPlaybackOutcome.SKIPPED_NO_HARDWARE
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val effectId = when (event) {
                    FinoraFeedbackEvent.TAP,
                    FinoraFeedbackEvent.NAVIGATION -> VibrationEffect.EFFECT_TICK
                    FinoraFeedbackEvent.SELECTION -> VibrationEffect.EFFECT_CLICK
                    FinoraFeedbackEvent.SAVE_SUCCESS,
                    FinoraFeedbackEvent.TRANSACTION_COMPLETE,
                    FinoraFeedbackEvent.KHATA_ENTRY,
                    FinoraFeedbackEvent.COMPLETION -> VibrationEffect.EFFECT_HEAVY_CLICK
                    FinoraFeedbackEvent.ERROR -> VibrationEffect.EFFECT_DOUBLE_CLICK
                }
                val effect = VibrationEffect.createPredefined(effectId)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    val attrs = VibrationAttributes.createForUsage(VibrationAttributes.USAGE_TOUCH)
                    vibrator.vibrate(effect, attrs)
                } else {
                    vibrator.vibrate(effect)
                }
            } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val durationMs = if (event.isHighPriority) 22L else 12L
                vibrator.vibrate(VibrationEffect.createOneShot(durationMs, VibrationEffect.DEFAULT_AMPLITUDE))
            } else {
                @Suppress("DEPRECATION")
                vibrator.vibrate(if (event.isHighPriority) 22L else 12L)
            }
            HapticPlaybackOutcome.PERFORMED_VIBRATOR_EFFECT
        }.getOrElse {
            HapticPlaybackOutcome.FAILED
        }
    }

    override fun release() {
        if (released) return
        released = true
        hostViewRef = null
        pendingSoundIds.clear()
        loadedSoundIds.clear()
        soundIdByEvent.clear()
        releaseActiveFallbackPlayer()
        runCatching { soundPool?.release() }
        debugLog("FinoraFeedbackController released")
    }

    companion object {
        private const val TAG = "FinoraAudio"

        fun mapHapticConstant(event: FinoraFeedbackEvent): Int {
            return when (event) {
                FinoraFeedbackEvent.TAP -> HapticFeedbackConstants.VIRTUAL_KEY
                FinoraFeedbackEvent.NAVIGATION -> HapticFeedbackConstants.CLOCK_TICK
                FinoraFeedbackEvent.SELECTION -> if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                    HapticFeedbackConstants.CONTEXT_CLICK
                } else {
                    HapticFeedbackConstants.CLOCK_TICK
                }
                FinoraFeedbackEvent.SAVE_SUCCESS,
                FinoraFeedbackEvent.TRANSACTION_COMPLETE,
                FinoraFeedbackEvent.KHATA_ENTRY,
                FinoraFeedbackEvent.COMPLETION -> if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    HapticFeedbackConstants.CONFIRM
                } else {
                    HapticFeedbackConstants.KEYBOARD_TAP
                }
                FinoraFeedbackEvent.ERROR -> if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    HapticFeedbackConstants.REJECT
                } else {
                    HapticFeedbackConstants.LONG_PRESS
                }
            }
        }
    }
}

val LocalFinoraFeedback = staticCompositionLocalOf<FinoraFeedbackController> {
    NoOpFinoraFeedbackController
}
