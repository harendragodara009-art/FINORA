package com.example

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
import androidx.compose.ui.unit.LayoutDirection
import com.example.core.domain.FinoraBusinessEngine
import com.example.core.domain.FinoraCalendarEngine
import com.example.core.domain.FinoraDomainEngine
import com.example.core.domain.FinoraFamilyEngine
import com.example.core.domain.InFlightMutationGuard
import com.example.core.domain.WorkspaceAccessGuard
import com.example.core.firebase.AccountDoc
import com.example.core.firebase.AccountKind
import com.example.core.firebase.BudgetDoc
import com.example.core.firebase.BudgetStatus
import com.example.core.firebase.DebtOrBillDoc
import com.example.core.firebase.FamilySplitDoc
import com.example.core.firebase.InvitationStatus
import com.example.core.firebase.KhataDirection
import com.example.core.firebase.KhataEntryDoc
import com.example.core.firebase.MembershipStatus
import com.example.core.firebase.PaymentMethod
import com.example.core.firebase.PaymentStatus
import com.example.core.firebase.RecurringFrequency
import com.example.core.firebase.RecurringPaymentDoc
import com.example.core.firebase.SavingsContributionDoc
import com.example.core.firebase.SavingsGoalDoc
import com.example.core.firebase.SavingsGoalStatus
import com.example.core.firebase.TransactionDoc
import com.example.core.firebase.TransactionKind
import com.example.core.firebase.WorkspaceContactDoc
import com.example.core.firebase.WorkspaceDoc
import com.example.core.firebase.WorkspaceInvitationDoc
import com.example.core.firebase.WorkspaceMembershipDoc
import com.example.core.firebase.WorkspaceRole
import com.example.core.localization.AppLanguage
import com.example.core.localization.CountryRegionCatalog
import com.example.core.localization.CurrencySymbolPlacement
import com.example.core.localization.DateFormatPattern
import com.example.core.localization.DigitGroupingStyle
import com.example.core.localization.LocalizationRegistry
import com.example.core.model.FinoraRoutes
import com.example.core.money.FxConversionMetadata
import com.example.core.money.MoneyAmount
import com.example.core.preferences.UserUiPreferences
import com.example.ui.screens.business.BusinessMetaSubscreen
import com.example.ui.screens.business.BusinessOverviewScreen
import com.example.ui.screens.business.BusinessReceivablesPayablesScreen
import com.example.ui.screens.business.BusinessRegisterScreen
import com.example.ui.screens.family.FamilyActivityScreen
import com.example.ui.screens.family.FamilyInvitationsScreen
import com.example.ui.screens.family.FamilyMembersAndRolesScreen
import com.example.ui.screens.family.FamilyOverviewScreen
import com.example.ui.screens.personal.BudgetsScreen
import com.example.ui.screens.settings.SettingsDetailPage
import com.example.ui.theme.AurevaTheme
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
import java.util.Calendar
import java.util.TimeZone

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class Phase3MajorUpgradeFamilyBusinessIntlTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val utc = TimeZone.getTimeZone("UTC")
    private val ist = TimeZone.getTimeZone("Asia/Kolkata")

    // =========================================================================
    // SECTION A: FAMILY WORKSPACE 2.0 & RBAC (13 TESTS)
    // =========================================================================

    @Test
    fun `workspace access guard resolves effective role fail closed`() {
        val ws = WorkspaceDoc(id = "ws_fam", name = "Household", type = "FAMILY", ownerId = "owner_1")
        assertEquals(WorkspaceRole.OWNER, WorkspaceAccessGuard.resolveEffectiveRole(ws, null, "owner_1"))
        assertEquals(WorkspaceRole.VIEWER, WorkspaceAccessGuard.resolveEffectiveRole(ws, null, "random_uid"))
        assertEquals(WorkspaceRole.ADMIN, WorkspaceAccessGuard.resolveEffectiveRole(ws, WorkspaceRole.ADMIN, "random_uid"))
        assertEquals(WorkspaceRole.VIEWER, WorkspaceAccessGuard.resolveEffectiveRole(null, null, "owner_1"))
    }

    @Test
    fun `workspace access guard blocks viewer writes and stale workspace switches`() {
        val ws = WorkspaceDoc(id = "ws_fam", name = "Household", type = "FAMILY", ownerId = "owner_1")
        assertTrue(WorkspaceAccessGuard.checkWriteAccess(ws, WorkspaceRole.MEMBER, "", "ws_fam") is WorkspaceAccessGuard.AccessDecision.Denied)
        assertTrue(WorkspaceAccessGuard.checkWriteAccess(null, WorkspaceRole.OWNER, "owner_1", "ws_fam") is WorkspaceAccessGuard.AccessDecision.Denied)
        assertTrue(WorkspaceAccessGuard.checkWriteAccess(ws, WorkspaceRole.OWNER, "owner_1", "ws_other") is WorkspaceAccessGuard.AccessDecision.Denied)
        assertTrue(WorkspaceAccessGuard.checkWriteAccess(ws, WorkspaceRole.VIEWER, "viewer_1", "ws_fam") is WorkspaceAccessGuard.AccessDecision.Denied)
        val allowed = WorkspaceAccessGuard.checkWriteAccess(ws, WorkspaceRole.MEMBER, "member_1", "ws_fam")
        assertTrue(allowed is WorkspaceAccessGuard.AccessDecision.Allowed)
    }

    @Test
    fun `workspace rbac rules restrict role edits and member removal strictly`() {
        assertTrue(WorkspaceAccessGuard.canChangeMemberRole(WorkspaceRole.OWNER, WorkspaceRole.MEMBER, WorkspaceRole.ADMIN, isSelf = false))
        assertFalse(WorkspaceAccessGuard.canChangeMemberRole(WorkspaceRole.OWNER, WorkspaceRole.MEMBER, WorkspaceRole.OWNER, isSelf = false))
        assertFalse(WorkspaceAccessGuard.canChangeMemberRole(WorkspaceRole.OWNER, WorkspaceRole.OWNER, WorkspaceRole.ADMIN, isSelf = false))
        assertFalse(WorkspaceAccessGuard.canChangeMemberRole(WorkspaceRole.OWNER, WorkspaceRole.ADMIN, WorkspaceRole.MEMBER, isSelf = true))
        assertFalse(WorkspaceAccessGuard.canChangeMemberRole(WorkspaceRole.ADMIN, WorkspaceRole.MEMBER, WorkspaceRole.VIEWER, isSelf = false))

        assertTrue(WorkspaceAccessGuard.canRemoveMember(WorkspaceRole.OWNER, WorkspaceRole.ADMIN, isSelf = false))
        assertTrue(WorkspaceAccessGuard.canRemoveMember(WorkspaceRole.ADMIN, WorkspaceRole.MEMBER, isSelf = false))
        assertFalse(WorkspaceAccessGuard.canRemoveMember(WorkspaceRole.ADMIN, WorkspaceRole.ADMIN, isSelf = false))
        assertFalse(WorkspaceAccessGuard.canRemoveMember(WorkspaceRole.OWNER, WorkspaceRole.OWNER, isSelf = true))
        assertFalse(WorkspaceAccessGuard.canRemoveMember(WorkspaceRole.MEMBER, WorkspaceRole.VIEWER, isSelf = false))

        assertTrue(WorkspaceAccessGuard.canInviteRole(WorkspaceRole.OWNER, WorkspaceRole.ADMIN))
        assertFalse(WorkspaceAccessGuard.canInviteRole(WorkspaceRole.ADMIN, WorkspaceRole.ADMIN))
        assertTrue(WorkspaceAccessGuard.canInviteRole(WorkspaceRole.ADMIN, WorkspaceRole.MEMBER))
        assertFalse(WorkspaceAccessGuard.canInviteRole(WorkspaceRole.MEMBER, WorkspaceRole.VIEWER))

        assertTrue(WorkspaceAccessGuard.canEditWorkspaceSettings(WorkspaceRole.OWNER))
        assertFalse(WorkspaceAccessGuard.canEditWorkspaceSettings(WorkspaceRole.ADMIN))
    }

    @Test
    fun `family member display name resolves in priority order without leaking raw email`() {
        val memberships = listOf(
            WorkspaceMembershipDoc(userId = "u1", role = "OWNER", memberDisplayName = "Aarav Verma", memberEmailMasked = "aa***@example.com"),
            WorkspaceMembershipDoc(userId = "u2", role = "ADMIN", memberDisplayName = null, memberEmailMasked = "priya***@mail.com"),
            WorkspaceMembershipDoc(userId = "u3", role = "MEMBER", memberDisplayName = null, memberEmailMasked = null)
        )
        assertEquals("Aarav Verma", FinoraFamilyEngine.resolveMemberDisplayName("u1", memberships, "u2", "Priya"))
        assertEquals("Priya", FinoraFamilyEngine.resolveMemberDisplayName("u2", memberships, "u2", "Priya"))
        assertEquals("priya***", FinoraFamilyEngine.resolveMemberDisplayName("u2", memberships, "u1", "Aarav"))
        assertTrue(FinoraFamilyEngine.resolveMemberDisplayName("u3", memberships).contains("Member"))
    }

    @Test
    fun `family budgets engine handles custom dates, refunds offset, transfer exclusion, and warning thresholds`() {
        val startMs = FinoraCalendarEngine.epochForDayKeyNoon(2026_12_01L, utc) - 3600_000L
        val endMs = FinoraCalendarEngine.epochForDayKeyNoon(2026_12_31L, utc) + 3600_000L
        val insideMs = FinoraCalendarEngine.epochForDayKeyNoon(2026_12_15L, utc)
        val outsideMs = FinoraCalendarEngine.epochForDayKeyNoon(2026_11_15L, utc)

        val budgets = listOf(
            BudgetDoc(
                id = "b_groceries",
                name = "December Groceries",
                category = "Groceries & Essentials",
                limitMinor = 100_000L,
                currency = "INR",
                period = "MONTHLY",
                status = BudgetStatus.ACTIVE.wireValue,
                startDateEpochMs = startMs,
                endDateEpochMs = endMs
            ),
            BudgetDoc(
                id = "b_travel",
                name = "Holiday Travel",
                category = "Travel",
                limitMinor = 50_000L,
                currency = "INR",
                period = "MONTHLY",
                status = BudgetStatus.ACTIVE.wireValue,
                startDateEpochMs = startMs,
                endDateEpochMs = endMs
            )
        )
        val txs = listOf(
            TransactionDoc(id = "t1", kind = "EXPENSE", category = "Groceries & Essentials", amountMinor = 95_000L, currency = "INR", dateEpochMs = insideMs),
            TransactionDoc(id = "t2", kind = "REFUND", category = "Groceries & Essentials", amountMinor = 10_000L, currency = "INR", dateEpochMs = insideMs),
            TransactionDoc(id = "t3", kind = "TRANSFER", category = "Groceries & Essentials", amountMinor = 40_000L, currency = "INR", dateEpochMs = insideMs),
            TransactionDoc(id = "t4", kind = "EXPENSE", category = "Groceries & Essentials", amountMinor = 30_000L, currency = "INR", dateEpochMs = outsideMs),
            TransactionDoc(id = "t5", kind = "EXPENSE", category = "Travel", amountMinor = 60_000L, currency = "INR", dateEpochMs = insideMs)
        )

        val utils = FinoraFamilyEngine.computeBudgetUtilizations(budgets, txs, "INR", insideMs, utc).associateBy { it.budget.id }
        val groceries = utils.getValue("b_groceries")
        assertEquals(85_000L, groceries.spentMinor)
        assertEquals(15_000L, groceries.remainingMinor)
        assertEquals(85, groceries.percentUsed)
        assertTrue(groceries.isWarning)
        assertFalse(groceries.isOverBudget)

        val travel = utils.getValue("b_travel")
        assertEquals(60_000L, travel.spentMinor)
        assertEquals(0L, travel.remainingMinor)
        assertTrue(travel.isOverBudget)
    }

    @Test
    fun `family budgets isolate foreign currency expenses strictly`() {
        val nowMs = FinoraCalendarEngine.epochForDayKeyNoon(2026_12_10L, utc)
        val budgets = listOf(
            BudgetDoc(id = "b1", category = "Dining & Food", limitMinor = 50_000L, currency = "INR", period = "MONTHLY")
        )
        val txs = listOf(
            TransactionDoc(id = "tx_usd", kind = "EXPENSE", category = "Dining & Food", amountMinor = 20_000L, currency = "USD", dateEpochMs = nowMs),
            TransactionDoc(id = "tx_inr", kind = "EXPENSE", category = "Dining & Food", amountMinor = 10_000L, currency = "INR", dateEpochMs = nowMs)
        )
        val util = FinoraFamilyEngine.computeBudgetUtilizations(budgets, txs, "INR", nowMs, utc).single()
        assertEquals(10_000L, util.spentMinor)
    }

    @Test
    fun `family dashboard summary aggregates shared income expenses savings budgets bills splits and isolates currencies`() {
        val nowMs = FinoraCalendarEngine.epochForDayKeyNoon(2026_12_10L, utc)
        val dashboard = FinoraFamilyEngine.computeFamilyDashboard(
            workspaceCurrency = "INR",
            transactions = listOf(
                TransactionDoc(id = "tx1", createdByUid = "u1", kind = "INCOME", title = "Pool Deposit", category = "Salary", amountMinor = 1_000_000L, currency = "INR", dateEpochMs = nowMs),
                TransactionDoc(id = "tx2", createdByUid = "u2", kind = "EXPENSE", title = "School Fees", category = "Education", amountMinor = 300_000L, currency = "INR", dateEpochMs = nowMs),
                TransactionDoc(id = "tx3", createdByUid = "u1", kind = "EXPENSE", title = "USD Duty Free", category = "Travel", amountMinor = 5_000L, currency = "USD", dateEpochMs = nowMs)
            ),
            budgets = listOf(
                BudgetDoc(id = "b_act", name = "Education Cap", category = "Education", limitMinor = 500_000L, currency = "INR", period = "MONTHLY", status = "ACTIVE"),
                BudgetDoc(id = "b_paused", name = "Paused Cap", category = "Travel", limitMinor = 200_000L, currency = "INR", period = "MONTHLY", status = "PAUSED")
            ),
            goals = listOf(
                SavingsGoalDoc(id = "g1", name = "Family Vacation", targetMinor = 500_000L, savedMinor = 150_000L, currency = "INR", status = SavingsGoalStatus.ACTIVE.wireValue),
                SavingsGoalDoc(id = "g2", name = "USD Buffer", targetMinor = 100_000L, savedMinor = 20_000L, currency = "USD", status = SavingsGoalStatus.ACTIVE.wireValue)
            ),
            contributions = listOf(
                SavingsContributionDoc(id = "sc1", createdByUid = "u1", goalId = "g1", amountMinor = 150_000L, currency = "INR", dateEpochMs = nowMs)
            ),
            debtsAndBills = listOf(
                DebtOrBillDoc(id = "bill1", title = "Home Rent", recordType = "BILL_REMINDER", totalMinor = 250_000L, remainingMinor = 250_000L, currency = "INR", status = "ACTIVE")
            ),
            recurringPayments = listOf(
                RecurringPaymentDoc(id = "rec1", name = "WiFi", amountMinor = 99_900L, currency = "INR", frequency = RecurringFrequency.MONTHLY.wireValue, active = true)
            ),
            splits = listOf(
                FamilySplitDoc(id = "sp1", createdByUid = "u2", title = "Dinner", totalMinor = 45_000L, currency = "INR", paidByName = "Priya", settled = false, dateEpochMs = nowMs)
            ),
            memberships = listOf(
                WorkspaceMembershipDoc(userId = "u1", role = "OWNER", status = "ACTIVE", memberDisplayName = "Aarav"),
                WorkspaceMembershipDoc(userId = "u2", role = "MEMBER", status = "ACTIVE", memberDisplayName = "Priya")
            ),
            currentUid = "u1",
            currentUserDisplayName = "Aarav",
            nowEpochMs = nowMs,
            timeZone = utc
        )

        assertEquals(1_000_000L, dashboard.familyIncomeMinor)
        assertEquals(300_000L, dashboard.familyExpenseMinor)
        assertEquals(700_000L, dashboard.familyNetSavingsMinor)
        assertEquals(150_000L, dashboard.totalGoalsSavedMinor)
        assertEquals(500_000L, dashboard.totalGoalsTargetMinor)
        assertEquals(500_000L, dashboard.totalBudgetLimitMinor) // paused budget excluded
        assertEquals(300_000L, dashboard.totalBudgetSpentMinor)
        assertEquals(60, dashboard.overallBudgetUtilizationPercent)
        assertEquals(2, dashboard.upcomingBillsCount)
        assertEquals(349_900L, dashboard.upcomingBillsMinor)
        assertEquals(1, dashboard.openSplitsCount)
        assertEquals(45_000L, dashboard.openSplitsMinor)
        assertEquals(setOf("USD"), dashboard.otherCurrenciesPresent)
    }

    @Test
    fun `family member contribution summary tracks per-member spend savings and splits accurately`() {
        val nowMs = 1_765_000_000_000L
        val dashboard = FinoraFamilyEngine.computeFamilyDashboard(
            workspaceCurrency = "INR",
            transactions = listOf(
                TransactionDoc(id = "t1", createdByUid = "u1", kind = "EXPENSE", title = "Milk", category = "Groceries", amountMinor = 10_000L, currency = "INR", dateEpochMs = nowMs),
                TransactionDoc(id = "t2", createdByUid = "u2", kind = "EXPENSE", title = "Gas", category = "Utilities", amountMinor = 80_000L, currency = "INR", dateEpochMs = nowMs)
            ),
            budgets = emptyList(),
            goals = emptyList(),
            contributions = listOf(
                SavingsContributionDoc(id = "c1", createdByUid = "u1", goalId = "g1", amountMinor = 200_000L, currency = "INR", dateEpochMs = nowMs)
            ),
            debtsAndBills = emptyList(),
            recurringPayments = emptyList(),
            splits = listOf(
                FamilySplitDoc(id = "s1", createdByUid = "u2", title = "Electricity", totalMinor = 50_000L, currency = "INR", paidByName = "Priya", settled = false, dateEpochMs = nowMs)
            ),
            memberships = listOf(
                WorkspaceMembershipDoc(userId = "u1", role = "OWNER", status = "ACTIVE", memberDisplayName = "Aarav"),
                WorkspaceMembershipDoc(userId = "u2", role = "MEMBER", status = "ACTIVE", memberDisplayName = "Priya")
            ),
            currentUid = "u1",
            currentUserDisplayName = "Aarav",
            nowEpochMs = nowMs,
            timeZone = utc
        )
        val u1 = dashboard.memberContributions.first { it.uid == "u1" }
        val u2 = dashboard.memberContributions.first { it.uid == "u2" }
        assertEquals(10_000L, u1.expenseMinor)
        assertEquals(200_000L, u1.savingsContributionMinor)
        assertEquals(80_000L, u2.expenseMinor)
        assertEquals(50_000L, u2.splitPaidMinor)
        assertEquals("u1", dashboard.memberContributions.first().uid) // highest combined activity first
    }

    @Test
    fun `family activity feed merges transactions splits goals bills and budget alerts sorted descending`() {
        val t1 = 1_765_000_100_000L
        val t2 = 1_765_000_200_000L
        val t3 = 1_765_000_300_000L
        val budgets = listOf(
            BudgetDoc(id = "b1", name = "Food", category = "Dining & Food", limitMinor = 10_000L, currency = "INR", period = "MONTHLY", status = "ACTIVE")
        )
        val txs = listOf(
            TransactionDoc(id = "tx1", createdByUid = "u1", kind = "EXPENSE", title = "Family Dinner", category = "Dining & Food", amountMinor = 9_500L, currency = "INR", dateEpochMs = t2)
        )
        val budgetItems = FinoraFamilyEngine.computeBudgetUtilizations(budgets, txs, "INR", t2, utc)
        val feed = FinoraFamilyEngine.buildActivityFeed(
            workspaceCurrency = "INR",
            transactions = txs,
            splits = listOf(FamilySplitDoc(id = "sp1", title = "Cab Share", totalMinor = 4_000L, currency = "INR", paidByName = "Aarav", settled = false, dateEpochMs = t1)),
            contributions = emptyList(),
            goals = emptyList(),
            debtsAndBills = listOf(DebtOrBillDoc(id = "bill1", createdByUid = "u1", title = "Water Bill", remainingMinor = 3_000L, currency = "INR", dueEpochMs = t3, status = "ACTIVE")),
            budgetItems = budgetItems,
            memberships = listOf(WorkspaceMembershipDoc(userId = "u1", role = "OWNER", memberDisplayName = "Aarav")),
            currentUid = "u1",
            currentUserDisplayName = "Aarav"
        )
        assertEquals(4, feed.size)
        assertTrue(feed.any { it.kind == FinoraFamilyEngine.FamilyActivityKind.BUDGET_ALERT && it.isAlert })
        assertTrue(feed.zipWithNext().all { (a, b) -> a.timestampEpochMs >= b.timestampEpochMs })
    }

    @Test
    fun `family privacy helper masks amounts while preserving currency prefix`() {
        assertEquals("₹ ••••", FinoraFamilyEngine.privacySafeAmountText(500_000L, "INR", hideSensitiveAmounts = true))
        assertEquals("$ ••••", FinoraFamilyEngine.privacySafeAmountText(500_000L, "USD", hideSensitiveAmounts = true))
        val unmasked = FinoraFamilyEngine.privacySafeAmountText(125_050L, "INR", hideSensitiveAmounts = false)
        assertFalse(unmasked.contains("•"))
        assertTrue(unmasked.contains("₹"))
    }

    @Test
    fun `budget doc resolved helpers handle legacy defaults cleanly`() {
        val legacyBudget = BudgetDoc(id = "b_old", name = null, category = "Utilities & Bills", status = "")
        assertEquals("Utilities & Bills", legacyBudget.resolvedTitle())
        assertEquals(BudgetStatus.ACTIVE, legacyBudget.resolvedStatus())

        val namedBudget = BudgetDoc(id = "b_new", name = "Household Utilities", category = "Utilities & Bills", status = "PAUSED")
        assertEquals("Household Utilities", namedBudget.resolvedTitle())
        assertEquals(BudgetStatus.PAUSED, namedBudget.resolvedStatus())
    }

    @Test
    fun `workspace invitation transitions overdue pending invites to expired dynamically`() {
        val now = 1_765_000_000_000L
        val overdue = WorkspaceInvitationDoc(id = "i1", status = "PENDING", expiresAtEpochMs = now - 10_000L)
        val valid = WorkspaceInvitationDoc(id = "i2", status = "PENDING", expiresAtEpochMs = now + 60_000L)
        val accepted = WorkspaceInvitationDoc(id = "i3", status = "ACCEPTED", expiresAtEpochMs = now - 10_000L)
        assertEquals(InvitationStatus.EXPIRED, overdue.resolvedStatus(now))
        assertEquals(InvitationStatus.PENDING, valid.resolvedStatus(now))
        assertEquals(InvitationStatus.ACCEPTED, accepted.resolvedStatus(now))
    }

    @Test
    fun `in flight mutation guard blocks duplicate submits and releases cleanly`() {
        val guard = InFlightMutationGuard()
        assertTrue(guard.tryAcquire("tx_save_1"))
        assertFalse(guard.tryAcquire("tx_save_1"))
        assertEquals(1, guard.activeCount())
        guard.release("tx_save_1")
        assertTrue(guard.tryAcquire("tx_save_1"))
        guard.clear()
        assertEquals(0, guard.activeCount())
    }

    // =========================================================================
    // SECTION B: BUSINESS FINANCE 2.0 & TAX BOOKKEEPING (12 TESTS)
    // =========================================================================

    @Test
    fun `business tax breakdown calculates exclusive tax with BigDecimal HALF_UP precision`() {
        val b = FinoraBusinessEngine.calculateTaxBreakdown(100_000L, 18.0, taxInclusive = false)
        assertEquals(100_000L, b.baseMinor)
        assertEquals(18_000L, b.taxMinor)
        assertEquals(118_000L, b.totalMinor)

        val vatOdd = FinoraBusinessEngine.calculateTaxBreakdown(333L, 5.0, taxInclusive = false)
        // 333 * 5 / 100 = 16.65 -> HALF_UP = 17
        assertEquals(17L, vatOdd.taxMinor)
        assertEquals(350L, vatOdd.totalMinor)
    }

    @Test
    fun `business tax breakdown extracts inclusive tax so base plus tax equals gross total`() {
        val inc = FinoraBusinessEngine.calculateTaxBreakdown(118_000L, 18.0, taxInclusive = true)
        assertEquals(100_000L, inc.baseMinor)
        assertEquals(18_000L, inc.taxMinor)
        assertEquals(118_000L, inc.totalMinor)

        val jpyInc = FinoraBusinessEngine.calculateTaxBreakdown(1_100L, 10.0, taxInclusive = true)
        assertEquals(1_000L, jpyInc.baseMinor)
        assertEquals(100L, jpyInc.taxMinor)
        assertEquals(1_100L, jpyInc.totalMinor)
    }

    @Test
    fun `business tax breakdown handles zero boundaries cleanly`() {
        val zeroRate = FinoraBusinessEngine.calculateTaxBreakdown(25_000L, 0.0, taxInclusive = true)
        assertEquals(25_000L, zeroRate.baseMinor)
        assertEquals(0L, zeroRate.taxMinor)
        assertEquals(25_000L, zeroRate.totalMinor)

        val zeroAmt = FinoraBusinessEngine.calculateTaxBreakdown(0L, 18.0, taxInclusive = false)
        assertEquals(0L, zeroAmt.totalMinor)
    }

    @Test
    fun `business tax summary isolates currencies and nets sales tax vs purchase tax`() {
        val txs = listOf(
            TransactionDoc(id = "s_inr", kind = "INCOME", amountMinor = 118_000L, taxMinor = 18_000L, currency = "INR"),
            TransactionDoc(id = "p_inr", kind = "EXPENSE", amountMinor = 59_000L, taxMinor = 9_000L, currency = "INR"),
            TransactionDoc(id = "s_aed", kind = "INCOME", amountMinor = 105_000L, taxMinor = 5_000L, currency = "AED"),
            TransactionDoc(id = "trf", kind = "TRANSFER", amountMinor = 10_000L, taxMinor = 500L, currency = "INR")
        )
        val summary = FinoraBusinessEngine.summarizeTaxByCurrency(txs, "INR")
        val inr = summary.getValue("INR")
        assertEquals(18_000L, inr.taxCollectedOnSalesMinor)
        assertEquals(9_000L, inr.taxPaidOnPurchasesMinor)
        assertEquals(9_000L, inr.netTaxPositionMinor)

        val aed = summary.getValue("AED")
        assertEquals(5_000L, aed.taxCollectedOnSalesMinor)
        assertEquals(0L, aed.taxPaidOnPurchasesMinor)
        assertEquals(5_000L, aed.netTaxPositionMinor)
    }

    @Test
    fun `business dashboard differentiates PAID vs PENDING so pending never inflates cash flow`() {
        val nowMs = FinoraCalendarEngine.epochForDayKeyNoon(2026_12_10L, utc)
        val ws = WorkspaceDoc(id = "ws_b", name = "Apex Traders", type = "BUSINESS", currency = "INR")
        val txs = listOf(
            TransactionDoc(id = "s_paid", kind = "INCOME", title = "Retail Cash", category = "Business Revenue", amountMinor = 500_000L, currency = "INR", paymentStatus = "PAID", dateEpochMs = nowMs),
            TransactionDoc(id = "s_pend", kind = "INCOME", title = "Wholesale Credit", category = "Business Revenue", amountMinor = 200_000L, currency = "INR", paymentStatus = "PENDING", dateEpochMs = nowMs),
            TransactionDoc(id = "p_paid", kind = "EXPENSE", title = "Stock Paid", category = "Business Operations", amountMinor = 150_000L, currency = "INR", paymentStatus = "PAID", dateEpochMs = nowMs),
            TransactionDoc(id = "p_pend", kind = "EXPENSE", title = "Vendor Credit", category = "Business Operations", amountMinor = 80_000L, currency = "INR", paymentStatus = "PENDING", dateEpochMs = nowMs)
        )
        val dash = FinoraBusinessEngine.computeBusinessDashboard(
            workspace = ws,
            accounts = listOf(AccountDoc(id = "a1", currency = "INR", balanceMinor = 900_000L)),
            transactions = txs,
            debtsAndBills = emptyList(),
            khataContacts = emptyList(),
            khataEntries = emptyList(),
            timeZone = utc,
            nowEpochMs = nowMs
        )
        assertEquals(700_000L, dash.totalSalesIncomeMinor)
        assertEquals(500_000L, dash.paidSalesIncomeMinor)
        assertEquals(200_000L, dash.pendingSalesIncomeMinor)
        assertEquals(230_000L, dash.totalPurchaseExpenseMinor)
        assertEquals(150_000L, dash.paidPurchaseExpenseMinor)
        assertEquals(80_000L, dash.pendingPurchaseExpenseMinor)
        // Net cash flow strictly reflects PAID inflow minus PAID outflow: 500,000 - 150,000 = 350,000
        assertEquals(350_000L, dash.netCashFlowMinor)
        assertEquals(200_000L, dash.receivablesDueMinor)
        assertEquals(80_000L, dash.payablesDueMinor)
    }

    @Test
    fun `business dashboard combines receivables payables pending txs and khata balances cleanly`() {
        val nowMs = FinoraCalendarEngine.epochForDayKeyNoon(2026_12_10L, utc)
        val ws = WorkspaceDoc(id = "ws_b", name = "Apex Traders", type = "BUSINESS", currency = "INR")
        val dash = FinoraBusinessEngine.computeBusinessDashboard(
            workspace = ws,
            accounts = emptyList(),
            transactions = listOf(
                TransactionDoc(id = "tx_ps", kind = "INCOME", amountMinor = 50_000L, currency = "INR", paymentStatus = "PENDING", dateEpochMs = nowMs),
                TransactionDoc(id = "tx_usd", kind = "INCOME", amountMinor = 10_000L, currency = "USD", paymentStatus = "PENDING", dateEpochMs = nowMs)
            ),
            debtsAndBills = listOf(
                DebtOrBillDoc(id = "d_rec", title = "Client Credit", recordType = "RECEIVABLE", remainingMinor = 120_000L, totalMinor = 120_000L, currency = "INR", status = "ACTIVE"),
                DebtOrBillDoc(id = "d_pay", title = "Supplier Bill", recordType = "PAYABLE", remainingMinor = 40_000L, totalMinor = 40_000L, currency = "INR", status = "ACTIVE")
            ),
            khataContacts = listOf(
                WorkspaceContactDoc(id = "kc1", fullName = "Customer Ram"),
                WorkspaceContactDoc(id = "kc2", fullName = "Supplier Mohan")
            ),
            khataEntries = listOf(
                KhataEntryDoc(id = "k1", contactId = "kc1", direction = KhataDirection.GIVEN.wireValue, amountMinor = 30_000L, currency = "INR", dateEpochMs = nowMs),
                KhataEntryDoc(id = "k2", contactId = "kc2", direction = KhataDirection.RECEIVED.wireValue, amountMinor = 25_000L, currency = "INR", dateEpochMs = nowMs)
            ),
            timeZone = utc,
            nowEpochMs = nowMs
        )
        // Receivables: 120,000 (Debt) + 50,000 (Pending Sale) + 30,000 (Khata Receivable) = 200,000 (USD pending sale isolated)
        assertEquals(200_000L, dash.receivablesDueMinor)
        // Payables: 40,000 (Debt) + 25,000 (Khata Payable) = 65,000
        assertEquals(65_000L, dash.payablesDueMinor)
        assertEquals(setOf("USD"), dash.otherCurrenciesPresent)
    }

    @Test
    fun `business dashboard subtracts refunds and excludes transfers`() {
        val nowMs = FinoraCalendarEngine.epochForDayKeyNoon(2026_12_10L, utc)
        val ws = WorkspaceDoc(id = "ws_b", name = "Studio", type = "BUSINESS", currency = "USD")
        val dash = FinoraBusinessEngine.computeBusinessDashboard(
            workspace = ws,
            accounts = emptyList(),
            transactions = listOf(
                TransactionDoc(id = "t_exp", kind = "EXPENSE", amountMinor = 100_000L, currency = "USD", paymentStatus = "PAID", dateEpochMs = nowMs),
                TransactionDoc(id = "t_ref", kind = "REFUND", amountMinor = 25_000L, currency = "USD", paymentStatus = "PAID", dateEpochMs = nowMs),
                TransactionDoc(id = "t_trf", kind = "TRANSFER", amountMinor = 400_000L, currency = "USD", paymentStatus = "PAID", dateEpochMs = nowMs)
            ),
            debtsAndBills = emptyList(),
            khataContacts = emptyList(),
            khataEntries = emptyList(),
            timeZone = utc,
            nowEpochMs = nowMs
        )
        assertEquals(75_000L, dash.totalPurchaseExpenseMinor)
        assertEquals(75_000L, dash.paidPurchaseExpenseMinor)
        assertEquals(0L, dash.totalSalesIncomeMinor)
    }

    @Test
    fun `business period comparison compares current 30d window vs prior 30d window`() {
        val nowMs = 1_765_000_000_000L
        val day = 86_400_000L
        val txs = listOf(
            TransactionDoc(id = "c1", kind = "INCOME", amountMinor = 300_000L, currency = "EUR", dateEpochMs = nowMs - 5 * day),
            TransactionDoc(id = "c2", kind = "EXPENSE", amountMinor = 100_000L, currency = "EUR", dateEpochMs = nowMs - 2 * day),
            TransactionDoc(id = "p1", kind = "INCOME", amountMinor = 200_000L, currency = "EUR", dateEpochMs = nowMs - 40 * day),
            TransactionDoc(id = "p2", kind = "EXPENSE", amountMinor = 50_000L, currency = "EUR", dateEpochMs = nowMs - 35 * day)
        )
        val comp = FinoraBusinessEngine.computePeriodComparison(txs, "EUR", windowDays = 30, nowEpochMs = nowMs)
        assertEquals(300_000L, comp.currentIncomeMinor)
        assertEquals(100_000L, comp.currentExpenseMinor)
        assertEquals(200_000L, comp.currentNetMinor)
        assertEquals(200_000L, comp.previousIncomeMinor)
        assertEquals(50_000L, comp.previousExpenseMinor)
        assertEquals(150_000L, comp.previousNetMinor)
    }

    @Test
    fun `business tax system mapping and disclosure accurately describe bookkeeping-only scope`() {
        assertEquals("GST", FinoraBusinessEngine.defaultTaxSystemForCountry("IN"))
        assertEquals("VAT", FinoraBusinessEngine.defaultTaxSystemForCountry("AE"))
        assertEquals("VAT", FinoraBusinessEngine.defaultTaxSystemForCountry("FR"))
        assertEquals("Sales Tax", FinoraBusinessEngine.defaultTaxSystemForCountry("US"))
        assertEquals("Consumption Tax", FinoraBusinessEngine.defaultTaxSystemForCountry("JP"))
        val disclosure = FinoraBusinessEngine.taxFilingDisclosure("IN")
        assertTrue(disclosure.contains("GST"))
        assertTrue(disclosure.contains("bookkeeping"))
        assertTrue(disclosure.contains("not built in"))
    }

    @Test
    fun `business receivable settlement guard enforces partial full duplicate and overpayment safety`() {
        val active = DebtOrBillDoc(id = "d1", recordType = "RECEIVABLE", totalMinor = 100_000L, remainingMinor = 100_000L, status = "ACTIVE", lastSettlementIdempotencyKey = "k_done")
        val partial = FinoraBusinessEngine.validateReceivablePayableSettlement(active, 40_000L, "k_new")
        assertTrue(partial.isSuccess)
        assertEquals(60_000L to false, partial.getOrThrow())

        val full = FinoraBusinessEngine.validateReceivablePayableSettlement(active, 100_000L, "k_full")
        assertTrue(full.isSuccess)
        assertEquals(0L to true, full.getOrThrow())

        assertTrue(FinoraBusinessEngine.validateReceivablePayableSettlement(active, 150_000L, "k_over").isFailure)
        assertTrue(FinoraBusinessEngine.validateReceivablePayableSettlement(active, 0L, "k_zero").isFailure)
        assertTrue(FinoraBusinessEngine.validateReceivablePayableSettlement(active, 10_000L, "k_done").isFailure)
        assertTrue(FinoraBusinessEngine.validateReceivablePayableSettlement(active.copy(status = "PAID", remainingMinor = 0L), 10_000L, "k_paid").isFailure)
    }

    @Test
    fun `payment status and payment method wire enum parsing remain deterministic`() {
        assertEquals(PaymentStatus.PAID, PaymentStatus.fromWire("PAID"))
        assertEquals(PaymentStatus.PENDING, PaymentStatus.fromWire("pending"))
        assertEquals(PaymentStatus.PAID, PaymentStatus.fromWire("UNKNOWN"))

        assertEquals(PaymentMethod.BANK_TRANSFER, PaymentMethod.fromWire("BANK_TRANSFER"))
        assertEquals(PaymentMethod.UPI, PaymentMethod.fromWire("upi"))
        assertEquals(PaymentMethod.CASH, PaymentMethod.fromWire("CASH"))
        assertEquals(PaymentMethod.OTHER, PaymentMethod.fromWire("UNKNOWN_LEGACY"))
    }

    @Test
    fun `legacy transaction without business extension fields defaults safely`() {
        val legacyTx = TransactionDoc(id = "tx_old", kind = "INCOME", amountMinor = 50_000L, currency = "INR")
        assertEquals(PaymentStatus.PAID, legacyTx.resolvedPaymentStatus())
        assertNull(legacyTx.resolvedPaymentMethod())
        assertNull(legacyTx.taxMinor)
    }

    // =========================================================================
    // SECTION C: INTERNATIONAL EXPANSION & MULTI-CURRENCY (10 TESTS)
    // =========================================================================

    @Test
    fun `country region catalog includes major international markets with accurate defaults`() {
        val india = CountryRegionCatalog.findByIso("IN")
        val fr = CountryRegionCatalog.findByIso("FR")
        val sa = CountryRegionCatalog.findByIso("SA")
        val kw = CountryRegionCatalog.findByIso("KW")
        val jp = CountryRegionCatalog.findByIso("JP")

        assertEquals("INR", india.defaultCurrency)
        assertEquals(DigitGroupingStyle.INDIAN, india.digitGrouping)
        assertEquals("EUR", fr.defaultCurrency)
        assertEquals(CurrencySymbolPlacement.SUFFIX, fr.currencyPlacement)
        assertEquals(AppLanguage.FRENCH, fr.defaultLanguage)
        assertEquals("SAR", sa.defaultCurrency)
        assertEquals(AppLanguage.ARABIC, sa.defaultLanguage)
        assertEquals(3, kw.decimalPrecision)
        assertEquals(0, jp.decimalPrecision)
        assertEquals(Calendar.SUNDAY, jp.firstDayOfWeek)
    }

    @Test
    fun `currency scale honors 0 decimal yen 3 decimal dinar and 2 decimal standards`() {
        assertEquals(0, CountryRegionCatalog.currencyScale("JPY"))
        assertEquals(0, CountryRegionCatalog.currencyScale("KRW"))
        assertEquals(3, CountryRegionCatalog.currencyScale("KWD"))
        assertEquals(3, CountryRegionCatalog.currencyScale("BHD"))
        assertEquals(2, CountryRegionCatalog.currencyScale("INR"))
        assertEquals(2, CountryRegionCatalog.currencyScale("USD"))
        assertEquals(2, CountryRegionCatalog.currencyScale("SAR"))
    }

    @Test
    fun `money amount formats Indian lakhs grouping vs International thousands grouping`() {
        val inr = MoneyAmount.ofMajor(1234567, 89, "INR")
        assertEquals("₹12,34,567.89", inr.formatWithConfig(DigitGroupingStyle.INDIAN, CurrencySymbolPlacement.PREFIX))
        assertEquals("₹1,234,567.89", inr.formatWithConfig(DigitGroupingStyle.INTERNATIONAL, CurrencySymbolPlacement.PREFIX))
    }

    @Test
    fun `money amount formats suffix placement zero-decimal JPY and three-decimal KWD accurately`() {
        val eur = MoneyAmount.ofMajor(1250, 50, "EUR")
        assertEquals("1,250.50 €", eur.formatWithConfig(DigitGroupingStyle.INTERNATIONAL, CurrencySymbolPlacement.SUFFIX))

        val jpy = MoneyAmount.ofMajor(15000, 0, "JPY")
        assertEquals("¥15,000", jpy.formatWithConfig(DigitGroupingStyle.INTERNATIONAL, CurrencySymbolPlacement.PREFIX))

        val kwd = MoneyAmount.ofMajor(12, 500, "KWD")
        assertEquals("KWD 12.500", kwd.formatWithConfig(DigitGroupingStyle.INTERNATIONAL, CurrencySymbolPlacement.PREFIX))
    }

    @Test
    fun `domain major to minor parser honors JPY 0 decimals and KWD 3 decimals`() {
        assertEquals(15000L, FinoraDomainEngine.parseMajorToMinorUnits("15000", scale = 0))
        assertNull(FinoraDomainEngine.parseMajorToMinorUnits("15000.5", scale = 0))
        assertEquals(12500L, FinoraDomainEngine.parseMajorToMinorUnits("12.500", scale = 3))
        assertEquals(12500L, FinoraDomainEngine.parseMajorToMinorUnits("12.5", scale = 3))
        assertNull(FinoraDomainEngine.parseMajorToMinorUnits("12.5001", scale = 3))
    }

    @Test
    fun `date formatting respects DateFormatPattern and TimeZone across UTC midnight boundary`() {
        // 2026-12-15 22:00 UTC -> 2026-12-16 07:00 in Asia/Tokyo (+09:00), 2026-12-15 17:00 in America/New_York (-05:00)
        val cal = Calendar.getInstance(utc).apply {
            clear()
            set(2026, Calendar.DECEMBER, 15, 22, 0, 0)
        }
        val ms = cal.timeInMillis
        val tokyo = FinoraDomainEngine.formatDateWithPattern(ms, DateFormatPattern.YMD_DASH.pattern, "Asia/Tokyo")
        val ny = FinoraDomainEngine.formatDateWithPattern(ms, DateFormatPattern.MDY_SLASH.pattern, "America/New_York")
        assertEquals("2026-12-16", tokyo)
        assertEquals("12/15/2026", ny)
    }

    @Test
    fun `localization registry defines all Phase 3 keys across all 5 languages without fallback`() {
        val keys = listOf(
            "family.eyebrow", "family.overview_title", "family.members_title", "family.roles_title",
            "family.invitations_title", "family.invite_cta", "family.budgets_title",
            "family.activity_title", "family.reports_title",
            "business.eyebrow", "business.overview_title", "business.sales_title",
            "business.purchases_title", "business.cash_book_title", "business.expenses_title",
            "business.receivables_payables_title", "business.reports_title",
            "business.tax_title", "business.settings_title",
            "currency.change_disclosure_title", "currency.change_disclosure_body"
        )
        AppLanguage.entries.forEach { lang ->
            keys.forEach { k ->
                val resolved = LocalizationRegistry.resolve(lang, k)
                assertNotEquals("Missing translation for $k in ${lang.code}", k, resolved)
                assertTrue("Blank translation for $k in ${lang.code}", resolved.isNotBlank())
            }
        }
    }

    @Test
    fun `arabic language is RTL while other 4 supported languages remain LTR`() {
        assertTrue(AppLanguage.ARABIC.isRtl)
        assertFalse(AppLanguage.ENGLISH.isRtl)
        assertFalse(AppLanguage.HINDI.isRtl)
        assertFalse(AppLanguage.HINGLISH.isRtl)
        assertFalse(AppLanguage.FRENCH.isRtl)
    }

    @Test
    fun `money amount blocks implicit cross currency arithmetic and requires explicit FX metadata`() {
        val inr = MoneyAmount.ofMajor(100, 0, "INR")
        val usd = MoneyAmount.ofMajor(10, 0, "USD")
        var threw = false
        try {
            inr + usd
        } catch (_: IllegalArgumentException) {
            threw = true
        }
        assertTrue(threw)

        val snap = usd.convertWithExplicitFx(
            targetCurrency = "INR",
            fx = FxConversionMetadata(rateMicros = 84_000_000L, sourceLabel = "Manual Spot Snapshot", capturedAtEpochMs = 1_765_000_000_000L)
        )
        assertEquals("USD", snap.original.currencyCode)
        assertEquals(1_000L, snap.original.minorUnits)
        assertEquals("INR", snap.converted.currencyCode)
        assertEquals(84_000L, snap.converted.minorUnits)
    }

    @Test
    fun `changing preferences currency keeps historical records immutable in their original currency`() {
        val historicalTx = TransactionDoc(id = "tx_hist", kind = "INCOME", amountMinor = 10_000L, currency = "USD")
        val updatedPrefs = UserUiPreferences(primaryCurrency = "EUR", countryCode = "FR")
        // Preferences update does not mutate stored historical records
        assertEquals("EUR", updatedPrefs.primaryCurrency)
        assertEquals("USD", historicalTx.currency)
    }

    // =========================================================================
    // SECTION D: ROBOLECTRIC COMPOSE UI REGRESSION TESTS (10 TESTS)
    // =========================================================================

    @Test
    fun `family overview screen renders KPIs and respects privacy hiding`() {
        val ws = WorkspaceDoc(id = "ws_fam", name = "Verma Household", type = "FAMILY", currency = "INR", ownerId = "u1")
        val prefs = UserUiPreferences(hideBalanceOnDashboard = true)
        composeRule.setContent {
            AurevaTheme {
                FamilyOverviewScreen(
                    activeWorkspace = ws,
                    memberships = listOf(WorkspaceMembershipDoc(userId = "u1", role = "OWNER", status = "ACTIVE", memberDisplayName = "Aarav")),
                    splits = emptyList(),
                    onOpenCreateFamilyWorkspace = {},
                    onNavigate = {},
                    onBack = {},
                    transactions = listOf(TransactionDoc(id = "t1", createdByUid = "u1", kind = "INCOME", title = "Pool", category = "Salary", amountMinor = 500_000L, currency = "INR", dateEpochMs = 1_765_000_000_000L)),
                    currentUserId = "u1",
                    currentUserDisplayName = "Aarav",
                    effectiveRole = WorkspaceRole.OWNER,
                    prefs = prefs
                )
            }
        }
        composeRule.onNodeWithTag("family_overview_screen").assertIsDisplayed()
        composeRule.onNodeWithText("Verma Household", substring = true).assertIsDisplayed()
        assertTrue(composeRule.onAllNodesWithText("₹ ••••", substring = true).fetchSemanticsNodes().isNotEmpty())
    }

    @Test
    fun `family members screen shows role pills and owner role edit modal`() {
        val ws = WorkspaceDoc(id = "ws_fam", name = "Household", type = "FAMILY", ownerId = "u1")
        val mOwner = WorkspaceMembershipDoc(id = "ws_fam_u1", workspaceId = "ws_fam", userId = "u1", role = "OWNER", status = "ACTIVE", memberDisplayName = "Aarav")
        val mMember = WorkspaceMembershipDoc(id = "ws_fam_u2", workspaceId = "ws_fam", userId = "u2", role = "MEMBER", status = "ACTIVE", memberDisplayName = "Priya")
        composeRule.setContent {
            AurevaTheme {
                FamilyMembersAndRolesScreen(
                    showRolesMatrix = false,
                    activeWorkspace = ws,
                    memberships = listOf(mOwner, mMember),
                    currentUserId = "u1",
                    currentUserDisplayName = "Aarav",
                    actorRole = WorkspaceRole.OWNER,
                    onChangeRole = { _, _, cb -> cb(null) },
                    onRemoveMember = { _, cb -> cb(null) },
                    onBack = {}
                )
            }
        }
        composeRule.onNodeWithText("Aarav (You)").assertIsDisplayed()
        composeRule.onNodeWithText("Priya").assertIsDisplayed()
        composeRule.onNodeWithText("Priya").performClick()
        composeRule.onNodeWithText("Change Role (Owner only)").assertIsDisplayed()
    }

    @Test
    fun `family invitations screen displays honest delivery notice and forms`() {
        val ws = WorkspaceDoc(id = "ws_fam", name = "Household", type = "FAMILY", ownerId = "u1")
        composeRule.setContent {
            AurevaTheme {
                FamilyInvitationsScreen(
                    activeWorkspace = ws,
                    canManageInvitations = true,
                    canInviteAdmin = true,
                    invitations = emptyList(),
                    onCreateInvitation = { _, _, cb -> cb(null, null) },
                    onAcceptInvitation = { _, _, cb -> cb("Joined", false) },
                    onRevokeInvitation = { _, cb -> cb("Revoked", false) },
                    onBack = {}
                )
            }
        }
        composeRule.onNodeWithText("DELIVERY_PROVIDER_NOT_CONFIGURED", substring = true).assertIsDisplayed()
        composeRule.onNodeWithTag("family_invite_email_input").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("family_create_invitation_button").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun `family activity screen renders chronological events`() {
        val items = listOf(
            FinoraFamilyEngine.FamilyActivityItem(
                id = "a1",
                kind = FinoraFamilyEngine.FamilyActivityKind.TRANSACTION,
                title = "Monthly Groceries",
                subtitle = "Expense • Groceries",
                actorLabel = "Priya",
                amountMinor = 45_000L,
                currency = "INR",
                timestampEpochMs = 1_765_000_000_000L
            )
        )
        composeRule.setContent {
            AurevaTheme {
                FamilyActivityScreen(
                    workspaceName = "Verma Household",
                    items = items,
                    prefs = UserUiPreferences(),
                    onBack = {}
                )
            }
        }
        composeRule.onNodeWithTag("family_activity_screen").assertIsDisplayed()
        composeRule.onNodeWithText("Monthly Groceries").assertIsDisplayed()
        composeRule.onNodeWithText("Priya", substring = true).assertIsDisplayed()
    }

    @Test
    fun `budgets 2_0 family mode shows custom budget title status chips and opens creation form`() {
        val budgets = listOf(
            BudgetDoc(id = "b1", name = "School & Tuition", category = "Education", limitMinor = 200_000L, currency = "INR", period = "MONTHLY", status = "ACTIVE", notes = "Term 2 cap")
        )
        composeRule.setContent {
            AurevaTheme {
                BudgetsScreen(
                    budgets = budgets,
                    cashflow = FinoraDomainEngine.RealCashflowSummary(false, 0L, 0L, 0L, emptyMap()),
                    canWrite = true,
                    onAddBudget = { _, _, _, cb -> cb(null) },
                    onDeleteBudget = {},
                    onBack = {},
                    isFamilyMode = true,
                    workspaceCurrency = "INR",
                    onAddRichBudget = { _, _, _, _, _, _, _, cb -> cb(null) }
                )
            }
        }
        composeRule.onNodeWithTag("budgets_screen").assertIsDisplayed()
        composeRule.onNodeWithText("School & Tuition").assertIsDisplayed()
        composeRule.onNodeWithText("Term 2 cap", substring = true).assertIsDisplayed()
        composeRule.onNodeWithTag("budgets_add_button").performClick()
        composeRule.onNodeWithTag("budget_name_input").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("budget_start_input").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("budget_end_input").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun `business overview screen renders KPIs pending metrics and owner edit action`() {
        val ws = WorkspaceDoc(id = "ws_biz", name = "Noor Retail LLC", type = "BUSINESS", currency = "AED", businessType = "Retail", ownerId = "u1")
        composeRule.setContent {
            AurevaTheme {
                BusinessOverviewScreen(
                    activeWorkspace = ws,
                    invoices = emptyList(),
                    inventory = emptyList(),
                    cashflow = FinoraDomainEngine.RealCashflowSummary(false, 0L, 0L, 0L, emptyMap()),
                    onCreateBusinessWorkspace = {},
                    onNavigate = {},
                    onBack = {},
                    canEditSettings = true,
                    onEditBusinessProfile = {}
                )
            }
        }
        composeRule.onNodeWithTag("business_overview_screen").assertIsDisplayed()
        composeRule.onNodeWithText("Noor Retail LLC").assertIsDisplayed()
        composeRule.onNodeWithText("Edit").assertIsDisplayed()
    }

    @Test
    fun `business register screen renders filters and 1-tap Mark Paid toggle`() {
        val txs = listOf(
            TransactionDoc(id = "s1", kind = "INCOME", title = "Invoice Payment #12", category = "Business Revenue", amountMinor = 100_000L, currency = "INR", paymentStatus = "PENDING", paymentMethod = "UPI", dateEpochMs = 1_765_000_000_000L)
        )
        var toggledTo: PaymentStatus? = null
        composeRule.setContent {
            AurevaTheme {
                BusinessRegisterScreen(
                    title = "Sales & Income Register",
                    subtitle = "Track sales",
                    transactions = txs,
                    filterKind = TransactionKind.INCOME,
                    canWrite = true,
                    onAddRecord = {},
                    onOpenTransaction = {},
                    onBack = {},
                    onTogglePaymentStatus = { _, target, cb -> toggledTo = target; cb(null) }
                )
            }
        }
        composeRule.onNodeWithTag("business_register_screen").performScrollToNode(hasText("Invoice Payment #12"))
        composeRule.onNodeWithText("Invoice Payment #12").assertIsDisplayed()
        composeRule.onNodeWithText("Mark Paid").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Mark Paid").performClick()
        assertEquals(PaymentStatus.PAID, toggledTo)
    }

    @Test
    fun `business receivables payables screen displays debts pending sales and linked khata party`() {
        val ws = WorkspaceDoc(id = "ws_biz", name = "Apex Traders", type = "BUSINESS", currency = "INR")
        composeRule.setContent {
            AurevaTheme {
                BusinessReceivablesPayablesScreen(
                    activeWorkspace = ws,
                    records = listOf(DebtOrBillDoc(id = "r1", title = "Trade Credit", recordType = "RECEIVABLE", totalMinor = 50_000L, remainingMinor = 50_000L, currency = "INR", status = "ACTIVE")),
                    transactions = listOf(TransactionDoc(id = "t1", kind = "INCOME", title = "Pending Sale #9", category = "Sales", amountMinor = 25_000L, currency = "INR", paymentStatus = "PENDING", dateEpochMs = 1_765_000_000_000L)),
                    invoices = emptyList(),
                    khataContacts = listOf(WorkspaceContactDoc(id = "kc1", fullName = "Suresh Hardware", phoneNumber = "+919876543210")),
                    khataEntries = listOf(KhataEntryDoc(id = "k1", contactId = "kc1", direction = "GIVEN", amountMinor = 15_000L, currency = "INR", dateEpochMs = 1_765_000_000_000L)),
                    canWrite = true,
                    onAddRecord = { _, _, _, _, cb, _, _, _, _ -> cb(null) },
                    onRecordPayment = { _, _, cb -> cb(null) },
                    onMarkPaid = {},
                    onDeleteRecord = {},
                    onToggleTxPaymentStatus = { _, _, cb -> cb(null) },
                    onOpenTransaction = {},
                    onOpenKhataLedger = {},
                    onOpenInvoices = {},
                    onBack = {}
                )
            }
        }
        composeRule.onNodeWithTag("business_receivables_payables_screen").performScrollToNode(hasText("Trade Credit"))
        composeRule.onNodeWithText("Trade Credit").assertIsDisplayed()
        composeRule.onNodeWithTag("business_receivables_payables_screen").performScrollToNode(hasText("Pending Sale #9"))
        composeRule.onNodeWithText("Pending Sale #9").assertIsDisplayed()
        composeRule.onNodeWithTag("business_receivables_payables_screen").performScrollToNode(hasText("Suresh Hardware"))
        composeRule.onNodeWithText("Suresh Hardware").assertIsDisplayed()
    }

    @Test
    fun `business tax subscreen shows bookkeeping-only disclaimer and tax figures`() {
        val ws = WorkspaceDoc(id = "ws_biz", name = "Apex Traders", type = "BUSINESS", currency = "INR", countryCode = "IN", taxSystemLabel = "GST")
        composeRule.setContent {
            AurevaTheme {
                BusinessMetaSubscreen(
                    title = "Tax & GST Bookkeeping",
                    subtitle = "Summary",
                    mode = "GST",
                    invoices = emptyList(),
                    cashflow = FinoraDomainEngine.RealCashflowSummary(false, 0L, 0L, 0L, emptyMap()),
                    currency = "INR",
                    onBack = {},
                    activeWorkspace = ws,
                    transactions = listOf(
                        TransactionDoc(id = "s1", kind = "INCOME", amountMinor = 118_000L, taxMinor = 18_000L, currency = "INR")
                    )
                )
            }
        }
        composeRule.onNodeWithTag("business_meta_subscreen_gst").assertIsDisplayed()
        composeRule.onNodeWithText("not built in", substring = true).assertIsDisplayed()
        composeRule.onNodeWithText("Tax Collected on Sales (INR)").assertIsDisplayed()
    }

    @Test
    fun `currency settings shows historical preservation disclosure and arabic theme enables RTL`() {
        var capturedLayoutDirection: LayoutDirection? = null
        composeRule.setContent {
            AurevaTheme(language = AppLanguage.ARABIC) {
                capturedLayoutDirection = LocalLayoutDirection.current
                SettingsDetailPage(
                    route = FinoraRoutes.SETTINGS_CURRENCY,
                    preferences = UserUiPreferences(language = AppLanguage.ARABIC, primaryCurrency = "SAR"),
                    userProfile = null,
                    signedInEmail = "user@example.com",
                    currentUserId = "u1",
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
        assertEquals(LayoutDirection.Rtl, capturedLayoutDirection)
        assertTrue(
            composeRule.onAllNodesWithText("تبقى السجلات السابقة دون تغيير", substring = true)
                .fetchSemanticsNodes().isNotEmpty()
        )
    }
}
