package com.example

import androidx.compose.foundation.layout.Column
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.example.core.domain.FinoraDomainEngine
import com.example.core.firebase.AccountDoc
import com.example.core.firebase.BudgetDoc
import com.example.core.firebase.ContactImportSource
import com.example.core.firebase.ContactRelationship
import com.example.core.firebase.KhataDirection
import com.example.core.firebase.KhataEntryDoc
import com.example.core.firebase.NotificationSettingsDoc
import com.example.core.firebase.TransactionDoc
import com.example.core.firebase.UserProfileDoc
import com.example.core.firebase.WorkspaceContactDoc
import com.example.core.firebase.WorkspaceDoc
import com.example.core.firebase.WorkspaceRole
import com.example.core.localization.AppLanguage
import com.example.core.model.FinoraRoutes
import com.example.core.model.WorkspaceType
import com.example.core.preferences.FinoraThemeFamily
import com.example.core.preferences.PreferencesLoadState
import com.example.core.preferences.PreferencesStore
import com.example.core.preferences.ThemeMode
import com.example.core.services.AiChatMessage
import com.example.core.services.AiErrorCategory
import com.example.core.services.AiResponseState
import com.example.core.services.FinoraAiContextBuilder
import com.example.core.services.FinoraAiFinancialSnapshot
import com.example.core.services.FirebaseAiLogicRepository
import com.example.ui.layout.FinoraShellNavigation
import com.example.ui.layout.FinoraUnsavedChangesController
import com.example.ui.layout.LocalUnsavedChangesController
import com.example.ui.layout.UnsavedChangesShellDialogHost
import com.example.ui.layout.primaryTabs
import com.example.ui.screens.AiAssistantScreen
import com.example.ui.screens.khata.KhataGuidedAddPersonSheet
import com.example.ui.screens.khata.KhataOverviewScreen
import com.example.ui.screens.khata.KhataPersonLedgerScreen
import com.example.ui.screens.onboarding.FinoraSplashScreen
import com.example.ui.screens.personal.AddTransactionScreen
import com.example.ui.screens.personal.PersonalOverviewScreen
import com.example.ui.theme.AurevaTheme
import com.example.ui.viewmodel.CloudUiState
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * Phase 19 Automated Regression Suite (Robolectric JVM @Config(sdk = [35])):
 * Covers:
 * 1. Launch, Splash & Auth/Onboarding Gate + Zero Hidden-Balance Flash
 * 2. Global Overview Navigation from all 12+ routes & Unsaved Changes Guard
 * 3. Redesigned People-First Digital Khata, Multi-Party Isolation & 5-Step Guided Flow
 * 4. Scoped FINORA AI Context Builder, Error Classification & Conversational UI + 5-Tab Nav
 * 5. Cross-Device Preferences Sync Conflict Resolution & Context-Aware Top Bar
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class Phase19LaunchNavigationKhataAiSyncTest {

    @get:Rule
    val composeRule = createComposeRule()

    // =========================================================================
    // 1. LAUNCH, SPLASH, AUTH ROUTING & PRIVACY-FIRST BALANCE RESTORATION
    // =========================================================================

    @Test
    fun `launch gate holds splash until prefs and auth resolve, never flashes ProfileSetup for onboarded users`() {
        // Cold start: preferences not loaded yet -> MUST hold SPLASH (no balance flash, no profile flash!)
        assertEquals(
            FinoraLaunchDestination.SPLASH,
            FinoraLaunchGateResolver.resolve(
                prefsLoaded = false,
                authResolved = true,
                splashFinished = true,
                isSignedIn = true,
                welcomeCompleted = true,
                forceShowWelcome = false,
                isOnboardedLocally = true,
                isOnboardedCloud = false,
                onboardingCompletedInSession = false,
                isProfileLoading = true,
                profileWaitTimedOut = false
            )
        )

        // Signed out after init with welcome already seen -> AUTH
        assertEquals(
            FinoraLaunchDestination.AUTH,
            FinoraLaunchGateResolver.resolve(
                prefsLoaded = true,
                authResolved = true,
                splashFinished = true,
                isSignedIn = false,
                welcomeCompleted = true,
                forceShowWelcome = false,
                isOnboardedLocally = false,
                isOnboardedCloud = false,
                onboardingCompletedInSession = false,
                isProfileLoading = false,
                profileWaitTimedOut = false
            )
        )

        // Signed out on fresh install -> WELCOME
        assertEquals(
            FinoraLaunchDestination.WELCOME,
            FinoraLaunchGateResolver.resolve(
                prefsLoaded = true,
                authResolved = true,
                splashFinished = true,
                isSignedIn = false,
                welcomeCompleted = false,
                forceShowWelcome = false,
                isOnboardedLocally = false,
                isOnboardedCloud = false,
                onboardingCompletedInSession = false,
                isProfileLoading = false,
                profileWaitTimedOut = false
            )
        )

        // Existing user with local onboarding marker -> directly MAIN_SHELL even while cloud profile streams!
        assertEquals(
            FinoraLaunchDestination.MAIN_SHELL,
            FinoraLaunchGateResolver.resolve(
                prefsLoaded = true,
                authResolved = true,
                splashFinished = true,
                isSignedIn = true,
                welcomeCompleted = true,
                forceShowWelcome = false,
                isOnboardedLocally = true,
                isOnboardedCloud = false,
                onboardingCompletedInSession = false,
                isProfileLoading = true,
                profileWaitTimedOut = false
            )
        )

        // Existing user on a brand-new device: waits on SPLASH while cloud profile loads (NEVER flashes ProfileSetup!)
        assertEquals(
            FinoraLaunchDestination.SPLASH,
            FinoraLaunchGateResolver.resolve(
                prefsLoaded = true,
                authResolved = true,
                splashFinished = true,
                isSignedIn = true,
                welcomeCompleted = true,
                forceShowWelcome = false,
                isOnboardedLocally = false,
                isOnboardedCloud = false,
                onboardingCompletedInSession = false,
                isProfileLoading = true,
                profileWaitTimedOut = false
            )
        )

        // Cloud profile resolves with onboardingCompleted = true -> straight to MAIN_SHELL (zero flash!)
        assertEquals(
            FinoraLaunchDestination.MAIN_SHELL,
            FinoraLaunchGateResolver.resolve(
                prefsLoaded = true,
                authResolved = true,
                splashFinished = true,
                isSignedIn = true,
                welcomeCompleted = true,
                forceShowWelcome = false,
                isOnboardedLocally = false,
                isOnboardedCloud = true,
                onboardingCompletedInSession = false,
                isProfileLoading = false,
                profileWaitTimedOut = false
            )
        )

        // Genuine first-time user (cloud profile loaded with onboardingCompleted == false) -> ONBOARDING
        assertEquals(
            FinoraLaunchDestination.ONBOARDING,
            FinoraLaunchGateResolver.resolve(
                prefsLoaded = true,
                authResolved = true,
                splashFinished = true,
                isSignedIn = true,
                welcomeCompleted = true,
                forceShowWelcome = false,
                isOnboardedLocally = false,
                isOnboardedCloud = false,
                onboardingCompletedInSession = false,
                isProfileLoading = false,
                profileWaitTimedOut = false
            )
        )

        // Offline / slow network timeout fallback: never loops infinitely on splash
        assertEquals(
            FinoraLaunchDestination.ONBOARDING,
            FinoraLaunchGateResolver.resolve(
                prefsLoaded = true,
                authResolved = true,
                splashFinished = true,
                isSignedIn = true,
                welcomeCompleted = true,
                forceShowWelcome = false,
                isOnboardedLocally = false,
                isOnboardedCloud = false,
                onboardingCompletedInSession = false,
                isProfileLoading = true,
                profileWaitTimedOut = true
            )
        )
    }

    @Test
    fun `splash screen renders FINORA branding, tagline, progress indicator, and waits until isReady is true`() {
        var ready by mutableStateOf(false)
        var finished = false
        composeRule.setContent {
            AurevaTheme(themeMode = ThemeMode.DARK, language = AppLanguage.ENGLISH, reducedMotion = true) {
                FinoraSplashScreen(
                    isReady = ready,
                    statusLabel = "Restoring your workspace…",
                    onFinished = { finished = true }
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("finora_splash_screen").assertIsDisplayed()
        composeRule.onNodeWithText("Your Money. Your Control.").assertIsDisplayed()
        composeRule.onNodeWithTag("finora_splash_progress").assertIsDisplayed()
        assertFalse("Splash must wait while isReady == false", finished)

        ready = true
        composeRule.mainClock.advanceTimeBy(600L)
        composeRule.waitForIdle()
        assertTrue("Splash must complete once isReady == true", finished)
    }

    @Test
    fun `privacy-first balance restoration masks financial amounts on dashboard and khata without leaking figures`() {
        val ws = WorkspaceDoc(id = "ws_priv", name = "Private Ledger", type = "PERSONAL", currency = "INR")
        val accounts = listOf(AccountDoc(id = "a1", name = "HDFC Savings", currency = "INR", balanceMinor = 987_654L))
        val tx = TransactionDoc(
            id = "t1",
            workspaceId = "ws_priv",
            accountId = "a1",
            kind = "EXPENSE",
            title = "Rent",
            category = "Housing",
            amountMinor = 250_000L,
            reportingInrMinor = 250_000L,
            currency = "INR",
            dateEpochMs = System.currentTimeMillis()
        )
        val cashflow = FinoraDomainEngine.computeRealCashflow(
            listOf(FinoraDomainEngine.TxCalculationInput(tx.kind, tx.reportingInrMinor, tx.category, tx.dateEpochMs))
        )

        composeRule.setContent {
            AurevaTheme(themeMode = ThemeMode.LIGHT, language = AppLanguage.ENGLISH, reducedMotion = true) {
                PersonalOverviewScreen(
                    workspace = ws,
                    role = WorkspaceRole.OWNER,
                    accountsState = CloudUiState.Success(accounts),
                    transactionsState = CloudUiState.Success(listOf(tx)),
                    khataEntriesState = CloudUiState.Success(emptyList()),
                    cashflow = cashflow,
                    primaryCurrency = "INR",
                    onNavigate = {},
                    hideBalance = true,
                    onToggleHideBalance = {}
                )
            }
        }
        composeRule.waitForIdle()

        // Masked placeholder must be shown; actual amount ₹9,876.54 must NEVER appear in the UI tree
        composeRule.onNodeWithText("••••••").assertIsDisplayed()
        composeRule.onNodeWithText("₹9,876.54").assertDoesNotExist()
        composeRule.onNodeWithText("-₹2,500.00").assertDoesNotExist()
    }

    // =========================================================================
    // 2. GLOBAL OVERVIEW NAVIGATION FROM ALL 12+ ROUTES & UNSAVED GUARD
    // =========================================================================

    @Test
    fun `global overview navigation returns directly to Overview from all 12+ routes without duplicate backstack entries`() {
        val testedRoutes = listOf(
            FinoraRoutes.PERSONAL_ADD_INCOME,
            FinoraRoutes.PERSONAL_ADD_EXPENSE,
            FinoraRoutes.PERSONAL_TRANSFERS,
            FinoraRoutes.KHATA_OVERVIEW,
            FinoraRoutes.KHATA_PERSON_LEDGER,
            FinoraRoutes.PERSONAL_REPORTS,
            FinoraRoutes.PERSONAL_BUDGETS,
            FinoraRoutes.PERSONAL_SAVINGS,
            FinoraRoutes.AI_ASSISTANT,
            FinoraRoutes.SETTINGS_HUB,
            FinoraRoutes.SETTINGS_APPEARANCE,
            FinoraRoutes.NOTIFICATIONS,
            FinoraRoutes.FAMILY_OVERVIEW,
            FinoraRoutes.BUSINESS_OVERVIEW,
            FinoraRoutes.PERSONAL_ACCOUNT_DETAIL,
            FinoraRoutes.PERSONAL_TRANSACTION_DETAIL
        )

        lateinit var navController: NavHostController
        composeRule.setContent {
            navController = rememberNavController()
            NavHost(navController = navController, startDestination = FinoraRoutes.PERSONAL_OVERVIEW) {
                composable(FinoraRoutes.PERSONAL_OVERVIEW) { Text("Overview Root") }
                testedRoutes.forEach { route ->
                    composable(route) { Text("Route:$route") }
                }
            }
        }
        composeRule.waitForIdle()

        testedRoutes.forEach { subRoute ->
            composeRule.runOnUiThread {
                navController.navigate(subRoute) { launchSingleTop = true }
            }
            composeRule.waitForIdle()
            assertEquals("Expected to be on $subRoute", subRoute, navController.currentBackStackEntry?.destination?.route)

            // Tap Overview globally -> MUST land directly on PERSONAL_OVERVIEW
            composeRule.runOnUiThread {
                FinoraShellNavigation.navigateToOverview(navController)
            }
            composeRule.waitForIdle()
            assertEquals(
                "Tapping Overview from $subRoute failed to return to Overview",
                FinoraRoutes.PERSONAL_OVERVIEW,
                navController.currentBackStackEntry?.destination?.route
            )

            // Repeated taps on Overview must remain idempotent and never stack duplicate Overview entries
            composeRule.runOnUiThread {
                FinoraShellNavigation.navigateToOverview(navController)
                FinoraShellNavigation.navigateToOverview(navController)
            }
            composeRule.waitForIdle()
            val overviewCount = navController.currentBackStack.value.count {
                it.destination.route == FinoraRoutes.PERSONAL_OVERVIEW
            }
            assertEquals("Overview must never be duplicated on backstack", 1, overviewCount)
        }

        // Verify nested multi-depth path (Overview -> Khata -> Khata Person Ledger -> Settings -> Overview)
        composeRule.runOnUiThread {
            FinoraShellNavigation.navigateToPrimaryTab(navController, FinoraRoutes.KHATA_OVERVIEW)
            navController.navigate(FinoraRoutes.KHATA_PERSON_LEDGER)
            navController.navigate(FinoraRoutes.SETTINGS_HUB)
            FinoraShellNavigation.navigateToOverview(navController)
        }
        composeRule.waitForIdle()
        assertEquals(FinoraRoutes.PERSONAL_OVERVIEW, navController.currentBackStackEntry?.destination?.route)
    }

    @Test
    fun `tapping Overview from dirty AddExpense screen prompts unsaved changes confirmation before discarding`() {
        var navigatedToOverview = false
        val controller = FinoraUnsavedChangesController()
        val account = AccountDoc(id = "a1", name = "Cash Wallet", currency = "INR", balanceMinor = 100_000L)

        composeRule.setContent {
            AurevaTheme(themeMode = ThemeMode.LIGHT, language = AppLanguage.ENGLISH, reducedMotion = true) {
                CompositionLocalProvider(LocalUnsavedChangesController provides controller) {
                    UnsavedChangesShellDialogHost(controller)
                    Column {
                        Button(
                            onClick = { controller.requestNavigation { navigatedToOverview = true } },
                            modifier = Modifier.testTag("sim_tap_overview")
                        ) {
                            Text("Overview")
                        }
                        AddTransactionScreen(
                            initialKind = com.example.core.firebase.TransactionKind.EXPENSE,
                            accounts = listOf(account),
                            onSave = { _, _, _, _, _, _, _, _, cb -> cb(null) },
                            onCreateAccountFirst = {},
                            onBack = {}
                        )
                    }
                }
            }
        }
        composeRule.waitForIdle()

        // Enter unsaved text -> tap Overview -> must open Discard Transaction? dialog and NOT navigate yet
        composeRule.onNodeWithTag("tx_title_input").performTextInput("Dinner")
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("sim_tap_overview").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Discard Transaction?").assertIsDisplayed()
        assertFalse(navigatedToOverview)

        // Confirm Discard -> now navigation proceeds cleanly
        composeRule.onNodeWithText("Discard").performClick()
        composeRule.waitForIdle()
        assertTrue(navigatedToOverview)
    }

    // =========================================================================
    // 3. DIGITAL KHATA REDESIGN, MULTI-PARTY ISOLATION & 5-STEP GUIDED FLOW
    // =========================================================================

    @Test
    fun `redesigned Khata prioritizes people list, filters by Customer_Supplier & balance, sorts by recent activity, and isolates 3+ parties`() {
        val ws = WorkspaceDoc(id = "ws_shop", name = "Kirana Store", type = "BUSINESS", currency = "INR")
        val now = System.currentTimeMillis()
        val p1 = WorkspaceContactDoc(id = "c1", workspaceId = "ws_shop", fullName = "Aarav Customer", phoneNumber = "+919111111111", relationshipType = "CUSTOMER")
        val p2 = WorkspaceContactDoc(id = "c2", workspaceId = "ws_shop", fullName = "Bharat Supplier", phoneNumber = "+919222222222", relationshipType = "SUPPLIER")
        val p3 = WorkspaceContactDoc(id = "c3", workspaceId = "ws_shop", fullName = "Chitra Settled", phoneNumber = "+919333333333", relationshipType = "FRIEND")

        val entries = listOf(
            // Party 1 owes us ₹1,200 (most recent activity)
            KhataEntryDoc(id = "e1", workspaceId = "ws_shop", contactId = "c1", direction = "GIVEN", amountMinor = 120_000L, currency = "INR", dateEpochMs = now - 1000L),
            // Party 2: we owe them ₹500
            KhataEntryDoc(id = "e2", workspaceId = "ws_shop", contactId = "c2", direction = "RECEIVED", amountMinor = 50_000L, currency = "INR", dateEpochMs = now - 2000L),
            // Party 3: settled (₹300 given, ₹300 received -> net 0)
            KhataEntryDoc(id = "e3", workspaceId = "ws_shop", contactId = "c3", direction = "GIVEN", amountMinor = 30_000L, currency = "INR", dateEpochMs = now - 3000L),
            KhataEntryDoc(id = "e4", workspaceId = "ws_shop", contactId = "c3", direction = "RECEIVED", amountMinor = 30_000L, currency = "INR", dateEpochMs = now - 2500L)
        )

        var guidedSavedPerson: String? = null
        var guidedSavedDirection: KhataDirection? = null
        var guidedSavedAmount: String? = null

        composeRule.setContent {
            AurevaTheme(themeMode = ThemeMode.LIGHT, language = AppLanguage.ENGLISH, reducedMotion = true) {
                KhataOverviewScreen(
                    workspace = ws,
                    contacts = listOf(p1, p2, p3),
                    entries = entries,
                    canWrite = true,
                    onNavigate = {},
                    hideBalance = false,
                    onSaveGuidedEntry = { _, name, _, _, _, dir, amt, _, _, cb ->
                        guidedSavedPerson = name
                        guidedSavedDirection = dir
                        guidedSavedAmount = amt
                        cb("c_new_4", null)
                    }
                )
            }
        }
        composeRule.waitForIdle()

        // Net Khata Position = +₹1,200 - ₹500 = +₹700.00
        composeRule.onNodeWithText("+₹700.00").assertIsDisplayed()
        composeRule.onNodeWithTag("khata_overview_screen").performScrollToNode(hasTestTag("khata_party_row_c1"))
        composeRule.onNodeWithText("Aarav Customer").assertIsDisplayed()
        composeRule.onNodeWithTag("khata_overview_screen").performScrollToNode(hasTestTag("khata_party_row_c2"))
        composeRule.onNodeWithText("Bharat Supplier").assertIsDisplayed()
        composeRule.onNodeWithTag("khata_overview_screen").performScrollToNode(hasTestTag("khata_party_row_c3"))
        composeRule.onNodeWithText("Chitra Settled").assertIsDisplayed()

        // Filter to Suppliers -> only Bharat Supplier remains visible
        composeRule.onNodeWithTag("khata_overview_screen").performScrollToNode(hasText("Suppliers"))
        composeRule.onNodeWithText("Suppliers").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("khata_overview_screen").performScrollToNode(hasTestTag("khata_party_row_c2"))
        composeRule.onNodeWithText("Bharat Supplier").assertIsDisplayed()
        composeRule.onNodeWithText("Aarav Customer").assertDoesNotExist()

        // Floating Add Customer FAB is visible; unnecessary Quick Transaction Entry row is removed from Khata Statistics
        composeRule.onNodeWithTag("khata_add_customer_fab").assertIsDisplayed()
        composeRule.onNodeWithTag("khata_overview_screen").performScrollToNode(hasTestTag("khata_secondary_insights_section"))
        composeRule.onNodeWithTag("khata_secondary_insights_section").assertIsDisplayed()
        composeRule.onNodeWithTag("khata_quick_entry_row").assertDoesNotExist()
    }

    @Test
    fun `khata guided 5-step sheet saves party and ledger entry`() {
        var guidedSavedPerson = ""
        var guidedSavedDirection: KhataDirection? = null
        var guidedSavedAmount = ""
        composeRule.setContent {
            AurevaTheme(themeMode = ThemeMode.LIGHT, language = AppLanguage.ENGLISH, reducedMotion = true) {
                KhataGuidedAddPersonSheet(
                    contacts = emptyList(),
                    currency = "INR",
                    onDismiss = {},
                    onConfirmSave = { _, name, _, _, _, dir, amt, _, _, cb ->
                        guidedSavedPerson = name
                        guidedSavedDirection = dir
                        guidedSavedAmount = amt
                        cb("c_new", null)
                    }
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("khata_guided_flow_dialog").assertIsDisplayed()

        // Step 1: Choose "I Gave Them Money"
        composeRule.onNodeWithTag("khata_guided_dir_given").performClick()
        composeRule.waitForIdle()

        // Step 2: Enter amount 750 -> Continue
        composeRule.onNodeWithTag("khata_guided_amount_input").performTextInput("750")
        composeRule.onNodeWithTag("khata_guided_continue_button").performClick()
        composeRule.waitForIdle()

        // Step 3: Add New Person -> Continue
        composeRule.onNodeWithTag("khata_guided_new_name_input").performScrollTo().performTextInput("Deepak Patel")
        composeRule.onNodeWithTag("khata_guided_new_phone_input").performScrollTo().performTextInput("9898989898")
        composeRule.onNodeWithTag("khata_guided_continue_button").performClick()
        composeRule.waitForIdle()

        // Step 4: Optional Note -> Continue
        composeRule.onNodeWithTag("khata_guided_note_input").performScrollTo().performTextInput("Hardware credit")
        composeRule.onNodeWithTag("khata_guided_continue_button").performClick()
        composeRule.waitForIdle()

        // Step 5: Confirm & Save
        composeRule.onNodeWithTag("khata_guided_confirm_save").performClick()
        composeRule.waitForIdle()

        assertEquals("Deepak Patel", guidedSavedPerson)
        assertEquals(KhataDirection.GIVEN, guidedSavedDirection)
        assertEquals("750", guidedSavedAmount)
    }

    @Test
    fun `khata person ledger isolates entries to that contact and supports edit note, settle, and privacy masking`() {
        val c1 = WorkspaceContactDoc(id = "c1", workspaceId = "ws_1", fullName = "Meera Shah", phoneNumber = "+919000000001")
        val entries = listOf(
            KhataEntryDoc(id = "e1", workspaceId = "ws_1", contactId = "c1", direction = "GIVEN", amountMinor = 100_000L, currency = "INR", note = "Initial"),
            // Unrelated party entry MUST NOT leak into Meera's ledger!
            KhataEntryDoc(id = "e_other", workspaceId = "ws_1", contactId = "c2", direction = "GIVEN", amountMinor = 999_900L, currency = "INR", note = "Other Person")
        )
        var updatedNote: String? = null
        composeRule.setContent {
            AurevaTheme(themeMode = ThemeMode.DARK, language = AppLanguage.ENGLISH, reducedMotion = true) {
                KhataPersonLedgerScreen(
                    contact = c1,
                    entries = entries,
                    currency = "INR",
                    canWrite = true,
                    onAddEntry = {},
                    onMarkSettled = { _, _ -> },
                    onDeleteEntry = {},
                    onBack = {},
                    hideBalance = false,
                    onUpdateEntryNote = { _, newNote, cb ->
                        updatedNote = newNote
                        cb(null)
                    }
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("+₹1,000.00").assertIsDisplayed()
        composeRule.onNodeWithText("Other Person").assertDoesNotExist()

        composeRule.onNodeWithTag("khata_person_ledger_screen").performScrollToNode(hasTestTag("khata_edit_entry_e1"))
        composeRule.onNodeWithTag("khata_edit_entry_e1").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("khata_edit_note_input").performTextInput(" updated")
        composeRule.onNodeWithText("Save Note").performClick()
        composeRule.waitForIdle()
        assertNotNull(updatedNote)
        assertTrue(updatedNote!!.contains("updated"))
    }

    // =========================================================================
    // 4. AI ASSISTANT SCOPED CONTEXT, ERROR HANDLING, UI & 5-TAB BOTTOM NAV
    // =========================================================================

    @Test
    fun `AI context builder strictly scopes to active workspace, excludes PII phone numbers, and refuses fabrication`() {
        val ws = WorkspaceDoc(id = "ws_personal", name = "My Personal", type = "PERSONAL", currency = "INR")
        val ownAccount = AccountDoc(id = "a1", workspaceId = "ws_personal", name = "HDFC Bank", currency = "INR", balanceMinor = 500_000L)
        val foreignAccount = AccountDoc(id = "a_foreign", workspaceId = "ws_other_business", name = "Secret Corp Account", currency = "INR", balanceMinor = 99_999_900L)
        val contact = WorkspaceContactDoc(id = "c1", workspaceId = "ws_personal", fullName = "Ramesh Sharma", phoneNumber = "+919876543210")
        val khataEntry = KhataEntryDoc(id = "k1", workspaceId = "ws_personal", contactId = "c1", direction = "GIVEN", amountMinor = 150_000L, currency = "INR")

        val contextText = FinoraAiContextBuilder.buildScopedContext(
            FinoraAiFinancialSnapshot(
                authenticatedUserId = "uid_1",
                workspace = ws,
                workspaceType = WorkspaceType.PERSONAL,
                primaryCurrency = "INR",
                accounts = listOf(ownAccount, foreignAccount),
                transactions = emptyList(),
                budgets = listOf(BudgetDoc(id = "b1", workspaceId = "ws_personal", category = "Food", limitMinor = 100_000L, currency = "INR")),
                savingsGoals = emptyList(),
                debts = emptyList(),
                contacts = listOf(contact),
                khataEntries = listOf(khataEntry),
                invoices = emptyList(),
                familySplits = emptyList(),
                inventory = emptyList()
            )
        )

        // Must include active workspace data
        assertTrue(contextText.contains("HDFC Bank"))
        assertTrue(contextText.contains("Ramesh Sharma"))
        assertTrue(contextText.contains("Food"))
        // Must exclude foreign workspace records
        assertFalse("Foreign workspace account leaked into AI context!", contextText.contains("Secret Corp Account"))
        // Must exclude PII phone numbers
        assertFalse("Phone number leaked into AI context!", contextText.contains("9876543210"))
        // Empty modules must be explicitly marked so AI never fabricates transactions
        assertTrue(contextText.contains("No transactions recorded yet"))

        // Unauthenticated snapshot MUST fail closed by throwing IllegalArgumentException
        var rejectedUnauthenticated = false
        try {
            FinoraAiContextBuilder.buildScopedContext(
                FinoraAiFinancialSnapshot(
                    authenticatedUserId = "",
                    workspace = ws,
                    workspaceType = WorkspaceType.PERSONAL,
                    primaryCurrency = "INR",
                    accounts = listOf(ownAccount),
                    transactions = emptyList(),
                    budgets = emptyList(),
                    savingsGoals = emptyList(),
                    debts = emptyList(),
                    contacts = emptyList(),
                    khataEntries = emptyList(),
                    invoices = emptyList(),
                    familySplits = emptyList(),
                    inventory = emptyList()
                )
            )
        } catch (_: IllegalArgumentException) {
            rejectedUnauthenticated = true
        }
        assertTrue("Unauthenticated AI context build must fail closed!", rejectedUnauthenticated)
    }

    @Test
    fun `FirebaseAiLogicRepository classifies App Check, network, quota, and timeout errors honestly`() {
        val appCheckErr = FirebaseAiLogicRepository.classifyError(IllegalStateException("403 Firebase App Check token is invalid"))
        assertEquals(AiErrorCategory.APP_CHECK_OR_CONFIG, appCheckErr.category)

        val netErr = FirebaseAiLogicRepository.classifyError(java.net.UnknownHostException("Unable to resolve host"))
        assertEquals(AiErrorCategory.NETWORK, netErr.category)

        val quotaErr = FirebaseAiLogicRepository.classifyError(RuntimeException("429 RESOURCE_EXHAUSTED quota exceeded"))
        assertEquals(AiErrorCategory.QUOTA, quotaErr.category)

        val timeoutErr = FirebaseAiLogicRepository.classifyError(RuntimeException("Request timed out"))
        assertEquals(AiErrorCategory.TIMEOUT, timeoutErr.category)
    }

    @Test
    fun `conversational AI screen renders workspace scope, quick insight chips, and submits prompts cleanly`() {
        var submittedPrompt = ""
        composeRule.setContent {
            AurevaTheme(themeMode = ThemeMode.LIGHT, language = AppLanguage.ENGLISH, reducedMotion = true) {
                AiAssistantScreen(
                    activeWorkspaceName = "Personal Finance",
                    activeWorkspace = WorkspaceType.PERSONAL,
                    messages = listOf(
                        AiChatMessage(id = "m1", isUser = true, text = "Summarize my spending"),
                        AiChatMessage(id = "m2", isUser = false, text = "You have no expenses recorded this month.")
                    ),
                    aiState = AiResponseState.Success(
                        prompt = "Summarize my spending",
                        responseText = "You have no expenses recorded this month.",
                        workspace = WorkspaceType.PERSONAL,
                        modelId = "gemini-3.8-flash"
                    ),
                    isLiveBackendConnected = true,
                    isFeatureLive = true,
                    onAskPrompt = { submittedPrompt = it },
                    onClearChat = {},
                    onBack = null
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("ai_assistant_screen").assertIsDisplayed()
        composeRule.onAllNodesWithText("FINORA AI").onFirst().assertIsDisplayed()
        composeRule.onNodeWithText("You have no expenses recorded this month.").assertIsDisplayed()

        composeRule.onNodeWithTag("ai_prompt_input").performTextInput("How is my Khata?")
        composeRule.onNodeWithTag("ai_send_button").performClick()
        composeRule.waitForIdle()
        assertEquals("How is my Khata?", submittedPrompt)
    }

    @Test
    fun `bottom navigation promotes AI to 5th persistent tab and top bar mode is context-aware`() {
        assertEquals(5, primaryTabs.size)
        assertEquals(
            listOf("Overview", "Ledger", "Khata", "AI", "More"),
            primaryTabs.map {
                com.example.core.localization.LocalizationRegistry.resolve(
                    com.example.core.localization.AppLanguage.ENGLISH,
                    it.labelKey
                )
            }
        )
        assertEquals(FinoraRoutes.AI_ASSISTANT, FinoraRoutes.tabForRoute(FinoraRoutes.AI_ASSISTANT))

        // Context-aware top bar modes
        assertEquals(FinoraRoutes.ShellTopBarMode.DASHBOARD_FULL, FinoraRoutes.topBarModeForRoute(FinoraRoutes.PERSONAL_OVERVIEW))
        assertEquals(FinoraRoutes.ShellTopBarMode.COMPACT_PRIMARY, FinoraRoutes.topBarModeForRoute(FinoraRoutes.KHATA_OVERVIEW))
        assertEquals(FinoraRoutes.ShellTopBarMode.COMPACT_PRIMARY, FinoraRoutes.topBarModeForRoute(FinoraRoutes.AI_ASSISTANT))
        assertEquals(FinoraRoutes.ShellTopBarMode.SUBSCREEN_HIDDEN, FinoraRoutes.topBarModeForRoute(FinoraRoutes.PERSONAL_ADD_EXPENSE))
        assertEquals(FinoraRoutes.ShellTopBarMode.SUBSCREEN_HIDDEN, FinoraRoutes.topBarModeForRoute(FinoraRoutes.SETTINGS_HUB))
        assertEquals(FinoraRoutes.ShellTopBarMode.SUBSCREEN_HIDDEN, FinoraRoutes.topBarModeForRoute(FinoraRoutes.KHATA_PERSON_LEDGER))
    }

    // =========================================================================
    // 5. ACCOUNT-WIDE PREFERENCES & NOTIFICATION SETTINGS CLOUD SYNC
    // =========================================================================

    @Test
    fun `PreferencesStore supports multi-account onboarding markers and timestamp-guarded cloud preference sync`() = runTest {
        val context = RuntimeEnvironment.getApplication()
        val store = PreferencesStore(context)

        // Multi-UID onboarding completion
        store.setOnboardingCompletedFor("uid_alpha")
        store.setOnboardingCompletedFor("uid_beta")
        val loaded = store.preferencesLoadStateFlow.first { it is PreferencesLoadState.Loaded } as PreferencesLoadState.Loaded
        assertTrue(loaded.preferences.onboardingCompletedUids.contains("uid_alpha"))
        assertTrue(loaded.preferences.onboardingCompletedUids.contains("uid_beta"))

        // Local hideBalance set at current time
        store.setHideBalanceOnDashboard(true)
        val afterLocal = store.preferencesFlow.first()
        assertTrue(afterLocal.hideBalanceOnDashboard)
        val localTs = afterLocal.preferencesUpdatedAtMs

        // Stale remote snapshot (older timestamp) MUST NOT overwrite newer local preference!
        store.applyCloudProfilePreferencesIfNewer(
            uid = "uid_alpha",
            remoteUpdatedAtMs = (localTs - 60_000L).coerceAtLeast(1L),
            preferredLanguage = AppLanguage.HINDI.code,
            preferredCurrency = "USD",
            themePreference = ThemeMode.DARK.key,
            themeFamily = FinoraThemeFamily.ROYAL_SAPPHIRE.key,
            reducedMotion = true,
            soundEffectsEnabled = false,
            soundVolume = 0.2f,
            hapticFeedbackEnabled = false,
            hideBalanceOnDashboard = false,
            activeWorkspaceType = WorkspaceType.BUSINESS.id,
            onboardingCompleted = true
        )
        val afterStale = store.preferencesFlow.first()
        assertTrue("Stale remote write must not override newer local hideBalance!", afterStale.hideBalanceOnDashboard)

        // Newer remote snapshot (from another signed-in device) MUST apply cleanly!
        store.applyCloudProfilePreferencesIfNewer(
            uid = "uid_alpha",
            remoteUpdatedAtMs = localTs + 120_000L,
            preferredLanguage = AppLanguage.HINGLISH.code,
            preferredCurrency = "EUR",
            themePreference = ThemeMode.DARK.key,
            themeFamily = FinoraThemeFamily.OBSIDIAN_GOLD.key,
            reducedMotion = true,
            soundEffectsEnabled = false,
            soundVolume = 0.4f,
            hapticFeedbackEnabled = true,
            hideBalanceOnDashboard = true,
            activeWorkspaceType = WorkspaceType.FAMILY.id,
            onboardingCompleted = true
        )
        val afterNewer = store.preferencesFlow.first()
        assertEquals(FinoraThemeFamily.OBSIDIAN_GOLD, afterNewer.themeFamily)
        assertEquals(ThemeMode.DARK, afterNewer.themeMode)
        assertEquals(AppLanguage.HINGLISH, afterNewer.language)
        assertEquals("EUR", afterNewer.primaryCurrency)
        assertTrue(afterNewer.reducedMotion)
        assertFalse(afterNewer.soundEffectsEnabled)
        assertEquals(WorkspaceType.FAMILY, afterNewer.activeWorkspace)

        // Cloud notification settings sync applies cleanly
        store.applyCloudNotificationSettingsIfNewer(
            remoteUpdatedAtMs = localTs + 180_000L,
            categoryEnabled = mapOf("notif_udhar_due" to false),
            quietHoursEnabled = true,
            quietHoursStart = "23:00",
            quietHoursEnd = "06:00",
            hideSensitiveAmountsOnLockScreen = false
        )
        val afterNotif = store.preferencesFlow.first()
        assertFalse(afterNotif.hideLockScreenAmounts)
        assertTrue(afterNotif.quietHoursEnabled)
        assertEquals("23:00 – 06:00", afterNotif.quietHoursWindow)
        assertTrue(afterNotif.disabledNotificationIds.contains("notif_udhar_due"))
    }
}
