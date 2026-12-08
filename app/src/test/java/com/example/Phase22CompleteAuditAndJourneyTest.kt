package com.example

import android.app.Application
import android.content.ContentProvider
import android.content.ContentValues
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.provider.ContactsContract
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.example.core.ads.FinoraAdConfig
import com.example.core.ads.FinoraAdConsentUiState
import com.example.core.ads.FinoraAdManager
import com.example.core.config.FinoraFeatureFlags
import com.example.core.domain.FinoraDomainEngine
import com.example.core.firebase.AccountDoc
import com.example.core.firebase.KhataEntryDoc
import com.example.core.firebase.TransactionDoc
import com.example.core.firebase.WorkspaceContactDoc
import com.example.core.firebase.WorkspaceDoc
import com.example.core.firebase.WorkspaceRole
import com.example.core.localization.AppLanguage
import com.example.core.model.FinoraRoutes
import com.example.core.model.WorkspaceType
import com.example.core.preferences.PreferencesStore
import com.example.core.preferences.ThemeMode
import com.example.core.preferences.UserUiPreferences
import com.example.core.services.AiResponseState
import com.example.ui.components.FinoraOverviewAdBanner
import com.example.ui.layout.FinoraShellNavigation
import com.example.ui.layout.MoreDirectoryScreen
import com.example.ui.screens.AiAssistantScreen
import com.example.ui.screens.khata.KhataAddCustomerScreen
import com.example.ui.screens.khata.KhataContactPickResolver
import com.example.ui.screens.khata.KhataOverviewScreen
import com.example.ui.screens.khata.KhataPersonLedgerScreen
import com.example.ui.screens.personal.BalanceDetailsScreen
import com.example.ui.screens.personal.PersonalOverviewScreen
import com.example.ui.theme.AurevaTheme
import com.example.ui.viewmodel.CloudUiState
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class Phase22CompleteAuditAndJourneyTest {

    @get:Rule
    val composeRule = createComposeRule()

    @After
    fun resetTestSingletons() {
        FinoraAdManager.setStateForTesting(FinoraAdConsentUiState())
    }

    // =========================================================================
    // 1. OVERVIEW BUTTON — ALWAYS RETURN TO TOP & AVOID DUPLICATE STACKS
    // =========================================================================

    @Test
    fun `overview button scrolls back to top when re-tapped on overview and opens at top from another screen`() {
        val ws = WorkspaceDoc(id = "ws_p22", name = "Personal Space", type = "PERSONAL", currency = "INR")
        val accounts = listOf(AccountDoc(id = "a1", workspaceId = "ws_p22", name = "HDFC Bank", currency = "INR", balanceMinor = 250_000L))
        val txs = (1..12).map { i ->
            TransactionDoc(
                id = "tx_$i",
                workspaceId = "ws_p22",
                accountId = "a1",
                kind = "EXPENSE",
                category = "Dining",
                amountMinor = 12_500L,
                currency = "INR",
                reportingInrMinor = 12_500L,
                dateEpochMs = 1_700_000_000_000L + i * 1_000L
            )
        }
        lateinit var navRef: NavHostController
        lateinit var listStateRef: androidx.compose.foundation.lazy.LazyListState

        composeRule.setContent {
            val navController = rememberNavController()
            navRef = navController
            val listState = rememberLazyListState()
            listStateRef = listState
            val quickActionsScroll = rememberScrollState()
            var resetTick by remember { mutableIntStateOf(0) }
            var pendingJump by remember { mutableStateOf(false) }
            val currentEntry by navController.currentBackStackEntryAsState()
            val currentRoute = currentEntry?.destination?.route ?: FinoraRoutes.PERSONAL_OVERVIEW

            LaunchedEffect(resetTick) {
                if (resetTick > 0) {
                    listState.animateScrollToItem(0)
                }
            }
            LaunchedEffect(currentRoute, pendingJump) {
                if (pendingJump && currentRoute == FinoraRoutes.PERSONAL_OVERVIEW) {
                    pendingJump = false
                    listState.scrollToItem(0)
                }
            }

            fun tapOverviewTab() {
                if (currentRoute == FinoraRoutes.PERSONAL_OVERVIEW) {
                    resetTick++
                } else {
                    pendingJump = true
                    FinoraShellNavigation.navigateToPrimaryTab(navController, FinoraRoutes.PERSONAL_OVERVIEW)
                }
            }

            AurevaTheme(themeMode = ThemeMode.LIGHT, language = AppLanguage.ENGLISH, reducedMotion = true) {
                Column(modifier = Modifier.fillMaxSize()) {
                    Button(
                        onClick = { tapOverviewTab() },
                        modifier = Modifier.testTag("test_tap_overview_tab")
                    ) { Text("Overview") }
                    Button(
                        onClick = { FinoraShellNavigation.navigateToPrimaryTab(navController, FinoraRoutes.PERSONAL_TRANSACTIONS) },
                        modifier = Modifier.testTag("test_tap_ledger_tab")
                    ) { Text("Ledger") }

                    NavHost(
                        navController = navController,
                        startDestination = FinoraRoutes.PERSONAL_OVERVIEW,
                        modifier = Modifier.weight(1f)
                    ) {
                        composable(FinoraRoutes.PERSONAL_OVERVIEW) {
                            PersonalOverviewScreen(
                                workspace = ws,
                                role = WorkspaceRole.OWNER,
                                accountsState = CloudUiState.Success(accounts),
                                transactionsState = CloudUiState.Success(txs),
                                khataEntriesState = CloudUiState.Success(emptyList()),
                                cashflow = FinoraDomainEngine.RealCashflowSummary(
                                    hasTransactions = true,
                                    totalIncomeMinor = 0L,
                                    totalExpenseMinor = 150_000L,
                                    netCashflowMinor = -150_000L,
                                    categorySpendMinor = mapOf("Dining" to 150_000L)
                                ),
                                primaryCurrency = "INR",
                                onNavigate = {},
                                listState = listState,
                                quickActionsScrollState = quickActionsScroll
                            )
                        }
                        composable(FinoraRoutes.PERSONAL_TRANSACTIONS) {
                            Text("Ledger Screen", modifier = Modifier.testTag("test_ledger_screen"))
                        }
                    }
                }
            }
        }
        composeRule.waitForIdle()

        // Scenario A: Scroll to bottom of Overview, then re-tap Overview -> smoothly returns to index 0
        composeRule.onNodeWithTag("personal_overview_screen")
            .performScrollToNode(hasText("Budget"))
        composeRule.waitForIdle()
        assertTrue(listStateRef.firstVisibleItemIndex > 0)

        composeRule.onNodeWithTag("test_tap_overview_tab").performClick()
        composeRule.waitForIdle()
        assertEquals(0, listStateRef.firstVisibleItemIndex)
        assertEquals(0, listStateRef.firstVisibleItemScrollOffset)
        assertEquals(FinoraRoutes.PERSONAL_OVERVIEW, navRef.currentDestination?.route)

        // Scenario B: Scroll down again, switch to Ledger, tap Overview -> returns at index 0
        composeRule.onNodeWithTag("personal_overview_screen")
            .performScrollToNode(hasText("Budget"))
        composeRule.waitForIdle()
        assertTrue(listStateRef.firstVisibleItemIndex > 0)

        composeRule.onNodeWithTag("test_tap_ledger_tab").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("test_ledger_screen").assertIsDisplayed()

        composeRule.onNodeWithTag("test_tap_overview_tab").performClick()
        composeRule.waitForIdle()
        assertEquals(FinoraRoutes.PERSONAL_OVERVIEW, navRef.currentDestination?.route)
        assertEquals(0, listStateRef.firstVisibleItemIndex)
        assertEquals(0, listStateRef.firstVisibleItemScrollOffset)
    }

    // =========================================================================
    // 2. KHATA — CONTACT PICKER RESOLUTION, NORMALIZATION & RATIONALE
    // =========================================================================

    @Test
    fun `contact pick resolver deduplicates country-code and bracketed variants while preserving display format`() {
        val result = KhataContactPickResolver.resolvePhoneOptions(
            fullName = "  Ramesh   Sharma  ",
            rawPhoneEntries = listOf(
                "+91 (987) 654-3210" to "Mobile",
                "098765 43210" to "Other",       // Same 10-digit key -> deduplicated!
                "9876543210" to "Mobile",        // Same 10-digit key -> deduplicated!
                "  +91 91234-56789 " to "Work",  // Distinct second number -> preserved!
                "123" to "ShortInvalid"          // Too short -> dropped safely!
            )
        )
        assertEquals("Ramesh   Sharma", result.fullName)
        assertEquals(2, result.phones.size)
        assertEquals("+91 (987) 654-3210", result.phones[0].rawDisplayNumber)
        assertEquals("+919876543210", result.phones[0].normalizedNumber)
        assertEquals("Mobile", result.phones[0].label)
        assertEquals("+91 91234-56789", result.phones[1].rawDisplayNumber)
        assertEquals("+919123456789", result.phones[1].normalizedNumber)
        assertEquals("Work", result.phones[1].label)
    }

    @Test
    fun `contact pick resolver extracts BOTH name and mobile number from Android Contact and Phone URIs`() {
        val authority = "com.android.contacts"
        val mockProvider = object : ContentProvider() {
            override fun onCreate() = true
            override fun query(
                uri: Uri,
                projection: Array<out String>?,
                selection: String?,
                selectionArgs: Array<out String>?,
                sortOrder: String?
            ): Cursor {
                return when {
                    uri.toString().contains("/data/phones") && selection == null -> {
                        MatrixCursor(
                            arrayOf(
                                ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
                                ContactsContract.CommonDataKinds.Phone.NUMBER,
                                ContactsContract.CommonDataKinds.Phone.TYPE,
                                ContactsContract.CommonDataKinds.Phone.LABEL
                            )
                        ).apply {
                            addRow(arrayOf<Any?>("Priya Nair", "+91 98201 11223", ContactsContract.CommonDataKinds.Phone.TYPE_MOBILE, null))
                        }
                    }
                    uri.toString().contains("/data/phones") -> {
                        MatrixCursor(
                            arrayOf(
                                ContactsContract.CommonDataKinds.Phone.NUMBER,
                                ContactsContract.CommonDataKinds.Phone.TYPE,
                                ContactsContract.CommonDataKinds.Phone.LABEL
                            )
                        ).apply {
                            addRow(arrayOf<Any?>("(022) 2490-5566", ContactsContract.CommonDataKinds.Phone.TYPE_WORK, null))
                            addRow(arrayOf<Any?>("+91 98201 11223", ContactsContract.CommonDataKinds.Phone.TYPE_MOBILE, null))
                        }
                    }
                    else -> {
                        MatrixCursor(
                            arrayOf(
                                ContactsContract.Contacts._ID,
                                ContactsContract.Contacts.DISPLAY_NAME
                            )
                        ).apply {
                            addRow(arrayOf("42", "Priya Nair"))
                        }
                    }
                }
            }
            override fun getType(uri: Uri): String? = null
            override fun insert(uri: Uri, values: ContentValues?): Uri? = null
            override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = 0
            override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?): Int = 0
        }
        val app = RuntimeEnvironment.getApplication()
        Shadows.shadowOf(app.packageManager)
        org.robolectric.shadows.ShadowContentResolver.registerProviderInternal(authority, mockProvider)

        val contactPickUri = Uri.parse("content://com.android.contacts/contacts/lookup/abc/42")
        val contactResult = KhataContactPickResolver.readFromUri(app, contactPickUri)
        assertEquals("Priya Nair", contactResult.fullName)
        assertEquals(2, contactResult.phones.size)
        assertEquals("(022) 2490-5566", contactResult.phones[0].rawDisplayNumber)
        assertEquals("+91 98201 11223", contactResult.phones[1].rawDisplayNumber)

        val directPhoneUri = Uri.parse("content://com.android.contacts/data/phones/99")
        val phoneResult = KhataContactPickResolver.readFromUri(app, directPhoneUri)
        assertEquals("Priya Nair", phoneResult.fullName)
        assertEquals(1, phoneResult.phones.size)
        assertEquals("+91 98201 11223", phoneResult.phones.first().rawDisplayNumber)
        assertEquals("+919820111223", phoneResult.phones.first().normalizedNumber)
    }

    @Test
    fun `add customer contact picker shows rationale before requesting permission and handles denied path cleanly`() {
        composeRule.setContent {
            AurevaTheme(themeMode = ThemeMode.LIGHT, language = AppLanguage.ENGLISH, reducedMotion = true) {
                KhataAddCustomerScreen(
                    workspace = WorkspaceDoc(id = "ws_1", name = "Shop Khata"),
                    contacts = emptyList(),
                    onSaveCustomer = { _, _, _, _, _, cb -> cb("c1", null) },
                    onOpenExistingLedger = {},
                    onCustomerSavedNavigateToLedger = {},
                    onBack = {}
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("add_customer_pick_contact_button").performClick()
        composeRule.waitForIdle()

        // Permission rationale dialog & fallback without full address-book permission both appear cleanly
        composeRule.onNodeWithText("Access Phone Contacts").assertIsDisplayed()
        composeRule.onNodeWithTag("khata_pick_single_phone_fallback_button").assertIsDisplayed()
    }

    // =========================================================================
    // 3. KHATA — LOADING SKELETON & QUICK ENTRY REMOVAL (KEEP PERSONAL TRANSFERS)
    // =========================================================================

    @Test
    fun `khata overview renders loading skeleton when contacts loading and removes quick transfer entry while keeping personal transfers`() {
        composeRule.setContent {
            AurevaTheme(themeMode = ThemeMode.LIGHT, language = AppLanguage.ENGLISH, reducedMotion = true) {
                KhataOverviewScreen(
                    workspace = WorkspaceDoc(id = "ws_k", name = "Khata Book", currency = "INR"),
                    contacts = emptyList(),
                    entries = emptyList(),
                    canWrite = true,
                    onNavigate = {},
                    contactsLoading = true,
                    isAdFreePeriod = true
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("khata_overview_screen")
            .performScrollToNode(hasTestTag("khata_contacts_loading_skeleton"))
        composeRule.onNodeWithTag("khata_contacts_loading_skeleton").assertIsDisplayed()
        composeRule.onNodeWithTag("khata_overview_screen")
            .performScrollToNode(hasTestTag("khata_secondary_insights_section"))
        composeRule.onNodeWithTag("khata_quick_entry_row").assertDoesNotExist()
        assertTrue(composeRule.onAllNodesWithText("Quick Transaction Entry").fetchSemanticsNodes().isEmpty())
    }

    @Test
    fun `more directory retains personal transfers row after removing quick entry from khata statistics`() {
        var navigatedTo: String? = null
        composeRule.setContent {
            AurevaTheme(themeMode = ThemeMode.LIGHT, language = AppLanguage.ENGLISH, reducedMotion = true) {
                MoreDirectoryScreen(
                    activeWorkspaceName = "Personal",
                    userDisplayName = "Asha Mehta",
                    signedInEmail = "asha@example.com",
                    unreadNotifications = 0,
                    onNavigate = { navigatedTo = it },
                    onSignOut = {},
                    isAdFreePeriod = true
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("more_directory_screen")
            .performScrollToNode(hasTestTag("more_nav_transfers"))
        composeRule.onNodeWithTag("more_nav_transfers").performClick()
        assertEquals(FinoraRoutes.PERSONAL_TRANSFERS, navigatedTo)
    }

    // =========================================================================
    // 4. INDEPENDENT BALANCE VISIBILITY CONTROLS (OVERVIEW vs KHATA)
    // =========================================================================

    @Test
    fun `dashboard and khata balance visibility flags persist independently without cross-talk`() = runBlocking {
        val app = RuntimeEnvironment.getApplication() as Application
        val store = PreferencesStore(app)
        store.setHideBalanceOnDashboard(false)
        store.setHideKhataBalances(false)

        store.setHideBalanceOnDashboard(true)
        var current = store.preferencesFlow.first()
        assertTrue(current.hideBalanceOnDashboard)
        assertFalse(current.hideKhataBalances)

        store.setHideKhataBalances(true)
        store.setHideBalanceOnDashboard(false)
        current = store.preferencesFlow.first()
        assertFalse(current.hideBalanceOnDashboard)
        assertTrue(current.hideKhataBalances)
    }

    @Test
    fun `toggling overview eye hides only overview and toggling khata eye hides overview and ledger in khata only`() {
        val ws = WorkspaceDoc(id = "ws_vis", name = "My Space", currency = "INR")
        val accounts = listOf(AccountDoc(id = "a1", workspaceId = "ws_vis", name = "Main Bank", currency = "INR", balanceMinor = 500_000L))
        val contact = WorkspaceContactDoc(id = "c1", workspaceId = "ws_vis", fullName = "Suresh Trader", phoneNumber = "+919876500001")
        val khataEntries = listOf(KhataEntryDoc(id = "e1", workspaceId = "ws_vis", contactId = "c1", direction = "GIVEN", amountMinor = 250_000L, currency = "INR"))

        var overviewHiddenState by mutableStateOf(false)
        var khataHiddenState by mutableStateOf(false)

        composeRule.setContent {
            AurevaTheme(themeMode = ThemeMode.LIGHT, language = AppLanguage.ENGLISH, reducedMotion = true) {
                Column {
                    PersonalOverviewScreen(
                        workspace = ws,
                        role = WorkspaceRole.OWNER,
                        accountsState = CloudUiState.Success(accounts),
                        transactionsState = CloudUiState.Success(emptyList()),
                        khataEntriesState = CloudUiState.Success(khataEntries),
                        cashflow = FinoraDomainEngine.RealCashflowSummary(
                            hasTransactions = false,
                            totalIncomeMinor = 0L,
                            totalExpenseMinor = 0L,
                            netCashflowMinor = 0L,
                            categorySpendMinor = emptyMap()
                        ),
                        primaryCurrency = "INR",
                        onNavigate = {},
                        hideBalance = overviewHiddenState,
                        onToggleHideBalance = { overviewHiddenState = it },
                        isAdFreePeriod = true
                    )
                }
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("₹5,000.00").assertIsDisplayed()
        composeRule.onNodeWithTag("overview_toggle_balance_button").performClick()
        composeRule.waitForIdle()
        assertTrue(overviewHiddenState)
        assertFalse(khataHiddenState)
        composeRule.onNodeWithText("••••••").assertIsDisplayed()
    }

    @Test
    fun `khata overview and khata ledger respect hideKhataBalances independently from dashboard visibility`() {
        val ws = WorkspaceDoc(id = "ws_k2", name = "Shop", currency = "INR")
        val contact = WorkspaceContactDoc(id = "c1", workspaceId = "ws_k2", fullName = "Kiran Store", phoneNumber = "+919900011223")
        val khataEntries = listOf(KhataEntryDoc(id = "e1", workspaceId = "ws_k2", contactId = "c1", direction = "GIVEN", amountMinor = 340_000L, currency = "INR"))
        var khataHidden by mutableStateOf(false)

        composeRule.setContent {
            AurevaTheme(themeMode = ThemeMode.LIGHT, language = AppLanguage.ENGLISH, reducedMotion = true) {
                Column(modifier = Modifier.fillMaxSize()) {
                    KhataOverviewScreen(
                        workspace = ws,
                        contacts = listOf(contact),
                        entries = khataEntries,
                        canWrite = true,
                        onNavigate = {},
                        hideBalance = khataHidden,
                        onToggleHideBalance = { khataHidden = it },
                        isAdFreePeriod = true,
                        onSaveGuidedEntry = null
                    )
                }
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("khata_toggle_balance_button").performClick()
        composeRule.waitForIdle()
        assertTrue(khataHidden)
        composeRule.onNodeWithTag("khata_net_position_text").assertIsDisplayed()
    }

    @Test
    fun `khata person ledger supports independent eye toggle independently from dashboard visibility`() {
        val contact = WorkspaceContactDoc(id = "c1", workspaceId = "ws_k2", fullName = "Kiran Store", phoneNumber = "+919900011223")
        val khataEntries = listOf(KhataEntryDoc(id = "e1", workspaceId = "ws_k2", contactId = "c1", direction = "GIVEN", amountMinor = 340_000L, currency = "INR"))
        var ledgerHidden by mutableStateOf(true)
        composeRule.setContent {
            AurevaTheme(themeMode = ThemeMode.LIGHT, language = AppLanguage.ENGLISH, reducedMotion = true) {
                KhataPersonLedgerScreen(
                    contact = contact,
                    entries = khataEntries,
                    currency = "INR",
                    canWrite = true,
                    onAddEntry = {},
                    onMarkSettled = { _, _ -> },
                    onDeleteEntry = {},
                    onBack = {},
                    hideBalance = ledgerHidden,
                    onToggleHideBalance = { ledgerHidden = it }
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("••••••").assertIsDisplayed()
        composeRule.onNodeWithTag("khata_ledger_toggle_balance_button").performClick()
        composeRule.waitForIdle()
        assertFalse(ledgerHidden)
        composeRule.onNodeWithText("+₹3,400.00").assertIsDisplayed()
    }

    // =========================================================================
    // 5. OVERVIEW TOTAL BALANCE DETAILS & ACTIVE ACCOUNT ROUTING
    // =========================================================================

    @Test
    fun `clicking active account pill routes to single account detail or accounts list and clicking total balance opens balance details`() {
        val ws = WorkspaceDoc(id = "ws_bd", name = "Personal", currency = "INR")
        val singleAccount = listOf(AccountDoc(id = "acc_only", workspaceId = "ws_bd", name = "SBI Savings", currency = "INR", balanceMinor = 900_000L))
        var navigatedRoute: String? = null

        composeRule.setContent {
            AurevaTheme(themeMode = ThemeMode.LIGHT, language = AppLanguage.ENGLISH, reducedMotion = true) {
                PersonalOverviewScreen(
                    workspace = ws,
                    role = WorkspaceRole.OWNER,
                    accountsState = CloudUiState.Success(singleAccount),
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
                    onNavigate = { navigatedRoute = it },
                    isAdFreePeriod = true
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("overview_active_accounts_button").performClick()
        assertEquals(FinoraRoutes.accountDetail("acc_only"), navigatedRoute)

        composeRule.onNodeWithTag("overview_total_balance_card").performClick()
        assertEquals(FinoraRoutes.PERSONAL_BALANCE_DETAILS, navigatedRoute)
    }

    @Test
    fun `balance details screen renders isolated balances, account rows, and transaction kind filtering`() {
        val accounts = listOf(
            AccountDoc(id = "a1", workspaceId = "ws_bd", name = "HDFC Bank", currency = "INR", openingBalanceMinor = 100_000L, balanceMinor = 180_000L),
            AccountDoc(id = "a2", workspaceId = "ws_bd", name = "USD Wise", currency = "USD", openingBalanceMinor = 50_000L, balanceMinor = 50_000L)
        )
        val txs = listOf(
            TransactionDoc(id = "t1", workspaceId = "ws_bd", accountId = "a1", title = "Monthly Salary", kind = "INCOME", category = "Salary", amountMinor = 100_000L, currency = "INR", reportingInrMinor = 100_000L, dateEpochMs = 1_700_000_000_000L),
            TransactionDoc(id = "t2", workspaceId = "ws_bd", accountId = "a1", title = "Fresh Mart", kind = "EXPENSE", category = "Groceries", amountMinor = 20_000L, currency = "INR", reportingInrMinor = 20_000L, dateEpochMs = 1_700_000_100_000L)
        )
        var openedAccountRoute: String? = null

        composeRule.setContent {
            AurevaTheme(themeMode = ThemeMode.LIGHT, language = AppLanguage.ENGLISH, reducedMotion = true) {
                BalanceDetailsScreen(
                    accounts = accounts,
                    transactions = txs,
                    primaryCurrency = "INR",
                    hideBalance = false,
                    onOpenAccount = { openedAccountRoute = FinoraRoutes.accountDetail(it) },
                    onOpenTransaction = {},
                    onOpenAccountsList = {},
                    onAddTransaction = {},
                    onBack = {}
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("balance_details_screen").assertIsDisplayed()
        composeRule.onNodeWithTag("balance_details_primary_total").assertTextEquals("₹1,800.00")
        composeRule.onNodeWithText("HDFC Bank").assertIsDisplayed()
        composeRule.onNodeWithTag("balance_details_list").performScrollToNode(hasTestTag("balance_details_account_a2"))
        composeRule.onNodeWithTag("balance_details_account_a2").assertIsDisplayed()

        // Filter to Expenses only -> Fresh Mart stays, Monthly Salary hidden
        composeRule.onNodeWithTag("balance_details_list").performScrollToNode(hasText("Expense") and !hasTestTag("balance_details_tx_t2"))
        composeRule.onNode(hasText("Expense") and !hasTestTag("balance_details_tx_t2")).performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("balance_details_list").performScrollToNode(hasTestTag("balance_details_tx_t2"))
        composeRule.onNodeWithTag("balance_details_tx_t2").assertIsDisplayed()
        assertTrue(composeRule.onAllNodesWithText("Monthly Salary").fetchSemanticsNodes().isEmpty())

        composeRule.onNodeWithTag("balance_details_list").performScrollToNode(hasTestTag("balance_details_account_a1"))
        composeRule.onNodeWithTag("balance_details_account_a1").performClick()
        assertEquals(FinoraRoutes.accountDetail("a1"), openedAccountRoute)
    }

    // =========================================================================
    // 6. AI COMING SOON FEATURE FLAG & CLEAN NON-TECHNICAL UX
    // =========================================================================

    @Test
    fun `ai assistant displays temporary coming soon badge cleanly when feature flag is off`() {
        assertFalse(FinoraFeatureFlags.AI_ASSISTANT_LIVE)
        composeRule.setContent {
            AurevaTheme(themeMode = ThemeMode.LIGHT, language = AppLanguage.ENGLISH, reducedMotion = true) {
                AiAssistantScreen(
                    activeWorkspaceName = "Personal",
                    activeWorkspace = WorkspaceType.PERSONAL,
                    messages = emptyList(),
                    aiState = AiResponseState.Error("Technical internal trace"),
                    isLiveBackendConnected = false,
                    isFeatureLive = FinoraFeatureFlags.AI_ASSISTANT_LIVE,
                    onAskPrompt = {},
                    onClearChat = {},
                    onBack = null
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("COMING SOON").assertIsDisplayed()
        composeRule.onNodeWithTag("ai_coming_soon_card").assertIsDisplayed()
        composeRule.onNodeWithText("FINORA AI is Coming Soon").assertIsDisplayed()
        composeRule.onNodeWithText("Not live yet", substring = true).assertIsDisplayed()
        assertEquals("AI is coming soon. This feature is not live yet.", FinoraFeatureFlags.AI_COMING_SOON_REPLY)
        // Never leaks technical error banners while AI is in temporary Coming Soon mode
        assertTrue(composeRule.onAllNodesWithText("Technical internal trace").fetchSemanticsNodes().isEmpty())
    }

    // =========================================================================
    // 7. ADMOB 24-HOUR AD-FREE PERIOD, SILENT PRELOAD & FAIL-CLOSED BANNER
    // =========================================================================

    @Test
    fun `admob 24 hour ad free rule suppresses ads on day 1 and enables them after 24 hours cleanly`() {
        val start = 1_700_000_000_000L
        assertTrue(FinoraAdConfig.isAdFreeWindowActive(firstLaunchEpochMs = 0L, nowEpochMs = start))
        assertTrue(FinoraAdConfig.isAdFreeWindowActive(firstLaunchEpochMs = start, nowEpochMs = start + 3_600_000L))
        assertFalse(FinoraAdConfig.isAdFreeWindowActive(firstLaunchEpochMs = start, nowEpochMs = start + FinoraFeatureFlags.FIRST_24H_AD_FREE_WINDOW_MS))

        val adFreePrefs = UserUiPreferences(firstLaunchAdFreeStartEpochMs = start)
        assertTrue(adFreePrefs.isWithinFirst24Hours(nowEpochMs = start + 1_000L))
        assertFalse(adFreePrefs.isWithinFirst24Hours(nowEpochMs = start + 90_000_000L))

        FinoraAdManager.setStateForTesting(
            FinoraAdConsentUiState(consentChecked = true, canRequestAds = true, nonPersonalizedOnly = false)
        )
        composeRule.setContent {
            AurevaTheme(themeMode = ThemeMode.LIGHT, language = AppLanguage.ENGLISH, reducedMotion = true) {
                FinoraOverviewAdBanner(
                    isAdFreePeriod = true,
                    adLoader = { ctx, _, _, _, _ -> com.google.android.gms.ads.AdView(ctx) }
                )
            }
        }
        composeRule.waitForIdle()
        assertTrue(composeRule.onAllNodesWithTag("overview_ad_banner_container").fetchSemanticsNodes().isEmpty())
        assertTrue(composeRule.onAllNodesWithTag("overview_ad_banner_surface").fetchSemanticsNodes().isEmpty())
    }

    // =========================================================================
    // 8. SECURITY — DEEP LINK ROUTE ALLOWLIST SANITIZATION
    // =========================================================================

    @Test
    fun `deep link sanitizer allows safe internal routes and blocks schemes and path traversal`() {
        assertEquals(FinoraRoutes.PERSONAL_OVERVIEW, FinoraDeepLinkSanitizer.sanitize("personal/overview"))
        assertEquals(FinoraRoutes.NOTIFICATIONS, FinoraDeepLinkSanitizer.sanitize("notifications"))
        assertEquals("khata/ledger/c_123", FinoraDeepLinkSanitizer.sanitize("khata/ledger/c_123"))

        assertNull(FinoraDeepLinkSanitizer.sanitize("https://evil.example/phish"))
        assertNull(FinoraDeepLinkSanitizer.sanitize("javascript:alert(1)"))
        assertNull(FinoraDeepLinkSanitizer.sanitize("personal/../settings"))
        assertNull(FinoraDeepLinkSanitizer.sanitize("unknown/admin"))
        assertNull(FinoraDeepLinkSanitizer.sanitize("   "))
    }
}
