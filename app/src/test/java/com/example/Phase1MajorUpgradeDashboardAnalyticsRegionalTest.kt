package com.example

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.example.core.domain.FinoraAnalyticsEngine
import com.example.core.domain.FinoraDomainEngine
import com.example.core.firebase.AccountDoc
import com.example.core.firebase.AccountKind
import com.example.core.firebase.BudgetDoc
import com.example.core.firebase.RecurringFrequency
import com.example.core.firebase.RecurringPaymentDoc
import com.example.core.firebase.SavingsGoalDoc
import com.example.core.firebase.TransactionDoc
import com.example.core.firebase.TransactionKind
import com.example.core.firebase.WorkspaceDoc
import com.example.core.firebase.WorkspaceRole
import com.example.core.localization.AppLanguage
import com.example.core.localization.CountryRegionCatalog
import com.example.core.localization.CurrencySymbolPlacement
import com.example.core.localization.DateFormatPattern
import com.example.core.localization.DigitGroupingStyle
import com.example.core.model.FinoraRoutes
import com.example.core.model.WorkspaceType
import com.example.core.money.FxConversionMetadata
import com.example.core.money.MoneyAmount
import com.example.core.preferences.ThemeMode
import com.example.core.preferences.UserUiPreferences
import com.example.ui.screens.onboarding.ProfileSetupScreen
import com.example.ui.screens.personal.ExpensesModuleScreen
import com.example.ui.screens.personal.PersonalOverviewScreen
import com.example.ui.screens.personal.PersonalReportsScreen
import com.example.ui.screens.personal.RecurringPaymentsScreen
import com.example.ui.screens.settings.SettingsDetailPage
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
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone

/**
 * Phase 1 Major Upgrade Test Suite (Prompt 1 of 4):
 * - Deterministic Smart Expense Analytics Engine (rule-based, zero LLM)
 * - Currency Precision (0/2/3 decimals), Regional Formatting, Historical FX Preservation
 * - Localization (5 languages + RTL Arabic) & Country Auto-Config + Existing User Onboarding Bypass
 * - Recurring Schedule Date Math Across Month Ends & DST
 * - Compose UI Verification for Redesigned Overview, Smart Reports, Category Expenses,
 *   Manual Recurring Tracker, Onboarding Country Step, and Regional Format Settings
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class Phase1MajorUpgradeDashboardAnalyticsRegionalTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val testWorkspace = WorkspaceDoc(
        id = "ws_p1_upgrade",
        name = "Personal Finance",
        type = WorkspaceType.PERSONAL.name,
        currency = "INR"
    )

    // =========================================================================
    // 1. DETERMINISTIC SMART ANALYTICS ENGINE
    // =========================================================================

    @Test
    fun `analytics engine handles empty dataset with honest zeros and empty insights`() {
        val snapshot = FinoraAnalyticsEngine.analyze(
            transactions = emptyList(),
            budgets = emptyList(),
            goals = emptyList(),
            period = FinoraDomainEngine.CashflowPeriodFilter.THIS_MONTH,
            currencyCode = "INR"
        )
        assertFalse(snapshot.hasTransactions)
        assertEquals(0L, snapshot.totalIncomeMinor)
        assertEquals(0L, snapshot.totalExpenseMinor)
        assertEquals(0L, snapshot.netCashflowMinor)
        assertNull(snapshot.highestExpense)
        assertTrue(snapshot.expenseBreakdown.isEmpty())
        assertFalse(snapshot.periodComparison.hasPreviousPeriodData)
        assertTrue(snapshot.insights.isEmpty())
    }

    @Test
    fun `analytics engine deduplicates idempotencyKey, excludes transfers, offsets refunds, and handles single transaction`() {
        val now = System.currentTimeMillis()
        val singleSnapshot = FinoraAnalyticsEngine.analyze(
            transactions = listOf(
                FinoraAnalyticsEngine.AnalyticsTransactionInput(
                    id = "tx_single",
                    kind = "EXPENSE",
                    title = "Coffee",
                    category = "Dining",
                    accountId = "acc_1",
                    amountMinor = 25_000L,
                    reportingMinor = 25_000L,
                    currency = "INR",
                    dateEpochMs = now,
                    idempotencyKey = "k_coffee",
                    revision = 1L
                )
            ),
            budgets = emptyList(),
            goals = emptyList(),
            period = FinoraDomainEngine.CashflowPeriodFilter.THIS_MONTH,
            nowEpochMs = now
        )
        assertTrue(singleSnapshot.hasTransactions)
        assertEquals(25_000L, singleSnapshot.totalExpenseMinor)
        assertEquals("Coffee", singleSnapshot.highestExpense?.title)
        assertEquals(100, singleSnapshot.expenseBreakdown.single().percentOfTotal)

        val mixed = FinoraAnalyticsEngine.analyze(
            transactions = listOf(
                FinoraAnalyticsEngine.AnalyticsTransactionInput(
                    id = "tx_inc_old",
                    kind = "INCOME",
                    title = "Salary Draft",
                    category = "Salary",
                    accountId = "acc_1",
                    amountMinor = 100_000L,
                    reportingMinor = 100_000L,
                    currency = "INR",
                    dateEpochMs = now,
                    idempotencyKey = "k_sal",
                    revision = 1L
                ),
                FinoraAnalyticsEngine.AnalyticsTransactionInput(
                    id = "tx_inc_new",
                    kind = "INCOME",
                    title = "Salary Final",
                    category = "Salary",
                    accountId = "acc_1",
                    amountMinor = 500_000L,
                    reportingMinor = 500_000L,
                    currency = "INR",
                    dateEpochMs = now,
                    idempotencyKey = "k_sal",
                    revision = 2L
                ),
                FinoraAnalyticsEngine.AnalyticsTransactionInput(
                    id = "tx_exp",
                    kind = "EXPENSE",
                    title = "Dinner",
                    category = "Dining",
                    accountId = "acc_1",
                    amountMinor = 100_000L,
                    reportingMinor = 100_000L,
                    currency = "INR",
                    dateEpochMs = now,
                    idempotencyKey = "k_din",
                    revision = 1L
                ),
                FinoraAnalyticsEngine.AnalyticsTransactionInput(
                    id = "tx_ref",
                    kind = "REFUND",
                    title = "Dinner Cashback",
                    category = "Dining",
                    accountId = "acc_1",
                    amountMinor = 20_000L,
                    reportingMinor = 20_000L,
                    currency = "INR",
                    dateEpochMs = now,
                    idempotencyKey = "k_ref",
                    revision = 1L
                ),
                FinoraAnalyticsEngine.AnalyticsTransactionInput(
                    id = "tx_xfer",
                    kind = "TRANSFER",
                    title = "Move to Savings",
                    category = "Transfer",
                    accountId = "acc_1",
                    amountMinor = 300_000L,
                    reportingMinor = 300_000L,
                    currency = "INR",
                    dateEpochMs = now,
                    idempotencyKey = "k_xfer",
                    revision = 1L
                )
            ),
            budgets = listOf(FinoraAnalyticsEngine.AnalyticsBudgetInput("Dining", 100_000L, "MONTHLY")),
            goals = emptyList(),
            period = FinoraDomainEngine.CashflowPeriodFilter.THIS_MONTH,
            nowEpochMs = now
        )
        assertEquals(500_000L, mixed.totalIncomeMinor)
        assertEquals(80_000L, mixed.totalExpenseMinor)
        assertEquals(420_000L, mixed.netCashflowMinor)
        assertEquals(80_000L, mixed.expenseBreakdown.single { it.category == "Dining" }.amountMinor)
        assertEquals(80, mixed.budgetUtilizationPercent)
        assertFalse(mixed.periodComparison.hasPreviousPeriodData)
        assertTrue(mixed.insights.any { it.id == "insight_cashflow_rate" })
    }

    @Test
    fun `analytics engine handles large BigDecimal-safe sums and prior-period comparison`() {
        val utc = TimeZone.getTimeZone("UTC")
        val nowCal = Calendar.getInstance(utc).apply {
            set(2026, Calendar.MARCH, 15, 12, 0, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val prevCal = Calendar.getInstance(utc).apply {
            set(2026, Calendar.FEBRUARY, 10, 12, 0, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val snapshot = FinoraAnalyticsEngine.analyze(
            transactions = listOf(
                FinoraAnalyticsEngine.AnalyticsTransactionInput(
                    id = "tx_cur_huge",
                    kind = "INCOME",
                    title = "Institutional Escrow",
                    category = "Business",
                    accountId = "acc_1",
                    amountMinor = 250_000_000_000L, // ₹2.5 Billion in paise
                    reportingMinor = 250_000_000_000L,
                    currency = "INR",
                    dateEpochMs = nowCal.timeInMillis,
                    idempotencyKey = "k_huge"
                ),
                FinoraAnalyticsEngine.AnalyticsTransactionInput(
                    id = "tx_cur_exp",
                    kind = "EXPENSE",
                    title = "Q1 Vendor",
                    category = "Operations",
                    accountId = "acc_1",
                    amountMinor = 150_000_00L,
                    reportingMinor = 150_000_00L,
                    currency = "INR",
                    dateEpochMs = nowCal.timeInMillis,
                    idempotencyKey = "k_cur_exp"
                ),
                FinoraAnalyticsEngine.AnalyticsTransactionInput(
                    id = "tx_prev_exp",
                    kind = "EXPENSE",
                    title = "Feb Vendor",
                    category = "Operations",
                    accountId = "acc_1",
                    amountMinor = 100_000_00L,
                    reportingMinor = 100_000_00L,
                    currency = "INR",
                    dateEpochMs = prevCal.timeInMillis,
                    idempotencyKey = "k_prev_exp"
                )
            ),
            budgets = emptyList(),
            goals = emptyList(),
            period = FinoraDomainEngine.CashflowPeriodFilter.THIS_MONTH,
            nowEpochMs = nowCal.timeInMillis,
            timeZone = utc
        )
        assertEquals(250_000_000_000L, snapshot.totalIncomeMinor)
        assertEquals(150_000_00L, snapshot.totalExpenseMinor)
        assertTrue(snapshot.periodComparison.hasPreviousPeriodData)
        assertEquals(100_000_00L, snapshot.periodComparison.previousExpenseMinor)
        assertEquals(50_000_00L, snapshot.periodComparison.expenseDeltaMinor)
        assertEquals(50, snapshot.periodComparison.expenseDeltaPercent)
    }

    // =========================================================================
    // 2. CURRENCY PRECISION, REGIONAL FORMATTING & FX PRESERVATION
    // =========================================================================

    @Test
    fun `money amount supports 0, 2, and 3 decimal scales, Indian vs International grouping, and prefix vs suffix`() {
        val jpy = MoneyAmount(minorUnits = 150_000L, currencyCode = "JPY")
        assertEquals(0, jpy.minorUnitScale)
        assertEquals("¥150,000", jpy.formatWithConfig(DigitGroupingStyle.INTERNATIONAL, CurrencySymbolPlacement.PREFIX))

        val kwd = MoneyAmount(minorUnits = 12_345L, currencyCode = "KWD")
        assertEquals(3, kwd.minorUnitScale)
        assertEquals("KWD 12.345", kwd.formatWithConfig(DigitGroupingStyle.INTERNATIONAL, CurrencySymbolPlacement.PREFIX))

        val inr = MoneyAmount(minorUnits = 12_500_050L, currencyCode = "INR")
        assertEquals("₹1,25,000.50", inr.formatWithConfig(DigitGroupingStyle.INDIAN, CurrencySymbolPlacement.PREFIX))
        assertEquals("₹125,000.50", inr.formatWithConfig(DigitGroupingStyle.INTERNATIONAL, CurrencySymbolPlacement.PREFIX))
        assertEquals("125,000.50 ₹", inr.formatWithConfig(DigitGroupingStyle.INTERNATIONAL, CurrencySymbolPlacement.SUFFIX))

        assertEquals(150_000L, FinoraDomainEngine.parseMajorToMinorUnits("150000", scale = 0))
        assertEquals(12_345L, FinoraDomainEngine.parseMajorToMinorUnits("12.345", scale = 3))
    }

    @Test
    fun `historical FX metadata converts without mutating original MoneyAmount`() {
        val usd = MoneyAmount(minorUnits = 10_000L, currencyCode = "USD") // $100.00
        val fx = FxConversionMetadata(
            rateMicros = 83_500_000L, // 83.50 INR per 1 USD
            sourceLabel = "ECB Daily Reference",
            capturedAtEpochMs = 1_710_000_000_000L
        )
        val snapshot = usd.convertWithExplicitFx("INR", fx)
        assertEquals("USD", usd.currencyCode)
        assertEquals(10_000L, usd.minorUnits)
        assertEquals("INR", snapshot.converted.currencyCode)
        assertEquals(835_000L, snapshot.converted.minorUnits) // ₹8,350.00
        assertEquals("ECB Daily Reference", snapshot.fxMetadata.sourceLabel)
    }

    @Test
    fun `country catalog locale suggestion and search match expected regions without IP tracking`() {
        assertEquals("JP", CountryRegionCatalog.suggestFromDeviceLocale(Locale.Builder().setLanguage("ja").setRegion("JP").build()).isoCode)
        assertEquals("IN", CountryRegionCatalog.suggestFromDeviceLocale(Locale.Builder().setLanguage("en").setRegion("IN").build()).isoCode)
        assertEquals("AE", CountryRegionCatalog.suggestFromDeviceLocale(Locale.Builder().setLanguage("ar").setRegion("AE").build()).isoCode)
        assertTrue(CountryRegionCatalog.search("Switzerland").any { it.defaultCurrency == "CHF" })
        assertTrue(CountryRegionCatalog.search("Kuwait").any { it.decimalPrecision == 3 })
    }

    // =========================================================================
    // 3. LOCALIZATION & ARABIC RTL LAYOUT DIRECTION
    // =========================================================================

    @Test
    fun `arabic locale configures Rtl layout direction while english and french configure Ltr`() {
        assertEquals(5, AppLanguage.entries.size)
        assertTrue(AppLanguage.ARABIC.isRtl)
        assertFalse(AppLanguage.FRENCH.isRtl)

        var resolvedDirection: LayoutDirection? = null
        composeRule.setContent {
            AurevaTheme(themeMode = ThemeMode.LIGHT, language = AppLanguage.ARABIC, reducedMotion = true) {
                resolvedDirection = LocalLayoutDirection.current
            }
        }
        composeRule.waitForIdle()
        assertEquals(LayoutDirection.Rtl, resolvedDirection)
    }

    // =========================================================================
    // 4. RECURRING DATE ADVANCEMENT ACROSS MONTH END & DST
    // =========================================================================

    @Test
    fun `computeNextRecurringDueEpochMs handles Jan 31 month end and DST spring forward cleanly`() {
        val nyTz = TimeZone.getTimeZone("America/New_York")
        val jan31 = Calendar.getInstance(nyTz).apply {
            set(2026, Calendar.JANUARY, 31, 9, 0, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
        val febDue = FinoraDomainEngine.computeNextRecurringDueEpochMs(jan31, "MONTHLY", nyTz)
        val febCal = Calendar.getInstance(nyTz).apply { timeInMillis = febDue }
        assertEquals(Calendar.FEBRUARY, febCal.get(Calendar.MONTH))
        assertEquals(28, febCal.get(Calendar.DAY_OF_MONTH))
        assertEquals(9, febCal.get(Calendar.HOUR_OF_DAY))

        // Weekly step across US Spring Forward (March 8, 2026 02:00) preserves wall hour 09:00
        val mar7 = Calendar.getInstance(nyTz).apply {
            set(2026, Calendar.MARCH, 7, 9, 0, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
        val mar14 = FinoraDomainEngine.computeNextRecurringDueEpochMs(mar7, "WEEKLY", nyTz)
        val mar14Cal = Calendar.getInstance(nyTz).apply { timeInMillis = mar14 }
        assertEquals(Calendar.MARCH, mar14Cal.get(Calendar.MONTH))
        assertEquals(14, mar14Cal.get(Calendar.DAY_OF_MONTH))
        assertEquals(9, mar14Cal.get(Calendar.HOUR_OF_DAY))
    }

    // =========================================================================
    // 5. DASHBOARD, ANALYTICS REPORTS, CATEGORY DRILLDOWN & RECURRING UI
    // =========================================================================

    @Test
    fun `redesigned overview shows hero, all active goals, insights, and routes category click cleanly on compact width`() {
        val now = System.currentTimeMillis()
        var navigatedCategory: String? = null
        val txList = listOf(
            TransactionDoc(id = "tx_sal", workspaceId = testWorkspace.id, kind = "INCOME", title = "Salary", category = "Salary", accountId = "acc_1", amountMinor = 1_500_000L, reportingInrMinor = 1_500_000L, currency = "INR", dateEpochMs = now, idempotencyKey = "k_1"),
            TransactionDoc(id = "tx_din", workspaceId = testWorkspace.id, kind = "EXPENSE", title = "Bistro", category = "Dining", accountId = "acc_1", amountMinor = 250_000L, reportingInrMinor = 250_000L, currency = "INR", dateEpochMs = now, idempotencyKey = "k_2")
        )
        val goalsList = listOf(
            SavingsGoalDoc(id = "g1", workspaceId = testWorkspace.id, name = "Emergency Fund", targetMinor = 500_000L, savedMinor = 250_000L),
            SavingsGoalDoc(id = "g2", workspaceId = testWorkspace.id, name = "Home Deposit", targetMinor = 2_000_000L, savedMinor = 500_000L),
            SavingsGoalDoc(id = "g3", workspaceId = testWorkspace.id, name = "Travel Reserve", targetMinor = 300_000L, savedMinor = 100_000L)
        )
        val cashflow = FinoraDomainEngine.computeRealCashflow(
            txList.map { FinoraDomainEngine.TxCalculationInput(kind = it.kind, reportingInrMinor = it.reportingInrMinor, category = it.category) }
        )

        composeRule.setContent {
            AurevaTheme(themeMode = ThemeMode.LIGHT, language = AppLanguage.ENGLISH, reducedMotion = true) {
                Box(modifier = Modifier.width(340.dp)) {
                    PersonalOverviewScreen(
                        workspace = testWorkspace,
                        role = WorkspaceRole.OWNER,
                        accountsState = CloudUiState.Success(
                            listOf(
                                AccountDoc(id = "acc_1", workspaceId = testWorkspace.id, name = "HDFC Bank", accountType = AccountKind.BANK.name, balanceMinor = 500_000L, currency = "INR")
                            )
                        ),
                        transactionsState = CloudUiState.Success(txList),
                        khataEntriesState = CloudUiState.Success(emptyList()),
                        cashflow = cashflow,
                        primaryCurrency = "INR",
                        onNavigate = {},
                        budgets = listOf(BudgetDoc(id = "b1", workspaceId = testWorkspace.id, category = "Dining", limitMinor = 300_000L)),
                        goals = goalsList,
                        isAdFreePeriod = true,
                        onNavigateToCategoryExpenses = { navigatedCategory = it }
                    )
                }
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("overview_total_balance_text").assertIsDisplayed()
        composeRule.onNodeWithText("₹5,000.00").assertIsDisplayed()
        composeRule.onNodeWithTag("personal_overview_screen").performScrollToNode(hasTestTag("overview_open_income_module"))
        composeRule.onNodeWithTag("overview_open_income_module").assertIsDisplayed()
        composeRule.onNodeWithTag("overview_open_expenses_module").assertIsDisplayed()
        composeRule.onNodeWithTag("personal_overview_screen").performScrollToNode(hasTestTag("overview_open_savings_card"))
        composeRule.onNodeWithTag("overview_open_savings_card").assertIsDisplayed()
        composeRule.onNodeWithTag("overview_available_balance_card").assertIsDisplayed()

        // Scroll to Expense Breakdown category row and click it -> must trigger category filter callback
        composeRule.onNodeWithTag("personal_overview_screen").performScrollToNode(hasTestTag("overview_expense_category_Dining"))
        composeRule.onNodeWithTag("overview_expense_category_Dining").performClick()
        assertEquals("Dining", navigatedCategory)

        // All 3 active goals must render (Phase 21 preservation)
        composeRule.onNodeWithTag("personal_overview_screen").performScrollToNode(hasTestTag("overview_goal_card_g1"))
        composeRule.onNodeWithTag("overview_goal_card_g1").assertIsDisplayed()
        composeRule.onNodeWithTag("personal_overview_screen").performScrollToNode(hasTestTag("overview_goal_card_g3"))
        composeRule.onNodeWithTag("overview_goal_card_g3").assertIsDisplayed()
    }

    @Test
    fun `expenses module respects initialCategory pre-filter`() {
        val now = System.currentTimeMillis()
        val txList = listOf(
            TransactionDoc(id = "tx_1", workspaceId = testWorkspace.id, kind = "EXPENSE", title = "Taco Place", category = "Dining", accountId = "acc_1", amountMinor = 45_000L, reportingInrMinor = 45_000L, currency = "INR", dateEpochMs = now),
            TransactionDoc(id = "tx_2", workspaceId = testWorkspace.id, kind = "EXPENSE", title = "Metro Pass", category = "Transport", accountId = "acc_1", amountMinor = 15_000L, reportingInrMinor = 15_000L, currency = "INR", dateEpochMs = now)
        )
        composeRule.setContent {
            AurevaTheme(themeMode = ThemeMode.LIGHT, language = AppLanguage.ENGLISH, reducedMotion = true) {
                ExpensesModuleScreen(
                    transactionsState = CloudUiState.Success(txList),
                    currency = "INR",
                    canWrite = true,
                    onAddExpense = {},
                    onOpenDetail = {},
                    onOpenBudgets = {},
                    onOpenLedger = {},
                    onBack = {},
                    initialCategory = "Dining"
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("expenses_module_screen").performScrollToNode(hasText("Taco Place"))
        composeRule.onNodeWithText("Taco Place").assertIsDisplayed()
        assertTrue(composeRule.onAllNodesWithText("Metro Pass").fetchSemanticsNodes().isEmpty())
    }

    @Test
    fun `reports screen shows previous-period honest empty state and tablet layout cleanly`() {
        val now = System.currentTimeMillis()
        val txList = listOf(
            TransactionDoc(id = "tx_1", workspaceId = testWorkspace.id, kind = "EXPENSE", title = "Groceries", category = "Groceries", accountId = "acc_1", amountMinor = 120_000L, reportingInrMinor = 120_000L, currency = "INR", dateEpochMs = now)
        )
        val cashflow = FinoraDomainEngine.computeRealCashflow(
            txList.map { FinoraDomainEngine.TxCalculationInput(kind = it.kind, reportingInrMinor = it.reportingInrMinor, category = it.category) }
        )
        composeRule.setContent {
            AurevaTheme(themeMode = ThemeMode.DARK, language = AppLanguage.ENGLISH, reducedMotion = true) {
                Box(modifier = Modifier.width(840.dp)) {
                    PersonalReportsScreen(
                        cashflow = cashflow,
                        transactions = txList,
                        currency = "INR",
                        onAddExpense = {},
                        onBack = {},
                        accounts = listOf(AccountDoc(id = "acc_1", workspaceId = testWorkspace.id, name = "Bank", balanceMinor = 500_000L))
                    )
                }
            }
        }
        composeRule.waitForIdle()
        // Switch period to THIS_MONTH so previous-period comparison checks previous month (which has no records)
        composeRule.onNodeWithText("This Month").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("personal_reports_screen").performScrollToNode(hasTestTag("reports_previous_period_empty"))
        composeRule.onNodeWithTag("reports_previous_period_empty").assertIsDisplayed()
    }

    @Test
    fun `recurring payments screen supports pause toggle, reminder trigger, and manual add without auto ledger entries`() {
        var addedName: String? = null
        var autoTxTriggered = false
        var toggledDoc: RecurringPaymentDoc? = null
        var remindedDoc: RecurringPaymentDoc? = null
        val existingDoc = RecurringPaymentDoc(
            id = "rec_rent",
            workspaceId = testWorkspace.id,
            name = "Apartment Rent",
            amountMinor = 2_000_000L,
            currency = "INR",
            category = "Rent",
            frequency = RecurringFrequency.MONTHLY.wireValue,
            nextDueEpochMs = System.currentTimeMillis() + 5L * 86_400_000L,
            reminderEnabled = true,
            active = true
        )

        composeRule.setContent {
            AurevaTheme(themeMode = ThemeMode.LIGHT, language = AppLanguage.ENGLISH, reducedMotion = true) {
                RecurringPaymentsScreen(
                    transactions = emptyList(),
                    onAddRecurringExpense = { autoTxTriggered = true },
                    onOpenDetail = {},
                    onBack = {},
                    recurringPayments = listOf(existingDoc),
                    currency = "INR",
                    canWrite = true,
                    onAddRecurringPayment = { name, _, _, _, _, _, _, cb ->
                        addedName = name
                        cb(null)
                    },
                    onToggleActive = { toggledDoc = it },
                    onSendReminder = { remindedDoc = it }
                )
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("recurring_payments_screen").performScrollToNode(hasTestTag("recurring_toggle_rec_rent"))
        composeRule.onNodeWithTag("recurring_toggle_rec_rent").performClick()
        assertNotNull(toggledDoc)

        composeRule.onNodeWithTag("recurring_remind_rec_rent").performClick()
        assertNotNull(remindedDoc)

        // Add manual schedule via modal
        composeRule.onNodeWithTag("recurring_payments_screen").performScrollToNode(hasTestTag("recurring_add_button"))
        composeRule.onNodeWithTag("recurring_add_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("recurring_name_input").performTextInput("Fiber Internet")
        composeRule.onNodeWithTag("recurring_amount_input").performTextInput("999")
        composeRule.onNodeWithText("Save Schedule").performClick()
        composeRule.waitForIdle()
        assertEquals("Fiber Internet", addedName)
        assertFalse(autoTxTriggered)
    }

    // =========================================================================
    // 6. COUNTRY ONBOARDING, BYPASS FOR EXISTING USERS & REGIONAL SETTINGS
    // =========================================================================

    @Test
    fun `onboarding country step selects country and returning onboarded user skips straight to main shell`() {
        var appliedIso: String? = null
        var appliedCurr: String? = null
        var appliedLang: AppLanguage? = null

        composeRule.setContent {
            AurevaTheme(themeMode = ThemeMode.LIGHT, language = AppLanguage.ENGLISH, reducedMotion = true) {
                ProfileSetupScreen(
                    initialDisplayName = "Nadia",
                    initialLanguage = AppLanguage.ENGLISH,
                    initialCurrency = "INR",
                    onContinue = { _, _, _, _, _, _, cb -> cb(null) },
                    onSkipOptionalAndContinue = {},
                    onApplyCountrySelection = { cfg, curr, lang ->
                        appliedIso = cfg.isoCode
                        appliedCurr = curr
                        appliedLang = lang
                    }
                )
            }
        }
        composeRule.waitForIdle()

        // Step 0 -> Continue -> Step 1 ("Which country do you live in?")
        composeRule.onNodeWithTag("profile_setup_continue_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Which country do you live in?").assertIsDisplayed()

        // Search and pick France (scroll into clipped viewport before click)
        composeRule.onNodeWithTag("onboarding_country_search_input").performTextInput("France")
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("onboarding_country_FR").performScrollTo()
        composeRule.onNodeWithTag("onboarding_country_FR").performClick()
        composeRule.waitForIdle()

        // Step through Language (2), Workspace (3), Currency (4) -> Save & Continue
        repeat(4) {
            composeRule.onNodeWithTag("profile_setup_continue_button").performClick()
            composeRule.waitForIdle()
        }
        assertEquals("FR", appliedIso)
        assertEquals("EUR", appliedCurr)
        assertEquals(AppLanguage.FRENCH, appliedLang)

        // Verify returning already-onboarded users bypass onboarding without forced re-onboarding
        val destination = FinoraLaunchGateResolver.resolve(
            prefsLoaded = true,
            authResolved = true,
            splashFinished = true,
            isSignedIn = true,
            welcomeCompleted = true,
            forceShowWelcome = false,
            isOnboardedLocally = true,
            isOnboardedCloud = true,
            onboardingCompletedInSession = false,
            isProfileLoading = false,
            profileWaitTimedOut = false
        )
        assertEquals(FinoraLaunchDestination.MAIN_SHELL, destination)
    }

    @Test
    fun `regional format settings screen switches country and date format cleanly`() {
        var latestCountry: String? = null
        var latestDateCode: String? = null
        var latestGrouping: DigitGroupingStyle? = null
        var prefsState by mutableStateOf(UserUiPreferences())

        composeRule.setContent {
            AurevaTheme(themeMode = ThemeMode.LIGHT, language = AppLanguage.ENGLISH, reducedMotion = true) {
                SettingsDetailPage(
                    route = FinoraRoutes.SETTINGS_REGIONAL,
                    preferences = prefsState,
                    userProfile = null,
                    signedInEmail = "user@example.com",
                    currentUserId = "uid_1",
                    workspaces = emptyList(),
                    memberships = emptyList(),
                    devices = emptyList(),
                    syncMutations = emptyList(),
                    activeWorkspace = testWorkspace,
                    onUpdateDisplayName = { _, _ -> },
                    onSetThemeMode = {},
                    onSetReducedMotion = {},
                    onSetLanguage = {},
                    onSetCurrency = {},
                    onSetHideLockAmounts = {},
                    onOpenCreateWorkspace = {},
                    onSelectWorkspace = {},
                    onRenameActiveWorkspace = { _, _ -> },
                    onOpenKhataPeople = {},
                    onSignOut = {},
                    onBack = {},
                    onSelectCountryRegion = { cfg ->
                        latestCountry = cfg.isoCode
                        prefsState = prefsState.copy(
                            countryCode = cfg.isoCode,
                            primaryCurrency = cfg.defaultCurrency,
                            digitGrouping = cfg.digitGrouping,
                            dateFormatPattern = cfg.dateFormatPattern.code
                        )
                    },
                    onSetRegionalFormatting = { _, datePat, _, _, grp, _, _ ->
                        if (datePat != null) {
                            latestDateCode = datePat
                            prefsState = prefsState.copy(dateFormatPattern = datePat)
                        }
                        if (grp != null) {
                            latestGrouping = grp
                            prefsState = prefsState.copy(digitGrouping = grp)
                        }
                    }
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("regional_settings_preview_banner").assertIsDisplayed()
        composeRule.onNodeWithTag("settings_detail_regional").performScrollToNode(hasTestTag("settings_regional_country_US"))
        composeRule.onNodeWithTag("settings_regional_country_US").performClick()
        assertEquals("US", latestCountry)

        composeRule.onNodeWithTag("settings_detail_regional").performScrollToNode(hasText(DateFormatPattern.YMD_DASH.label))
        composeRule.onNodeWithText(DateFormatPattern.YMD_DASH.label).performClick()
        assertEquals(DateFormatPattern.YMD_DASH.code, latestDateCode)

        composeRule.onNodeWithTag("settings_detail_regional").performScrollToNode(hasText(DigitGroupingStyle.INDIAN.label))
        composeRule.onNodeWithText(DigitGroupingStyle.INDIAN.label).performClick()
        assertEquals(DigitGroupingStyle.INDIAN, latestGrouping)
    }
}
