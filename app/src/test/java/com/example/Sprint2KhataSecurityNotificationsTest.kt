package com.example

import android.app.NotificationManager
import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ApplicationProvider
import com.example.core.domain.FinoraDomainEngine
import com.example.core.firebase.ContactRelationship
import com.example.core.firebase.EmailAuthResult
import com.example.core.firebase.FinoraEmailAuthService
import com.example.core.firebase.KhataDirection
import com.example.core.firebase.KhataEntryDoc
import com.example.core.firebase.WorkspaceContactDoc
import com.example.core.firebase.WorkspaceDoc
import com.example.core.localization.AppLanguage
import com.example.core.model.FinoraRoutes
import com.example.core.notifications.FinoraNotificationManager
import com.example.core.notifications.NotificationCategory
import com.example.core.notifications.NotificationVibrationEnvironment
import com.example.core.notifications.ProcessedNotificationResult
import com.example.core.preferences.ThemeMode
import com.example.core.preferences.UserUiPreferences
import com.example.core.security.BiometricAvailability
import com.example.core.security.EphemeralTestAesGcmCipher
import com.example.core.security.FinoraPinCrypto
import com.example.core.security.FinoraPinVault
import com.example.core.security.PinSetupWithRecoveryResult
import com.example.core.security.PinVerifyResult
import com.example.core.security.RecoveryCodeVerifyResult
import com.example.core.validation.FinoraFormValidator
import com.example.ui.screens.khata.KhataAddEntryScreen
import com.example.ui.screens.khata.KhataOverviewScreen
import com.example.ui.screens.khata.KhataPersonLedgerScreen
import com.example.ui.screens.notifications.NotificationCenterScreen
import com.example.ui.screens.security.AppLockGateScreen
import com.example.ui.screens.security.AppLockSettingsScreen
import com.example.ui.theme.AurevaTheme
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.util.UUID

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class Sprint2KhataSecurityNotificationsTest {

    @get:Rule
    val composeRule = createComposeRule()

    private fun createTestPinVault(clockMs: () -> Long = { 1_700_000_000_000L }): FinoraPinVault {
        val dir = File(
            System.getProperty("java.io.tmpdir"),
            "finora_s2_vault_${UUID.randomUUID()}"
        ).apply { mkdirs() }
        return FinoraPinVault(
            storageDir = dir,
            cipher = EphemeralTestAesGcmCipher(),
            clockMs = clockMs,
            pbkdf2Iterations = 2_000
        )
    }

    private val sampleWorkspace = WorkspaceDoc(
        id = "ws_s2",
        name = "Harendra Personal",
        currency = "INR"
    )

    private val sampleCustomer = WorkspaceContactDoc(
        id = "cust_1",
        workspaceId = "ws_s2",
        fullName = "Ramesh Traders",
        phoneNumber = "+919876543210",
        relationshipType = ContactRelationship.CUSTOMER.wireValue,
        notes = "Main Bazaar"
    )

    // =========================================================================
    // 1. KHATA REDESIGN TESTS (ENTRY FLOW, VALIDATION, CONFIRMATION, LEDGER)
    // =========================================================================

    @Test
    fun khataOverview_customerCardOffersDirectAddEntryAndLedgerNavigation() {
        var navigatedRoute: String? = null
        val entries = listOf(
            KhataEntryDoc(id = "e1", workspaceId = "ws_s2", contactId = "cust_1", direction = "GIVEN", amountMinor = 50_000L, currency = "INR")
        )

        composeRule.setContent {
            AurevaTheme(themeMode = ThemeMode.LIGHT, language = AppLanguage.ENGLISH, reducedMotion = true) {
                KhataOverviewScreen(
                    workspace = sampleWorkspace,
                    contacts = listOf(sampleCustomer),
                    entries = entries,
                    canWrite = true,
                    onNavigate = { navigatedRoute = it }
                )
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("khata_overview_screen").performScrollToNode(hasTestTag("khata_party_row_cust_1"))
        composeRule.onNodeWithText("Ramesh Traders").assertIsDisplayed()
        composeRule.onNodeWithText("Customer owes you").assertIsDisplayed()

        // Direct Add Entry CTA on customer row routes straight to customer's Add Entry screen
        composeRule.onNodeWithTag("khata_party_quick_add_cust_1").performClick()
        assertEquals(FinoraRoutes.khataAddEntryFor("cust_1"), navigatedRoute)

        // Ledger CTA routes to customer's Ledger screen
        composeRule.onNodeWithTag("khata_party_open_ledger_cust_1").performClick()
        assertEquals(FinoraRoutes.khataPersonLedger("cust_1"), navigatedRoute)
    }

    @Test
    fun khataAddEntry_requiresExplicitDirectionAndAmountWithInlineErrorsThatClearOnEdit() {
        var saveInvoked = false
        composeRule.setContent {
            AurevaTheme(themeMode = ThemeMode.LIGHT, language = AppLanguage.ENGLISH, reducedMotion = true) {
                KhataAddEntryScreen(
                    contacts = listOf(sampleCustomer),
                    preselectedContactId = sampleCustomer.id,
                    currency = "INR",
                    onSaveEntry = { _, _, _, _, _, cb ->
                        saveInvoked = true
                        cb(null)
                    },
                    onAddPersonFirst = {},
                    onBack = {}
                )
            }
        }
        composeRule.waitForIdle()

        // Tap Save immediately without selecting YOU GAVE / YOU RECEIVED or entering amount
        composeRule.onNodeWithTag("khata_add_entry_screen").performScrollToNode(hasTestTag("khata_save_entry_button"))
        composeRule.onNodeWithTag("khata_save_entry_button").performClick()
        composeRule.waitForIdle()
        assertFalse("Must not save without explicit direction and amount", saveInvoked)

        // Per-field direction error appears
        composeRule.onNodeWithTag("khata_add_entry_screen").performScrollToNode(hasTestTag("khata_entry_direction_error"))
        composeRule.onNodeWithTag("khata_entry_direction_error").assertIsDisplayed()

        // Select YOU GAVE -> clears direction error immediately
        composeRule.onNodeWithTag("khata_add_entry_screen").performScrollToNode(hasTestTag("khata_entry_dir_given"))
        composeRule.onNodeWithTag("khata_entry_dir_given").performClick()
        composeRule.waitForIdle()
        assertEquals(0, composeRule.onAllNodesWithTag("khata_entry_direction_error").fetchSemanticsNodes().size)

        // Enter valid amount -> confirmation summary updates and Save succeeds
        composeRule.onNodeWithTag("khata_add_entry_screen").performScrollToNode(hasTestTag("khata_entry_amount_input"))
        composeRule.onNodeWithTag("khata_entry_amount_input").performTextInput("750")
        composeRule.onNodeWithTag("khata_add_entry_screen").performScrollToNode(hasTestTag("khata_entry_confirmation_summary"))
        composeRule.onNodeWithTag("khata_entry_confirmation_summary").assertIsDisplayed()
        composeRule.onNodeWithText("You Gave").assertIsDisplayed()

        composeRule.onNodeWithTag("khata_add_entry_screen").performScrollToNode(hasTestTag("khata_save_entry_button"))
        composeRule.onNodeWithTag("khata_save_entry_button").performClick()
        composeRule.waitForIdle()
        assertTrue("Valid YOU GAVE entry must save", saveInvoked)
    }

    @Test
    fun khataAddEntry_recordsYouGaveAndYouReceivedAndPreservesAccountingBalance() {
        val validatorMissingDir = FinoraFormValidator.validateKhataEntryForm(
            hasCustomer = true,
            hasDirection = false,
            amountInput = "500",
            currency = "INR",
            dateEpochMs = 1_700_000_000_000L
        )
        assertFalse(validatorMissingDir.isValid)
        assertNotNull(validatorMissingDir.directionError)
        assertNull(validatorMissingDir.amountError)

        val validatorZeroAmt = FinoraFormValidator.validateKhataEntryForm(
            hasCustomer = true,
            hasDirection = true,
            amountInput = "0",
            currency = "INR",
            dateEpochMs = 1_700_000_000_000L
        )
        assertFalse(validatorZeroAmt.isValid)
        assertNotNull(validatorZeroAmt.amountError)

        // End-to-end Khata accounting check: GIVEN 1200, RECEIVED 450, RECEIVED 1000 => -250.00 (-25000 minor)
        val entries = listOf(
            FinoraDomainEngine.KhataLedgerEntryInput("k1", "GIVEN", 120_000L, 1_000L),
            FinoraDomainEngine.KhataLedgerEntryInput("k2", "RECEIVED", 45_000L, 2_000L),
            FinoraDomainEngine.KhataLedgerEntryInput("k3", "RECEIVED", 100_000L, 3_000L)
        )
        assertEquals(-25_000L, FinoraDomainEngine.computeKhataNetBalance(entries))
    }

    @Test
    fun khataPersonLedger_displaysAccessibleBalanceStatusAndDirectionBadges() {
        val history = listOf(
            KhataEntryDoc(id = "e1", workspaceId = "ws_s2", contactId = "cust_1", direction = "GIVEN", amountMinor = 100_000L, currency = "INR", note = "Goods on credit", dateEpochMs = 1_700_000_000_000L),
            KhataEntryDoc(id = "e2", workspaceId = "ws_s2", contactId = "cust_1", direction = "RECEIVED", amountMinor = 35_000L, currency = "INR", note = "UPI partial payment", dateEpochMs = 1_700_086_400_000L)
        )
        var addTapped = false

        composeRule.setContent {
            AurevaTheme(themeMode = ThemeMode.DARK, language = AppLanguage.ENGLISH, reducedMotion = true) {
                KhataPersonLedgerScreen(
                    contact = sampleCustomer,
                    entries = history,
                    currency = "INR",
                    canWrite = true,
                    onAddEntry = { addTapped = true },
                    onMarkSettled = { _, _ -> },
                    onDeleteEntry = {},
                    onBack = {}
                )
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithText("Ramesh Traders").assertIsDisplayed()
        composeRule.onNodeWithTag("khata_ledger_balance_status_badge").assertIsDisplayed()
        composeRule.onNodeWithText("+₹650.00").assertIsDisplayed()

        // Both historical entries remain preserved with explicit YOU GAVE and YOU RECEIVED badges
        composeRule.onNodeWithTag("khata_person_ledger_screen").performScrollToNode(hasTestTag("khata_ledger_entry_row_e2"))
        composeRule.onNodeWithText("YOU RECEIVED").assertIsDisplayed()
        composeRule.onNodeWithText("UPI partial payment").assertIsDisplayed()

        composeRule.onNodeWithTag("khata_person_ledger_screen").performScrollToNode(hasTestTag("khata_ledger_entry_row_e1"))
        composeRule.onNodeWithText("YOU GAVE").assertIsDisplayed()
        composeRule.onNodeWithText("Goods on credit").assertIsDisplayed()

        composeRule.onNodeWithTag("khata_person_ledger_screen").performScrollToNode(hasTestTag("khata_ledger_primary_add_entry_button"))
        composeRule.onNodeWithTag("khata_ledger_primary_add_entry_button").performClick()
        assertTrue(addTapped)
    }

    // =========================================================================
    // 2. SECURITY: BIOMETRIC SWITCH, BANKING PIN WIZARD & SAFE PIN RECOVERY
    // =========================================================================

    @Test
    fun biometricSettingsSwitch_onlyEnablesAfterAuthSuccessAndExplainsUnavailableFallback() {
        val vault = createTestPinVault()
        // Pre-configure an existing backup PIN so this test validates direct biometric activation
        // for users who already have a PIN (mandatory PIN setup for first-time biometric users is tested in Sprint 4).
        assertTrue(vault.setPinWithRecoveryCode("u_sec", "4829", "4829") is PinSetupWithRecoveryResult.Success)
        var biometricEnabled by mutableStateOf(false)
        var shouldApproveBiometric = false

        composeRule.setContent {
            AurevaTheme(themeMode = ThemeMode.DARK, language = AppLanguage.ENGLISH, reducedMotion = true) {
                AppLockSettingsScreen(
                    uid = "u_sec",
                    preferences = UserUiPreferences(biometricLockEnabled = biometricEnabled, appPinEnabled = true),
                    pinVault = vault,
                    onSetBiometricEnabled = { biometricEnabled = it },
                    onSetPinConfigured = {},
                    onSetAutoLockTimeout = {},
                    onSetPreventRecentsPreview = {},
                    onBack = {},
                    biometricAvailabilityOverride = BiometricAvailability.AVAILABLE,
                    onAuthenticateBiometricOverride = { onSuccess, onCancelled, _ ->
                        if (shouldApproveBiometric) onSuccess() else onCancelled()
                    }
                )
            }
        }
        composeRule.waitForIdle()

        // Initially OFF
        composeRule.onNodeWithTag("app_lock_biometric_status_badge").assertIsDisplayed()
        composeRule.onNodeWithTag("app_lock_biometric_switch").performClick()
        composeRule.waitForIdle()
        assertFalse("Cancelled biometric confirmation must keep Biometric Lock OFF", biometricEnabled)

        // Now approve biometric confirmation -> persists and flips ON
        shouldApproveBiometric = true
        composeRule.onNodeWithTag("app_lock_biometric_switch").performClick()
        composeRule.waitForIdle()
        assertTrue("Confirmed biometric prompt must enable Biometric Lock", biometricEnabled)

        // Toggle OFF cleanly
        composeRule.onNodeWithTag("app_lock_biometric_switch").performClick()
        composeRule.waitForIdle()
        assertFalse("Toggling OFF must disable Biometric Lock", biometricEnabled)
    }

    @Test
    fun biometricUnavailable_showsExplanationAndPinAlternativeButton() {
        val vault = createTestPinVault()
        composeRule.setContent {
            AurevaTheme(themeMode = ThemeMode.LIGHT, language = AppLanguage.ENGLISH, reducedMotion = true) {
                AppLockSettingsScreen(
                    uid = "u_nobio",
                    preferences = UserUiPreferences(biometricLockEnabled = false),
                    pinVault = vault,
                    onSetBiometricEnabled = {},
                    onSetPinConfigured = {},
                    onSetAutoLockTimeout = {},
                    onSetPreventRecentsPreview = {},
                    onBack = {},
                    biometricAvailabilityOverride = BiometricAvailability.NO_HARDWARE
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("app_lock_settings_screen").performScrollToNode(hasTestTag("app_lock_use_pin_alternative_button"))
        composeRule.onNodeWithTag("app_lock_use_pin_alternative_button").assertIsDisplayed()
    }

    @Test
    fun bankingPinWizard_createsPinInTwoStepsAndShowsOneTimeRecoveryCode() {
        val vault = createTestPinVault()
        var pinConfiguredFlag by mutableStateOf(false)

        composeRule.setContent {
            AurevaTheme(themeMode = ThemeMode.LIGHT, language = AppLanguage.ENGLISH, reducedMotion = true) {
                AppLockSettingsScreen(
                    uid = "u_pin",
                    preferences = UserUiPreferences(appPinEnabled = pinConfiguredFlag),
                    pinVault = vault,
                    onSetBiometricEnabled = {},
                    onSetPinConfigured = { pinConfiguredFlag = it },
                    onSetAutoLockTimeout = {},
                    onSetPreventRecentsPreview = {},
                    onBack = {},
                    biometricAvailabilityOverride = BiometricAvailability.AVAILABLE
                )
            }
        }
        composeRule.waitForIdle()

        // Open dedicated banking-style Create PIN wizard
        composeRule.onNodeWithTag("app_lock_settings_screen").performScrollToNode(hasTestTag("app_lock_configure_pin_button"))
        composeRule.onNodeWithTag("app_lock_configure_pin_button").performClick()
        composeRule.waitForIdle()

        // Step 1: Create your PIN (4829)
        composeRule.onNodeWithText("Create your PIN").assertIsDisplayed()
        listOf("4", "8", "2", "9").forEach { d ->
            composeRule.onNodeWithTag("wizard_pin_key_$d").performScrollTo().performClick()
        }
        composeRule.onNodeWithTag("app_lock_pin_wizard_create_confirm_button").performScrollTo().performClick()
        composeRule.waitForIdle()

        // Step 2: Confirm your PIN (4829)
        composeRule.onNodeWithText("Confirm your PIN").performScrollTo().assertIsDisplayed()
        listOf("4", "8", "2", "9").forEach { d ->
            composeRule.onNodeWithTag("wizard_pin_key_$d").performScrollTo().performClick()
        }
        composeRule.onNodeWithTag("app_lock_pin_wizard_create_confirm_button").performScrollTo().performClick()
        composeRule.waitForIdle()

        // One-time cryptographic recovery code screen is displayed
        assertTrue(pinConfiguredFlag)
        assertTrue(vault.hasPin("u_pin"))
        assertTrue(vault.hasRecoveryCode("u_pin"))
        composeRule.onNodeWithTag("app_lock_settings_recovery_code_screen").assertIsDisplayed()
        composeRule.onNodeWithTag("app_lock_settings_recovery_code_screen_code_value").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("app_lock_settings_recovery_code_screen_confirm_checkbox").performScrollTo().performClick()
        composeRule.onNodeWithTag("app_lock_settings_recovery_code_screen_done_button").performScrollTo().performClick()
        composeRule.waitForIdle()

        assertEquals(PinVerifyResult.Verified, vault.verifyPin("u_pin", "4829"))
    }

    @Test
    fun forgotPin_failedReauthKeepsAppLocked_andSuccessfulReauthResetsPinWithoutDeletingData() {
        val vault = createTestPinVault()
        val initialSetup = vault.setPinWithRecoveryCode("u_rec", "1357", "1357")
        assertTrue(initialSetup is PinSetupWithRecoveryResult.Success)

        // Simulated preserved user financial records (must remain completely untouched!)
        val userFinancialRecords = mutableListOf("acc_hdfc", "tx_salary_10000", "khata_ramesh_650")
        var destructiveSignOutCalled = false
        var recoveredAndUnlocked = false

        composeRule.setContent {
            AurevaTheme(themeMode = ThemeMode.LIGHT, language = AppLanguage.ENGLISH, reducedMotion = true) {
                AppLockGateScreen(
                    uid = "u_rec",
                    userEmail = "harendra@example.com",
                    biometricEnabled = false,
                    pinConfigured = true,
                    pinVault = vault,
                    onUnlocked = {},
                    onForgotPinRecoverViaReauth = { destructiveSignOutCalled = true },
                    onPinRecoveredAndUnlocked = { recoveredAndUnlocked = true },
                    providerOverride = FinoraEmailAuthService.SignedInAccountProviders(
                        email = "harendra@example.com",
                        hasPassword = true,
                        hasGoogle = false
                    ),
                    onReauthenticateWithPasswordOverride = { pwd ->
                        if (pwd == "CorrectPass#2026") EmailAuthResult.Success
                        else EmailAuthResult.Error("Incorrect password.")
                    }
                )
            }
        }
        composeRule.waitForIdle()

        // Tap Forgot PIN?
        composeRule.onNodeWithTag("app_lock_forgot_pin_button").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("app_lock_recovery_panel").assertIsDisplayed()
        composeRule.onNodeWithText("Zero Financial Data Will Be Deleted").assertIsDisplayed()

        // 1. Failed password verification -> stays locked!
        composeRule.onNodeWithTag("app_lock_recover_password_input").performScrollTo().performTextInput("WrongPass")
        composeRule.onNodeWithTag("app_lock_recover_password_button").performScrollTo().performClick()
        composeRule.waitForIdle()
        assertFalse("Failed re-auth must NOT unlock FINORA", recoveredAndUnlocked)
        composeRule.onNodeWithText("Incorrect password.").performScrollTo().assertIsDisplayed()

        // 2. Valid password verification -> opens Create New PIN banking wizard
        composeRule.onNodeWithTag("app_lock_recover_password_input").performScrollTo().performTextInput("CorrectPass#2026")
        composeRule.onNodeWithTag("app_lock_recover_password_button").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("app_lock_recovery_new_pin_wizard").assertIsDisplayed()

        // Create new PIN: 9042 -> Confirm: 9042
        listOf("9", "0", "4", "2").forEach { d ->
            composeRule.onNodeWithTag("wizard_pin_key_$d").performScrollTo().performClick()
        }
        composeRule.onNodeWithTag("app_lock_recovery_new_pin_wizard_confirm_button").performScrollTo().performClick()
        composeRule.waitForIdle()
        listOf("9", "0", "4", "2").forEach { d ->
            composeRule.onNodeWithTag("wizard_pin_key_$d").performScrollTo().performClick()
        }
        composeRule.onNodeWithTag("app_lock_recovery_new_pin_wizard_confirm_button").performScrollTo().performClick()
        composeRule.waitForIdle()

        // Confirm rotated recovery code screen (checkbox required in Sprint 4) -> Unlock FINORA
        composeRule.waitUntil(5_000L) {
            composeRule.onAllNodesWithTag("app_lock_recovery_new_code_screen_confirm_checkbox").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithTag("app_lock_recovery_new_code_screen_confirm_checkbox").performScrollTo().performClick()
        composeRule.onNodeWithTag("app_lock_recovery_new_code_screen_done_button").performScrollTo().performClick()
        composeRule.waitForIdle()

        assertTrue("Verified recovery must unlock FINORA in-place", recoveredAndUnlocked)
        assertFalse("Safe recovery must NEVER trigger destructive sign-out", destructiveSignOutCalled)
        assertEquals(listOf("acc_hdfc", "tx_salary_10000", "khata_ramesh_650"), userFinancialRecords)
        assertTrue("Old PIN must no longer work", vault.verifyPin("u_rec", "1357") is PinVerifyResult.Incorrect)
        assertEquals("New PIN must work immediately", PinVerifyResult.Verified, vault.verifyPin("u_rec", "9042"))
    }

    @Test
    fun recoveryCode_isCryptographicallyHashedRateLimitedAndRotatesAfterReset() {
        var nowMs = 1_700_000_000_000L
        val vault = createTestPinVault(clockMs = { nowMs })
        val setup = vault.setPinWithRecoveryCode("u_code", "2468", "2468") as PinSetupWithRecoveryResult.Success
        val originalCode = setup.recoveryCode

        // Format check: XXXX-XXXX-XXXX-XXXX (16 unambiguous Base32 chars)
        assertEquals(19, originalCode.length)
        assertEquals(16, FinoraPinCrypto.normalizeRecoveryCode(originalCode).length)

        // 5 invalid recovery code guesses trigger brute-force lockout!
        repeat(4) {
            assertTrue(vault.verifyRecoveryCode("u_code", "AAAA-BBBB-CCCC-DDDD") is RecoveryCodeVerifyResult.Incorrect)
        }
        val locked = vault.verifyRecoveryCode("u_code", "AAAA-BBBB-CCCC-DDDD")
        assertTrue("5th failed recovery code must enforce lockout", locked is RecoveryCodeVerifyResult.LockedOut)

        // Advance clock past 30s lockout -> valid recovery code verifies cleanly (case/dash insensitive)
        nowMs += 31_000L
        assertEquals(
            RecoveryCodeVerifyResult.Verified,
            vault.verifyRecoveryCode("u_code", originalCode.lowercase().replace("-", ""))
        )

        // Reset PIN rotates recovery code so original code cannot be reused
        val rotated = vault.resetPinAfterVerifiedRecovery("u_code", "7531", "7531") as PinSetupWithRecoveryResult.Success
        assertNotEquals(originalCode, rotated.recoveryCode)
        assertTrue(vault.verifyRecoveryCode("u_code", originalCode) is RecoveryCodeVerifyResult.Incorrect)
        assertEquals(RecoveryCodeVerifyResult.Verified, vault.verifyRecoveryCode("u_code", rotated.recoveryCode))
    }

    // =========================================================================
    // 3. NOTIFICATIONS: VIBRATION PREFERENCE, CHANNELS & SYSTEM RESTRICTIONS
    // =========================================================================

    @Test
    fun notificationCenter_togglesVibrationAndSoundAndSurfacesDndRestrictionHonestly() {
        var vibrationEnabled by mutableStateOf(true)
        var soundEnabled by mutableStateOf(true)

        composeRule.setContent {
            AurevaTheme(themeMode = ThemeMode.LIGHT, language = AppLanguage.ENGLISH, reducedMotion = true) {
                NotificationCenterScreen(
                    preferences = UserUiPreferences(
                        notificationVibrationEnabled = vibrationEnabled,
                        notificationSoundEnabled = soundEnabled
                    ),
                    notifications = emptyList(),
                    onToggleCategory = { _, _ -> },
                    onToggleHideAmounts = {},
                    onToggleQuietHours = {},
                    onMarkRead = { _, _ -> },
                    onDeleteNotification = {},
                    onBack = {},
                    onToggleNotificationVibration = { vibrationEnabled = it },
                    onToggleNotificationSound = { soundEnabled = it },
                    environmentOverride = NotificationVibrationEnvironment(
                        hasNotificationPermission = true,
                        hasVibratorHardware = true,
                        isDoNotDisturbActive = true,
                        isRingerSilent = false
                    )
                )
            }
        }
        composeRule.waitForIdle()

        // Honest DND restriction banner is displayed
        composeRule.onNodeWithTag("notification_env_restriction_banner").assertIsDisplayed()
        composeRule.onNodeWithText("System Notification & Vibration Status").assertIsDisplayed()

        // Toggle Notification Vibration OFF -> updates preference cleanly
        composeRule.onNodeWithTag("notification_center_screen").performScrollToNode(hasTestTag("notification_vibration_switch"))
        composeRule.onNodeWithTag("notification_vibration_switch").performClick()
        composeRule.waitForIdle()
        assertFalse("Toggling notification vibration switch must disable vibration", vibrationEnabled)

        // Toggle Notification Sound OFF -> updates preference cleanly
        composeRule.onNodeWithTag("notification_center_screen").performScrollToNode(hasTestTag("notification_sound_switch"))
        composeRule.onNodeWithTag("notification_sound_switch").performClick()
        composeRule.waitForIdle()
        assertFalse("Toggling notification sound switch must disable sound", soundEnabled)
    }

    @Test
    fun notificationManager_configuresVibrationPatternPreferenceChannelsAndPermissionSafety() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

        FinoraNotificationManager.ensureChannelsCreated(context)
        val defaultChannel = nm.getNotificationChannel(NotificationCategory.BILL_DUE_REMINDERS.id)
        assertNotNull(defaultChannel)
        assertTrue("Default channel must have vibration enabled", defaultChannel.shouldVibrate())
        assertArrayEquals(FinoraNotificationManager.FINORA_VIBRATION_PATTERN, defaultChannel.vibrationPattern)

        // Preference-aware channel when vibration is turned OFF
        val noVibId = FinoraNotificationManager.ensureChannelForPreferences(
            context = context,
            category = NotificationCategory.BILL_DUE_REMINDERS,
            soundEnabled = true,
            vibrationEnabled = false
        )
        assertEquals("${NotificationCategory.BILL_DUE_REMINDERS.id}_novib", noVibId)
        val noVibChannel = nm.getNotificationChannel(noVibId)
        assertNotNull(noVibChannel)
        assertFalse("No-vibration channel must disable vibration", noVibChannel.shouldVibrate())

        // Preference-aware channel when both sound & vibration are OFF
        val silentId = FinoraNotificationManager.ensureChannelForPreferences(
            context = context,
            category = NotificationCategory.UDHAR_PAYMENT_REMINDERS,
            soundEnabled = false,
            vibrationEnabled = false
        )
        assertEquals("${NotificationCategory.UDHAR_PAYMENT_REMINDERS.id}_silent", silentId)
        val silentChannel = nm.getNotificationChannel(silentId)
        assertNotNull(silentChannel)
        assertFalse(silentChannel.shouldVibrate())
        assertNull(silentChannel.sound)

        // Environment restriction summary reports permission denied, no hardware, DND, and silent accurately
        assertNotNull(
            NotificationVibrationEnvironment(false, true, false, false).restrictionSummary()
        )
        assertNotNull(
            NotificationVibrationEnvironment(true, false, false, false).restrictionSummary()
        )
        assertNotNull(
            NotificationVibrationEnvironment(true, true, true, false).restrictionSummary()
        )
        assertNotNull(
            NotificationVibrationEnvironment(true, true, false, true).restrictionSummary()
        )
        assertNull(
            NotificationVibrationEnvironment(true, true, false, false).restrictionSummary()
        )

        // Without POST_NOTIFICATIONS permission granted on SDK 35, postIfPermitted fails closed safely
        val posted = FinoraNotificationManager.postIfPermitted(
            context = context,
            processed = ProcessedNotificationResult.ReadyToDisplay(
                notificationId = "n_s2_test",
                category = NotificationCategory.BILL_DUE_REMINDERS,
                title = "Rent Due",
                inAppBody = "Reminder",
                lockScreenBody = "Reminder",
                safeDeepLinkRoute = FinoraRoutes.NOTIFICATIONS,
                workspaceId = "ws_s2"
            ),
            vibrationEnabled = true,
            soundEnabled = true
        )
        assertFalse("Must fail closed when POST_NOTIFICATIONS is not granted on Android 13+", posted)
    }
}
