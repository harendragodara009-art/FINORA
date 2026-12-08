package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.AccountCircle
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Email
import com.example.ui.icons.Gavel
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Person
import com.example.ui.icons.PersonAdd
import com.example.ui.icons.Shield
import com.example.ui.icons.Visibility
import com.example.ui.icons.VisibilityOff
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.credentials.CredentialManager
import com.example.core.config.BrandConfig
import com.example.core.feedback.FinoraFeedbackEvent
import com.example.core.feedback.LocalFinoraFeedback
import com.example.core.firebase.EmailAuthResult
import com.example.core.firebase.FinoraEmailAuthService
import com.example.core.firebase.attemptAutoSignIn
import com.example.core.firebase.onGoogleSignInClicked
import com.example.core.validation.FinoraFormValidator
import com.example.ui.components.AurevaButton
import com.example.ui.components.AurevaButtonSize
import com.example.ui.components.AurevaButtonVariant
import com.example.ui.components.AurevaModalDialog
import com.example.ui.components.AurevaTextField
import com.example.ui.components.EditorialLedgerSection
import com.example.ui.components.EditorialListRow
import com.example.ui.components.FinoraGradientHeroCard
import com.example.ui.components.FinoraWordmarkLockup
import com.example.ui.components.NoticeBanner
import com.example.ui.components.StatusPillTone
import com.example.ui.tokens.AurevaMotion
import com.example.ui.tokens.AurevaRadii
import com.example.ui.tokens.AurevaSpacing
import com.example.ui.tokens.LocalAurevaColors
import com.example.ui.tokens.LocalReducedMotion
import kotlinx.coroutines.launch

private enum class AuthFlowMode {
    EXISTING_SIGN_IN,
    NEW_CREATE_ACCOUNT
}

/**
 * CONSUMER AUTHENTICATION SCREEN
 * Clear, unambiguous split between:
 *  - Existing Users: Sign In (Google Sign-In + Email/Password + Forgot Password)
 *  - New Users: Dedicated Create New Account flow (Full Name, Email, Password, Confirm Password, Google Sign-Up)
 * with mandatory per-field red validation and zero silent auth failures.
 */
@Composable
fun FinoraAuthScreen(
    onReplayWelcome: (() -> Unit)? = null,
    onAuthSuccess: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val extended = LocalAurevaColors.current
    val reducedMotion = LocalReducedMotion.current
    val feedback = LocalFinoraFeedback.current
    val credentialManager = remember(context) { CredentialManager.create(context) }

    var authMode by rememberSaveable { mutableStateOf(AuthFlowMode.EXISTING_SIGN_IN) }
    var isGoogleSigningIn by remember { mutableStateOf(false) }
    var isEmailSubmitting by remember { mutableStateOf(false) }
    var isCheckingSession by remember { mutableStateOf(true) }
    var authError by remember { mutableStateOf<String?>(null) }
    var authSuccessBanner by remember { mutableStateOf<String?>(null) }

    var fullNameInput by rememberSaveable { mutableStateOf("") }
    var emailInput by rememberSaveable { mutableStateOf("") }
    var passwordInput by remember { mutableStateOf("") }
    var confirmPasswordInput by remember { mutableStateOf("") }
    var passwordVisible by remember { mutableStateOf(false) }
    var confirmPasswordVisible by remember { mutableStateOf(false) }

    var fullNameError by remember { mutableStateOf<String?>(null) }
    var emailError by remember { mutableStateOf<String?>(null) }
    var passwordError by remember { mutableStateOf<String?>(null) }
    var confirmPasswordError by remember { mutableStateOf<String?>(null) }

    var showForgotPasswordDialog by remember { mutableStateOf(false) }
    var resetEmailInput by remember { mutableStateOf("") }
    var resetSubmitting by remember { mutableStateOf(false) }
    var resetError by remember { mutableStateOf<String?>(null) }

    var showPrivacyDialog by remember { mutableStateOf(false) }
    var showTermsDialog by remember { mutableStateOf(false) }

    fun clearFieldErrors() {
        fullNameError = null
        emailError = null
        passwordError = null
        confirmPasswordError = null
        authError = null
    }

    BackHandler(enabled = authMode == AuthFlowMode.NEW_CREATE_ACCOUNT && !isEmailSubmitting && !isGoogleSigningIn) {
        clearFieldErrors()
        authMode = AuthFlowMode.EXISTING_SIGN_IN
    }

    LaunchedEffect(Unit) {
        attemptAutoSignIn(
            context = context,
            credentialManager = credentialManager,
            onAuthSuccess = {
                isCheckingSession = false
                onAuthSuccess()
            },
            onUnauthenticated = {
                isCheckingSession = false
            },
            scope = scope
        )
    }

    if (showForgotPasswordDialog) {
        AurevaModalDialog(
            title = "Reset Password",
            subtitle = "We'll send a secure reset link to your email",
            icon = Icons.Rounded.Lock,
            onDismiss = { if (!resetSubmitting) showForgotPasswordDialog = false },
            primaryActionLabel = if (resetSubmitting) "Sending..." else "Send Reset Link",
            onPrimaryAction = {
                if (resetSubmitting) return@AurevaModalDialog
                val validation = FinoraFormValidator.validateSignInForm(resetEmailInput, "placeholder")
                if (validation.emailError != null) {
                    resetError = validation.emailError
                    return@AurevaModalDialog
                }
                resetError = null
                resetSubmitting = true
                scope.launch {
                    when (val result = FinoraEmailAuthService.sendPasswordReset(resetEmailInput)) {
                        EmailAuthResult.Success -> {
                            resetSubmitting = false
                            showForgotPasswordDialog = false
                            feedback.trigger(FinoraFeedbackEvent.SAVE_SUCCESS)
                            authSuccessBanner = "Password reset link sent to ${resetEmailInput.trim()}. Check your inbox and spam folder."
                        }
                        is EmailAuthResult.Error -> {
                            resetSubmitting = false
                            feedback.trigger(FinoraFeedbackEvent.ERROR)
                            resetError = result.message
                        }
                    }
                }
            },
            secondaryActionLabel = "Cancel",
            onSecondaryAction = { if (!resetSubmitting) showForgotPasswordDialog = false }
        ) {
            AurevaTextField(
                value = resetEmailInput,
                onValueChange = { resetEmailInput = it; resetError = null },
                label = "Account Email *",
                placeholder = "name@example.com",
                leadingIcon = Icons.Rounded.Email,
                errorText = resetError,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                testTag = "forgot_password_email_input"
            )
        }
    }

    if (showPrivacyDialog) {
        AurevaModalDialog(
            title = "FINORA Privacy Policy",
            subtitle = "Your money data belongs strictly to you",
            icon = Icons.Rounded.Shield,
            onDismiss = { showPrivacyDialog = false },
            primaryActionLabel = "Close",
            onPrimaryAction = { showPrivacyDialog = false }
        ) {
            Text(
                text = "FINORA stores only the financial records you choose to enter inside your private Personal, Family, or Business workspaces. We never ask for bank passwords, Aadhaar, PAN, Date of Birth, SMS messages, or bulk upload your phonebook. Passwords are handled strictly by Firebase Authentication and never stored or logged in plaintext.",
                style = MaterialTheme.typography.bodyMedium,
                color = extended.textSecondary
            )
        }
    }

    if (showTermsDialog) {
        AurevaModalDialog(
            title = "FINORA Terms of Service",
            subtitle = "Personal, Family & Business bookkeeping",
            icon = Icons.Rounded.Gavel,
            onDismiss = { showTermsDialog = false },
            primaryActionLabel = "Close",
            onPrimaryAction = { showTermsDialog = false }
        ) {
            Text(
                text = "FINORA helps you organize personal finances, family budgets, business records, and Udhar Khata ledgers. GST fields help format business invoices, and you retain full control to export or delete your data anytime.",
                style = MaterialTheme.typography.bodyMedium,
                color = extended.textSecondary
            )
        }
    }

    val isBusy = isGoogleSigningIn || isEmailSubmitting

    fun triggerGoogleAuth() {
        authError = null
        authSuccessBanner = null
        isGoogleSigningIn = true
        onGoogleSignInClicked(
            context = context,
            credentialManager = credentialManager,
            onAuthSuccess = {
                isGoogleSigningIn = false
                feedback.trigger(FinoraFeedbackEvent.COMPLETION)
                onAuthSuccess()
            },
            onAuthError = { message ->
                isGoogleSigningIn = false
                feedback.trigger(FinoraFeedbackEvent.ERROR)
                authError = message
            },
            scope = scope,
            onAuthCancelled = {
                isGoogleSigningIn = false
            }
        )
    }

    fun submitEmailAuth() {
        if (isBusy) return
        authError = null
        authSuccessBanner = null

        if (authMode == AuthFlowMode.EXISTING_SIGN_IN) {
            val validation = FinoraFormValidator.validateSignInForm(emailInput, passwordInput)
            emailError = validation.emailError
            passwordError = validation.passwordError
            if (!validation.isValid) {
                feedback.trigger(FinoraFeedbackEvent.ERROR)
                return
            }
            isEmailSubmitting = true
            scope.launch {
                val result = FinoraEmailAuthService.signInWithEmailPassword(emailInput, passwordInput)
                isEmailSubmitting = false
                when (result) {
                    EmailAuthResult.Success -> {
                        passwordInput = ""
                        feedback.trigger(FinoraFeedbackEvent.COMPLETION)
                        onAuthSuccess()
                    }
                    is EmailAuthResult.Error -> {
                        feedback.trigger(FinoraFeedbackEvent.ERROR)
                        authError = result.message
                    }
                }
            }
        } else {
            val validation = FinoraFormValidator.validateRegistrationForm(
                fullName = fullNameInput,
                email = emailInput,
                password = passwordInput,
                confirmPassword = confirmPasswordInput
            )
            fullNameError = validation.fullNameError
            emailError = validation.emailError
            passwordError = validation.passwordError
            confirmPasswordError = validation.confirmPasswordError
            if (!validation.isValid) {
                feedback.trigger(FinoraFeedbackEvent.ERROR)
                return
            }
            isEmailSubmitting = true
            scope.launch {
                val result = FinoraEmailAuthService.registerWithEmailPassword(
                    email = emailInput,
                    password = passwordInput,
                    confirmPassword = confirmPasswordInput,
                    displayName = fullNameInput.trim()
                )
                isEmailSubmitting = false
                when (result) {
                    EmailAuthResult.Success -> {
                        passwordInput = ""
                        confirmPasswordInput = ""
                        feedback.trigger(FinoraFeedbackEvent.COMPLETION)
                        onAuthSuccess()
                    }
                    is EmailAuthResult.Error -> {
                        feedback.trigger(FinoraFeedbackEvent.ERROR)
                        authError = result.message
                    }
                }
            }
        }
    }

    Scaffold(
        containerColor = extended.canvasBackground,
        contentWindowInsets = WindowInsets.safeDrawing
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(extended.canvasBackground)
                .padding(innerPadding)
                .imePadding()
                .testTag("finora_auth_screen"),
            contentAlignment = Alignment.TopCenter
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 520.dp)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = AurevaSpacing.lg, vertical = AurevaSpacing.lg),
                verticalArrangement = Arrangement.spacedBy(AurevaSpacing.md)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (authMode == AuthFlowMode.NEW_CREATE_ACCOUNT) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(AurevaSpacing.xs)
                        ) {
                            IconButton(
                                onClick = {
                                    clearFieldErrors()
                                    authMode = AuthFlowMode.EXISTING_SIGN_IN
                                },
                                modifier = Modifier.testTag("auth_back_to_sign_in_button")
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                                    contentDescription = "Back to Sign In",
                                    tint = extended.textPrimary
                                )
                            }
                            FinoraWordmarkLockup(showTagline = false, iconSize = 30.dp)
                        }
                    } else {
                        FinoraWordmarkLockup(showTagline = true, iconSize = 36.dp)
                    }
                    if (onReplayWelcome != null && authMode == AuthFlowMode.EXISTING_SIGN_IN) {
                        TextButton(onClick = onReplayWelcome) {
                            Text("Tour", color = extended.brandEmerald)
                        }
                    }
                }

                FinoraGradientHeroCard {
                    AnimatedContent(
                        targetState = authMode,
                        transitionSpec = {
                            fadeIn(tween(AurevaMotion.duration(180, reducedMotion))) togetherWith
                                fadeOut(tween(AurevaMotion.duration(140, reducedMotion)))
                        },
                        label = "auth_hero_title"
                    ) { mode ->
                        Column {
                            Text(
                                text = if (mode == AuthFlowMode.EXISTING_SIGN_IN) {
                                    "Sign in to FINORA"
                                } else {
                                    "Create your FINORA account"
                                },
                                style = MaterialTheme.typography.headlineMedium,
                                color = extended.heroOnGradient
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = if (mode == AuthFlowMode.EXISTING_SIGN_IN) {
                                    "${BrandConfig.TAGLINE_EN} Existing users can sign in below with Google or Email."
                                } else {
                                    "First time using FINORA? Register your private Personal, Family, Business & Khata workspace."
                                },
                                style = MaterialTheme.typography.bodyMedium,
                                color = extended.heroOnGradient.copy(alpha = 0.86f)
                            )
                        }
                    }
                }

                AnimatedVisibility(visible = !authSuccessBanner.isNullOrBlank()) {
                    NoticeBanner(
                        title = "Check Your Email",
                        message = authSuccessBanner.orEmpty(),
                        icon = Icons.Rounded.CheckCircle,
                        tone = StatusPillTone.EMERALD
                    )
                }

                AnimatedVisibility(visible = !authError.isNullOrBlank()) {
                    NoticeBanner(
                        title = if (authMode == AuthFlowMode.EXISTING_SIGN_IN) "Sign-In Attention" else "Registration Attention",
                        message = authError.orEmpty(),
                        icon = Icons.Rounded.Info,
                        tone = StatusPillTone.DESTRUCTIVE,
                        modifier = Modifier.testTag("auth_error_banner")
                    )
                }

                if (authMode == AuthFlowMode.EXISTING_SIGN_IN) {
                    // ================================================================
                    // SECTION 1 — EXISTING USER (SIGN IN)
                    // ================================================================
                    EditorialLedgerSection(modifier = Modifier.testTag("auth_existing_user_section")) {
                        Column(
                            modifier = Modifier.padding(AurevaSpacing.md),
                            verticalArrangement = Arrangement.spacedBy(AurevaSpacing.sm)
                        ) {
                            Text(
                                text = "EXISTING USER — SIGN IN",
                                style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 1.2.sp),
                                color = extended.brandEmerald
                            )

                            AurevaButton(
                                text = if (isCheckingSession) "Checking Saved Session..." else "Continue with Google",
                                onClick = ::triggerGoogleAuth,
                                variant = AurevaButtonVariant.PRIMARY,
                                size = AurevaButtonSize.LARGE,
                                leadingIcon = Icons.Rounded.AccountCircle,
                                loading = isGoogleSigningIn || isCheckingSession,
                                enabled = !isEmailSubmitting,
                                modifier = Modifier.fillMaxWidth(),
                                testTag = "google_sign_in_button"
                            )

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(AurevaSpacing.sm)
                            ) {
                                HorizontalDivider(
                                    modifier = Modifier.weight(1f),
                                    color = extended.subtleBorder
                                )
                                Text(
                                    text = "or with email",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = extended.textMuted
                                )
                                HorizontalDivider(
                                    modifier = Modifier.weight(1f),
                                    color = extended.subtleBorder
                                )
                            }

                            AurevaTextField(
                                value = emailInput,
                                onValueChange = { emailInput = it; emailError = null; authError = null },
                                label = "Email Address *",
                                placeholder = "name@example.com",
                                leadingIcon = Icons.Rounded.Email,
                                errorText = emailError,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                                testTag = "auth_email_input"
                            )

                            AurevaTextField(
                                value = passwordInput,
                                onValueChange = { passwordInput = it; passwordError = null; authError = null },
                                label = "Password *",
                                placeholder = "Enter your password",
                                leadingIcon = Icons.Rounded.Lock,
                                errorText = passwordError,
                                visualTransformation = if (passwordVisible) VisualTransformation.None else PasswordVisualTransformation(),
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                                trailingContent = {
                                    IconButton(
                                        onClick = { passwordVisible = !passwordVisible },
                                        modifier = Modifier.testTag("auth_password_visibility_toggle")
                                    ) {
                                        Icon(
                                            imageVector = if (passwordVisible) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                            contentDescription = if (passwordVisible) "Hide password" else "Show password",
                                            tint = extended.textSecondary
                                        )
                                    }
                                },
                                testTag = "auth_password_input"
                            )

                            AurevaButton(
                                text = "Sign In",
                                onClick = ::submitEmailAuth,
                                variant = AurevaButtonVariant.SECONDARY,
                                size = AurevaButtonSize.MEDIUM,
                                loading = isEmailSubmitting,
                                enabled = !isBusy,
                                modifier = Modifier.fillMaxWidth(),
                                testTag = "auth_email_submit_button"
                            )

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.End
                            ) {
                                AurevaButton(
                                    text = "Forgot Password?",
                                    onClick = {
                                        resetEmailInput = emailInput.trim()
                                        resetError = null
                                        showForgotPasswordDialog = true
                                    },
                                    variant = AurevaButtonVariant.GHOST,
                                    size = AurevaButtonSize.SMALL,
                                    testTag = "auth_forgot_password_button"
                                )
                            }
                        }
                    }

                    // ================================================================
                    // SECTION 2 — NEW USER (CREATE NEW ACCOUNT)
                    // ================================================================
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("auth_new_user_section"),
                        shape = RoundedCornerShape(AurevaRadii.lg),
                        color = extended.brandEmeraldContainer.copy(alpha = 0.22f),
                        border = BorderStroke(1.25.dp, extended.brandEmerald.copy(alpha = 0.45f))
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(AurevaSpacing.md),
                            verticalArrangement = Arrangement.spacedBy(AurevaSpacing.sm)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(AurevaSpacing.xs)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.PersonAdd,
                                    contentDescription = null,
                                    tint = extended.brandEmerald,
                                    modifier = Modifier.size(20.dp)
                                )
                                Text(
                                    text = "NEW TO FINORA?",
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        letterSpacing = 1.2.sp,
                                        fontWeight = FontWeight.Bold
                                    ),
                                    color = extended.brandEmerald
                                )
                            }
                            Text(
                                text = "First time here? Create a new account to set up your clean Personal, Family, Business, and Digital Khata workspace.",
                                style = MaterialTheme.typography.bodySmall,
                                color = extended.textSecondary
                            )
                            AurevaButton(
                                text = "Create New Account",
                                onClick = {
                                    clearFieldErrors()
                                    authSuccessBanner = null
                                    authMode = AuthFlowMode.NEW_CREATE_ACCOUNT
                                },
                                variant = AurevaButtonVariant.OUTLINE,
                                size = AurevaButtonSize.LARGE,
                                leadingIcon = Icons.Rounded.PersonAdd,
                                enabled = !isGoogleSigningIn && !isEmailSubmitting,
                                modifier = Modifier.fillMaxWidth(),
                                testTag = "auth_open_create_account_button"
                            )
                        }
                    }
                } else {
                    // ================================================================
                    // DEDICATED REGISTRATION SCREEN (NEW USER)
                    // ================================================================
                    EditorialLedgerSection(modifier = Modifier.testTag("auth_create_account_view")) {
                        Column(
                            modifier = Modifier.padding(AurevaSpacing.md),
                            verticalArrangement = Arrangement.spacedBy(AurevaSpacing.sm)
                        ) {
                            Text(
                                text = "NEW USER REGISTRATION",
                                style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 1.2.sp),
                                color = extended.brandEmerald
                            )

                            AurevaButton(
                                text = "Quick Sign Up with Google",
                                onClick = ::triggerGoogleAuth,
                                variant = AurevaButtonVariant.PRIMARY,
                                size = AurevaButtonSize.MEDIUM,
                                leadingIcon = Icons.Rounded.AccountCircle,
                                loading = isGoogleSigningIn,
                                enabled = !isEmailSubmitting && !isCheckingSession,
                                modifier = Modifier.fillMaxWidth(),
                                testTag = "google_sign_in_button"
                            )

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(AurevaSpacing.sm)
                            ) {
                                HorizontalDivider(
                                    modifier = Modifier.weight(1f),
                                    color = extended.subtleBorder
                                )
                                Text(
                                    text = "or register with email",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = extended.textMuted
                                )
                                HorizontalDivider(
                                    modifier = Modifier.weight(1f),
                                    color = extended.subtleBorder
                                )
                            }

                            AurevaTextField(
                                value = fullNameInput,
                                onValueChange = { fullNameInput = it.take(80); fullNameError = null; authError = null },
                                label = "Full Name *",
                                placeholder = "e.g., Priya Sharma",
                                leadingIcon = Icons.Rounded.Person,
                                errorText = fullNameError,
                                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words),
                                testTag = "auth_full_name_input"
                            )

                            AurevaTextField(
                                value = emailInput,
                                onValueChange = { emailInput = it; emailError = null; authError = null },
                                label = "Email Address *",
                                placeholder = "name@example.com",
                                leadingIcon = Icons.Rounded.Email,
                                errorText = emailError,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                                testTag = "auth_email_input"
                            )

                            AurevaTextField(
                                value = passwordInput,
                                onValueChange = { passwordInput = it; passwordError = null; authError = null },
                                label = "Create Password (8+ chars) *",
                                placeholder = "Letters and numbers recommended",
                                leadingIcon = Icons.Rounded.Lock,
                                errorText = passwordError,
                                visualTransformation = if (passwordVisible) VisualTransformation.None else PasswordVisualTransformation(),
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                                trailingContent = {
                                    IconButton(
                                        onClick = { passwordVisible = !passwordVisible },
                                        modifier = Modifier.testTag("auth_password_visibility_toggle")
                                    ) {
                                        Icon(
                                            imageVector = if (passwordVisible) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                            contentDescription = if (passwordVisible) "Hide password" else "Show password",
                                            tint = extended.textSecondary
                                        )
                                    }
                                },
                                testTag = "auth_password_input"
                            )

                            AurevaTextField(
                                value = confirmPasswordInput,
                                onValueChange = { confirmPasswordInput = it; confirmPasswordError = null; authError = null },
                                label = "Confirm Password *",
                                placeholder = "Re-enter password",
                                leadingIcon = Icons.Rounded.Lock,
                                errorText = confirmPasswordError,
                                visualTransformation = if (confirmPasswordVisible) VisualTransformation.None else PasswordVisualTransformation(),
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                                trailingContent = {
                                    IconButton(
                                        onClick = { confirmPasswordVisible = !confirmPasswordVisible },
                                        modifier = Modifier.testTag("auth_confirm_password_visibility_toggle")
                                    ) {
                                        Icon(
                                            imageVector = if (confirmPasswordVisible) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                            contentDescription = if (confirmPasswordVisible) "Hide confirm password" else "Show confirm password",
                                            tint = extended.textSecondary
                                        )
                                    }
                                },
                                testTag = "auth_confirm_password_input"
                            )

                            AurevaButton(
                                text = "Create Account",
                                onClick = ::submitEmailAuth,
                                variant = AurevaButtonVariant.PRIMARY,
                                size = AurevaButtonSize.LARGE,
                                loading = isEmailSubmitting,
                                enabled = !isBusy,
                                modifier = Modifier.fillMaxWidth(),
                                testTag = "auth_email_submit_button"
                            )

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.Center,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "Already have an account?",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = extended.textSecondary
                                )
                                TextButton(
                                    onClick = {
                                        clearFieldErrors()
                                        authMode = AuthFlowMode.EXISTING_SIGN_IN
                                    },
                                    modifier = Modifier.testTag("auth_switch_to_sign_in_button")
                                ) {
                                    Text("Sign In", color = extended.brandEmerald)
                                }
                            }
                        }
                    }
                }

                EditorialLedgerSection {
                    EditorialListRow(
                        title = "Private & Protected",
                        subtitle = "Your financial records stay private and encrypted inside your account.",
                        leadingIcon = Icons.Rounded.Shield
                    )
                    EditorialListRow(
                        title = "Real Data Only",
                        subtitle = "Your workspace starts completely clean with zero fake balances or sample entries.",
                        leadingIcon = Icons.Rounded.Lock,
                        showBottomDivider = false
                    )
                }

                HorizontalDivider(color = extended.subtleBorder.copy(alpha = 0.5f))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TextButton(
                        onClick = { showPrivacyDialog = true },
                        modifier = Modifier.testTag("auth_privacy_policy_button")
                    ) {
                        Text("Privacy Policy", color = extended.textSecondary)
                    }
                    Text("•", color = extended.textMuted)
                    TextButton(
                        onClick = { showTermsDialog = true },
                        modifier = Modifier.testTag("auth_terms_button")
                    ) {
                        Text("Terms of Service", color = extended.textSecondary)
                    }
                }
            }
        }
    }
}
