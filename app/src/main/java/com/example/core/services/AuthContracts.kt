package com.example.core.services

import com.example.core.config.BrandConfig

enum class AuthBackendStatus {
    NOT_CONFIGURED_PHASE_1
}

enum class AuthProviderMethod(val label: String, val notes: String) {
    GOOGLE_SIGN_IN("Google Login", "Primary Android/Web provider via Jetpack Credential Manager & Firebase Auth"),
    EMAIL_PASSWORD("Email & Password", "Requires Firebase Console enablement + mandatory email verification"),
    PASSWORD_RESET("Password Reset", "Server-issued verification link; never resets offline"),
    EMAIL_VERIFICATION("Email Verification", "Required before unlocking shared Family or Business workspaces")
}

data class DeviceSessionPreview(
    val deviceId: String,
    val deviceName: String,
    val platform: String,
    val lastActiveLabel: String,
    val isCurrentPreviewDevice: Boolean
)

data class AuthFoundationContract(
    val status: AuthBackendStatus = AuthBackendStatus.NOT_CONFIGURED_PHASE_1,
    val maxActiveDevices: Int = BrandConfig.MAX_ACTIVE_DEVICES,
    val sampleDeviceSlots: List<DeviceSessionPreview> = listOf(
        DeviceSessionPreview(
            deviceId = "slot_1_preview",
            deviceName = "Android Device (Preview Slot 1)",
            platform = "Android",
            lastActiveLabel = "Not signed in (Demo slot)",
            isCurrentPreviewDevice = true
        ),
        DeviceSessionPreview(
            deviceId = "slot_2_preview",
            deviceName = "Web Browser (Preview Slot 2)",
            platform = "Web",
            lastActiveLabel = "Available slot",
            isCurrentPreviewDevice = false
        ),
        DeviceSessionPreview(
            deviceId = "slot_3_preview",
            deviceName = "Secondary Phone / Tablet (Preview Slot 3)",
            platform = "Mobile",
            lastActiveLabel = "Available slot",
            isCurrentPreviewDevice = false
        )
    )
)
