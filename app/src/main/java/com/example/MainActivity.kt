package com.example

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.fragment.app.FragmentActivity
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.credentials.CredentialManager
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.core.ads.FinoraAdManager
import com.example.core.firebase.AppCheckPreparation
import com.example.core.firebase.authStateFlow
import com.example.core.firebase.performSafeSignOut
import com.example.core.notifications.FinoraDeepLinkBus
import com.example.core.notifications.FinoraNotificationManager
import com.example.core.preferences.PreferencesLoadState
import com.example.core.preferences.PreferencesStore
import com.example.core.preferences.UserUiPreferences
import com.example.core.security.AppLockSessionPolicy
import com.example.core.security.FinoraPinVault
import com.example.ui.layout.ResponsiveAppShell
import com.example.ui.screens.FinoraAuthScreen
import com.example.ui.screens.onboarding.FinancialProfileSetupScreen
import com.example.ui.screens.onboarding.FinoraSplashScreen
import com.example.ui.screens.onboarding.PermissionSetupScreen
import com.example.ui.screens.onboarding.ProfileSetupScreen
import com.example.ui.screens.onboarding.WelcomeIntroScreen
import com.example.ui.screens.security.AppLockGateScreen
import com.example.ui.theme.AurevaTheme
import com.example.ui.tokens.AurevaMotion
import com.example.ui.viewmodel.CloudUiState
import com.example.ui.viewmodel.FinoraSessionViewModel
import com.google.firebase.Firebase
import com.google.firebase.FirebaseApp
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.auth
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicInteger

/**
 * Process-scoped launch state tracker so configuration changes (rotation/fold) keep session flow intact,
 * while every fresh app launch or process recreation ALWAYS plays the complete FINORA logo reveal.
 */
object FinoraLaunchSessionState {
    private val cycleCounter = AtomicInteger(0)

    @Volatile
    var splashCompletedInCurrentProcess: Boolean = false
        private set

    fun currentLaunchCycle(): Int = cycleCounter.get()

    fun beginFreshLaunch(): Int {
        splashCompletedInCurrentProcess = false
        return cycleCounter.incrementAndGet()
    }

    fun markSplashCompleted() {
        splashCompletedInCurrentProcess = true
    }

    fun resetForTesting() {
        splashCompletedInCurrentProcess = false
        cycleCounter.set(0)
    }
}

/**
 * Deterministic launch destination resolver that prevents auth/profile screen flash
 * and hidden-balance exposure during cold startup, process restarts, and account transitions.
 */
enum class FinoraLaunchDestination {
    SPLASH,
    WELCOME,
    AUTH,
    ONBOARDING,
    MAIN_SHELL
}

object FinoraLaunchGateResolver {
    fun resolve(
        prefsLoaded: Boolean,
        authResolved: Boolean,
        splashFinished: Boolean,
        isSignedIn: Boolean,
        welcomeCompleted: Boolean,
        forceShowWelcome: Boolean,
        isOnboardedLocally: Boolean,
        isOnboardedCloud: Boolean,
        onboardingCompletedInSession: Boolean,
        isProfileLoading: Boolean,
        profileWaitTimedOut: Boolean
    ): FinoraLaunchDestination {
        // Gate 1: Never expose balances or decide routing before persisted preferences, auth,
        // and the full logo animation settle.
        if (!prefsLoaded || !authResolved || !splashFinished) {
            return FinoraLaunchDestination.SPLASH
        }
        // Gate 2: Unauthenticated flow
        if (!isSignedIn) {
            return if (!welcomeCompleted || forceShowWelcome) {
                FinoraLaunchDestination.WELCOME
            } else {
                FinoraLaunchDestination.AUTH
            }
        }
        // Gate 3: Returning user already verified locally, in cloud, or in current session
        if (isOnboardedLocally || isOnboardedCloud || onboardingCompletedInSession) {
            return FinoraLaunchDestination.MAIN_SHELL
        }
        // Gate 4: Signed-in user whose cloud profile is still loading — stay on splash briefly
        // rather than flashing ProfileSetupScreen for a returning user on a fresh install
        if (isProfileLoading && !profileWaitTimedOut) {
            return FinoraLaunchDestination.SPLASH
        }
        // Gate 5: Confirmed first-time signed-in user
        return FinoraLaunchDestination.ONBOARDING
    }
}

private sealed interface AuthResolutionState {
    data object Resolving : AuthResolutionState
    data class Resolved(val user: FirebaseUser?) : AuthResolutionState
}

class MainActivity : FragmentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (savedInstanceState == null) {
            // Fresh Activity launch (initial start or reopen after exit): always play full FINORA logo animation
            FinoraLaunchSessionState.beginFreshLaunch()
        }
        enableEdgeToEdge()
        AppCheckPreparation.prepareIfConfigured(this, intent)
        FinoraNotificationManager.ensureChannelsCreated(this)
        dispatchDeepLinkIfPresent(intent)

        setContent {
            FinoraRootApp()
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        dispatchDeepLinkIfPresent(intent)
    }

    private fun dispatchDeepLinkIfPresent(intent: Intent?) {
        val safeRoute = FinoraDeepLinkSanitizer.sanitize(
            intent?.getStringExtra(FinoraNotificationManager.EXTRA_DEEP_LINK_ROUTE)
        )
        if (safeRoute != null) {
            FinoraDeepLinkBus.publish(safeRoute)
        }
    }
}

object FinoraDeepLinkSanitizer {
    private val allowedPrefixes = listOf(
        "personal/",
        "family/",
        "business/",
        "khata/",
        "settings",
        "notifications",
        "ai_assistant",
        "more/"
    )

    private val safeRouteRegex = Regex("^[a-zA-Z0-9_/?=&%\\-]{1,128}$")

    fun sanitize(rawRoute: String?): String? {
        val candidate = rawRoute?.trim().orEmpty()
        if (candidate.isEmpty() || candidate.length > 128) return null
        if (candidate.contains("://") || candidate.contains("..") || candidate.contains("//")) return null
        if (!safeRouteRegex.matches(candidate)) return null
        return candidate.takeIf { route ->
            allowedPrefixes.any { prefix -> route == prefix || route.startsWith(prefix) }
        }
    }
}

@Composable
fun FinoraRootApp(skipSplashForTesting: Boolean = false) {
    val context = LocalContext.current
    val app = context.applicationContext as android.app.Application
    val preferencesStore = remember(app) { PreferencesStore(app) }
    val prefsState by preferencesStore.preferencesLoadStateFlow.collectAsStateWithLifecycle(
        initialValue = PreferencesLoadState.Loading
    )
    val prefsLoaded = prefsState is PreferencesLoadState.Loaded
    val prefs = (prefsState as? PreferencesLoadState.Loaded)?.preferences ?: UserUiPreferences()
    val scope = rememberCoroutineScope()

    val launchCycle = remember { FinoraLaunchSessionState.currentLaunchCycle() }
    var splashFinished by remember(launchCycle) {
        mutableStateOf(
            skipSplashForTesting || FinoraLaunchSessionState.splashCompletedInCurrentProcess
        )
    }
    var forceShowWelcome by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(preferencesStore) {
        preferencesStore.ensureFirstLaunchAdFreeStartRecorded()
    }

    val isFirebaseReady = remember(app) {
        try {
            if (FirebaseApp.getApps(app).isEmpty()) {
                FirebaseApp.initializeApp(app)
            }
            FirebaseApp.getApps(app).isNotEmpty()
        } catch (_: Exception) {
            false
        }
    }

    val authStateFlow = remember(isFirebaseReady) {
        if (isFirebaseReady) {
            try {
                Firebase.auth.authStateFlow().map<FirebaseUser?, AuthResolutionState> {
                    AuthResolutionState.Resolved(it)
                }
            } catch (_: Exception) {
                flowOf(AuthResolutionState.Resolved(null))
            }
        } else {
            flowOf(AuthResolutionState.Resolved(null))
        }
    }

    val initialAuthState = remember(isFirebaseReady) {
        if (!isFirebaseReady) {
            AuthResolutionState.Resolved(null)
        } else {
            try {
                AuthResolutionState.Resolved(Firebase.auth.currentUser)
            } catch (_: Exception) {
                AuthResolutionState.Resolved(null)
            }
        }
    }

    val authState by authStateFlow.collectAsStateWithLifecycle(initialValue = initialAuthState)
    val authResolved = authState is AuthResolutionState.Resolved
    val currentUser = (authState as? AuthResolutionState.Resolved)?.user
    val uid = currentUser?.uid

    // Create the authenticated ViewModel strictly when a real FirebaseUser exists,
    // without splitting AnimatedContent into two competing transition trees.
    val sessionViewModel: FinoraSessionViewModel? = if (uid != null) {
        viewModel(
            key = uid,
            factory = FinoraSessionViewModel.provideFactory(app, uid)
        )
    } else {
        null
    }

    val pinVault = remember(app) { FinoraPinVault.forContext(app) }
    val hasActivePin = uid != null && prefs.appPinEnabled && pinVault.hasPin(uid)
    val isAppLockEnabled = uid != null && AppLockSessionPolicy.isAnyLockEnabled(
        biometricEnabled = prefs.biometricLockEnabled,
        pinConfigured = hasActivePin
    )
    var sessionUnlocked by rememberSaveable(uid) { mutableStateOf(false) }
    var lockCycle by rememberSaveable(uid) { mutableIntStateOf(0) }
    var lastBackgroundedEpochMs by rememberSaveable(uid) { mutableStateOf(0L) }

    // If the user enters the app with App Lock disabled, their current active session is already unlocked.
    // This guarantees that enabling Biometric/PIN App Lock mid-session in Settings lets the user complete
    // Step 2 (Backup PIN) and Step 3 (One-Time Recovery Code) without immediately tearing down Settings.
    // App Lock then enforces on the next cold start or after backgrounding per autoLockTimeout.
    LaunchedEffect(prefsLoaded, uid, isAppLockEnabled) {
        if (prefsLoaded && uid != null && !isAppLockEnabled) {
            sessionUnlocked = true
        }
    }

    if (sessionViewModel != null && uid != null) {
        val lifecycleOwner = LocalLifecycleOwner.current
        DisposableEffect(lifecycleOwner, uid, isAppLockEnabled, prefs.autoLockTimeout) {
            val observer = LifecycleEventObserver { _, event ->
                when (event) {
                    Lifecycle.Event.ON_STOP -> {
                        if (isAppLockEnabled) {
                            lastBackgroundedEpochMs = System.currentTimeMillis()
                        }
                    }
                    Lifecycle.Event.ON_RESUME -> {
                        sessionViewModel.onAppForegrounded()
                        if (isAppLockEnabled && lastBackgroundedEpochMs > 0L) {
                            if (
                                AppLockSessionPolicy.shouldLockAfterBackground(
                                    biometricEnabled = prefs.biometricLockEnabled,
                                    pinConfigured = hasActivePin,
                                    timeout = prefs.autoLockTimeout,
                                    backgroundedAtMs = lastBackgroundedEpochMs
                                )
                            ) {
                                sessionUnlocked = false
                                lockCycle += 1
                            }
                            lastBackgroundedEpochMs = 0L
                        }
                    }
                    else -> Unit
                }
            }
            lifecycleOwner.lifecycle.addObserver(observer)
            onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
        }
    }

    // Apply Android FLAG_SECURE when App Lock screen is shown OR when recents privacy shield is enabled
    // alongside App Lock or Hidden Dashboard Balance mode.
    val shouldEnforceFlagSecure = (isAppLockEnabled && !sessionUnlocked) ||
        (prefs.preventRecentsPreview && (isAppLockEnabled || prefs.hideBalanceOnDashboard))
    DisposableEffect(context, shouldEnforceFlagSecure) {
        val window = (context as? Activity)?.window
        if (window != null) {
            if (shouldEnforceFlagSecure) {
                window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
            } else {
                window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
            }
        }
        onDispose { }
    }

    val userProfileState = sessionViewModel?.userProfileState?.collectAsStateWithLifecycle()?.value
    val profileDoc = (userProfileState as? CloudUiState.Success)?.data
    val isProfileLoading = sessionViewModel != null && userProfileState is CloudUiState.Loading
    val isOnboardedLocally = uid != null && prefsLoaded && prefs.isOnboardingCompletedFor(uid)
    val isOnboardedCloud = profileDoc?.onboardingCompleted == true
    var onboardingStep by rememberSaveable(uid) { mutableIntStateOf(0) }
    var onboardingCompletedInSession by rememberSaveable(uid) { mutableStateOf(false) }
    var profileWaitTimedOut by remember(uid) { mutableStateOf(skipSplashForTesting) }

    LaunchedEffect(uid, isProfileLoading, isOnboardedLocally, isOnboardedCloud) {
        if (uid != null && isOnboardedCloud && !isOnboardedLocally) {
            preferencesStore.setOnboardingCompletedFor(uid)
        }
        if (uid != null && !isOnboardedLocally && !isOnboardedCloud && isProfileLoading && !profileWaitTimedOut) {
            delay(2_500L)
            profileWaitTimedOut = true
        }
    }

    val isSessionReady = prefsLoaded && authResolved && (
        currentUser == null ||
            isOnboardedLocally ||
            isOnboardedCloud ||
            onboardingCompletedInSession ||
            !isProfileLoading ||
            profileWaitTimedOut
        )

    val destination = FinoraLaunchGateResolver.resolve(
        prefsLoaded = prefsLoaded,
        authResolved = authResolved,
        splashFinished = splashFinished,
        isSignedIn = currentUser != null,
        welcomeCompleted = prefs.welcomeCompleted,
        forceShowWelcome = forceShowWelcome,
        isOnboardedLocally = isOnboardedLocally,
        isOnboardedCloud = isOnboardedCloud,
        onboardingCompletedInSession = onboardingCompletedInSession,
        isProfileLoading = isProfileLoading,
        profileWaitTimedOut = profileWaitTimedOut
    )

    // Non-blocking AdMob & UMP initialization runs strictly AFTER entering MAIN_SHELL and unlocking App Lock,
    // so it never competes with cold startup, logo animation, or automatic BiometricPrompt launch.
    val canInitAds = destination == FinoraLaunchDestination.MAIN_SHELL &&
        (!isAppLockEnabled || sessionUnlocked) &&
        !skipSplashForTesting
    LaunchedEffect(canInitAds) {
        if (canInitAds) {
            (context as? Activity)?.let { hostActivity ->
                FinoraAdManager.refreshConsentAndInitializeAsync(hostActivity)
            }
        }
    }

    AurevaTheme(
        themeMode = prefs.themeMode,
        language = prefs.language,
        reducedMotion = prefs.reducedMotion,
        themeFamily = prefs.themeFamily,
        soundEffectsEnabled = prefs.soundEffectsEnabled,
        soundVolume = prefs.soundVolume,
        hapticFeedbackEnabled = prefs.hapticFeedbackEnabled
    ) {
        val transitionMs = AurevaMotion.duration(AurevaMotion.normalMs, prefs.reducedMotion)

        AnimatedContent(
            targetState = destination,
            transitionSpec = {
                fadeIn(tween(transitionMs)) togetherWith fadeOut(tween(transitionMs))
            },
            label = "unified_finora_launch_transition"
        ) { target ->
            when (target) {
                FinoraLaunchDestination.SPLASH -> {
                    val statusLabel = when {
                        !prefsLoaded -> "Restoring privacy & display settings..."
                        !authResolved -> "Preparing FINORA..."
                        isProfileLoading -> "Syncing your FINORA account..."
                        else -> "Opening your workspace..."
                    }
                    FinoraSplashScreen(
                        isReady = isSessionReady,
                        statusLabel = statusLabel,
                        splashCycleKey = launchCycle,
                        onFinished = {
                            FinoraLaunchSessionState.markSplashCompleted()
                            splashFinished = true
                        }
                    )
                }

                FinoraLaunchDestination.WELCOME -> {
                    WelcomeIntroScreen(
                        onCompleteWelcome = {
                            forceShowWelcome = false
                            scope.launch { preferencesStore.setWelcomeCompleted(true) }
                        }
                    )
                }

                FinoraLaunchDestination.AUTH -> {
                    FinoraAuthScreen(
                        onReplayWelcome = { forceShowWelcome = true },
                        onAuthSuccess = { /* authStateFlow emits signed-in user automatically */ }
                    )
                }

                FinoraLaunchDestination.ONBOARDING -> {
                    val vm = sessionViewModel
                    val signedInUser = currentUser
                    if (vm != null && signedInUser != null && uid != null) {
                        BackHandler(enabled = onboardingStep > 0) {
                            onboardingStep = (onboardingStep - 1).coerceAtLeast(0)
                        }
                        when (onboardingStep) {
                            0 -> ProfileSetupScreen(
                                initialDisplayName = profileDoc?.displayName?.ifBlank { null }
                                    ?: signedInUser.displayName
                                    ?: signedInUser.email?.substringBefore("@")
                                    ?: "",
                                initialLanguage = prefs.language,
                                initialCurrency = prefs.primaryCurrency,
                                onSelectPrimaryWorkspace = vm::selectWorkspaceType,
                                onApplyCountrySelection = { config, curr, lang ->
                                    vm.applyCountrySelection(
                                        config = config,
                                        overrideCurrency = curr,
                                        overrideLanguage = lang,
                                        announce = false
                                    )
                                },
                                onContinue = { name, lang, curr, country, age, cats, onResult ->
                                    vm.saveProfileSetup(
                                        displayName = name,
                                        language = lang,
                                        currency = curr,
                                        countryRegion = country,
                                        ageRange = age,
                                        preferredCategories = cats
                                    ) { err ->
                                        onResult(err)
                                        if (err == null) onboardingStep = 1
                                    }
                                },
                                onSkipOptionalAndContinue = { onboardingStep = 1 }
                            )

                            1 -> FinancialProfileSetupScreen(
                                userId = uid,
                                primaryCurrency = prefs.primaryCurrency,
                                onSaveProfile = { doc, onResult ->
                                    vm.saveFinancialQuestionnaire(doc) { err ->
                                        onResult(err)
                                        if (err == null) onboardingStep = 2
                                    }
                                },
                                onSkip = { onboardingStep = 2 }
                            )

                            else -> PermissionSetupScreen(
                                preferences = prefs,
                                onToggleNotification = vm::toggleNotificationCategory,
                                onToggleLockScreenRedaction = vm::setHideLockScreenAmounts,
                                onImportApprovedContact = vm::confirmWorkspaceContact,
                                onFinishOnboarding = {
                                    onboardingCompletedInSession = true
                                    vm.markOnboardingCompleted()
                                }
                            )
                        }
                    }
                }

                FinoraLaunchDestination.MAIN_SHELL -> {
                    val vm = sessionViewModel
                    val signedInUser = currentUser
                    if (vm != null && signedInUser != null) {
                        val credentialManager = remember(context) { CredentialManager.create(context) }
                        if (isAppLockEnabled && !sessionUnlocked && !skipSplashForTesting) {
                            AppLockGateScreen(
                                uid = signedInUser.uid,
                                userEmail = signedInUser.email,
                                biometricEnabled = prefs.biometricLockEnabled,
                                pinConfigured = hasActivePin,
                                pinVault = pinVault,
                                lockCycleKey = lockCycle,
                                onUnlocked = { sessionUnlocked = true },
                                onPinRecoveredAndUnlocked = { configuredPin ->
                                    val pinNowPresent = configuredPin && pinVault.hasPin(signedInUser.uid)
                                    sessionUnlocked = true
                                    scope.launch {
                                        preferencesStore.setAppPinEnabled(pinNowPresent)
                                    }
                                }
                            )
                        } else {
                            ResponsiveAppShell(
                                viewModel = vm,
                                signedInEmail = signedInUser.email,
                                signedInDisplayName = signedInUser.displayName,
                                onSignOut = {
                                    sessionUnlocked = false
                                    lockCycle += 1
                                    performSafeSignOut(
                                        credentialManager = credentialManager,
                                        scope = scope,
                                        onBeforeSignOut = { vm.prepareBackendLogoutCleanup() },
                                        onClearLocalState = {
                                            com.example.core.export.FinoraExportFileHelper.clearExportCache(app)
                                            vm.clearSensitiveMemoryOnLogout()
                                        }
                                    )
                                }
                            )
                        }
                    }
                }
            }
        }
    }
}
