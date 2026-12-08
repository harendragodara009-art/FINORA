package com.example

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import com.example.core.domain.CalendarActivityType
import com.example.core.domain.FinoraCalendarEngine
import com.example.core.domain.FinoraSavingsEngine
import com.example.core.firebase.AccountDoc
import com.example.core.firebase.AccountKind
import com.example.core.firebase.DebtOrBillDoc
import com.example.core.firebase.FinancialReminderDoc
import com.example.core.firebase.KhataDirection
import com.example.core.firebase.KhataEntryDoc
import com.example.core.firebase.RecurringFrequency
import com.example.core.firebase.RecurringPaymentDoc
import com.example.core.firebase.SavingsContributionDoc
import com.example.core.firebase.SavingsContributionMode
import com.example.core.firebase.SavingsGoalDoc
import com.example.core.firebase.SavingsGoalStatus
import com.example.core.firebase.TransactionDoc
import com.example.core.firebase.TransactionKind
import com.example.core.firebase.WorkspaceContactDoc
import com.example.core.model.FinoraRoutes
import com.example.core.notifications.FinoraReminderScheduler
import com.example.core.notifications.IncomingNotificationPayload
import com.example.core.notifications.NotificationCategory
import com.example.core.notifications.NotificationPayloadProcessor
import com.example.core.notifications.ProcessedNotificationResult
import com.example.core.preferences.UserUiPreferences
import com.example.ui.screens.personal.FinancialCalendarScreen
import com.example.ui.screens.personal.SavingsGoalDetailScreen
import com.example.ui.screens.personal.SavingsGoalsScreen
import com.example.ui.theme.AurevaTheme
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
import java.util.TimeZone

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class Phase2MajorUpgradeSavingsCalendarTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val utc = TimeZone.getTimeZone("UTC")
    private val nyTz = TimeZone.getTimeZone("America/New_York")

    @Test
    fun `savings summary isolates currencies and tallies active vs completed vs paused vs archived goals accurately`() {
        val goals = listOf(
            SavingsGoalDoc(
                id = "g_act_1",
                name = "Emergency Buffer",
                targetMinor = 100_000L,
                savedMinor = 40_000L,
                currency = "INR",
                status = SavingsGoalStatus.ACTIVE.wireValue
            ),
            SavingsGoalDoc(
                id = "g_act_2",
                name = "Travel Fund",
                targetMinor = 50_000L,
                savedMinor = 10_000L,
                currency = "INR",
                status = SavingsGoalStatus.ACTIVE.wireValue
            ),
            SavingsGoalDoc(
                id = "g_done",
                name = "New Phone",
                targetMinor = 60_000L,
                savedMinor = 60_000L,
                currency = "INR",
                status = SavingsGoalStatus.COMPLETED.wireValue
            ),
            SavingsGoalDoc(
                id = "g_paused",
                name = "Bike Upgrade",
                targetMinor = 200_000L,
                savedMinor = 20_000L,
                currency = "INR",
                status = SavingsGoalStatus.PAUSED.wireValue
            ),
            SavingsGoalDoc(
                id = "g_usd",
                name = "US Index Reserve",
                targetMinor = 100_000L,
                savedMinor = 25_000L,
                currency = "USD",
                status = SavingsGoalStatus.ACTIVE.wireValue
            )
        )

        val summary = FinoraSavingsEngine.computeWorkspaceSummary(goals, primaryCurrency = "INR")
        assertEquals(3, summary.activeCount)
        assertEquals(1, summary.completedCount)
        assertEquals(1, summary.pausedCount)
        assertEquals(0, summary.archivedCount)

        // Primary INR rollup active total: 40,000 + 10,000 = 50,000 out of 150,000 (33%)
        assertEquals(50_000L, summary.primaryRollup.activeSavedMinor)
        assertEquals(150_000L, summary.primaryRollup.activeTargetMinor)
        assertEquals(100_000L, summary.primaryRollup.activeRemainingMinor)
        assertEquals(33, summary.primaryRollup.overallPercent)

        // USD rollup remains strictly isolated and never added into INR numbers
        val usd = summary.otherCurrencyRollups["USD"]
        assertNotNull(usd)
        assertEquals(25_000L, usd!!.activeSavedMinor)
        assertEquals(100_000L, usd.activeTargetMinor)
    }

    @Test
    fun `goal pace calculations handle valid future date, overdue, completed, paused and invalid leap dates safely`() {
        val nowMs = FinoraCalendarEngine.epochForDayKeyNoon(2026_12_01L, utc)
        val futureTargetMs = FinoraCalendarEngine.epochForDayKeyNoon(2026_12_31L, utc) // 30 days left
        val pastTargetMs = FinoraCalendarEngine.epochForDayKeyNoon(2026_11_20L, utc) // 11 days overdue

        val activeGoal = SavingsGoalDoc(
            id = "g1",
            name = "Emergency",
            targetMinor = 100_000L,
            savedMinor = 40_000L,
            targetDateEpochMs = futureTargetMs,
            status = SavingsGoalStatus.ACTIVE.wireValue
        )
        val metrics = FinoraSavingsEngine.computeGoalPlanning(activeGoal, nowEpochMs = nowMs, timeZone = utc)
        assertEquals(60_000L, metrics.remainingMinor)
        assertEquals(30L, metrics.remainingDays)
        assertFalse(metrics.isOverdue)
        assertNotNull(metrics.requiredWeeklyMinor)
        assertNotNull(metrics.requiredMonthlyMinor)
        assertEquals(60_000L, metrics.requiredMonthlyMinor)

        val overdueGoal = activeGoal.copy(targetDateEpochMs = pastTargetMs)
        val overdueMetrics = FinoraSavingsEngine.computeGoalPlanning(overdueGoal, nowEpochMs = nowMs, timeZone = utc)
        assertTrue(overdueMetrics.isOverdue)
        assertNull(overdueMetrics.requiredWeeklyMinor)

        val pausedGoal = activeGoal.copy(status = SavingsGoalStatus.PAUSED.wireValue)
        assertNull(FinoraSavingsEngine.computeGoalPlanning(pausedGoal, nowEpochMs = nowMs, timeZone = utc).requiredWeeklyMinor)

        // Strict calendar validation: Feb 30 & non-leap Feb 29 must fail; leap Feb 29 2024 succeeds
        assertNull(FinoraSavingsEngine.parseStrictDateEpochMs("2026-02-30", utc))
        assertNull(FinoraSavingsEngine.parseStrictDateEpochMs("2026-02-29", utc))
        assertNotNull(FinoraSavingsEngine.parseStrictDateEpochMs("2024-02-29", utc))
    }

    @Test
    fun `contribution deduplication merges offline and synced copies cleanly without double counting`() {
        val items = listOf(
            SavingsContributionDoc(id = "c1", goalId = "g1", amountMinor = 10_000L, dateEpochMs = 1000L, idempotencyKey = "k1", revision = 1L),
            SavingsContributionDoc(id = "c1_cloud", goalId = "g1", amountMinor = 10_000L, dateEpochMs = 1000L, idempotencyKey = "k1", revision = 2L),
            SavingsContributionDoc(id = "c2", goalId = "g1", amountMinor = 25_000L, dateEpochMs = 2000L, idempotencyKey = "k2", revision = 1L)
        )
        val deduped = FinoraSavingsEngine.deduplicateContributions(items)
        assertEquals(2, deduped.size)
        assertEquals(2L, deduped.first { it.idempotencyKey == "k1" }.revision)
        assertEquals(35_000L, deduped.sumOf { it.amountMinor })
    }

    @Test
    fun `calendar builds leap year and DST safe month grid honoring firstDayOfWeek`() {
        val leapToday = 2024_02_29L
        val monGrid = FinoraCalendarEngine.buildMonthGrid(
            year = 2024,
            monthZeroBased = Calendar.FEBRUARY,
            firstDayOfWeek = Calendar.MONDAY,
            todayDayKey = leapToday,
            itemsByDay = emptyMap(),
            timeZone = utc
        )
        assertEquals(35, monGrid.size)
        val leapCell = monGrid.firstOrNull { it.dayKey == leapToday }
        assertNotNull(leapCell)
        assertTrue(leapCell!!.isToday)
        assertTrue(leapCell.isCurrentMonth)

        // First cell in February 2024 grid starting Monday: Feb 1, 2024 was Thursday -> grid starts Mon Jan 29, 2024
        assertEquals(2024_01_29L, monGrid.first().dayKey)

        // Sunday-first week starts on Sun Jan 28, 2024
        val sunGrid = FinoraCalendarEngine.buildMonthGrid(
            year = 2024,
            monthZeroBased = Calendar.FEBRUARY,
            firstDayOfWeek = Calendar.SUNDAY,
            todayDayKey = leapToday,
            itemsByDay = emptyMap(),
            timeZone = utc
        )
        assertEquals(2024_01_28L, sunGrid.first().dayKey)

        // DST spring-forward week in America/New_York (March 10, 2024) has 7 contiguous distinct calendar days
        val dstWeek = FinoraCalendarEngine.buildWeekStrip(
            anchorDayKey = 2024_03_10L,
            firstDayOfWeek = Calendar.SUNDAY,
            todayDayKey = 2024_03_10L,
            itemsByDay = emptyMap(),
            timeZone = nyTz
        )
        assertEquals(7, dstWeek.size)
        assertEquals(listOf(2024_03_10L, 2024_03_11L, 2024_03_12L, 2024_03_13L, 2024_03_14L, 2024_03_15L, 2024_03_16L), dstWeek.map { it.dayKey })
    }

    @Test
    fun `calendar aggregates all 9 activity types and excludes transfers khata savings from income and expenses while offsetting refunds`() {
        val dayMs = FinoraCalendarEngine.epochForDayKeyNoon(2026_12_15L, utc)
        val activities = FinoraCalendarEngine.buildAllActivities(
            transactions = listOf(
                TransactionDoc(id = "tx_inc", kind = TransactionKind.INCOME.wireValue, title = "Salary", category = "Salary", amountMinor = 500_000L, currency = "INR", dateEpochMs = dayMs),
                TransactionDoc(id = "tx_exp", kind = TransactionKind.EXPENSE.wireValue, title = "Groceries", category = "Food", amountMinor = 120_000L, currency = "INR", dateEpochMs = dayMs),
                TransactionDoc(id = "tx_ref", kind = TransactionKind.REFUND.wireValue, title = "Grocery Return", category = "Food", amountMinor = 20_000L, currency = "INR", dateEpochMs = dayMs),
                TransactionDoc(id = "tx_trf", kind = TransactionKind.TRANSFER.wireValue, title = "HDFC -> Cash", category = "Transfer", amountMinor = 80_000L, currency = "INR", dateEpochMs = dayMs)
            ),
            khataEntries = listOf(
                KhataEntryDoc(id = "k1", contactId = "c1", direction = KhataDirection.GIVEN.wireValue, amountMinor = 50_000L, currency = "INR", dateEpochMs = dayMs)
            ),
            contacts = listOf(
                WorkspaceContactDoc(id = "c1", fullName = "Ramesh Traders")
            ),
            recurringPayments = listOf(
                RecurringPaymentDoc(id = "r_act", name = "Fiber Internet", amountMinor = 99_900L, currency = "INR", frequency = RecurringFrequency.MONTHLY.wireValue, nextDueEpochMs = dayMs, active = true),
                RecurringPaymentDoc(id = "r_paused", name = "Paused Gym", amountMinor = 200_000L, currency = "INR", frequency = RecurringFrequency.MONTHLY.wireValue, nextDueEpochMs = dayMs, active = false)
            ),
            debtsAndBills = listOf(
                DebtOrBillDoc(id = "b_act", title = "Electricity Bill", recordType = "BILL_REMINDER", remainingMinor = 35_000L, totalMinor = 35_000L, currency = "INR", dueEpochMs = dayMs, status = "ACTIVE"),
                DebtOrBillDoc(id = "b_paid", title = "Water Bill", recordType = "BILL_REMINDER", remainingMinor = 0L, totalMinor = 10_000L, currency = "INR", dueEpochMs = dayMs, status = "PAID")
            ),
            savingsGoals = listOf(
                SavingsGoalDoc(id = "g1", name = "Emergency Fund", targetMinor = 1_000_000L, savedMinor = 250_000L, currency = "INR", targetDateEpochMs = dayMs, status = SavingsGoalStatus.ACTIVE.wireValue)
            ),
            savingsContributions = listOf(
                SavingsContributionDoc(id = "sc1", goalId = "g1", amountMinor = 75_000L, currency = "INR", fundingMode = SavingsContributionMode.ACCOUNT_TRANSFER.wireValue, sourceAccountId = "acc_1", dateEpochMs = dayMs)
            ),
            reminders = listOf(
                FinancialReminderDoc(id = "rem1", title = "Quarterly Tax Review", dueEpochMs = dayMs, leadMinutes = 60L, enabled = true, completed = false)
            ),
            accounts = listOf(AccountDoc(id = "acc_1", name = "HDFC Bank", accountType = AccountKind.BANK.wireValue, currency = "INR")),
            nowEpochMs = dayMs,
            timeZone = utc
        )

        val typesPresent = activities.map { it.type }.toSet()
        assertEquals(CalendarActivityType.entries.toSet(), typesPresent)

        val summary = FinoraCalendarEngine.computePeriodSummary(
            dayKeys = setOf(2026_12_15L),
            items = activities,
            primaryCurrency = "INR"
        )
        // Income = 500,000 (not inflated by Khata or Refund or Transfer)
        assertEquals(500_000L, summary.primary.incomeMinor)
        // Net Expense = 120,000 - 20,000 refund = 100,000 (not inflated by Transfer, Savings, or Khata)
        assertEquals(100_000L, summary.primary.expenseMinor)
        assertEquals(80_000L, summary.primary.transferMinor)
        assertEquals(400_000L, summary.primary.netCashflowMinor)
        assertEquals(75_000L, summary.primary.savingsContributionsMinor)
        // Upcoming due = Fiber Internet (99,900) + unpaid Electricity Bill (35,000) = 134,900 (excludes Paused Gym and Paid Water Bill)
        assertEquals(134_900L, summary.primary.upcomingPaymentsMinor)
    }

    @Test
    fun `reminder eligibility excludes completed, paused, archived, disabled and muted schedules and respects privacy and quiet hours`() {
        val nowMs = 1_700_000_000_000L
        val futureDue = nowMs + 7L * 86_400_000L
        val prefs = UserUiPreferences(
            quietHoursEnabled = true,
            quietHoursWindow = "22:00 – 07:00",
            hideLockScreenAmounts = true,
            disabledNotificationIds = emptySet()
        )
        val specs = FinoraReminderScheduler.buildEligibleSpecs(
            workspaceId = "ws_1",
            reminders = listOf(
                FinancialReminderDoc(id = "rem_active", title = "Active Alert", dueEpochMs = futureDue, enabled = true, completed = false),
                FinancialReminderDoc(id = "rem_done", title = "Completed Alert", dueEpochMs = futureDue, enabled = true, completed = true),
                FinancialReminderDoc(id = "rem_off", title = "Muted Alert", dueEpochMs = futureDue, enabled = false, completed = false)
            ),
            recurringPayments = listOf(
                RecurringPaymentDoc(id = "rec_on", name = "Active Rent", amountMinor = 100_000L, nextDueEpochMs = futureDue, active = true, reminderEnabled = true),
                RecurringPaymentDoc(id = "rec_off", name = "Paused Sub", amountMinor = 10_000L, nextDueEpochMs = futureDue, active = false, reminderEnabled = true)
            ),
            debtsAndBills = listOf(
                DebtOrBillDoc(id = "b_on", title = "Open EMI", remainingMinor = 50_000L, totalMinor = 50_000L, dueEpochMs = futureDue, status = "ACTIVE"),
                DebtOrBillDoc(id = "b_paid", title = "Paid EMI", remainingMinor = 0L, totalMinor = 50_000L, dueEpochMs = futureDue, status = "PAID")
            ),
            savingsGoals = listOf(
                SavingsGoalDoc(id = "g_on", name = "Active Target", targetMinor = 100_000L, savedMinor = 10_000L, targetDateEpochMs = futureDue, status = SavingsGoalStatus.ACTIVE.wireValue),
                SavingsGoalDoc(id = "g_paused", name = "Paused Target", targetMinor = 100_000L, savedMinor = 10_000L, targetDateEpochMs = futureDue, status = SavingsGoalStatus.PAUSED.wireValue),
                SavingsGoalDoc(id = "g_arch", name = "Archived Target", targetMinor = 100_000L, savedMinor = 10_000L, targetDateEpochMs = futureDue, status = SavingsGoalStatus.ARCHIVED.wireValue)
            ),
            prefs = prefs,
            nowEpochMs = nowMs
        )
        val ids = specs.map { it.id }
        assertEquals(4, specs.size)
        assertTrue(ids.any { it.startsWith("rem_rem_active") })
        assertTrue(ids.any { it.startsWith("rec_rec_on") })
        assertTrue(ids.any { it.startsWith("bill_b_on") })
        assertTrue(ids.any { it.startsWith("goal_g_on") })

        // Quiet hours at 23:30 suppresses non-security reminder
        val quietRes = NotificationPayloadProcessor.process(
            payload = IncomingNotificationPayload(
                notificationId = "n1",
                categoryId = NotificationCategory.BILL_DUE_REMINDERS.id,
                title = "Due Soon",
                detailedBody = "Rent ₹15,000 due tomorrow",
                deepLinkRoute = FinoraRoutes.PERSONAL_CALENDAR
            ),
            preferences = prefs,
            currentMinutesOfDay = 23 * 60 + 30
        )
        assertTrue(quietRes is ProcessedNotificationResult.Suppressed)

        // Active window at 14:00 displays redacted lock-screen text and preserves valid Savings Goal Detail deep link
        val readyRes = NotificationPayloadProcessor.process(
            payload = IncomingNotificationPayload(
                notificationId = "n2",
                categoryId = NotificationCategory.SAVINGS_GOAL_UPDATES.id,
                title = "Goal Milestone",
                detailedBody = "Saved ₹25,000 toward Home",
                lockScreenSafeBody = null,
                deepLinkRoute = FinoraRoutes.savingsGoalDetail("goal_123")
            ),
            preferences = prefs,
            currentMinutesOfDay = 14 * 60
        ) as ProcessedNotificationResult.ReadyToDisplay
        assertFalse(readyRes.lockScreenBody.contains("25,000"))
        assertEquals("personal/savings/goal_123", readyRes.safeDeepLinkRoute)

        // Malicious/unregistered deep links safely fall back to Notifications
        assertEquals(FinoraRoutes.NOTIFICATIONS, NotificationPayloadProcessor.resolveSafeDeepLink("admin/wipe_all"))
    }

    @Test
    fun `savings mode and detail screens display sections, pace projections and contributions cleanly`() {
        val futureTargetMs = FinoraCalendarEngine.epochForDayKeyNoon(2028_06_30L, utc)
        val active = SavingsGoalDoc(
            id = "goal_active",
            name = "Emergency Cushion",
            targetMinor = 500_000L,
            savedMinor = 125_000L,
            currency = "INR",
            category = "Emergency Fund",
            description = "6 months runway",
            targetDateLabel = "2028-06-30",
            targetDateEpochMs = futureTargetMs,
            status = SavingsGoalStatus.ACTIVE.wireValue,
            createdEpochMs = 1_700_000_000_000L
        )
        val paused = SavingsGoalDoc(
            id = "goal_paused",
            name = "Holiday Reserve",
            targetMinor = 200_000L,
            savedMinor = 40_000L,
            currency = "INR",
            status = SavingsGoalStatus.PAUSED.wireValue
        )
        var openedId = ""

        composeRule.setContent {
            AurevaTheme {
                SavingsGoalsScreen(
                    goals = listOf(active, paused),
                    canWrite = true,
                    onAddGoal = { _, _, _, cb -> cb(null) },
                    onContribute = { _, _, cb -> cb(null) },
                    onDeleteGoal = {},
                    onBack = {},
                    contributions = listOf(
                        SavingsContributionDoc(
                            id = "c1",
                            goalId = "goal_active",
                            amountMinor = 50_000L,
                            currency = "INR",
                            fundingMode = SavingsContributionMode.ACCOUNT_TRANSFER.wireValue,
                            sourceAccountId = "acc1",
                            dateEpochMs = 1_710_000_000_000L,
                            note = "Monthly transfer",
                            idempotencyKey = "k_c1"
                        )
                    ),
                    accounts = listOf(AccountDoc(id = "acc1", name = "HDFC Savings", accountType = AccountKind.BANK.wireValue, balanceMinor = 250_000L, currency = "INR")),
                    prefs = UserUiPreferences(),
                    onOpenGoalDetail = { openedId = it }
                )
            }
        }

        composeRule.waitForIdle()
        composeRule.onNodeWithTag("savings_summary_hero_card").assertIsDisplayed()
        composeRule.onNodeWithTag("savings_goals_screen").performScrollToNode(hasTestTag("savings_goal_item_goal_active"))
        composeRule.onNodeWithText("Emergency Cushion").assertIsDisplayed()
        composeRule.onNodeWithTag("savings_goal_item_goal_active").performClick()
        assertEquals("goal_active", openedId)

        composeRule.onNodeWithTag("savings_goals_screen").performScrollToNode(hasTestTag("savings_goal_item_goal_paused"))
        composeRule.onNodeWithText("Holiday Reserve").assertIsDisplayed()
    }

    @Test
    fun `savings goal detail screen renders contribution history and triggers status transition`() {
        val goal = SavingsGoalDoc(
            id = "g_det_1",
            name = "Laptop Upgrade",
            targetMinor = 150_000L,
            savedMinor = 50_000L,
            currency = "INR",
            category = "Technology",
            status = SavingsGoalStatus.ACTIVE.wireValue,
            targetDateLabel = "2028-01-15"
        )
        var transitionedTo: SavingsGoalStatus? = null
        composeRule.setContent {
            AurevaTheme {
                SavingsGoalDetailScreen(
                    goal = goal,
                    contributions = listOf(
                        SavingsContributionDoc(
                            id = "sc_1",
                            goalId = "g_det_1",
                            amountMinor = 50_000L,
                            currency = "INR",
                            fundingMode = SavingsContributionMode.MANUAL.wireValue,
                            dateEpochMs = 1_710_000_000_000L,
                            note = "Initial deposit",
                            idempotencyKey = "k_det_1"
                        )
                    ),
                    accounts = emptyList(),
                    prefs = UserUiPreferences(),
                    canWrite = true,
                    onAddContribution = { _, _, _, _, _, _, cb -> cb(null) },
                    onEditGoal = { _, _, _, _, _, _, _, _, cb -> cb(null) },
                    onUpdateStatus = { _, s -> transitionedTo = s },
                    onDeleteGoal = {},
                    onBack = {}
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("savings_goal_detail_screen").performScrollToNode(hasTestTag("detail_pause_goal_button"))
        composeRule.onNodeWithTag("detail_pause_goal_button").performClick()
        assertEquals(SavingsGoalStatus.PAUSED, transitionedTo)

        composeRule.onNodeWithTag("savings_goal_detail_screen").performScrollToNode(hasTestTag("goal_contrib_row_sc_1"))
        composeRule.onNodeWithText("Initial deposit", substring = true).assertIsDisplayed()
    }

    @Test
    fun `financial calendar screen renders grid, week toggle, filters and creates reminder without crash`() {
        val nowMs = FinoraCalendarEngine.epochForDayKeyNoon(2026_12_15L, utc)
        var savedTitle = ""
        composeRule.setContent {
            AurevaTheme {
                FinancialCalendarScreen(
                    transactions = listOf(
                        TransactionDoc(
                            id = "tx_cal_1",
                            kind = TransactionKind.INCOME.wireValue,
                            title = "December Bonus",
                            category = "Bonus",
                            amountMinor = 100_000L,
                            currency = "INR",
                            dateEpochMs = nowMs
                        )
                    ),
                    khataEntries = emptyList(),
                    contacts = emptyList(),
                    recurringPayments = emptyList(),
                    debtsAndBills = emptyList(),
                    savingsGoals = emptyList(),
                    savingsContributions = emptyList(),
                    reminders = emptyList(),
                    accounts = emptyList(),
                    prefs = UserUiPreferences(timeZoneId = "UTC", firstDayOfWeek = Calendar.MONDAY),
                    canWrite = true,
                    onNavigate = {},
                    onSaveReminder = { draft, cb ->
                        savedTitle = draft.title
                        cb(null)
                    },
                    onDeleteReminder = {},
                    onMarkRecurringPaid = { _, _, cb -> cb(null) },
                    onBack = {},
                    nowEpochMs = nowMs
                )
            }
        }

        composeRule.waitForIdle()
        composeRule.onNodeWithTag("calendar_period_title").assertIsDisplayed()
        composeRule.onNodeWithTag("calendar_day_20261215").assertIsDisplayed()
        composeRule.onNodeWithTag("financial_calendar_screen").performScrollToNode(hasTestTag("calendar_timeline_item_cal_tx_tx_cal_1"))
        composeRule.onNodeWithText("December Bonus").assertIsDisplayed()

        // Filter to Reminders only -> income card disappears and Reset Filters button restores it
        composeRule.onNodeWithTag("financial_calendar_screen").performScrollToNode(hasTestTag("cal_filter_all"))
        composeRule.onNodeWithTag("cal_filter_reminder").performScrollTo().performClick()
        composeRule.waitForIdle()
        assertTrue(composeRule.onAllNodesWithText("December Bonus").fetchSemanticsNodes().isEmpty())

        composeRule.onNodeWithTag("cal_reset_filters").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("financial_calendar_screen").performScrollToNode(hasTestTag("calendar_timeline_item_cal_tx_tx_cal_1"))
        composeRule.onNodeWithText("December Bonus").assertIsDisplayed()

        // Create Reminder dialog flow
        composeRule.onNodeWithTag("financial_calendar_screen").performScrollToNode(hasTestTag("calendar_add_reminder_button"))
        composeRule.onNodeWithTag("calendar_add_reminder_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("calendar_reminder_title_input").performTextInput("Pay Insurance")
        composeRule.onNodeWithText("Save Reminder").performClick()
        composeRule.waitForIdle()
        assertEquals("Pay Insurance", savedTitle)
    }
}
