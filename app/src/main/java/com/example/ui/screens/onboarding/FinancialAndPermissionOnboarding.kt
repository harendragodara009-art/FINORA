package com.example.ui.screens.onboarding

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.CheckCircle
import com.example.ui.icons.ContactPhone
import androidx.compose.material.icons.rounded.Info
import com.example.ui.icons.NotificationsActive
import androidx.compose.material.icons.rounded.Settings
import com.example.ui.icons.Shield
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.example.core.contacts.DeviceContactParser
import com.example.core.firebase.ContactImportSource
import com.example.core.firebase.ContactRelationship
import com.example.core.firebase.FinancialProfileOnboardingDoc
import com.example.core.notifications.NotificationCategory
import com.example.core.preferences.UserUiPreferences
import com.example.ui.components.AurevaButton
import com.example.ui.components.AurevaButtonSize
import com.example.ui.components.AurevaButtonVariant
import com.example.ui.components.EditorialLedgerSection
import com.example.ui.components.NoticeBanner
import com.example.ui.components.StatusPill
import com.example.ui.components.StatusPillTone
import com.example.ui.tokens.AurevaMotion
import com.example.ui.tokens.AurevaSpacing
import com.example.ui.tokens.LocalAurevaColors
import com.example.ui.tokens.LocalReducedMotion

/**
 * OPTIONAL PROGRESSIVE FINANCIAL PREFERENCES — ONE QUESTION PER SCREEN
 * Step 1: Optional monthly income range (skippable, never mandatory)
 * Step 2: Optional occupation / role (skippable)
 * Step 3: Optional financial goals & alert preferences (skippable)
 *
 * Never creates fake accounts, fake balances, or sample transactions.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun FinancialProfileSetupScreen(
    userId: String,
    primaryCurrency: String,
    onSaveProfile: (FinancialProfileOnboardingDoc, (String?) -> Unit) -> Unit,
    onSkip: () -> Unit
) {
    val extended = LocalAurevaColors.current
    val reducedMotion = LocalReducedMotion.current
    var stepIndex by remember { mutableIntStateOf(0) } // 0=Income Range, 1=Occupation, 2=Goals & Preferences
    var saving by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    var incomeRange by remember { mutableStateOf<String?>(null) }
    var occupation by remember { mutableStateOf<String?>(null) }
    var selectedGoals by remember { mutableStateOf(setOf<String>()) }
    var budgetAlertsEnabled by remember { mutableStateOf(true) }
    var remindersEnabled by remember { mutableStateOf(true) }

    val totalSteps = 3
    val progress = (stepIndex + 1).toFloat() / totalSteps.toFloat()

    val saveAndProceed: () -> Unit = {
        saving = true
        val doc = FinancialProfileOnboardingDoc(
            userId = userId,
            incomeSources = listOfNotNull(occupation),
            incomeRange = incomeRange,
            selectedGoals = selectedGoals.toList(),
            reportingCurrency = primaryCurrency,
            budgetAlertsEnabled = budgetAlertsEnabled,
            remindersEnabled = remindersEnabled,
            skippedQuestionnaire = false
        )
        onSaveProfile(doc) { err ->
            saving = false
            errorMessage = err
        }
    }

    Scaffold(
        containerColor = extended.canvasBackground,
        contentWindowInsets = WindowInsets.safeDrawing
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .testTag("financial_profile_setup_screen"),
            contentAlignment = Alignment.TopCenter
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 560.dp)
                    .padding(horizontal = AurevaSpacing.lg, vertical = AurevaSpacing.md),
                verticalArrangement = Arrangement.SpaceBetween
            ) {
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(AurevaSpacing.md)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "OPTIONAL PREFERENCES • ${stepIndex + 1} OF $totalSteps",
                            style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 1.2.sp),
                            color = extended.brandEmerald
                        )
                        AurevaButton(
                            text = "Skip All",
                            onClick = onSkip,
                            variant = AurevaButtonVariant.GHOST,
                            size = AurevaButtonSize.SMALL,
                            testTag = "financial_setup_skip_button"
                        )
                    }

                    LinearProgressIndicator(
                        progress = { progress },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(6.dp)
                            .clip(RoundedCornerShape(3.dp)),
                        color = extended.brandEmerald,
                        trackColor = extended.elevatedSurface
                    )

                    if (!errorMessage.isNullOrBlank()) {
                        NoticeBanner(
                            title = "Save Notice",
                            message = errorMessage.orEmpty(),
                            icon = Icons.Rounded.Info,
                            tone = StatusPillTone.DESTRUCTIVE
                        )
                    }

                    AnimatedContent(
                        targetState = stepIndex,
                        transitionSpec = {
                            val dur = AurevaMotion.duration(220, reducedMotion)
                            val forward = targetState >= initialState
                            (slideInHorizontally(tween(dur)) { if (forward) it / 4 else -it / 4 } + fadeIn(tween(dur))) togetherWith
                                (slideOutHorizontally(tween(dur)) { if (forward) -it / 4 else it / 4 } + fadeOut(tween(dur)))
                        },
                        label = "financial_onboarding_step"
                    ) { step ->
                        Column(verticalArrangement = Arrangement.spacedBy(AurevaSpacing.md)) {
                            when (step) {
                                0 -> {
                                    Text(
                                        text = "Approximate monthly income range?",
                                        style = MaterialTheme.typography.headlineMedium,
                                        color = extended.textPrimary
                                    )
                                    Text(
                                        text = "Completely optional — only helps tailor budgeting tips. Never creates fake balances or income entries.",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = extended.textSecondary
                                    )
                                    listOf(
                                        "Under 25k" to "Budget-focused monthly planning",
                                        "25k–75k" to "Balanced everyday expense & savings tracking",
                                        "75k–1.5L" to "Multi-account cashflow & goals",
                                        "1.5L+" to "Comprehensive household or business wealth",
                                        "Prefer not to say" to "Skip income range altogether"
                                    ).forEach { (label, sub) ->
                                        OnboardingLargeChoiceCard(
                                            title = label,
                                            subtitle = sub,
                                            selected = incomeRange == label,
                                            onClick = { incomeRange = label }
                                        )
                                    }
                                }

                                1 -> {
                                    Text(
                                        text = "What best describes your work?",
                                        style = MaterialTheme.typography.headlineMedium,
                                        color = extended.textPrimary
                                    )
                                    Text(
                                        text = "Optional — helps highlight relevant tools like Business invoicing or Salary tracking.",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = extended.textSecondary
                                    )
                                    listOf(
                                        "Salaried Professional" to "Monthly salary, EMIs, and personal savings",
                                        "Business Owner / Shopkeeper" to "Sales, suppliers, GST invoices & Udhar Khata",
                                        "Freelancer / Consultant" to "Project income & irregular cashflow",
                                        "Homemaker / Family Manager" to "Household bills, groceries & shared budgets",
                                        "Student / Other" to "Allowance, daily expenses & simple goals"
                                    ).forEach { (role, sub) ->
                                        OnboardingLargeChoiceCard(
                                            title = role,
                                            subtitle = sub,
                                            selected = occupation == role,
                                            onClick = { occupation = role }
                                        )
                                    }
                                }

                                else -> {
                                    Text(
                                        text = "What are your top financial goals?",
                                        style = MaterialTheme.typography.headlineMedium,
                                        color = extended.textPrimary
                                    )
                                    Text(
                                        text = "Pick as many as you like, or continue right away.",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = extended.textSecondary
                                    )
                                    MultiSelectChips(
                                        options = listOf(
                                            "Save More",
                                            "Control Spending",
                                            "Emergency Fund",
                                            "Pay Off Debt",
                                            "Family Budgeting",
                                            "Business Books",
                                            "Udhar Khata Tracking"
                                        ),
                                        selected = selectedGoals,
                                        onToggle = { selectedGoals = toggleSet(selectedGoals, it) }
                                    )
                                    EditorialLedgerSection {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(AurevaSpacing.md),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text("Budget Warning Alerts", style = MaterialTheme.typography.titleSmall, color = extended.textPrimary)
                                                Text("Notify when spending approaches a category limit", style = MaterialTheme.typography.bodySmall, color = extended.textSecondary)
                                            }
                                            Switch(checked = budgetAlertsEnabled, onCheckedChange = { budgetAlertsEnabled = it })
                                        }
                                        HorizontalDivider(color = extended.subtleBorder)
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(AurevaSpacing.md),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text("Bill & Udhar Reminders", style = MaterialTheme.typography.titleSmall, color = extended.textPrimary)
                                                Text("Keep upcoming bills and Khata follow-ups visible", style = MaterialTheme.typography.bodySmall, color = extended.textSecondary)
                                            }
                                            Switch(checked = remindersEnabled, onCheckedChange = { remindersEnabled = it })
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(AurevaSpacing.md))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(AurevaSpacing.sm)
                ) {
                    if (stepIndex > 0) {
                        AurevaButton(
                            text = "Back",
                            onClick = { stepIndex-- },
                            variant = AurevaButtonVariant.OUTLINE,
                            size = AurevaButtonSize.LARGE,
                            leadingIcon = Icons.AutoMirrored.Rounded.ArrowBack,
                            modifier = Modifier.weight(0.42f)
                        )
                    }
                    AurevaButton(
                        text = if (stepIndex < totalSteps - 1) "Continue" else "Save Preferences",
                        onClick = {
                            if (stepIndex < totalSteps - 1) stepIndex++
                            else saveAndProceed()
                        },
                        loading = saving,
                        variant = AurevaButtonVariant.PRIMARY,
                        size = AurevaButtonSize.LARGE,
                        trailingIcon = Icons.AutoMirrored.Rounded.ArrowForward,
                        modifier = Modifier.weight(1f),
                        testTag = "financial_setup_next_button"
                    )
                }
            }
        }
    }
}

/**
 * SEPARATE INDIVIDUAL PERMISSION FLOW
 * Requests genuinely required permissions ONE AT A TIME on their own small, focused screens:
 * - Step 1: Contacts (READ_CONTACTS) strictly for local Khata search & autofill (never bulk-uploaded).
 * - Step 2: Notifications (POST_NOTIFICATIONS on Android 13+) for bill & Khata reminders.
 *
 * Uses REAL Android runtime permission APIs (ActivityResultContracts.RequestPermission),
 * never shows fake system popups, never re-prompts after denial, never blocks app usage,
 * and explains how to enable a denied permission later in Android Settings.
 */
@Composable
fun PermissionSetupScreen(
    preferences: UserUiPreferences,
    onToggleNotification: (NotificationCategory, Boolean) -> Unit,
    onToggleLockScreenRedaction: (Boolean) -> Unit,
    onImportApprovedContact: (String, String, String?, ContactImportSource, ContactRelationship, (String?) -> Unit) -> Unit,
    onFinishOnboarding: () -> Unit
) {
    val extended = LocalAurevaColors.current
    val reducedMotion = LocalReducedMotion.current
    val context = LocalContext.current

    var permissionStep by remember { mutableIntStateOf(0) } // 0 = Contacts, 1 = Notifications

    var contactsGranted by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CONTACTS) == PackageManager.PERMISSION_GRANTED
        )
    }
    var contactsDeniedOnce by remember { mutableStateOf(false) }

    val contactsPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        contactsGranted = granted
        if (granted) {
            permissionStep = 1
        } else {
            contactsDeniedOnce = true
        }
    }

    val needsRuntimeNotifications = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
    var notificationGranted by remember {
        mutableStateOf(
            if (needsRuntimeNotifications) {
                ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
            } else true
        )
    }
    var notificationsDeniedOnce by remember { mutableStateOf(false) }

    val notificationLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        notificationGranted = granted
        if (granted) {
            onFinishOnboarding()
        } else {
            notificationsDeniedOnce = true
        }
    }

    val openAppSettings: () -> Unit = {
        runCatching {
            val intent = Intent(
                Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                Uri.fromParts("package", context.packageName, null)
            )
            context.startActivity(intent)
        }
    }

    Scaffold(
        containerColor = extended.canvasBackground,
        contentWindowInsets = WindowInsets.safeDrawing
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .testTag("permission_setup_screen"),
            contentAlignment = Alignment.TopCenter
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 560.dp)
                    .padding(horizontal = AurevaSpacing.lg, vertical = AurevaSpacing.md),
                verticalArrangement = Arrangement.SpaceBetween
            ) {
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(AurevaSpacing.md)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "PERMISSION ${permissionStep + 1} OF 2 • OPTIONAL",
                            style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 1.2.sp),
                            color = extended.brandEmerald
                        )
                        StatusPill(
                            text = if ((permissionStep == 0 && contactsGranted) || (permissionStep == 1 && notificationGranted)) "ALLOWED" else "OPTIONAL",
                            tone = if ((permissionStep == 0 && contactsGranted) || (permissionStep == 1 && notificationGranted)) StatusPillTone.EMERALD else StatusPillTone.GOLD
                        )
                    }

                    LinearProgressIndicator(
                        progress = { (permissionStep + 1) / 2f },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(6.dp)
                            .clip(RoundedCornerShape(3.dp)),
                        color = extended.brandEmerald,
                        trackColor = extended.elevatedSurface
                    )

                    AnimatedContent(
                        targetState = permissionStep,
                        transitionSpec = {
                            val dur = AurevaMotion.duration(220, reducedMotion)
                            (slideInHorizontally(tween(dur)) { it / 4 } + fadeIn(tween(dur))) togetherWith
                                (slideOutHorizontally(tween(dur)) { -it / 4 } + fadeOut(tween(dur)))
                        },
                        label = "permission_single_step"
                    ) { step ->
                        if (step == 0) {
                            // STEP 1: CONTACTS ONLY (READ_CONTACTS)
                            Column(
                                modifier = Modifier.testTag("permission_step_contacts"),
                                verticalArrangement = Arrangement.spacedBy(AurevaSpacing.md)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(64.dp)
                                        .clip(CircleShape)
                                        .background(extended.brandEmeraldContainer),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.ContactPhone,
                                        contentDescription = "Contacts permission",
                                        tint = extended.brandEmerald,
                                        modifier = Modifier.size(32.dp)
                                    )
                                }

                                Text(
                                    text = "Find people faster in Khata",
                                    style = MaterialTheme.typography.headlineMedium,
                                    color = extended.textPrimary
                                )
                                Text(
                                    text = DeviceContactParser.PERMISSION_RATIONALE,
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = extended.textSecondary
                                )

                                EditorialLedgerSection {
                                    Column(
                                        modifier = Modifier.padding(AurevaSpacing.md),
                                        verticalArrangement = Arrangement.spacedBy(AurevaSpacing.xs)
                                    ) {
                                        Text("Privacy Guarantee", style = MaterialTheme.typography.titleSmall, color = extended.textPrimary)
                                        Text(
                                            text = "• Your address book stays strictly on your phone.\n• FINORA never uploads your full contact list to the cloud.\n• Only a person you explicitly add to Khata is saved to your workspace.\n• If you skip, you can still add people manually anytime.",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = extended.textSecondary
                                        )
                                    }
                                }

                                if (contactsDeniedOnce && !contactsGranted) {
                                    NoticeBanner(
                                        title = "Contacts Permission Skipped",
                                        message = "No problem! You can add Khata people manually, or enable Contacts later from Settings → Contacts or Android App Settings.",
                                        icon = Icons.Rounded.Info,
                                        tone = StatusPillTone.GOLD
                                    )
                                }
                            }
                        } else {
                            // STEP 2: NOTIFICATIONS ONLY (POST_NOTIFICATIONS)
                            Column(
                                modifier = Modifier.testTag("permission_step_notifications"),
                                verticalArrangement = Arrangement.spacedBy(AurevaSpacing.md)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(64.dp)
                                        .clip(CircleShape)
                                        .background(extended.brandGoldContainer),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.NotificationsActive,
                                        contentDescription = "Notifications permission",
                                        tint = extended.brandGoldInk,
                                        modifier = Modifier.size(32.dp)
                                    )
                                }

                                Text(
                                    text = "Stay on top of bills & reminders",
                                    style = MaterialTheme.typography.headlineMedium,
                                    color = extended.textPrimary
                                )
                                Text(
                                    text = "Allow FINORA to send timely bill due alerts, budget warnings, and polite Khata settlement reminders.",
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = extended.textSecondary
                                )

                                EditorialLedgerSection {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(AurevaSpacing.md),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text("Hide amounts on lock screen", style = MaterialTheme.typography.titleSmall, color = extended.textPrimary)
                                            Text("Keeps ₹ balances private when your phone is locked", style = MaterialTheme.typography.bodySmall, color = extended.textSecondary)
                                        }
                                        Switch(
                                            checked = preferences.hideLockScreenAmounts,
                                            onCheckedChange = onToggleLockScreenRedaction
                                        )
                                    }
                                }

                                if (notificationsDeniedOnce && !notificationGranted) {
                                    NoticeBanner(
                                        title = "Notifications Off",
                                        message = "You can still use every FINORA feature. Enable notifications anytime in Android App Settings → Notifications.",
                                        icon = Icons.Rounded.Info,
                                        tone = StatusPillTone.GOLD
                                    )
                                }
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(AurevaSpacing.md))

                // Clear bottom action buttons for the single active permission step
                Column(verticalArrangement = Arrangement.spacedBy(AurevaSpacing.xs)) {
                    if (permissionStep == 0) {
                        if (!contactsGranted && !contactsDeniedOnce) {
                            AurevaButton(
                                text = "Continue & Allow Contacts",
                                onClick = { contactsPermissionLauncher.launch(Manifest.permission.READ_CONTACTS) },
                                variant = AurevaButtonVariant.PRIMARY,
                                size = AurevaButtonSize.LARGE,
                                leadingIcon = Icons.Rounded.ContactPhone,
                                modifier = Modifier.fillMaxWidth(),
                                testTag = "onboarding_request_contacts_button"
                            )
                        } else if (contactsDeniedOnce && !contactsGranted) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(AurevaSpacing.sm)
                            ) {
                                AurevaButton(
                                    text = "App Settings",
                                    onClick = openAppSettings,
                                    variant = AurevaButtonVariant.OUTLINE,
                                    size = AurevaButtonSize.MEDIUM,
                                    leadingIcon = Icons.Rounded.Settings,
                                    modifier = Modifier.weight(1f)
                                )
                                AurevaButton(
                                    text = "Next Step",
                                    onClick = { permissionStep = 1 },
                                    variant = AurevaButtonVariant.PRIMARY,
                                    size = AurevaButtonSize.MEDIUM,
                                    modifier = Modifier.weight(1f),
                                    testTag = "permission_contacts_continue_button"
                                )
                            }
                        } else {
                            AurevaButton(
                                text = "Continue",
                                onClick = { permissionStep = 1 },
                                variant = AurevaButtonVariant.PRIMARY,
                                size = AurevaButtonSize.LARGE,
                                leadingIcon = Icons.Rounded.CheckCircle,
                                modifier = Modifier.fillMaxWidth(),
                                testTag = "permission_contacts_continue_button"
                            )
                        }
                        if (!contactsDeniedOnce) {
                            AurevaButton(
                                text = "Not Now",
                                onClick = { permissionStep = 1 },
                                variant = AurevaButtonVariant.GHOST,
                                size = AurevaButtonSize.SMALL,
                                modifier = Modifier.fillMaxWidth(),
                                testTag = "permission_contacts_skip_button"
                            )
                        }
                    } else {
                        if (!notificationGranted && needsRuntimeNotifications && !notificationsDeniedOnce) {
                            AurevaButton(
                                text = "Continue & Allow Notifications",
                                onClick = { notificationLauncher.launch(Manifest.permission.POST_NOTIFICATIONS) },
                                variant = AurevaButtonVariant.PRIMARY,
                                size = AurevaButtonSize.LARGE,
                                leadingIcon = Icons.Rounded.NotificationsActive,
                                modifier = Modifier.fillMaxWidth(),
                                testTag = "onboarding_request_notifications_button"
                            )
                        } else {
                            AurevaButton(
                                text = "Finish & Open FINORA",
                                onClick = onFinishOnboarding,
                                variant = AurevaButtonVariant.PRIMARY,
                                size = AurevaButtonSize.LARGE,
                                leadingIcon = Icons.Rounded.Shield,
                                modifier = Modifier.fillMaxWidth(),
                                testTag = "finish_onboarding_button"
                            )
                        }
                        if (notificationsDeniedOnce && !notificationGranted) {
                            AurevaButton(
                                text = "Open Android Settings",
                                onClick = openAppSettings,
                                variant = AurevaButtonVariant.OUTLINE,
                                size = AurevaButtonSize.SMALL,
                                leadingIcon = Icons.Rounded.Settings,
                                modifier = Modifier.fillMaxWidth()
                            )
                        } else if (!notificationGranted && needsRuntimeNotifications) {
                            AurevaButton(
                                text = "Not Now — Open FINORA",
                                onClick = onFinishOnboarding,
                                variant = AurevaButtonVariant.GHOST,
                                size = AurevaButtonSize.SMALL,
                                modifier = Modifier.fillMaxWidth(),
                                testTag = "finish_onboarding_button"
                            )
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MultiSelectChips(
    options: List<String>,
    selected: Set<String>,
    onToggle: (String) -> Unit
) {
    val extended = LocalAurevaColors.current
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(AurevaSpacing.xs),
        verticalArrangement = Arrangement.spacedBy(AurevaSpacing.xs)
    ) {
        options.forEach { option ->
            val isSelected = option in selected
            FilterChip(
                selected = isSelected,
                onClick = { onToggle(option) },
                label = { Text(option, style = MaterialTheme.typography.labelMedium) },
                colors = FilterChipDefaults.filterChipColors(
                    selectedContainerColor = extended.brandEmeraldContainer,
                    selectedLabelColor = extended.brandEmerald
                )
            )
        }
    }
}

private fun toggleSet(current: Set<String>, item: String): Set<String> =
    if (item in current) current - item else current + item
