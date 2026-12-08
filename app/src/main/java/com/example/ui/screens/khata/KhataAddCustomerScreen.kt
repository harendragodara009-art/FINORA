package com.example.ui.screens.khata

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import com.example.ui.icons.ContactPhone
import com.example.ui.icons.PersonAdd
import com.example.ui.icons.WarningAmber
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.KeyboardType
import com.example.core.contacts.DeviceContactParser
import com.example.core.domain.FinoraDomainEngine
import com.example.core.feedback.FinoraFeedbackEvent
import com.example.core.feedback.LocalFinoraFeedback
import com.example.core.firebase.ContactImportSource
import com.example.core.firebase.ContactRelationship
import com.example.core.firebase.WorkspaceContactDoc
import com.example.core.firebase.WorkspaceDoc
import com.example.core.validation.FinoraFormValidator
import com.example.ui.components.AurevaButton
import com.example.ui.components.AurevaButtonSize
import com.example.ui.components.AurevaButtonVariant
import com.example.ui.components.AurevaFilterChips
import com.example.ui.components.AurevaTextField
import com.example.ui.components.EditorialLedgerSection
import com.example.ui.components.EditorialPageHeader
import com.example.ui.components.NoticeBanner
import com.example.ui.components.StatusPillTone
import com.example.ui.components.UnsavedChangesConfirmDialog
import com.example.ui.layout.RegisterUnsavedChangesGuard
import com.example.ui.tokens.AurevaSpacing
import com.example.ui.tokens.LocalAurevaColors

/**
 * Dedicated Customer-First creation screen for Digital Khata:
 * - Saves Full Name & Mobile Number as an independent party with a stable unique ID.
 * - Validates name & mobile number cleanly and prevents duplicate customers by normalized phone.
 * - Supports optional device contact selection as convenience while keeping manual entry first-class.
 * - Requires NO financial transaction to register a customer.
 * - Immediately opens that customer's profile & ledger upon saving.
 */
@Composable
fun KhataAddCustomerScreen(
    workspace: WorkspaceDoc?,
    contacts: List<WorkspaceContactDoc>,
    onSaveCustomer: (
        fullName: String,
        phoneNumber: String,
        notes: String?,
        importSource: ContactImportSource,
        relationship: ContactRelationship,
        onResult: (createdContactId: String?, error: String?) -> Unit
    ) -> Unit,
    onOpenExistingLedger: (String) -> Unit,
    onCustomerSavedNavigateToLedger: (String) -> Unit,
    onBack: () -> Unit
) {
    val extended = LocalAurevaColors.current
    val feedback = LocalFinoraFeedback.current

    var fullName by rememberSaveable { mutableStateOf("") }
    var mobileNumber by rememberSaveable { mutableStateOf("") }
    var notes by rememberSaveable { mutableStateOf("") }
    var selectedRelationship by rememberSaveable { mutableStateOf(ContactRelationship.CUSTOMER) }
    var importSource by rememberSaveable { mutableStateOf(ContactImportSource.MANUAL) }
    var pickerHint by remember { mutableStateOf<String?>(null) }
    var nameError by remember { mutableStateOf<String?>(null) }
    var phoneError by remember { mutableStateOf<String?>(null) }
    var submitError by remember { mutableStateOf<String?>(null) }
    var submitting by remember { mutableStateOf(false) }
    var showDiscardDialog by remember { mutableStateOf(false) }

    val duplicateCustomer = remember(mobileNumber, contacts) {
        DeviceContactParser.findDuplicateKhataParty(
            existingParties = contacts,
            candidatePhone = mobileNumber
        )
    }

    val hasUnsavedChanges = !submitting && (
        fullName.isNotBlank() || mobileNumber.isNotBlank() || notes.isNotBlank()
    )
    RegisterUnsavedChangesGuard(
        ownerKey = "khata_add_customer_form",
        hasUnsavedChanges = hasUnsavedChanges,
        title = "Discard New Customer?",
        message = "You have entered customer details that have not been saved yet."
    )
    val handleBack: () -> Unit = {
        if (hasUnsavedChanges) showDiscardDialog = true else onBack()
    }
    BackHandler(enabled = hasUnsavedChanges) { showDiscardDialog = true }

    if (showDiscardDialog) {
        UnsavedChangesConfirmDialog(
            title = "Discard New Customer?",
            message = "You have entered customer details that have not been saved yet.",
            onKeepEditing = { showDiscardDialog = false },
            onDiscard = {
                showDiscardDialog = false
                onBack()
            }
        )
    }

    val launchContactPicker = rememberKhataContactPicker { pickedName, displayPhone, normalizedPhone, statusHint ->
        if (pickedName.isNotBlank()) fullName = pickedName
        if (displayPhone.isNotBlank() || normalizedPhone.isNotBlank()) {
            mobileNumber = displayPhone.ifBlank { normalizedPhone }
        }
        pickerHint = statusHint
        importSource = ContactImportSource.CONTACT_PICKER
        nameError = null
        phoneError = null
        submitError = null
    }

    fun validateAndSave() {
        if (submitting) return
        val validation = FinoraFormValidator.validateKhataCustomer(
            fullName = fullName,
            mobileNumber = mobileNumber,
            duplicateOwnerName = duplicateCustomer?.fullName
        )
        nameError = validation.nameError
        phoneError = validation.phoneError
        if (!validation.isValid) {
            feedback.trigger(FinoraFeedbackEvent.ERROR)
            return
        }
        val cleanName = fullName.trim()
        val normalizedPhone = FinoraDomainEngine.normalizePhoneNumber(mobileNumber)
        submitting = true
        submitError = null
        onSaveCustomer(
            cleanName,
            normalizedPhone,
            notes.trim().ifBlank { null },
            importSource,
            selectedRelationship
        ) { createdContactId, err ->
            submitting = false
            if (err == null && !createdContactId.isNullOrBlank()) {
                feedback.trigger(FinoraFeedbackEvent.SAVE_SUCCESS)
                onCustomerSavedNavigateToLedger(createdContactId)
            } else {
                feedback.trigger(FinoraFeedbackEvent.ERROR)
                submitError = err ?: "Could not save customer."
            }
        }
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .testTag("khata_add_customer_screen"),
        contentPadding = PaddingValues(AurevaSpacing.md),
        verticalArrangement = Arrangement.spacedBy(AurevaSpacing.md)
    ) {
        item {
            EditorialPageHeader(
                eyebrow = "DIGITAL KHATA",
                title = "Add Customer",
                subtitle = "Save customer profile for ${workspace?.name ?: "Active Workspace"} — no transaction required",
                onBack = handleBack
            )
        }

        item {
            AurevaButton(
                text = "Pick from Phone Contacts (Optional)",
                onClick = { launchContactPicker() },
                variant = AurevaButtonVariant.OUTLINE,
                size = AurevaButtonSize.MEDIUM,
                leadingIcon = Icons.Rounded.ContactPhone,
                modifier = Modifier.fillMaxWidth(),
                testTag = "add_customer_pick_contact_button"
            )
        }

        if (!pickerHint.isNullOrBlank()) {
            item {
                NoticeBanner(
                    title = "Contact Imported",
                    message = pickerHint!!,
                    icon = Icons.Rounded.ContactPhone,
                    tone = StatusPillTone.EMERALD
                )
            }
        }

        item {
            EditorialLedgerSection {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(AurevaSpacing.md),
                    verticalArrangement = Arrangement.spacedBy(AurevaSpacing.sm)
                ) {
                    AurevaTextField(
                        value = fullName,
                        onValueChange = {
                            fullName = it.take(100)
                            nameError = null
                            submitError = null
                        },
                        label = "Full Name *",
                        placeholder = "e.g., Ramesh Sharma",
                        errorText = nameError,
                        testTag = "add_customer_name_input"
                    )
                    AurevaTextField(
                        value = mobileNumber,
                        onValueChange = {
                            mobileNumber = it.take(20)
                            phoneError = null
                            submitError = null
                        },
                        label = "Mobile Number *",
                        placeholder = "+91 98765 43210",
                        errorText = phoneError,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                        testTag = "add_customer_phone_input"
                    )
                    Text(
                        text = "Party Type",
                        style = MaterialTheme.typography.labelMedium,
                        color = extended.textSecondary
                    )
                    AurevaFilterChips(
                        options = listOf(
                            ContactRelationship.CUSTOMER,
                            ContactRelationship.SUPPLIER,
                            ContactRelationship.FRIEND,
                            ContactRelationship.FAMILY,
                            ContactRelationship.OTHER
                        ).map { it.label },
                        selectedOption = selectedRelationship.label,
                        onSelect = { label ->
                            feedback.trigger(FinoraFeedbackEvent.SELECTION)
                            selectedRelationship = ContactRelationship.entries.first { it.label == label }
                        }
                    )
                    AurevaTextField(
                        value = notes,
                        onValueChange = { notes = it.take(300) },
                        label = "Notes / Address (Optional)",
                        placeholder = "e.g., Wholesale stationery buyer, Sector 14",
                        testTag = "add_customer_notes_input"
                    )
                }
            }
        }

        if (duplicateCustomer != null) {
            item {
                NoticeBanner(
                    title = "Customer Already Exists",
                    message = "${duplicateCustomer.fullName} (${duplicateCustomer.phoneNumber}) is already registered in this Khata.",
                    icon = Icons.Rounded.WarningAmber,
                    tone = StatusPillTone.DESTRUCTIVE,
                    modifier = Modifier.testTag("add_customer_duplicate_banner")
                )
                Spacer(modifier = Modifier.height(AurevaSpacing.xs))
                AurevaButton(
                    text = "Open ${duplicateCustomer.fullName}'s Ledger",
                    onClick = { onOpenExistingLedger(duplicateCustomer.id) },
                    variant = AurevaButtonVariant.OUTLINE,
                    size = AurevaButtonSize.MEDIUM,
                    modifier = Modifier.fillMaxWidth(),
                    testTag = "add_customer_open_duplicate_ledger"
                )
            }
        }

        if (!submitError.isNullOrBlank()) {
            item {
                NoticeBanner(
                    title = "Could Not Save Customer",
                    message = submitError!!,
                    icon = Icons.Rounded.WarningAmber,
                    tone = StatusPillTone.DESTRUCTIVE,
                    modifier = Modifier.testTag("add_customer_error_banner")
                )
            }
        }

        item {
            AurevaButton(
                text = "Save Customer & Add Entry",
                onClick = { validateAndSave() },
                loading = submitting,
                enabled = duplicateCustomer == null && !submitting,
                leadingIcon = Icons.Rounded.PersonAdd,
                size = AurevaButtonSize.LARGE,
                modifier = Modifier.fillMaxWidth(),
                testTag = "add_customer_save_button"
            )
            Spacer(modifier = Modifier.height(AurevaSpacing.md))
        }
    }
}
