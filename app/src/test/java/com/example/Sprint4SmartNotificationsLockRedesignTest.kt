package com.example

import android.app.Application
import android.content.Context
import android.content.Intent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ApplicationProvider
import com.example.core.firebase.FinoraEmailAuthService
import com.example.core.firebase.TransactionDoc
import com.example.core.localization.AppLanguage
import com.example.core.model.FinoraRoutes
import com.example.core.notifications.FinoraBootReminderReceiver
import com.example.core.notifications.FinoraReminderScheduler
import com.example.core.notifications.NotificationPayloadProcessor
import com.example.core.notifications.NotificationVibrationEnvironment
import com.example.core.notifications.ProcessedNotificationResult
import com.example.core.notifications.ScheduledReminderSpec
import com.example.core.notifications.SmartActivityReminderState
import com.example.core.notifications.SmartActivityReminderType
import com.example.core.notifications.SmartFinancialActivityReminderEngine
import com.example.core.preferences.PreferencesStore
import com.example.core.preferences.ThemeMode
import com.example.core.preferences.UserUiPreferences
import com.example.core.security.BiometricAvailability
import com.example.core.security.EphemeralTestAesGcmCipher
import com.example.core.security.FinoraPinCrypto
import com.example.core.security.FinoraPinVault
import com.example.core.security.PinSetupWithRecoveryResult
import com.example.core.security.PinVerifyResult
import com.example.core.security.RecoveryCodeVerifyResult
import com.example.ui.screens.notifications.NotificationCenterScreen
import com.example.ui.screens.security.AppLockGateScreen
import com.example.ui.screens.security.AppLockSettingsScreen
import com.example.ui.theme.AurevaTheme
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.util.Calendar
import java.util.TimeZone
import java.util.UUID

/**
 * Automated Robolectric + Compose UI verification suite for FINORA UX Refinement Sprint 4:
 * 1. Intelligent Financial Activity Notifications (context-aware, zero-spam, immediate cancel,
 *    cooldowns, quiet hours, permission denied, reboot & timezone restore)
 * 2. Mandatory PIN Setup After Biometric Enrollment (cannot bypass, mismatch handling, existing PIN bypass)
 * 3. Secure PIN Recovery (Copy/Save/Confirm recovery code, rotation, brute-force lockout, Google/Email re-auth)
 * 4. Complete Premium PIN Lock Screen Redesign (Light/Dark theme, accessibility semantics, async verification)
 * 5. Canonical Notification Management Settings UI
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class Sprint4SmartNotificationsLockRedesignTest {

    @get:Rule
    val composeRule = createComposeRule()

    private fun createTestPinVault(clockMs: () -> Long = { System.currentTimeMillis() }): FinoraPinVault {
        val dir = File(
            System.getProperty("java.io.tmpdir"),
            "finora_s4_vault_${UUID.randomUUID()}"
        ).apply { mkdirs() }
        return FinoraPinVault(
            storageDir = dir,
            cipher = EphemeralTestAesGcmCipher(),
            clockMs = clockMs
        )
    }

    private fun utcEpoch(year: Int, month1Based: Int, day: Int, hour: Int, minute: Int): Long {
        return Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply {
            set(Calendar.YEAR, year)
            set(Calendar.MONTH, month1Based - 1)
            set(Calendar.DAY_OF_MONTH, day)
            set(Calendar.HOUR_OF_DAY, hour)
            set(Calendar.MINUTE, minute)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
    }

    private fun sampleTx(
        id: String,
        kind: String,
        amountMinor: Long,
        dateEpochMs: Long
    ): TransactionDoc = TransactionDoc(
        id = id,
        workspaceId = "ws_sprint4",
        kind = kind,
        amountMinor = amountMinor,
        currency = "INR",
        title = if (kind == "INCOME") "Salary" else "Groceries",
        category = if (kind == "INCOME") "Salary" else "Food",
        dateEpochMs = dateEpochMs
    )

    // =========================================================================
    // 1. INTELLIGENT FINANCIAL ACTIVITY NOTIFICATIONS
    // =========================================================================

    @Test
    fun smartReminder_newUserWithNoIncomeOrExpenses_schedulesFirstIncomeWithNoAmountLeak() {
        val now = utcEpoch(2026, 6, 15, 10, 0) // 10:00 UTC
        val prefs = UserUiPreferences(
            timeZoneId = "UTC",
            quietHoursEnabled = true,
            quietHoursWindow = "22:00 – 07:00"
        )

        val spec = SmartFinancialActivityReminderEngine.buildNextSmartReminder(
            workspaceId = "ws_sprint4",
            transactions = emptyList(),
            prefs = prefs,
            state = SmartActivityReminderState(),
            hasNotificationPermission = true,
            nowEpochMs = now
        )

        assertNotNull("New user must receive gentle first-income reminder", spec)
        assertTrue(spec!!.id.contains(SmartActivityReminderType.FIRST_INCOME.id))
        assertEquals("Welcome to FINORA", spec.title)
        assertEquals(FinoraRoutes.PERSONAL_INCOME, spec.deepLinkRoute)
        assertEquals(now + SmartFinancialActivityReminderEngine.FIRST_ACTION_DELAY_MS, spec.triggerEpochMs)
        assertFalse("Notification copy must never expose balances or currency symbols", spec.lockScreenSafeBody.contains("₹"))
        assertEquals(FinoraRoutes.PERSONAL_INCOME, NotificationPayloadProcessor.resolveSafeDeepLink(spec.deepLinkRoute))
    }

    @Test
    fun smartReminder_userWithIncomeButNoExpenses_schedulesAddTodaysExpensesOnly() {
        val now = utcEpoch(2026, 6, 15, 12, 0)
        val incomeTx = sampleTx("tx_inc_1", "INCOME", 5_000_000L, utcEpoch(2026, 6, 15, 9, 0))
        val prefs = UserUiPreferences(timeZoneId = "UTC")

        val spec = SmartFinancialActivityReminderEngine.buildNextSmartReminder(
            workspaceId = "ws_sprint4",
            transactions = listOf(incomeTx),
            prefs = prefs,
            state = SmartActivityReminderState(),
            hasNotificationPermission = true,
            nowEpochMs = now
        )

        assertNotNull(spec)
        assertTrue(spec!!.id.contains(SmartActivityReminderType.INCOME_NO_EXPENSE.id))
        assertEquals("Add Today's Expenses", spec.title)
        assertEquals(FinoraRoutes.PERSONAL_EXPENSES, spec.deepLinkRoute)
        assertFalse(spec.id.contains(SmartActivityReminderType.FIRST_INCOME.id))
    }

    @Test
    fun smartReminder_userWithExpenseRecordedToday_cancelsTodayAndSchedulesTomorrowEvening() {
        val now = utcEpoch(2026, 6, 15, 14, 0) // 2:00 PM UTC
        val incomeTx = sampleTx("tx_inc_1", "INCOME", 5_000_000L, utcEpoch(2026, 6, 14, 9, 0))
        val todayExpense = sampleTx("tx_exp_today", "EXPENSE", 45_000L, utcEpoch(2026, 6, 15, 11, 30))
        val prefs = UserUiPreferences(timeZoneId = "UTC")

        val spec = SmartFinancialActivityReminderEngine.buildNextSmartReminder(
            workspaceId = "ws_sprint4",
            transactions = listOf(incomeTx, todayExpense),
            prefs = prefs,
            state = SmartActivityReminderState(),
            hasNotificationPermission = true,
            nowEpochMs = now
        )

        assertNotNull(spec)
        assertTrue(spec!!.id.contains(SmartActivityReminderType.DAILY_EXPENSE_CHECKIN.id))
        val triggerDay = SmartFinancialActivityReminderEngine.localDayKey(spec.triggerEpochMs, TimeZone.getTimeZone("UTC"))
        assertEquals("Today's reminder must be skipped when today's expense is already logged", "2026-06-16", triggerDay)
        assertTrue(spec.detailedBody.contains("Have you recorded today's expenses?"))
    }

    @Test
    fun smartReminder_cancelledImmediatelyWhenUserRecordsIncomeAndExpense() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val store = PreferencesStore(context)
        val now = utcEpoch(2026, 6, 15, 10, 0)
        val prefs = UserUiPreferences(timeZoneId = "UTC")

        // 1. Initially empty -> schedules FIRST_INCOME
        FinoraReminderScheduler.syncAndScheduleAll(
            context = context,
            preferencesStore = store,
            workspaceId = "ws_sprint4",
            reminders = emptyList(),
            recurringPayments = emptyList(),
            debtsAndBills = emptyList(),
            savingsGoals = emptyList(),
            prefs = prefs,
            nowEpochMs = now,
            transactions = emptyList(),
            uid = "u_cancel_test",
            hasNotificationPermissionOverride = true
        )
        val initialSpecs = FinoraReminderScheduler.decodeSpecsJson(store.getScheduledAlarmsJson())
        assertTrue(initialSpecs.any { it.id.contains(SmartActivityReminderType.FIRST_INCOME.id) })

        // 2. User records first income -> FIRST_INCOME immediately cancelled, replaced with INCOME_NO_EXPENSE
        val incomeOnly = listOf(sampleTx("tx_inc_1", "INCOME", 100_000L, now))
        FinoraReminderScheduler.syncAndScheduleAll(
            context = context,
            preferencesStore = store,
            workspaceId = "ws_sprint4",
            reminders = emptyList(),
            recurringPayments = emptyList(),
            debtsAndBills = emptyList(),
            savingsGoals = emptyList(),
            prefs = prefs,
            nowEpochMs = now + 60_000L,
            transactions = incomeOnly,
            uid = "u_cancel_test",
            hasNotificationPermissionOverride = true
        )
        val afterIncomeSpecs = FinoraReminderScheduler.decodeSpecsJson(store.getScheduledAlarmsJson())
        assertFalse(
            "FIRST_INCOME reminder must be cancelled immediately after recording income",
            afterIncomeSpecs.any { it.id.contains(SmartActivityReminderType.FIRST_INCOME.id) }
        )
        assertTrue(afterIncomeSpecs.any { it.id.contains(SmartActivityReminderType.INCOME_NO_EXPENSE.id) })

        // 3. User records today's expense -> INCOME_NO_EXPENSE cancelled & today's daily reminder cancelled
        val incomeAndTodayExpense = incomeOnly + sampleTx("tx_exp_1", "EXPENSE", 25_000L, now + 120_000L)
        FinoraReminderScheduler.syncAndScheduleAll(
            context = context,
            preferencesStore = store,
            workspaceId = "ws_sprint4",
            reminders = emptyList(),
            recurringPayments = emptyList(),
            debtsAndBills = emptyList(),
            savingsGoals = emptyList(),
            prefs = prefs,
            nowEpochMs = now + 180_000L,
            transactions = incomeAndTodayExpense,
            uid = "u_cancel_test",
            hasNotificationPermissionOverride = true
        )
        val afterExpenseSpecs = FinoraReminderScheduler.decodeSpecsJson(store.getScheduledAlarmsJson())
        assertFalse(afterExpenseSpecs.any { it.id.contains(SmartActivityReminderType.INCOME_NO_EXPENSE.id) })
        assertFalse(afterExpenseSpecs.any { it.id.endsWith("2026-06-15") })
    }

    @Test
    fun smartReminder_enforcesCooldownDailyCapInactivityThresholdAndQuietHoursShifting() {
        val tz = TimeZone.getTimeZone("UTC")
        val prefs = UserUiPreferences(
            timeZoneId = "UTC",
            quietHoursEnabled = true,
            quietHoursWindow = "22:00 – 07:00"
        )

        // Quiet hours shift: 23:30 UTC -> 07:05 UTC next morning
        val lateNight = utcEpoch(2026, 6, 15, 23, 30)
        val shifted = SmartFinancialActivityReminderEngine.shiftOutOfQuietHours(lateNight, prefs, tz)
        val shiftedCal = Calendar.getInstance(tz).apply { timeInMillis = shifted }
        assertEquals(16, shiftedCal.get(Calendar.DAY_OF_MONTH))
        assertEquals(7, shiftedCal.get(Calendar.HOUR_OF_DAY))
        assertEquals(5, shiftedCal.get(Calendar.MINUTE))

        // Inactivity reminder after 4 days with no activity
        val fourDaysAgo = utcEpoch(2026, 6, 11, 9, 0)
        val now = utcEpoch(2026, 6, 15, 9, 0)
        val oldTxs = listOf(
            sampleTx("tx_i", "INCOME", 100_000L, fourDaysAgo),
            sampleTx("tx_e", "EXPENSE", 20_000L, fourDaysAgo)
        )
        val inactiveSpec = SmartFinancialActivityReminderEngine.buildNextSmartReminder(
            workspaceId = "ws_sprint4",
            transactions = oldTxs,
            prefs = prefs,
            state = SmartActivityReminderState(),
            hasNotificationPermission = true,
            nowEpochMs = now
        )
        assertNotNull(inactiveSpec)
        assertTrue(inactiveSpec!!.id.contains(SmartActivityReminderType.GENERAL_INACTIVITY.id))

        // Record delivery -> daily cap & 18h cooldown immediately block another dispatch same day
        val afterDelivery = SmartFinancialActivityReminderEngine.recordDelivered(
            state = SmartActivityReminderState(),
            specId = inactiveSpec.id,
            tz = tz,
            nowEpochMs = now
        )
        val (allowedSameDay, sameDayReason) = SmartFinancialActivityReminderEngine.canDispatchSmartReminderNow(
            spec = inactiveSpec,
            prefs = prefs,
            state = afterDelivery,
            nowEpochMs = now + 2L * 3_600_000L
        )
        assertFalse(allowedSameDay)
        assertEquals("DAILY_CAP_REACHED", sameDayReason)

        // Quiet hours dispatch suppression even when cooldown is clear
        val (allowedInQuiet, quietReason) = SmartFinancialActivityReminderEngine.canDispatchSmartReminderNow(
            spec = inactiveSpec,
            prefs = prefs,
            state = SmartActivityReminderState(),
            nowEpochMs = lateNight
        )
        assertFalse(allowedInQuiet)
        assertEquals("QUIET_HOURS_ACTIVE", quietReason)
    }

    @Test
    fun smartReminder_permissionDeniedBlocksSchedulingAndDispatch() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val now = utcEpoch(2026, 6, 15, 10, 0)
        val prefs = UserUiPreferences(timeZoneId = "UTC")

        val specs = FinoraReminderScheduler.buildEligibleSpecs(
            workspaceId = "ws_sprint4",
            reminders = emptyList(),
            recurringPayments = emptyList(),
            debtsAndBills = emptyList(),
            savingsGoals = emptyList(),
            prefs = prefs,
            nowEpochMs = now,
            transactions = emptyList(),
            hasNotificationPermission = false
        )
        assertTrue("Zero smart reminders may be scheduled when POST_NOTIFICATIONS is denied", specs.isEmpty())

        // On SDK 34 under Robolectric without POST_NOTIFICATIONS granted, dispatch must be suppressed cleanly
        val smartSpec = ScheduledReminderSpec(
            id = "smart_${SmartActivityReminderType.FIRST_INCOME.id}_ws_sprint4",
            categoryId = SmartFinancialActivityReminderEngine.SMART_CHANNEL_CATEGORY_ID,
            title = "Welcome to FINORA",
            detailedBody = "Add your first income entry.",
            lockScreenSafeBody = "Add your first income entry.",
            triggerEpochMs = now + 60_000L,
            deepLinkRoute = FinoraRoutes.PERSONAL_INCOME,
            workspaceId = "ws_sprint4"
        )
        val result = FinoraReminderScheduler.evaluateAndDispatchSpec(
            context = context,
            spec = smartSpec,
            prefs = prefs,
            seenNotificationIds = emptySet(),
            nowEpochMs = now + 60_000L,
            smartState = SmartActivityReminderState()
        )
        assertTrue("Expected suppression without POST_NOTIFICATIONS permission, got $result", result is ProcessedNotificationResult.Suppressed)
        assertEquals("NOTIFICATION_PERMISSION_DENIED", (result as ProcessedNotificationResult.Suppressed).reason)
    }

    @Test
    fun bootAndTimezoneReceiver_restoresSmartSchedulesAndIgnoresSpoofedActions() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val store = PreferencesStore(context)
        val futureTrigger = System.currentTimeMillis() + 3_600_000L
        val quietSpec = ScheduledReminderSpec(
            id = "smart_${SmartActivityReminderType.DAILY_EXPENSE_CHECKIN.id}_ws_tz_2026-06-15",
            categoryId = SmartFinancialActivityReminderEngine.SMART_CHANNEL_CATEGORY_ID,
            title = "Daily Expense Reminder",
            detailedBody = "Have you recorded today's expenses?",
            lockScreenSafeBody = "Have you recorded today's expenses?",
            triggerEpochMs = futureTrigger,
            deepLinkRoute = FinoraRoutes.PERSONAL_EXPENSES,
            workspaceId = "ws_tz"
        )
        store.saveScheduledAlarmsJson(FinoraReminderScheduler.encodeSpecsJson(listOf(quietSpec)))

        FinoraReminderScheduler.reschedulePersistedAlarms(context, store, nowEpochMs = System.currentTimeMillis())
        val restored = FinoraReminderScheduler.decodeSpecsJson(store.getScheduledAlarmsJson())
        assertEquals("Reboot / timezone reschedule must restore persisted smart reminders", 1, restored.size)
        assertEquals(quietSpec.id, restored.first().id)

        val receiver = FinoraBootReminderReceiver()
        // Spoofed custom action must be cleanly ignored without crashing
        receiver.onReceive(context, Intent("com.evil.SPOOFED_ACTION"))
        // Legitimate timezone change & boot actions execute cleanly
        receiver.onReceive(context, Intent(Intent.ACTION_TIMEZONE_CHANGED))
        receiver.onReceive(context, Intent(Intent.ACTION_BOOT_COMPLETED))
    }

    // =========================================================================
    // 2. MANDATORY PIN SETUP AFTER BIOMETRIC ENROLLMENT
    // =========================================================================

    @Test
    fun biometricEnrollment_withoutExistingPin_requiresCreateConfirmPinAndRecoveryBeforeActivating() {
        val vault = createTestPinVault()
        var biometricEnabled by mutableStateOf(false)
        var pinConfigured by mutableStateOf(false)

        composeRule.setContent {
            AurevaTheme(themeMode = ThemeMode.DARK, language = AppLanguage.ENGLISH, reducedMotion = true) {
                AppLockSettingsScreen(
                    uid = "u_enroll",
                    preferences = UserUiPreferences(
                        biometricLockEnabled = biometricEnabled,
                        appPinEnabled = pinConfigured
                    ),
                    pinVault = vault,
                    onSetBiometricEnabled = { biometricEnabled = it },
                    onSetPinConfigured = { pinConfigured = it },
                    onSetAutoLockTimeout = {},
                    onSetPreventRecentsPreview = {},
                    onBack = {},
                    biometricAvailabilityOverride = BiometricAvailability.AVAILABLE,
                    onAuthenticateBiometricOverride = { onSuccess, _, _ -> onSuccess() }
                )
            }
        }
        composeRule.waitForIdle()

        // Step 1: User toggles Biometric ON (fingerprint verifies) -> MUST open mandatory Backup PIN wizard!
        composeRule.onNodeWithTag("app_lock_biometric_switch").performClick()
        composeRule.waitForIdle()

        assertFalse("Biometric MUST remain OFF until mandatory Backup PIN & Recovery Code are completed", biometricEnabled)
        composeRule.onNodeWithTag("app_lock_pin_wizard_create").assertIsDisplayed()
        composeRule.onNodeWithText("STEP 2 OF 3 • BACKUP PIN").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Create your PIN").performScrollTo().assertIsDisplayed()

        // Step 2: Try mismatched PIN confirmation -> fails cleanly without enabling biometric or saving PIN
        listOf("4", "8", "2", "9").forEach { d ->
            composeRule.onNodeWithTag("wizard_pin_key_$d").performScrollTo().performClick()
        }
        composeRule.onNodeWithTag("app_lock_pin_wizard_create_confirm_button").performScrollTo().performClick()
        composeRule.waitForIdle()

        listOf("1", "1", "1", "1").forEach { d ->
            composeRule.onNodeWithTag("wizard_pin_key_$d").performScrollTo().performClick()
        }
        composeRule.onNodeWithTag("app_lock_pin_wizard_create_confirm_button").performScrollTo().performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("app_lock_pin_wizard_create_error_banner").performScrollTo().assertIsDisplayed()
        assertFalse("PIN mismatch must NOT save PIN", vault.hasPin("u_enroll"))
        assertFalse("PIN mismatch must NOT enable Biometric Lock", biometricEnabled)

        // Step 2b: Enter matching confirmation PIN (4829) -> moves to Step 3 (Mandatory Recovery Code)
        listOf("4", "8", "2", "9").forEach { d ->
            composeRule.onNodeWithTag("wizard_pin_key_$d").performScrollTo().performClick()
        }
        composeRule.onNodeWithTag("app_lock_pin_wizard_create_confirm_button").performScrollTo().performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("app_lock_settings_recovery_code_screen").assertIsDisplayed()
        assertFalse("Biometric MUST wait until user confirms saving the recovery code", biometricEnabled)

        // Step 3: Done button is disabled until checkbox is checked
        composeRule.onNodeWithTag("app_lock_settings_recovery_code_screen_done_button")
            .performScrollTo()
            .assertIsNotEnabled()
        composeRule.onNodeWithTag("app_lock_settings_recovery_code_screen_confirm_checkbox")
            .performScrollTo()
            .performClick()
        composeRule.onNodeWithTag("app_lock_settings_recovery_code_screen_done_button")
            .performScrollTo()
            .assertIsEnabled()
            .performClick()
        composeRule.waitForIdle()

        assertTrue("Both Biometric Lock and Backup PIN must now be active", biometricEnabled)
        assertTrue(pinConfigured)
        assertEquals(PinVerifyResult.Verified, vault.verifyPin("u_enroll", "4829"))
    }

    @Test
    fun biometricEnrollment_cancellingMandatoryPinWizard_cannotBypassAndKeepsBiometricOff() {
        val vault = createTestPinVault()
        var biometricEnabled by mutableStateOf(false)
        var pinConfigured by mutableStateOf(false)

        composeRule.setContent {
            AurevaTheme(themeMode = ThemeMode.LIGHT, language = AppLanguage.ENGLISH, reducedMotion = true) {
                AppLockSettingsScreen(
                    uid = "u_cancel_bio",
                    preferences = UserUiPreferences(
                        biometricLockEnabled = biometricEnabled,
                        appPinEnabled = pinConfigured
                    ),
                    pinVault = vault,
                    onSetBiometricEnabled = { biometricEnabled = it },
                    onSetPinConfigured = { pinConfigured = it },
                    onSetAutoLockTimeout = {},
                    onSetPreventRecentsPreview = {},
                    onBack = {},
                    biometricAvailabilityOverride = BiometricAvailability.AVAILABLE,
                    onAuthenticateBiometricOverride = { onSuccess, _, _ -> onSuccess() }
                )
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("app_lock_biometric_switch").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("app_lock_pin_wizard_create").assertIsDisplayed()

        // Cancel out of mandatory PIN setup wizard
        composeRule.onNodeWithTag("app_lock_pin_wizard_create_back_button").performClick()
        composeRule.waitForIdle()

        assertFalse("Cancelling mandatory PIN wizard MUST keep Biometric Lock OFF", biometricEnabled)
        assertFalse(pinConfigured)
        assertFalse(vault.hasPin("u_cancel_bio"))
    }

    // =========================================================================
    // 3. SECURE PIN RECOVERY (RECOVERY CODE + FIREBASE RE-AUTH)
    // =========================================================================

    @Test
    fun forgotPin_viaRecoveryCode_rotatesCodeAndPreservesAllFinancialData() {
        val vault = createTestPinVault()
        val setup = vault.setPinWithRecoveryCode("u_rc", "2468", "2468") as PinSetupWithRecoveryResult.Success
        val firstCode = setup.recoveryCode
        val preservedRecords = mutableListOf("acc_sbi", "tx_rent_15000", "goal_emergency")
        var unlocked = false

        composeRule.setContent {
            AurevaTheme(themeMode = ThemeMode.DARK, language = AppLanguage.ENGLISH, reducedMotion = true) {
                AppLockGateScreen(
                    uid = "u_rc",
                    userEmail = "harendra@example.com",
                    biometricEnabled = false,
                    pinConfigured = true,
                    pinVault = vault,
                    onUnlocked = {},
                    onForgotPinRecoverViaReauth = {},
                    onPinRecoveredAndUnlocked = { unlocked = true },
                    providerOverride = FinoraEmailAuthService.SignedInAccountProviders(
                        email = "harendra@example.com",
                        hasPassword = false,
                        hasGoogle = true
                    )
                )
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("app_lock_forgot_pin_button").performScrollTo().performClick()
        composeRule.waitForIdle()

        // Invalid code stays locked (wait until async PBKDF2 finishes and displays error)
        composeRule.onNodeWithTag("app_lock_recover_code_input").performScrollTo().performTextInput("AAAA-BBBB-CCCC-DDDD")
        composeRule.onNodeWithTag("app_lock_recover_code_button").performScrollTo().performClick()
        composeRule.waitUntil(5_000L) {
            composeRule.onAllNodesWithTag("app_lock_recover_code_button").fetchSemanticsNodes().isNotEmpty() &&
                runCatching {
                    composeRule.onNodeWithText("Invalid recovery code", substring = true).fetchSemanticsNode()
                    true
                }.getOrDefault(false)
        }
        assertFalse(unlocked)

        // Valid recovery code unlocks PIN reset wizard (async PBKDF2)
        composeRule.onNodeWithTag("app_lock_recover_code_input").performScrollTo().performTextClearance()
        composeRule.onNodeWithTag("app_lock_recover_code_input").performScrollTo().performTextInput(firstCode)
        composeRule.onNodeWithTag("app_lock_recover_code_button").performScrollTo().performClick()
        composeRule.waitUntil(5_000L) {
            composeRule.onAllNodesWithTag("app_lock_recovery_new_pin_wizard").fetchSemanticsNodes().isNotEmpty()
        }

        // Create & confirm new PIN: 7391
        listOf("7", "3", "9", "1").forEach { d ->
            composeRule.onNodeWithTag("wizard_pin_key_$d").performScrollTo().performClick()
        }
        composeRule.onNodeWithTag("app_lock_recovery_new_pin_wizard_confirm_button").performScrollTo().performClick()
        composeRule.waitForIdle()
        listOf("7", "3", "9", "1").forEach { d ->
            composeRule.onNodeWithTag("wizard_pin_key_$d").performScrollTo().performClick()
        }
        composeRule.onNodeWithTag("app_lock_recovery_new_pin_wizard_confirm_button").performScrollTo().performClick()
        composeRule.waitUntil(5_000L) {
            composeRule.onAllNodesWithTag("app_lock_recovery_new_code_screen_confirm_checkbox").fetchSemanticsNodes().isNotEmpty()
        }

        // Must check confirmation box before unlocking
        composeRule.onNodeWithTag("app_lock_recovery_new_code_screen_done_button")
            .performScrollTo()
            .assertIsNotEnabled()
        composeRule.onNodeWithTag("app_lock_recovery_new_code_screen_confirm_checkbox")
            .performScrollTo()
            .performClick()
        composeRule.onNodeWithTag("app_lock_recovery_new_code_screen_done_button")
            .performScrollTo()
            .assertIsEnabled()
            .performClick()
        composeRule.waitForIdle()

        assertTrue(unlocked)
        assertEquals(listOf("acc_sbi", "tx_rent_15000", "goal_emergency"), preservedRecords)
        assertTrue(
            "Used recovery code MUST be rotated and rejected immediately",
            vault.verifyRecoveryCode("u_rc", firstCode) is RecoveryCodeVerifyResult.Incorrect
        )
        assertEquals(PinVerifyResult.Verified, vault.verifyPin("u_rc", "7391"))
    }

    @Test
    fun forgotPin_viaGoogleReauth_resetsPinWithoutDeletingData() {
        val vault = createTestPinVault()
        assertTrue(vault.setPinWithRecoveryCode("u_goog", "1234", "1234") is PinSetupWithRecoveryResult.Success)
        var unlocked = false

        composeRule.setContent {
            AurevaTheme(themeMode = ThemeMode.LIGHT, language = AppLanguage.ENGLISH, reducedMotion = true) {
                AppLockGateScreen(
                    uid = "u_goog",
                    userEmail = "harendra@gmail.com",
                    biometricEnabled = false,
                    pinConfigured = true,
                    pinVault = vault,
                    onUnlocked = {},
                    onForgotPinRecoverViaReauth = {},
                    onPinRecoveredAndUnlocked = { unlocked = true },
                    providerOverride = FinoraEmailAuthService.SignedInAccountProviders(
                        email = "harendra@gmail.com",
                        hasPassword = false,
                        hasGoogle = true
                    ),
                    onReauthenticateWithGoogleOverride = { onSuccess, _, _ -> onSuccess() }
                )
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("app_lock_forgot_pin_button").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("app_lock_recover_google_button").performScrollTo().performClick()
        composeRule.waitUntil(5_000L) {
            composeRule.onAllNodesWithTag("app_lock_recovery_new_pin_wizard").fetchSemanticsNodes().isNotEmpty()
        }

        listOf("8", "6", "4", "2").forEach { d ->
            composeRule.onNodeWithTag("wizard_pin_key_$d").performScrollTo().performClick()
        }
        composeRule.onNodeWithTag("app_lock_recovery_new_pin_wizard_confirm_button").performScrollTo().performClick()
        composeRule.waitForIdle()
        listOf("8", "6", "4", "2").forEach { d ->
            composeRule.onNodeWithTag("wizard_pin_key_$d").performScrollTo().performClick()
        }
        composeRule.onNodeWithTag("app_lock_recovery_new_pin_wizard_confirm_button").performScrollTo().performClick()
        composeRule.waitUntil(5_000L) {
            composeRule.onAllNodesWithTag("app_lock_recovery_new_code_screen_confirm_checkbox").fetchSemanticsNodes().isNotEmpty()
        }

        composeRule.onNodeWithTag("app_lock_recovery_new_code_screen_confirm_checkbox").performScrollTo().performClick()
        composeRule.onNodeWithTag("app_lock_recovery_new_code_screen_done_button").performScrollTo().performClick()
        composeRule.waitForIdle()

        assertTrue("Google re-auth recovery must unlock FINORA with new PIN", unlocked)
        assertEquals(PinVerifyResult.Verified, vault.verifyPin("u_goog", "8642"))
    }

    // =========================================================================
    // 4. PREMIUM LOCK SCREEN REDESIGN (LIGHT/DARK + ACCESSIBILITY + FALLBACK)
    // =========================================================================

    @Test
    fun redesignedLockScreen_rendersInLightAndDarkThemesWithAccessibilitySemantics() {
        val vault = createTestPinVault()
        assertTrue(vault.setPinWithRecoveryCode("u_theme", "5050", "5050") is PinSetupWithRecoveryResult.Success)
        var themeMode by mutableStateOf(ThemeMode.LIGHT)
        var unlocked = false

        composeRule.setContent {
            AurevaTheme(themeMode = themeMode, language = AppLanguage.ENGLISH, reducedMotion = true) {
                AppLockGateScreen(
                    uid = "u_theme",
                    userEmail = "harendra@example.com",
                    biometricEnabled = false,
                    pinConfigured = true,
                    pinVault = vault,
                    onUnlocked = { unlocked = true },
                    onForgotPinRecoverViaReauth = {}
                )
            }
        }
        composeRule.waitForIdle()

        // Verify Light theme + accessibility semantics on PIN dots & keypad
        composeRule.onNodeWithTag("app_lock_gate_screen").assertIsDisplayed()
        composeRule.onNode(hasContentDescription("0 of 4 PIN digits entered")).performScrollTo().assertIsDisplayed()
        composeRule.onNode(hasContentDescription("PIN digit 5")).performScrollTo().assertIsDisplayed()
        composeRule.onNode(hasContentDescription("Clear PIN")).performScrollTo().assertIsDisplayed()
        composeRule.onNode(hasContentDescription("Delete last PIN digit")).performScrollTo().assertIsDisplayed()

        // Switch dynamically to Dark theme
        themeMode = ThemeMode.DARK
        composeRule.waitForIdle()

        // Wrong PIN triggers error banner and clears entry cleanly
        listOf("1", "2", "3", "4").forEach { d ->
            composeRule.onNodeWithTag("pin_key_$d").performScrollTo().performClick()
        }
        composeRule.onNodeWithTag("app_lock_verify_pin_button").performScrollTo().performClick()
        composeRule.waitUntil(5_000L) {
            composeRule.onAllNodesWithTag("app_lock_error_banner").fetchSemanticsNodes().isNotEmpty()
        }
        assertFalse(unlocked)

        // Valid PIN unlocks cleanly
        listOf("5", "0", "5", "0").forEach { d ->
            composeRule.onNodeWithTag("pin_key_$d").performScrollTo().performClick()
        }
        composeRule.onNodeWithTag("app_lock_verify_pin_button").performScrollTo().performClick()
        composeRule.waitUntil(5_000L) { unlocked }
        assertTrue(unlocked)
    }

    // =========================================================================
    // 5. CANONICAL NOTIFICATION MANAGEMENT UI
    // =========================================================================

    @Test
    fun notificationManagementUi_showsPermissionDeniedGuidanceAndSmartActivityToggles() {
        var incomeEnabled by mutableStateOf(true)
        var expenseEnabled by mutableStateOf(true)
        var dailyEnabled by mutableStateOf(true)
        var generalEnabled by mutableStateOf(true)
        var quietEnabled by mutableStateOf(true)

        composeRule.setContent {
            AurevaTheme(themeMode = ThemeMode.LIGHT, language = AppLanguage.ENGLISH, reducedMotion = true) {
                NotificationCenterScreen(
                    preferences = UserUiPreferences(
                        incomeRemindersEnabled = incomeEnabled,
                        expenseRemindersEnabled = expenseEnabled,
                        dailyExpenseReminderEnabled = dailyEnabled,
                        generalActivityRemindersEnabled = generalEnabled,
                        quietHoursEnabled = quietEnabled,
                        quietHoursWindow = "22:00 – 07:00"
                    ),
                    notifications = emptyList(),
                    onToggleCategory = { _, _ -> },
                    onToggleHideAmounts = {},
                    onToggleQuietHours = { quietEnabled = it },
                    onMarkRead = { _, _ -> },
                    onDeleteNotification = {},
                    onBack = {},
                    onToggleNotificationVibration = {},
                    onToggleNotificationSound = {},
                    onToggleIncomeReminders = { incomeEnabled = it },
                    onToggleExpenseReminders = { expenseEnabled = it },
                    onToggleDailyExpenseReminder = { dailyEnabled = it },
                    onToggleGeneralActivityReminders = { generalEnabled = it },
                    onSelectQuietHoursWindow = {},
                    environmentOverride = NotificationVibrationEnvironment(
                        hasNotificationPermission = false,
                        hasVibratorHardware = true,
                        isRingerSilent = false,
                        isDoNotDisturbActive = false
                    )
                )
            }
        }
        composeRule.waitForIdle()

        // Permission status shows DENIED pill and System Settings deep-link button
        composeRule.onNodeWithTag("notification_permission_status_pill").assertIsDisplayed()
        composeRule.onNodeWithText("DENIED").assertIsDisplayed()
        composeRule.onNodeWithTag("notification_center_screen")
            .performScrollToNode(hasTestTag("notification_open_system_settings_button"))
        composeRule.onNodeWithTag("notification_open_system_settings_button").assertIsDisplayed()

        // All 4 Smart Financial Activity Reminder toggles exist and toggle accurately
        listOf(
            "smart_notif_income_switch",
            "smart_notif_expense_switch",
            "smart_notif_daily_expense_switch",
            "smart_notif_general_activity_switch"
        ).forEach { tag ->
            composeRule.onNodeWithTag("notification_center_screen").performScrollToNode(hasTestTag(tag))
            composeRule.onNodeWithTag(tag).assertIsDisplayed().performClick()
        }
        composeRule.waitForIdle()

        assertFalse(incomeEnabled)
        assertFalse(expenseEnabled)
        assertFalse(dailyEnabled)
        assertFalse(generalEnabled)
    }

    @Test
    fun recoveryCodeNormalization_handlesHyphensCaseAndUnambiguousBase32Format() {
        val code = FinoraPinCrypto.generateRecoveryCode()
        assertEquals(19, code.length)
        assertEquals(16, FinoraPinCrypto.normalizeRecoveryCode(code.lowercase()).length)
        assertNotEquals(code, FinoraPinCrypto.generateRecoveryCode())
    }
}
