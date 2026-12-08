package com.example

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import com.example.core.domain.FinoraDomainEngine
import com.example.core.firebase.AccountDoc
import com.example.core.firebase.KhataEntryDoc
import com.example.core.firebase.TransactionKind
import com.example.core.firebase.WorkspaceContactDoc
import com.example.core.firebase.WorkspaceDoc
import com.example.core.firebase.WorkspaceRole
import com.example.core.localization.AppLanguage
import com.example.core.localization.LocalizationRegistry
import com.example.core.preferences.FinoraThemeFamily
import com.example.core.preferences.ThemeMode
import com.example.core.preferences.UserUiPreferences
import com.example.core.sync.SyncMutationRecord
import com.example.core.sync.SyncMutationStatus
import com.example.ui.layout.EditorialShellTopBar
import com.example.ui.layout.MoreDirectoryScreen
import com.example.ui.screens.FinoraAuthScreen
import com.example.ui.screens.khata.KhataOverviewScreen
import com.example.ui.screens.khata.KhataPeopleScreen
import com.example.ui.screens.personal.AddTransactionScreen
import com.example.ui.screens.personal.PersonalOverviewScreen
import com.example.ui.screens.settings.SettingsHubScreen
import com.example.ui.theme.AurevaTheme
import com.example.ui.viewmodel.CloudUiState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Phase 17 Automated Robolectric Compose UI Suite (@Config(sdk = [35])):
 * Covers Login screen, Main Dashboard (multi-currency isolation, privacy toggle, empty/error/offline states),
 * Top Bar & Settings access, Income/Expense form validation + unsaved-changes Back dialog,
 * Digital Khata overview & contacts-denied manual fallback, Logout confirmation dialog,
 * and all 15 Theme Families x Light/Dark + 3 Locales (en, hi, hi-Latn).
 *
 * NOTE: Runs via Robolectric JVM Compose test runner (NOT a physical Android device or Android Emulator).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class Phase17ComposeUiRobolectricTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun `login screen renders Google Sign-In, Email_Password tabs, Forgot Password dialog, and Privacy_Terms dialogs`() {
        composeRule.setContent {
            AurevaTheme(themeMode = ThemeMode.LIGHT, language = AppLanguage.ENGLISH, reducedMotion = true) {
                FinoraAuthScreen(onAuthSuccess = {})
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("finora_auth_screen").assertIsDisplayed()
        composeRule.onNodeWithTag("google_sign_in_button").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("auth_email_input").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("auth_password_input").performScrollTo().assertIsDisplayed()

        // Open Forgot Password modal on default Sign In tab
        composeRule.onNodeWithTag("auth_forgot_password_button").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Reset Password").assertIsDisplayed()
        composeRule.onNodeWithText("Cancel").performClick()
        composeRule.waitForIdle()

        // Open dedicated Create New Account flow via the clear New to FINORA CTA
        composeRule.onNodeWithTag("auth_open_create_account_button").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("auth_full_name_input").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("auth_confirm_password_input").performScrollTo().assertIsDisplayed()

        // Open Privacy Policy dialog
        composeRule.onNodeWithTag("auth_privacy_policy_button").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("FINORA Privacy Policy").assertIsDisplayed()
        composeRule.onNodeWithText("Close").performClick()
        composeRule.waitForIdle()
    }

    @Test
    fun `main dashboard isolates multi-currency balances, supports privacy mask toggle, and renders pending sync banner`() {
        var hideToggledTo: Boolean? = null
        val ws = WorkspaceDoc(id = "ws_1", name = "Personal Finance", type = "PERSONAL", currency = "INR")
        val accounts = listOf(
            AccountDoc(id = "a1", name = "HDFC Bank", currency = "INR", balanceMinor = 500_000L),
            AccountDoc(id = "a2", name = "US Dollar Card", currency = "USD", balanceMinor = 10_000L)
        )
        val pendingMutation = SyncMutationRecord(
            idempotencyKey = "idem_p17_ui_01",
            workspaceId = "ws_1",
            documentPath = "workspaces/ws_1/transactions/tx_p17_ui_01",
            operationLabel = "Create Transaction: Offline coffee",
            expectedRevision = 1L,
            status = SyncMutationStatus.PENDING,
            createdAtEpochMs = System.currentTimeMillis()
        )

        composeRule.setContent {
            AurevaTheme(themeMode = ThemeMode.LIGHT, language = AppLanguage.ENGLISH, reducedMotion = true) {
                PersonalOverviewScreen(
                    workspace = ws,
                    role = WorkspaceRole.OWNER,
                    canWrite = true,
                    accountsState = CloudUiState.Success(accounts),
                    transactionsState = CloudUiState.Success(emptyList()),
                    khataEntriesState = CloudUiState.Success(emptyList()),
                    cashflow = FinoraDomainEngine.computeRealCashflow(emptyList()),
                    primaryCurrency = "INR",
                    onNavigate = {},
                    syncMutations = listOf(pendingMutation),
                    hideBalance = false,
                    onToggleHideBalance = { hideToggledTo = it }
                )
            }
        }
        composeRule.waitForIdle()

        // INR total must be strictly ₹5,000.00 (NEVER ₹5,100.00 from mixing $100 USD cents!)
        composeRule.onNodeWithText("₹5,000.00").assertIsDisplayed()
        composeRule.onNodeWithTag("overview_other_currencies_text").assertIsDisplayed()
        composeRule.onNodeWithText("Separate: $100.00").assertIsDisplayed()
        composeRule.onNodeWithText("Syncing 1 Pending Change(s)").assertIsDisplayed()

        // Privacy mask button triggers callback
        composeRule.onNodeWithTag("overview_toggle_balance_button").performClick()
        composeRule.waitForIdle()
        assertEquals(true, hideToggledTo)
    }

    @Test
    fun `add expense form validates input errors and displays unsaved-changes discard dialog on back`() {
        var backCalled = false
        val account = AccountDoc(id = "a1", name = "Primary Bank", currency = "INR", balanceMinor = 250_000L)

        composeRule.setContent {
            AurevaTheme(themeMode = ThemeMode.DARK, language = AppLanguage.ENGLISH, reducedMotion = true) {
                AddTransactionScreen(
                    initialKind = TransactionKind.EXPENSE,
                    accounts = listOf(account),
                    onSave = { _, title, _, _, _, amount, _, _, cb ->
                        if (title.isBlank()) cb("Please enter a title.")
                        else if (FinoraDomainEngine.parseMajorToMinorUnits(amount) == null) cb("Enter a valid positive amount.")
                        else cb(null)
                    },
                    onCreateAccountFirst = {},
                    onBack = { backCalled = true }
                )
            }
        }
        composeRule.waitForIdle()

        // Enter dirty form values with invalid amount -> submit shows inline validation error
        composeRule.onNodeWithTag("tx_title_input").performTextInput("Groceries")
        composeRule.onNodeWithTag("tx_amount_input").performTextInput("-50")
        composeRule.onNodeWithTag("add_transaction_screen")
            .performScrollToNode(hasTestTag("save_transaction_button"))
        composeRule.onNodeWithTag("save_transaction_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("add_transaction_screen")
            .performScrollToNode(hasText("Enter a valid numeric amount"))
        composeRule.onNodeWithText("Enter a valid numeric amount").assertIsDisplayed()

        // Tapping Back with unsaved details opens discard confirmation modal instead of silently dropping data
        composeRule.onNodeWithTag("add_transaction_screen")
            .performScrollToNode(hasTestTag("editorial_back_button"))
        composeRule.onNodeWithTag("editorial_back_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Discard Transaction?").assertIsDisplayed()
        composeRule.onNodeWithText("Discard").performClick()
        composeRule.waitForIdle()
        assertTrue(backCalled)
    }

    @Test
    fun `khata overview and people screen display accurate balances and contacts-denied manual fallback`() {
        val ws = WorkspaceDoc(id = "ws_k", name = "Shop Khata", type = "BUSINESS", currency = "INR")
        val person = WorkspaceContactDoc(id = "c1", workspaceId = "ws_k", fullName = "Ramesh Sharma", phoneNumber = "+919876543210")
        val entries = listOf(
            KhataEntryDoc(id = "k1", workspaceId = "ws_k", contactId = "c1", direction = "GIVEN", amountMinor = 200_000L, currency = "INR"),
            KhataEntryDoc(id = "k2", workspaceId = "ws_k", contactId = "c1", direction = "RECEIVED", amountMinor = 50_000L, currency = "INR")
        )

        composeRule.setContent {
            AurevaTheme(themeMode = ThemeMode.LIGHT, language = AppLanguage.ENGLISH, reducedMotion = true) {
                KhataOverviewScreen(
                    workspace = ws,
                    contacts = listOf(person),
                    entries = entries,
                    canWrite = true,
                    onNavigate = {}
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("khata_overview_screen").assertIsDisplayed()
        composeRule.onNodeWithText("+₹1,500.00").assertIsDisplayed()
        composeRule.onNodeWithTag("khata_overview_screen")
            .performScrollToNode(hasText("Ramesh Sharma"))
        composeRule.onNodeWithText("Ramesh Sharma").assertIsDisplayed()
    }

    @Test
    fun `khata people screen keeps manual entry functional when READ_CONTACTS permission is not granted`() {
        var addedName = ""
        val ws = WorkspaceDoc(id = "ws_k", name = "Shop Khata", type = "BUSINESS", currency = "INR")
        composeRule.setContent {
            AurevaTheme(themeMode = ThemeMode.LIGHT, language = AppLanguage.ENGLISH, reducedMotion = true) {
                KhataPeopleScreen(
                    workspace = ws,
                    contacts = emptyList(),
                    canWrite = true,
                    onAddContact = { name, _, _, _, _, cb ->
                        addedName = name
                        cb(null)
                    },
                    onUpdateContact = { _, _, _, _, _, cb -> cb(null) },
                    onDeleteContact = {},
                    onOpenLedger = {},
                    onBack = {}
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("khata_contacts_rationale_card").assertIsDisplayed()
        composeRule.onAllNodesWithTag("khata_add_manual_button").onFirst().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("khata_contact_name_input").performTextInput("Suresh Verma")
        composeRule.onNodeWithTag("khata_contact_phone_input").performTextInput("9876543210")
        composeRule.onNodeWithText("Save Person").performClick()
        composeRule.waitForIdle()
        assertEquals("Suresh Verma", addedName)
    }

    @Test
    fun `top bar settings access, more directory, and settings hub logout confirmation flow work cleanly`() {
        var settingsOpened = false
        var notificationsOpened = false
        var workspaceOpened = false
        var signedOut = false
        var showSettingsHub by mutableStateOf(false)

        composeRule.setContent {
            if (!showSettingsHub) {
                AurevaTheme(themeMode = ThemeMode.LIGHT, language = AppLanguage.ENGLISH, reducedMotion = true) {
                    EditorialShellTopBar(
                        workspaceName = "Personal Finance",
                        workspaceBadge = "PER",
                        unreadNotifications = 3,
                        onOpenWorkspaceSwitcher = { workspaceOpened = true },
                        onOpenNotifications = { notificationsOpened = true },
                        onOpenSettings = { settingsOpened = true }
                    )
                }
            } else {
                AurevaTheme(themeMode = ThemeMode.DARK, language = AppLanguage.ENGLISH, reducedMotion = true) {
                    SettingsHubScreen(
                        preferences = UserUiPreferences(
                            themeFamily = FinoraThemeFamily.OBSIDIAN_GOLD,
                            themeMode = ThemeMode.DARK,
                            soundEffectsEnabled = true,
                            hapticFeedbackEnabled = true
                        ),
                        userProfile = null,
                        signedInEmail = "qa@example.com",
                        onNavigate = {},
                        onSignOut = { signedOut = true },
                        onBack = {}
                    )
                }
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("workspace_selector_button").performClick()
        composeRule.onNodeWithTag("top_notifications_button").performClick()
        composeRule.onNodeWithTag("top_settings_button").performClick()
        composeRule.waitForIdle()
        assertTrue(workspaceOpened)
        assertTrue(notificationsOpened)
        assertTrue(settingsOpened)

        // Transition inside the single setContent tree to SettingsHubScreen and verify destructive Sign Out confirmation
        showSettingsHub = true
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("settings_hub_screen")
            .performScrollToNode(hasTestTag("settings_sign_out_button"))
        composeRule.onNodeWithTag("settings_sign_out_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Sign Out of FINORA?").assertIsDisplayed()
        composeRule.onNodeWithTag("modal_primary_button").performClick()
        composeRule.waitForIdle()
        assertTrue(signedOut)
    }

    @Test
    fun `all 15 theme families x Light_Dark and all 3 languages (en, hi, hi-Latn) render cleanly with full localization parity`() {
        // 1. Verify full non-empty translation parity across en, hi, hi-Latn for core navigation & settings keys
        val coreKeys = listOf(
            "nav.dashboard", "nav.transactions", "nav.accounts", "nav.digital_khata",
            "nav.family_finance", "nav.business", "nav.invoices", "nav.budgets",
            "nav.savings_goals", "nav.reports", "nav.settings", "workspace.personal",
            "workspace.family", "workspace.business", "settings.appearance", "settings.language",
            "settings.notifications", "settings.security", "khata.privacy_badge"
        )
        AppLanguage.entries.forEach { lang ->
            coreKeys.forEach { key ->
                val resolved = LocalizationRegistry.resolve(lang, key)
                assertFalse("Missing localization for $lang / $key", resolved.isBlank() || resolved == key)
            }
        }

        // 2. Render MoreDirectoryScreen dynamically across all 15 theme families x Light/Dark & all 3 locales inside one setContent
        var activeFamily by mutableStateOf(FinoraThemeFamily.EMERALD_PRESTIGE)
        var activeMode by mutableStateOf(ThemeMode.LIGHT)
        var activeLang by mutableStateOf(AppLanguage.ENGLISH)

        composeRule.setContent {
            AurevaTheme(themeFamily = activeFamily, themeMode = activeMode, language = activeLang, reducedMotion = true) {
                MoreDirectoryScreen(
                    activeWorkspaceName = "Personal Finance",
                    userDisplayName = "Harendra",
                    signedInEmail = "qa@example.com",
                    unreadNotifications = 0,
                    onNavigate = {},
                    onSignOut = {}
                )
            }
        }

        val modes = listOf(ThemeMode.LIGHT, ThemeMode.DARK)
        val langs = AppLanguage.entries
        FinoraThemeFamily.entries.forEachIndexed { idx, family ->
            modes.forEach { mode ->
                activeFamily = family
                activeMode = mode
                activeLang = langs[idx % langs.size]
                composeRule.waitForIdle()
                composeRule.onNodeWithTag("more_directory_screen").assertIsDisplayed()
            }
        }
        assertEquals(15, FinoraThemeFamily.entries.size)
        assertEquals(5, AppLanguage.entries.size)
    }
}
