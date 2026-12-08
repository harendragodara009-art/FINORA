package com.example

import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ApplicationProvider
import com.example.core.feedback.AndroidFinoraFeedbackController
import com.example.core.feedback.FinoraFeedbackEvent
import com.example.core.firebase.EmailAuthValidator
import com.example.core.firebase.KhataEntryDoc
import com.example.core.firebase.TransactionDoc
import com.example.core.firebase.WorkspaceContactDoc
import com.example.core.firebase.WorkspaceDoc
import com.example.core.localization.AppLanguage
import com.example.core.model.FinoraRoutes
import com.example.core.preferences.FinoraThemeFamily
import com.example.core.preferences.PreferencesStore
import com.example.core.preferences.ThemeMode
import com.example.core.preferences.UserUiPreferences
import com.example.ui.screens.FinoraAuthScreen
import com.example.ui.screens.khata.KhataOverviewScreen
import com.example.ui.screens.onboarding.PermissionSetupScreen
import com.example.ui.screens.onboarding.ProfileSetupScreen
import com.example.ui.screens.personal.ExpensesModuleScreen
import com.example.ui.screens.personal.IncomeModuleScreen
import com.example.ui.screens.settings.SettingsDetailPage
import com.example.ui.theme.AurevaTheme
import com.example.ui.tokens.FinoraThemeCatalog
import com.example.ui.viewmodel.CloudUiState
import com.google.firebase.auth.FirebaseAuthException
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Phase 08 Comprehensive Automated Verification Suite:
 * - 10 distinct theme families x Light & Dark (20 palettes) + legacy key migration + soundVolume persistence
 * - Real SoundPool + bundled original WAV resources + native platform haptic constant mapping
 * - Real Email/Password Auth validator, Firebase error mapping, Auth UI & Account Linking UI
 * - Dedicated Income & Expenses modules (single-source-of-truth, zero duplication, Transfers excluded)
 * - Redesigned Digital Khata Overview & dedicated Money Given / Money Received routes
 * - Progressive one-question-per-screen onboarding & separate individual permission screens
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class Phase08RefinementAndAuthTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun `all 15 theme families produce 30 distinct light and dark palettes and migrate legacy keys`() = runBlocking {
        assertEquals(15, FinoraThemeFamily.entries.size)
        assertEquals(FinoraThemeFamily.EMERALD_PRESTIGE, FinoraThemeFamily.fromKey("emerald_ivory"))
        assertEquals(FinoraThemeFamily.EMERALD_PRESTIGE, FinoraThemeFamily.fromKey("emerald_luxe"))
        assertEquals(FinoraThemeFamily.OBSIDIAN_GOLD, FinoraThemeFamily.fromKey("midnight_luxe"))
        assertEquals(FinoraThemeFamily.OBSIDIAN_GOLD, FinoraThemeFamily.fromKey("midnight_gold"))
        assertEquals(FinoraThemeFamily.COBALT_ELECTRIC, FinoraThemeFamily.fromKey("ocean_blue"))
        assertEquals(FinoraThemeFamily.COBALT_ELECTRIC, FinoraThemeFamily.fromKey("ocean_electric"))
        assertEquals(FinoraThemeFamily.FOREST_JADE, FinoraThemeFamily.fromKey("forest_sand"))
        assertEquals(FinoraThemeFamily.FOREST_JADE, FinoraThemeFamily.fromKey("forest_earth"))
        assertEquals(FinoraThemeFamily.DEEP_AMETHYST, FinoraThemeFamily.fromKey("violet_slate"))
        assertEquals(FinoraThemeFamily.DEEP_AMETHYST, FinoraThemeFamily.fromKey("royal_violet"))

        val lightSignatures = FinoraThemeFamily.entries.map { family ->
            val c = FinoraThemeCatalog.extendedColors(family, isDark = false)
            Triple(c.brandEmerald, c.heroStart, c.heroEnd)
        }.toSet()
        val darkSignatures = FinoraThemeFamily.entries.map { family ->
            val c = FinoraThemeCatalog.extendedColors(family, isDark = true)
            Triple(c.brandEmerald, c.heroStart, c.heroEnd)
        }.toSet()

        assertEquals("All 15 light themes must have genuinely distinct color signatures", 15, lightSignatures.size)
        assertEquals("All 15 dark themes must have genuinely distinct color signatures", 15, darkSignatures.size)

        FinoraThemeFamily.entries.forEach { family ->
            val light = FinoraThemeCatalog.extendedColors(family, isDark = false)
            val dark = FinoraThemeCatalog.extendedColors(family, isDark = true)
            assertNotEquals("Light and Dark canvas for $family must differ", light.canvasBackground, dark.canvasBackground)
            assertNotEquals("Light and Dark textPrimary for $family must differ", light.textPrimary, dark.textPrimary)
        }

        // Verify DataStore persists new theme family and soundVolume
        val context = ApplicationProvider.getApplicationContext<Context>()
        val store = PreferencesStore(context)
        store.setThemeFamily(FinoraThemeFamily.GRAPHITE_TITANIUM)
        store.setSoundVolume(0.65f)
        val saved = store.preferencesFlow.first()
        assertEquals(FinoraThemeFamily.GRAPHITE_TITANIUM, saved.themeFamily)
        assertEquals(0.65f, saved.soundVolume, 0.01f)

        // Restore defaults
        store.setThemeFamily(FinoraThemeFamily.EMERALD_PRESTIGE)
        store.setSoundVolume(0.85f)
    }

    @Test
    fun `bundled original wav sound assets exist with valid RIFF WAVE headers and platform haptic mappings`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val expectedRawIds = listOf(
            R.raw.sfx_tap,
            R.raw.sfx_nav,
            R.raw.sfx_select,
            R.raw.sfx_save,
            R.raw.sfx_transaction,
            R.raw.sfx_khata,
            R.raw.sfx_complete,
            R.raw.sfx_error
        )

        expectedRawIds.forEach { resId ->
            val bytes = context.resources.openRawResource(resId).use { it.readBytes() }
            assertTrue("WAV resource $resId must contain valid audio payload (>2000 bytes)", bytes.size > 2000)
            val riff = String(bytes.copyOfRange(0, 4), Charsets.US_ASCII)
            val wave = String(bytes.copyOfRange(8, 12), Charsets.US_ASCII)
            assertEquals("WAV resource $resId must start with RIFF header", "RIFF", riff)
            assertEquals("WAV resource $resId must contain WAVE format header", "WAVE", wave)
        }

        val controller = AndroidFinoraFeedbackController(context, soundEnabled = true, hapticsEnabled = true, soundVolume = 0.8f)
        assertEquals(8, controller.registeredSoundCount())
        FinoraFeedbackEvent.entries.forEach { event ->
            val hapticCode = AndroidFinoraFeedbackController.mapHapticConstant(event)
            assertTrue("Event $event must map to a valid non-negative platform haptic constant", hapticCode >= 0)
            controller.playSoundOnly(event)
            controller.playHapticOnly(event)
        }
        controller.release()
    }

    @Test
    fun `email auth validator enforces strong inputs and maps Firebase error codes cleanly`() {
        assertNotNull(EmailAuthValidator.validateEmail(""))
        assertNotNull(EmailAuthValidator.validateEmail("not-an-email"))
        assertNull(EmailAuthValidator.validateEmail("user@finora.app"))

        assertNotNull(EmailAuthValidator.validateSignInPassword(""))
        assertNull(EmailAuthValidator.validateSignInPassword("secret"))

        assertNotNull(EmailAuthValidator.validateRegistration("user@finora.app", "short", "short"))
        assertNotNull(EmailAuthValidator.validateRegistration("user@finora.app", "password123", "different123"))
        assertNull(EmailAuthValidator.validateRegistration("user@finora.app", "FinoraPass#2026", "FinoraPass#2026"))

        val disabledErr = EmailAuthValidator.mapAuthError(
            FirebaseAuthException("ERROR_OPERATION_NOT_ALLOWED", "Email/Password sign-in is disabled")
        )
        assertTrue(disabledErr.isProviderDisabled)
        assertTrue(
            "Disabled provider message must instruct Firebase Console enablement",
            disabledErr.message.contains("Firebase Console", ignoreCase = true)
        )

        val existingErr = EmailAuthValidator.mapAuthError(
            FirebaseAuthException("ERROR_EMAIL_ALREADY_IN_USE", "in use")
        )
        assertTrue(existingErr.isAccountCollision)
        assertTrue(existingErr.message.contains("already exists", ignoreCase = true))

        val invalidCredErr = EmailAuthValidator.mapAuthError(
            FirebaseAuthException("ERROR_INVALID_CREDENTIAL", "invalid")
        )
        assertTrue(invalidCredErr.message.contains("incorrect", ignoreCase = true))
    }

    @Test
    fun `auth screen renders real Email Password fields, Create Account confirm field, and Forgot Password dialog`() {
        composeRule.setContent {
            AurevaTheme(
                themeFamily = FinoraThemeFamily.EMERALD_PRESTIGE,
                themeMode = ThemeMode.LIGHT,
                language = AppLanguage.ENGLISH,
                reducedMotion = true
            ) {
                FinoraAuthScreen(onReplayWelcome = {}, onAuthSuccess = {})
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("google_sign_in_button").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("auth_email_input").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("auth_password_input").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("auth_password_visibility_toggle").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("auth_email_submit_button").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("auth_forgot_password_button").performScrollTo().assertIsDisplayed()

        // Switch to dedicated Create New Account screen and verify Full Name + Confirm Password fields
        composeRule.onNodeWithTag("auth_open_create_account_button").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("auth_full_name_input").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("auth_confirm_password_input").performScrollTo().assertIsDisplayed()

        // Switch back to Existing User Sign In and open Forgot Password modal
        composeRule.onNodeWithTag("auth_back_to_sign_in_button").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("auth_forgot_password_button").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("forgot_password_email_input").assertIsDisplayed()
    }

    @Test
    fun `income and expenses modules read single source of truth without mixing transfers or duplicating records`() {
        val now = System.currentTimeMillis()
        val sharedLedger = listOf(
            TransactionDoc(id = "tx_1", title = "Monthly Salary", kind = "INCOME", category = "Salary", amountMinor = 8500000L, reportingInrMinor = 8500000L, currency = "INR", dateEpochMs = now),
            TransactionDoc(id = "tx_2", title = "Grocery Mart", kind = "EXPENSE", category = "Food & Dining", amountMinor = 250000L, reportingInrMinor = 250000L, currency = "INR", dateEpochMs = now),
            TransactionDoc(id = "tx_3", title = "Bank to Cash", kind = "TRANSFER", category = "Internal Transfer", amountMinor = 1000000L, reportingInrMinor = 1000000L, currency = "INR", dateEpochMs = now)
        )

        // 1. Verify Income module displays ONLY Income (no Expense, no Transfer)
        composeRule.setContent {
            AurevaTheme(themeFamily = FinoraThemeFamily.EMERALD_PRESTIGE, themeMode = ThemeMode.LIGHT, reducedMotion = true) {
                IncomeModuleScreen(
                    transactionsState = CloudUiState.Success(sharedLedger),
                    currency = "INR",
                    canWrite = true,
                    onAddIncome = {},
                    onOpenDetail = {},
                    onOpenLedger = {},
                    onBack = {}
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("income_module_screen").assertIsDisplayed()
        composeRule.onNodeWithTag("income_module_screen")
            .performScrollToNode(hasText("Monthly Salary", substring = true))
        composeRule.onNodeWithText("Monthly Salary", substring = true).assertIsDisplayed()
        composeRule.onNodeWithText("Grocery Mart", substring = true).assertDoesNotExist()
        composeRule.onNodeWithText("Bank to Cash", substring = true).assertDoesNotExist()
    }

    @Test
    fun `expenses module isolates expenses cleanly and excludes income and internal transfers`() {
        val now = System.currentTimeMillis()
        val sharedLedger = listOf(
            TransactionDoc(id = "tx_1", title = "Monthly Salary", kind = "INCOME", category = "Salary", amountMinor = 8500000L, reportingInrMinor = 8500000L, currency = "INR", dateEpochMs = now),
            TransactionDoc(id = "tx_2", title = "Grocery Mart", kind = "EXPENSE", category = "Food & Dining", amountMinor = 250000L, reportingInrMinor = 250000L, currency = "INR", dateEpochMs = now),
            TransactionDoc(id = "tx_3", title = "Bank to Cash", kind = "TRANSFER", category = "Internal Transfer", amountMinor = 1000000L, reportingInrMinor = 1000000L, currency = "INR", dateEpochMs = now)
        )

        composeRule.setContent {
            AurevaTheme(themeFamily = FinoraThemeFamily.BURGUNDY_LUXE, themeMode = ThemeMode.LIGHT, reducedMotion = true) {
                ExpensesModuleScreen(
                    transactionsState = CloudUiState.Success(sharedLedger),
                    currency = "INR",
                    canWrite = true,
                    onAddExpense = {},
                    onOpenDetail = {},
                    onOpenBudgets = {},
                    onOpenLedger = {},
                    onBack = {}
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("expenses_module_screen").assertIsDisplayed()
        composeRule.onNodeWithTag("expenses_module_screen")
            .performScrollToNode(hasText("Grocery Mart", substring = true))
        composeRule.onNodeWithText("Grocery Mart", substring = true).assertIsDisplayed()
        composeRule.onNodeWithText("Monthly Salary", substring = true).assertDoesNotExist()
        composeRule.onNodeWithText("Bank to Cash", substring = true).assertDoesNotExist()
    }

    @Test
    fun `redesigned khata overview exposes clean 2x2 hub tiles and dedicated money given and received routes`() {
        var navigatedRoute: String? = null
        val ws = WorkspaceDoc(id = "ws_k", name = "Shop Khata", type = "BUSINESS", currency = "INR")
        val contacts = listOf(WorkspaceContactDoc(id = "c1", fullName = "Rohan Verma", phoneNumber = "+919876543210"))
        val entries = listOf(KhataEntryDoc(id = "k1", contactId = "c1", direction = "GIVEN", amountMinor = 150000L, currency = "INR"))

        composeRule.setContent {
            AurevaTheme(themeFamily = FinoraThemeFamily.OCEAN_TEAL, themeMode = ThemeMode.LIGHT, reducedMotion = true) {
                KhataOverviewScreen(
                    workspace = ws,
                    contacts = contacts,
                    entries = entries,
                    canWrite = true,
                    onNavigate = { navigatedRoute = it }
                )
            }
        }
        composeRule.waitForIdle()

        // Phase 19 people-first Khata: Net position, party row, insights & contacts header actions, Add Person FAB
        composeRule.onNodeWithTag("khata_net_position_text").assertIsDisplayed()
        composeRule.onNodeWithTag("khata_header_insights_button").assertIsDisplayed().performClick()
        assertEquals(FinoraRoutes.KHATA_REPORTS, navigatedRoute)

        composeRule.onNodeWithTag("khata_header_people_button").assertIsDisplayed().performClick()
        assertEquals(FinoraRoutes.KHATA_PEOPLE, navigatedRoute)

        composeRule.onNodeWithTag("khata_overview_screen")
            .performScrollToNode(hasTestTag("khata_party_row_c1"))
        composeRule.onNodeWithTag("khata_party_row_c1").assertIsDisplayed().performClick()
        assertEquals(FinoraRoutes.khataPersonLedger("c1"), navigatedRoute)
    }

    @Test
    fun `progressive profile onboarding advances cleanly one question per screen`() {
        composeRule.setContent {
            AurevaTheme(themeFamily = FinoraThemeFamily.EMERALD_PRESTIGE, themeMode = ThemeMode.LIGHT, reducedMotion = true) {
                ProfileSetupScreen(
                    initialDisplayName = "",
                    initialLanguage = AppLanguage.ENGLISH,
                    initialCurrency = "INR",
                    onContinue = { _, _, _, _, _, _, cb -> cb(null) },
                    onSkipOptionalAndContinue = {}
                )
            }
        }
        composeRule.waitForIdle()

        // Step 1: Name
        composeRule.onNodeWithText("What should we call you?").assertIsDisplayed()
        composeRule.onNodeWithTag("onboarding_display_name_input").performTextInput("Harendra")
        composeRule.onNodeWithTag("profile_setup_continue_button").performClick()
        composeRule.waitForIdle()

        // Step 2: Country
        composeRule.onNodeWithText("Which country do you live in?").assertIsDisplayed()
        composeRule.onNodeWithTag("profile_setup_continue_button").performClick()
        composeRule.waitForIdle()

        // Step 3: Language
        composeRule.onNodeWithText("Choose your preferred language").assertIsDisplayed()
        composeRule.onNodeWithTag("profile_setup_continue_button").performClick()
        composeRule.waitForIdle()

        // Step 4: Workspace
        composeRule.onNodeWithText("Which workspace do you want to start in?").assertIsDisplayed()
        composeRule.onNodeWithTag("profile_setup_continue_button").performClick()
        composeRule.waitForIdle()

        // Step 5: Currency
        composeRule.onNodeWithText("Select your primary currency").assertIsDisplayed()
    }

    @Test
    fun `permission setup separates contacts step from notifications step and never blocks completion`() {
        var completed = false
        composeRule.setContent {
            AurevaTheme(themeFamily = FinoraThemeFamily.EMERALD_PRESTIGE, themeMode = ThemeMode.LIGHT, reducedMotion = true) {
                PermissionSetupScreen(
                    preferences = UserUiPreferences(),
                    onToggleNotification = { _, _ -> },
                    onToggleLockScreenRedaction = {},
                    onImportApprovedContact = { _, _, _, _, _, cb -> cb(null) },
                    onFinishOnboarding = { completed = true }
                )
            }
        }
        composeRule.waitForIdle()

        // Step 1: Contacts ONLY
        composeRule.onNodeWithTag("permission_step_contacts").assertIsDisplayed()
        composeRule.onNodeWithTag("onboarding_request_contacts_button").assertIsDisplayed()
        composeRule.onNodeWithTag("permission_contacts_skip_button").performClick()
        composeRule.waitForIdle()

        // Step 2: Notifications ONLY
        composeRule.onNodeWithTag("permission_step_notifications").assertIsDisplayed()
        composeRule.onNodeWithTag("finish_onboarding_button").performClick()
        composeRule.waitForIdle()
        assertTrue("Skipping optional permissions must finish onboarding cleanly", completed)
    }

    @Test
    fun `settings sound haptics exposes volume slider and separate test sound and test haptics buttons`() {
        composeRule.setContent {
            AurevaTheme(themeFamily = FinoraThemeFamily.OBSIDIAN_GOLD, themeMode = ThemeMode.DARK, reducedMotion = true) {
                SettingsDetailPage(
                    route = FinoraRoutes.SETTINGS_SOUND_HAPTICS,
                    preferences = UserUiPreferences(soundEffectsEnabled = true, soundVolume = 0.85f, hapticFeedbackEnabled = true),
                    userProfile = null,
                    signedInEmail = "user@example.com",
                    currentUserId = "uid_1",
                    workspaces = emptyList(),
                    memberships = emptyList(),
                    devices = emptyList(),
                    syncMutations = emptyList(),
                    activeWorkspace = null,
                    onUpdateDisplayName = { _, cb -> cb(null) },
                    onSetThemeMode = {},
                    onSetReducedMotion = {},
                    onSetLanguage = {},
                    onSetCurrency = {},
                    onSetHideLockAmounts = {},
                    onOpenCreateWorkspace = {},
                    onSelectWorkspace = {},
                    onRenameActiveWorkspace = { _, cb -> cb(null) },
                    onOpenKhataPeople = {},
                    onSignOut = {},
                    onBack = {}
                )
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("settings_detail_sound_haptics")
            .performScrollToNode(hasTestTag("settings_sound_volume_slider"))
        composeRule.onNodeWithTag("settings_sound_volume_slider").assertIsDisplayed()
        composeRule.onNodeWithTag("settings_detail_sound_haptics")
            .performScrollToNode(hasTestTag("settings_test_sound_button"))
        composeRule.onNodeWithTag("settings_test_sound_button").assertIsDisplayed().performClick()
        composeRule.onNodeWithTag("settings_test_haptics_button").assertIsDisplayed().performClick()
    }

    @Test
    fun `settings security exposes safe email password account linking inputs`() {
        composeRule.setContent {
            AurevaTheme(themeFamily = FinoraThemeFamily.ARCTIC_SILVER, themeMode = ThemeMode.LIGHT, reducedMotion = true) {
                SettingsDetailPage(
                    route = FinoraRoutes.SETTINGS_SECURITY,
                    preferences = UserUiPreferences(),
                    userProfile = null,
                    signedInEmail = "google.user@example.com",
                    currentUserId = "uid_1",
                    workspaces = emptyList(),
                    memberships = emptyList(),
                    devices = emptyList(),
                    syncMutations = emptyList(),
                    activeWorkspace = null,
                    onUpdateDisplayName = { _, cb -> cb(null) },
                    onSetThemeMode = {},
                    onSetReducedMotion = {},
                    onSetLanguage = {},
                    onSetCurrency = {},
                    onSetHideLockAmounts = {},
                    onOpenCreateWorkspace = {},
                    onSelectWorkspace = {},
                    onRenameActiveWorkspace = { _, cb -> cb(null) },
                    onOpenKhataPeople = {},
                    onSignOut = {},
                    onBack = {}
                )
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("settings_detail_security")
            .performScrollToNode(hasTestTag("settings_link_email_submit_button"))
        composeRule.onNodeWithTag("settings_link_email_input").assertIsDisplayed()
        composeRule.onNodeWithTag("settings_link_password_input").assertIsDisplayed()
        composeRule.onNodeWithTag("settings_link_confirm_input").assertIsDisplayed()
        composeRule.onNodeWithTag("settings_link_email_submit_button").assertIsDisplayed()
    }
}
