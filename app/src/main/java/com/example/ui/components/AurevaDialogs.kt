package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import com.example.ui.icons.BusinessCenter
import androidx.compose.material.icons.rounded.CheckCircle
import com.example.ui.icons.Groups
import androidx.compose.material.icons.rounded.Person
import com.example.ui.icons.Shield
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.core.domain.FinoraBusinessEngine
import com.example.core.firebase.WorkspaceDoc
import com.example.core.localization.CountryRegionCatalog
import com.example.core.localization.LocalAppStrings
import com.example.core.model.WorkspaceType
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.input.KeyboardType
import com.example.ui.tokens.AurevaIconSize
import com.example.ui.tokens.AurevaMotion
import com.example.ui.tokens.AurevaRadii
import com.example.ui.tokens.AurevaSpacing
import com.example.ui.tokens.LocalAurevaColors
import com.example.ui.tokens.LocalReducedMotion

@Composable
fun AurevaModalDialog(
    title: String,
    subtitle: String? = null,
    icon: ImageVector? = null,
    onDismiss: () -> Unit,
    primaryActionLabel: String,
    onPrimaryAction: () -> Unit,
    secondaryActionLabel: String? = null,
    onSecondaryAction: (() -> Unit)? = null,
    primaryVariant: AurevaButtonVariant = AurevaButtonVariant.PRIMARY,
    primaryLoading: Boolean = false,
    primaryEnabled: Boolean = true,
    content: @Composable ColumnScope.() -> Unit
) {
    val extended = LocalAurevaColors.current
    val reducedMotion = LocalReducedMotion.current
    var visible by remember { mutableStateOf(reducedMotion) }
    LaunchedEffect(Unit) { visible = true }

    Dialog(
        onDismissRequest = { if (!primaryLoading) onDismiss() },
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false
        )
    ) {
        val dur = AurevaMotion.duration(180, reducedMotion)
        AnimatedVisibility(
            visible = visible,
            enter = fadeIn(tween(dur)) + scaleIn(tween(dur), initialScale = 0.94f),
            exit = fadeOut(tween(dur)) + scaleOut(tween(dur), targetScale = 0.96f)
        ) {
            Surface(
                modifier = Modifier
                    .imePadding()
                    .padding(AurevaSpacing.md)
                    .fillMaxWidth()
                    .widthIn(max = 460.dp),
                shape = RoundedCornerShape(AurevaRadii.xl),
                color = extended.cardSurface,
                border = BorderStroke(1.dp, extended.subtleBorder),
                tonalElevation = 6.dp
            ) {
                Column(modifier = Modifier.padding(AurevaSpacing.lg)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (icon != null) {
                            Surface(
                                color = extended.brandEmeraldContainer,
                                shape = CircleShape
                            ) {
                                Icon(
                                    imageVector = icon,
                                    contentDescription = null,
                                    tint = extended.brandEmerald,
                                    modifier = Modifier
                                        .padding(10.dp)
                                        .size(AurevaIconSize.sm)
                                )
                            }
                            Spacer(modifier = Modifier.width(AurevaSpacing.sm))
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = title,
                                style = MaterialTheme.typography.titleLarge,
                                color = extended.textPrimary
                            )
                            if (!subtitle.isNullOrBlank()) {
                                Text(
                                    text = subtitle,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = extended.textSecondary
                                )
                            }
                        }
                    }
                    Spacer(modifier = Modifier.height(AurevaSpacing.md))
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f, fill = false)
                            .verticalScroll(rememberScrollState()),
                        content = content
                    )
                    Spacer(modifier = Modifier.height(AurevaSpacing.lg))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(AurevaSpacing.sm, Alignment.End)
                    ) {
                        if (secondaryActionLabel != null && onSecondaryAction != null) {
                            AurevaButton(
                                text = secondaryActionLabel,
                                onClick = onSecondaryAction,
                                enabled = !primaryLoading,
                                variant = AurevaButtonVariant.OUTLINE,
                                size = AurevaButtonSize.SMALL,
                                testTag = "modal_secondary_button"
                            )
                        }
                        AurevaButton(
                            text = primaryActionLabel,
                            onClick = onPrimaryAction,
                            enabled = primaryEnabled && !primaryLoading,
                            loading = primaryLoading,
                            variant = primaryVariant,
                            size = AurevaButtonSize.SMALL,
                            testTag = "modal_primary_button"
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun UnsavedChangesConfirmDialog(
    title: String = "Discard Unsaved Entry?",
    message: String = "You have unsaved changes on this form. Leaving now will discard what you typed.",
    onKeepEditing: () -> Unit,
    onDiscard: () -> Unit
) {
    val extended = LocalAurevaColors.current
    AurevaModalDialog(
        title = title,
        subtitle = "Confirm before leaving",
        icon = Icons.Rounded.Warning,
        onDismiss = onKeepEditing,
        primaryActionLabel = "Discard",
        onPrimaryAction = onDiscard,
        primaryVariant = AurevaButtonVariant.DESTRUCTIVE,
        secondaryActionLabel = "Keep Editing",
        onSecondaryAction = onKeepEditing
    ) {
        Text(
            text = message,
            style = MaterialTheme.typography.bodyMedium,
            color = extended.textSecondary
        )
    }
}

@Composable
fun WorkspaceSwitcherDialog(
    activeWorkspace: WorkspaceType,
    onSelectWorkspace: (WorkspaceType) -> Unit,
    onDismiss: () -> Unit,
    cloudWorkspaces: List<WorkspaceDoc> = emptyList(),
    activeWorkspaceDocId: String? = null,
    onSelectWorkspaceDoc: ((WorkspaceDoc) -> Unit)? = null,
    onOpenCreateWorkspace: (() -> Unit)? = null
) {
    val extended = LocalAurevaColors.current
    val strings = LocalAppStrings.current

    AurevaModalDialog(
        title = strings["workspace.selector_title"],
        subtitle = strings["workspace.isolation_note"],
        icon = Icons.Rounded.Shield,
        onDismiss = onDismiss,
        primaryActionLabel = strings["action.confirm"],
        onPrimaryAction = onDismiss,
        secondaryActionLabel = if (onOpenCreateWorkspace != null) "New Workspace" else null,
        onSecondaryAction = if (onOpenCreateWorkspace != null) {
            {
                onDismiss()
                onOpenCreateWorkspace()
            }
        } else null
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(AurevaSpacing.sm)) {
            if (cloudWorkspaces.isNotEmpty() && onSelectWorkspaceDoc != null) {
                Text(
                    text = "YOUR CLOUD WORKSPACES",
                    style = MaterialTheme.typography.labelSmall,
                    color = extended.textMuted
                )
                cloudWorkspaces.forEach { wsDoc ->
                    val wsType = wsDoc.resolvedType()
                    val isSelected = wsDoc.id == activeWorkspaceDocId
                    val icon = when (wsType) {
                        WorkspaceType.PERSONAL -> Icons.Rounded.Person
                        WorkspaceType.FAMILY -> Icons.Rounded.Groups
                        WorkspaceType.BUSINESS -> Icons.Rounded.BusinessCenter
                    }
                    Surface(
                        onClick = {
                            onSelectWorkspaceDoc(wsDoc)
                            onDismiss()
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("workspace_doc_option_${wsDoc.id}"),
                        shape = RoundedCornerShape(AurevaRadii.md),
                        color = if (isSelected) extended.brandEmeraldContainer else extended.elevatedSurface.copy(alpha = 0.55f),
                        border = BorderStroke(
                            width = if (isSelected) 1.5.dp else 1.dp,
                            color = if (isSelected) extended.brandEmerald else extended.subtleBorder
                        )
                    ) {
                        Row(
                            modifier = Modifier.padding(AurevaSpacing.md),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = icon,
                                contentDescription = null,
                                tint = if (isSelected) extended.brandEmerald else extended.textSecondary,
                                modifier = Modifier.size(AurevaIconSize.md)
                            )
                            Spacer(modifier = Modifier.width(AurevaSpacing.sm))
                            Column(modifier = Modifier.weight(1f)) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(AurevaSpacing.xs)
                                ) {
                                    Text(
                                        text = wsDoc.name,
                                        style = MaterialTheme.typography.titleMedium,
                                        color = extended.textPrimary
                                    )
                                    StatusPill(
                                        text = "${wsType.badgeCode} • ${wsDoc.currency}",
                                        tone = if (isSelected) StatusPillTone.EMERALD else StatusPillTone.GOLD
                                    )
                                }
                                Spacer(modifier = Modifier.height(2.dp))
                                Text(
                                    text = "Rev ${wsDoc.revision} • ${wsDoc.memberUids.size} member(s)",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = extended.textSecondary
                                )
                            }
                            if (isSelected) {
                                Spacer(modifier = Modifier.width(AurevaSpacing.xs))
                                Icon(
                                    imageVector = Icons.Rounded.CheckCircle,
                                    contentDescription = "Selected workspace",
                                    tint = extended.brandEmerald
                                )
                            }
                        }
                    }
                }
                HorizontalDivider(
                    color = extended.subtleBorder,
                    modifier = Modifier.padding(vertical = AurevaSpacing.xs)
                )
                Text(
                    text = "WORKSPACE MODES",
                    style = MaterialTheme.typography.labelSmall,
                    color = extended.textMuted
                )
            }

            WorkspaceType.entries.forEach { ws ->
                val isSelected = ws == activeWorkspace && cloudWorkspaces.isEmpty()
                val icon = when (ws) {
                    WorkspaceType.PERSONAL -> Icons.Rounded.Person
                    WorkspaceType.FAMILY -> Icons.Rounded.Groups
                    WorkspaceType.BUSINESS -> Icons.Rounded.BusinessCenter
                }
                Surface(
                    onClick = {
                        onSelectWorkspace(ws)
                        onDismiss()
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("workspace_option_${ws.name.lowercase()}"),
                    shape = RoundedCornerShape(AurevaRadii.md),
                    color = if (isSelected) extended.brandEmeraldContainer else extended.elevatedSurface.copy(alpha = 0.45f),
                    border = BorderStroke(
                        width = if (isSelected) 1.5.dp else 1.dp,
                        color = if (isSelected) extended.brandEmerald else extended.subtleBorder
                    )
                ) {
                    Row(
                        modifier = Modifier.padding(AurevaSpacing.sm),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = icon,
                            contentDescription = null,
                            tint = if (isSelected) extended.brandEmerald else extended.textSecondary,
                            modifier = Modifier.size(AurevaIconSize.sm)
                        )
                        Spacer(modifier = Modifier.width(AurevaSpacing.sm))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = strings.workspaceLabel(ws),
                                style = MaterialTheme.typography.titleSmall,
                                color = extended.textPrimary
                            )
                            Text(
                                text = ws.isolationPolicy,
                                style = MaterialTheme.typography.bodySmall,
                                color = extended.textSecondary
                            )
                        }
                        StatusPill(
                            text = ws.badgeCode,
                            tone = if (isSelected) StatusPillTone.EMERALD else StatusPillTone.NEUTRAL
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun CreateWorkspaceDialog(
    onDismiss: () -> Unit,
    onCreate: (name: String, type: WorkspaceType, currency: String, onComplete: (String?) -> Unit) -> Unit,
    initialType: WorkspaceType = WorkspaceType.FAMILY,
    onCreateRich: ((
        name: String,
        type: WorkspaceType,
        currency: String,
        businessType: String?,
        countryCode: String?,
        timeZoneId: String?,
        dateFormatPattern: String?,
        businessAddress: String?,
        taxRegistrationNumber: String?,
        taxSystemLabel: String?,
        defaultTaxPercent: Double?,
        onComplete: (String?) -> Unit
    ) -> Unit)? = null
) {
    val extended = LocalAurevaColors.current
    var name by remember { mutableStateOf("") }
    var selectedType by remember(initialType) { mutableStateOf(initialType) }
    var currency by remember { mutableStateOf("INR") }
    var businessType by remember { mutableStateOf("Retail") }
    var selectedCountryIso by remember { mutableStateOf("IN") }
    var timeZoneId by remember { mutableStateOf(CountryRegionCatalog.INDIA.defaultTimeZoneId) }
    var dateFormatPattern by remember { mutableStateOf(CountryRegionCatalog.INDIA.dateFormatPattern.pattern) }
    var taxSystemLabel by remember { mutableStateOf("GST") }
    var taxRegNumber by remember { mutableStateOf("") }
    var defaultTaxPercentInput by remember { mutableStateOf("") }
    var businessAddress by remember { mutableStateOf("") }
    var errorText by remember { mutableStateOf<String?>(null) }
    var submitting by remember { mutableStateOf(false) }

    AurevaModalDialog(
        title = "Create Cloud Workspace",
        subtitle = "Atomically provisions workspace + OWNER membership in Firestore",
        icon = Icons.Rounded.Add,
        onDismiss = onDismiss,
        primaryActionLabel = "Create Workspace",
        primaryLoading = submitting,
        onPrimaryAction = {
            if (submitting) return@AurevaModalDialog
            val cleanCurrency = currency.trim().uppercase()
            if (cleanCurrency.length != 3) {
                errorText = "Enter a valid 3-letter ISO currency code (e.g., INR, USD)."
                return@AurevaModalDialog
            }
            val parsedTax = defaultTaxPercentInput.trim().takeIf { it.isNotEmpty() }?.let { raw ->
                raw.toDoubleOrNull()?.takeIf { it in 0.0..100.0 } ?: run {
                    errorText = "Tax rate must be between 0 and 100%."
                    return@AurevaModalDialog
                }
            }
            submitting = true
            if (onCreateRich != null) {
                val isBiz = selectedType == WorkspaceType.BUSINESS
                onCreateRich(
                    name,
                    selectedType,
                    cleanCurrency,
                    if (isBiz) businessType else null,
                    if (isBiz) selectedCountryIso else null,
                    if (isBiz) timeZoneId else null,
                    if (isBiz) dateFormatPattern else null,
                    if (isBiz) businessAddress.trim().ifBlank { null } else null,
                    if (isBiz) taxRegNumber.trim().ifBlank { null } else null,
                    if (isBiz) taxSystemLabel.trim().ifBlank { null } else null,
                    if (isBiz) parsedTax else null
                ) { err ->
                    submitting = false
                    if (err == null) onDismiss() else errorText = err
                }
            } else {
                onCreate(name, selectedType, cleanCurrency) { err ->
                    submitting = false
                    if (err == null) onDismiss() else errorText = err
                }
            }
        },
        secondaryActionLabel = "Cancel",
        onSecondaryAction = onDismiss
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(AurevaSpacing.sm)) {
            AurevaTextField(
                value = name,
                onValueChange = { name = it; errorText = null },
                label = "Workspace Name *",
                placeholder = if (selectedType == WorkspaceType.BUSINESS) "e.g., Studio Ops or FreshMart" else "e.g., Family Household",
                errorText = errorText,
                testTag = "create_workspace_name_input"
            )
            Text(
                text = "Workspace Type",
                style = MaterialTheme.typography.labelMedium,
                color = extended.textSecondary
            )
            AurevaFilterChips(
                options = listOf("Personal", "Family", "Business"),
                selectedOption = when (selectedType) {
                    WorkspaceType.PERSONAL -> "Personal"
                    WorkspaceType.FAMILY -> "Family"
                    WorkspaceType.BUSINESS -> "Business"
                },
                onSelect = { label ->
                    selectedType = when (label) {
                        "Personal" -> WorkspaceType.PERSONAL
                        "Business" -> WorkspaceType.BUSINESS
                        else -> WorkspaceType.FAMILY
                    }
                }
            )
            AurevaTextField(
                value = currency,
                onValueChange = { currency = it.uppercase().take(3); errorText = null },
                label = "Base Currency (3-letter ISO) *",
                placeholder = "INR",
                testTag = "create_workspace_currency_input"
            )
            if (selectedType == WorkspaceType.BUSINESS && onCreateRich != null) {
                Text(
                    text = "Country Preset",
                    style = MaterialTheme.typography.labelMedium,
                    color = extended.textSecondary
                )
                AurevaFilterChips(
                    options = listOf("IN", "US", "GB", "AE", "FR", "SA", "KW", "JP"),
                    selectedOption = selectedCountryIso,
                    onSelect = { iso ->
                        val cfg = CountryRegionCatalog.findByIso(iso)
                        selectedCountryIso = cfg.isoCode
                        currency = cfg.defaultCurrency
                        timeZoneId = cfg.defaultTimeZoneId
                        dateFormatPattern = cfg.dateFormatPattern.pattern
                        taxSystemLabel = FinoraBusinessEngine.defaultTaxSystemForCountry(cfg.isoCode)
                    }
                )
                Text(
                    text = "Business Type",
                    style = MaterialTheme.typography.labelMedium,
                    color = extended.textSecondary
                )
                AurevaFilterChips(
                    options = listOf("Retail", "Services", "Freelance", "Wholesale", "Agency", "Other"),
                    selectedOption = businessType,
                    onSelect = { businessType = it }
                )
                Row(horizontalArrangement = Arrangement.spacedBy(AurevaSpacing.xs)) {
                    AurevaTextField(
                        value = taxSystemLabel,
                        onValueChange = { taxSystemLabel = it.take(30) },
                        label = "Tax System",
                        placeholder = "GST / VAT",
                        modifier = Modifier.weight(1f)
                    )
                    AurevaTextField(
                        value = defaultTaxPercentInput,
                        onValueChange = { defaultTaxPercentInput = it; errorText = null },
                        label = "Default Tax %",
                        placeholder = "e.g., 18",
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier.weight(1f)
                    )
                }
                AurevaTextField(
                    value = taxRegNumber,
                    onValueChange = { taxRegNumber = it.uppercase().take(40) },
                    label = "Tax Reg / GSTIN / VAT No. (Optional)",
                    placeholder = "e.g., 27AAACR5055K1Z1"
                )
                AurevaTextField(
                    value = businessAddress,
                    onValueChange = { businessAddress = it.take(240) },
                    label = "Business Address (Optional)",
                    placeholder = "City, street or registered office"
                )
            }
        }
    }
}

@Composable
fun BusinessWorkspaceProfileDialog(
    workspace: WorkspaceDoc,
    onDismiss: () -> Unit,
    onSave: (
        workspace: WorkspaceDoc,
        name: String,
        currency: String,
        businessType: String?,
        countryCode: String?,
        timeZoneId: String?,
        dateFormatPattern: String?,
        businessAddress: String?,
        taxRegistrationNumber: String?,
        taxSystemLabel: String?,
        defaultTaxPercent: Double?,
        onComplete: (String?) -> Unit
    ) -> Unit
) {
    val extended = LocalAurevaColors.current
    var name by remember(workspace.id) { mutableStateOf(workspace.name) }
    var currency by remember(workspace.id) { mutableStateOf(workspace.currency) }
    var businessType by remember(workspace.id) { mutableStateOf(workspace.businessType ?: "Retail") }
    var countryIso by remember(workspace.id) { mutableStateOf(workspace.countryCode ?: "IN") }
    var timeZoneId by remember(workspace.id) { mutableStateOf(workspace.timeZoneId ?: CountryRegionCatalog.findByIso(countryIso).defaultTimeZoneId) }
    var dateFormatPattern by remember(workspace.id) { mutableStateOf(workspace.dateFormatPattern ?: CountryRegionCatalog.findByIso(countryIso).dateFormatPattern.pattern) }
    var taxSystemLabel by remember(workspace.id) { mutableStateOf(workspace.taxSystemLabel ?: FinoraBusinessEngine.defaultTaxSystemForCountry(countryIso)) }
    var taxRegNumber by remember(workspace.id) { mutableStateOf(workspace.taxRegistrationNumber.orEmpty()) }
    var defaultTaxPercentInput by remember(workspace.id) { mutableStateOf(workspace.defaultTaxPercent?.let { if (it % 1.0 == 0.0) it.toInt().toString() else it.toString() }.orEmpty()) }
    var businessAddress by remember(workspace.id) { mutableStateOf(workspace.businessAddress.orEmpty()) }
    var errorText by remember { mutableStateOf<String?>(null) }
    var submitting by remember { mutableStateOf(false) }

    AurevaModalDialog(
        title = "Edit Business Profile",
        subtitle = "Owner-only workspace settings in Cloud Firestore",
        icon = Icons.Rounded.BusinessCenter,
        onDismiss = onDismiss,
        primaryActionLabel = "Save Profile",
        primaryLoading = submitting,
        onPrimaryAction = {
            if (submitting) return@AurevaModalDialog
            val cleanCurrency = currency.trim().uppercase()
            if (cleanCurrency.length != 3) {
                errorText = "Enter a valid 3-letter ISO currency code."
                return@AurevaModalDialog
            }
            val parsedTax = defaultTaxPercentInput.trim().takeIf { it.isNotEmpty() }?.let { raw ->
                raw.toDoubleOrNull()?.takeIf { it in 0.0..100.0 } ?: run {
                    errorText = "Tax rate must be between 0 and 100%."
                    return@AurevaModalDialog
                }
            }
            submitting = true
            onSave(
                workspace,
                name,
                cleanCurrency,
                businessType,
                countryIso,
                timeZoneId,
                dateFormatPattern,
                businessAddress.trim().ifBlank { null },
                taxRegNumber.trim().ifBlank { null },
                taxSystemLabel.trim().ifBlank { null },
                parsedTax
            ) { err ->
                submitting = false
                if (err == null) onDismiss() else errorText = err
            }
        },
        secondaryActionLabel = "Cancel",
        onSecondaryAction = onDismiss
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(AurevaSpacing.sm)) {
            AurevaTextField(
                value = name,
                onValueChange = { name = it; errorText = null },
                label = "Business Name *",
                errorText = errorText,
                testTag = "edit_business_name_input"
            )
            AurevaTextField(
                value = currency,
                onValueChange = { currency = it.uppercase().take(3); errorText = null },
                label = "Primary Currency (ISO) *"
            )
            Text("Country Preset", style = MaterialTheme.typography.labelMedium, color = extended.textSecondary)
            AurevaFilterChips(
                options = listOf("IN", "US", "GB", "AE", "FR", "SA", "KW", "JP"),
                selectedOption = countryIso,
                onSelect = { iso ->
                    val cfg = CountryRegionCatalog.findByIso(iso)
                    countryIso = cfg.isoCode
                    timeZoneId = cfg.defaultTimeZoneId
                    dateFormatPattern = cfg.dateFormatPattern.pattern
                    if (taxSystemLabel.isBlank()) taxSystemLabel = FinoraBusinessEngine.defaultTaxSystemForCountry(cfg.isoCode)
                }
            )
            Text("Business Type", style = MaterialTheme.typography.labelMedium, color = extended.textSecondary)
            AurevaFilterChips(
                options = listOf("Retail", "Services", "Freelance", "Wholesale", "Agency", "Other"),
                selectedOption = businessType,
                onSelect = { businessType = it }
            )
            Row(horizontalArrangement = Arrangement.spacedBy(AurevaSpacing.xs)) {
                AurevaTextField(
                    value = taxSystemLabel,
                    onValueChange = { taxSystemLabel = it.take(30) },
                    label = "Tax System",
                    modifier = Modifier.weight(1f)
                )
                AurevaTextField(
                    value = defaultTaxPercentInput,
                    onValueChange = { defaultTaxPercentInput = it; errorText = null },
                    label = "Default Tax %",
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.weight(1f)
                )
            }
            AurevaTextField(
                value = taxRegNumber,
                onValueChange = { taxRegNumber = it.uppercase().take(40) },
                label = "Tax Reg / GSTIN / VAT No."
            )
            AurevaTextField(
                value = businessAddress,
                onValueChange = { businessAddress = it.take(240) },
                label = "Business Address"
            )
        }
    }
}

