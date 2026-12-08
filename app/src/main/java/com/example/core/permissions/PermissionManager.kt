package com.example.core.permissions

enum class PermissionPolicyStatus(val label: String) {
    SYSTEM_PICKER_ZERO_PERMISSION("System Picker (Zero Broad Access)"),
    ON_DEMAND_JUST_IN_TIME("Just-in-Time Only"),
    INSTALL_TIME_MINIMAL("Install-Time (Minimal)"),
    EXPLICITLY_PROHIBITED("Prohibited / Not Requested")
}

data class ManagedPermissionSpec(
    val id: String,
    val title: String,
    val status: PermissionPolicyStatus,
    val purpose: String,
    val prePermissionRationale: String,
    val deniedFallback: String,
    val revocationPolicy: String
)

/**
 * Declarative Permission Manager enforcing least-privilege, just-in-time requests,
 * and zero silent harvesting of contacts, SMS, call logs, or location.
 */
object PermissionManager {
    val allSpecs: List<ManagedPermissionSpec> = listOf(
        ManagedPermissionSpec(
            id = "contacts",
            title = "Contacts (Khata Lookup & Autofill)",
            status = PermissionPolicyStatus.ON_DEMAND_JUST_IN_TIME,
            purpose = "Search your saved contacts locally and autofill names and phone numbers in Khata.",
            prePermissionRationale = "Allow FINORA to access your contacts so you can quickly find people and automatically fill their saved names and phone numbers in Khata.",
            deniedFallback = "Use the single-item Contact Picker or add Khata people manually anytime.",
            revocationPolicy = "Revoke Contacts permission anytime in Android Settings. FINORA never uploads your address book; only people you save to Khata are stored."
        ),
        ManagedPermissionSpec(
            id = "camera",
            title = "Camera (Receipt & Invoice Capture)",
            status = PermissionPolicyStatus.ON_DEMAND_JUST_IN_TIME,
            purpose = "Capture physical receipt photographs or invoice attachments inside Transactions and Invoices.",
            prePermissionRationale = "Requested only when you tap 'Scan Receipt'. Never active in the background.",
            deniedFallback = "Use the Android Photo Picker or manual transaction entry.",
            revocationPolicy = "Disable Camera permission in OS Settings without blocking any other module."
        ),
        ManagedPermissionSpec(
            id = "photos_media",
            title = "Photos & Media (Receipt Attachments)",
            status = PermissionPolicyStatus.SYSTEM_PICKER_ZERO_PERMISSION,
            purpose = "Attach existing receipt or invoice images via Android Photo Picker (PickVisualMedia).",
            prePermissionRationale = "Zero broad storage or READ_MEDIA_IMAGES permissions are requested; only chosen items are readable.",
            deniedFallback = "Continue creating ledger entries without attachments.",
            revocationPolicy = "Single-item ephemeral grant expires automatically."
        ),
        ManagedPermissionSpec(
            id = "files",
            title = "Files (Statements, PDF, CSV, Excel)",
            status = PermissionPolicyStatus.SYSTEM_PICKER_ZERO_PERMISSION,
            purpose = "Import bank statements, CSV exports, or Excel sheets via Storage Access Framework (SAF).",
            prePermissionRationale = "Uses Android's system document picker; the app cannot browse unrelated folders.",
            deniedFallback = "Enter balances and transactions manually.",
            revocationPolicy = "Revoke persisted document URI grants in Import Center or OS Settings."
        ),
        ManagedPermissionSpec(
            id = "notifications",
            title = "Notifications (Reminders & Security Alerts)",
            status = PermissionPolicyStatus.ON_DEMAND_JUST_IN_TIME,
            purpose = "Deliver bill due reminders, Udhar follow-ups, budget warnings, and login security alerts.",
            prePermissionRationale = "Requested only after you opt into reminders. Sensitive currency amounts stay hidden on lock screens by default.",
            deniedFallback = "All reminders remain visible inside the in-app dashboard inbox.",
            revocationPolicy = "Toggle categories individually in Settings or disable OS notification channel."
        ),
        ManagedPermissionSpec(
            id = "biometrics",
            title = "Biometrics (Optional App Lock)",
            status = PermissionPolicyStatus.ON_DEMAND_JUST_IN_TIME,
            purpose = "Protect local access to personal, family, and business workspaces with device biometrics.",
            prePermissionRationale = "Opt-in only from Settings > Security after device lock screen is configured.",
            deniedFallback = "Standard authenticated session remains protected by OS screen lock.",
            revocationPolicy = "Disable App Lock anytime in Settings."
        ),
        ManagedPermissionSpec(
            id = "internet",
            title = "Internet (Cloud Sync & Backend)",
            status = PermissionPolicyStatus.INSTALL_TIME_MINIMAL,
            purpose = "Encrypted HTTPS synchronization with Firebase backend and secure server-side AI.",
            prePermissionRationale = "Standard install-time permission; offline-first local queue will handle connectivity drops.",
            deniedFallback = "Offline viewing and queued mutations sync automatically when reconnected.",
            revocationPolicy = "Controlled via OS network settings or airplane mode."
        ),
        ManagedPermissionSpec(
            id = "location",
            title = "Location",
            status = PermissionPolicyStatus.EXPLICITLY_PROHIBITED,
            purpose = "Not used in FINORA.",
            prePermissionRationale = "Never requested unless a separately approved future feature explicitly requires it.",
            deniedFallback = "Not applicable — never requested.",
            revocationPolicy = "Not declared in AndroidManifest.xml."
        ),
        ManagedPermissionSpec(
            id = "sms",
            title = "SMS Reading",
            status = PermissionPolicyStatus.EXPLICITLY_PROHIBITED,
            purpose = "Explicitly prohibited — no automatic SMS scraping or bank alert interception.",
            prePermissionRationale = "Never requested.",
            deniedFallback = "Not applicable — manual entry & user-initiated statement import only.",
            revocationPolicy = "Not declared in AndroidManifest.xml."
        ),
        ManagedPermissionSpec(
            id = "call_logs",
            title = "Call Logs",
            status = PermissionPolicyStatus.EXPLICITLY_PROHIBITED,
            purpose = "Explicitly prohibited — never collected or read.",
            prePermissionRationale = "Never requested.",
            deniedFallback = "Not applicable.",
            revocationPolicy = "Not declared in AndroidManifest.xml."
        ),
        ManagedPermissionSpec(
            id = "microphone",
            title = "Microphone",
            status = PermissionPolicyStatus.EXPLICITLY_PROHIBITED,
            purpose = "Not requested in the initial version.",
            prePermissionRationale = "Never requested.",
            deniedFallback = "Text input is used for all ledger entries and AI queries.",
            revocationPolicy = "Not declared in AndroidManifest.xml."
        )
    )

    val prohibitedIds: Set<String> = allSpecs
        .filter { it.status == PermissionPolicyStatus.EXPLICITLY_PROHIBITED }
        .map { it.id }
        .toSet()
}
