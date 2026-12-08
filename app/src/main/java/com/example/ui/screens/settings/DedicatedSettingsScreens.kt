package com.example.ui.screens.settings

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import com.example.ui.icons.HelpOutline
import com.example.ui.icons.Logout
import androidx.compose.material.icons.rounded.AccountCircle
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CheckCircle
import com.example.ui.icons.ContactPhone
import com.example.ui.icons.CurrencyExchange
import com.example.ui.icons.DeleteForever
import com.example.ui.icons.Devices
import com.example.ui.icons.Download
import androidx.compose.material.icons.rounded.Email
import com.example.ui.icons.GraphicEq
import androidx.compose.material.icons.rounded.Info
import com.example.ui.icons.Language
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Notifications
import com.example.ui.icons.Palette
import com.example.ui.icons.CloudSync
import com.example.ui.icons.Fingerprint
import com.example.ui.icons.PictureAsPdf
import com.example.ui.icons.Public
import com.example.ui.icons.Shield
import com.example.ui.icons.Vibration
import com.example.ui.icons.Visibility
import com.example.ui.icons.VisibilityOff
import com.example.ui.icons.VolumeUp
import com.example.ui.icons.Workspaces
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.core.ads.FinoraAdManager
import com.example.core.firebase.EmailAuthResult
import com.example.core.firebase.FinoraEmailAuthService
import kotlinx.coroutines.launch
import kotlin.math.roundToInt
import com.example.core.backend.FinoraFunctionNames
import com.example.core.config.BrandConfig
import com.example.core.contacts.DeviceContactParser
import com.example.core.contacts.DeviceContactsRepository
import com.example.core.domain.FinoraDomainEngine
import com.example.core.export.FinoraDataExporter
import com.example.core.export.WorkspaceExportSnapshot
import com.example.core.feedback.FinoraFeedbackEvent
import com.example.core.feedback.LocalFinoraFeedback
import com.example.core.feedback.SoundPlaybackOutcome
import com.example.core.firebase.DeviceSessionDoc
import com.example.core.firebase.UserProfileDoc
import com.example.core.firebase.WorkspaceDoc
import com.example.core.firebase.WorkspaceMembershipDoc
import com.example.core.localization.AppLanguage
import com.example.core.localization.CountryRegionCatalog
import com.example.core.localization.CountryRegionConfig
import com.example.core.localization.CurrencySymbolPlacement
import com.example.core.localization.DateFormatPattern
import com.example.core.localization.DigitGroupingStyle
import com.example.core.model.FinoraRoutes
import com.example.core.money.MoneyAmount
import com.example.core.money.RegionalFormattingConfig
import com.example.core.preferences.FinoraThemeFamily
import com.example.core.preferences.ThemeMode
import com.example.core.preferences.UserUiPreferences
import com.example.core.sync.SyncMutationRecord
import com.example.ui.components.AurevaButton
import com.example.ui.components.AurevaButtonSize
import com.example.ui.components.AurevaButtonVariant
import com.example.ui.components.AurevaFilterChips
import com.example.ui.components.AurevaSearchField
import com.example.ui.components.AurevaTextField
import com.example.ui.components.EditorialDestructiveConfirmDialog
import com.example.ui.components.EditorialEmptyState
import com.example.ui.components.EditorialLedgerSection
import com.example.ui.components.EditorialListRow
import com.example.ui.components.EditorialPageHeader
import com.example.ui.components.EditorialSectionHeader
import com.example.ui.components.FinoraWordmarkLockup
import com.example.ui.components.NoticeBanner
import com.example.ui.components.StatusPill
import com.example.ui.components.StatusPillTone
import com.example.ui.tokens.AurevaPalette
import com.example.ui.tokens.AurevaRadii
import com.example.ui.tokens.AurevaSpacing
import com.example.ui.tokens.FinoraThemeCatalog
import com.example.ui.tokens.LocalAurevaColors

@Composable
fun SettingsHubScreen(
    preferences: UserUiPreferences,
    userProfile: UserProfileDoc?,
    signedInEmail: String?,
    onNavigate: (String) -> Unit,
    onSignOut: () -> Unit,
    onBack: () -> Unit
) {
    val extended = LocalAurevaColors.current
    var showSignOutConfirm by remember { mutableStateOf(false) }

    if (showSignOutConfirm) {
        EditorialDestructiveConfirmDialog(
            title = "Sign Out of FINORA?",
            message = "Your financial records stay safely backed up to your account. Local session data on this device will be cleared immediately.",
            confirmLabel = "Sign Out",
            onConfirm = {
                showSignOutConfirm = false
                onSignOut()
            },
            onDismiss = { showSignOutConfirm = false }
        )
    }

    val themeModeLabel = when (preferences.themeMode) {
        ThemeMode.LIGHT -> "Light"
        ThemeMode.DARK -> "Dark"
        ThemeMode.SYSTEM -> "System"
    }

    val feedbackSummary = buildString {
        append(if (preferences.soundEffectsEnabled) "Sound On" else "Sound Off")
        append(" • ")
        append(if (preferences.hapticFeedbackEnabled) "Haptics On" else "Haptics Off")
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .testTag("settings_hub_screen"),
        contentPadding = PaddingValues(AurevaSpacing.md),
        verticalArrangement = Arrangement.spacedBy(AurevaSpacing.md)
    ) {
        item {
            EditorialPageHeader(
                eyebrow = "PREFERENCES",
                title = "Settings",
                subtitle = userProfile?.displayName?.ifBlank { signedInEmail } ?: signedInEmail ?: "Manage your FINORA experience",
                onBack = onBack
            )
        }

        item {
            EditorialSectionHeader(eyebrow = "ACCOUNT", title = "Profile & Security")
            EditorialLedgerSection {
                EditorialListRow("Profile", userProfile?.displayName?.ifBlank { null } ?: "Manage your display name & details", leadingIcon = Icons.Rounded.AccountCircle, leadingTint = extended.brandEmerald, showChevron = true, testTag = "settings_nav_profile", onClick = { onNavigate(FinoraRoutes.SETTINGS_PROFILE) })
                EditorialListRow("Privacy & Security Center", "Live protection dashboard, permissions & data transparency", leadingIcon = Icons.Rounded.Shield, leadingTint = extended.brandEmerald, showChevron = true, testTag = "settings_nav_privacy_center", onClick = { onNavigate(FinoraRoutes.SETTINGS_PRIVACY_CENTER) })
                EditorialListRow("App Lock & Biometrics", "Fingerprint/Face unlock, Keystore PIN & auto-lock", leadingIcon = Icons.Rounded.Fingerprint, leadingTint = AurevaPalette.AccentBlue, showChevron = true, testTag = "settings_nav_app_lock", onClick = { onNavigate(FinoraRoutes.SETTINGS_APP_LOCK) })
                EditorialListRow("Account Security", "Sign-in protection & email/password linking", leadingIcon = Icons.Rounded.Lock, leadingTint = AurevaPalette.AccentBlue, showChevron = true, testTag = "settings_nav_security", onClick = { onNavigate(FinoraRoutes.SETTINGS_SECURITY) })
                EditorialListRow("Active Devices", "Trusted installations & remote session revocation", leadingIcon = Icons.Rounded.Devices, leadingTint = AurevaPalette.AccentTeal, showChevron = true, testTag = "settings_nav_devices", onClick = { onNavigate(FinoraRoutes.SETTINGS_DEVICES) })
                EditorialListRow("Sync & Data Status", "Offline queue, cloud connection & workspace sync", leadingIcon = Icons.Rounded.CloudSync, leadingTint = AurevaPalette.AccentPurple, showChevron = true, showBottomDivider = false, testTag = "settings_nav_sync_status", onClick = { onNavigate(FinoraRoutes.SETTINGS_SYNC_STATUS) })
            }
        }

        item {
            EditorialSectionHeader(eyebrow = "PERSONALIZE", title = "Appearance, Sound & Locale")
            EditorialLedgerSection {
                EditorialListRow(
                    title = "Appearance",
                    subtitle = "${preferences.themeFamily.displayName} • $themeModeLabel",
                    leadingIcon = Icons.Rounded.Palette,
                    leadingTint = AurevaPalette.AccentPurple,
                    showChevron = true,
                    testTag = "settings_nav_appearance",
                    onClick = { onNavigate(FinoraRoutes.SETTINGS_APPEARANCE) }
                )
                EditorialListRow(
                    title = "Sound & Haptics",
                    subtitle = feedbackSummary,
                    leadingIcon = Icons.AutoMirrored.Rounded.VolumeUp,
                    leadingTint = AurevaPalette.AccentOrange,
                    showChevron = true,
                    testTag = "settings_nav_sound_haptics",
                    onClick = { onNavigate(FinoraRoutes.SETTINGS_SOUND_HAPTICS) }
                )
                val currentCountry = CountryRegionCatalog.findByIso(preferences.countryCode)
                EditorialListRow("Language", preferences.language.nativeLabel, leadingIcon = Icons.Rounded.Language, leadingTint = AurevaPalette.AccentBlue, showChevron = true, testTag = "settings_nav_language", onClick = { onNavigate(FinoraRoutes.SETTINGS_LANGUAGE) })
                EditorialListRow("Currency", "Primary currency: ${preferences.primaryCurrency}", leadingIcon = Icons.Rounded.CurrencyExchange, leadingTint = extended.positive, showChevron = true, testTag = "settings_nav_currency", onClick = { onNavigate(FinoraRoutes.SETTINGS_CURRENCY) })
                EditorialListRow(
                    title = "Country & Regional Format",
                    subtitle = "${currentCountry.flagEmoji} ${currentCountry.countryName} • ${DateFormatPattern.fromCodeOrPattern(preferences.dateFormatPattern).label}",
                    leadingIcon = Icons.Rounded.Public,
                    leadingTint = AurevaPalette.AccentTeal,
                    showChevron = true,
                    testTag = "settings_nav_regional",
                    onClick = { onNavigate(FinoraRoutes.SETTINGS_REGIONAL) }
                )
                EditorialListRow("Notifications", "Reminders, quiet hours & lock-screen privacy", leadingIcon = Icons.Rounded.Notifications, leadingTint = AurevaPalette.AccentRose, showChevron = true, showBottomDivider = false, testTag = "settings_nav_notifications", onClick = { onNavigate(FinoraRoutes.SETTINGS_NOTIFICATIONS) })
            }
        }

        item {
            EditorialSectionHeader(eyebrow = "DATA & PRIVACY", title = "Workspaces, Reports & Export")
            EditorialLedgerSection {
                EditorialListRow("Privacy Controls", "Hide balances, lock-screen redaction & ad consent", leadingIcon = Icons.Rounded.Shield, leadingTint = extended.brandEmerald, showChevron = true, onClick = { onNavigate(FinoraRoutes.SETTINGS_PRIVACY) })
                EditorialListRow("Contacts", "Device contacts access for Khata autofill", leadingIcon = Icons.Rounded.ContactPhone, leadingTint = AurevaPalette.AccentTeal, showChevron = true, testTag = "settings_nav_contacts", onClick = { onNavigate(FinoraRoutes.SETTINGS_CONTACTS) })
                EditorialListRow("Workspaces", "Create, switch & rename your workspaces", leadingIcon = Icons.Rounded.Workspaces, leadingTint = AurevaPalette.AccentOrange, showChevron = true, onClick = { onNavigate(FinoraRoutes.SETTINGS_WORKSPACES) })
                EditorialListRow("PDF Financial Reports", "Personal, Family, Business & Khata vector statements", leadingIcon = Icons.Rounded.PictureAsPdf, leadingTint = extended.brandEmerald, showChevron = true, testTag = "settings_nav_pdf_reports", onClick = { onNavigate(FinoraRoutes.SETTINGS_PDF_REPORTS) })
                EditorialListRow("Export My Data", "Download or share records in JSON, CSV, or PDF", leadingIcon = Icons.Rounded.Download, leadingTint = AurevaPalette.AccentBlue, showChevron = true, testTag = "settings_nav_export", onClick = { onNavigate(FinoraRoutes.SETTINGS_EXPORT) })
                EditorialListRow("Account Deletion", "Permanently delete your account & records", leadingIcon = Icons.Rounded.DeleteForever, leadingTint = extended.destructive, showChevron = true, showBottomDivider = false, testTag = "settings_nav_delete_account", onClick = { onNavigate(FinoraRoutes.SETTINGS_DELETE_ACCOUNT) })
            }
        }

        item {
            EditorialSectionHeader(eyebrow = "SUPPORT", title = "Help & About")
            EditorialLedgerSection {
                EditorialListRow("Help & Support", "Quick answers about accounts, Khata & themes", leadingIcon = Icons.AutoMirrored.Rounded.HelpOutline, leadingTint = AurevaPalette.AccentBlue, showChevron = true, onClick = { onNavigate(FinoraRoutes.SETTINGS_HELP) })
                EditorialListRow("About FINORA", "${BrandConfig.APP_NAME} ${BrandConfig.APP_VERSION_LABEL}", leadingIcon = Icons.Rounded.Info, leadingTint = extended.brandEmerald, showChevron = true, showBottomDivider = false, onClick = { onNavigate(FinoraRoutes.SETTINGS_ABOUT) })
            }
        }

        item {
            AurevaButton(
                text = "Sign Out",
                onClick = { showSignOutConfirm = true },
                variant = AurevaButtonVariant.DESTRUCTIVE,
                size = AurevaButtonSize.MEDIUM,
                leadingIcon = Icons.AutoMirrored.Rounded.Logout,
                modifier = Modifier.fillMaxWidth(),
                testTag = "settings_sign_out_button"
            )
        }
    }
}

@Composable
fun SettingsDetailPage(
    route: String,
    preferences: UserUiPreferences,
    userProfile: UserProfileDoc?,
    signedInEmail: String?,
    currentUserId: String,
    workspaces: List<WorkspaceDoc>,
    memberships: List<WorkspaceMembershipDoc>,
    devices: List<DeviceSessionDoc>,
    syncMutations: List<SyncMutationRecord>,
    activeWorkspace: WorkspaceDoc?,
    onUpdateDisplayName: (String, (String?) -> Unit) -> Unit,
    onSetThemeMode: (ThemeMode) -> Unit,
    onSetReducedMotion: (Boolean) -> Unit,
    onSetLanguage: (AppLanguage) -> Unit,
    onSetCurrency: (String) -> Unit,
    onSetHideLockAmounts: (Boolean) -> Unit,
    onOpenCreateWorkspace: () -> Unit,
    onSelectWorkspace: (WorkspaceDoc) -> Unit,
    onRenameActiveWorkspace: (String, (String?) -> Unit) -> Unit,
    onOpenKhataPeople: () -> Unit,
    onSignOut: () -> Unit,
    onBack: () -> Unit,
    exportSnapshot: WorkspaceExportSnapshot? = null,
    onRequestAccountDeletion: ((String, (String, Boolean) -> Unit) -> Unit)? = null,
    onSetThemeFamily: (FinoraThemeFamily) -> Unit = {},
    onSetSoundEffectsEnabled: (Boolean) -> Unit = {},
    onSetSoundVolume: (Float) -> Unit = {},
    onSetHapticFeedbackEnabled: (Boolean) -> Unit = {},
    deviceSessionAccessState: com.example.core.backend.DeviceSessionAccessState =
        com.example.core.backend.DeviceSessionAccessState.Unregistered,
    onRevokeDeviceSession: ((targetDeviceId: String?, revokeAll: Boolean, onResult: (String, Boolean) -> Unit) -> Unit)? = null,
    onSelectCountryRegion: (CountryRegionConfig) -> Unit = {},
    onSetRegionalFormatting: (
        countryCode: String?,
        dateFormatPattern: String?,
        timeZoneId: String?,
        firstDayOfWeek: Int?,
        digitGrouping: DigitGroupingStyle?,
        currencyPlacement: CurrencySymbolPlacement?,
        decimalPrecision: Int?
    ) -> Unit = { _, _, _, _, _, _, _ -> }
) {
    val extended = LocalAurevaColors.current
    val strings = com.example.core.localization.LocalAppStrings.current
    val feedback = LocalFinoraFeedback.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val adConsentState by FinoraAdManager.state.collectAsStateWithLifecycle()
    var generatedLabel by remember(route) { mutableStateOf<String?>(null) }
    var generatedPreview by remember(route) { mutableStateOf<String?>(null) }
    var confirmPhrase by remember(route) { mutableStateOf("") }
    var deletionFeedback by remember(route) { mutableStateOf<String?>(null) }
    var deletionIsError by remember(route) { mutableStateOf(false) }
    var deletionSubmitting by remember(route) { mutableStateOf(false) }
    var showDeleteScreenSignOutConfirm by remember(route) { mutableStateOf(false) }
    var soundTestStatus by remember(route) { mutableStateOf<String?>(null) }
    var soundTestIsWarning by remember(route) { mutableStateOf(false) }

    val contactsRepo = remember(context) { DeviceContactsRepository(context) }
    var hasContactsPermission by remember(route) { mutableStateOf(contactsRepo.hasReadContactsPermission()) }
    val contactsPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasContactsPermission = granted
        if (!granted) {
            contactsRepo.clearCacheOnRevocation()
        }
    }

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner, contactsRepo) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                val granted = contactsRepo.hasReadContactsPermission()
                hasContactsPermission = granted
                if (!granted) {
                    contactsRepo.clearCacheOnRevocation()
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    if (showDeleteScreenSignOutConfirm) {
        EditorialDestructiveConfirmDialog(
            title = "Sign Out of FINORA?",
            message = "You will need to sign in again with Google or Email/Password to access your cloud workspaces on this device.",
            confirmLabel = "Sign Out",
            onConfirm = {
                showDeleteScreenSignOutConfirm = false
                onSignOut()
            },
            onDismiss = { showDeleteScreenSignOutConfirm = false }
        )
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .testTag("settings_detail_${route.substringAfterLast('/')}"),
        contentPadding = PaddingValues(AurevaSpacing.md),
        verticalArrangement = Arrangement.spacedBy(AurevaSpacing.md)
    ) {
        when (route) {
            FinoraRoutes.SETTINGS_PROFILE -> {
                item { EditorialPageHeader(title = "Profile", subtitle = "Manage your personal details", eyebrow = "SETTINGS", onBack = onBack) }
                item {
                    var name by remember(userProfile?.displayName) { mutableStateOf(userProfile?.displayName.orEmpty()) }
                    var err by remember { mutableStateOf<String?>(null) }
                    EditorialLedgerSection {
                        Column(
                            modifier = Modifier.padding(AurevaSpacing.md),
                            verticalArrangement = Arrangement.spacedBy(AurevaSpacing.sm)
                        ) {
                            AurevaTextField(
                                value = name,
                                onValueChange = { name = it; err = null },
                                label = "Display Name",
                                errorText = err,
                                testTag = "settings_profile_name_input"
                            )
                            AurevaButton(
                                text = "Save Display Name",
                                onClick = {
                                    onUpdateDisplayName(name) { res ->
                                        err = res
                                        if (res == null) feedback.trigger(FinoraFeedbackEvent.SAVE_SUCCESS)
                                    }
                                },
                                size = AurevaButtonSize.SMALL,
                                testTag = "settings_profile_save_button"
                            )
                        }
                    }
                }
                item {
                    EditorialLedgerSection {
                        EditorialListRow("Email", trailingPrimary = signedInEmail ?: "Not available")
                        EditorialListRow("Country / Region", trailingPrimary = userProfile?.countryRegion ?: "Not set")
                        EditorialListRow("Account Status", trailingPrimary = userProfile?.accountStatus ?: "Active", showBottomDivider = false)
                    }
                }
            }

            FinoraRoutes.SETTINGS_SECURITY -> {
                item { EditorialPageHeader(title = "Account Security", subtitle = "Sign-in methods, account linking & record protection", eyebrow = "SETTINGS", onBack = onBack) }
                item {
                    EditorialLedgerSection {
                        EditorialListRow("Primary Sign-In", signedInEmail ?: "Authenticated Firebase Account")
                        EditorialListRow("Private Workspace Isolation", "Only you and invited members can view your shared workspaces")
                        EditorialListRow("Encrypted Cloud Sync", "Your accounts, transactions, and Khata entries stay securely backed up", showBottomDivider = false)
                    }
                }
                item {
                    val verifiedEmail = signedInEmail.orEmpty()
                    var linkPassword by remember { mutableStateOf("") }
                    var linkConfirm by remember { mutableStateOf("") }
                    var showPwd by remember { mutableStateOf(false) }
                    var linking by remember { mutableStateOf(false) }
                    var linkStatus by remember { mutableStateOf<String?>(null) }
                    var linkIsError by remember { mutableStateOf(false) }

                    EditorialSectionHeader(eyebrow = "SIGN-IN METHODS", title = "Link Email & Password")
                    EditorialLedgerSection {
                        Column(
                            modifier = Modifier.padding(AurevaSpacing.md),
                            verticalArrangement = Arrangement.spacedBy(AurevaSpacing.sm)
                        ) {
                            Text(
                                text = "Add an Email & Password credential to your existing account so you can sign in with either Google or Email without creating duplicate accounts.",
                                style = MaterialTheme.typography.bodySmall,
                                color = extended.textSecondary
                            )
                            if (!linkStatus.isNullOrBlank()) {
                                NoticeBanner(
                                    title = if (linkIsError) "Could Not Link Credential" else "Email & Password Linked",
                                    message = linkStatus.orEmpty(),
                                    icon = if (linkIsError) Icons.Rounded.Info else Icons.Rounded.CheckCircle,
                                    tone = if (linkIsError) StatusPillTone.DESTRUCTIVE else StatusPillTone.EMERALD
                                )
                            }
                            AurevaTextField(
                                value = verifiedEmail,
                                onValueChange = {},
                                label = "Account Email",
                                helperText = "Links password sign-in to your currently signed-in account email.",
                                leadingIcon = Icons.Rounded.Email,
                                readOnly = true,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                                testTag = "settings_link_email_input"
                            )
                            AurevaTextField(
                                value = linkPassword,
                                onValueChange = { linkPassword = it; linkStatus = null },
                                label = "New Password (8+ chars)",
                                leadingIcon = Icons.Rounded.Lock,
                                visualTransformation = if (showPwd) VisualTransformation.None else PasswordVisualTransformation(),
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                                trailingContent = {
                                    IconButton(onClick = { showPwd = !showPwd }) {
                                        Icon(
                                            imageVector = if (showPwd) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                            contentDescription = if (showPwd) "Hide password" else "Show password",
                                            tint = extended.textSecondary
                                        )
                                    }
                                },
                                testTag = "settings_link_password_input"
                            )
                            AurevaTextField(
                                value = linkConfirm,
                                onValueChange = { linkConfirm = it; linkStatus = null },
                                label = "Confirm Password",
                                leadingIcon = Icons.Rounded.Lock,
                                visualTransformation = if (showPwd) VisualTransformation.None else PasswordVisualTransformation(),
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                                testTag = "settings_link_confirm_input"
                            )
                            AurevaButton(
                                text = "Link Email & Password",
                                onClick = {
                                    linking = true
                                    linkStatus = null
                                    scope.launch {
                                        val res = FinoraEmailAuthService.linkEmailPasswordToCurrentUser(
                                            password = linkPassword,
                                            confirmPassword = linkConfirm
                                        )
                                        linking = false
                                        when (res) {
                                            EmailAuthResult.Success -> {
                                                linkPassword = ""
                                                linkConfirm = ""
                                                linkIsError = false
                                                linkStatus = "Email & Password sign-in is now linked to your account."
                                                feedback.trigger(FinoraFeedbackEvent.SAVE_SUCCESS)
                                            }
                                            is EmailAuthResult.Error -> {
                                                linkIsError = true
                                                linkStatus = res.message
                                                feedback.trigger(FinoraFeedbackEvent.ERROR)
                                            }
                                        }
                                    }
                                },
                                loading = linking,
                                size = AurevaButtonSize.SMALL,
                                testTag = "settings_link_email_submit_button"
                            )
                        }
                    }
                }
            }

            FinoraRoutes.SETTINGS_DEVICES -> {
                item { EditorialPageHeader(title = "Devices & Sessions", subtitle = "Up to 3 active devices per account", eyebrow = "SETTINGS", onBack = onBack) }
                item {
                    val (statusTitle, statusMsg, statusTone) = when (deviceSessionAccessState) {
                        is com.example.core.backend.DeviceSessionAccessState.Active -> Triple(
                            "Verified Active Session (${deviceSessionAccessState.activeDeviceCount}/${deviceSessionAccessState.maxActiveDevices})",
                            "This installation is registered with FINORA's server-controlled device registry.",
                            StatusPillTone.EMERALD
                        )
                        is com.example.core.backend.DeviceSessionAccessState.BlockedDeviceLimit -> Triple(
                            "3-Device Limit Reached",
                            deviceSessionAccessState.message,
                            StatusPillTone.DESTRUCTIVE
                        )
                        is com.example.core.backend.DeviceSessionAccessState.BlockedDeviceRevoked -> Triple(
                            "Device Session Revoked",
                            deviceSessionAccessState.message,
                            StatusPillTone.DESTRUCTIVE
                        )
                        is com.example.core.backend.DeviceSessionAccessState.BackendUnavailable -> Triple(
                            "Awaiting Cloud Functions Backend",
                            deviceSessionAccessState.message,
                            StatusPillTone.GOLD
                        )
                        is com.example.core.backend.DeviceSessionAccessState.Unauthenticated -> Triple(
                            "Authentication Required",
                            deviceSessionAccessState.message,
                            StatusPillTone.DESTRUCTIVE
                        )
                        com.example.core.backend.DeviceSessionAccessState.Unregistered -> Triple(
                            "Device Registry Pending",
                            "Session registration will synchronize once Cloud Functions are deployed and reachable.",
                            StatusPillTone.GOLD
                        )
                    }
                    NoticeBanner(
                        title = statusTitle,
                        message = statusMsg,
                        icon = Icons.Rounded.Devices,
                        tone = statusTone
                    )
                }
                if (devices.isEmpty()) {
                    item {
                        EditorialEmptyState(
                            title = "No server-registered devices yet",
                            message = "Registered trusted devices appear here once Cloud Functions are deployed so you can review or revoke access."
                        )
                    }
                } else {
                    item {
                        var revokeFeedback by remember { mutableStateOf<String?>(null) }
                        var revokeIsError by remember { mutableStateOf(false) }
                        var revokeSubmitting by remember { mutableStateOf(false) }
                        var pendingRevokeDevice by remember { mutableStateOf<DeviceSessionDoc?>(null) }
                        var pendingRevokeAll by remember { mutableStateOf(false) }

                        if (pendingRevokeDevice != null && onRevokeDeviceSession != null) {
                            val target = pendingRevokeDevice!!
                            EditorialDestructiveConfirmDialog(
                                title = "Revoke '${target.deviceLabel.ifBlank { "FINORA Device" }}'?",
                                message = "This immediately blocks '${target.deviceLabel.ifBlank { "this device" }}' from FINORA. For security, Firebase Auth refresh tokens are also rotated across your account, so your other active devices (including this one) will be prompted to sign in again when their token refreshes.",
                                confirmLabel = "Revoke Device",
                                onConfirm = {
                                    pendingRevokeDevice = null
                                    if (!revokeSubmitting) {
                                        revokeSubmitting = true
                                        onRevokeDeviceSession(target.deviceId, false) { msg, isErr ->
                                            revokeSubmitting = false
                                            revokeFeedback = msg
                                            revokeIsError = isErr
                                        }
                                    }
                                },
                                onDismiss = { pendingRevokeDevice = null }
                            )
                        }

                        if (pendingRevokeAll && onRevokeDeviceSession != null) {
                            EditorialDestructiveConfirmDialog(
                                title = "Revoke All Active Devices?",
                                message = "This signs out and blocks every active device on your account and rotates Firebase Auth refresh tokens globally. You will need to sign in again to continue.",
                                confirmLabel = "Revoke All",
                                onConfirm = {
                                    pendingRevokeAll = false
                                    if (!revokeSubmitting) {
                                        revokeSubmitting = true
                                        onRevokeDeviceSession(null, true) { msg, isErr ->
                                            revokeSubmitting = false
                                            revokeFeedback = msg
                                            revokeIsError = isErr
                                        }
                                    }
                                },
                                onDismiss = { pendingRevokeAll = false }
                            )
                        }

                        Column(verticalArrangement = Arrangement.spacedBy(AurevaSpacing.sm)) {
                            EditorialLedgerSection {
                                devices.forEachIndexed { idx, d ->
                                    Column(modifier = Modifier.padding(AurevaSpacing.md)) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(
                                                    d.deviceLabel.ifBlank { "FINORA Device" },
                                                    style = MaterialTheme.typography.titleSmall,
                                                    color = extended.textPrimary
                                                )
                                                Text(
                                                    "${d.platform} • ${d.sessionStatus}",
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = extended.textSecondary
                                                )
                                            }
                                            if (d.sessionStatus == "ACTIVE" && onRevokeDeviceSession != null) {
                                                AurevaButton(
                                                    text = "Revoke",
                                                    onClick = { pendingRevokeDevice = d },
                                                    enabled = !revokeSubmitting,
                                                    variant = AurevaButtonVariant.OUTLINE,
                                                    size = AurevaButtonSize.SMALL,
                                                    testTag = "revoke_device_${d.deviceId}"
                                                )
                                            }
                                        }
                                    }
                                    if (idx < devices.lastIndex) HorizontalDivider(color = extended.subtleBorder)
                                }
                            }
                            if (onRevokeDeviceSession != null) {
                                AurevaButton(
                                    text = "Revoke All Active Devices",
                                    onClick = { pendingRevokeAll = true },
                                    loading = revokeSubmitting,
                                    enabled = !revokeSubmitting,
                                    variant = AurevaButtonVariant.DESTRUCTIVE,
                                    size = AurevaButtonSize.SMALL,
                                    modifier = Modifier.fillMaxWidth(),
                                    testTag = "revoke_all_devices_button"
                                )
                            }
                            if (!revokeFeedback.isNullOrBlank()) {
                                NoticeBanner(
                                    title = if (revokeIsError) "Device Revocation Status" else "Device Revoked",
                                    message = revokeFeedback!!,
                                    icon = Icons.Rounded.Devices,
                                    tone = if (revokeIsError) StatusPillTone.GOLD else StatusPillTone.EMERALD
                                )
                            }
                        }
                    }
                }
                item {
                    EditorialSectionHeader("SYNC STATUS", "Offline Changes (${syncMutations.size})")
                    if (syncMutations.isEmpty()) {
                        EditorialEmptyState("Everything is up to date", "All your recent entries are saved cleanly.")
                    } else {
                        EditorialLedgerSection {
                            syncMutations.take(6).forEachIndexed { idx, rec ->
                                EditorialListRow(
                                    title = rec.operationLabel,
                                    subtitle = rec.status.label,
                                    trailingPrimary = rec.status.label,
                                    showBottomDivider = idx < minOf(5, syncMutations.lastIndex)
                                )
                            }
                        }
                    }
                }
            }

            FinoraRoutes.SETTINGS_APPEARANCE -> {
                item {
                    EditorialPageHeader(
                        title = "Appearance & Theme Gallery",
                        subtitle = "Choose from 15 luxury themes in Light & Dark mode",
                        eyebrow = "Appearance",
                        onBack = onBack
                    )
                }

                // Light / Dark / System mode
                item {
                    EditorialLedgerSection {
                        Column(
                            modifier = Modifier.padding(AurevaSpacing.md),
                            verticalArrangement = Arrangement.spacedBy(AurevaSpacing.sm)
                        ) {
                            Text("Brightness Mode", style = MaterialTheme.typography.titleSmall, color = extended.textPrimary)
                            AurevaFilterChips(
                                options = listOf("Light", "Dark", "System Default"),
                                selectedOption = when (preferences.themeMode) {
                                    ThemeMode.LIGHT -> "Light"
                                    ThemeMode.DARK -> "Dark"
                                    ThemeMode.SYSTEM -> "System Default"
                                },
                                onSelect = { chosen ->
                                    feedback.trigger(FinoraFeedbackEvent.SELECTION)
                                    onSetThemeMode(
                                        when (chosen) {
                                            "Light" -> ThemeMode.LIGHT
                                            "Dark" -> ThemeMode.DARK
                                            else -> ThemeMode.SYSTEM
                                        }
                                    )
                                }
                            )
                        }
                    }
                }

                // 15 Luxury Theme Families — Visual Comparison Gallery (2-column miniature UI preview cards)
                item {
                    var previewDarkInGallery by remember(extended.isDark) { mutableStateOf(extended.isDark) }
                    Column(verticalArrangement = Arrangement.spacedBy(AurevaSpacing.sm)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            EditorialSectionHeader(eyebrow = "15 Luxury Palettes", title = "Theme Gallery")
                        }
                        AurevaFilterChips(
                            options = listOf("Light Preview", "Dark Preview"),
                            selectedOption = if (previewDarkInGallery) "Dark Preview" else "Light Preview",
                            onSelect = { choice ->
                                feedback.trigger(FinoraFeedbackEvent.SELECTION)
                                previewDarkInGallery = choice == "Dark Preview"
                            }
                        )

                        val rows = FinoraThemeFamily.entries.chunked(2)
                        rows.forEach { pair ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(AurevaSpacing.sm)
                            ) {
                                pair.forEach { family ->
                                    val isSelected = preferences.themeFamily == family
                                    val preview = FinoraThemeCatalog.extendedColors(family, previewDarkInGallery)
                                    Surface(
                                        modifier = Modifier
                                            .weight(1f)
                                            .clip(RoundedCornerShape(AurevaRadii.lg))
                                            .clickable {
                                                feedback.trigger(FinoraFeedbackEvent.SELECTION)
                                                onSetThemeFamily(family)
                                            }
                                            .testTag("theme_family_${family.key}"),
                                        color = extended.cardSurface,
                                        shape = RoundedCornerShape(AurevaRadii.lg),
                                        border = BorderStroke(
                                            width = if (isSelected) 2.dp else 1.dp,
                                            color = if (isSelected) extended.brandEmerald else extended.subtleBorder
                                        )
                                    ) {
                                        Column(
                                            modifier = Modifier.padding(10.dp),
                                            verticalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            // Miniature UI Screen Preview (canvas + gradient hero + balance pill + accent button)
                                            Column(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .clip(RoundedCornerShape(AurevaRadii.md))
                                                    .background(preview.canvasBackground)
                                                    .padding(8.dp),
                                                verticalArrangement = Arrangement.spacedBy(6.dp)
                                            ) {
                                                Box(
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .height(44.dp)
                                                        .clip(RoundedCornerShape(10.dp))
                                                        .background(
                                                            Brush.linearGradient(
                                                                listOf(preview.heroStart, preview.heroEnd)
                                                            )
                                                        )
                                                        .padding(8.dp)
                                                ) {
                                                    Column(
                                                        modifier = Modifier.align(Alignment.CenterStart),
                                                        verticalArrangement = Arrangement.spacedBy(3.dp)
                                                    ) {
                                                        Box(
                                                            modifier = Modifier
                                                                .width(34.dp)
                                                                .height(4.dp)
                                                                .clip(RoundedCornerShape(2.dp))
                                                                .background(preview.heroOnGradient.copy(alpha = 0.55f))
                                                        )
                                                        Box(
                                                            modifier = Modifier
                                                                .width(56.dp)
                                                                .height(7.dp)
                                                                .clip(RoundedCornerShape(3.dp))
                                                                .background(preview.heroOnGradient)
                                                        )
                                                    }
                                                    Box(
                                                        modifier = Modifier
                                                            .align(Alignment.TopEnd)
                                                            .size(10.dp)
                                                            .clip(CircleShape)
                                                            .background(preview.brandGold)
                                                    )
                                                }
                                                Row(
                                                    modifier = Modifier.fillMaxWidth(),
                                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                                    verticalAlignment = Alignment.CenterVertically
                                                ) {
                                                    Box(
                                                        modifier = Modifier
                                                            .weight(1f)
                                                            .height(14.dp)
                                                            .clip(RoundedCornerShape(6.dp))
                                                            .background(preview.cardSurface)
                                                    )
                                                    Box(
                                                        modifier = Modifier
                                                            .width(30.dp)
                                                            .height(14.dp)
                                                            .clip(RoundedCornerShape(6.dp))
                                                            .background(preview.brandEmerald)
                                                    )
                                                }
                                            }

                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.SpaceBetween,
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Text(
                                                    text = family.displayName,
                                                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                                                    color = extended.textPrimary,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                    modifier = Modifier.weight(1f)
                                                )
                                                if (isSelected) {
                                                    Icon(
                                                        imageVector = Icons.Rounded.CheckCircle,
                                                        contentDescription = "Selected theme",
                                                        tint = extended.brandEmerald,
                                                        modifier = Modifier.size(18.dp)
                                                    )
                                                }
                                            }
                                            Text(
                                                text = family.subtitle,
                                                style = MaterialTheme.typography.bodySmall,
                                                color = extended.textSecondary,
                                                maxLines = 2,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            if (family == FinoraThemeFamily.EMERALD_PRESTIGE) {
                                                StatusPill(text = "Default", tone = StatusPillTone.EMERALD)
                                            }
                                        }
                                    }
                                }
                                if (pair.size == 1) {
                                    Spacer(modifier = Modifier.weight(1f))
                                }
                            }
                        }
                    }
                }

                // Reduced motion
                item {
                    EditorialLedgerSection {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(AurevaSpacing.md),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Reduced Motion", style = MaterialTheme.typography.titleSmall, color = extended.textPrimary)
                                Text("Keep transitions simpler and quieter", style = MaterialTheme.typography.bodySmall, color = extended.textSecondary)
                            }
                            Switch(checked = preferences.reducedMotion, onCheckedChange = onSetReducedMotion)
                        }
                    }
                }
            }

            FinoraRoutes.SETTINGS_SOUND_HAPTICS -> {
                fun describeOutcome(outcome: SoundPlaybackOutcome) {
                    when (outcome) {
                        SoundPlaybackOutcome.PLAYED_SOUND_POOL,
                        SoundPlaybackOutcome.PLAYED_MEDIA_FALLBACK,
                        SoundPlaybackOutcome.QUEUED_PENDING_LOAD -> {
                            soundTestIsWarning = false
                            soundTestStatus = "Confirmation chime played through Android Media audio."
                        }
                        SoundPlaybackOutcome.SKIPPED_MEDIA_MUTED -> {
                            soundTestIsWarning = true
                            soundTestStatus = "Phone Media volume is at 0. Raise Media volume to hear chimes."
                        }
                        SoundPlaybackOutcome.SKIPPED_DISABLED -> {
                            soundTestIsWarning = true
                            soundTestStatus = "Sound Effects is off. Turn it on above to test sound."
                        }
                        SoundPlaybackOutcome.SKIPPED_DEBOUNCED,
                        SoundPlaybackOutcome.SKIPPED_RELEASED,
                        SoundPlaybackOutcome.FAILED -> {
                            soundTestIsWarning = true
                            soundTestStatus = "Audio is preparing — tap Test Sound again."
                        }
                    }
                }

                item {
                    EditorialPageHeader(
                        title = "Sound & Haptics",
                        subtitle = "Clear audio chimes and responsive platform haptics",
                        eyebrow = "Feedback",
                        onBack = onBack
                    )
                }
                item {
                    EditorialLedgerSection {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(AurevaSpacing.md),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                modifier = Modifier.weight(1f),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(AurevaSpacing.sm)
                            ) {
                                Icon(Icons.AutoMirrored.Rounded.VolumeUp, contentDescription = null, tint = extended.brandEmerald)
                                Column {
                                    Text("Sound Effects", style = MaterialTheme.typography.titleSmall, color = extended.textPrimary)
                                    Text("Subtle chimes for saves, transactions & Khata entries", style = MaterialTheme.typography.bodySmall, color = extended.textSecondary)
                                }
                            }
                            Switch(
                                checked = preferences.soundEffectsEnabled,
                                onCheckedChange = { enabled ->
                                    feedback.updateSettings(
                                        soundEnabled = enabled,
                                        soundVolume = preferences.soundVolume,
                                        hapticsEnabled = preferences.hapticFeedbackEnabled
                                    )
                                    onSetSoundEffectsEnabled(enabled)
                                    soundTestStatus = null
                                    if (enabled) {
                                        describeOutcome(feedback.playSoundOnly(FinoraFeedbackEvent.SELECTION))
                                    }
                                },
                                modifier = Modifier.testTag("settings_sound_switch")
                            )
                        }

                        // Volume Slider
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = AurevaSpacing.md, vertical = AurevaSpacing.xs)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text("Sound Volume", style = MaterialTheme.typography.labelLarge, color = extended.textPrimary)
                                Text(
                                    text = "${(preferences.soundVolume * 100f).roundToInt()}%",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = extended.brandEmerald
                                )
                            }
                            Slider(
                                value = preferences.soundVolume,
                                onValueChange = { vol ->
                                    feedback.updateSettings(
                                        soundEnabled = preferences.soundEffectsEnabled,
                                        soundVolume = vol,
                                        hapticsEnabled = preferences.hapticFeedbackEnabled
                                    )
                                    onSetSoundVolume(vol)
                                },
                                onValueChangeFinished = {
                                    if (preferences.soundEffectsEnabled) {
                                        describeOutcome(feedback.playSoundOnly(FinoraFeedbackEvent.SAVE_SUCCESS))
                                    }
                                },
                                valueRange = 0.1f..1f,
                                enabled = preferences.soundEffectsEnabled,
                                colors = SliderDefaults.colors(
                                    thumbColor = extended.brandEmerald,
                                    activeTrackColor = extended.brandEmerald
                                ),
                                modifier = Modifier.testTag("settings_sound_volume_slider")
                            )
                        }

                        HorizontalDivider(color = extended.subtleBorder, modifier = Modifier.padding(horizontal = AurevaSpacing.md))
                        val hapticEnv = remember(context) {
                            com.example.core.notifications.FinoraNotificationManager.inspectVibrationEnvironment(context)
                        }
                        val hapticHardwareReady = hapticEnv.hasVibratorHardware
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(AurevaSpacing.md),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                modifier = Modifier.weight(1f),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(AurevaSpacing.sm)
                            ) {
                                Icon(Icons.Rounded.Vibration, contentDescription = null, tint = if (hapticHardwareReady) AurevaPalette.AccentOrange else extended.textMuted)
                                Column {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Text("Haptic Feedback", style = MaterialTheme.typography.titleSmall, color = extended.textPrimary)
                                        StatusPill(
                                            text = when {
                                                !hapticHardwareReady -> "UNAVAILABLE"
                                                preferences.hapticFeedbackEnabled -> "ON"
                                                else -> "OFF"
                                            },
                                            tone = when {
                                                !hapticHardwareReady -> StatusPillTone.NEUTRAL
                                                preferences.hapticFeedbackEnabled -> StatusPillTone.EMERALD
                                                else -> StatusPillTone.NEUTRAL
                                            }
                                        )
                                    }
                                    Text(
                                        text = if (hapticHardwareReady) {
                                            "Native Android touch feedback for confirmations & alerts (respects Silent/DND & Battery Saver)"
                                        } else {
                                            "This device does not report vibration motor hardware."
                                        },
                                        style = MaterialTheme.typography.bodySmall,
                                        color = extended.textSecondary
                                    )
                                }
                            }
                            Switch(
                                checked = hapticHardwareReady && preferences.hapticFeedbackEnabled,
                                enabled = hapticHardwareReady,
                                onCheckedChange = { enabled ->
                                    feedback.updateSettings(
                                        soundEnabled = preferences.soundEffectsEnabled,
                                        soundVolume = preferences.soundVolume,
                                        hapticsEnabled = enabled
                                    )
                                    onSetHapticFeedbackEnabled(enabled)
                                    if (enabled) {
                                        val hapticResult = feedback.playHapticWithOutcome(FinoraFeedbackEvent.SAVE_SUCCESS)
                                        if (hapticResult == com.example.core.feedback.HapticPlaybackOutcome.SKIPPED_SYSTEM_RESTRICTED ||
                                            hapticResult == com.example.core.feedback.HapticPlaybackOutcome.SKIPPED_BATTERY_SAVER
                                        ) {
                                            soundTestIsWarning = true
                                            soundTestStatus = "Haptics saved ON, but currently muted by Android Silent, Do Not Disturb, or Battery Saver."
                                        }
                                    }
                                },
                                modifier = Modifier.testTag("settings_haptics_switch")
                            )
                        }
                    }
                }
                if (soundTestStatus != null) {
                    item {
                        NoticeBanner(
                            title = if (soundTestIsWarning) "Audio & Haptic Check" else "Feedback Confirmed",
                            message = soundTestStatus.orEmpty(),
                            icon = if (soundTestIsWarning) Icons.Rounded.Info else Icons.Rounded.CheckCircle,
                            tone = if (soundTestIsWarning) StatusPillTone.GOLD else StatusPillTone.EMERALD,
                            modifier = Modifier.testTag("settings_sound_status_banner")
                        )
                    }
                }
                item {
                    val hapticEnvForTest = remember(context) {
                        com.example.core.notifications.FinoraNotificationManager.inspectVibrationEnvironment(context)
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(AurevaSpacing.sm)
                    ) {
                        AurevaButton(
                            text = "Test Sound",
                            onClick = {
                                describeOutcome(feedback.playSoundOnly(FinoraFeedbackEvent.TRANSACTION_COMPLETE))
                            },
                            variant = AurevaButtonVariant.PRIMARY,
                            size = AurevaButtonSize.MEDIUM,
                            leadingIcon = Icons.AutoMirrored.Rounded.VolumeUp,
                            modifier = Modifier.weight(1f),
                            testTag = "settings_test_sound_button"
                        )
                        AurevaButton(
                            text = "Test Haptics",
                            onClick = {
                                when (feedback.playHapticWithOutcome(FinoraFeedbackEvent.SAVE_SUCCESS)) {
                                    com.example.core.feedback.HapticPlaybackOutcome.PERFORMED_VIEW_HAPTIC,
                                    com.example.core.feedback.HapticPlaybackOutcome.PERFORMED_VIBRATOR_EFFECT -> {
                                        soundTestIsWarning = false
                                        soundTestStatus = "Tactile haptic pulse triggered via Android haptics."
                                    }
                                    com.example.core.feedback.HapticPlaybackOutcome.SKIPPED_DISABLED -> {
                                        soundTestIsWarning = true
                                        soundTestStatus = "Haptic Feedback is off. Turn it on above to test vibration."
                                    }
                                    com.example.core.feedback.HapticPlaybackOutcome.SKIPPED_NO_HARDWARE -> {
                                        soundTestIsWarning = true
                                        soundTestStatus = "No vibration hardware is available on this device."
                                    }
                                    com.example.core.feedback.HapticPlaybackOutcome.SKIPPED_BATTERY_SAVER -> {
                                        soundTestIsWarning = true
                                        soundTestStatus = "Android Battery Saver is active, so haptics are paused."
                                    }
                                    com.example.core.feedback.HapticPlaybackOutcome.SKIPPED_SYSTEM_RESTRICTED -> {
                                        soundTestIsWarning = true
                                        soundTestStatus = "Device is in Silent/DND or Android system touch haptics are disabled."
                                    }
                                    else -> {
                                        soundTestIsWarning = true
                                        soundTestStatus = "Haptic pulse was skipped — try again."
                                    }
                                }
                            },
                            enabled = hapticEnvForTest.hasVibratorHardware,
                            variant = AurevaButtonVariant.SECONDARY,
                            size = AurevaButtonSize.MEDIUM,
                            leadingIcon = Icons.Rounded.Vibration,
                            modifier = Modifier.weight(1f),
                            testTag = "settings_test_haptics_button"
                        )
                    }
                }
                item {
                    AurevaButton(
                        text = "Test Sound & Haptic Together",
                        onClick = {
                            val outcome = feedback.playSoundOnly(FinoraFeedbackEvent.TRANSACTION_COMPLETE)
                            feedback.playHapticOnly(FinoraFeedbackEvent.TRANSACTION_COMPLETE)
                            describeOutcome(outcome)
                        },
                        variant = AurevaButtonVariant.OUTLINE,
                        size = AurevaButtonSize.MEDIUM,
                        leadingIcon = Icons.Rounded.GraphicEq,
                        modifier = Modifier.fillMaxWidth(),
                        testTag = "settings_test_feedback_button"
                    )
                }
                item {
                    NoticeBanner(
                        title = "Plays via Android Media Audio",
                        message = "Chimes play through Media audio (so they work even when ringer is on Vibrate) whenever Sound Effects is on and phone Media volume is above 0.",
                        icon = Icons.Rounded.Shield,
                        tone = StatusPillTone.EMERALD
                    )
                }
            }

            FinoraRoutes.SETTINGS_LANGUAGE -> {
                item { EditorialPageHeader(title = "Language", subtitle = "Choose your preferred display language (including RTL Arabic)", eyebrow = "SETTINGS", onBack = onBack) }
                item {
                    EditorialLedgerSection {
                        AppLanguage.entries.forEachIndexed { idx, lang ->
                            EditorialListRow(
                                title = lang.nativeLabel,
                                subtitle = when (lang) {
                                    AppLanguage.ENGLISH -> "English (LTR)"
                                    AppLanguage.HINDI -> "Hindi • Devanagari script (LTR)"
                                    AppLanguage.HINGLISH -> "Hinglish • Conversational (LTR)"
                                    AppLanguage.FRENCH -> "Français (LTR)"
                                    AppLanguage.ARABIC -> "العربية • Full RTL layout support"
                                },
                                trailingPrimary = if (preferences.language == lang) "Active" else "Select",
                                trailingColor = if (preferences.language == lang) extended.brandEmerald else extended.textMuted,
                                showBottomDivider = idx < AppLanguage.entries.lastIndex,
                                testTag = "settings_language_option_${lang.code}",
                                onClick = { onSetLanguage(lang) }
                            )
                        }
                    }
                }
            }

            FinoraRoutes.SETTINGS_CURRENCY -> {
                val allCurrencyCodes = (FinoraDomainEngine.supportedCurrencies + CountryRegionCatalog.supportedCountries.map { it.defaultCurrency }).distinct()
                item { EditorialPageHeader(title = "Currency", subtitle = "Primary reporting currency for new accounts & summaries", eyebrow = "SETTINGS", onBack = onBack) }
                item {
                    NoticeBanner(
                        title = strings["currency.change_disclosure_title"],
                        message = strings["currency.change_disclosure_body"],
                        icon = Icons.Rounded.Info,
                        tone = StatusPillTone.EMERALD
                    )
                }
                item {
                    EditorialLedgerSection {
                        allCurrencyCodes.forEachIndexed { idx, code ->
                            EditorialListRow(
                                title = code,
                                subtitle = when (code) {
                                    "INR" -> "Indian Rupee (₹)"
                                    "USD" -> "US Dollar ($)"
                                    "EUR" -> "Euro (€)"
                                    "GBP" -> "British Pound (£)"
                                    "AED" -> "UAE Dirham (AED)"
                                    "CAD" -> "Canadian Dollar (CA$)"
                                    "AUD" -> "Australian Dollar (A$)"
                                    "SGD" -> "Singapore Dollar (S$)"
                                    "JPY" -> "Japanese Yen (¥ • 0 decimals)"
                                    "SAR" -> "Saudi Riyal (SAR)"
                                    "KWD" -> "Kuwaiti Dinar (KWD • 3 decimals)"
                                    "CHF" -> "Swiss Franc (CHF)"
                                    else -> code
                                },
                                trailingPrimary = if (preferences.primaryCurrency == code) "Active" else "Select",
                                trailingColor = if (preferences.primaryCurrency == code) extended.brandEmerald else extended.textMuted,
                                showBottomDivider = idx < allCurrencyCodes.lastIndex,
                                testTag = "settings_currency_option_$code",
                                onClick = { onSetCurrency(code) }
                            )
                        }
                    }
                }
            }

            FinoraRoutes.SETTINGS_REGIONAL -> {
                item {
                    EditorialPageHeader(
                        title = "Country & Regional Format",
                        subtitle = "Configure country, date pattern, number grouping, and week start",
                        eyebrow = "REGIONAL SETTINGS",
                        onBack = onBack
                    )
                }
                item {
                    val activeCountry = CountryRegionCatalog.findByIso(preferences.countryCode)
                    val regionalCfg = RegionalFormattingConfig(
                        digitGrouping = preferences.digitGrouping,
                        currencyPlacement = preferences.currencyPlacement,
                        decimalPrecisionOverride = preferences.decimalPrecision
                    )
                    val sampleMinor = when (preferences.decimalPrecision) {
                        0 -> 125_000L
                        3 -> 125_000_000L
                        else -> 12_500_050L
                    }
                    val previewAmount = MoneyAmount(sampleMinor, preferences.primaryCurrency)
                        .formatWithConfig(
                            grouping = regionalCfg.digitGrouping,
                            placement = regionalCfg.currencyPlacement,
                            precisionOverride = regionalCfg.decimalPrecisionOverride
                        )
                    val previewDate = FinoraDomainEngine.formatDateWithPattern(
                        epochMs = System.currentTimeMillis(),
                        pattern = DateFormatPattern.fromCodeOrPattern(preferences.dateFormatPattern).pattern,
                        timeZoneId = preferences.resolvedTimeZoneId()
                    )
                    NoticeBanner(
                        title = "Live Preview • ${activeCountry.flagEmoji} ${activeCountry.countryName}",
                        message = "Amount: $previewAmount  |  Date: $previewDate  |  TZ: ${preferences.resolvedTimeZoneId()}",
                        icon = Icons.Rounded.Public,
                        tone = StatusPillTone.EMERALD,
                        modifier = Modifier.testTag("regional_settings_preview_banner")
                    )
                }
                item {
                    EditorialSectionHeader(eyebrow = "COUNTRY PRESET", title = "Select Country (Auto-Configures Defaults)")
                    var countryFilter by remember { mutableStateOf("") }
                    val matches = remember(countryFilter) { CountryRegionCatalog.search(countryFilter) }
                    Column(verticalArrangement = Arrangement.spacedBy(AurevaSpacing.sm)) {
                        AurevaSearchField(
                            query = countryFilter,
                            onQueryChange = { countryFilter = it },
                            placeholder = "Search country or currency code",
                            testTag = "settings_regional_country_search"
                        )
                        EditorialLedgerSection {
                            matches.forEachIndexed { idx, country ->
                                val isActive = country.isoCode == preferences.countryCode
                                EditorialListRow(
                                    title = "${country.flagEmoji} ${country.countryName}",
                                    subtitle = "${country.defaultCurrency} • ${country.dateFormatPattern.label} • ${country.digitGrouping.label}",
                                    trailingPrimary = if (isActive) "Active" else "Apply",
                                    trailingColor = if (isActive) extended.brandEmerald else extended.textMuted,
                                    showBottomDivider = idx < matches.lastIndex,
                                    testTag = "settings_regional_country_${country.isoCode}",
                                    onClick = { onSelectCountryRegion(country) }
                                )
                            }
                        }
                    }
                }
                item {
                    EditorialSectionHeader(eyebrow = "NUMBER & CURRENCY", title = "Digit Grouping & Symbol Placement")
                    EditorialLedgerSection {
                        Column(
                            modifier = Modifier.padding(AurevaSpacing.md),
                            verticalArrangement = Arrangement.spacedBy(AurevaSpacing.sm)
                        ) {
                            Text("Digit Grouping Style", style = MaterialTheme.typography.titleSmall, color = extended.textPrimary)
                            AurevaFilterChips(
                                options = DigitGroupingStyle.entries.map { it.label },
                                selectedOption = preferences.digitGrouping.label,
                                onSelect = { label ->
                                    val chosen = DigitGroupingStyle.entries.first { it.label == label }
                                    onSetRegionalFormatting(null, null, null, null, chosen, null, null)
                                }
                            )
                            Text("Currency Symbol Placement", style = MaterialTheme.typography.titleSmall, color = extended.textPrimary)
                            AurevaFilterChips(
                                options = CurrencySymbolPlacement.entries.map { it.label },
                                selectedOption = preferences.currencyPlacement.label,
                                onSelect = { label ->
                                    val chosen = CurrencySymbolPlacement.entries.first { it.label == label }
                                    onSetRegionalFormatting(null, null, null, null, null, chosen, null)
                                }
                            )
                            Text("Decimal Precision", style = MaterialTheme.typography.titleSmall, color = extended.textPrimary)
                            AurevaFilterChips(
                                options = listOf("0 decimals", "2 decimals", "3 decimals"),
                                selectedOption = "${preferences.decimalPrecision} decimals",
                                onSelect = { opt ->
                                    val prec = opt.substringBefore(" ").toIntOrNull() ?: 2
                                    onSetRegionalFormatting(null, null, null, null, null, null, prec)
                                }
                            )
                        }
                    }
                }
                item {
                    EditorialSectionHeader(eyebrow = "DATES & WEEK", title = "Date Format, Week Start & Timezone")
                    EditorialLedgerSection {
                        Column(
                            modifier = Modifier.padding(AurevaSpacing.md),
                            verticalArrangement = Arrangement.spacedBy(AurevaSpacing.sm)
                        ) {
                            Text("Date Format", style = MaterialTheme.typography.titleSmall, color = extended.textPrimary)
                            AurevaFilterChips(
                                options = DateFormatPattern.entries.map { it.label },
                                selectedOption = DateFormatPattern.fromCodeOrPattern(preferences.dateFormatPattern).label,
                                onSelect = { label ->
                                    val pattern = DateFormatPattern.entries.first { it.label == label }
                                    onSetRegionalFormatting(null, pattern.code, null, null, null, null, null)
                                }
                            )
                            Text("First Day of Week", style = MaterialTheme.typography.titleSmall, color = extended.textPrimary)
                            val weekDayOptions = listOf(
                                java.util.Calendar.MONDAY to "Monday",
                                java.util.Calendar.SUNDAY to "Sunday",
                                java.util.Calendar.SATURDAY to "Saturday"
                            )
                            val currentWeekLabel = weekDayOptions.firstOrNull { it.first == preferences.firstDayOfWeek }?.second ?: "Monday"
                            AurevaFilterChips(
                                options = weekDayOptions.map { it.second },
                                selectedOption = currentWeekLabel,
                                onSelect = { label ->
                                    val dayInt = weekDayOptions.first { it.second == label }.first
                                    onSetRegionalFormatting(null, null, null, dayInt, null, null, null)
                                }
                            )
                            Text("Timezone", style = MaterialTheme.typography.titleSmall, color = extended.textPrimary)
                            val commonTimeZones = remember {
                                listOf(
                                    java.util.TimeZone.getDefault().id,
                                    "Asia/Kolkata",
                                    "America/New_York",
                                    "Europe/London",
                                    "Asia/Dubai",
                                    "Europe/Paris",
                                    "Asia/Tokyo",
                                    "Asia/Singapore"
                                ).distinct()
                            }
                            AurevaFilterChips(
                                options = commonTimeZones,
                                selectedOption = preferences.resolvedTimeZoneId(),
                                onSelect = { tz ->
                                    onSetRegionalFormatting(null, null, tz, null, null, null, null)
                                }
                            )
                        }
                    }
                }
            }

            FinoraRoutes.SETTINGS_PRIVACY -> {
                item { EditorialPageHeader(title = "Privacy", subtitle = "Balance masking & data protection controls", eyebrow = "SETTINGS", onBack = onBack) }
                item {
                    EditorialLedgerSection {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(AurevaSpacing.md),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Hide Sensitive Amounts on Lock Screen", style = MaterialTheme.typography.titleSmall, color = extended.textPrimary)
                                Text("Keeps amounts hidden inside device notifications", style = MaterialTheme.typography.bodySmall, color = extended.textSecondary)
                            }
                            Switch(checked = preferences.hideLockScreenAmounts, onCheckedChange = onSetHideLockAmounts)
                        }
                        HorizontalDivider(color = extended.subtleBorder)
                        EditorialListRow("Local-Only Contact Search", "Phone contacts are searched on your device only. Only the individual people you add to Khata are saved to your account.")
                        EditorialListRow(
                            title = "Minimal Data Collection",
                            subtitle = "FINORA never asks for your Date of Birth, Aadhaar, PAN, or bank passwords.",
                            showBottomDivider = adConsentState.privacyOptionsRequired
                        )
                        if (adConsentState.privacyOptionsRequired) {
                            val hostActivity = context as? android.app.Activity
                            EditorialListRow(
                                title = "Ad Privacy & Consent Options",
                                subtitle = if (!adConsentState.nonPersonalizedOnly) "Personalized ads active • tap to manage" else "Non-personalized ads active • tap to manage",
                                leadingIcon = Icons.Rounded.Shield,
                                leadingTint = extended.brandEmerald,
                                showChevron = true,
                                showBottomDivider = false,
                                testTag = "settings_ad_privacy_options_row",
                                onClick = {
                                    if (hostActivity != null) {
                                        FinoraAdManager.showPrivacyOptionsForm(hostActivity)
                                    }
                                }
                            )
                        }
                    }
                }
            }

            FinoraRoutes.SETTINGS_CONTACTS -> {
                item { EditorialPageHeader(title = "Contacts Settings", subtitle = "Quickly find people and autofill Khata details", eyebrow = "SETTINGS", onBack = onBack) }
                item {
                    NoticeBanner(
                        title = if (hasContactsPermission) "Contacts Access Enabled" else "Contacts Access Not Enabled",
                        message = DeviceContactParser.PERMISSION_RATIONALE +
                            " Your full phonebook is never uploaded — only people you explicitly add to Khata are saved.",
                        icon = Icons.Rounded.ContactPhone,
                        tone = if (hasContactsPermission) StatusPillTone.EMERALD else StatusPillTone.GOLD
                    )
                }
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(AurevaSpacing.sm)) {
                        if (!hasContactsPermission) {
                            AurevaButton(
                                text = "Allow Contacts Access",
                                onClick = { contactsPermissionLauncher.launch(Manifest.permission.READ_CONTACTS) },
                                variant = AurevaButtonVariant.PRIMARY,
                                size = AurevaButtonSize.MEDIUM,
                                leadingIcon = Icons.Rounded.ContactPhone,
                                modifier = Modifier.fillMaxWidth(),
                                testTag = "settings_request_contacts_button"
                            )
                        } else {
                            AurevaButton(
                                text = "Manage Permission in Device Settings",
                                onClick = {
                                    val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                                        data = Uri.fromParts("package", context.packageName, null)
                                    }
                                    runCatching { context.startActivity(intent) }
                                },
                                variant = AurevaButtonVariant.OUTLINE,
                                size = AurevaButtonSize.MEDIUM,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                        AurevaButton(
                            text = "Open Khata People & Contacts",
                            onClick = onOpenKhataPeople,
                            variant = AurevaButtonVariant.OUTLINE,
                            size = AurevaButtonSize.MEDIUM,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }

            FinoraRoutes.SETTINGS_WORKSPACES -> {
                item {
                    EditorialPageHeader(
                        eyebrow = "SETTINGS",
                        title = "Workspaces",
                        subtitle = "Separate spaces for Personal, Family, and Business",
                        onBack = onBack,
                        trailing = {
                            AurevaButton("New", onOpenCreateWorkspace, size = AurevaButtonSize.SMALL, leadingIcon = Icons.Rounded.Add)
                        }
                    )
                }
                item {
                    EditorialLedgerSection {
                        workspaces.forEachIndexed { idx, ws ->
                            val isActive = ws.id == activeWorkspace?.id
                            val role = memberships.firstOrNull { it.workspaceId == ws.id }?.role ?: "MEMBER"
                            EditorialListRow(
                                title = ws.name,
                                subtitle = "${ws.type} • ${ws.currency} • Role: $role",
                                trailingPrimary = if (isActive) "Active" else "Switch",
                                trailingColor = if (isActive) extended.brandEmerald else extended.textSecondary,
                                showBottomDivider = idx < workspaces.lastIndex,
                                onClick = { onSelectWorkspace(ws) }
                            )
                        }
                    }
                }
                if (activeWorkspace != null) {
                    item {
                        var renameDraft by remember(activeWorkspace.id) { mutableStateOf(activeWorkspace.name) }
                        var renameErr by remember { mutableStateOf<String?>(null) }
                        EditorialLedgerSection {
                            Column(
                                modifier = Modifier.padding(AurevaSpacing.md),
                                verticalArrangement = Arrangement.spacedBy(AurevaSpacing.sm)
                            ) {
                                Text("Rename Active Workspace", style = MaterialTheme.typography.titleSmall, color = extended.textPrimary)
                                AurevaTextField(
                                    value = renameDraft,
                                    onValueChange = { renameDraft = it; renameErr = null },
                                    label = "Workspace Name",
                                    errorText = renameErr
                                )
                                AurevaButton(
                                    text = "Rename Workspace",
                                    onClick = { onRenameActiveWorkspace(renameDraft) { renameErr = it } },
                                    variant = AurevaButtonVariant.OUTLINE,
                                    size = AurevaButtonSize.SMALL
                                )
                            }
                        }
                    }
                }
            }

            FinoraRoutes.SETTINGS_EXPORT -> {
                val snapshot = exportSnapshot ?: WorkspaceExportSnapshot(
                    workspace = activeWorkspace,
                    exportedByUid = currentUserId
                )

                item { EditorialPageHeader(title = "Data Export", subtitle = "Export your workspace records in JSON or CSV", eyebrow = "SETTINGS", onBack = onBack) }
                item {
                    EditorialLedgerSection {
                        EditorialListRow("Active Workspace", trailingPrimary = snapshot.workspace?.name ?: "Not set up")
                        EditorialListRow("Accounts & Transactions", trailingPrimary = "${snapshot.accounts.size} / ${snapshot.transactions.size}")
                        EditorialListRow("Budgets, Goals & Debts", trailingPrimary = "${snapshot.budgets.size} / ${snapshot.savingsGoals.size} / ${snapshot.debts.size}")
                        EditorialListRow("Khata, Invoices & Inventory", trailingPrimary = "${snapshot.khataEntries.size} / ${snapshot.invoices.size} / ${snapshot.inventory.size}", showBottomDivider = false)
                    }
                }
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(AurevaSpacing.sm)) {
                        AurevaButton(
                            text = "Generate Workspace JSON Export",
                            onClick = {
                                val json = FinoraDataExporter.exportWorkspaceJson(snapshot)
                                generatedLabel = "Workspace JSON (${snapshot.totalRecords} records, ${json.length} chars)"
                                generatedPreview = json
                                feedback.trigger(FinoraFeedbackEvent.SAVE_SUCCESS)
                            },
                            variant = AurevaButtonVariant.PRIMARY,
                            size = AurevaButtonSize.MEDIUM,
                            leadingIcon = Icons.Rounded.Download,
                            modifier = Modifier.fillMaxWidth(),
                            testTag = "export_json_button"
                        )
                        AurevaButton(
                            text = "Generate Transactions CSV",
                            onClick = {
                                val csv = FinoraDataExporter.exportTransactionsCsv(snapshot)
                                generatedLabel = "Transactions CSV (${snapshot.transactions.size} row(s))"
                                generatedPreview = csv
                                feedback.trigger(FinoraFeedbackEvent.SAVE_SUCCESS)
                            },
                            variant = AurevaButtonVariant.OUTLINE,
                            size = AurevaButtonSize.MEDIUM,
                            modifier = Modifier.fillMaxWidth(),
                            testTag = "export_tx_csv_button"
                        )
                        AurevaButton(
                            text = "Generate Khata CSV",
                            onClick = {
                                val csv = FinoraDataExporter.exportKhataCsv(snapshot)
                                generatedLabel = "Khata CSV (${snapshot.khataEntries.size} row(s))"
                                generatedPreview = csv
                                feedback.trigger(FinoraFeedbackEvent.SAVE_SUCCESS)
                            },
                            variant = AurevaButtonVariant.OUTLINE,
                            size = AurevaButtonSize.MEDIUM,
                            modifier = Modifier.fillMaxWidth(),
                            testTag = "export_khata_csv_button"
                        )
                        AurevaButton(
                            text = "Generate Invoices CSV",
                            onClick = {
                                val csv = FinoraDataExporter.exportInvoicesCsv(snapshot)
                                generatedLabel = "Invoices CSV (${snapshot.invoices.size} row(s))"
                                generatedPreview = csv
                                feedback.trigger(FinoraFeedbackEvent.SAVE_SUCCESS)
                            },
                            variant = AurevaButtonVariant.OUTLINE,
                            size = AurevaButtonSize.MEDIUM,
                            modifier = Modifier.fillMaxWidth(),
                            testTag = "export_invoices_csv_button"
                        )
                    }
                }
                if (generatedPreview != null) {
                    item {
                        EditorialLedgerSection {
                            Column(
                                modifier = Modifier.padding(AurevaSpacing.md),
                                verticalArrangement = Arrangement.spacedBy(AurevaSpacing.sm)
                            ) {
                                Text(
                                    text = generatedLabel ?: "Export Ready",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = extended.brandEmerald,
                                    modifier = Modifier.testTag("export_preview_status")
                                )
                                Text(
                                    text = generatedPreview!!.take(600) + if (generatedPreview!!.length > 600) "\n..." else "",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = extended.textSecondary
                                )
                                AurevaButton(
                                    text = "Share Exported File Text",
                                    onClick = {
                                        val shareIntent = Intent(Intent.ACTION_SEND).apply {
                                            type = "text/plain"
                                            putExtra(Intent.EXTRA_SUBJECT, "FINORA Export — ${generatedLabel ?: "Workspace"}")
                                            putExtra(Intent.EXTRA_TEXT, generatedPreview)
                                        }
                                        runCatching {
                                            context.startActivity(Intent.createChooser(shareIntent, "Share FINORA Export"))
                                        }
                                    },
                                    variant = AurevaButtonVariant.OUTLINE,
                                    size = AurevaButtonSize.SMALL,
                                    testTag = "export_share_button"
                                )
                            }
                        }
                    }
                }
            }

            FinoraRoutes.SETTINGS_DELETE_ACCOUNT -> {
                item { EditorialPageHeader(title = "Account Deletion", subtitle = "Permanently remove your FINORA account and data", eyebrow = "SETTINGS", onBack = onBack) }
                item {
                    NoticeBanner(
                        title = "Protected Account Deletion",
                        message = "Permanent deletion requires explicit confirmation and recent sign-in verification via FINORA's server Cloud Function. If Cloud Functions are not deployed live yet, this request will cleanly report unavailable rather than faking deletion.",
                        icon = Icons.Rounded.DeleteForever,
                        tone = StatusPillTone.DESTRUCTIVE
                    )
                }
                item {
                    EditorialSectionHeader(eyebrow = "DELETION TRANSPARENCY", title = "What Is Deleted vs Retained")
                    EditorialLedgerSection {
                        EditorialListRow("Permanently Deleted", "Your profile, personal workspaces (accounts, transactions, budgets, goals, recurring payments, reminders, Khata), device sessions, push tokens, local offline queue, and local App PIN vault.")
                        EditorialListRow("Shared Workspaces (Family / Business)", "If you are the sole OWNER of a shared workspace with other active members, ownership must be transferred before deletion so other members do not lose access. Otherwise your membership is revoked.")
                        EditorialListRow("Invitations & Sessions", "All pending invitations you sent, active device sessions, and Firebase Auth refresh tokens are revoked immediately upon backend confirmation.")
                        EditorialListRow("Minimal Audit Record", "A non-financial deletion audit ID/timestamp may be logged server-side to confirm compliance; no transaction figures remain.", showBottomDivider = false)
                    }
                }
                item {
                    EditorialLedgerSection {
                        Column(
                            modifier = Modifier.padding(AurevaSpacing.md),
                            verticalArrangement = Arrangement.spacedBy(AurevaSpacing.sm)
                        ) {
                            Text(
                                text = "Type '${FinoraFunctionNames.ACCOUNT_DELETION_CONFIRMATION_PHRASE}' to request permanent account deletion",
                                style = MaterialTheme.typography.titleSmall,
                                color = extended.textPrimary
                            )
                            AurevaTextField(
                                value = confirmPhrase,
                                onValueChange = { confirmPhrase = it; deletionFeedback = null },
                                label = "Confirmation Phrase *",
                                placeholder = FinoraFunctionNames.ACCOUNT_DELETION_CONFIRMATION_PHRASE,
                                errorText = if (deletionIsError) deletionFeedback else null,
                                testTag = "delete_account_phrase_input"
                            )
                            if (deletionFeedback != null && !deletionIsError) {
                                Text(
                                    text = deletionFeedback!!,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = extended.positive,
                                    modifier = Modifier.testTag("delete_account_status_text")
                                )
                            }
                            AurevaButton(
                                text = "Request Permanent Account Deletion",
                                onClick = {
                                    if (deletionSubmitting) return@AurevaButton
                                    if (onRequestAccountDeletion != null) {
                                        deletionSubmitting = true
                                        onRequestAccountDeletion(confirmPhrase) { msg, isErr ->
                                            deletionSubmitting = false
                                            deletionFeedback = msg
                                            deletionIsError = isErr
                                        }
                                    } else {
                                        deletionFeedback = "Account deletion service is currently unavailable. Please try again later."
                                        deletionIsError = true
                                    }
                                },
                                loading = deletionSubmitting,
                                enabled = !deletionSubmitting,
                                variant = AurevaButtonVariant.DESTRUCTIVE,
                                size = AurevaButtonSize.MEDIUM,
                                modifier = Modifier.fillMaxWidth(),
                                testTag = "delete_account_submit_button"
                            )
                        }
                    }
                }
                item {
                    AurevaButton(
                        text = "Sign Out",
                        onClick = { showDeleteScreenSignOutConfirm = true },
                        variant = AurevaButtonVariant.OUTLINE,
                        size = AurevaButtonSize.MEDIUM,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }

            FinoraRoutes.SETTINGS_HELP -> {
                item { EditorialPageHeader(title = "Help & Support", subtitle = "Quick answers for everyday FINORA use", eyebrow = "SETTINGS", onBack = onBack) }
                item {
                    EditorialLedgerSection {
                        EditorialListRow("Why does my balance say 'Not set up'?", "FINORA starts cleanly with zero fake balances. Add your first bank, cash, or wallet account to start tracking.")
                        EditorialListRow("Why don't Transfers count as Expenses?", "Moving money between your own accounts changes where money sits, not your real income or spending.")
                        EditorialListRow("How do I change themes or sound?", "Open Settings > Appearance to pick from 15 luxury themes in Light or Dark mode, or Settings > Sound & Haptics to customize feedback.", showBottomDivider = false)
                    }
                }
            }

            FinoraRoutes.SETTINGS_ABOUT -> {
                item { EditorialPageHeader(title = "About FINORA", subtitle = BrandConfig.TAGLINE_EN, eyebrow = "SETTINGS", onBack = onBack) }
                item {
                    EditorialLedgerSection {
                        Column(
                            modifier = Modifier.padding(AurevaSpacing.lg),
                            verticalArrangement = Arrangement.spacedBy(AurevaSpacing.sm)
                        ) {
                            FinoraWordmarkLockup(showTagline = true, iconSize = 44.dp)
                            Spacer(modifier = Modifier.height(AurevaSpacing.xs))
                            Text(
                                text = "Version ${BrandConfig.APP_VERSION_LABEL}",
                                style = MaterialTheme.typography.titleSmall,
                                color = extended.textPrimary
                            )
                            Text(
                                text = "FINORA brings Personal Finance, Family Budgeting, Business Bookkeeping, and Digital Udhar Khata together in one clean, reliable money app.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = extended.textSecondary
                            )
                        }
                    }
                }
            }
        }
    }
}
