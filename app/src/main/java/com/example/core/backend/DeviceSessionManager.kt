package com.example.core.backend

import android.os.Build
import com.example.BuildConfig
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

sealed interface DeviceSessionAccessState {
    data object Unregistered : DeviceSessionAccessState

    data class Active(
        val deviceId: String,
        val activeDeviceCount: Int,
        val maxActiveDevices: Int,
        val lastHeartbeatEpochMs: Long
    ) : DeviceSessionAccessState

    /**
     * Backend Cloud Functions are not deployed or unreachable right now.
     * Kept distinct from Active so FINORA never pretends server registration succeeded.
     */
    data class BackendUnavailable(
        val deviceId: String,
        val message: String
    ) : DeviceSessionAccessState

    data class BlockedDeviceLimit(
        val maxDevices: Int,
        val message: String
    ) : DeviceSessionAccessState

    data class BlockedDeviceRevoked(
        val message: String
    ) : DeviceSessionAccessState

    data class Unauthenticated(
        val message: String
    ) : DeviceSessionAccessState

    val isWriteBlocked: Boolean
        get() = this is BlockedDeviceLimit || this is BlockedDeviceRevoked || this is Unauthenticated

    val writeBlockReason: String?
        get() = when (this) {
            is BlockedDeviceLimit ->
                "Device limit reached ($maxDevices active devices). Revoke an existing device before making changes."
            is BlockedDeviceRevoked ->
                "This device session has been revoked. Please sign in again to continue."
            is Unauthenticated ->
                "Your authentication session expired. Please sign in again."
            else -> null
        }
}

data class DeviceMetadataSnapshot(
    val deviceLabel: String,
    val osVersion: String,
    val appVersion: String,
    val modelName: String
) {
    companion object {
        fun fromCurrentDevice(): DeviceMetadataSnapshot {
            val manufacturer = Build.MANUFACTURER?.trim().orEmpty()
            val model = Build.MODEL?.trim().orEmpty()
            val combined = listOf(manufacturer, model)
                .filter { it.isNotBlank() }
                .distinct()
                .joinToString(" ")
                .ifBlank { "Android Device" }
            val os = "Android ${Build.VERSION.RELEASE ?: Build.VERSION.SDK_INT}"
            val appVer = BuildConfig.VERSION_NAME.ifBlank { "1.0" }
            return DeviceMetadataSnapshot(
                deviceLabel = combined.take(80),
                osVersion = os.take(40),
                appVersion = appVer.take(32),
                modelName = model.ifBlank { combined }.take(64)
            )
        }
    }
}

/**
 * Coordinates the Android device session lifecycle with FINORA Cloud Functions v2:
 * - Registers the stable installation deviceId after sign-in without re-registering on every recomposition.
 * - Sends throttled heartbeats on foreground resume (default >= 15 minutes between calls).
 * - Blocks local financial writes if the server reports DEVICE_LIMIT_EXCEEDED or DEVICE_REVOKED.
 * - Supports explicit single-device or revoke-all revocation and clean logout teardown.
 * - Never bypasses server auth or fakes success when Cloud Functions are undeployed.
 */
class DeviceSessionManager(
    private val backendClient: FinoraBackendClient,
    private val deviceIdProvider: suspend () -> String,
    private val metadataProvider: () -> DeviceMetadataSnapshot = { DeviceMetadataSnapshot.fromCurrentDevice() },
    private val clockMs: () -> Long = { System.currentTimeMillis() },
    private val minHeartbeatIntervalMs: Long = DEFAULT_HEARTBEAT_INTERVAL_MS
) {
    companion object {
        const val DEFAULT_HEARTBEAT_INTERVAL_MS = 15L * 60L * 1000L // 15 minutes
    }

    private val mutex = Mutex()
    private val _state = MutableStateFlow<DeviceSessionAccessState>(DeviceSessionAccessState.Unregistered)
    val state: StateFlow<DeviceSessionAccessState> = _state.asStateFlow()

    @Volatile
    private var registeredInSessionDeviceId: String? = null

    @Volatile
    private var lastHeartbeatEpochMs: Long = 0L

    suspend fun currentDeviceId(): String = deviceIdProvider()

    /**
     * Registers this device session after authentication.
     * Avoids redundant calls if already ACTIVE in the current session unless [force] is true.
     */
    suspend fun registerAfterSignIn(force: Boolean = false): DeviceSessionAccessState = mutex.withLock {
        val deviceId = deviceIdProvider()
        val existing = _state.value
        if (!force && existing is DeviceSessionAccessState.Active && registeredInSessionDeviceId == deviceId) {
            return@withLock existing
        }

        val meta = metadataProvider()
        val result = backendClient.registerDeviceSession(
            RegisterDeviceRequest(
                deviceId = deviceId,
                platform = DevicePlatformWire.ANDROID,
                deviceLabel = meta.deviceLabel,
                osVersion = meta.osVersion,
                appVersion = meta.appVersion,
                modelName = meta.modelName
            )
        )

        val now = clockMs()
        val nextState = when (result) {
            is BackendCallResult.Success -> {
                registeredInSessionDeviceId = result.data.deviceId.ifBlank { deviceId }
                lastHeartbeatEpochMs = now
                DeviceSessionAccessState.Active(
                    deviceId = registeredInSessionDeviceId!!,
                    activeDeviceCount = result.data.activeDeviceCount,
                    maxActiveDevices = result.data.maxActiveDevices,
                    lastHeartbeatEpochMs = now
                )
            }
            is BackendCallResult.DeviceLimitReached -> {
                registeredInSessionDeviceId = null
                DeviceSessionAccessState.BlockedDeviceLimit(
                    maxDevices = result.maxDevices,
                    message = result.message
                )
            }
            is BackendCallResult.DeviceRevoked -> {
                registeredInSessionDeviceId = null
                DeviceSessionAccessState.BlockedDeviceRevoked(result.message)
            }
            is BackendCallResult.Unauthenticated -> {
                registeredInSessionDeviceId = null
                DeviceSessionAccessState.Unauthenticated(result.message)
            }
            is BackendCallResult.BackendNotDeployed -> {
                DeviceSessionAccessState.BackendUnavailable(deviceId, result.message)
            }
            is BackendCallResult.ValidationRejected -> {
                DeviceSessionAccessState.BackendUnavailable(deviceId, result.message)
            }
            is BackendCallResult.RecentAuthRequired -> {
                DeviceSessionAccessState.Unauthenticated(result.message)
            }
            is BackendCallResult.SharedWorkspaceTransferRequired -> {
                DeviceSessionAccessState.BackendUnavailable(deviceId, result.message)
            }
            is BackendCallResult.Error -> {
                DeviceSessionAccessState.BackendUnavailable(deviceId, result.message)
            }
        }
        _state.value = nextState
        nextState
    }

    /**
     * Sends a throttled heartbeat on foreground resume.
     * Skips network dispatch if called within [minHeartbeatIntervalMs] of the last successful heartbeat.
     * If server reports DEVICE_REVOKED, immediately transitions to [DeviceSessionAccessState.BlockedDeviceRevoked].
     */
    suspend fun sendThrottledHeartbeat(force: Boolean = false): DeviceSessionAccessState = mutex.withLock {
        val current = _state.value
        if (current is DeviceSessionAccessState.BlockedDeviceRevoked ||
            current is DeviceSessionAccessState.BlockedDeviceLimit
        ) {
            return@withLock current
        }

        val now = clockMs()
        if (!force && lastHeartbeatEpochMs > 0L && (now - lastHeartbeatEpochMs) < minHeartbeatIntervalMs) {
            return@withLock current
        }

        val deviceId = registeredInSessionDeviceId ?: deviceIdProvider()
        val meta = metadataProvider()
        val result = backendClient.heartbeatDeviceSession(
            HeartbeatDeviceRequest(
                deviceId = deviceId,
                appVersion = meta.appVersion
            )
        )

        val nextState = when (result) {
            is BackendCallResult.Success -> {
                registeredInSessionDeviceId = deviceId
                lastHeartbeatEpochMs = now
                val prevActive = current as? DeviceSessionAccessState.Active
                DeviceSessionAccessState.Active(
                    deviceId = deviceId,
                    activeDeviceCount = prevActive?.activeDeviceCount ?: 1,
                    maxActiveDevices = prevActive?.maxActiveDevices ?: FinoraFunctionNames.MAX_ACTIVE_DEVICES,
                    lastHeartbeatEpochMs = now
                )
            }
            is BackendCallResult.DeviceRevoked -> {
                registeredInSessionDeviceId = null
                DeviceSessionAccessState.BlockedDeviceRevoked(result.message)
            }
            is BackendCallResult.Unauthenticated -> {
                registeredInSessionDeviceId = null
                DeviceSessionAccessState.Unauthenticated(result.message)
            }
            is BackendCallResult.Error -> {
                if (result.code == "device_not_registered") {
                    // Attempt one clean registration if device record was not yet registered
                    registeredInSessionDeviceId = null
                    return@withLock registerAfterSignInUnlocked(deviceId, meta, now)
                }
                if (current is DeviceSessionAccessState.Active) current
                else DeviceSessionAccessState.BackendUnavailable(deviceId, result.message)
            }
            is BackendCallResult.BackendNotDeployed -> {
                DeviceSessionAccessState.BackendUnavailable(deviceId, result.message)
            }
            else -> current
        }

        _state.value = nextState
        nextState
    }

    private suspend fun registerAfterSignInUnlocked(
        deviceId: String,
        meta: DeviceMetadataSnapshot,
        now: Long
    ): DeviceSessionAccessState {
        val regResult = backendClient.registerDeviceSession(
            RegisterDeviceRequest(
                deviceId = deviceId,
                platform = DevicePlatformWire.ANDROID,
                deviceLabel = meta.deviceLabel,
                osVersion = meta.osVersion,
                appVersion = meta.appVersion,
                modelName = meta.modelName
            )
        )
        val nextState = when (regResult) {
            is BackendCallResult.Success -> {
                registeredInSessionDeviceId = regResult.data.deviceId.ifBlank { deviceId }
                lastHeartbeatEpochMs = now
                DeviceSessionAccessState.Active(
                    deviceId = registeredInSessionDeviceId!!,
                    activeDeviceCount = regResult.data.activeDeviceCount,
                    maxActiveDevices = regResult.data.maxActiveDevices,
                    lastHeartbeatEpochMs = now
                )
            }
            is BackendCallResult.DeviceLimitReached ->
                DeviceSessionAccessState.BlockedDeviceLimit(regResult.maxDevices, regResult.message)
            is BackendCallResult.DeviceRevoked ->
                DeviceSessionAccessState.BlockedDeviceRevoked(regResult.message)
            is BackendCallResult.Unauthenticated ->
                DeviceSessionAccessState.Unauthenticated(regResult.message)
            is BackendCallResult.BackendNotDeployed ->
                DeviceSessionAccessState.BackendUnavailable(deviceId, regResult.message)
            else -> DeviceSessionAccessState.BackendUnavailable(deviceId, "Device registration unavailable.")
        }
        _state.value = nextState
        return nextState
    }

    /**
     * Revokes a specific device or all devices on the server.
     * If revoking the current device (or all devices), clears local active registration state.
     */
    suspend fun revokeDevice(
        targetDeviceId: String? = null,
        revokeAll: Boolean = false
    ): BackendCallResult<RevokeDeviceResponse> = mutex.withLock {
        val currentId = deviceIdProvider()
        val effectiveTargetId = if (revokeAll) null else (targetDeviceId ?: currentId)
        val result = backendClient.revokeDeviceSession(
            RevokeDeviceRequest(
                deviceId = effectiveTargetId,
                revokeAll = revokeAll
            )
        )
        if (result is BackendCallResult.Success) {
            if (revokeAll || effectiveTargetId == currentId) {
                registeredInSessionDeviceId = null
                lastHeartbeatEpochMs = 0L
                _state.value = DeviceSessionAccessState.Unregistered
            }
        }
        result
    }

    fun resetLocalSessionState() {
        registeredInSessionDeviceId = null
        lastHeartbeatEpochMs = 0L
        _state.value = DeviceSessionAccessState.Unregistered
    }
}
