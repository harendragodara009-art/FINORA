package com.example

import androidx.compose.ui.test.assertIsDisplayed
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
import com.example.core.domain.DashboardBalanceRenderState
import com.example.core.domain.DashboardUserTier
import com.example.core.domain.FinoraAnalyticsEngine
import com.example.core.domain.FinoraDashboardStateEngine
import com.example.core.domain.FinoraDomainEngine
import com.example.core.domain.WorkspaceAccessGuard
import com.example.core.export.ExportDateRangePreset
import com.example.core.export.FinoraPdfReportGenerator
import com.example.core.export.PdfReportConfig
import com.example.core.export.PdfReportType
import com.example.core.export.WorkspaceExportSnapshot
import com.example.core.firebase.AccountDoc
import com.example.core.firebase.AccountKind
import com.example.core.firebase.BudgetDoc
import com.example.core.firebase.KhataEntryDoc
import com.example.core.firebase.SavingsGoalDoc
import com.example.core.firebase.TransactionDoc
import com.example.core.firebase.UserProfileDoc
import com.example.core.firebase.WorkspaceContactDoc
import com.example.core.firebase.WorkspaceDoc
import com.example.core.firebase.WorkspaceRole
import com.example.core.model.FinoraRoutes
import com.example.core.model.WorkspaceType
import com.example.core.preferences.UserUiPreferences
import com.example.core.security.EphemeralTestAesGcmCipher
import com.example.core.security.FinoraPinVault
import com.example.core.security.PinSetupResult
import com.example.core.sync.SyncMutationRecord
import com.example.core.sync.SyncMutationStatus
import com.example.core.validation.FinoraFormValidator
import com.example.core.services.AiChatMessage
import com.example.core.services.AiResponseState
import com.example.ui.screens.AiAssistantScreen
import com.example.ui.screens.FinoraAuthScreen
import com.example.ui.screens.export.PdfFinancialReportsScreen
import com.example.ui.screens.khata.KhataAddCustomerScreen
import com.example.ui.screens.khata.KhataOverviewScreen
import com.example.ui.screens.personal.AddAccountScreen
import com.example.ui.screens.personal.PersonalOverviewScreen
import com.example.ui.screens.security.AppLockGateScreen
import com.example.ui.theme.AurevaTheme
import com.example.ui.viewmodel.CloudUiState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.nio.file.Files

/**
 * Comprehensive verification suite for the FINORA Critical UX, Navigation & Functional Repair Sprint.
 * Covers Categories A through J deterministically under Robolectric (SDK 35).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class RepairSprintVerificationTest {

    @get:Rule
    val composeRule = createComposeRule()

    private fun createTestPinVault(clock: () -> Long = { 1_700_000_000_000L }): Pair<FinoraPinVault, File> {
        val dir = Files.createTempDirectory("finora_repair_pin_").toFile()
        val vault = FinoraPinVault(
            storageDir = dir,
            cipher = EphemeralTestAesGcmCipher(),
            clockMs = clock,
            pbkdf2Iterations = 2_000
        )
        return vault to dir
    }

    // =========================================================================
    // CATEGORY A: ACCOUNT CREATION (P0)
    // =========================================================================

    @Test
    fun categoryA_workspaceAccessGuard_allowsCreateDuringPersonalBootstrapAndBlocksSharedViewer() {
        // Brand-new signed-in user before workspace doc arrives: create actions MUST stay enabled
        assertTrue(
            WorkspaceAccessGuard.canShowCreateActions(
                activeWorkspace = null,
                explicitMembershipRole = null,
                currentUserId = "uid_new_user",
                isDeviceWriteBlocked = false
            )
        )
        // Shared workspace with explicit VIEWER role MUST remain strictly read-only
        val sharedFamily = WorkspaceDoc(id = "ws_fam", name = "Family", type = "FAMILY", ownerId = "other_owner")
        assertFalse(
            WorkspaceAccessGuard.canShowCreateActions(
                activeWorkspace = sharedFamily,
                explicitMembershipRole = WorkspaceRole.VIEWER,
                currentUserId = "uid_viewer",
                isDeviceWriteBlocked = false
            )
        )
        // Device session revoked / write-blocked MUST block writes
        assertFalse(
            WorkspaceAccessGuard.canShowCreateActions(
                activeWorkspace = null,
                explicitMembershipRole = WorkspaceRole.OWNER,
                currentUserId = "uid_owner",
                isDeviceWriteBlocked = true
            )
        )
    }

    @Test
    fun categoryA_addAccountScreen_validatesRequiredFieldsAndSavesRealAccount() {
        var savedName: String? = null
        var savedKind: AccountKind? = null
        var savedBalance: String? = null
        var savedCurrency: String? = null
        var createdCount = 0

        composeRule.setContent {
            AurevaTheme {
                AddAccountScreen(
                    primaryCurrency = "INR",
                    workspaceName = "Personal Finance",
                    onSaveAccount = { name, kind, balance, currency, _, cb ->
                        savedName = name
                        savedKind = kind
                        savedBalance = balance
                        savedCurrency = currency
                        cb(null)
                    },
                    onAccountCreated = { createdCount++ },
                    onBack = {}
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("add_account_screen").assertIsDisplayed()

        // Submit empty -> must show "This field is required" under Account Name and NOT save
        composeRule.onNodeWithTag("add_account_screen")
            .performScrollToNode(hasTestTag("add_account_save_button"))
        composeRule.onNodeWithTag("add_account_save_button").performClick()
        composeRule.waitForIdle()
        assertEquals(0, createdCount)
        composeRule.onNodeWithTag("add_account_screen")
            .performScrollToNode(hasTestTag("add_account_name_input"))
        assertTrue(
            composeRule.onAllNodesWithText(FinoraFormValidator.ERROR_REQUIRED)
                .fetchSemanticsNodes().isNotEmpty()
        )

        // Enter valid account name + balance -> error clears & save succeeds
        composeRule.onNodeWithTag("add_account_name_input").performTextInput("HDFC Savings")
        composeRule.onNodeWithTag("add_account_screen")
            .performScrollToNode(hasTestTag("add_account_balance_input"))
        composeRule.onNodeWithTag("add_account_balance_input").performTextInput("15000")
        composeRule.onNodeWithTag("add_account_screen")
            .performScrollToNode(hasTestTag("add_account_save_button"))
        composeRule.onNodeWithTag("add_account_save_button").performClick()
        composeRule.waitForIdle()

        assertEquals("HDFC Savings", savedName)
        assertEquals(AccountKind.BANK, savedKind)
        assertEquals("15000", savedBalance)
        assertEquals("INR", savedCurrency)
        assertEquals(1, createdCount)
    }

    // =========================================================================
    // CATEGORY B & C: 3-STATE DASHBOARD & STARTUP / BALANCE RENDER STATES (P1, P2)
    // =========================================================================

    @Test
    fun categoryBC_dashboardStateEngine_resolvesAllSevenBalanceStatesAndThreeUserTiers() {
        val now = 1_735_689_600_000L
        val accZero = AccountDoc(id = "a1", workspaceId = "ws", name = "Cash", accountType = "CASH", currency = "INR", balanceMinor = 0L)
        val accPos = AccountDoc(id = "a2", workspaceId = "ws", name = "Bank", accountType = "BANK", currency = "INR", balanceMinor = 50_000_00L)
        val tx1 = TransactionDoc(id = "t1", workspaceId = "ws", kind = "INCOME", title = "Salary", category = "Salary", accountId = "a2", amountMinor = 50_000_00L, currency = "INR", dateEpochMs = now)
        val tx2 = TransactionDoc(id = "t2", workspaceId = "ws", kind = "EXPENSE", title = "Groceries", category = "Groceries", accountId = "a2", amountMinor = 1_500_00L, currency = "INR", dateEpochMs = now)
        val tx3 = TransactionDoc(id = "t3", workspaceId = "ws", kind = "EXPENSE", title = "Fuel", category = "Transport", accountId = "a2", amountMinor = 800_00L, currency = "INR", dateEpochMs = now)

        // 1. Loading (workspacesLoading == true) -> NEVER flashes NoAccountConfigured
        val loading = FinoraDashboardStateEngine.resolve(
            workspacesLoading = true,
            accountsState = CloudUiState.Loading,
            transactionsState = CloudUiState.Loading,
            budgets = emptyList(),
            goals = emptyList(),
            primaryCurrency = "INR"
        )
        assertEquals(DashboardUserTier.LOADING, loading.userTier)
        assertEquals(DashboardBalanceRenderState.Loading, loading.balanceState)
        assertFalse(loading.showCashFlowSection)
        assertFalse(loading.showTopSpendingCategories)

        // 2. LoadFailure
        val err = FinoraDashboardStateEngine.resolve(
            workspacesLoading = false,
            accountsState = CloudUiState.Error("Offline error"),
            transactionsState = CloudUiState.Success(emptyList()),
            budgets = emptyList(),
            goals = emptyList(),
            primaryCurrency = "INR"
        )
        assertTrue(err.balanceState is DashboardBalanceRenderState.LoadFailure)

        // 3. Brand-New (NoAccountConfigured) -> analytics strictly hidden
        val brandNew = FinoraDashboardStateEngine.resolve(
            workspacesLoading = false,
            accountsState = CloudUiState.Success(emptyList()),
            transactionsState = CloudUiState.Success(emptyList()),
            budgets = emptyList(),
            goals = emptyList(),
            primaryCurrency = "INR"
        )
        assertEquals(DashboardUserTier.BRAND_NEW, brandNew.userTier)
        assertEquals(DashboardBalanceRenderState.NoAccountConfigured, brandNew.balanceState)
        assertFalse(brandNew.showCashFlowSection)
        assertFalse(brandNew.showTopSpendingCategories)
        assertFalse(brandNew.showIncomeSources)

        // 4. Partially Set Up + ZeroBalance
        val partialZero = FinoraDashboardStateEngine.resolve(
            workspacesLoading = false,
            accountsState = CloudUiState.Success(listOf(accZero)),
            transactionsState = CloudUiState.Success(emptyList()),
            budgets = emptyList(),
            goals = emptyList(),
            primaryCurrency = "INR"
        )
        assertEquals(DashboardUserTier.PARTIALLY_SET_UP, partialZero.userTier)
        assertTrue(partialZero.balanceState is DashboardBalanceRenderState.ZeroBalance)
        assertFalse(partialZero.showCashFlowSection)

        // 5. Active + NonZeroBalance -> real analytics eligible
        val active = FinoraDashboardStateEngine.resolve(
            workspacesLoading = false,
            accountsState = CloudUiState.Success(listOf(accPos)),
            transactionsState = CloudUiState.Success(listOf(tx1, tx2, tx3)),
            budgets = emptyList(),
            goals = emptyList(),
            primaryCurrency = "INR"
        )
        assertEquals(DashboardUserTier.ACTIVE, active.userTier)
        val nonZero = active.balanceState as DashboardBalanceRenderState.NonZeroBalance
        assertEquals(50_000_00L, nonZero.primaryBalanceMinor)
        assertTrue(active.showCashFlowSection)
        assertTrue(active.showTopSpendingCategories)
        assertTrue(active.showIncomeSources)

        // 6. OfflineDataAvailable
        val offline = FinoraDashboardStateEngine.resolve(
            workspacesLoading = false,
            accountsState = CloudUiState.Success(listOf(accPos)),
            transactionsState = CloudUiState.Success(listOf(tx1, tx2)),
            budgets = emptyList(),
            goals = emptyList(),
            primaryCurrency = "INR",
            isOnline = false
        )
        assertTrue(offline.balanceState is DashboardBalanceRenderState.OfflineDataAvailable)

        // 7. SyncPending
        val pending = FinoraDashboardStateEngine.resolve(
            workspacesLoading = false,
            accountsState = CloudUiState.Success(listOf(accPos)),
            transactionsState = CloudUiState.Success(listOf(tx1, tx2)),
            budgets = emptyList(),
            goals = emptyList(),
            primaryCurrency = "INR",
            syncMutations = listOf(
                SyncMutationRecord("m1", "ws", "workspaces/ws/accounts/a2", "Add Account", now, 0, SyncMutationStatus.PENDING)
            )
        )
        assertTrue(pending.balanceState is DashboardBalanceRenderState.SyncPending)
    }

    @Test
    fun categoryBC_personalOverviewScreen_showsSkeletonWhileLoadingAndGuidedAddAccountWhenBrandNew() {
        var addAccountOpened = false
        composeRule.setContent {
            AurevaTheme {
                PersonalOverviewScreen(
                    workspace = null,
                    role = null,
                    canWrite = true,
                    accountsState = CloudUiState.Loading,
                    transactionsState = CloudUiState.Loading,
                    khataEntriesState = CloudUiState.Loading,
                    cashflow = FinoraDomainEngine.computeRealCashflow(emptyList()),
                    primaryCurrency = "INR",
                    onNavigate = {},
                    workspacesLoading = true,
                    onOpenAddAccount = { addAccountOpened = true }
                )
            }
        }
        composeRule.waitForIdle()
        // Loading skeleton shown; brand-new empty setup card MUST NOT flash during loading
        composeRule.onNodeWithTag("overview_loading_skeleton_hero").assertIsDisplayed()
        assertEquals(0, composeRule.onAllNodesWithTag("overview_add_first_account_cta").fetchSemanticsNodes().size)
        assertFalse(addAccountOpened)
    }

    @Test
    fun categoryB_personalOverviewScreen_brandNewUserSeesCleanGuidedAddAccountAndNoEmptyCharts() {
        var openedAddAccount = false
        composeRule.setContent {
            AurevaTheme {
                PersonalOverviewScreen(
                    workspace = WorkspaceDoc(id = "ws_1", name = "Personal Finance", type = "PERSONAL", currency = "INR"),
                    role = WorkspaceRole.OWNER,
                    canWrite = true,
                    accountsState = CloudUiState.Success(emptyList()),
                    transactionsState = CloudUiState.Success(emptyList()),
                    khataEntriesState = CloudUiState.Success(emptyList()),
                    cashflow = FinoraDomainEngine.computeRealCashflow(emptyList()),
                    primaryCurrency = "INR",
                    onNavigate = {},
                    workspacesLoading = false,
                    userDisplayName = "Harendra",
                    onOpenAddAccount = { openedAddAccount = true }
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("personal_overview_screen")
            .performScrollToNode(hasTestTag("overview_brand_new_setup_card"))
        composeRule.onNodeWithTag("overview_brand_new_setup_card").assertIsDisplayed()
        composeRule.onNodeWithTag("personal_overview_screen")
            .performScrollToNode(hasTestTag("overview_add_first_account_cta"))
        composeRule.onNodeWithTag("overview_add_first_account_cta").performClick()
        assertTrue("Brand-new Add Account CTA must route to AddAccountScreen", openedAddAccount)
        // Empty analytics charts MUST be hidden for brand-new users
        assertEquals(0, composeRule.onAllNodesWithText("Top Spending Categories").fetchSemanticsNodes().size)
        assertEquals(0, composeRule.onAllNodesWithText("Financial Insights").fetchSemanticsNodes().size)
    }

    // =========================================================================
    // CATEGORY D: SPLIT AUTHENTICATION FLOW (P3)
    // =========================================================================

    @Test
    fun categoryD_finoraAuthScreen_separatesExistingSignInAndDedicatedCreateAccountView() {
        composeRule.setContent {
            AurevaTheme {
                FinoraAuthScreen(
                    onReplayWelcome = {},
                    onAuthSuccess = {}
                )
            }
        }
        composeRule.waitForIdle()

        // Default landing: clearly separated Existing User Sign In + New to FINORA Create Account section
        composeRule.onNodeWithTag("auth_existing_user_section").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("auth_new_user_section").performScrollTo().assertIsDisplayed()

        // Navigate to dedicated Create New Account screen
        composeRule.onNodeWithTag("auth_open_create_account_button").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("auth_create_account_view").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("auth_full_name_input").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("auth_email_input").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("auth_password_input").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("auth_confirm_password_input").performScrollTo().assertIsDisplayed()

        // Submit empty registration -> shows per-field "This field is required"
        composeRule.onNodeWithTag("auth_email_submit_button").performScrollTo().performClick()
        composeRule.waitForIdle()
        assertTrue(
            composeRule.onAllNodesWithText(FinoraFormValidator.ERROR_REQUIRED)
                .fetchSemanticsNodes().isNotEmpty()
        )

        // Switch back to Existing User Sign In
        composeRule.onNodeWithTag("auth_back_to_sign_in_button").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("auth_existing_user_section").performScrollTo().assertIsDisplayed()
    }

    // =========================================================================
    // CATEGORY E: AI CHAT COMPOSER & RELOCATED FINANCIAL INSIGHTS (P4)
    // =========================================================================

    @Test
    fun categoryE_aiAssistantScreen_supportsMultilineComposerAndRelocatedRealInsightsTab() {
        var sentPrompt: String? = null
        val insights = listOf(
            FinoraAnalyticsEngine.FinancialInsightItem(
                id = "ins_1",
                title = "Top Spending Category",
                message = "Groceries accounts for 60% of your recorded spending this month.",
                tone = FinoraAnalyticsEngine.InsightTone.NEUTRAL
            )
        )

        composeRule.setContent {
            AurevaTheme {
                AiAssistantScreen(
                    activeWorkspaceName = "Personal Finance",
                    activeWorkspace = WorkspaceType.PERSONAL,
                    messages = listOf(
                        AiChatMessage(id = "m1", isUser = true, text = "How is my cash flow?"),
                        AiChatMessage(id = "m2", isUser = false, text = "Your net cash flow is positive this month.")
                    ),
                    aiState = AiResponseState.Idle,
                    isLiveBackendConnected = true,
                    onAskPrompt = { sentPrompt = it },
                    onClearChat = {},
                    realInsights = insights,
                    hasFinancialData = true
                )
            }
        }
        composeRule.waitForIdle()

        // Chat tab + composer visible and sends multiline text
        composeRule.onNodeWithTag("ai_tab_chat").assertIsDisplayed()
        composeRule.onNodeWithTag("ai_tab_insights").assertIsDisplayed()
        composeRule.onNodeWithTag("ai_composer_bar").assertIsDisplayed()
        composeRule.onNodeWithTag("ai_prompt_input").performTextInput("Line 1\nLine 2 question")
        composeRule.onNodeWithTag("ai_send_button").performClick()
        composeRule.waitForIdle()
        assertEquals("Line 1\nLine 2 question", sentPrompt)

        // Switch to Financial Insights tab -> renders real insights relocated from Dashboard
        composeRule.onNodeWithTag("ai_tab_insights").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("ai_insights_panel").assertIsDisplayed()
        composeRule.onNodeWithText("Top Spending Category").assertIsDisplayed()
    }

    // =========================================================================
    // CATEGORY F: KHATA ADD CUSTOMER VISIBILITY & VALIDATION (P5)
    // =========================================================================

    @Test
    fun categoryF_khataOverviewAndAddCustomer_restoresProminentAddCustomerActions() {
        val navigated = mutableListOf<String>()
        composeRule.setContent {
            AurevaTheme {
                KhataOverviewScreen(
                    workspace = WorkspaceDoc(id = "ws_1", name = "Shop Khata", type = "PERSONAL", currency = "INR"),
                    contacts = emptyList(),
                    entries = emptyList(),
                    canWrite = true,
                    onNavigate = { navigated += it }
                )
            }
        }
        composeRule.waitForIdle()
        // Header Add Customer, Empty-state Add Customer, and FAB MUST all be visible & wired
        composeRule.onNodeWithTag("khata_header_add_customer_button").assertIsDisplayed().performClick()
        composeRule.onNodeWithTag("khata_add_customer_fab").assertIsDisplayed()
        composeRule.onNodeWithTag("khata_overview_screen")
            .performScrollToNode(hasTestTag("khata_empty_add_customer_button"))
        composeRule.onNodeWithTag("khata_empty_add_customer_button").assertIsDisplayed()
        assertTrue(navigated.contains(FinoraRoutes.KHATA_ADD_CUSTOMER))
    }

    @Test
    fun categoryF_khataAddCustomerScreen_validatesRequiredNameAndPhoneAndSaves() {
        var savedName: String? = null
        var savedPhone: String? = null
        var navigatedCustomerId: String? = null
        composeRule.setContent {
            AurevaTheme {
                KhataAddCustomerScreen(
                    workspace = WorkspaceDoc(id = "ws_1", name = "Shop Khata", type = "PERSONAL", currency = "INR"),
                    contacts = emptyList(),
                    onSaveCustomer = { name, phone, _, _, _, cb ->
                        savedName = name
                        savedPhone = phone
                        cb("c_1", null)
                    },
                    onOpenExistingLedger = {},
                    onCustomerSavedNavigateToLedger = { navigatedCustomerId = it },
                    onBack = {}
                )
            }
        }
        composeRule.waitForIdle()

        // Empty submit shows "This field is required"
        composeRule.onNodeWithTag("khata_add_customer_screen")
            .performScrollToNode(hasTestTag("add_customer_save_button"))
        composeRule.onNodeWithTag("add_customer_save_button").performClick()
        composeRule.waitForIdle()
        assertNull(savedName)
        composeRule.onNodeWithTag("khata_add_customer_screen")
            .performScrollToNode(hasTestTag("add_customer_name_input"))
        assertTrue(
            composeRule.onAllNodesWithText(FinoraFormValidator.ERROR_REQUIRED)
                .fetchSemanticsNodes().isNotEmpty()
        )

        // Valid input saves customer and opens their ledger
        composeRule.onNodeWithTag("add_customer_name_input").performTextInput("Ramesh Trader")
        composeRule.onNodeWithTag("khata_add_customer_screen")
            .performScrollToNode(hasTestTag("add_customer_phone_input"))
        composeRule.onNodeWithTag("add_customer_phone_input").performTextInput("+91 98765 43210")
        composeRule.onNodeWithTag("khata_add_customer_screen")
            .performScrollToNode(hasTestTag("add_customer_save_button"))
        composeRule.onNodeWithTag("add_customer_save_button").performClick()
        composeRule.waitForIdle()
        assertEquals("Ramesh Trader", savedName)
        assertNotNull(savedPhone)
        assertEquals("c_1", navigatedCustomerId)
    }

    // =========================================================================
    // CATEGORY G: PDF & FINANCIAL GROWTH REPORT GENERATION + PREVIEW (P6)
    // =========================================================================

    @Test
    fun categoryG_pdfGenerator_generatesGrowthComparisonOnlyWhenMultipleMonthsOfRealDataExist() {
        val jan2026 = 1_768_435_200_000L // Jan 15, 2026 UTC
        val feb2026 = 1_771_113_600_000L // Feb 15, 2026 UTC

        val singleMonthSnap = WorkspaceExportSnapshot(
            workspace = WorkspaceDoc(id = "ws_1", name = "Harendra Primary", type = "PERSONAL", currency = "INR"),
            exportedByUid = "u1",
            exportedAtEpochMs = feb2026,
            activeWorkspaceRole = "OWNER",
            userProfile = UserProfileDoc(uid = "u1", displayName = "Harendra", preferredCurrency = "INR"),
            preferences = UserUiPreferences(primaryCurrency = "INR"),
            accounts = listOf(AccountDoc(id = "a1", workspaceId = "ws_1", name = "HDFC", accountType = "BANK", currency = "INR", balanceMinor = 25_000_00L)),
            transactions = listOf(
                TransactionDoc(id = "t1", workspaceId = "ws_1", kind = "INCOME", title = "राहुल भुगतान / Arabic دفع", category = "Salary", accountId = "a1", amountMinor = 40_000_00L, currency = "INR", dateEpochMs = feb2026)
            )
        )

        val singleMonthReport = FinoraPdfReportGenerator.generate(
            rawSnapshot = singleMonthSnap,
            config = PdfReportConfig(PdfReportType.PERSONAL, ExportDateRangePreset.ALL_TIME, currency = "INR"),
            nowEpochMs = feb2026
        )
        assertTrue(singleMonthReport.pdfBytes.size > 100)
        assertTrue(String(singleMonthReport.pdfBytes.take(5).toByteArray()).startsWith("%PDF-"))
        assertFalse("Single-month data must NOT fabricate period-over-period growth", singleMonthReport.hasGrowthComparison)
        assertTrue(singleMonthReport.totalRecordsIncluded >= 1)

        // Add a second distinct month -> real Period-over-Period Growth comparison MUST be included
        val multiMonthSnap = singleMonthSnap.copy(
            transactions = singleMonthSnap.transactions + TransactionDoc(
                id = "t2",
                workspaceId = "ws_1",
                kind = "EXPENSE",
                title = "Monthly Rent",
                category = "Housing",
                accountId = "a1",
                amountMinor = 12_000_00L,
                currency = "INR",
                dateEpochMs = jan2026
            )
        )
        val multiMonthReport = FinoraPdfReportGenerator.generate(
            rawSnapshot = multiMonthSnap,
            config = PdfReportConfig(PdfReportType.PERSONAL, ExportDateRangePreset.ALL_TIME, currency = "INR"),
            nowEpochMs = feb2026
        )
        assertTrue(multiMonthReport.pdfBytes.size > 100)
        assertTrue("2+ months of real data must enable Period-over-Period Growth section", multiMonthReport.hasGrowthComparison)

        // Empty dataset -> valid PDF with 0 records and zero crash
        val emptyReport = FinoraPdfReportGenerator.generate(
            rawSnapshot = singleMonthSnap.copy(accounts = emptyList(), transactions = emptyList()),
            config = PdfReportConfig(PdfReportType.PERSONAL, ExportDateRangePreset.ALL_TIME, currency = "INR"),
            nowEpochMs = feb2026
        )
        assertTrue(emptyReport.pdfBytes.size > 100)
        assertEquals(0, emptyReport.totalRecordsIncluded)
        assertFalse(emptyReport.hasGrowthComparison)
    }

    // =========================================================================
    // CATEGORY H: FINGERPRINT-FIRST APP LOCK & PIN FALLBACK (P7)
    // =========================================================================

    @Test
    fun categoryH_appLockGateScreen_defaultsToFingerprintFirstAndSwitchesToPinViaUseAnotherMethod() {
        val (vault, _) = createTestPinVault()
        assertEquals(PinSetupResult.Success, vault.setPin("u1", "4826", "4826"))
        var unlocked = false
        var biometricTriggered = 0

        composeRule.setContent {
            AurevaTheme {
                AppLockGateScreen(
                    uid = "u1",
                    userEmail = "harendra@example.com",
                    biometricEnabled = true,
                    pinConfigured = true,
                    pinVault = vault,
                    onUnlocked = { unlocked = true },
                    onForgotPinRecoverViaReauth = {},
                    onLaunchBiometricOverride = { _, onCancelled, _ ->
                        biometricTriggered++
                        onCancelled()
                    }
                )
            }
        }
        composeRule.waitForIdle()

        // Sprint 3: Native biometric prompt auto-invokes immediately once on launch (no extra tap required!)
        assertEquals("BiometricPrompt must auto-invoke once immediately on launch", 1, biometricTriggered)
        assertFalse("Cancelled biometric prompt must keep app locked", unlocked)

        // Fingerprint hero, retry button & 'Use another method' visible; PIN keypad hidden initially
        composeRule.onNodeWithTag("app_lock_fingerprint_hero").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("app_lock_biometric_button").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("app_lock_use_another_method_button").performScrollTo().assertIsDisplayed()
        assertEquals(0, composeRule.onAllNodesWithTag("app_lock_pin_dots").fetchSemanticsNodes().size)

        // Tap retry Fingerprint -> invokes biometric handler a second time cleanly without auto-looping
        composeRule.onNodeWithTag("app_lock_biometric_button").performScrollTo().performClick()
        composeRule.waitForIdle()
        assertEquals(2, biometricTriggered)
        assertFalse(unlocked)

        // Tap "Use another method" -> reveals PIN keypad + "Use Fingerprint instead" switch
        composeRule.onNodeWithTag("app_lock_use_another_method_button").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("app_lock_pin_dots").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("app_lock_use_biometrics_instead_button").performScrollTo().assertIsDisplayed()

        // Unlock cleanly with valid PIN
        listOf("4", "8", "2", "6").forEach { d ->
            composeRule.onNodeWithTag("pin_key_$d").performScrollTo().performClick()
        }
        composeRule.onNodeWithTag("app_lock_verify_pin_button").performScrollTo().performClick()
        composeRule.waitUntil(5_000L) { unlocked }
        assertTrue("PIN fallback must unlock FINORA", unlocked)
    }

    // =========================================================================
    // CATEGORY I: MANDATORY PER-FIELD RED VALIDATION ENGINE (P8)
    // =========================================================================

    @Test
    fun categoryI_formValidator_enforcesExactRequiredMessageAcrossAllForms() {
        val accErr = FinoraFormValidator.validateAccountForm(name = "", openingBalanceInput = "abc", currency = "")
        assertFalse(accErr.isValid)
        assertEquals(FinoraFormValidator.ERROR_REQUIRED, accErr.nameError)
        assertEquals(FinoraFormValidator.ERROR_REQUIRED, accErr.currencyError)
        assertNotNull(accErr.openingBalanceError)
        assertEquals("name", accErr.firstInvalidFieldKey)

        // Missing 3rd field in registration keeps valid fields error-free and flags only missing field
        val regPartial = FinoraFormValidator.validateRegistrationForm(
            fullName = "Harendra Kumar",
            email = "harendra@example.com",
            password = "",
            confirmPassword = ""
        )
        assertFalse(regPartial.isValid)
        assertNull(regPartial.fullNameError)
        assertNull(regPartial.emailError)
        assertEquals(FinoraFormValidator.ERROR_REQUIRED, regPartial.passwordError)
        assertEquals(FinoraFormValidator.ERROR_REQUIRED, regPartial.confirmPasswordError)

        val txErr = FinoraFormValidator.validateTransactionForm(
            title = "",
            amountInput = "",
            currency = "INR",
            hasFromAccount = false,
            isTransfer = true,
            hasDistinctToAccount = false,
            applyTax = false
        )
        assertEquals(FinoraFormValidator.ERROR_REQUIRED, txErr.titleError)
        assertEquals(FinoraFormValidator.ERROR_REQUIRED, txErr.amountError)
        assertNotNull(txErr.accountError)
        assertNotNull(txErr.toAccountError)

        val budgetErr = FinoraFormValidator.validateBudgetForm(category = "", limitInput = "", currency = "INR")
        assertEquals(FinoraFormValidator.ERROR_REQUIRED, budgetErr.categoryError)
        assertEquals(FinoraFormValidator.ERROR_REQUIRED, budgetErr.limitError)

        val goalErr = FinoraFormValidator.validateSavingsGoalForm(name = "", targetInput = "", currency = "INR")
        assertEquals(FinoraFormValidator.ERROR_REQUIRED, goalErr.nameError)
        assertEquals(FinoraFormValidator.ERROR_REQUIRED, goalErr.targetError)

        val khataErr = FinoraFormValidator.validateKhataCustomer(fullName = "", mobileNumber = "")
        assertEquals(FinoraFormValidator.ERROR_REQUIRED, khataErr.nameError)
        assertEquals(FinoraFormValidator.ERROR_REQUIRED, khataErr.phoneError)
    }

    // =========================================================================
    // CATEGORY J: 24-HOUR ADMOB GRACE PERIOD & CLOCK-ROLLBACK HARDENING (P9)
    // =========================================================================

    @Test
    fun categoryJ_adMob24HourGrace_enforcesExactBoundariesAndResistsBackwardClockTampering() {
        val t0 = 1_735_689_600_000L
        val hour = 3_600_000L
        val day24h = 24L * hour

        // Within 24h -> ad-free active
        assertTrue(FinoraAdConfig.isAdFreeWindowActive(t0, t0 + 1L, t0))
        assertTrue(FinoraAdConfig.isAdFreeWindowActive(t0, t0 + 23L * hour + 59 * 60_000L, t0))

        // Exactly 24h and beyond -> ad-free expired (ads allowed when consented)
        assertFalse(FinoraAdConfig.isAdFreeWindowActive(t0, t0 + day24h, t0))
        assertFalse(FinoraAdConfig.isAdFreeWindowActive(t0, t0 + day24h + 1L, t0))

        // Clock rollback attack: user passed 25h (high-water mark recorded), then rolled device clock back to +2h
        val observedAfter25h = t0 + 25L * hour
        val rolledBackClock = t0 + 2L * hour
        assertFalse(
            "Rolling device clock backward MUST NOT re-enable the 24-hour ad-free grace period",
            FinoraAdConfig.isAdFreeWindowActive(
                firstLaunchEpochMs = t0,
                nowEpochMs = rolledBackClock,
                lastObservedEpochMs = observedAfter25h
            )
        )

        // Existing user anchored from older cloud profile createdAt (30 days ago) -> grace expired immediately
        assertFalse(
            FinoraAdConfig.isAdFreeWindowActive(
                firstLaunchEpochMs = t0 - 30L * day24h,
                nowEpochMs = t0,
                lastObservedEpochMs = t0
            )
        )

        // Sensitive financial & auth routes strictly disallowed for ads
        assertFalse(FinoraAdConfig.isApprovedBannerRoute(FinoraRoutes.PERSONAL_ADD_ACCOUNT))
        assertFalse(FinoraAdConfig.isApprovedBannerRoute(FinoraRoutes.PERSONAL_ADD_EXPENSE))
        assertFalse(FinoraAdConfig.isApprovedBannerRoute(FinoraRoutes.SETTINGS_APP_LOCK))
        assertTrue(FinoraAdConfig.isApprovedBannerRoute(FinoraRoutes.PERSONAL_OVERVIEW))
    }
}
