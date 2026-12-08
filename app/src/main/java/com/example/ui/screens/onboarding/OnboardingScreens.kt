package com.example.ui.screens.onboarding

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import com.example.ui.icons.BusinessCenter
import androidx.compose.material.icons.rounded.CheckCircle
import com.example.ui.icons.Groups
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.core.config.BrandConfig
import com.example.core.domain.FinoraDomainEngine
import com.example.core.localization.AppLanguage
import com.example.core.localization.CountryRegionCatalog
import com.example.core.localization.CountryRegionConfig
import com.example.core.model.WorkspaceType
import com.example.ui.components.AnimatedFinoraSymbol
import com.example.ui.components.AurevaButton
import com.example.ui.components.AurevaButtonSize
import com.example.ui.components.AurevaButtonVariant
import com.example.ui.components.AurevaSearchField
import com.example.ui.components.AurevaTextField
import com.example.ui.components.BrandMarkVariant
import com.example.ui.components.EditorialLedgerSection
import com.example.ui.components.FinoraKhataLedgerIllustration
import com.example.ui.components.FinoraPersonalWealthIllustration
import com.example.ui.components.FinoraWordmarkLockup
import com.example.ui.components.FinoraWorkspacesIllustration
import com.example.ui.components.NoticeBanner
import com.example.ui.components.StatusPillTone
import com.example.ui.tokens.AurevaMotion
import com.example.ui.tokens.AurevaRadii
import com.example.ui.tokens.AurevaSpacing
import com.example.ui.tokens.LocalAurevaColors
import com.example.ui.tokens.LocalReducedMotion
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

const val FINORA_SPLASH_LOGO_DURATION_MS = 950L

/**
 * SCREEN 1 — THEME-AWARE READINESS-GATED ANIMATED SPLASH SCREEN
 * Remains visible until BOTH actual initialization (local preferences, auth, and user profile
 * resolution) AND the FINORA monogram reveal animation complete, preventing dashboard flash,
 * profile setup flash, and hidden-balance exposure without artificial long delays.
 */
@Composable
fun FinoraSplashScreen(
    isReady: Boolean = true,
    statusLabel: String = "Securing your workspace...",
    splashCycleKey: Int = 0,
    onFinished: () -> Unit
) {
    val extended = LocalAurevaColors.current
    val reducedMotion = LocalReducedMotion.current
    var minBrandingElapsed by remember(splashCycleKey, reducedMotion) { mutableStateOf(reducedMotion) }
    var visible by remember(splashCycleKey, reducedMotion) { mutableStateOf(reducedMotion) }
    var finishDispatched by remember(splashCycleKey) { mutableStateOf(false) }

    LaunchedEffect(splashCycleKey, reducedMotion) {
        visible = true
        if (!reducedMotion) {
            delay(FINORA_SPLASH_LOGO_DURATION_MS)
        }
        minBrandingElapsed = true
    }

    LaunchedEffect(isReady, minBrandingElapsed, finishDispatched) {
        if (isReady && minBrandingElapsed && !finishDispatched) {
            finishDispatched = true
            onFinished()
        }
    }

    val contentAlpha by androidx.compose.animation.core.animateFloatAsState(
        targetValue = if (visible) 1f else 0f,
        animationSpec = tween(durationMillis = AurevaMotion.duration(AurevaMotion.slowMs, reducedMotion)),
        label = "splash_content_alpha"
    )

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(listOf(extended.heroStart, extended.heroEnd)))
            .testTag("finora_splash_screen"),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
            modifier = Modifier
                .padding(AurevaSpacing.xl)
                .alpha(contentAlpha)
        ) {
            AnimatedFinoraSymbol(
                size = 88.dp,
                variant = BrandMarkVariant.DARK_SURFACE
            )
            Spacer(modifier = Modifier.height(AurevaSpacing.lg))
            Text(
                text = BrandConfig.WORDMARK_UPPER,
                style = MaterialTheme.typography.displaySmall.copy(
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 5.sp
                ),
                color = extended.heroOnGradient
            )
            Spacer(modifier = Modifier.height(AurevaSpacing.xs))
            Text(
                text = BrandConfig.TAGLINE_EN,
                style = MaterialTheme.typography.bodyLarge.copy(letterSpacing = 0.5.sp),
                color = extended.heroOnGradient.copy(alpha = 0.88f)
            )
            Spacer(modifier = Modifier.height(AurevaSpacing.xl))
            LinearProgressIndicator(
                modifier = Modifier
                    .width(148.dp)
                    .height(3.dp)
                    .clip(RoundedCornerShape(AurevaRadii.pill))
                    .testTag("finora_splash_progress"),
                color = extended.heroOnGradient,
                trackColor = extended.heroOnGradient.copy(alpha = 0.22f)
            )
            Spacer(modifier = Modifier.height(AurevaSpacing.sm))
            Text(
                text = statusLabel,
                style = MaterialTheme.typography.labelSmall,
                color = extended.heroOnGradient.copy(alpha = 0.72f)
            )
        }
    }
}

private data class WelcomeSlide(
    val badge: String,
    val title: String,
    val body: String,
    val highlights: List<String>,
    val artworkType: Int
)

/**
 * SCREEN 2 — CONSUMER WELCOME INTRODUCTION
 * Uses cohesive, theme-adaptive original vector & Canvas fintech artwork
 * (zero generic AI raster images or unrealistic credit cards).
 */
@Composable
fun WelcomeIntroScreen(
    onCompleteWelcome: () -> Unit
) {
    val extended = LocalAurevaColors.current
    val scope = rememberCoroutineScope()
    val slides = remember {
        listOf(
            WelcomeSlide(
                badge = "PERSONAL MONEY",
                title = "Clear separation for Income, Expenses & Savings.",
                body = "Track bank accounts, cash, budgets, and savings goals with dedicated views — never cluttered or confusing.",
                highlights = listOf(
                    "Starts clean with only your real financial records",
                    "Dedicated Income, Expenses & Transfers modules",
                    "Category budgets & savings progress at a glance"
                ),
                artworkType = 0
            ),
            WelcomeSlide(
                badge = "FAMILY & BUSINESS",
                title = "Separate spaces for Home, Family, and Business.",
                body = "Keep household shared expenses and business invoicing completely distinct with clear roles.",
                highlights = listOf(
                    "Split family bills and track household budgets",
                    "Manage customers, suppliers, stock & GST invoices",
                    "Switch workspaces anytime from the top bar"
                ),
                artworkType = 1
            ),
            WelcomeSlide(
                badge = "DIGITAL UDHAR KHATA",
                title = "Dedicated person-wise ledgers for money given & received.",
                body = "Know exactly who owes you and whom you owe with instant running balances and optional local phonebook autofill.",
                highlights = listOf(
                    "Separate Money Given, Money Received & Settlements",
                    "Find friends or customers fast on your device",
                    "Person-wise statements and polite reminders"
                ),
                artworkType = 2
            )
        )
    }

    val pagerState = rememberPagerState(pageCount = { slides.size })
    val isLastPage = pagerState.currentPage == slides.lastIndex

    Scaffold(
        containerColor = extended.canvasBackground,
        contentWindowInsets = WindowInsets.safeDrawing
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .testTag("finora_welcome_screen"),
            contentAlignment = Alignment.TopCenter
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 560.dp)
                    .padding(horizontal = AurevaSpacing.lg, vertical = AurevaSpacing.md),
                verticalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    FinoraWordmarkLockup(showTagline = false, iconSize = 32.dp)
                    AurevaButton(
                        text = "Skip",
                        onClick = onCompleteWelcome,
                        variant = AurevaButtonVariant.GHOST,
                        size = AurevaButtonSize.SMALL,
                        testTag = "welcome_skip_button"
                    )
                }

                HorizontalPager(
                    state = pagerState,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                ) { pageIndex ->
                    val slide = slides[pageIndex]
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .verticalScroll(rememberScrollState())
                            .padding(vertical = AurevaSpacing.sm),
                        verticalArrangement = Arrangement.Center
                    ) {
                        when (slide.artworkType) {
                            0 -> FinoraPersonalWealthIllustration()
                            1 -> FinoraWorkspacesIllustration()
                            else -> FinoraKhataLedgerIllustration()
                        }
                        Spacer(modifier = Modifier.height(AurevaSpacing.md))
                        Surface(
                            color = extended.brandEmeraldContainer,
                            shape = RoundedCornerShape(AurevaRadii.pill)
                        ) {
                            Text(
                                text = slide.badge,
                                style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 1.2.sp),
                                color = extended.brandEmerald,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp)
                            )
                        }
                        Spacer(modifier = Modifier.height(AurevaSpacing.xs))
                        Text(
                            text = slide.title,
                            style = MaterialTheme.typography.headlineMedium,
                            color = extended.textPrimary
                        )
                        Spacer(modifier = Modifier.height(AurevaSpacing.xs))
                        Text(
                            text = slide.body,
                            style = MaterialTheme.typography.bodyLarge,
                            color = extended.textSecondary
                        )
                        Spacer(modifier = Modifier.height(AurevaSpacing.md))
                        EditorialLedgerSection {
                            slide.highlights.forEachIndexed { idx, line ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = AurevaSpacing.md, vertical = 11.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(8.dp)
                                            .clip(CircleShape)
                                            .background(extended.brandEmerald)
                                    )
                                    Spacer(modifier = Modifier.width(AurevaSpacing.sm))
                                    Text(
                                        text = line,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = extended.textPrimary
                                    )
                                }
                                if (idx < slide.highlights.lastIndex) {
                                    HorizontalDivider(
                                        color = extended.subtleBorder.copy(alpha = 0.65f),
                                        modifier = Modifier.padding(horizontal = AurevaSpacing.md)
                                    )
                                }
                            }
                        }
                    }
                }

                Column(verticalArrangement = Arrangement.spacedBy(AurevaSpacing.md)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        repeat(slides.size) { index ->
                            val active = pagerState.currentPage == index
                            Box(
                                modifier = Modifier
                                    .padding(horizontal = 4.dp)
                                    .height(7.dp)
                                    .width(if (active) 28.dp else 7.dp)
                                    .clip(RoundedCornerShape(4.dp))
                                    .background(if (active) extended.brandEmerald else extended.subtleBorder)
                            )
                        }
                    }

                    AurevaButton(
                        text = if (isLastPage) "Get Started" else "Next",
                        onClick = {
                            if (isLastPage) {
                                onCompleteWelcome()
                            } else {
                                scope.launch { pagerState.animateScrollToPage(pagerState.currentPage + 1) }
                            }
                        },
                        variant = AurevaButtonVariant.PRIMARY,
                        size = AurevaButtonSize.LARGE,
                        trailingIcon = Icons.AutoMirrored.Rounded.ArrowForward,
                        modifier = Modifier.fillMaxWidth(),
                        testTag = if (isLastPage) "welcome_get_started_button" else "welcome_next_button"
                    )
                }
            }
        }
    }
}

/**
 * PROGRESSIVE PROFILE ONBOARDING — ONE LOGICAL QUESTION PER SCREEN
 * Step 1: Your Name
 * Step 2: Preferred Language
 * Step 3: Primary Workspace
 * Step 4: Primary Currency
 *
 * Smooth transitions, large readable option cards, never asks for Aadhaar/PAN/bank passwords,
 * never spams sounds, and preserves full backward compatibility with existing callbacks.
 */
@Composable
fun ProfileSetupScreen(
    initialDisplayName: String,
    initialLanguage: AppLanguage,
    initialCurrency: String,
    onContinue: (
        displayName: String,
        language: AppLanguage,
        currency: String,
        countryRegion: String?,
        ageRange: String?,
        preferredCategories: List<String>,
        onResult: (String?) -> Unit
    ) -> Unit,
    onSkipOptionalAndContinue: () -> Unit,
    onSelectPrimaryWorkspace: (WorkspaceType) -> Unit = {},
    onApplyCountrySelection: (CountryRegionConfig, String, AppLanguage) -> Unit = { _, _, _ -> }
) {
    val extended = LocalAurevaColors.current
    val reducedMotion = LocalReducedMotion.current
    val suggestedCountry = remember { CountryRegionCatalog.suggestFromDeviceLocale() }

    var subStep by remember { mutableIntStateOf(0) } // 0=Name, 1=Country, 2=Language, 3=Workspace, 4=Currency
    var displayName by remember(initialDisplayName) { mutableStateOf(initialDisplayName) }
    var selectedCountry by remember { mutableStateOf(suggestedCountry) }
    var countrySearchQuery by remember { mutableStateOf("") }
    var selectedLanguage by remember(initialLanguage) { mutableStateOf(initialLanguage) }
    var selectedWorkspace by remember { mutableStateOf(WorkspaceType.PERSONAL) }
    var selectedCurrency by remember(initialCurrency) { mutableStateOf(initialCurrency) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var saving by remember { mutableStateOf(false) }

    val totalSteps = 5
    val progress = (subStep + 1).toFloat() / totalSteps.toFloat()

    Scaffold(
        containerColor = extended.canvasBackground,
        contentWindowInsets = WindowInsets.safeDrawing
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .testTag("profile_setup_screen"),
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
                            text = "QUICK SETUP • ${subStep + 1} OF $totalSteps",
                            style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 1.2.sp),
                            color = extended.brandEmerald
                        )
                        AurevaButton(
                            text = "Skip Setup",
                            onClick = onSkipOptionalAndContinue,
                            variant = AurevaButtonVariant.GHOST,
                            size = AurevaButtonSize.SMALL,
                            testTag = "profile_setup_skip_button"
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

                    AnimatedContent(
                        targetState = subStep,
                        transitionSpec = {
                            val dur = AurevaMotion.duration(220, reducedMotion)
                            val forward = targetState >= initialState
                            (slideInHorizontally(tween(dur)) { if (forward) it / 4 else -it / 4 } + fadeIn(tween(dur))) togetherWith
                                (slideOutHorizontally(tween(dur)) { if (forward) -it / 4 else it / 4 } + fadeOut(tween(dur)))
                        },
                        label = "profile_onboarding_step"
                    ) { step ->
                        Column(verticalArrangement = Arrangement.spacedBy(AurevaSpacing.md)) {
                            when (step) {
                                0 -> {
                                    Text(
                                        text = "What should we call you?",
                                        style = MaterialTheme.typography.headlineMedium,
                                        color = extended.textPrimary
                                    )
                                    Text(
                                        text = "We use your name to personalize your workspace greeting. You can edit it anytime in Settings.",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = extended.textSecondary
                                    )
                                    AurevaTextField(
                                        value = displayName,
                                        onValueChange = { displayName = it; errorMessage = null },
                                        label = "Your Name",
                                        placeholder = "e.g., Aarav Sharma",
                                        errorText = errorMessage,
                                        testTag = "onboarding_display_name_input"
                                    )
                                    NoticeBanner(
                                        title = "Privacy First",
                                        message = "FINORA never asks for Aadhaar, PAN, Date of Birth, or bank passwords.",
                                        icon = Icons.Rounded.Lock,
                                        tone = StatusPillTone.EMERALD
                                    )
                                }

                                1 -> {
                                    Text(
                                        text = "Which country do you live in?",
                                        style = MaterialTheme.typography.headlineMedium,
                                        color = extended.textPrimary
                                    )
                                    Text(
                                        text = "Automatically configures your currency, number grouping, date format, and week start. Change anytime in Regional Settings.",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = extended.textSecondary
                                    )
                                    NoticeBanner(
                                        title = "Suggested from device locale: ${suggestedCountry.flagEmoji} ${suggestedCountry.countryName}",
                                        message = "${suggestedCountry.currencySymbol} ${suggestedCountry.defaultCurrency} • ${suggestedCountry.dateFormatPattern.label} • ${suggestedCountry.digitGrouping.label}",
                                        icon = Icons.Rounded.CheckCircle,
                                        tone = StatusPillTone.EMERALD
                                    )
                                    AurevaSearchField(
                                        query = countrySearchQuery,
                                        onQueryChange = { countrySearchQuery = it },
                                        placeholder = "Search country or currency (e.g., India, USD, UAE)",
                                        testTag = "onboarding_country_search_input"
                                    )
                                    val matchingCountries = remember(countrySearchQuery) {
                                        CountryRegionCatalog.search(countrySearchQuery)
                                    }
                                    matchingCountries.forEach { country ->
                                        OnboardingLargeChoiceCard(
                                            title = "${country.flagEmoji} ${country.countryName}",
                                            subtitle = "${country.defaultCurrency} (${country.currencySymbol.trim()}) • ${country.dateFormatPattern.label} • ${country.digitGrouping.label}",
                                            selected = selectedCountry.isoCode == country.isoCode,
                                            testTag = "onboarding_country_${country.isoCode}",
                                            onClick = {
                                                selectedCountry = country
                                                selectedCurrency = country.defaultCurrency
                                                selectedLanguage = country.defaultLanguage
                                            }
                                        )
                                    }
                                }

                                2 -> {
                                    Text(
                                        text = "Choose your preferred language",
                                        style = MaterialTheme.typography.headlineMedium,
                                        color = extended.textPrimary
                                    )
                                    Text(
                                        text = "Switch between English, Hindi, Hinglish, French, or Arabic anytime.",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = extended.textSecondary
                                    )
                                    AppLanguage.entries.forEach { lang ->
                                        OnboardingLargeChoiceCard(
                                            title = lang.nativeLabel,
                                            subtitle = when (lang) {
                                                AppLanguage.ENGLISH -> "Standard English interface & reports"
                                                AppLanguage.HINDI -> "स्पष्ट देवनागरी हिंदी इंटरफ़ेस"
                                                AppLanguage.HINGLISH -> "Simple everyday Hindi + English mix"
                                                AppLanguage.FRENCH -> "Interface claire en français"
                                                AppLanguage.ARABIC -> "واجهة عربية كاملة مع دعم الاتجاه من اليمين لليسار (RTL)"
                                            },
                                            selected = selectedLanguage == lang,
                                            testTag = "onboarding_lang_${lang.code}",
                                            onClick = { selectedLanguage = lang }
                                        )
                                    }
                                }

                                3 -> {
                                    Text(
                                        text = "Which workspace do you want to start in?",
                                        style = MaterialTheme.typography.headlineMedium,
                                        color = extended.textPrimary
                                    )
                                    Text(
                                        text = "All workspaces remain available in FINORA — you can switch or create more anytime.",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = extended.textSecondary
                                    )
                                    listOf(
                                        Triple(WorkspaceType.PERSONAL, "Daily income, expenses, budgets, savings & Khata", Icons.Rounded.Person),
                                        Triple(WorkspaceType.FAMILY, "Shared household budgets, members & bill splitting", Icons.Rounded.Groups),
                                        Triple(WorkspaceType.BUSINESS, "Customers, suppliers, cash book, stock & GST invoices", Icons.Rounded.BusinessCenter)
                                    ).forEach { (wsType, desc, icon) ->
                                        OnboardingLargeChoiceCard(
                                            title = wsType.displayTitle,
                                            subtitle = desc,
                                            selected = selectedWorkspace == wsType,
                                            icon = icon,
                                            testTag = "onboarding_ws_${wsType.id}",
                                            onClick = { selectedWorkspace = wsType }
                                        )
                                    }
                                }

                                else -> {
                                    Text(
                                        text = "Select your primary currency",
                                        style = MaterialTheme.typography.headlineMedium,
                                        color = extended.textPrimary
                                    )
                                    Text(
                                        text = "Used across your summaries, budgets, and reports.",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = extended.textSecondary
                                    )
                                    val currencyLabels = mapOf(
                                        "INR" to "₹ Indian Rupee (INR)",
                                        "USD" to "$ US Dollar (USD)",
                                        "EUR" to "€ Euro (EUR)",
                                        "GBP" to "£ British Pound (GBP)",
                                        "AED" to "د.إ UAE Dirham (AED)",
                                        "CAD" to "CA$ Canadian Dollar (CAD)",
                                        "AUD" to "A$ Australian Dollar (AUD)",
                                        "SGD" to "S$ Singapore Dollar (SGD)",
                                        "JPY" to "¥ Japanese Yen (JPY)"
                                    )
                                    FinoraDomainEngine.supportedCurrencies.forEach { code ->
                                        OnboardingLargeChoiceCard(
                                            title = currencyLabels[code] ?: code,
                                            subtitle = "Primary reporting currency",
                                            selected = selectedCurrency == code,
                                            testTag = "onboarding_currency_$code",
                                            onClick = { selectedCurrency = code }
                                        )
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
                    if (subStep > 0) {
                        AurevaButton(
                            text = "Back",
                            onClick = { subStep = (subStep - 1).coerceAtLeast(0); errorMessage = null },
                            variant = AurevaButtonVariant.OUTLINE,
                            size = AurevaButtonSize.LARGE,
                            leadingIcon = Icons.AutoMirrored.Rounded.ArrowBack,
                            modifier = Modifier.weight(0.42f),
                            testTag = "profile_setup_back_button"
                        )
                    }
                    AurevaButton(
                        text = if (subStep < totalSteps - 1) "Continue" else "Save & Continue",
                        onClick = {
                            if (subStep == 0 && displayName.trim().isEmpty()) {
                                errorMessage = "Please enter your name or tap Skip Setup."
                                return@AurevaButton
                            }
                            if (subStep < totalSteps - 1) {
                                subStep++
                            } else {
                                saving = true
                                onSelectPrimaryWorkspace(selectedWorkspace)
                                onApplyCountrySelection(selectedCountry, selectedCurrency, selectedLanguage)
                                onContinue(
                                    displayName.trim().ifBlank { "FINORA Member" },
                                    selectedLanguage,
                                    selectedCurrency,
                                    selectedCountry.countryName,
                                    null,
                                    listOf("Groceries & Essentials", "Utilities & Bills")
                                ) { err ->
                                    saving = false
                                    errorMessage = err
                                }
                            }
                        },
                        loading = saving,
                        size = AurevaButtonSize.LARGE,
                        trailingIcon = Icons.AutoMirrored.Rounded.ArrowForward,
                        modifier = Modifier.weight(1f),
                        testTag = "profile_setup_continue_button"
                    )
                }
            }
        }
    }
}

@Composable
internal fun OnboardingLargeChoiceCard(
    title: String,
    subtitle: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    testTag: String? = null
) {
    val extended = LocalAurevaColors.current
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 68.dp)
            .clip(RoundedCornerShape(AurevaRadii.lg))
            .clickable(onClick = onClick)
            .let { if (testTag != null) it.testTag(testTag) else it },
        color = if (selected) extended.brandEmeraldContainer else extended.cardSurface,
        shape = RoundedCornerShape(AurevaRadii.lg),
        border = BorderStroke(
            width = if (selected) 2.dp else 1.dp,
            color = if (selected) extended.brandEmerald else extended.subtleBorder
        )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = AurevaSpacing.md, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                modifier = Modifier.weight(1f),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(AurevaSpacing.sm)
            ) {
                if (icon != null) {
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(RoundedCornerShape(AurevaRadii.md))
                            .background(
                                if (selected) extended.brandEmerald.copy(alpha = 0.16f)
                                else extended.elevatedSurface
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = icon,
                            contentDescription = null,
                            tint = if (selected) extended.brandEmerald else extended.textSecondary,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = extended.textPrimary
                    )
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = extended.textSecondary
                    )
                }
            }
            if (selected) {
                Spacer(modifier = Modifier.width(AurevaSpacing.xs))
                Icon(
                    imageVector = Icons.Rounded.CheckCircle,
                    contentDescription = "Selected",
                    tint = extended.brandEmerald,
                    modifier = Modifier.size(22.dp)
                )
            }
        }
    }
}
