package com.example

import android.content.pm.PackageManager
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import com.example.core.ads.FinoraAdConfig
import com.example.core.ads.FinoraAdConsentUiState
import com.example.core.ads.FinoraAdManager
import com.example.core.ads.FinoraAdRequestFactory
import com.example.core.domain.FinoraDomainEngine
import com.example.core.firebase.AccountDoc
import com.example.core.firebase.ContactImportSource
import com.example.core.firebase.ContactRelationship
import com.example.core.firebase.KhataDirection
import com.example.core.firebase.KhataEntryDoc
import com.example.core.firebase.SavingsGoalDoc
import com.example.core.firebase.TransactionDoc
import com.example.core.firebase.TransactionKind
import com.example.core.firebase.WorkspaceContactDoc
import com.example.core.firebase.WorkspaceDoc
import com.example.core.firebase.WorkspaceRole
import com.example.core.localization.AppLanguage
import com.example.core.model.FinoraRoutes
import com.example.core.model.WorkspaceType
import com.example.core.preferences.ThemeMode
import com.example.ui.components.FinoraOverviewAdBanner
import com.example.ui.screens.khata.KhataAddCustomerScreen
import com.example.ui.screens.khata.KhataAddEntryScreen
import com.example.ui.screens.khata.KhataOverviewScreen
import com.example.ui.screens.khata.KhataPersonLedgerScreen
import com.example.ui.screens.onboarding.FINORA_SPLASH_LOGO_DURATION_MS
import com.example.ui.screens.onboarding.FinoraSplashScreen
import com.example.ui.screens.personal.AddTransactionScreen
import com.example.ui.screens.personal.PersonalOverviewScreen
import com.example.ui.screens.personal.SavingsGoalsScreen
import com.example.ui.theme.AurevaTheme
import com.example.ui.viewmodel.CloudUiState
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * Phase 21 Automated Regression Suite (Robolectric JVM @Config(sdk = [35])):
 * Covers:
 * 1. Khata Customer-First Workflow (Add Customer page, validation, duplicate guard, ledger opening, 5-part entry flow)
 * 2. Overview All Savings Goals Display & Lifecycle (0, 1, 2, 3, 10 goals + View All + Edit/Delete + Completed)
 * 3. Deterministic Cold Startup, Splash Animation Duration, Repeated Launches & Hidden-Balance Safety
 * 4. AdMob Manifest App ID, Test vs Release Unit ID, UMP Consent & NPA Privacy Request, Banner Collapse
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class Phase21KhataGoalsStartupAdMobTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val testWorkspace = WorkspaceDoc(
        id = "ws_p21",
        name = "Main Khata",
        type = WorkspaceType.PERSONAL.name,
        currency = "INR"
    )

    @Before
    fun setUp() {
        FinoraLaunchSessionState.resetForTesting()
        FinoraAdManager.resetForTesting()
    }

    @After
    fun tearDown() {
        FinoraLaunchSessionState.resetForTesting()
        FinoraAdManager.resetForTesting()
    }

    // =========================================================================
    // 1. KHATA — CUSTOMER-FIRST WORKFLOW
    // =========================================================================

    @Test
    fun `add customer screen validates name and mobile number before saving`() {
        var saveInvoked = false
        composeRule.setContent {
            AurevaTheme(themeMode = ThemeMode.LIGHT, language = AppLanguage.ENGLISH, reducedMotion = true) {
                KhataAddCustomerScreen(
                    workspace = testWorkspace,
                    contacts = emptyList(),
                    onSaveCustomer = { _, _, _, _, _, cb ->
                        saveInvoked = true
                        cb("ct_unexpected", null)
                    },
                    onOpenExistingLedger = {},
                    onCustomerSavedNavigateToLedger = {},
                    onBack = {}
                )
            }
        }
        composeRule.waitForIdle()

        // Blank submit fails validation without hitting repository
        composeRule.onNodeWithTag("khata_add_customer_screen").performScrollToNode(hasTestTag("add_customer_save_button"))
        composeRule.onNodeWithTag("add_customer_save_button").performClick()
        composeRule.waitForIdle()
        assertFalse(saveInvoked)
        composeRule.onNodeWithTag("khata_add_customer_screen").performScrollToNode(hasTestTag("add_customer_name_input"))
        assertTrue(
            composeRule.onAllNodesWithText("This field is required").fetchSemanticsNodes().size >= 2
        )

        // Short phone number fails validation
        composeRule.onNodeWithTag("khata_add_customer_screen").performScrollToNode(hasTestTag("add_customer_name_input"))
        composeRule.onNodeWithTag("add_customer_name_input").performTextInput("Ramesh Sharma")
        composeRule.onNodeWithTag("add_customer_phone_input").performTextInput("12345")
        composeRule.onNodeWithTag("khata_add_customer_screen").performScrollToNode(hasTestTag("add_customer_save_button"))
        composeRule.onNodeWithTag("add_customer_save_button").performClick()
        composeRule.waitForIdle()
        assertFalse(saveInvoked)
        composeRule.onNodeWithTag("khata_add_customer_screen").performScrollToNode(hasTextCompat("Enter a valid mobile number (7–15 digits)"))
        composeRule.onNodeWithText("Enter a valid mobile number (7–15 digits)").assertIsDisplayed()
    }

    @Test
    fun `add customer saves independent party without transaction and navigates straight to ledger`() {
        var savedName = ""
        var savedPhone = ""
        var savedRel: ContactRelationship? = null
        var openedLedgerId: String? = null

        composeRule.setContent {
            AurevaTheme(themeMode = ThemeMode.LIGHT, language = AppLanguage.ENGLISH, reducedMotion = true) {
                KhataAddCustomerScreen(
                    workspace = testWorkspace,
                    contacts = emptyList(),
                    onSaveCustomer = { name, phone, _, _, rel, cb ->
                        savedName = name
                        savedPhone = phone
                        savedRel = rel
                        cb("ct_ramesh_001", null)
                    },
                    onOpenExistingLedger = {},
                    onCustomerSavedNavigateToLedger = { openedLedgerId = it },
                    onBack = {}
                )
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("add_customer_name_input").performTextInput("Ramesh Sharma")
        composeRule.onNodeWithTag("add_customer_phone_input").performTextInput("9876543210")
        composeRule.onNodeWithTag("khata_add_customer_screen").performScrollToNode(hasTestTag("add_customer_save_button"))
        composeRule.onNodeWithTag("add_customer_save_button").performClick()
        composeRule.waitForIdle()

        assertEquals("Ramesh Sharma", savedName)
        assertEquals("9876543210", savedPhone)
        assertEquals(ContactRelationship.CUSTOMER, savedRel)
        assertEquals("ct_ramesh_001", openedLedgerId)
    }

    @Test
    fun `add customer detects normalized duplicate mobile and offers opening existing ledger`() {
        val existing = WorkspaceContactDoc(
            id = "ct_existing_1",
            workspaceId = "ws_p21",
            fullName = "Anita Traders",
            phoneNumber = "+919876543210",
            relationshipType = ContactRelationship.CUSTOMER.wireValue
        )
        var reopenedId: String? = null

        composeRule.setContent {
            AurevaTheme(themeMode = ThemeMode.LIGHT, language = AppLanguage.ENGLISH, reducedMotion = true) {
                KhataAddCustomerScreen(
                    workspace = testWorkspace,
                    contacts = listOf(existing),
                    onSaveCustomer = { _, _, _, _, _, cb -> cb("should_not_create", null) },
                    onOpenExistingLedger = { reopenedId = it },
                    onCustomerSavedNavigateToLedger = {},
                    onBack = {}
                )
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("add_customer_name_input").performTextInput("Anita Copy")
        composeRule.onNodeWithTag("add_customer_phone_input").performTextInput("98765-43210")
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("khata_add_customer_screen").performScrollToNode(hasTestTag("add_customer_duplicate_banner"))
        composeRule.onNodeWithTag("add_customer_duplicate_banner").assertIsDisplayed()
        composeRule.onNodeWithTag("khata_add_customer_screen").performScrollToNode(hasTestTag("add_customer_open_duplicate_ledger"))
        composeRule.onNodeWithTag("add_customer_open_duplicate_ledger").performClick()
        composeRule.waitForIdle()

        assertEquals("ct_existing_1", reopenedId)
    }

    @Test
    fun `khata overview keeps all saved customers visible without replacement and places FAB & secondary stats cleanly`() {
        val customers = listOf(
            WorkspaceContactDoc(id = "c1", workspaceId = "ws_p21", fullName = "Customer Alpha", phoneNumber = "+919111111111", relationshipType = "CUSTOMER"),
            WorkspaceContactDoc(id = "c2", workspaceId = "ws_p21", fullName = "Supplier Beta", phoneNumber = "+919222222222", relationshipType = "SUPPLIER"),
            WorkspaceContactDoc(id = "c3", workspaceId = "ws_p21", fullName = "Customer Gamma", phoneNumber = "+919333333333", relationshipType = "CUSTOMER")
        )
        val entries = listOf(
            KhataEntryDoc(id = "e1", workspaceId = "ws_p21", contactId = "c1", direction = "GIVEN", amountMinor = 150_000L, currency = "INR"),
            KhataEntryDoc(id = "e2", workspaceId = "ws_p21", contactId = "c2", direction = "RECEIVED", amountMinor = 40_000L, currency = "INR")
        )
        var navigatedRoute: String? = null

        composeRule.setContent {
            AurevaTheme(themeMode = ThemeMode.DARK, language = AppLanguage.ENGLISH, reducedMotion = true) {
                KhataOverviewScreen(
                    workspace = testWorkspace,
                    contacts = customers,
                    entries = entries,
                    canWrite = true,
                    onNavigate = { navigatedRoute = it }
                )
            }
        }
        composeRule.waitForIdle()

        // Net Khata Position shown first: +1500 - 400 = +₹1,100.00
        composeRule.onNodeWithText("+₹1,100.00").assertIsDisplayed()

        // All 3 customers remain independently rendered
        composeRule.onNodeWithTag("khata_overview_screen").performScrollToNode(hasTestTag("khata_party_row_c1"))
        composeRule.onNodeWithText("Customer Alpha").assertIsDisplayed()
        composeRule.onNodeWithTag("khata_overview_screen").performScrollToNode(hasTestTag("khata_party_row_c2"))
        composeRule.onNodeWithText("Supplier Beta").assertIsDisplayed()
        composeRule.onNodeWithTag("khata_overview_screen").performScrollToNode(hasTestTag("khata_party_row_c3"))
        composeRule.onNodeWithText("Customer Gamma").assertIsDisplayed()

        // Statistics in secondary section below customers list
        composeRule.onNodeWithTag("khata_overview_screen").performScrollToNode(hasTestTag("khata_secondary_insights_section"))
        composeRule.onNodeWithTag("khata_secondary_insights_section").assertIsDisplayed()

        // Floating Add Customer FAB routes directly to KHATA_ADD_CUSTOMER
        composeRule.onNodeWithTag("khata_add_customer_fab").performClick()
        assertEquals(FinoraRoutes.KHATA_ADD_CUSTOMER, navigatedRoute)

        // Tap existing customer row routes straight to that customer's ledger
        composeRule.onNodeWithTag("khata_overview_screen").performScrollToNode(hasTestTag("khata_party_row_c3"))
        composeRule.onNodeWithTag("khata_party_row_c3").performClick()
        assertEquals(FinoraRoutes.khataPersonLedger("c3"), navigatedRoute)
    }

    @Test
    fun `customer ledger shows name mobile balance and add entry CTA`() {
        val customer = WorkspaceContactDoc(
            id = "c_meera",
            workspaceId = "ws_p21",
            fullName = "MeeraKirana",
            phoneNumber = "+919800001234",
            relationshipType = ContactRelationship.CUSTOMER.wireValue,
            notes = "Shop No 4"
        )
        val initialEntries = listOf(
            KhataEntryDoc(id = "k1", workspaceId = "ws_p21", contactId = "c_meera", direction = "GIVEN", amountMinor = 100_000L, currency = "INR", note = "Opening stock"),
            KhataEntryDoc(id = "k2", workspaceId = "ws_p21", contactId = "c_meera", direction = "RECEIVED", amountMinor = 35_000L, currency = "INR", note = "Part cash")
        )
        var addEntryTapped = false

        composeRule.setContent {
            AurevaTheme(themeMode = ThemeMode.LIGHT, language = AppLanguage.ENGLISH, reducedMotion = true) {
                KhataPersonLedgerScreen(
                    contact = customer,
                    entries = initialEntries,
                    currency = "INR",
                    canWrite = true,
                    onAddEntry = { addEntryTapped = true },
                    onMarkSettled = { _, _ -> },
                    onDeleteEntry = {},
                    onBack = {},
                    hideBalance = false
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("MeeraKirana").assertIsDisplayed()
        composeRule.onNodeWithText("+₹650.00").assertIsDisplayed()
        composeRule.onNodeWithTag("khata_person_ledger_screen").performScrollToNode(hasTestTag("khata_ledger_primary_add_entry_button"))
        composeRule.onNodeWithTag("khata_ledger_primary_add_entry_button").performClick()
        assertTrue(addEntryTapped)
    }

    @Test
    fun `5-part transaction entry for existing customer preserves khata balance semantics`() {
        val customer = WorkspaceContactDoc(
            id = "c_meera",
            workspaceId = "ws_p21",
            fullName = "MeeraKirana",
            phoneNumber = "+919800001234",
            relationshipType = ContactRelationship.CUSTOMER.wireValue,
            notes = "Shop No 4"
        )
        var savedContactId = ""
        var savedDirection: KhataDirection? = null
        var savedAmount = ""
        var savedNote: String? = null
        var savedDateMs = 0L

        composeRule.setContent {
            AurevaTheme(themeMode = ThemeMode.LIGHT, language = AppLanguage.ENGLISH, reducedMotion = true) {
                KhataAddEntryScreen(
                    contacts = listOf(customer),
                    preselectedContactId = customer.id,
                    onSaveEntry = { cid, dir, amt, note, dateMs, cb ->
                        savedContactId = cid
                        savedDirection = dir
                        savedAmount = amt
                        savedNote = note
                        savedDateMs = dateMs
                        cb(null)
                    },
                    onAddPersonFirst = {},
                    onBack = {}
                )
            }
        }
        composeRule.waitForIdle()

        // Selected Customer card displays Name and Phone
        composeRule.onNodeWithTag("khata_entry_selected_customer_card").assertIsDisplayed()
        composeRule.onNodeWithText("MeeraKirana").assertIsDisplayed()

        // Select "They Gave Me Money" (RECEIVED), amount 200, Yesterday date preset, note "UPI"
        composeRule.onNodeWithTag("khata_add_entry_screen").performScrollToNode(hasTestTag("khata_entry_dir_received"))
        composeRule.onNodeWithTag("khata_entry_dir_received").performClick()
        composeRule.onNodeWithTag("khata_add_entry_screen").performScrollToNode(hasTestTag("khata_entry_amount_input"))
        composeRule.onNodeWithTag("khata_entry_amount_input").performTextInput("200")
        composeRule.onNodeWithTag("khata_add_entry_screen").performScrollToNode(hasTextCompat("Yesterday"))
        composeRule.onNodeWithText("Yesterday").performClick()
        composeRule.onNodeWithTag("khata_add_entry_screen").performScrollToNode(hasTestTag("khata_entry_note_input"))
        composeRule.onNodeWithTag("khata_entry_note_input").performTextInput("UPI")
        composeRule.onNodeWithTag("khata_add_entry_screen").performScrollToNode(hasTestTag("khata_save_entry_button"))
        composeRule.onNodeWithTag("khata_save_entry_button").performClick()
        composeRule.waitForIdle()

        assertEquals("c_meera", savedContactId)
        assertEquals(KhataDirection.RECEIVED, savedDirection)
        assertEquals("200", savedAmount)
        assertEquals("UPI", savedNote)
        assertTrue(savedDateMs > 0L)

        // Verify Khata balance math preserves semantics: GIVEN 1000 - RECEIVED 350 - RECEIVED 200 = +450.00 (45000 minor)
        val newNet = FinoraDomainEngine.computeKhataNetBalance(
            listOf(
                FinoraDomainEngine.KhataLedgerEntryInput("k1", "GIVEN", 100_000L, 1000L),
                FinoraDomainEngine.KhataLedgerEntryInput("k2", "RECEIVED", 35_000L, 2000L),
                FinoraDomainEngine.KhataLedgerEntryInput("k3", "RECEIVED", 20_000L, savedDateMs)
            )
        )
        assertEquals(45_000L, newNet)
    }

    // =========================================================================
    // 2. OVERVIEW — SHOW ALL SAVINGS GOALS (0, 1, 2, 3, 10 GOALS + LIFECYCLE)
    // =========================================================================

    private fun renderOverviewWithGoals(goals: List<SavingsGoalDoc>, onNavigate: (String) -> Unit = {}) {
        composeRule.setContent {
            AurevaTheme(themeMode = ThemeMode.LIGHT, language = AppLanguage.ENGLISH, reducedMotion = true) {
                PersonalOverviewScreen(
                    workspace = testWorkspace,
                    role = WorkspaceRole.OWNER,
                    accountsState = CloudUiState.Success(
                        listOf(AccountDoc(id = "a1", workspaceId = "ws_p21", name = "HDFC", balanceMinor = 500_000L, currency = "INR"))
                    ),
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
                    onNavigate = onNavigate,
                    goals = goals
                )
            }
        }
        composeRule.waitForIdle()
    }

    @Test
    fun `overview goals shows honest empty state when 0 goals exist`() {
        var navigated: String? = null
        renderOverviewWithGoals(goals = emptyList(), onNavigate = { navigated = it })

        composeRule.onNodeWithTag("personal_overview_screen").performScrollToNode(hasTestTag("overview_goals_empty_state"))
        composeRule.onNodeWithTag("overview_goals_empty_state").assertIsDisplayed()
        composeRule.onNodeWithText("No savings goals yet").assertIsDisplayed()
        composeRule.onNodeWithTag("overview_view_all_goals_button").performClick()
        assertEquals(FinoraRoutes.PERSONAL_SAVINGS, navigated)
    }

    @Test
    fun `overview goals renders exact 1 goal cleanly`() {
        val goals = listOf(SavingsGoalDoc(id = "g1", workspaceId = "ws_p21", name = "Emergency Fund", savedMinor = 25_000L, targetMinor = 100_000L))
        renderOverviewWithGoals(goals)
        composeRule.onNodeWithTag("personal_overview_screen").performScrollToNode(hasTestTag("overview_goal_card_g1"))
        composeRule.onNodeWithText("Emergency Fund").assertIsDisplayed()
    }

    @Test
    fun `overview goals renders all 2 goals without truncation`() {
        val goals = listOf(
            SavingsGoalDoc(id = "g1", workspaceId = "ws_p21", name = "Goal Alpha", savedMinor = 10_000L, targetMinor = 50_000L),
            SavingsGoalDoc(id = "g2", workspaceId = "ws_p21", name = "Goal Beta", savedMinor = 20_000L, targetMinor = 60_000L)
        )
        renderOverviewWithGoals(goals)
        composeRule.onNodeWithTag("personal_overview_screen").performScrollToNode(hasTestTag("overview_goal_card_g1"))
        composeRule.onNodeWithText("Goal Alpha").assertIsDisplayed()
        composeRule.onNodeWithTag("personal_overview_screen").performScrollToNode(hasTestTag("overview_goal_card_g2"))
        composeRule.onNodeWithText("Goal Beta").assertIsDisplayed()
    }

    @Test
    fun `overview goals renders all 3 goals and View All action navigates to savings screen`() {
        val goals = listOf(
            SavingsGoalDoc(id = "g1", workspaceId = "ws_p21", name = "Vacation", savedMinor = 10_000L, targetMinor = 80_000L),
            SavingsGoalDoc(id = "g2", workspaceId = "ws_p21", name = "Laptop", savedMinor = 30_000L, targetMinor = 90_000L),
            SavingsGoalDoc(id = "g3", workspaceId = "ws_p21", name = "Car Fund", savedMinor = 50_000L, targetMinor = 500_000L)
        )
        var navigated: String? = null
        renderOverviewWithGoals(goals, onNavigate = { navigated = it })

        composeRule.onNodeWithTag("personal_overview_screen").performScrollToNode(hasTestTag("overview_view_all_goals_button"))
        composeRule.onNodeWithTag("overview_view_all_goals_button").assertIsDisplayed()
        listOf("g1" to "Vacation", "g2" to "Laptop", "g3" to "Car Fund").forEach { (id, label) ->
            composeRule.onNodeWithTag("personal_overview_screen").performScrollToNode(hasTestTag("overview_goal_card_$id"))
            composeRule.onNodeWithText(label).assertIsDisplayed()
        }
        composeRule.onNodeWithTag("personal_overview_screen").performScrollToNode(hasTestTag("overview_view_all_goals_button"))
        composeRule.onNodeWithTag("overview_view_all_goals_button").performClick()
        assertEquals(FinoraRoutes.PERSONAL_SAVINGS, navigated)
    }

    @Test
    fun `overview goals renders all 10 active goals with stable unique keys`() {
        val tenGoals = (1..10).map { i ->
            SavingsGoalDoc(
                id = "g$i",
                workspaceId = "ws_p21",
                name = "Savings Milestone $i",
                savedMinor = i * 5_000L,
                targetMinor = 100_000L
            )
        }
        renderOverviewWithGoals(tenGoals)

        (1..10).forEach { i ->
            composeRule.onNodeWithTag("personal_overview_screen").performScrollToNode(hasTestTag("overview_goal_card_g$i"))
            composeRule.onNodeWithText("Savings Milestone $i").assertIsDisplayed()
        }
    }

    @Test
    fun `savings goals screen separates completed goals and targets exact goal for edit and delete`() {
        val goals = listOf(
            SavingsGoalDoc(id = "g1", workspaceId = "ws_p21", name = "Phone", savedMinor = 20_000L, targetMinor = 80_000L),
            SavingsGoalDoc(id = "g2", workspaceId = "ws_p21", name = "Bike", savedMinor = 40_000L, targetMinor = 150_000L),
            SavingsGoalDoc(id = "g_done", workspaceId = "ws_p21", name = "Completed Reserve", savedMinor = 50_000L, targetMinor = 50_000L)
        )
        var editedGoalId = ""
        var editedName = ""
        var deletedGoalId = ""

        composeRule.setContent {
            AurevaTheme(themeMode = ThemeMode.LIGHT, language = AppLanguage.ENGLISH, reducedMotion = true) {
                SavingsGoalsScreen(
                    goals = goals,
                    canWrite = true,
                    onAddGoal = { _, _, _, cb -> cb(null) },
                    onContribute = { _, _, cb -> cb(null) },
                    onEditGoal = { goal, newName, _, _, cb ->
                        editedGoalId = goal.id
                        editedName = newName
                        cb(null)
                    },
                    onDeleteGoal = { deletedGoalId = it.id },
                    onBack = {}
                )
            }
        }
        composeRule.waitForIdle()

        // Active vs Completed counts
        composeRule.onNodeWithText("Active Goals (2)").assertIsDisplayed()
        composeRule.onNodeWithTag("savings_goals_screen").performScrollToNode(hasTestTag("savings_goal_item_g_done"))
        composeRule.onNodeWithText("Completed Goals (1)").assertIsDisplayed()
        composeRule.onNodeWithText("Completed Reserve").assertIsDisplayed()

        // Edit Bike specifically (g2)
        composeRule.onNodeWithTag("savings_goals_screen").performScrollToNode(hasTestTag("edit_goal_g2"))
        composeRule.onNodeWithTag("edit_goal_g2").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Edit Savings Goal").assertIsDisplayed()
        composeRule.onNodeWithTag("savings_goal_name_input").performTextClearance()
        composeRule.onNodeWithTag("savings_goal_name_input").performTextInput("EV Bike")
        composeRule.onNodeWithText("Save Changes").performClick()
        composeRule.waitForIdle()
        assertEquals("g2", editedGoalId)
        assertEquals("EV Bike", editedName)

        // Delete Phone specifically (g1)
        composeRule.onNodeWithTag("savings_goals_screen").performScrollToNode(hasTestTag("delete_goal_g1"))
        composeRule.onNodeWithTag("delete_goal_g1").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Delete Permanently").performClick()
        composeRule.waitForIdle()
        assertEquals("g1", deletedGoalId)
    }

    // =========================================================================
    // 3. STARTUP — DETERMINISTIC SPLASH, REPEATED LAUNCHES & PRIVACY
    // =========================================================================

    @Test
    fun `startup state machine replays splash on repeated cold launches and never flashes dashboard or onboarding`() {
        // Repeated fresh launch cycles 1, 2, 3, 4
        val c1 = FinoraLaunchSessionState.beginFreshLaunch()
        assertFalse(FinoraLaunchSessionState.splashCompletedInCurrentProcess)
        FinoraLaunchSessionState.markSplashCompleted()
        assertTrue(FinoraLaunchSessionState.splashCompletedInCurrentProcess)

        val c2 = FinoraLaunchSessionState.beginFreshLaunch()
        assertFalse(FinoraLaunchSessionState.splashCompletedInCurrentProcess)
        assertEquals(c1 + 1, c2)

        val c3 = FinoraLaunchSessionState.beginFreshLaunch()
        assertFalse(FinoraLaunchSessionState.splashCompletedInCurrentProcess)
        assertEquals(c2 + 1, c3)

        // Before splash finishes -> MUST stay in SPLASH even when signed in & onboarded
        assertEquals(
            FinoraLaunchDestination.SPLASH,
            FinoraLaunchGateResolver.resolve(
                prefsLoaded = true,
                authResolved = true,
                splashFinished = false,
                isSignedIn = true,
                welcomeCompleted = true,
                forceShowWelcome = false,
                isOnboardedLocally = true,
                isOnboardedCloud = true,
                onboardingCompletedInSession = false,
                isProfileLoading = false,
                profileWaitTimedOut = false
            )
        )

        // Returning initialized user goes straight to MAIN_SHELL once splash + prefs + auth resolve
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
                isProfileLoading = true, // even offline / slow cloud profile still skips onboarding flash
                profileWaitTimedOut = false
            )
        )

        // Expired auth / unauthenticated user goes straight to AUTH when welcome already done
        assertEquals(
            FinoraLaunchDestination.AUTH,
            FinoraLaunchGateResolver.resolve(
                prefsLoaded = true,
                authResolved = true,
                splashFinished = true,
                isSignedIn = false,
                welcomeCompleted = true,
                forceShowWelcome = false,
                isOnboardedLocally = true,
                isOnboardedCloud = false,
                onboardingCompletedInSession = false,
                isProfileLoading = false,
                profileWaitTimedOut = false
            )
        )
    }

    @Test
    fun `splash holds full 950ms logo animation duration and waits when initialization is slow`() {
        composeRule.mainClock.autoAdvance = false
        var finishedCount = 0
        var readyFlag by androidx.compose.runtime.mutableStateOf(false)

        composeRule.setContent {
            AurevaTheme(themeMode = ThemeMode.DARK, language = AppLanguage.ENGLISH, reducedMotion = false) {
                FinoraSplashScreen(
                    isReady = readyFlag,
                    splashCycleKey = 1,
                    onFinished = { finishedCount++ }
                )
            }
        }

        // At 500ms, minimum branding duration (950ms) has not finished AND not ready
        composeRule.mainClock.advanceTimeBy(500L)
        composeRule.waitForIdle()
        assertEquals(0, finishedCount)

        // At 1100ms (> 950ms), slow network still keeps splash open because isReady == false
        composeRule.mainClock.advanceTimeBy(600L)
        composeRule.waitForIdle()
        assertEquals(0, finishedCount)

        // Once slow initialization completes, transition triggers cleanly
        readyFlag = true
        composeRule.mainClock.advanceTimeBy(50L)
        composeRule.waitForIdle()
        assertEquals(1, finishedCount)
        assertTrue(FINORA_SPLASH_LOGO_DURATION_MS >= 950L)
    }

    @Test
    fun `hidden balance mode masks overview amounts across dashboard restoration`() {
        composeRule.setContent {
            AurevaTheme(themeMode = ThemeMode.DARK, language = AppLanguage.ENGLISH, reducedMotion = true) {
                PersonalOverviewScreen(
                    workspace = testWorkspace,
                    role = WorkspaceRole.OWNER,
                    accountsState = CloudUiState.Success(
                        listOf(AccountDoc(id = "a1", workspaceId = "ws_p21", name = "HDFC", balanceMinor = 987_650L, currency = "INR"))
                    ),
                    transactionsState = CloudUiState.Success(
                        listOf(TransactionDoc(id = "t1", workspaceId = "ws_p21", kind = TransactionKind.INCOME.wireValue, reportingInrMinor = 987_650L, amountMinor = 987_650L))
                    ),
                    khataEntriesState = CloudUiState.Success(
                        listOf(KhataEntryDoc(id = "k1", workspaceId = "ws_p21", contactId = "c1", direction = "GIVEN", amountMinor = 123_400L))
                    ),
                    cashflow = FinoraDomainEngine.RealCashflowSummary(
                        hasTransactions = true,
                        totalIncomeMinor = 987_650L,
                        totalExpenseMinor = 0L,
                        netCashflowMinor = 987_650L,
                        categorySpendMinor = emptyMap()
                    ),
                    primaryCurrency = "INR",
                    onNavigate = {},
                    goals = listOf(SavingsGoalDoc(id = "g1", workspaceId = "ws_p21", name = "Secret Goal", savedMinor = 45_600L, targetMinor = 100_000L)),
                    hideBalance = true
                )
            }
        }
        composeRule.waitForIdle()

        assertTrue(composeRule.onAllNodesWithText("9,876.50", substring = true).fetchSemanticsNodes().isEmpty())
        assertTrue(composeRule.onAllNodesWithText("1,234.00", substring = true).fetchSemanticsNodes().isEmpty())
        assertTrue(composeRule.onAllNodesWithText("456.00", substring = true).fetchSemanticsNodes().isEmpty())
        composeRule.onNodeWithText("••••••").assertIsDisplayed()
    }

    // =========================================================================
    // 4. ADMOB INTEGRATION, CONSENT & PLACEMENT SAFETY
    // =========================================================================

    @Test
    fun `admob manifest metadata configures exact App ID distinct from Ad Unit ID`() {
        val context = RuntimeEnvironment.getApplication()
        val appInfo = context.packageManager.getApplicationInfo(
            context.packageName,
            PackageManager.GET_META_DATA
        )
        val manifestAppId = appInfo.metaData?.getString("com.google.android.gms.ads.APPLICATION_ID")
        assertEquals("ca-app-pub-2255916819367878~9805121566", manifestAppId)
        assertEquals("ca-app-pub-2255916819367878/4152680494", FinoraAdConfig.bannerAdUnitId(isDebugBuild = false))
        assertEquals("ca-app-pub-3940256099942544/9214589741", FinoraAdConfig.bannerAdUnitId(isDebugBuild = true))
        assertFalse(manifestAppId == FinoraAdConfig.PRODUCTION_OVERVIEW_BANNER_AD_UNIT_ID)
    }

    @Test
    fun `ad request attaches npa=1 when nonPersonalizedOnly is true and zero PII extras`() {
        var recordedBundle = android.os.Bundle()
        FinoraAdRequestFactory.buildPrivacySafeAdRequest(nonPersonalizedOnly = true) { bundle ->
            recordedBundle = bundle
        }
        assertEquals("1", recordedBundle.getString("npa"))
        assertEquals(setOf("npa"), recordedBundle.keySet())

        FinoraAdRequestFactory.buildPrivacySafeAdRequest(nonPersonalizedOnly = false) { bundle ->
            recordedBundle = bundle
        }
        assertTrue(recordedBundle.isEmpty)
    }

    @Test
    fun `overview banner hides cleanly when consent disallows ads and collapses on load failure`() {
        // Unconsented initially -> banner container absent; then consent flips -> banner appears; then ad fails -> collapses
        FinoraAdManager.setStateForTesting(
            FinoraAdConsentUiState(consentChecked = true, canRequestAds = false, nonPersonalizedOnly = true)
        )
        var triggerLoaded: (() -> Unit)? = null
        var triggerFail: (() -> Unit)? = null
        composeRule.setContent {
            AurevaTheme(themeMode = ThemeMode.LIGHT, language = AppLanguage.ENGLISH, reducedMotion = true) {
                FinoraOverviewAdBanner(
                    adLoader = { ctx, _, _, onLoaded, onFailed ->
                        triggerLoaded = onLoaded
                        triggerFail = onFailed
                        com.google.android.gms.ads.AdView(ctx)
                    }
                )
            }
        }
        composeRule.waitForIdle()
        assertTrue(composeRule.onAllNodesWithText("Sponsored", substring = true).fetchSemanticsNodes().isEmpty())

        FinoraAdManager.setStateForTesting(
            FinoraAdConsentUiState(consentChecked = true, canRequestAds = true, nonPersonalizedOnly = false)
        )
        composeRule.waitForIdle()
        // Before onLoaded fires, neither "Sponsored • Loading" nor a visible ad card is shown
        assertTrue(composeRule.onAllNodesWithText("Sponsored", substring = true).fetchSemanticsNodes().isEmpty())
        assertTrue(composeRule.onAllNodesWithTag("overview_ad_banner_surface").fetchSemanticsNodes().isEmpty())

        composeRule.runOnUiThread { triggerLoaded?.invoke() }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("overview_ad_banner_surface").assertIsDisplayed()

        composeRule.runOnUiThread { triggerFail?.invoke() }
        composeRule.waitForIdle()
        assertTrue(composeRule.onAllNodesWithText("Sponsored", substring = true).fetchSemanticsNodes().isEmpty())
    }

    @Test
    fun `financial transaction entry screen renders zero ad banners`() {
        FinoraAdManager.setStateForTesting(
            FinoraAdConsentUiState(consentChecked = true, canRequestAds = true, nonPersonalizedOnly = false)
        )
        composeRule.setContent {
            AurevaTheme(themeMode = ThemeMode.LIGHT, language = AppLanguage.ENGLISH, reducedMotion = true) {
                AddTransactionScreen(
                    initialKind = TransactionKind.EXPENSE,
                    accounts = listOf(AccountDoc(id = "a1", workspaceId = "ws_p21", name = "Cash", currency = "INR")),
                    onSave = { _, _, _, _, _, _, _, _, cb -> cb(null) },
                    onCreateAccountFirst = {},
                    onBack = {}
                )
            }
        }
        composeRule.waitForIdle()
        assertTrue(composeRule.onAllNodesWithText("Sponsored", substring = true).fetchSemanticsNodes().isEmpty())
    }

    private fun hasTextCompat(text: String) = androidx.compose.ui.test.hasText(text)
}
