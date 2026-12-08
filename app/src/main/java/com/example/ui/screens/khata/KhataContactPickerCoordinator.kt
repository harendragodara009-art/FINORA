package com.example.ui.screens.khata

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.ContactsContract
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import com.example.ui.icons.ContactPhone
import androidx.compose.material.icons.rounded.Phone
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.example.core.contacts.DeviceContactParser
import com.example.core.domain.FinoraDomainEngine
import com.example.core.feedback.FinoraFeedbackEvent
import com.example.core.feedback.LocalFinoraFeedback
import com.example.ui.components.AurevaButton
import com.example.ui.components.AurevaButtonSize
import com.example.ui.components.AurevaButtonVariant
import com.example.ui.components.AurevaModalDialog
import com.example.ui.tokens.AurevaRadii
import com.example.ui.tokens.AurevaSpacing
import com.example.ui.tokens.LocalAurevaColors

data class ResolvedContactPhoneOption(
    val rawDisplayNumber: String,
    val normalizedNumber: String,
    val label: String
)

data class ResolvedContactPickResult(
    val fullName: String,
    val phones: List<ResolvedContactPhoneOption>
)

object KhataContactPickResolver {
    fun formatDisplayPhone(rawNumber: String): String {
        return rawNumber.trim().replace(Regex("\\s+"), " ")
    }

    /**
     * Normalizes candidate phone entries while preserving the clean original display format,
     * handling country codes (+91), brackets, spaces, hyphens, and deduplicating identical digits.
     */
    fun resolvePhoneOptions(
        fullName: String,
        rawPhoneEntries: List<Pair<String, String>>
    ): ResolvedContactPickResult {
        val cleanName = fullName.trim()
        val seenKeys = LinkedHashSet<String>()
        val resolved = ArrayList<ResolvedContactPhoneOption>()

        rawPhoneEntries.forEach { (rawInput, labelInput) ->
            val display = formatDisplayPhone(rawInput)
            val normalized = FinoraDomainEngine.normalizePhoneNumber(display)
            if (FinoraDomainEngine.isValidPhoneNumber(normalized)) {
                val matchKey = FinoraDomainEngine.phoneDigitsMatchKey(normalized)
                if (seenKeys.add(matchKey)) {
                    resolved.add(
                        ResolvedContactPhoneOption(
                            rawDisplayNumber = display,
                            normalizedNumber = normalized,
                            label = labelInput.trim().ifBlank { "Mobile" }
                        )
                    )
                }
            }
        }
        return ResolvedContactPickResult(fullName = cleanName, phones = resolved)
    }

    /**
     * Reads a contact picked via either ContactsContract.Contacts.CONTENT_URI or
     * ContactsContract.CommonDataKinds.Phone.CONTENT_URI safely, extracting both
     * display name and all deduplicated valid phone numbers.
     */
    fun readFromUri(context: Context, uri: Uri): ResolvedContactPickResult {
        val isDirectPhoneUri = uri.toString().contains("/data/phones")
        if (isDirectPhoneUri) {
            return readDirectPhoneUri(context, uri)
        }
        return readContactUri(context, uri)
    }

    private fun readDirectPhoneUri(context: Context, uri: Uri): ResolvedContactPickResult {
        var resolvedName = ""
        val phoneEntries = mutableListOf<Pair<String, String>>()
        try {
            val projection = arrayOf(
                ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
                ContactsContract.CommonDataKinds.Phone.NUMBER,
                ContactsContract.CommonDataKinds.Phone.TYPE,
                ContactsContract.CommonDataKinds.Phone.LABEL
            )
            context.contentResolver.query(uri, projection, null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val idxName = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME)
                    val idxNum = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.NUMBER)
                    val idxType = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.TYPE)
                    val idxLabel = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.LABEL)
                    if (idxName >= 0) resolvedName = cursor.getString(idxName).orEmpty()
                    val num = if (idxNum >= 0) cursor.getString(idxNum).orEmpty() else ""
                    val type = if (idxType >= 0) cursor.getInt(idxType) else ContactsContract.CommonDataKinds.Phone.TYPE_MOBILE
                    val custom = if (idxLabel >= 0) cursor.getString(idxLabel) else null
                    val label = ContactsContract.CommonDataKinds.Phone.getTypeLabel(
                        context.resources,
                        type,
                        custom
                    )?.toString().orEmpty()
                    if (num.isNotBlank()) phoneEntries.add(num to label)
                }
            }
        } catch (_: SecurityException) {
        }
        return resolvePhoneOptions(resolvedName, phoneEntries)
    }

    private fun readContactUri(context: Context, uri: Uri): ResolvedContactPickResult {
        var contactId: String? = null
        var resolvedName = ""
        val phoneEntries = mutableListOf<Pair<String, String>>()

        try {
            context.contentResolver.query(
                uri,
                arrayOf(
                    ContactsContract.Contacts._ID,
                    ContactsContract.Contacts.DISPLAY_NAME
                ),
                null,
                null,
                null
            )?.use { cursor ->
                if (cursor.moveToFirst()) {
                    contactId = cursor.getString(0)
                    resolvedName = cursor.getString(1).orEmpty()
                }
            }

            if (!contactId.isNullOrBlank()) {
                val phoneProjection = arrayOf(
                    ContactsContract.CommonDataKinds.Phone.NUMBER,
                    ContactsContract.CommonDataKinds.Phone.TYPE,
                    ContactsContract.CommonDataKinds.Phone.LABEL
                )
                context.contentResolver.query(
                    ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                    phoneProjection,
                    "${ContactsContract.CommonDataKinds.Phone.CONTACT_ID} = ?",
                    arrayOf(contactId),
                    null
                )?.use { phoneCursor ->
                    val idxNum = phoneCursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.NUMBER)
                    val idxType = phoneCursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.TYPE)
                    val idxLabel = phoneCursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.LABEL)
                    while (phoneCursor.moveToNext()) {
                        val rawNum = if (idxNum >= 0) phoneCursor.getString(idxNum).orEmpty() else ""
                        val type = if (idxType >= 0) phoneCursor.getInt(idxType) else ContactsContract.CommonDataKinds.Phone.TYPE_MOBILE
                        val custom = if (idxLabel >= 0) phoneCursor.getString(idxLabel) else null
                        val label = ContactsContract.CommonDataKinds.Phone.getTypeLabel(
                            context.resources,
                            type,
                            custom
                        )?.toString().orEmpty()
                        if (rawNum.isNotBlank()) {
                            phoneEntries.add(rawNum to label)
                        }
                    }
                }
            }
        } catch (_: SecurityException) {
            // Permission absent or revoked; caller will handle gracefully.
        }

        return resolvePhoneOptions(resolvedName, phoneEntries)
    }
}

/**
 * Shared Khata Contact Picker workflow across Add Customer, People Directory, and Guided Khata Flow:
 * 1. Explains READ_CONTACTS permission clearly before prompting.
 * 2. Offers a privacy-preserving single-number picker (CommonDataKinds.Phone.CONTENT_URI) even if READ_CONTACTS is denied.
 * 3. Extracts BOTH Full Name & Mobile Number, normalizing while preserving display format.
 * 4. Prompts cleanly when a contact has multiple phone numbers so the user selects the intended one.
 */
@Composable
fun rememberKhataContactPicker(
    onContactResolved: (
        fullName: String,
        displayPhone: String,
        normalizedPhone: String,
        statusHint: String
    ) -> Unit
): () -> Unit {
    val context = LocalContext.current
    val extended = LocalAurevaColors.current
    val feedback = LocalFinoraFeedback.current

    var showRationaleDialog by remember { mutableStateOf(false) }
    var permissionDeniedFeedback by remember { mutableStateOf(false) }
    var pendingMultiNumberPick by remember { mutableStateOf<ResolvedContactPickResult?>(null) }

    fun handleResolvedPick(result: ResolvedContactPickResult) {
        when (result.phones.size) {
            0 -> {
                onContactResolved(
                    result.fullName,
                    "",
                    "",
                    if (result.fullName.isNotBlank()) {
                        "Filled name from phone contacts. Enter or confirm mobile number below."
                    } else {
                        "No phone number could be read from that contact. Enter details manually below."
                    }
                )
            }
            1 -> {
                val chosen = result.phones.first()
                onContactResolved(
                    result.fullName,
                    chosen.rawDisplayNumber,
                    chosen.normalizedNumber,
                    "Filled name and mobile number from phone contacts."
                )
            }
            else -> {
                pendingMultiNumberPick = result
            }
        }
    }

    val contactUriPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickContact()
    ) { uri ->
        if (uri != null) {
            handleResolvedPick(KhataContactPickResolver.readFromUri(context, uri))
        }
    }

    val directPhonePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val uri = result.data?.data
        if (uri != null) {
            handleResolvedPick(KhataContactPickResolver.readFromUri(context, uri))
        }
    }

    fun launchSingleNumberFallbackPicker() {
        val intent = Intent(Intent.ACTION_PICK, ContactsContract.CommonDataKinds.Phone.CONTENT_URI)
        runCatching { directPhonePickerLauncher.launch(intent) }
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            permissionDeniedFeedback = false
            showRationaleDialog = false
            contactUriPickerLauncher.launch(null)
        } else {
            permissionDeniedFeedback = true
            showRationaleDialog = true
        }
    }

    if (showRationaleDialog) {
        AurevaModalDialog(
            title = if (permissionDeniedFeedback) "Contacts Permission Not Granted" else "Access Phone Contacts",
            subtitle = "Private, single-contact autofill for Khata",
            icon = Icons.Rounded.ContactPhone,
            onDismiss = {
                showRationaleDialog = false
                permissionDeniedFeedback = false
            },
            primaryActionLabel = if (permissionDeniedFeedback) "Pick Number Instead" else "Allow Contacts",
            onPrimaryAction = {
                if (permissionDeniedFeedback) {
                    showRationaleDialog = false
                    permissionDeniedFeedback = false
                    launchSingleNumberFallbackPicker()
                } else {
                    permissionLauncher.launch(Manifest.permission.READ_CONTACTS)
                }
            },
            secondaryActionLabel = "Enter Manually",
            onSecondaryAction = {
                showRationaleDialog = false
                permissionDeniedFeedback = false
            }
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(AurevaSpacing.sm)) {
                Text(
                    text = if (permissionDeniedFeedback) {
                        "Full contacts permission was declined. You can still pick a single phone number directly without granting address-book access, open App Settings, or type the customer's number manually."
                    } else {
                        DeviceContactParser.PERMISSION_RATIONALE
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = extended.textPrimary
                )
                Text(
                    text = "FINORA never uploads your address book. Only the specific customer you confirm is saved to your workspace.",
                    style = MaterialTheme.typography.bodySmall,
                    color = extended.textSecondary
                )
                if (!permissionDeniedFeedback) {
                    AurevaButton(
                        text = "Pick One Number Without Full Access",
                        onClick = {
                            showRationaleDialog = false
                            launchSingleNumberFallbackPicker()
                        },
                        variant = AurevaButtonVariant.OUTLINE,
                        size = AurevaButtonSize.SMALL,
                        modifier = Modifier.fillMaxWidth(),
                        testTag = "khata_pick_single_phone_fallback_button"
                    )
                } else {
                    AurevaButton(
                        text = "Open App Settings",
                        onClick = {
                            showRationaleDialog = false
                            permissionDeniedFeedback = false
                            val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                                data = Uri.fromParts("package", context.packageName, null)
                            }
                            runCatching { context.startActivity(intent) }
                        },
                        variant = AurevaButtonVariant.OUTLINE,
                        size = AurevaButtonSize.SMALL,
                        modifier = Modifier.fillMaxWidth(),
                        testTag = "khata_contact_permission_settings_button"
                    )
                }
            }
        }
    }

    val multi = pendingMultiNumberPick
    if (multi != null) {
        AurevaModalDialog(
            title = "Select Mobile Number",
            subtitle = "${multi.fullName.ifBlank { "Selected contact" }} has ${multi.phones.size} numbers",
            icon = Icons.Rounded.Phone,
            onDismiss = { pendingMultiNumberPick = null },
            primaryActionLabel = "Use ${multi.phones.first().label}",
            onPrimaryAction = {
                val chosen = multi.phones.first()
                pendingMultiNumberPick = null
                onContactResolved(
                    multi.fullName,
                    chosen.rawDisplayNumber,
                    chosen.normalizedNumber,
                    "Filled name and ${chosen.label} number from phone contacts."
                )
            },
            secondaryActionLabel = "Cancel",
            onSecondaryAction = { pendingMultiNumberPick = null }
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(AurevaSpacing.xs)) {
                multi.phones.forEachIndexed { idx, option ->
                    Surface(
                        onClick = {
                            feedback.trigger(FinoraFeedbackEvent.SELECTION)
                            pendingMultiNumberPick = null
                            onContactResolved(
                                multi.fullName,
                                option.rawDisplayNumber,
                                option.normalizedNumber,
                                "Filled name and ${option.label} number from phone contacts."
                            )
                        },
                        shape = RoundedCornerShape(AurevaRadii.md),
                        color = extended.elevatedSurface,
                        border = BorderStroke(1.dp, extended.subtleBorder),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("khata_multi_number_option_$idx")
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = option.rawDisplayNumber,
                                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                                    color = extended.textPrimary
                                )
                                Text(
                                    text = option.label,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = extended.textSecondary
                                )
                            }
                            Icon(
                                imageVector = Icons.Rounded.Phone,
                                contentDescription = "Choose ${option.label} number",
                                tint = extended.brandEmerald
                            )
                        }
                    }
                }
            }
        }
    }

    return {
        val granted = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.READ_CONTACTS
        ) == PackageManager.PERMISSION_GRANTED
        if (granted) {
            contactUriPickerLauncher.launch(null)
        } else {
            permissionDeniedFeedback = false
            showRationaleDialog = true
        }
    }
}
