package com.example.ui.screens.khata
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import com.example.ui.icons.ArrowDownward
import com.example.ui.icons.ArrowUpward
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import com.example.ui.icons.ContactPhone
import com.example.ui.icons.PersonAdd
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.core.contacts.DeviceContactParser
import com.example.core.contacts.DeviceContactRecord
import com.example.core.contacts.DeviceContactsRepository
import com.example.core.domain.FinoraDomainEngine
import com.example.core.feedback.FinoraFeedbackEvent
import com.example.core.feedback.LocalFinoraFeedback
import com.example.core.firebase.ContactImportSource
import com.example.core.firebase.ContactRelationship
import com.example.core.firebase.KhataDirection
import com.example.core.firebase.WorkspaceContactDoc
import com.example.core.money.MoneyAmount
import com.example.ui.components.AurevaButton
import com.example.ui.components.AurevaButtonSize
import com.example.ui.components.AurevaButtonVariant
import com.example.ui.components.AurevaFilterChips
import com.example.ui.components.AurevaSearchField
import com.example.ui.components.AurevaTextField
import com.example.ui.components.StatusPill
import com.example.ui.components.StatusPillTone
import com.example.ui.theme.FinancialTextStyles
import com.example.ui.tokens.AurevaControlSize
import com.example.ui.tokens.AurevaMotion
import com.example.ui.tokens.AurevaPalette
import com.example.ui.tokens.AurevaRadii
import com.example.ui.tokens.AurevaSpacing
import com.example.ui.tokens.LocalAurevaColors
import com.example.ui.tokens.LocalReducedMotion
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private const val ONE_DAY_MS = 24L * 60L * 60L * 1000L

private fun formatGuidedDate(epochMs: Long): String {
    return SimpleDateFormat("dd MMM yyyy", Locale.getDefault()).format(Date(epochMs))
}

/**
 * Dedicated 5-step guided Digital Khata flow launched from the floating "Add Person" button:
 * Step 1: Choose direction ("They Gave Me Money" vs "I Gave Them Money")
 * Step 2: Enter amount (with quick amount chips)
 * Step 3: Select existing Khata person, pick from device contacts, or add a new person
 * Step 4: Add optional note & choose entry date
 * Step 5: Review summary & confirm save (reuses existing party or creates party + entry atomically)
 */
@Composable
fun KhataGuidedAddPersonSheet(
    contacts: List<WorkspaceContactDoc>,
    currency: String,
    onDismiss: () -> Unit,
    onConfirmSave: (
        existingContactId: String?,
        personName: String,
        personPhone: String,
        relationship: ContactRelationship,
        importSource: ContactImportSource,
        direction: KhataDirection,
        amountInput: String,
        note: String?,
        dateEpochMs: Long,
        onResult: (createdContactId: String?, error: String?) -> Unit
    ) -> Unit,
    onSavedNavigateToLedger: ((String) -> Unit)? = null
) {
    val extended = LocalAurevaColors.current
    val feedback = LocalFinoraFeedback.current
    val reducedMotion = LocalReducedMotion.current
    val context = LocalContext.current

    val contactsRepo = remember(context) { DeviceContactsRepository(context) }
    var deviceContacts by remember { mutableStateOf<List<DeviceContactRecord>>(emptyList()) }

    LaunchedEffect(Unit) {
        if (contactsRepo.hasReadContactsPermission()) {
            contactsRepo.loadContacts(forceRefresh = false).onSuccess {
                deviceContacts = it
            }
        }
    }

    var step by remember { mutableIntStateOf(1) }
    var direction by remember { mutableStateOf<KhataDirection?>(null) }
    var amountInput by remember { mutableStateOf("") }
    var selectedExistingContact by remember { mutableStateOf<WorkspaceContactDoc?>(null) }
    var personSearch by remember { mutableStateOf("") }
    var addingNewPerson by remember { mutableStateOf(contacts.isEmpty()) }
    var newPersonName by remember { mutableStateOf("") }
    var newPersonPhone by remember { mutableStateOf("") }
    var newPersonRelationship by remember { mutableStateOf(ContactRelationship.CUSTOMER) }
    var newPersonSource by remember { mutableStateOf(ContactImportSource.MANUAL) }
    var noteInput by remember { mutableStateOf("") }
    var dateOffsetDays by remember { mutableIntStateOf(0) }
    var validationError by remember { mutableStateOf<String?>(null) }
    var submitting by remember { mutableStateOf(false) }

    val selectedDateMs = remember(dateOffsetDays) {
        System.currentTimeMillis() - (dateOffsetDays * ONE_DAY_MS)
    }

    val launchContactPicker = rememberKhataContactPicker { resolvedName, displayPhone, normalizedPhone, statusHint ->
        if (resolvedName.isNotBlank() || displayPhone.isNotBlank() || normalizedPhone.isNotBlank()) {
            selectedExistingContact = null
            addingNewPerson = true
            if (resolvedName.isNotBlank()) newPersonName = resolvedName
            val bestPhone = displayPhone.ifBlank { normalizedPhone }
            if (bestPhone.isNotBlank()) {
                newPersonPhone = bestPhone
                validationError = null
            } else {
                validationError = statusHint
            }
            newPersonSource = ContactImportSource.CONTACT_PICKER
        }
    }

    val duplicatePhoneParty = remember(newPersonPhone, contacts) {
        if (newPersonPhone.isBlank()) null
        else DeviceContactParser.findDuplicateKhataParty(contacts, newPersonPhone)
    }

    val effectivePersonName = selectedExistingContact?.fullName ?: newPersonName.trim()
    val effectivePersonPhone = selectedExistingContact?.phoneNumber
        ?: FinoraDomainEngine.normalizePhoneNumber(newPersonPhone)
    val effectiveRelationship = selectedExistingContact?.resolvedRelationship() ?: newPersonRelationship

    val stepTitle = when (step) {
        1 -> "Choose Transaction Type"
        2 -> "Enter Amount"
        3 -> "Select or Add Person"
        4 -> "Note & Entry Date"
        else -> "Confirm & Save"
    }

    Dialog(
        onDismissRequest = { if (!submitting) onDismiss() },
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = AurevaSpacing.md, vertical = AurevaSpacing.lg)
                .testTag("khata_guided_flow_dialog"),
            shape = RoundedCornerShape(AurevaRadii.xl),
            color = extended.cardSurface,
            border = BorderStroke(1.dp, extended.subtleBorder)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(AurevaSpacing.md),
                verticalArrangement = Arrangement.spacedBy(AurevaSpacing.md)
            ) {
                // Header with Step indicator & Close
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        if (step > 1) {
                            IconButton(
                                onClick = {
                                    validationError = null
                                    step -= 1
                                },
                                modifier = Modifier
                                    .size(AurevaControlSize.minTouchTarget)
                                    .testTag("khata_guided_back_button")
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                                    contentDescription = "Previous step",
                                    tint = extended.textPrimary
                                )
                            }
                        }
                        Column {
                            Text(
                                text = "STEP $step OF 5",
                                style = MaterialTheme.typography.labelSmall,
                                color = extended.brandEmerald
                            )
                            Text(
                                text = stepTitle,
                                style = MaterialTheme.typography.titleMedium,
                                color = extended.textPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                    IconButton(
                        onClick = { if (!submitting) onDismiss() },
                        modifier = Modifier
                            .size(AurevaControlSize.minTouchTarget)
                            .testTag("khata_guided_close_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = "Close guided flow",
                            tint = extended.textSecondary
                        )
                    }
                }

                LinearProgressIndicator(
                    progress = { step / 5f },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(5.dp)
                        .clip(RoundedCornerShape(3.dp)),
                    color = extended.brandEmerald,
                    trackColor = extended.elevatedSurface
                )

                // Step body
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f, fill = false)
                        .verticalScroll(rememberScrollState())
                ) {
                    AnimatedContent(
                        targetState = step,
                        transitionSpec = {
                            val dur = AurevaMotion.duration(AurevaMotion.fastMs, reducedMotion)
                            fadeIn(tween(dur)) togetherWith fadeOut(tween(dur))
                        },
                        label = "khata_guided_step"
                    ) { currentStep ->
                        when (currentStep) {
                            1 -> {
                                Column(verticalArrangement = Arrangement.spacedBy(AurevaSpacing.sm)) {
                                    Text(
                                        text = "Start by choosing whether you received money or gave money.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = extended.textSecondary
                                    )
                                    GuidedDirectionCard(
                                        title = "They Gave Me Money",
                                        subtitle = "You received cash, UPI, or payment from this person",
                                        badgeText = "Received",
                                        icon = Icons.Rounded.ArrowDownward,
                                        accentColor = extended.positive,
                                        selected = direction == KhataDirection.RECEIVED,
                                        testTag = "khata_guided_dir_received",
                                        onClick = {
                                            if (feedback.hapticsEnabled) feedback.playHapticOnly(FinoraFeedbackEvent.SELECTION)
                                            direction = KhataDirection.RECEIVED
                                            validationError = null
                                            step = 2
                                        }
                                    )
                                    GuidedDirectionCard(
                                        title = "I Gave Them Money",
                                        subtitle = "You gave money, goods on credit, or an advance to them",
                                        badgeText = "Given",
                                        icon = Icons.Rounded.ArrowUpward,
                                        accentColor = AurevaPalette.AccentOrange,
                                        selected = direction == KhataDirection.GIVEN,
                                        testTag = "khata_guided_dir_given",
                                        onClick = {
                                            if (feedback.hapticsEnabled) feedback.playHapticOnly(FinoraFeedbackEvent.SELECTION)
                                            direction = KhataDirection.GIVEN
                                            validationError = null
                                            step = 2
                                        }
                                    )
                                }
                            }

                            2 -> {
                                Column(verticalArrangement = Arrangement.spacedBy(AurevaSpacing.sm)) {
                                    StatusPill(
                                        text = if (direction == KhataDirection.RECEIVED) "They Gave Me Money" else "I Gave Them Money",
                                        tone = if (direction == KhataDirection.RECEIVED) StatusPillTone.EMERALD else StatusPillTone.GOLD
                                    )
                                    AurevaTextField(
                                        value = amountInput,
                                        onValueChange = { amountInput = it; validationError = null },
                                        label = "Amount ($currency) *",
                                        placeholder = "0.00",
                                        errorText = validationError,
                                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                        testTag = "khata_guided_amount_input"
                                    )
                                    Text(
                                        text = "Quick amounts",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = extended.textSecondary
                                    )
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        listOf("100", "500", "1000", "5000").forEach { preset ->
                                            Surface(
                                                onClick = {
                                                    if (feedback.hapticsEnabled) feedback.playHapticOnly(FinoraFeedbackEvent.TAP)
                                                    amountInput = preset
                                                    validationError = null
                                                },
                                                shape = RoundedCornerShape(AurevaRadii.pill),
                                                color = extended.elevatedSurface,
                                                border = BorderStroke(1.dp, extended.subtleBorder),
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .heightIn(min = 40.dp)
                                            ) {
                                                Box(contentAlignment = Alignment.Center) {
                                                    Text(
                                                        text = preset,
                                                        style = MaterialTheme.typography.labelMedium,
                                                        color = extended.textPrimary
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }

                            3 -> {
                                val filteredContacts = remember(contacts, personSearch) {
                                    if (personSearch.isBlank()) contacts
                                    else contacts.filter {
                                        it.fullName.contains(personSearch, ignoreCase = true) ||
                                            it.phoneNumber.contains(personSearch, ignoreCase = true)
                                    }
                                }
                                val filteredDevice = remember(deviceContacts, personSearch) {
                                    if (deviceContacts.isEmpty()) emptyList()
                                    else DeviceContactParser.searchContacts(deviceContacts, personSearch, limit = 5)
                                }

                                Column(verticalArrangement = Arrangement.spacedBy(AurevaSpacing.sm)) {
                                    if (contacts.isNotEmpty()) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            AurevaButton(
                                                text = "Existing (${contacts.size})",
                                                onClick = {
                                                    addingNewPerson = false
                                                    validationError = null
                                                },
                                                variant = if (!addingNewPerson) AurevaButtonVariant.PRIMARY else AurevaButtonVariant.OUTLINE,
                                                size = AurevaButtonSize.SMALL,
                                                modifier = Modifier.weight(1f),
                                                testTag = "khata_guided_mode_existing"
                                            )
                                            AurevaButton(
                                                text = "New Person",
                                                onClick = {
                                                    addingNewPerson = true
                                                    selectedExistingContact = null
                                                    validationError = null
                                                },
                                                variant = if (addingNewPerson) AurevaButtonVariant.PRIMARY else AurevaButtonVariant.OUTLINE,
                                                size = AurevaButtonSize.SMALL,
                                                leadingIcon = Icons.Rounded.PersonAdd,
                                                modifier = Modifier.weight(1f),
                                                testTag = "khata_guided_mode_new"
                                            )
                                        }
                                    }

                                    if (!addingNewPerson && contacts.isNotEmpty()) {
                                        AurevaSearchField(
                                            query = personSearch,
                                            onQueryChange = { personSearch = it },
                                            placeholder = "Search Khata people by name or phone",
                                            testTag = "khata_guided_person_search"
                                        )
                                        if (filteredContacts.isEmpty()) {
                                            Text(
                                                text = "No saved Khata person matched '$personSearch'. Tap 'New Person' above to add them.",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = extended.textSecondary
                                            )
                                        } else {
                                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                                filteredContacts.forEach { person ->
                                                    val isSelected = selectedExistingContact?.id == person.id
                                                    Surface(
                                                        onClick = {
                                                            if (feedback.hapticsEnabled) feedback.playHapticOnly(FinoraFeedbackEvent.SELECTION)
                                                            selectedExistingContact = person
                                                            validationError = null
                                                        },
                                                        shape = RoundedCornerShape(AurevaRadii.md),
                                                        color = if (isSelected) extended.brandEmeraldContainer else extended.elevatedSurface,
                                                        border = BorderStroke(
                                                            1.dp,
                                                            if (isSelected) extended.brandEmerald else extended.subtleBorder
                                                        ),
                                                        modifier = Modifier
                                                            .fillMaxWidth()
                                                            .testTag("khata_guided_existing_${person.id}")
                                                    ) {
                                                        Row(
                                                            modifier = Modifier
                                                                .fillMaxWidth()
                                                                .padding(horizontal = 12.dp, vertical = 10.dp),
                                                            horizontalArrangement = Arrangement.SpaceBetween,
                                                            verticalAlignment = Alignment.CenterVertically
                                                        ) {
                                                            Column(modifier = Modifier.weight(1f)) {
                                                                Text(
                                                                    text = person.fullName,
                                                                    style = MaterialTheme.typography.titleSmall,
                                                                    color = extended.textPrimary,
                                                                    maxLines = 1,
                                                                    overflow = TextOverflow.Ellipsis
                                                                )
                                                                Text(
                                                                    text = "${person.phoneNumber} • ${person.resolvedRelationship().label}",
                                                                    style = MaterialTheme.typography.bodySmall,
                                                                    color = extended.textSecondary,
                                                                    maxLines = 1,
                                                                    overflow = TextOverflow.Ellipsis
                                                                )
                                                            }
                                                            if (isSelected) {
                                                                Icon(
                                                                    imageVector = Icons.Rounded.CheckCircle,
                                                                    contentDescription = "Selected",
                                                                    tint = extended.brandEmerald,
                                                                    modifier = Modifier.size(20.dp)
                                                                )
                                                            }
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                    } else {
                                        AurevaButton(
                                            text = "Pick From Phone Contacts",
                                            onClick = { launchContactPicker() },
                                            variant = AurevaButtonVariant.OUTLINE,
                                            size = AurevaButtonSize.SMALL,
                                            leadingIcon = Icons.Rounded.ContactPhone,
                                            modifier = Modifier.fillMaxWidth(),
                                            testTag = "khata_guided_pick_contact"
                                        )
                                        if (filteredDevice.isNotEmpty()) {
                                            Text(
                                                text = "Quick pick from device contacts",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = extended.textSecondary
                                            )
                                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                                filteredDevice.take(3).forEach { dc ->
                                                    val phoneText = dc.primaryPhone?.rawNumber ?: dc.primaryPhone?.normalizedNumber.orEmpty()
                                                    Surface(
                                                        onClick = {
                                                            newPersonName = dc.displayName
                                                            newPersonPhone = dc.primaryPhone?.normalizedNumber ?: phoneText
                                                            newPersonSource = ContactImportSource.CONTACT_PICKER
                                                            validationError = null
                                                        },
                                                        shape = RoundedCornerShape(AurevaRadii.sm),
                                                        color = extended.elevatedSurface,
                                                        border = BorderStroke(1.dp, extended.subtleBorder),
                                                        modifier = Modifier.fillMaxWidth()
                                                    ) {
                                                        Row(
                                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                                            horizontalArrangement = Arrangement.SpaceBetween,
                                                            verticalAlignment = Alignment.CenterVertically
                                                        ) {
                                                            Text(dc.displayName, style = MaterialTheme.typography.labelLarge, color = extended.textPrimary)
                                                            Text(phoneText, style = MaterialTheme.typography.bodySmall, color = extended.textSecondary)
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                        AurevaTextField(
                                            value = newPersonName,
                                            onValueChange = { newPersonName = it; validationError = null },
                                            label = "Full Name *",
                                            placeholder = "e.g., Priya Verma",
                                            testTag = "khata_guided_new_name_input"
                                        )
                                        AurevaTextField(
                                            value = newPersonPhone,
                                            onValueChange = { newPersonPhone = it; validationError = null },
                                            label = "Phone Number *",
                                            placeholder = "+91 98765 43210",
                                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                                            errorText = validationError,
                                            testTag = "khata_guided_new_phone_input"
                                        )
                                        if (duplicatePhoneParty != null) {
                                            Surface(
                                                onClick = {
                                                    selectedExistingContact = duplicatePhoneParty
                                                    addingNewPerson = false
                                                    validationError = null
                                                },
                                                shape = RoundedCornerShape(AurevaRadii.md),
                                                color = extended.brandGoldContainer,
                                                border = BorderStroke(1.dp, extended.brandGoldInk.copy(alpha = 0.4f)),
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .testTag("khata_guided_reuse_duplicate")
                                            ) {
                                                Text(
                                                    text = "Already in Khata as '${duplicatePhoneParty.fullName}'. Tap here to add this entry to their existing ledger instead.",
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = extended.brandGoldInk,
                                                    modifier = Modifier.padding(10.dp)
                                                )
                                            }
                                        }
                                        Text(
                                            text = "Category",
                                            style = MaterialTheme.typography.labelMedium,
                                            color = extended.textSecondary
                                        )
                                        AurevaFilterChips(
                                            options = ContactRelationship.entries.map { it.label },
                                            selectedOption = newPersonRelationship.label,
                                            onSelect = { label ->
                                                newPersonRelationship = ContactRelationship.entries.first { it.label == label }
                                            }
                                        )
                                    }
                                    if (validationError != null && (!addingNewPerson || contacts.isNotEmpty())) {
                                        Text(
                                            text = validationError!!,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = extended.destructive
                                        )
                                    }
                                }
                            }

                            4 -> {
                                Column(verticalArrangement = Arrangement.spacedBy(AurevaSpacing.sm)) {
                                    Text(
                                        text = "Entry Date: ${formatGuidedDate(selectedDateMs)}",
                                        style = MaterialTheme.typography.labelLarge,
                                        color = extended.textPrimary
                                    )
                                    AurevaFilterChips(
                                        options = listOf("Today", "Yesterday", "2 Days Ago", "7 Days Ago"),
                                        selectedOption = when (dateOffsetDays) {
                                            0 -> "Today"
                                            1 -> "Yesterday"
                                            2 -> "2 Days Ago"
                                            else -> "7 Days Ago"
                                        },
                                        onSelect = { chosen ->
                                            dateOffsetDays = when (chosen) {
                                                "Today" -> 0
                                                "Yesterday" -> 1
                                                "2 Days Ago" -> 2
                                                else -> 7
                                            }
                                        }
                                    )
                                    AurevaTextField(
                                        value = noteInput,
                                        onValueChange = { noteInput = it.take(260) },
                                        label = "Note / Reason (Optional)",
                                        placeholder = if (direction == KhataDirection.RECEIVED) {
                                            "e.g., UPI payment received"
                                        } else {
                                            "e.g., Monthly groceries credit"
                                        },
                                        testTag = "khata_guided_note_input"
                                    )
                                }
                            }

                            else -> {
                                val resolvedDir = direction ?: KhataDirection.GIVEN
                                val parsedMinor = FinoraDomainEngine.parseMajorToMinorUnits(amountInput) ?: 0L
                                Column(verticalArrangement = Arrangement.spacedBy(AurevaSpacing.sm)) {
                                    Surface(
                                        shape = RoundedCornerShape(AurevaRadii.lg),
                                        color = extended.elevatedSurface,
                                        border = BorderStroke(1.dp, extended.subtleBorder),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Column(
                                            modifier = Modifier.padding(AurevaSpacing.md),
                                            verticalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.SpaceBetween,
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                StatusPill(
                                                    text = if (resolvedDir == KhataDirection.RECEIVED) "They Gave Me Money" else "I Gave Them Money",
                                                    tone = if (resolvedDir == KhataDirection.RECEIVED) StatusPillTone.EMERALD else StatusPillTone.GOLD
                                                )
                                                StatusPill(
                                                    text = if (selectedExistingContact != null || duplicatePhoneParty != null) "Existing Party" else "New Person",
                                                    tone = StatusPillTone.NEUTRAL
                                                )
                                            }
                                            Text(
                                                text = MoneyAmount(parsedMinor, currency).format(),
                                                style = FinancialTextStyles.heroAmount,
                                                color = if (resolvedDir == KhataDirection.RECEIVED) extended.positive else extended.textPrimary
                                            )
                                            HorizontalDivider(color = extended.subtleBorder)
                                            GuidedSummaryRow("Person", effectivePersonName)
                                            GuidedSummaryRow("Phone", effectivePersonPhone)
                                            GuidedSummaryRow("Category", effectiveRelationship.label)
                                            GuidedSummaryRow("Date", formatGuidedDate(selectedDateMs))
                                            if (noteInput.isNotBlank()) {
                                                GuidedSummaryRow("Note", noteInput.trim())
                                            }
                                        }
                                    }
                                    if (validationError != null) {
                                        Text(
                                            text = validationError!!,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = extended.destructive
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                // Footer action button (Steps 2..5)
                if (step > 1) {
                    val primaryLabel = if (step < 5) "Continue" else "Save Khata Entry"
                    AurevaButton(
                        text = primaryLabel,
                        onClick = {
                            if (submitting) return@AurevaButton
                            when (step) {
                                2 -> {
                                    val parsed = FinoraDomainEngine.parseMajorToMinorUnits(amountInput)
                                    if (parsed == null || parsed <= 0L) {
                                        validationError = "Enter a valid positive amount."
                                    } else {
                                        validationError = null
                                        step = 3
                                    }
                                }
                                3 -> {
                                    if (!addingNewPerson && selectedExistingContact != null) {
                                        validationError = null
                                        step = 4
                                    } else if (addingNewPerson) {
                                        val norm = FinoraDomainEngine.normalizePhoneNumber(newPersonPhone)
                                        if (newPersonName.trim().isEmpty()) {
                                            validationError = "Enter the person's name."
                                        } else if (!FinoraDomainEngine.isValidPhoneNumber(norm)) {
                                            validationError = "Enter a valid 7–15 digit phone number."
                                        } else {
                                            validationError = null
                                            step = 4
                                        }
                                    } else {
                                        validationError = "Select a person from the list or tap New Person."
                                    }
                                }
                                4 -> {
                                    validationError = null
                                    step = 5
                                }
                                5 -> {
                                    val chosenDir = direction ?: KhataDirection.GIVEN
                                    val targetExistingId = selectedExistingContact?.id ?: duplicatePhoneParty?.id
                                    submitting = true
                                    validationError = null
                                    onConfirmSave(
                                        targetExistingId,
                                        effectivePersonName,
                                        effectivePersonPhone,
                                        effectiveRelationship,
                                        newPersonSource,
                                        chosenDir,
                                        amountInput,
                                        noteInput.trim().ifBlank { null },
                                        selectedDateMs
                                    ) { savedContactId, err ->
                                        submitting = false
                                        if (err == null) {
                                            feedback.trigger(FinoraFeedbackEvent.KHATA_ENTRY)
                                            onDismiss()
                                            if (!savedContactId.isNullOrBlank()) {
                                                onSavedNavigateToLedger?.invoke(savedContactId)
                                            }
                                        } else {
                                            feedback.trigger(FinoraFeedbackEvent.ERROR)
                                            validationError = err
                                        }
                                    }
                                }
                            }
                        },
                        loading = submitting,
                        size = AurevaButtonSize.LARGE,
                        modifier = Modifier.fillMaxWidth(),
                        testTag = if (step == 5) "khata_guided_confirm_save" else "khata_guided_continue_button"
                    )
                }
            }
        }
    }
}

@Composable
private fun GuidedDirectionCard(
    title: String,
    subtitle: String,
    badgeText: String,
    icon: ImageVector,
    accentColor: Color,
    selected: Boolean,
    testTag: String,
    onClick: () -> Unit
) {
    val extended = LocalAurevaColors.current
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(AurevaRadii.lg),
        color = if (selected) accentColor.copy(alpha = if (extended.isDark) 0.20f else 0.10f) else extended.elevatedSurface,
        border = BorderStroke(
            width = if (selected) 1.5.dp else 1.dp,
            color = if (selected) accentColor else extended.subtleBorder
        ),
        modifier = Modifier
            .fillMaxWidth()
            .testTag(testTag)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(AurevaSpacing.md),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(CircleShape)
                    .background(accentColor.copy(alpha = if (extended.isDark) 0.24f else 0.14f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = accentColor,
                    modifier = Modifier.size(22.dp)
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = extended.textPrimary
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = extended.textSecondary
                )
            }
            StatusPill(
                text = badgeText,
                tone = if (accentColor == extended.positive) StatusPillTone.EMERALD else StatusPillTone.GOLD
            )
        }
    }
}

@Composable
private fun GuidedSummaryRow(label: String, value: String) {
    val extended = LocalAurevaColors.current
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = extended.textSecondary
        )
        Spacer(modifier = Modifier.width(12.dp))
        Text(
            text = value,
            style = MaterialTheme.typography.labelLarge,
            color = extended.textPrimary,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
    }
}
