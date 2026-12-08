package com.example.ui.screens.security

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.CheckCircle
import com.example.ui.icons.Fingerprint
import com.example.ui.icons.Key
import androidx.compose.material.icons.rounded.Lock
import com.example.ui.icons.LockOpen
import com.example.ui.icons.PhonelinkLock
import com.example.ui.icons.Shield
import com.example.ui.icons.Timer
import com.example.ui.icons.VerifiedUser
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.credentials.CredentialManager
import androidx.fragment.app.FragmentActivity
import com.example.core.feedback.FinoraFeedbackEvent
import com.example.core.feedback.LocalFinoraFeedback
import com.example.core.firebase.EmailAuthResult
import com.example.core.firebase.FinoraEmailAuthService
import com.example.core.firebase.reauthenticateCurrentUserWithGoogle
import com.example.core.preferences.UserUiPreferences
import com.example.core.security.AutoLockTimeout
import com.example.core.security.BiometricAvailability
import com.example.core.security.FinoraBiometricAuthenticator
import com.example.core.security.FinoraPinVault
import com.example.core.security.PinSetupResult
import com.example.core.security.PinSetupWithRecoveryResult
import com.example.core.security.PinVerifyResult
import com.example.core.security.RecoveryCodeVerifyResult
import com.example.ui.components.AurevaButton
import com.example.ui.components.AurevaButtonSize
import com.example.ui.components.AurevaButtonVariant
import com.example.ui.components.AurevaFilterChips
import com.example.ui.components.AurevaTextField
import com.example.ui.components.EditorialLedgerSection
import com.example.ui.components.EditorialPageHeader
import com.example.ui.components.EditorialSectionHeader
import com.example.ui.components.NoticeBanner
import com.example.ui.components.StatusPill
import com.example.ui.components.StatusPillTone
import com.example.ui.tokens.AurevaControlSize
import com.example.ui.tokens.AurevaMotion
import com.example.ui.tokens.AurevaRadii
import com.example.ui.tokens.AurevaSpacing
import com.example.ui.tokens.LocalAurevaColors
import com.example.ui.tokens.LocalReducedMotion
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private enum class AppLockRecoveryStep {
    NONE,
    VERIFY_IDENTITY,
    CREATE_NEW_PIN,
    SHOW_NEW_RECOVERY_CODE
}

/**
 * Full-screen banking-grade App Lock Gate rendered BEFORE any financial workspace content when
 * App Lock is active.
 * - Auto-invokes Android BiometricPrompt immediately on launch when biometric lock is active.
 * - Falls back cleanly to a redesigned FINORA banking PIN vault screen with gradient depth,
 *   spring PIN dots, tactile numeric keypad, async verification loading indicator, and shake-on-error.
 * - Provides safe in-place Forgot PIN recovery via Firebase account re-authentication or one-time
 *   cryptographic recovery code without deleting any cloud financial records.
 */
@Composable
fun AppLockGateScreen(
    uid: String,
    userEmail: String?,
    biometricEnabled: Boolean,
    pinConfigured: Boolean,
    pinVault: FinoraPinVault,
    onUnlocked: () -> Unit,
    onForgotPinRecoverViaReauth: () -> Unit = {},
    onPinRecoveredAndUnlocked: ((hasPin: Boolean) -> Unit)? = null,
    lockCycleKey: Int = 0,
    autoInvokeOnLaunch: Boolean = true,
    onLaunchBiometricOverride: ((onSuccess: () -> Unit, onCancelled: () -> Unit, onError: (String) -> Unit) -> Unit)? = null,
    onReauthenticateWithPasswordOverride: (suspend (password: String) -> EmailAuthResult)? = null,
    onReauthenticateWithGoogleOverride: ((onSuccess: () -> Unit, onError: (String) -> Unit, onCancelled: () -> Unit) -> Unit)? = null,
    providerOverride: FinoraEmailAuthService.SignedInAccountProviders? = null
) {
    val extended = LocalAurevaColors.current
    val reducedMotion = LocalReducedMotion.current
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val feedback = LocalFinoraFeedback.current
    val scope = rememberCoroutineScope()

    var enteredPin by remember { mutableStateOf("") }
    var statusError by remember { mutableStateOf<String?>(null) }
    var errorShakeCount by remember { mutableIntStateOf(0) }
    var isVerifyingPin by remember { mutableStateOf(false) }
    var lockoutSeconds by remember(uid) { mutableLongStateOf(pinVault.currentLockoutRemainingSeconds(uid)) }
    // Persisted across configuration changes (rotation/fold) per lock cycle so BiometricPrompt never loops
    var autoPromptTriggered by rememberSaveable(uid, biometricEnabled, lockCycleKey) { mutableStateOf(false) }
    var biometricPromptActive by remember(uid, lockCycleKey) { mutableStateOf(false) }

    // Safe in-place recovery state (never deletes cloud financial data)
    var recoveryStep by remember(uid) { mutableStateOf(AppLockRecoveryStep.NONE) }
    var recoveryPassword by remember { mutableStateOf("") }
    var recoveryCodeInput by remember { mutableStateOf("") }
    var recoveryError by remember { mutableStateOf<String?>(null) }
    var recoveryBusy by remember { mutableStateOf(false) }
    var freshlyGeneratedRecoveryCode by remember { mutableStateOf<String?>(null) }

    val biometricAvailability = remember(context) { FinoraBiometricAuthenticator.checkAvailability(context) }
    val canUseBiometric = biometricEnabled && (onLaunchBiometricOverride != null || biometricAvailability.canAuthenticate)
    var usePinFallback by rememberSaveable(uid, canUseBiometric, lockCycleKey) { mutableStateOf(!canUseBiometric) }
    val hasRecoveryCode = remember(uid, recoveryStep) { pinVault.hasRecoveryCode(uid) }

    val accountProviders = remember(uid, userEmail, providerOverride) {
        providerOverride ?: FinoraEmailAuthService.inspectSignedInProviders()
    }
    val effectiveEmail = accountProviders.email ?: userEmail
    val showPasswordReauth = accountProviders.hasPassword || (!accountProviders.hasGoogle && !effectiveEmail.isNullOrBlank())
    val showGoogleReauth = accountProviders.hasGoogle || (!accountProviders.hasPassword)

    fun triggerBiometric() {
        if (biometricPromptActive) return
        statusError = null
        biometricPromptActive = true
        if (onLaunchBiometricOverride != null) {
            onLaunchBiometricOverride(
                {
                    biometricPromptActive = false
                    feedback.trigger(FinoraFeedbackEvent.SAVE_SUCCESS)
                    onUnlocked()
                },
                {
                    biometricPromptActive = false
                    statusError = "Fingerprint verification cancelled. Tap Try Fingerprint Again or choose Use another method."
                },
                { err ->
                    biometricPromptActive = false
                    statusError = err
                    if (pinConfigured && err.contains("locked", ignoreCase = true)) {
                        usePinFallback = true
                    }
                }
            )
            return
        }
        val activity = context as? FragmentActivity
        if (activity == null) {
            biometricPromptActive = false
            statusError = "Biometric dialog unavailable in this window."
            if (pinConfigured) usePinFallback = true
            return
        }
        FinoraBiometricAuthenticator.authenticate(
            activity = activity,
            title = "Unlock FINORA",
            subtitle = "Verify your fingerprint or biometrics to view your finances",
            allowDeviceCredentialFallback = !pinConfigured,
            negativeButtonText = "Use another method",
            onUseAnotherMethod = {
                biometricPromptActive = false
                statusError = null
                usePinFallback = true
            },
            onLockout = { lockoutMsg ->
                biometricPromptActive = false
                statusError = lockoutMsg
                if (pinConfigured) usePinFallback = true
            },
            onSuccess = {
                biometricPromptActive = false
                feedback.trigger(FinoraFeedbackEvent.SAVE_SUCCESS)
                onUnlocked()
            },
            onCancelled = {
                biometricPromptActive = false
                statusError = "Fingerprint verification cancelled. Tap Try Fingerprint Again or choose Use another method."
            },
            onError = { err ->
                biometricPromptActive = false
                statusError = err
            }
        )
    }

    fun submitPinVerification() {
        if (isVerifyingPin || enteredPin.length < 4 || lockoutSeconds > 0L) return
        val candidate = enteredPin
        isVerifyingPin = true
        statusError = null
        scope.launch {
            val res = withContext(Dispatchers.Default) {
                pinVault.verifyPin(uid, candidate)
            }
            isVerifyingPin = false
            when (res) {
                PinVerifyResult.Verified -> {
                    enteredPin = ""
                    statusError = null
                    feedback.trigger(FinoraFeedbackEvent.SAVE_SUCCESS)
                    onUnlocked()
                }
                is PinVerifyResult.Incorrect -> {
                    enteredPin = ""
                    errorShakeCount += 1
                    statusError = "Incorrect PIN. ${res.remainingBeforeLockout} attempt(s) left before cooldown."
                    feedback.trigger(FinoraFeedbackEvent.ERROR)
                }
                is PinVerifyResult.LockedOut -> {
                    enteredPin = ""
                    errorShakeCount += 1
                    lockoutSeconds = res.remainingSeconds
                    statusError = null
                    feedback.trigger(FinoraFeedbackEvent.ERROR)
                }
                PinVerifyResult.NotConfigured -> onUnlocked()
                is PinVerifyResult.VaultError -> {
                    enteredPin = ""
                    errorShakeCount += 1
                    statusError = res.reason
                    feedback.trigger(FinoraFeedbackEvent.ERROR)
                }
            }
        }
    }

    // Countdown timer when rate-limited
    LaunchedEffect(lockoutSeconds) {
        if (lockoutSeconds > 0L) {
            delay(1_000L)
            lockoutSeconds = (lockoutSeconds - 1L).coerceAtLeast(0L)
        }
    }

    // Automatically invoke native AndroidX BiometricPrompt immediately once lifecycle is RESUMED,
    // without requiring an extra tap on "Unlock with fingerprint". Guarded by rememberSaveable so
    // cancellation, backgrounding, or configuration changes never cause a prompt loop.
    LaunchedEffect(autoInvokeOnLaunch, canUseBiometric, usePinFallback, recoveryStep, lockCycleKey) {
        if (!autoInvokeOnLaunch || !canUseBiometric || usePinFallback || autoPromptTriggered || recoveryStep != AppLockRecoveryStep.NONE) {
            return@LaunchedEffect
        }
        lifecycleOwner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            if (!autoPromptTriggered && canUseBiometric && !usePinFallback && recoveryStep == AppLockRecoveryStep.NONE) {
                autoPromptTriggered = true
                if (onLaunchBiometricOverride == null) {
                    delay(60L)
                }
                triggerBiometric()
            }
        }
    }

    // --- SAFE IN-PLACE RECOVERY STEP 3: ONE-TIME RECOVERY CODE DISPLAY ---
    if (recoveryStep == AppLockRecoveryStep.SHOW_NEW_RECOVERY_CODE && !freshlyGeneratedRecoveryCode.isNullOrBlank()) {
        FinoraRecoveryCodeOneTimeScreen(
            recoveryCode = freshlyGeneratedRecoveryCode.orEmpty(),
            title = "New PIN Saved Successfully",
            subtitle = "Your new FINORA PIN is active and all of your accounts, transactions, and Khata records remain completely intact. Store this rotated one-time recovery code safely.",
            confirmLabel = "Unlock FINORA",
            stepBadgeText = "RECOVERY COMPLETE • NEW CODE",
            onConfirmed = {
                freshlyGeneratedRecoveryCode = null
                recoveryStep = AppLockRecoveryStep.NONE
                if (onPinRecoveredAndUnlocked != null) {
                    onPinRecoveredAndUnlocked(true)
                } else {
                    onUnlocked()
                }
            },
            testTag = "app_lock_recovery_new_code_screen"
        )
        return
    }

    // --- SAFE IN-PLACE RECOVERY STEP 2: CREATE NEW PIN ---
    if (recoveryStep == AppLockRecoveryStep.CREATE_NEW_PIN) {
        BackHandler {
            recoveryError = null
            recoveryStep = AppLockRecoveryStep.VERIFY_IDENTITY
        }
        FinoraBankingPinWizard(
            mode = FinoraPinWizardMode.RECOVERY_RESET,
            errorMessage = recoveryError,
            loading = recoveryBusy,
            stepBadgeText = "RESET PIN • STEP 2 OF 2",
            onBack = {
                recoveryError = null
                recoveryStep = AppLockRecoveryStep.VERIFY_IDENTITY
            },
            onSubmitCreateOrReset = { newPin, confirmPin ->
                recoveryBusy = true
                recoveryError = null
                scope.launch {
                    val res = withContext(Dispatchers.Default) {
                        pinVault.resetPinAfterVerifiedRecovery(uid, newPin, confirmPin)
                    }
                    when (res) {
                        is PinSetupWithRecoveryResult.Success -> {
                            recoveryBusy = false
                            lockoutSeconds = 0L
                            enteredPin = ""
                            statusError = null
                            freshlyGeneratedRecoveryCode = res.recoveryCode
                            feedback.trigger(FinoraFeedbackEvent.SAVE_SUCCESS)
                            recoveryStep = AppLockRecoveryStep.SHOW_NEW_RECOVERY_CODE
                        }
                        is PinSetupWithRecoveryResult.Error -> {
                            recoveryBusy = false
                            recoveryError = res.message
                            feedback.trigger(FinoraFeedbackEvent.ERROR)
                        }
                    }
                }
            },
            testTag = "app_lock_recovery_new_pin_wizard"
        )
        return
    }

    // --- SAFE IN-PLACE RECOVERY STEP 1: VERIFY IDENTITY WITHOUT DATA DELETION ---
    if (recoveryStep == AppLockRecoveryStep.VERIFY_IDENTITY) {
        BackHandler(enabled = !recoveryBusy) {
            recoveryError = null
            recoveryPassword = ""
            recoveryCodeInput = ""
            recoveryStep = AppLockRecoveryStep.NONE
        }
        FinoraLockScreenBackdrop(
            modifier = Modifier
                .statusBarsPadding()
                .navigationBarsPadding()
                .imePadding()
                .padding(horizontal = AurevaSpacing.lg, vertical = AurevaSpacing.md)
                .testTag("app_lock_recovery_panel")
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 440.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(AurevaSpacing.md)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(
                        onClick = {
                            if (!recoveryBusy) {
                                recoveryError = null
                                recoveryPassword = ""
                                recoveryCodeInput = ""
                                recoveryStep = AppLockRecoveryStep.NONE
                            }
                        },
                        modifier = Modifier
                            .size(AurevaControlSize.minTouchTarget)
                            .testTag("app_lock_recovery_back_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = "Back to App Lock",
                            tint = extended.textPrimary
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Reset Forgotten PIN",
                            style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                            color = extended.textPrimary
                        )
                        Text(
                            text = "Verify your identity to create a new PIN",
                            style = MaterialTheme.typography.bodySmall,
                            color = extended.textSecondary
                        )
                    }
                }

                NoticeBanner(
                    title = "Zero Financial Data Will Be Deleted",
                    message = "Resetting your App Lock PIN preserves all cloud accounts, transactions, Digital Khata entries, and goals on ${effectiveEmail ?: "your FINORA account"}. Only this device's local encrypted PIN vault is replaced with your new PIN (if the device Keystore key was wiped by OS reset, prior local-only encrypted entries cannot be decrypted).",
                    icon = Icons.Rounded.VerifiedUser,
                    tone = StatusPillTone.EMERALD
                )

                if (lockoutSeconds > 0L) {
                    NoticeBanner(
                        title = "Verification Temporarily Cooled Down",
                        message = "Recovery code attempts are rate-limited for ${lockoutSeconds}s. You can still verify using your signed-in account below.",
                        icon = Icons.Rounded.Warning,
                        tone = StatusPillTone.GOLD
                    )
                }

                if (!recoveryError.isNullOrBlank()) {
                    NoticeBanner(
                        title = "Verification Failed",
                        message = recoveryError.orEmpty(),
                        icon = Icons.Rounded.Warning,
                        tone = StatusPillTone.DESTRUCTIVE
                    )
                }

                // Option A: Real Firebase Account Provider Re-Authentication (Google / Email+Password)
                EditorialLedgerSection {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(AurevaSpacing.md),
                        verticalArrangement = Arrangement.spacedBy(AurevaSpacing.sm)
                    ) {
                        Text(
                            text = "METHOD 1 • VERIFY SIGNED-IN ACCOUNT",
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                            color = extended.brandEmerald
                        )
                        if (!effectiveEmail.isNullOrBlank()) {
                            Text(
                                text = "Signed in as $effectiveEmail",
                                style = MaterialTheme.typography.bodySmall,
                                color = extended.textSecondary
                            )
                        }
                        if (showGoogleReauth) {
                            AurevaButton(
                                text = "Verify with Google Account",
                                onClick = {
                                    recoveryBusy = true
                                    recoveryError = null
                                    if (onReauthenticateWithGoogleOverride != null) {
                                        onReauthenticateWithGoogleOverride(
                                            {
                                                recoveryBusy = false
                                                feedback.trigger(FinoraFeedbackEvent.SAVE_SUCCESS)
                                                recoveryStep = AppLockRecoveryStep.CREATE_NEW_PIN
                                            },
                                            { err ->
                                                recoveryBusy = false
                                                recoveryError = err
                                                feedback.trigger(FinoraFeedbackEvent.ERROR)
                                            },
                                            {
                                                recoveryBusy = false
                                                recoveryError = "Google verification was cancelled. App remains locked."
                                            }
                                        )
                                    } else {
                                        val credManager = CredentialManager.create(context)
                                        reauthenticateCurrentUserWithGoogle(
                                            context = context,
                                            credentialManager = credManager,
                                            onReauthSuccess = {
                                                recoveryBusy = false
                                                feedback.trigger(FinoraFeedbackEvent.SAVE_SUCCESS)
                                                recoveryStep = AppLockRecoveryStep.CREATE_NEW_PIN
                                            },
                                            onReauthError = { err ->
                                                recoveryBusy = false
                                                recoveryError = err
                                                feedback.trigger(FinoraFeedbackEvent.ERROR)
                                            },
                                            scope = scope,
                                            onReauthCancelled = {
                                                recoveryBusy = false
                                                recoveryError = "Google verification was cancelled. App remains locked."
                                            }
                                        )
                                    }
                                },
                                loading = recoveryBusy,
                                variant = AurevaButtonVariant.PRIMARY,
                                size = AurevaButtonSize.MEDIUM,
                                leadingIcon = Icons.Rounded.VerifiedUser,
                                modifier = Modifier.fillMaxWidth(),
                                testTag = "app_lock_recover_google_button"
                            )
                        }
                        if (showPasswordReauth) {
                            AurevaTextField(
                                value = recoveryPassword,
                                onValueChange = {
                                    recoveryPassword = it
                                    recoveryError = null
                                },
                                label = "Account Password",
                                placeholder = "Enter your FINORA account password",
                                visualTransformation = PasswordVisualTransformation(),
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                                testTag = "app_lock_recover_password_input"
                            )
                            AurevaButton(
                                text = "Verify Account Password",
                                onClick = {
                                    if (recoveryPassword.isBlank()) {
                                        recoveryError = "Enter your account password to verify your identity."
                                        feedback.trigger(FinoraFeedbackEvent.ERROR)
                                        return@AurevaButton
                                    }
                                    recoveryBusy = true
                                    recoveryError = null
                                    scope.launch {
                                        val result = if (onReauthenticateWithPasswordOverride != null) {
                                            onReauthenticateWithPasswordOverride(recoveryPassword)
                                        } else {
                                            FinoraEmailAuthService.reauthenticateCurrentUserWithPassword(recoveryPassword)
                                        }
                                        recoveryBusy = false
                                        when (result) {
                                            EmailAuthResult.Success -> {
                                                recoveryPassword = ""
                                                feedback.trigger(FinoraFeedbackEvent.SAVE_SUCCESS)
                                                recoveryStep = AppLockRecoveryStep.CREATE_NEW_PIN
                                            }
                                            is EmailAuthResult.Error -> {
                                                recoveryPassword = ""
                                                recoveryError = result.message
                                                feedback.trigger(FinoraFeedbackEvent.ERROR)
                                            }
                                        }
                                    }
                                },
                                loading = recoveryBusy,
                                variant = if (showGoogleReauth) AurevaButtonVariant.OUTLINE else AurevaButtonVariant.PRIMARY,
                                size = AurevaButtonSize.MEDIUM,
                                leadingIcon = Icons.Rounded.LockOpen,
                                modifier = Modifier.fillMaxWidth(),
                                testTag = "app_lock_recover_password_button"
                            )
                        }
                    }
                }

                // Option B: Cryptographically Secure One-Time Recovery Code (rate-limited PBKDF2 hash)
                if (hasRecoveryCode) {
                    EditorialLedgerSection {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(AurevaSpacing.md),
                            verticalArrangement = Arrangement.spacedBy(AurevaSpacing.sm)
                        ) {
                            Text(
                                text = "METHOD 2 • ONE-TIME RECOVERY CODE",
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                color = extended.brandEmerald
                            )
                            Text(
                                text = "Enter the 16-character recovery code generated when you created your PIN.",
                                style = MaterialTheme.typography.bodySmall,
                                color = extended.textSecondary
                            )
                            AurevaTextField(
                                value = recoveryCodeInput,
                                onValueChange = {
                                    recoveryCodeInput = it.uppercase().take(24)
                                    recoveryError = null
                                },
                                label = "Recovery Code",
                                placeholder = "XXXX-XXXX-XXXX-XXXX",
                                testTag = "app_lock_recover_code_input"
                            )
                            AurevaButton(
                                text = "Verify Recovery Code",
                                onClick = {
                                    if (recoveryCodeInput.isBlank()) {
                                        recoveryError = "Enter your 16-character recovery code."
                                        feedback.trigger(FinoraFeedbackEvent.ERROR)
                                        return@AurevaButton
                                    }
                                    recoveryBusy = true
                                    val candidate = recoveryCodeInput
                                    scope.launch {
                                        val res = withContext(Dispatchers.Default) {
                                            pinVault.verifyRecoveryCode(uid, candidate)
                                        }
                                        recoveryBusy = false
                                        when (res) {
                                            RecoveryCodeVerifyResult.Verified -> {
                                                recoveryCodeInput = ""
                                                recoveryError = null
                                                lockoutSeconds = 0L
                                                feedback.trigger(FinoraFeedbackEvent.SAVE_SUCCESS)
                                                recoveryStep = AppLockRecoveryStep.CREATE_NEW_PIN
                                            }
                                            is RecoveryCodeVerifyResult.Incorrect -> {
                                                recoveryError = "Invalid recovery code. ${res.remainingBeforeLockout} attempt(s) left before cooldown."
                                                feedback.trigger(FinoraFeedbackEvent.ERROR)
                                            }
                                            is RecoveryCodeVerifyResult.LockedOut -> {
                                                lockoutSeconds = res.remainingSeconds
                                                recoveryError = "Too many invalid attempts. Recovery code locked for ${res.remainingSeconds}s."
                                                feedback.trigger(FinoraFeedbackEvent.ERROR)
                                            }
                                            RecoveryCodeVerifyResult.NotConfigured -> {
                                                recoveryError = "No recovery code is stored for this PIN. Use Method 1 above."
                                                feedback.trigger(FinoraFeedbackEvent.ERROR)
                                            }
                                            is RecoveryCodeVerifyResult.VaultError -> {
                                                recoveryError = res.reason
                                                feedback.trigger(FinoraFeedbackEvent.ERROR)
                                            }
                                        }
                                    }
                                },
                                enabled = lockoutSeconds == 0L && !recoveryBusy,
                                loading = recoveryBusy,
                                variant = AurevaButtonVariant.OUTLINE,
                                size = AurevaButtonSize.MEDIUM,
                                leadingIcon = Icons.Rounded.Key,
                                modifier = Modifier.fillMaxWidth(),
                                testTag = "app_lock_recover_code_button"
                            )
                        }
                    }
                }
            }
        }
        return
    }

    // --- MAIN PREMIUM BANKING-GRADE APP LOCK GATE (FINGERPRINT-FIRST OR PIN FALLBACK) ---
    val showBiometricView = canUseBiometric && !usePinFallback

    FinoraLockScreenBackdrop(
        modifier = Modifier
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(horizontal = AurevaSpacing.lg, vertical = AurevaSpacing.md)
            .testTag("app_lock_gate_screen")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 420.dp)
                .verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(AurevaSpacing.md)
        ) {
            FinoraLockBrandHeader(
                badgeLabel = if (showBiometricView) "BIOMETRIC VAULT" else "FINORA PIN VAULT"
            )

            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = if (showBiometricView) "Unlock FINORA" else "Enter your PIN",
                    style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
                    color = extended.textPrimary,
                    textAlign = TextAlign.Center
                )
                Text(
                    text = if (showBiometricView) {
                        "Your financial data stays protected until verified with Android Biometrics."
                    } else {
                        "Enter your 4 to 6 digit FINORA PIN to unlock your finances."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = extended.textSecondary,
                    textAlign = TextAlign.Center
                )
            }

            // Dedicated stable feedback slot to prevent layout jumps on error/lockout
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 24.dp),
                contentAlignment = Alignment.Center
            ) {
                when {
                    lockoutSeconds > 0L -> {
                        NoticeBanner(
                            title = "PIN Temporarily Locked",
                            message = "Too many incorrect attempts. Try again in ${lockoutSeconds}s or use Forgot PIN? to verify your account without losing data.",
                            icon = Icons.Rounded.Warning,
                            tone = StatusPillTone.DESTRUCTIVE,
                            modifier = Modifier.testTag("app_lock_lockout_banner")
                        )
                    }
                    !statusError.isNullOrBlank() -> {
                        NoticeBanner(
                            title = if (showBiometricView) "Unlock Notice" else "Incorrect PIN",
                            message = statusError.orEmpty(),
                            icon = Icons.Rounded.Lock,
                            tone = if (showBiometricView) StatusPillTone.GOLD else StatusPillTone.DESTRUCTIVE,
                            modifier = Modifier.testTag("app_lock_error_banner")
                        )
                    }
                    isVerifyingPin -> {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.testTag("app_lock_pin_verifying")
                        ) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(16.dp),
                                strokeWidth = 2.dp,
                                color = extended.brandEmerald
                            )
                            Text(
                                text = "Verifying PIN securely...",
                                style = MaterialTheme.typography.labelMedium,
                                color = extended.brandEmerald
                            )
                        }
                    }
                    !effectiveEmail.isNullOrBlank() -> {
                        Text(
                            text = effectiveEmail,
                            style = MaterialTheme.typography.labelSmall,
                            color = extended.textMuted,
                            textAlign = TextAlign.Center
                        )
                    }
                }
            }

            AnimatedContent(
                targetState = showBiometricView,
                transitionSpec = {
                    val dur = AurevaMotion.duration(220, reducedMotion)
                    fadeIn(tween(dur, easing = FastOutSlowInEasing)) togetherWith
                        fadeOut(tween(dur, easing = FastOutSlowInEasing))
                },
                label = "app_lock_mode_transition"
            ) { isBiometricMode ->
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(AurevaSpacing.md)
                ) {
                    if (isBiometricMode) {
                        Surface(
                            shape = RoundedCornerShape(AurevaRadii.xl),
                            color = extended.cardSurface.copy(alpha = if (extended.isDark) 0.78f else 0.94f),
                            border = BorderStroke(1.dp, extended.subtleBorder),
                            shadowElevation = if (extended.isDark) 0.dp else 3.dp,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(AurevaSpacing.lg),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(AurevaSpacing.md)
                            ) {
                                Surface(
                                    onClick = { triggerBiometric() },
                                    shape = CircleShape,
                                    color = extended.brandEmeraldContainer,
                                    border = BorderStroke(2.dp, extended.brandEmerald.copy(alpha = 0.55f)),
                                    modifier = Modifier
                                        .size(92.dp)
                                        .semantics { contentDescription = "Android Biometric Verification" }
                                        .testTag("app_lock_fingerprint_hero")
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(
                                            imageVector = Icons.Rounded.Fingerprint,
                                            contentDescription = null,
                                            tint = extended.brandEmerald,
                                            modifier = Modifier.size(46.dp)
                                        )
                                    }
                                }

                                if (biometricPromptActive) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        modifier = Modifier.testTag("app_lock_biometric_verifying")
                                    ) {
                                        CircularProgressIndicator(
                                            modifier = Modifier.size(16.dp),
                                            strokeWidth = 2.dp,
                                            color = extended.brandEmerald
                                        )
                                        Text(
                                            text = "Verifying with Android Biometrics...",
                                            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                                            color = extended.brandEmerald,
                                            textAlign = TextAlign.Center
                                        )
                                    }
                                } else {
                                    AurevaButton(
                                        text = if (autoPromptTriggered) "Try Fingerprint Again" else "Unlock with Fingerprint",
                                        onClick = { triggerBiometric() },
                                        variant = AurevaButtonVariant.PRIMARY,
                                        size = AurevaButtonSize.LARGE,
                                        leadingIcon = Icons.Rounded.Fingerprint,
                                        modifier = Modifier.fillMaxWidth(),
                                        testTag = "app_lock_biometric_button"
                                    )
                                }

                                if (pinConfigured) {
                                    AurevaButton(
                                        text = "Use another method",
                                        onClick = {
                                            feedback.playHapticOnly(FinoraFeedbackEvent.TAP)
                                            biometricPromptActive = false
                                            statusError = null
                                            usePinFallback = true
                                        },
                                        variant = AurevaButtonVariant.OUTLINE,
                                        size = AurevaButtonSize.MEDIUM,
                                        leadingIcon = Icons.Rounded.Key,
                                        modifier = Modifier.fillMaxWidth(),
                                        testTag = "app_lock_use_another_method_button"
                                    )
                                }
                            }
                        }
                    } else if (pinConfigured) {
                        // PREMIUM BANKING-STYLE PIN ENTRY MODE
                        if (biometricEnabled && !canUseBiometric) {
                            NoticeBanner(
                                title = "Biometrics Unavailable",
                                message = "${biometricAvailability.userMessage} Using your FINORA PIN instead.",
                                icon = Icons.Rounded.Fingerprint,
                                tone = StatusPillTone.NEUTRAL
                            )
                        }

                        FinoraPinIndicatorDots(
                            enteredLength = enteredPin.length,
                            hasError = !statusError.isNullOrBlank() || lockoutSeconds > 0L,
                            errorShakeKey = errorShakeCount,
                            testTag = "app_lock_pin_dots"
                        )

                        FinoraNumericKeypad(
                            enabled = lockoutSeconds == 0L && !isVerifyingPin,
                            onDigit = { digit ->
                                statusError = null
                                if (enteredPin.length < 6) enteredPin += digit
                            },
                            onDelete = {
                                statusError = null
                                if (enteredPin.isNotEmpty()) enteredPin = enteredPin.dropLast(1)
                            },
                            onClear = {
                                statusError = null
                                enteredPin = ""
                            },
                            keyTagPrefix = "pin_key_"
                        )

                        AurevaButton(
                            text = if (isVerifyingPin) "Verifying..." else "Unlock with PIN",
                            onClick = { submitPinVerification() },
                            enabled = enteredPin.length >= 4 && lockoutSeconds == 0L && !isVerifyingPin,
                            loading = isVerifyingPin,
                            variant = AurevaButtonVariant.PRIMARY,
                            size = AurevaButtonSize.LARGE,
                            leadingIcon = Icons.Rounded.LockOpen,
                            modifier = Modifier.fillMaxWidth(),
                            testTag = "app_lock_verify_pin_button"
                        )

                        if (canUseBiometric) {
                            AurevaButton(
                                text = "Use Fingerprint instead",
                                onClick = {
                                    feedback.playHapticOnly(FinoraFeedbackEvent.TAP)
                                    statusError = null
                                    usePinFallback = false
                                    triggerBiometric()
                                },
                                variant = AurevaButtonVariant.OUTLINE,
                                size = AurevaButtonSize.MEDIUM,
                                leadingIcon = Icons.Rounded.Fingerprint,
                                modifier = Modifier.fillMaxWidth(),
                                testTag = "app_lock_use_biometrics_instead_button"
                            )
                        }
                    } else if (biometricEnabled) {
                        NoticeBanner(
                            title = "Biometrics Unavailable",
                            message = "${biometricAvailability.userMessage} Verify your FINORA account below to set a PIN and unlock without deleting any data.",
                            icon = Icons.Rounded.Warning,
                            tone = StatusPillTone.DESTRUCTIVE
                        )
                    }
                }
            }

            TextButton(
                onClick = {
                    feedback.playHapticOnly(FinoraFeedbackEvent.TAP)
                    recoveryError = null
                    recoveryPassword = ""
                    recoveryCodeInput = ""
                    recoveryStep = AppLockRecoveryStep.VERIFY_IDENTITY
                },
                modifier = Modifier.testTag("app_lock_forgot_pin_button")
            ) {
                Text(
                    text = if (pinConfigured) "Forgot PIN? Reset without losing data" else "Verify account & set a PIN",
                    color = extended.brandEmerald,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }
    }
}

/**
 * Dedicated App Lock & Biometric Settings Screen accessible from Privacy & Security Center.
 *
 * Enforces mandatory backup PIN + recovery setup whenever Biometric App Lock is newly enabled:
 * Enable Biometric App Lock -> Verify Fingerprint -> Create Backup PIN -> Confirm PIN ->
 * Save Recovery Code (confirmed) -> Finish (both PIN & Biometrics marked active).
 *
 * Existing users who already have a PIN configured are never forced through PIN setup again.
 */
@Composable
fun AppLockSettingsScreen(
    uid: String,
    preferences: UserUiPreferences,
    pinVault: FinoraPinVault,
    onSetBiometricEnabled: (Boolean) -> Unit,
    onSetPinConfigured: (Boolean) -> Unit,
    onSetAutoLockTimeout: (AutoLockTimeout) -> Unit,
    onSetPreventRecentsPreview: (Boolean) -> Unit,
    onBack: () -> Unit,
    biometricAvailabilityOverride: BiometricAvailability? = null,
    onAuthenticateBiometricOverride: ((onSuccess: () -> Unit, onCancelled: () -> Unit, onError: (String) -> Unit) -> Unit)? = null
) {
    val extended = LocalAurevaColors.current
    val context = LocalContext.current
    val feedback = LocalFinoraFeedback.current

    val availability = remember(context, biometricAvailabilityOverride) {
        biometricAvailabilityOverride ?: FinoraBiometricAuthenticator.checkAvailability(context)
    }
    var hasPin by remember(uid, preferences.appPinEnabled) { mutableStateOf(pinVault.hasPin(uid)) }
    var activePinWizardMode by remember { mutableStateOf<FinoraPinWizardMode?>(null) }
    var pendingBiometricEnrollment by remember { mutableStateOf(false) }
    var pinWizardError by remember { mutableStateOf<String?>(null) }
    var oneTimeRecoveryCodeToShow by remember { mutableStateOf<String?>(null) }
    var statusBanner by remember { mutableStateOf<Pair<String, Boolean>?>(null) }

    val highContrastSwitchColors = SwitchDefaults.colors(
        checkedThumbColor = Color.White,
        checkedTrackColor = extended.brandEmerald,
        checkedBorderColor = extended.brandEmerald,
        uncheckedThumbColor = extended.textSecondary,
        uncheckedTrackColor = extended.elevatedSurface,
        uncheckedBorderColor = extended.textMuted.copy(alpha = 0.5f),
        disabledCheckedThumbColor = Color.White.copy(alpha = 0.7f),
        disabledCheckedTrackColor = extended.brandEmerald.copy(alpha = 0.45f),
        disabledUncheckedThumbColor = extended.textMuted.copy(alpha = 0.6f),
        disabledUncheckedTrackColor = extended.elevatedSurface.copy(alpha = 0.6f),
        disabledUncheckedBorderColor = extended.subtleBorder
    )

    // --- STEP 3: ONE-TIME RECOVERY CODE REVEAL (REQUIRED CONFIRMATION BEFORE FINISHING) ---
    if (!oneTimeRecoveryCodeToShow.isNullOrBlank()) {
        BackHandler(enabled = !pendingBiometricEnrollment) {
            oneTimeRecoveryCodeToShow = null
        }
        FinoraRecoveryCodeOneTimeScreen(
            recoveryCode = oneTimeRecoveryCodeToShow.orEmpty(),
            title = if (pendingBiometricEnrollment) "Save Your Recovery Code to Finish" else "Save Your PIN Recovery Code",
            subtitle = if (pendingBiometricEnrollment) {
                "Your fingerprint and backup PIN are configured. Save this one-time recovery code securely to finish activating Biometric App Lock."
            } else {
                "Keep this one-time recovery code somewhere safe. If you ever forget your PIN, you can reset it using either this code or your Google/Email account without losing any data."
            },
            confirmLabel = if (pendingBiometricEnrollment) "Finish & Activate App Lock" else "I've Saved My Recovery Code",
            stepBadgeText = if (pendingBiometricEnrollment) "STEP 3 OF 3 • RECOVERY CODE" else null,
            onConfirmed = {
                val finishingBiometricFlow = pendingBiometricEnrollment
                pendingBiometricEnrollment = false
                oneTimeRecoveryCodeToShow = null
                if (finishingBiometricFlow) {
                    onSetBiometricEnabled(true)
                    statusBanner = "Biometric App Lock, Backup PIN, and Recovery Code are active." to false
                }
            },
            testTag = "app_lock_settings_recovery_code_screen"
        )
        return
    }

    // --- STEP 2: DEDICATED BANKING-STYLE PIN WIZARD (CREATE / CHANGE / DISABLE) ---
    if (activePinWizardMode != null) {
        val currentMode = activePinWizardMode!!
        BackHandler {
            val cancelledEnrollment = pendingBiometricEnrollment
            pendingBiometricEnrollment = false
            activePinWizardMode = null
            pinWizardError = null
            if (cancelledEnrollment) {
                statusBanner = "Backup PIN setup is required before activating Biometric App Lock. Biometric Lock remains OFF." to true
            }
        }
        FinoraBankingPinWizard(
            mode = currentMode,
            errorMessage = pinWizardError,
            stepBadgeText = if (pendingBiometricEnrollment && currentMode == FinoraPinWizardMode.CREATE) {
                "STEP 2 OF 3 • BACKUP PIN"
            } else null,
            customCreateSubtitle = if (pendingBiometricEnrollment) {
                "Fingerprint verified! Create a 4 to 6 digit backup PIN so you can always unlock FINORA if biometrics are unavailable."
            } else null,
            onBack = {
                val cancelledEnrollment = pendingBiometricEnrollment
                pendingBiometricEnrollment = false
                activePinWizardMode = null
                pinWizardError = null
                if (cancelledEnrollment) {
                    statusBanner = "Backup PIN setup is required before activating Biometric App Lock. Biometric Lock remains OFF." to true
                }
            },
            onSubmitCreateOrReset = { newPin, confirmPin ->
                when (val res = pinVault.setPinWithRecoveryCode(uid, newPin, confirmPin)) {
                    is PinSetupWithRecoveryResult.Success -> {
                        hasPin = true
                        onSetPinConfigured(true)
                        activePinWizardMode = null
                        pinWizardError = null
                        oneTimeRecoveryCodeToShow = res.recoveryCode
                        if (!pendingBiometricEnrollment) {
                            statusBanner = "FINORA App PIN encrypted in Android Keystore." to false
                        }
                        feedback.trigger(FinoraFeedbackEvent.SAVE_SUCCESS)
                    }
                    is PinSetupWithRecoveryResult.Error -> {
                        pinWizardError = res.message
                        feedback.trigger(FinoraFeedbackEvent.ERROR)
                    }
                }
            },
            onSubmitChange = { currentPin, newPin, confirmPin ->
                when (val res = pinVault.changePinWithRecoveryCode(uid, currentPin, newPin, confirmPin)) {
                    is PinSetupWithRecoveryResult.Success -> {
                        hasPin = true
                        onSetPinConfigured(true)
                        activePinWizardMode = null
                        pinWizardError = null
                        oneTimeRecoveryCodeToShow = res.recoveryCode
                        statusBanner = "FINORA App PIN updated successfully." to false
                        feedback.trigger(FinoraFeedbackEvent.SAVE_SUCCESS)
                    }
                    is PinSetupWithRecoveryResult.Error -> {
                        pinWizardError = res.message
                        feedback.trigger(FinoraFeedbackEvent.ERROR)
                    }
                }
            },
            onSubmitDisable = { currentPin ->
                when (val res = pinVault.disablePin(uid, currentPin)) {
                    PinSetupResult.Success -> {
                        hasPin = false
                        onSetPinConfigured(false)
                        if (preferences.biometricLockEnabled) {
                            // Never leave Biometric App Lock active without a backup PIN fallback
                            onSetBiometricEnabled(false)
                        }
                        activePinWizardMode = null
                        pinWizardError = null
                        statusBanner = if (preferences.biometricLockEnabled) {
                            "App PIN disabled. Biometric App Lock was also turned off because a backup PIN is required." to false
                        } else {
                            "FINORA App PIN disabled and cleared from Keystore." to false
                        }
                        feedback.trigger(FinoraFeedbackEvent.SAVE_SUCCESS)
                    }
                    is PinSetupResult.Error -> {
                        pinWizardError = res.message
                        feedback.trigger(FinoraFeedbackEvent.ERROR)
                    }
                }
            },
            testTag = "app_lock_pin_wizard_${currentMode.name.lowercase()}"
        )
        return
    }

    fun proceedAfterBiometricVerified() {
        val pinAlreadyReady = pinVault.hasPin(uid)
        if (pinAlreadyReady) {
            // Existing user with PIN already configured: activate Biometric App Lock directly without re-onboarding
            hasPin = true
            onSetPinConfigured(true)
            onSetBiometricEnabled(true)
            statusBanner = "Biometric App Lock enabled with your existing backup PIN." to false
            feedback.trigger(FinoraFeedbackEvent.SAVE_SUCCESS)
        } else {
            // Mandatory PIN setup after biometric verification — do NOT mark biometric enabled yet!
            pendingBiometricEnrollment = true
            pinWizardError = null
            activePinWizardMode = FinoraPinWizardMode.CREATE
            feedback.trigger(FinoraFeedbackEvent.TAP)
        }
    }

    fun handleBiometricToggle(desiredEnabled: Boolean) {
        statusBanner = null
        feedback.playHapticOnly(FinoraFeedbackEvent.SELECTION)
        if (!desiredEnabled) {
            pendingBiometricEnrollment = false
            onSetBiometricEnabled(false)
            statusBanner = "Biometric App Lock turned off." to false
            return
        }
        if (!availability.canAuthenticate) {
            statusBanner = availability.userMessage to true
            feedback.trigger(FinoraFeedbackEvent.ERROR)
            return
        }
        if (onAuthenticateBiometricOverride != null) {
            onAuthenticateBiometricOverride(
                { proceedAfterBiometricVerified() },
                {
                    pendingBiometricEnrollment = false
                    statusBanner = "Biometric confirmation cancelled. App Lock remains OFF." to true
                },
                { err ->
                    pendingBiometricEnrollment = false
                    statusBanner = err to true
                    feedback.trigger(FinoraFeedbackEvent.ERROR)
                }
            )
            return
        }
        val activity = context as? FragmentActivity
        if (activity == null) {
            statusBanner = "Open from an active screen to confirm biometrics." to true
            feedback.trigger(FinoraFeedbackEvent.ERROR)
            return
        }
        FinoraBiometricAuthenticator.authenticate(
            activity = activity,
            title = "Enable Biometric App Lock",
            subtitle = if (pinVault.hasPin(uid)) {
                "Confirm your fingerprint or biometrics to activate"
            } else {
                "Step 1 of 3: Verify your fingerprint, then create your backup PIN"
            },
            allowDeviceCredentialFallback = true,
            onSuccess = { proceedAfterBiometricVerified() },
            onCancelled = {
                pendingBiometricEnrollment = false
                statusBanner = "Biometric confirmation cancelled. App Lock remains OFF." to true
            },
            onError = { err ->
                pendingBiometricEnrollment = false
                statusBanner = err to true
                feedback.trigger(FinoraFeedbackEvent.ERROR)
            }
        )
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .testTag("app_lock_settings_screen"),
        contentPadding = PaddingValues(AurevaSpacing.md),
        verticalArrangement = Arrangement.spacedBy(AurevaSpacing.md)
    ) {
        item {
            EditorialPageHeader(
                eyebrow = "PRIVACY & SECURITY",
                title = "App Lock & Biometrics",
                subtitle = "Protect balances with Android Fingerprint, Biometrics, and a mandatory Keystore-encrypted FINORA PIN fallback",
                onBack = onBack
            )
        }

        if (statusBanner != null) {
            item {
                val (msg, isErr) = statusBanner!!
                NoticeBanner(
                    title = if (isErr) "Action Required" else "Security Updated",
                    message = msg,
                    icon = if (isErr) Icons.Rounded.Warning else Icons.Rounded.CheckCircle,
                    tone = if (isErr) StatusPillTone.DESTRUCTIVE else StatusPillTone.EMERALD
                )
            }
        }

        // 1. Biometric Unlock Toggle (Verifies Fingerprint -> Mandatory Backup PIN if not yet set -> Recovery Code)
        item {
            EditorialSectionHeader(eyebrow = "BIOMETRIC AUTHENTICATION", title = "Fingerprint & Biometrics")
            EditorialLedgerSection {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(AurevaSpacing.md),
                    verticalArrangement = Arrangement.spacedBy(AurevaSpacing.sm)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            modifier = Modifier.weight(1f),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(AurevaSpacing.sm)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(44.dp)
                                    .clip(RoundedCornerShape(AurevaRadii.md))
                                    .background(
                                        if (preferences.biometricLockEnabled) {
                                            extended.brandEmerald
                                        } else {
                                            extended.brandEmeraldContainer
                                        }
                                    ),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Fingerprint,
                                    contentDescription = null,
                                    tint = if (preferences.biometricLockEnabled) Color.White else extended.brandEmerald,
                                    modifier = Modifier.size(24.dp)
                                )
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Text(
                                        text = "Biometric App Lock",
                                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                                        color = extended.textPrimary
                                    )
                                    StatusPill(
                                        text = when {
                                            !availability.canAuthenticate -> "UNAVAILABLE"
                                            preferences.biometricLockEnabled -> "ON"
                                            else -> "OFF"
                                        },
                                        tone = when {
                                            !availability.canAuthenticate -> StatusPillTone.GOLD
                                            preferences.biometricLockEnabled -> StatusPillTone.EMERALD
                                            else -> StatusPillTone.NEUTRAL
                                        },
                                        modifier = Modifier.testTag("app_lock_biometric_status_badge")
                                    )
                                }
                                Text(
                                    text = if (availability.canAuthenticate) {
                                        if (preferences.biometricLockEnabled) {
                                            "Active • Fingerprint prompt opens automatically on launch with your PIN as fallback."
                                        } else if (hasPin) {
                                            "Turn on to unlock FINORA automatically with your fingerprint (uses your existing PIN as fallback)."
                                        } else {
                                            "Guided 3-step setup: Verify Fingerprint → Create Backup PIN → Save Recovery Code."
                                        }
                                    } else {
                                        availability.userMessage
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = extended.textSecondary
                                )
                            }
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        Switch(
                            checked = preferences.biometricLockEnabled && availability.canAuthenticate,
                            enabled = availability.canAuthenticate,
                            onCheckedChange = { desired -> handleBiometricToggle(desired) },
                            colors = highContrastSwitchColors,
                            modifier = Modifier
                                .semantics {
                                    contentDescription = when {
                                        !availability.canAuthenticate -> "Biometric App Lock unavailable on this device"
                                        preferences.biometricLockEnabled -> "Biometric App Lock is enabled. Double tap to disable."
                                        else -> "Biometric App Lock is disabled. Double tap to enable."
                                    }
                                }
                                .testTag("app_lock_biometric_switch")
                        )
                    }

                    if (!availability.canAuthenticate) {
                        HorizontalDivider(color = extended.subtleBorder)
                        NoticeBanner(
                            title = "Use FINORA PIN Lock Instead",
                            message = "${availability.userMessage} You can protect your finances right now with a dedicated 4–6 digit FINORA App PIN below.",
                            icon = Icons.Rounded.Key,
                            tone = StatusPillTone.GOLD
                        )
                        if (!hasPin) {
                            AurevaButton(
                                text = "Set App PIN Instead",
                                onClick = {
                                    pendingBiometricEnrollment = false
                                    pinWizardError = null
                                    activePinWizardMode = FinoraPinWizardMode.CREATE
                                },
                                variant = AurevaButtonVariant.PRIMARY,
                                size = AurevaButtonSize.MEDIUM,
                                leadingIcon = Icons.Rounded.Key,
                                modifier = Modifier.fillMaxWidth(),
                                testTag = "app_lock_use_pin_alternative_button"
                            )
                        }
                    }
                }
            }
        }

        // 2. Keystore-Encrypted App PIN Lock (launches dedicated banking-style PIN wizard)
        item {
            EditorialSectionHeader(eyebrow = "MANDATORY FALLBACK PIN", title = "FINORA App PIN")
            EditorialLedgerSection {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(AurevaSpacing.md),
                    verticalArrangement = Arrangement.spacedBy(AurevaSpacing.sm)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            modifier = Modifier.weight(1f),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(AurevaSpacing.sm)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(44.dp)
                                    .clip(RoundedCornerShape(AurevaRadii.md))
                                    .background(if (hasPin) extended.brandEmerald else extended.elevatedSurface),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Key,
                                    contentDescription = null,
                                    tint = if (hasPin) Color.White else extended.brandEmerald,
                                    modifier = Modifier.size(22.dp)
                                )
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Text(
                                        text = if (hasPin) "App PIN Active" else "App PIN Not Set",
                                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                                        color = extended.textPrimary
                                    )
                                    StatusPill(
                                        text = if (hasPin) "ON" else "OFF",
                                        tone = if (hasPin) StatusPillTone.EMERALD else StatusPillTone.NEUTRAL,
                                        modifier = Modifier.testTag("app_lock_pin_status_badge")
                                    )
                                }
                                Text(
                                    text = "Salted PBKDF2-SHA256 + Android Keystore AES-256-GCM with one-time cryptographic recovery code.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = extended.textSecondary
                                )
                            }
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(AurevaSpacing.sm)
                    ) {
                        AurevaButton(
                            text = if (hasPin) "Change PIN" else "Create App PIN",
                            onClick = {
                                feedback.playHapticOnly(FinoraFeedbackEvent.TAP)
                                pendingBiometricEnrollment = false
                                pinWizardError = null
                                activePinWizardMode = if (hasPin) FinoraPinWizardMode.CHANGE else FinoraPinWizardMode.CREATE
                            },
                            variant = AurevaButtonVariant.PRIMARY,
                            size = AurevaButtonSize.MEDIUM,
                            leadingIcon = Icons.Rounded.Key,
                            modifier = Modifier.weight(1f),
                            testTag = "app_lock_configure_pin_button"
                        )
                        if (hasPin) {
                            AurevaButton(
                                text = "Disable PIN",
                                onClick = {
                                    feedback.playHapticOnly(FinoraFeedbackEvent.TAP)
                                    pendingBiometricEnrollment = false
                                    pinWizardError = null
                                    activePinWizardMode = FinoraPinWizardMode.DISABLE
                                },
                                variant = AurevaButtonVariant.OUTLINE,
                                size = AurevaButtonSize.MEDIUM,
                                modifier = Modifier.weight(1f),
                                testTag = "app_lock_disable_pin_button"
                            )
                        }
                    }
                }
            }
        }

        // 3. Auto-Lock Timeout Selector
        item {
            EditorialSectionHeader(eyebrow = "AUTO-LOCK TIMEOUT", title = "Lock After Leaving FINORA")
            EditorialLedgerSection {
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
                            imageVector = Icons.Rounded.Timer,
                            contentDescription = null,
                            tint = extended.brandEmerald,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = "Current policy: ${preferences.autoLockTimeout.label}",
                            style = MaterialTheme.typography.bodySmall,
                            color = extended.textSecondary
                        )
                    }
                    AurevaFilterChips(
                        options = AutoLockTimeout.entries.map { it.label },
                        selectedOption = preferences.autoLockTimeout.label,
                        onSelect = { chosen ->
                            AutoLockTimeout.entries.firstOrNull { it.label == chosen }?.let { timeout ->
                                feedback.playHapticOnly(FinoraFeedbackEvent.SELECTION)
                                onSetAutoLockTimeout(timeout)
                                statusBanner = "Auto-lock timeout set to ${timeout.label}." to false
                            }
                        }
                    )
                }
            }
        }

        // 4. App Switcher / Screenshot Protection
        item {
            EditorialSectionHeader(eyebrow = "SCREEN PRIVACY", title = "App Switcher Preview Protection")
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
                        Icon(
                            imageVector = Icons.Rounded.PhonelinkLock,
                            contentDescription = null,
                            tint = extended.brandEmerald
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    text = "Hide Balances in Recent Apps",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = extended.textPrimary
                                )
                                StatusPill(
                                    text = if (preferences.preventRecentsPreview) "ON" else "OFF",
                                    tone = if (preferences.preventRecentsPreview) StatusPillTone.EMERALD else StatusPillTone.NEUTRAL
                                )
                            }
                            Text(
                                text = "Applies Android FLAG_SECURE when App Lock is active to prevent recent-apps snapshots.",
                                style = MaterialTheme.typography.bodySmall,
                                color = extended.textSecondary
                            )
                        }
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Switch(
                        checked = preferences.preventRecentsPreview,
                        onCheckedChange = { enabled ->
                            feedback.playHapticOnly(FinoraFeedbackEvent.SELECTION)
                            onSetPreventRecentsPreview(enabled)
                            statusBanner = (if (enabled) "Recent apps preview protection enabled." else "Recent apps preview protection turned off.") to false
                        },
                        colors = highContrastSwitchColors,
                        modifier = Modifier.testTag("app_lock_recents_switch")
                    )
                }
            }
        }

        item {
            NoticeBanner(
                title = "Safe Forgotten PIN Recovery",
                message = "If you ever forget your PIN, verify your signed-in Google/Email account or enter your one-time recovery code to create a new PIN—zero cloud financial records are ever deleted.",
                icon = Icons.Rounded.Shield,
                tone = StatusPillTone.EMERALD
            )
        }
    }
}
