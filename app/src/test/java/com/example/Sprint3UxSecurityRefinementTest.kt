package com.example

import android.content.Context
import android.content.Intent
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ApplicationProvider
import com.example.core.ads.FinoraAdConfig
import com.example.core.domain.FinoraDomainEngine
import com.example.core.export.ExportDateRangePreset
import com.example.core.export.FinoraExportFileHelper
import com.example.core.export.FinoraPdfReportGenerator
import com.example.core.export.PdfReportConfig
import com.example.core.export.WorkspaceExportSnapshot
import com.example.core.feedback.AndroidFinoraFeedbackController
import com.example.core.feedback.FinoraFeedbackEvent
import com.example.core.feedback.HapticPlaybackOutcome
import com.example.core.firebase.AccountDoc
import com.example.ui.viewmodel.CloudUiState
import com.example.core.firebase.ContactRelationship
import com.example.core.firebase.KhataDirection
import com.example.core.firebase.TransactionDoc
import com.example.core.firebase.WorkspaceContactDoc
import com.example.core.firebase.WorkspaceDoc
import com.example.core.firebase.WorkspaceRole
import com.example.core.localization.AppLanguage
import com.example.core.model.FinoraRoutes
import com.example.core.notifications.FinoraBootReminderReceiver
import com.example.core.notifications.FinoraReminderReceiver
import com.example.core.notifications.FinoraReminderScheduler
import com.example.core.notifications.NotificationVibrationEnvironment
import com.example.core.preferences.ThemeMode
import com.example.core.preferences.UserUiPreferences
import com.example.core.security.EphemeralTestAesGcmCipher
import com.example.core.security.FinoraPinVault
import com.example.core.security.PinSetupResult
import com.example.ui.layout.MoreDirectoryScreen
import com.example.ui.screens.export.PdfFinancialReportsScreen
import com.example.ui.screens.khata.KhataAddCustomerScreen
import com.example.ui.screens.khata.KhataAddEntryScreen
import com.example.ui.screens.notifications.NotificationCenterScreen
import com.example.ui.screens.personal.PersonalOverviewScreen
import com.example.ui.screens.security.AppLockGateScreen
import com.example.ui.theme.AurevaTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
class Sprint3UxSecurityRefinementTest {

    @get:Rule
    val composeRule = createComposeRule()

    private fun createTestPinVault(): FinoraPinVault {
        val dir = File(
            System.getProperty("java.io.tmpdir"),
            "finora_s3_vault_${UUID.randomUUID()}"
        ).apply { mkdirs() }
        return FinoraPinVault(
            storageDir = dir,
            cipher = EphemeralTestAesGcmCipher(),
            pbkdf2Iterations = 2_000
        )
    }

    private val sampleWorkspace = WorkspaceDoc(
        id = "ws_s3",
        name = "Harendra Personal",
        type = "PERSONAL",
        currency = "INR"
    )

    private val sampleCustomer = WorkspaceContactDoc(
        id = "cust_s3_1",
        workspaceId = "ws_s3",
        fullName = "Suresh Electronics",
        phoneNumber = "+919811223344",
        relationshipType = ContactRelationship.CUSTOMER.wireValue
    )

    private fun sampleExportSnapshot(): WorkspaceExportSnapshot = WorkspaceExportSnapshot(
        exportedByUid = "uid_sprint3",
        workspace = sampleWorkspace,
        accounts = listOf(
            AccountDoc(id = "acc_1", workspaceId = "ws_s3", name = "HDFC Bank", balanceMinor = 500_000L, currency = "INR")
        ),
        transactions = listOf(
            TransactionDoc(
                id = "tx_1",
                workspaceId = "ws_s3",
                kind = "INCOME",
                title = "Salary",
                category = "Salary",
                accountId = "acc_1",
                amountMinor = 800_000L,
                currency = "INR",
                dateEpochMs = System.currentTimeMillis() - 86_400_000L
            ),
            TransactionDoc(
                id = "tx_2",
                workspaceId = "ws_s3",
                kind = "EXPENSE",
                title = "Groceries",
                category = "Food",
                accountId = "acc_1",
                amountMinor = 120_000L,
                currency = "INR",
                dateEpochMs = System.currentTimeMillis()
            )
        ),
        contacts = listOf(sampleCustomer)
    )

    // =========================================================================
    // 1. AUTOMATIC BIOMETRIC PROMPT ON LAUNCH (NO EXTRA TAP, NO LOOP, FALLBACK)
    // =========================================================================

    @Test
    fun appLockGate_autoInvokesBiometricImmediatelyWithoutExtraTapAndUnlocksOnSuccess() {
        val vault = createTestPinVault()
        assertEquals(PinSetupResult.Success, vault.setPin("u_auto", "4826", "4826"))
        var invocations = 0
        var unlocked = false

        composeRule.setContent {
            AurevaTheme(themeMode = ThemeMode.LIGHT, language = AppLanguage.ENGLISH, reducedMotion = true) {
                AppLockGateScreen(
                    uid = "u_auto",
                    userEmail = "user@finora.app",
                    biometricEnabled = true,
                    pinConfigured = true,
                    pinVault = vault,
                    onUnlocked = { unlocked = true },
                    onLaunchBiometricOverride = { onSuccess, _, _ ->
                        invocations++
                        onSuccess()
                    }
                )
            }
        }
        composeRule.waitForIdle()

        assertEquals("BiometricPrompt must auto-invoke immediately once on launch", 1, invocations)
        assertTrue("Successful auto-invoked biometric prompt must unlock FINORA", unlocked)
    }

    @Test
    fun appLockGate_cancellationDoesNotLoopAndLockoutFallsBackToPinCleanly() {
        val vault = createTestPinVault()
        assertEquals(PinSetupResult.Success, vault.setPin("u_lockout", "7391", "7391"))
        var invocations = 0
        var unlocked = false

        composeRule.setContent {
            AurevaTheme(themeMode = ThemeMode.DARK, language = AppLanguage.ENGLISH, reducedMotion = true) {
                AppLockGateScreen(
                    uid = "u_lockout",
                    userEmail = "user@finora.app",
                    biometricEnabled = true,
                    pinConfigured = true,
                    pinVault = vault,
                    onUnlocked = { unlocked = true },
                    onLaunchBiometricOverride = { _, _, onError ->
                        invocations++
                        onError("Biometrics temporarily locked by Android. Use your FINORA PIN.")
                    }
                )
            }
        }
        composeRule.waitForIdle()

        assertEquals("Prompt must invoke once and never loop on lockout error", 1, invocations)
        assertFalse("Lockout error must never unlock FINORA", unlocked)
        // Lockout automatically switches cleanly to PIN keypad fallback
        composeRule.onNodeWithTag("app_lock_pin_dots").performScrollTo().assertIsDisplayed()
    }

    // =========================================================================
    // 2. REAL HAPTICS & VIBRATION PREFERENCE + HARDWARE AVAILABILITY HONESTY
    // =========================================================================

    @Test
    fun feedbackEngine_playHapticOnlyStrictlyEnforcesDisabledPreference() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val controller = AndroidFinoraFeedbackController(
            context = context,
            soundEnabled = false,
            soundVolume = 0.8f,
            hapticsEnabled = false
        )
        try {
            val outcome = controller.playHapticWithOutcome(FinoraFeedbackEvent.SAVE_SUCCESS)
            assertEquals(
                "Haptic playback must be strictly skipped when user disables haptics",
                HapticPlaybackOutcome.SKIPPED_DISABLED,
                outcome
            )
            controller.playHapticOnly(FinoraFeedbackEvent.TAP)
            assertEquals(HapticPlaybackOutcome.SKIPPED_DISABLED, controller.lastHapticOutcome)
        } finally {
            controller.release()
        }
    }

    @Test
    fun notificationCenter_disablesVibrationToggleWhenHardwareUnavailable() {
        composeRule.setContent {
            AurevaTheme(themeMode = ThemeMode.LIGHT, language = AppLanguage.ENGLISH, reducedMotion = true) {
                NotificationCenterScreen(
                    preferences = UserUiPreferences(notificationVibrationEnabled = true),
                    notifications = emptyList(),
                    onToggleCategory = { _, _ -> },
                    onToggleHideAmounts = {},
                    onToggleQuietHours = {},
                    onMarkRead = { _, _ -> },
                    onDeleteNotification = {},
                    onBack = {},
                    onToggleNotificationVibration = {},
                    environmentOverride = NotificationVibrationEnvironment(
                        hasNotificationPermission = true,
                        hasVibratorHardware = false,
                        isDoNotDisturbActive = false,
                        isRingerSilent = false
                    )
                )
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("notification_center_screen")
            .performScrollToNode(hasTestTag("notification_vibration_switch"))
        composeRule.onNodeWithTag("notification_vibration_switch").assertIsNotEnabled()
        composeRule.onNodeWithText("UNAVAILABLE").assertIsDisplayed()
    }

    // =========================================================================
    // 3. SIMPLIFIED KHATA NEW-CUSTOMER DIRECT ENTRY & ZERO DUPLICATE COPY
    // =========================================================================

    @Test
    fun khataAddCustomer_savesAndRoutesDirectlyToPreselectedEntryForm() {
        var nextDestinationCustomerId: String? = null
        composeRule.setContent {
            AurevaTheme(themeMode = ThemeMode.LIGHT, language = AppLanguage.ENGLISH, reducedMotion = true) {
                KhataAddCustomerScreen(
                    workspace = sampleWorkspace,
                    contacts = emptyList(),
                    onSaveCustomer = { _, _, _, _, _, cb -> cb("cust_new_99", null) },
                    onOpenExistingLedger = {},
                    onCustomerSavedNavigateToLedger = { createdId -> nextDestinationCustomerId = createdId },
                    onBack = {}
                )
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("khata_add_customer_screen")
            .performScrollToNode(hasTestTag("add_customer_name_input"))
        composeRule.onNodeWithTag("add_customer_name_input").performTextInput("Vikram Hardware")
        composeRule.onNodeWithTag("khata_add_customer_screen")
            .performScrollToNode(hasTestTag("add_customer_phone_input"))
        composeRule.onNodeWithTag("add_customer_phone_input").performTextInput("9876543210")

        composeRule.onNodeWithTag("khata_add_customer_screen")
            .performScrollToNode(hasTestTag("add_customer_save_button"))
        composeRule.onNodeWithText("Save Customer & Add Entry").assertIsDisplayed()
        composeRule.onNodeWithTag("add_customer_save_button").performClick()
        composeRule.waitForIdle()

        assertEquals("cust_new_99", nextDestinationCustomerId)
    }

    @Test
    fun khataAddEntry_removesDuplicateExplanatoryCopyAndNavigatesToCustomerLedgerOnSave() {
        var navigatedLedgerId: String? = null
        composeRule.setContent {
            AurevaTheme(themeMode = ThemeMode.LIGHT, language = AppLanguage.ENGLISH, reducedMotion = true) {
                KhataAddEntryScreen(
                    contacts = listOf(sampleCustomer),
                    preselectedContactId = sampleCustomer.id,
                    currency = "INR",
                    onSaveEntry = { _, _, _, _, _, cb -> cb(null) },
                    onAddPersonFirst = {},
                    onBack = {},
                    onEntrySavedNavigateToLedger = { cid -> navigatedLedgerId = cid }
                )
            }
        }
        composeRule.waitForIdle()

        // Verify redundant duplicate sentences are gone
        assertTrue(
            composeRule.onAllNodesWithText("You gave money to this customer.").fetchSemanticsNodes().isEmpty()
        )
        assertTrue(
            composeRule.onAllNodesWithText("You received money from this customer.").fetchSemanticsNodes().isEmpty()
        )

        // Complete a valid YOU RECEIVED entry and verify direct ledger return callback
        composeRule.onNodeWithTag("khata_add_entry_screen")
            .performScrollToNode(hasTestTag("khata_entry_dir_received"))
        composeRule.onNodeWithTag("khata_entry_dir_received").performClick()
        composeRule.onNodeWithTag("khata_add_entry_screen")
            .performScrollToNode(hasTestTag("khata_entry_amount_input"))
        composeRule.onNodeWithTag("khata_entry_amount_input").performTextInput("1500")
        composeRule.onNodeWithTag("khata_add_entry_screen")
            .performScrollToNode(hasTestTag("khata_save_entry_button"))
        composeRule.onNodeWithTag("khata_save_entry_button").performClick()
        composeRule.waitForIdle()

        assertEquals(sampleCustomer.id, navigatedLedgerId)
    }

    // =========================================================================
    // 4. ADMOB SINGLE MID-CONTENT PLACEMENT & CALENDAR + REPORTS DISCOVERABILITY
    // =========================================================================

    @Test
    fun adMobPolicy_allowsStrictlyOneMidContentPlacementOnOverviewAndExcludesOthers() {
        assertEquals(setOf(FinoraRoutes.PERSONAL_OVERVIEW), FinoraAdConfig.APPROVED_BANNER_ROUTES)
        assertTrue(FinoraAdConfig.isApprovedBannerRoute(FinoraRoutes.PERSONAL_OVERVIEW))
        assertFalse(FinoraAdConfig.isApprovedBannerRoute(FinoraRoutes.KHATA_OVERVIEW))
        assertFalse(FinoraAdConfig.isApprovedBannerRoute(FinoraRoutes.MORE_DIRECTORY))
        assertFalse(FinoraAdConfig.isApprovedBannerRoute(FinoraRoutes.SETTINGS_APP_LOCK))
        assertFalse(FinoraAdConfig.isApprovedBannerRoute(FinoraRoutes.SETTINGS_PDF_REPORTS))
        assertFalse(FinoraAdConfig.isApprovedBannerRoute(FinoraRoutes.KHATA_ADD_ENTRY))
        assertEquals("ca-app-pub-2255916819367878/4152680494", FinoraAdConfig.bannerAdUnitId(isDebugBuild = false))
        assertEquals("ca-app-pub-3940256099942544/9214589741", FinoraAdConfig.bannerAdUnitId(isDebugBuild = true))
    }

    @Test
    fun dashboardAndMore_surfaceCalendarAndCanonicalReportsAndGrowthProminentlyWithoutDuplicateReports() {
        var navigatedRoute: String? = null
        composeRule.setContent {
            AurevaTheme(themeMode = ThemeMode.LIGHT, language = AppLanguage.ENGLISH, reducedMotion = true) {
                MoreDirectoryScreen(
                    activeWorkspaceName = "Harendra Personal",
                    userDisplayName = "Harendra",
                    signedInEmail = "harendra@example.com",
                    unreadNotifications = 0,
                    onNavigate = { navigatedRoute = it },
                    onSignOut = {}
                )
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("more_featured_shortcuts").assertIsDisplayed()
        composeRule.onNodeWithTag("more_nav_calendar").assertIsDisplayed()
        composeRule.onNodeWithTag("more_nav_reports_growth").assertIsDisplayed()

        // No duplicate legacy ad banner or duplicate Reports rows in More
        assertTrue(composeRule.onAllNodesWithTag("overview_ad_banner_surface").fetchSemanticsNodes().isEmpty())
        assertTrue(composeRule.onAllNodesWithTag("more_nav_pdf_reports").fetchSemanticsNodes().isEmpty())

        composeRule.onNodeWithTag("more_nav_calendar").performClick()
        assertEquals(FinoraRoutes.PERSONAL_CALENDAR, navigatedRoute)

        composeRule.onNodeWithTag("more_nav_reports_growth").performClick()
        assertEquals(FinoraRoutes.SETTINGS_PDF_REPORTS, navigatedRoute)
    }

    @Test
    fun dashboardOverview_displaysCalendarAndReportsGrowthPillsImmediately() {
        var navigatedRoute: String? = null
        composeRule.setContent {
            AurevaTheme(themeMode = ThemeMode.LIGHT, language = AppLanguage.ENGLISH, reducedMotion = true) {
                PersonalOverviewScreen(
                    workspace = sampleWorkspace,
                    role = WorkspaceRole.OWNER,
                    canWrite = true,
                    accountsState = CloudUiState.Success(emptyList()),
                    transactionsState = CloudUiState.Success(emptyList()),
                    khataEntriesState = CloudUiState.Success(emptyList()),
                    cashflow = FinoraDomainEngine.RealCashflowSummary(
                        hasTransactions = false,
                        totalIncomeMinor = 0L,
                        totalExpenseMinor = 0L,
                        netCashflowMinor = 0L,
                        categorySpendMinor = emptyMap()
                    ),
                    primaryCurrency = "INR",
                    onNavigate = { navigatedRoute = it }
                )
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("personal_overview_screen")
            .performScrollToNode(hasTestTag("overview_open_calendar_pill"))
        composeRule.onNodeWithTag("overview_open_calendar_pill").assertIsDisplayed().performClick()
        assertEquals(FinoraRoutes.PERSONAL_CALENDAR, navigatedRoute)

        composeRule.onNodeWithTag("overview_open_reports_growth_pill").assertIsDisplayed().performClick()
        assertEquals(FinoraRoutes.SETTINGS_PDF_REPORTS, navigatedRoute)
    }

    // =========================================================================
    // 5. PDF REPORTS: VERIFIED DISK WRITE + IMMEDIATE READY MODAL + ERROR RETRY
    // =========================================================================

    @Test
    fun pdfReports_verifiedFileWriteOpensImmediateReadyModalWithPreviewShareSave() {
        val snap = sampleExportSnapshot()
        composeRule.setContent {
            AurevaTheme(themeMode = ThemeMode.LIGHT, language = AppLanguage.ENGLISH, reducedMotion = true) {
                PdfFinancialReportsScreen(
                    snapshot = snap,
                    onBack = {},
                    onOpenInteractiveAnalytics = {}
                )
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithText("Reports & Growth").assertIsDisplayed()
        composeRule.onNodeWithTag("pdf_reports_screen")
            .performScrollToNode(hasTestTag("pdf_generate_button"))
        composeRule.onNodeWithTag("pdf_generate_button").performClick()
        composeRule.waitUntil(timeoutMillis = 5_000L) {
            composeRule.onAllNodesWithTag("pdf_ready_modal").fetchSemanticsNodes().isNotEmpty()
        }

        // Prominent PDF Ready modal appears IMMEDIATELY with Preview / Share / Save actions
        composeRule.onNodeWithTag("pdf_ready_modal").assertIsDisplayed()
        composeRule.onNodeWithTag("pdf_ready_filename").assertIsDisplayed()
        composeRule.onNodeWithTag("pdf_ready_preview_button").assertIsDisplayed()
        composeRule.onNodeWithTag("pdf_ready_share_button").assertIsDisplayed()
        composeRule.onNodeWithTag("pdf_ready_save_button").assertIsDisplayed()
    }

    @Test
    fun pdfReports_generationFailureShowsReadableErrorAndRetryRecovers() {
        val snap = sampleExportSnapshot()
        var attempt = 0

        composeRule.setContent {
            AurevaTheme(themeMode = ThemeMode.LIGHT, language = AppLanguage.ENGLISH, reducedMotion = true) {
                PdfFinancialReportsScreen(
                    snapshot = snap,
                    onBack = {},
                    pdfGeneratorOverride = { s, cfg ->
                        attempt++
                        if (attempt == 1) {
                            throw IllegalStateException("Temporary PDF rendering fault")
                        }
                        FinoraPdfReportGenerator.generate(rawSnapshot = s, config = cfg)
                    }
                )
            }
        }
        composeRule.waitForIdle()

        // First attempt fails -> must NOT show false success modal; must show error + Retry
        composeRule.onNodeWithTag("pdf_reports_screen")
            .performScrollToNode(hasTestTag("pdf_generate_button"))
        composeRule.onNodeWithTag("pdf_generate_button").performClick()
        composeRule.waitForIdle()

        assertTrue(composeRule.onAllNodesWithTag("pdf_ready_modal").fetchSemanticsNodes().isEmpty())
        composeRule.onNodeWithTag("pdf_reports_screen")
            .performScrollToNode(hasTestTag("pdf_error_banner"))
        composeRule.onNodeWithTag("pdf_error_banner").assertIsDisplayed()
        composeRule.onNodeWithTag("pdf_retry_button").assertIsDisplayed()

        // Tap Retry -> succeeds and opens immediate PDF Ready modal
        composeRule.onNodeWithTag("pdf_retry_button").performClick()
        composeRule.waitUntil(5_000L) {
            composeRule.onAllNodesWithTag("pdf_ready_modal").fetchSemanticsNodes().isNotEmpty()
        }
        assertEquals(2, attempt)
        composeRule.onNodeWithTag("pdf_ready_modal").assertIsDisplayed()
    }

    // =========================================================================
    // 6. SECURITY HARDENING PoC VERIFICATION (RECEIVER ISOLATION & CACHE CLEANUP)
    // =========================================================================

    @Test
    fun securityHardening_exportCacheConfinementAndLogoutPurgeWorkStrictly() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        FinoraExportFileHelper.clearExportCache(context)

        val file = FinoraExportFileHelper.writeBytesToScopedCache(
            context = context,
            fileName = "../../evil/../../finora_statement",
            ext = "pdf",
            bytes = "%PDF-1.4\n%%EOF".toByteArray()
        )
        val expectedDir = File(context.cacheDir, "exports").canonicalPath + File.separator
        assertTrue(
            "Exported file must remain strictly confined inside cacheDir/exports/",
            file.canonicalPath.startsWith(expectedDir)
        )
        assertTrue(file.exists() && file.length() > 0L)

        // Sign-out purge removes all sensitive cached exports
        val removed = FinoraExportFileHelper.clearExportCache(context)
        assertTrue("clearExportCache must purge temporary exported artifacts", removed >= 1)
        assertFalse("Purged PDF file must no longer exist on disk", file.exists())
    }

    @Test
    fun securityHardening_manifestIsolatesInternalReminderReceiverAndBootReceiverRejectsSpoofedActions() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val pm = context.packageManager

        val internalReceiverInfo = pm.getReceiverInfo(
            android.content.ComponentName(context, FinoraReminderReceiver::class.java),
            0
        )
        assertFalse(
            "Internal FinoraReminderReceiver MUST NOT be exported to third-party apps",
            internalReceiverInfo.exported
        )

        val bootReceiverInfo = pm.getReceiverInfo(
            android.content.ComponentName(context, FinoraBootReminderReceiver::class.java),
            0
        )
        assertTrue("Boot receiver remains exported for system BOOT_COMPLETED", bootReceiverInfo.exported)

        // Spoofed internal reminder intent sent directly to FinoraBootReminderReceiver must be ignored cleanly (no crash/goAsync)
        val spoofed = Intent(FinoraReminderScheduler.ACTION_FIRE_FINANCIAL_REMINDER).apply {
            putExtra(FinoraReminderScheduler.EXTRA_REMINDER_ID, "spoofed_rem_1")
        }
        FinoraBootReminderReceiver().onReceive(context, spoofed)
    }
}
