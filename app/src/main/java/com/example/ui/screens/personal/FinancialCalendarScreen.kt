package com.example.ui.screens.personal

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import com.example.ui.icons.Alarm
import com.example.ui.icons.ArrowDownward
import com.example.ui.icons.ArrowUpward
import com.example.ui.icons.Book
import com.example.ui.icons.EventAvailable
import com.example.ui.icons.ReceiptLong
import com.example.ui.icons.Repeat
import com.example.ui.icons.Savings
import com.example.ui.icons.SwapHoriz
import com.example.ui.icons.Today
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.core.domain.CalendarActivityType
import com.example.core.domain.FinoraCalendarEngine
import com.example.core.domain.FinoraSavingsEngine
import com.example.core.firebase.AccountDoc
import com.example.core.firebase.DebtOrBillDoc
import com.example.core.firebase.FinancialReminderDoc
import com.example.core.firebase.KhataEntryDoc
import com.example.core.firebase.RecurringPaymentDoc
import com.example.core.firebase.SavingsContributionDoc
import com.example.core.firebase.SavingsGoalDoc
import com.example.core.firebase.TransactionDoc
import com.example.core.firebase.WorkspaceContactDoc
import com.example.core.model.FinoraRoutes
import com.example.core.preferences.UserUiPreferences
import com.example.ui.components.AurevaButton
import com.example.ui.components.AurevaButtonSize
import com.example.ui.components.AurevaFilterChips
import com.example.ui.components.AurevaSearchField
import com.example.ui.components.EditorialEmptyState
import com.example.ui.components.EditorialLedgerSection
import com.example.ui.components.EditorialMetricItem
import com.example.ui.components.EditorialMetricStrip
import com.example.ui.components.EditorialPageHeader
import com.example.ui.components.EditorialSectionHeader
import com.example.ui.components.StatusPill
import com.example.ui.components.StatusPillTone
import com.example.ui.tokens.AurevaRadii
import com.example.ui.tokens.AurevaSpacing
import com.example.ui.tokens.LocalAurevaColors
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone

private enum class CalendarViewMode(val label: String) {
    MONTH("Month"),
    WEEK("Week")
}

private enum class CalendarSummaryScope(val label: String) {
    DAY("Day"),
    WEEK("Week"),
    MONTH("Month")
}

@Composable
fun FinancialCalendarScreen(
    transactions: List<TransactionDoc>,
    khataEntries: List<KhataEntryDoc>,
    contacts: List<WorkspaceContactDoc>,
    recurringPayments: List<RecurringPaymentDoc>,
    debtsAndBills: List<DebtOrBillDoc>,
    savingsGoals: List<SavingsGoalDoc>,
    savingsContributions: List<SavingsContributionDoc>,
    reminders: List<FinancialReminderDoc>,
    accounts: List<AccountDoc>,
    prefs: UserUiPreferences,
    canWrite: Boolean,
    onNavigate: (String) -> Unit,
    onSaveReminder: (ReminderDraft, (String?) -> Unit) -> Unit,
    onDeleteReminder: (FinancialReminderDoc) -> Unit,
    onMarkRecurringPaid: (RecurringPaymentDoc, AccountDoc?, (String?) -> Unit) -> Unit,
    onBack: () -> Unit,
    nowEpochMs: Long = System.currentTimeMillis()
) {
    val extended = LocalAurevaColors.current
    val tz = remember(prefs.timeZoneId) { TimeZone.getTimeZone(prefs.resolvedTimeZoneId()) }
    val todayDayKey = remember(nowEpochMs, tz) { FinoraCalendarEngine.dayKeyForEpoch(nowEpochMs, tz) }

    var viewMode by remember { mutableStateOf(CalendarViewMode.MONTH) }
    var summaryScope by remember { mutableStateOf(CalendarSummaryScope.MONTH) }
    var selectedYear by remember(todayDayKey) { mutableIntStateOf(FinoraCalendarEngine.yearFromDayKey(todayDayKey)) }
    var selectedMonth by remember(todayDayKey) { mutableIntStateOf(FinoraCalendarEngine.monthZeroFromDayKey(todayDayKey)) }
    var selectedDayKey by remember(todayDayKey) { mutableLongStateOf(todayDayKey) }
    var selectedFilterType by remember { mutableStateOf<CalendarActivityType?>(null) }
    var searchQuery by remember { mutableStateOf("") }

    var showReminderModal by remember { mutableStateOf(false) }
    var editingReminder by remember { mutableStateOf<FinancialReminderDoc?>(null) }
    var pendingRecurringAction by remember { mutableStateOf<RecurringPaymentDoc?>(null) }

    val allActivities = remember(
        transactions, khataEntries, contacts, recurringPayments,
        debtsAndBills, savingsGoals, savingsContributions, reminders, accounts, nowEpochMs, tz
    ) {
        FinoraCalendarEngine.buildAllActivities(
            transactions = transactions,
            khataEntries = khataEntries,
            contacts = contacts,
            recurringPayments = recurringPayments,
            debtsAndBills = debtsAndBills,
            savingsGoals = savingsGoals,
            savingsContributions = savingsContributions,
            reminders = reminders,
            accounts = accounts,
            nowEpochMs = nowEpochMs,
            timeZone = tz
        )
    }

    val filteredActivities = remember(allActivities, selectedFilterType, searchQuery) {
        FinoraCalendarEngine.filterActivities(
            items = allActivities,
            selectedTypes = selectedFilterType?.let { setOf(it) } ?: emptySet(),
            searchQuery = searchQuery
        )
    }

    val itemsByDay = remember(filteredActivities) {
        FinoraCalendarEngine.groupByDay(filteredActivities)
    }

    val monthGrid = remember(selectedYear, selectedMonth, prefs.firstDayOfWeek, todayDayKey, itemsByDay, tz) {
        FinoraCalendarEngine.buildMonthGrid(
            year = selectedYear,
            monthZeroBased = selectedMonth,
            firstDayOfWeek = prefs.firstDayOfWeek,
            todayDayKey = todayDayKey,
            itemsByDay = itemsByDay,
            timeZone = tz
        )
    }

    val weekCells = remember(selectedDayKey, prefs.firstDayOfWeek, todayDayKey, itemsByDay, tz) {
        FinoraCalendarEngine.buildWeekStrip(
            anchorDayKey = selectedDayKey,
            firstDayOfWeek = prefs.firstDayOfWeek,
            todayDayKey = todayDayKey,
            itemsByDay = itemsByDay,
            timeZone = tz
        )
    }

    val summaryDayKeys = remember(summaryScope, selectedDayKey, monthGrid, weekCells, selectedYear, selectedMonth) {
        when (summaryScope) {
            CalendarSummaryScope.DAY -> setOf(selectedDayKey)
            CalendarSummaryScope.WEEK -> weekCells.map { it.dayKey }.toSet()
            CalendarSummaryScope.MONTH -> monthGrid.filter { it.isCurrentMonth }.map { it.dayKey }.toSet()
        }
    }

    val periodSummary = remember(summaryDayKeys, filteredActivities, prefs.primaryCurrency) {
        FinoraCalendarEngine.computePeriodSummary(
            dayKeys = summaryDayKeys,
            items = filteredActivities,
            primaryCurrency = prefs.primaryCurrency
        )
    }

    val dayTimelineItems = remember(itemsByDay, selectedDayKey) {
        itemsByDay[selectedDayKey].orEmpty()
    }

    val weekdayHeaders = remember(prefs.firstDayOfWeek) {
        FinoraCalendarEngine.orderedWeekdayIndices(prefs.firstDayOfWeek)
    }

    val headerMonthLabel = remember(selectedYear, selectedMonth, tz) {
        val cal = Calendar.getInstance(tz).apply {
            clear()
            set(Calendar.YEAR, selectedYear)
            set(Calendar.MONTH, selectedMonth)
            set(Calendar.DAY_OF_MONTH, 15)
        }
        SimpleDateFormat("MMMM yyyy", Locale.ENGLISH).apply { timeZone = tz }.format(Date(cal.timeInMillis))
    }

    val selectedDayLabel = remember(selectedDayKey, prefs.dateFormatPattern, tz) {
        FinoraSavingsEngine.formatEpochDate(
            epochMs = FinoraCalendarEngine.epochForDayKeyNoon(selectedDayKey, tz),
            pattern = "EEE, dd MMM yyyy",
            timeZone = tz
        )
    }

    if (showReminderModal || editingReminder != null) {
        FinancialReminderDialog(
            existing = editingReminder,
            defaultDayKey = selectedDayKey,
            timeZone = tz,
            onDismiss = {
                showReminderModal = false
                editingReminder = null
            },
            onSave = onSaveReminder,
            onDelete = onDeleteReminder
        )
    }

    if (pendingRecurringAction != null) {
        RecurringMarkPaidDialog(
            payment = pendingRecurringAction!!,
            accounts = accounts,
            prefs = prefs,
            onDismiss = { pendingRecurringAction = null },
            onOpenRecurringSchedule = { onNavigate(FinoraRoutes.PERSONAL_RECURRING) },
            onConfirmMarkPaid = onMarkRecurringPaid
        )
    }

    fun activityColor(type: CalendarActivityType): Color = when (type) {
        CalendarActivityType.INCOME -> extended.positive
        CalendarActivityType.EXPENSE -> extended.destructive
        CalendarActivityType.TRANSFER -> extended.textSecondary
        CalendarActivityType.KHATA -> extended.brandGoldInk
        CalendarActivityType.RECURRING -> extended.brandEmerald
        CalendarActivityType.BILL_DEBT -> extended.warning
        CalendarActivityType.SAVINGS_CONTRIBUTION -> extended.brandEmerald
        CalendarActivityType.SAVINGS_TARGET -> extended.positive
        CalendarActivityType.REMINDER -> extended.brandGoldInk
    }

    fun activityIcon(type: CalendarActivityType) = when (type) {
        CalendarActivityType.INCOME -> Icons.Rounded.ArrowDownward
        CalendarActivityType.EXPENSE -> Icons.Rounded.ArrowUpward
        CalendarActivityType.TRANSFER -> Icons.Rounded.SwapHoriz
        CalendarActivityType.KHATA -> Icons.Rounded.Book
        CalendarActivityType.RECURRING -> Icons.Rounded.Repeat
        CalendarActivityType.BILL_DEBT -> Icons.Rounded.ReceiptLong
        CalendarActivityType.SAVINGS_CONTRIBUTION -> Icons.Rounded.Savings
        CalendarActivityType.SAVINGS_TARGET -> Icons.Rounded.EventAvailable
        CalendarActivityType.REMINDER -> Icons.Rounded.Alarm
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .testTag("financial_calendar_screen"),
        contentPadding = PaddingValues(AurevaSpacing.md),
        verticalArrangement = Arrangement.spacedBy(AurevaSpacing.sm)
    ) {
        item(key = "cal_header") {
            EditorialPageHeader(
                eyebrow = "PLANNING & SCHEDULE",
                title = "Financial Calendar",
                subtitle = "Live view of transactions, Khata, bills, recurring & savings",
                onBack = onBack,
                trailing = if (canWrite) {
                    {
                        AurevaButton(
                            text = "Reminder",
                            onClick = { editingReminder = null; showReminderModal = true },
                            size = AurevaButtonSize.SMALL,
                            leadingIcon = Icons.Rounded.Alarm,
                            testTag = "calendar_add_reminder_button"
                        )
                    }
                } else null
            )
        }

        item(key = "cal_controls") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(
                        onClick = {
                            if (viewMode == CalendarViewMode.MONTH) {
                                val (ny, nm) = FinoraCalendarEngine.shiftMonth(selectedYear, selectedMonth, -1)
                                selectedYear = ny
                                selectedMonth = nm
                                selectedDayKey = FinoraCalendarEngine.dayKeyFromYmd(ny, nm, 1)
                            } else {
                                selectedDayKey = FinoraCalendarEngine.shiftDayKey(selectedDayKey, -7, tz)
                                selectedYear = FinoraCalendarEngine.yearFromDayKey(selectedDayKey)
                                selectedMonth = FinoraCalendarEngine.monthZeroFromDayKey(selectedDayKey)
                            }
                        },
                        modifier = Modifier.testTag("calendar_prev_period_button")
                    ) {
                        Icon(Icons.AutoMirrored.Rounded.KeyboardArrowLeft, contentDescription = "Previous period")
                    }
                    Text(
                        text = if (viewMode == CalendarViewMode.MONTH) headerMonthLabel else "Week of $selectedDayLabel",
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = extended.textPrimary,
                        modifier = Modifier.testTag("calendar_period_title")
                    )
                    IconButton(
                        onClick = {
                            if (viewMode == CalendarViewMode.MONTH) {
                                val (ny, nm) = FinoraCalendarEngine.shiftMonth(selectedYear, selectedMonth, +1)
                                selectedYear = ny
                                selectedMonth = nm
                                selectedDayKey = FinoraCalendarEngine.dayKeyFromYmd(ny, nm, 1)
                            } else {
                                selectedDayKey = FinoraCalendarEngine.shiftDayKey(selectedDayKey, +7, tz)
                                selectedYear = FinoraCalendarEngine.yearFromDayKey(selectedDayKey)
                                selectedMonth = FinoraCalendarEngine.monthZeroFromDayKey(selectedDayKey)
                            }
                        },
                        modifier = Modifier.testTag("calendar_next_period_button")
                    ) {
                        Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, contentDescription = "Next period")
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    IconButton(
                        onClick = {
                            selectedYear = FinoraCalendarEngine.yearFromDayKey(todayDayKey)
                            selectedMonth = FinoraCalendarEngine.monthZeroFromDayKey(todayDayKey)
                            selectedDayKey = todayDayKey
                        },
                        modifier = Modifier.testTag("calendar_today_button")
                    ) {
                        Icon(Icons.Rounded.Today, contentDescription = "Jump to today", tint = extended.brandEmerald)
                    }
                    FilterChip(
                        selected = viewMode == CalendarViewMode.MONTH,
                        onClick = { viewMode = if (viewMode == CalendarViewMode.MONTH) CalendarViewMode.WEEK else CalendarViewMode.MONTH },
                        label = { Text(viewMode.label) },
                        modifier = Modifier.testTag("calendar_view_mode_toggle")
                    )
                }
            }
        }

        item(key = "cal_grid_card") {
            EditorialLedgerSection {
                Column(modifier = Modifier.padding(AurevaSpacing.sm)) {
                    Row(modifier = Modifier.fillMaxWidth()) {
                        weekdayHeaders.forEach { dow ->
                            Text(
                                text = FinoraCalendarEngine.shortWeekdayLabel(dow),
                                style = MaterialTheme.typography.labelSmall,
                                color = extended.textMuted,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(6.dp))
                    val rows = if (viewMode == CalendarViewMode.MONTH) monthGrid.chunked(7) else listOf(weekCells)
                    rows.forEach { weekRow ->
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
                            horizontalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            weekRow.forEach { cell ->
                                val isSelected = cell.dayKey == selectedDayKey
                                val bgColor = when {
                                    isSelected -> extended.brandEmeraldContainer
                                    cell.isToday -> extended.brandGoldContainer.copy(alpha = 0.55f)
                                    else -> Color.Transparent
                                }
                                val textColor = when {
                                    isSelected -> extended.brandEmerald
                                    !cell.isCurrentMonth && viewMode == CalendarViewMode.MONTH -> extended.textMuted.copy(alpha = 0.45f)
                                    cell.isPast -> extended.textSecondary
                                    else -> extended.textPrimary
                                }
                                Column(
                                    modifier = Modifier
                                        .weight(1f)
                                        .heightIn(min = 48.dp)
                                        .clip(RoundedCornerShape(AurevaRadii.sm))
                                        .background(bgColor)
                                        .then(
                                            if (cell.isToday && !isSelected) {
                                                Modifier.border(1.dp, extended.brandEmerald.copy(alpha = 0.6f), RoundedCornerShape(AurevaRadii.sm))
                                            } else Modifier
                                        )
                                        .clickable {
                                            selectedDayKey = cell.dayKey
                                            selectedYear = cell.year
                                            selectedMonth = cell.monthZeroBased
                                        }
                                        .padding(vertical = 4.dp)
                                        .testTag("calendar_day_${cell.dayKey}"),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        text = cell.dayOfMonth.toString(),
                                        style = MaterialTheme.typography.labelMedium.copy(
                                            fontWeight = if (cell.isToday || isSelected) FontWeight.Bold else FontWeight.Medium
                                        ),
                                        color = textColor
                                    )
                                    if (cell.distinctTypes.isNotEmpty()) {
                                        Row(
                                            horizontalArrangement = Arrangement.spacedBy(2.dp),
                                            modifier = Modifier.padding(top = 2.dp)
                                        ) {
                                            cell.distinctTypes.take(4).forEach { actType ->
                                                Box(
                                                    modifier = Modifier
                                                        .size(5.dp)
                                                        .clip(CircleShape)
                                                        .background(activityColor(actType))
                                                )
                                            }
                                        }
                                    } else {
                                        Spacer(modifier = Modifier.height(7.dp))
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        item(key = "cal_summary_strip") {
            val hide = prefs.hideBalanceOnDashboard
            val m = periodSummary.primary
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "${summaryScope.label} Cashflow Summary (${periodSummary.primaryCurrency})",
                        style = MaterialTheme.typography.labelMedium,
                        color = extended.textSecondary
                    )
                    AurevaFilterChips(
                        options = CalendarSummaryScope.entries.map { it.label },
                        selectedOption = summaryScope.label,
                        onSelect = { chosen ->
                            summaryScope = CalendarSummaryScope.entries.first { it.label == chosen }
                        },
                        modifier = Modifier.fillMaxWidth(0.55f)
                    )
                }
                EditorialMetricStrip(
                    items = listOf(
                        EditorialMetricItem(
                            label = "Income",
                            value = if (hide) "••••" else formatGoalMoney(m.incomeMinor, periodSummary.primaryCurrency, prefs),
                            valueColor = extended.positive
                        ),
                        EditorialMetricItem(
                            label = "Expenses",
                            value = if (hide) "••••" else formatGoalMoney(m.expenseMinor, periodSummary.primaryCurrency, prefs),
                            valueColor = extended.destructive
                        ),
                        EditorialMetricItem(
                            label = "Net Flow",
                            value = if (hide) "••••" else formatGoalMoney(m.netCashflowMinor, periodSummary.primaryCurrency, prefs),
                            valueColor = if (m.netCashflowMinor >= 0L) extended.positive else extended.destructive
                        )
                    )
                )
                EditorialMetricStrip(
                    items = listOf(
                        EditorialMetricItem(
                            label = "Transfers",
                            value = if (hide) "••••" else formatGoalMoney(m.transferMinor, periodSummary.primaryCurrency, prefs),
                            valueColor = extended.textSecondary
                        ),
                        EditorialMetricItem(
                            label = "Due Bills/Rec",
                            value = if (hide) "••••" else formatGoalMoney(m.upcomingPaymentsMinor, periodSummary.primaryCurrency, prefs),
                            valueColor = extended.warning
                        ),
                        EditorialMetricItem(
                            label = "Saved",
                            value = if (hide) "••••" else formatGoalMoney(m.savingsContributionsMinor, periodSummary.primaryCurrency, prefs),
                            valueColor = extended.brandEmerald
                        )
                    )
                )
            }
        }

        item(key = "cal_search_filters") {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                AurevaSearchField(
                    query = searchQuery,
                    onQueryChange = { searchQuery = it },
                    placeholder = "Search title, customer, category, account...",
                    testTag = "calendar_search_input"
                )
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    FilterChip(
                        selected = selectedFilterType == null,
                        onClick = { selectedFilterType = null },
                        label = { Text("All") },
                        modifier = Modifier.testTag("cal_filter_all")
                    )
                    if (selectedFilterType != null || searchQuery.isNotBlank()) {
                        FilterChip(
                            selected = false,
                            onClick = {
                                selectedFilterType = null
                                searchQuery = ""
                            },
                            label = { Text("Reset Filters") },
                            modifier = Modifier.testTag("cal_reset_filters")
                        )
                    }
                    CalendarActivityType.entries.forEach { t ->
                        FilterChip(
                            selected = selectedFilterType == t,
                            onClick = { selectedFilterType = if (selectedFilterType == t) null else t },
                            label = { Text(t.label) },
                            modifier = Modifier.testTag("cal_filter_${t.wireValue.lowercase()}")
                        )
                    }
                }
            }
        }

        item(key = "cal_day_timeline_header") {
            EditorialSectionHeader(
                eyebrow = "CHRONOLOGICAL TIMELINE",
                title = "$selectedDayLabel (${dayTimelineItems.size})",
                actionLabel = if (canWrite) "+ Reminder" else null,
                onAction = if (canWrite) ({ editingReminder = null; showReminderModal = true }) else null
            )
        }

        if (dayTimelineItems.isEmpty()) {
            item(key = "cal_day_empty") {
                EditorialEmptyState(
                    title = if (searchQuery.isNotBlank() || selectedFilterType != null) "No matching entries on this day" else "Nothing scheduled on this day",
                    message = "Select another highlighted date, clear active filters, or add a reminder for this date.",
                    primaryActionLabel = if (selectedFilterType != null || searchQuery.isNotBlank()) "Reset Filters" else if (canWrite) "Add Reminder" else null,
                    onPrimaryAction = {
                        if (selectedFilterType != null || searchQuery.isNotBlank()) {
                            selectedFilterType = null
                            searchQuery = ""
                        } else if (canWrite) {
                            editingReminder = null
                            showReminderModal = true
                        }
                    }
                )
            }
        } else {
            items(
                items = dayTimelineItems,
                key = { item -> item.id }
            ) { item ->
                val hideAmt = when (item.type) {
                    CalendarActivityType.KHATA -> prefs.hideKhataBalances
                    else -> prefs.hideBalanceOnDashboard
                }
                val formattedAmt = item.amountMinor?.let { amt ->
                    val curr = item.currency ?: prefs.primaryCurrency
                    if (hideAmt) "••••" else formatGoalMoney(amt, curr, prefs)
                }
                EditorialLedgerSection(
                    modifier = Modifier
                        .clickable {
                            when (item.type) {
                                CalendarActivityType.REMINDER -> {
                                    editingReminder = reminders.firstOrNull { it.id == item.sourceEntityId }
                                }
                                CalendarActivityType.RECURRING -> {
                                    val rec = recurringPayments.firstOrNull { it.id == item.sourceEntityId }
                                    if (rec != null && canWrite && rec.active) {
                                        pendingRecurringAction = rec
                                    } else {
                                        onNavigate(item.targetRoute)
                                    }
                                }
                                else -> onNavigate(item.targetRoute)
                            }
                        }
                        .testTag("calendar_timeline_item_${item.id}")
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(AurevaSpacing.md),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            modifier = Modifier.weight(1f),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Surface(
                                color = activityColor(item.type).copy(alpha = 0.14f),
                                shape = CircleShape,
                                modifier = Modifier.size(36.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = activityIcon(item.type),
                                        contentDescription = null,
                                        tint = activityColor(item.type),
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = item.title,
                                    style = MaterialTheme.typography.titleSmall,
                                    color = extended.textPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = item.subtitle,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = extended.textSecondary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                        Column(horizontalAlignment = Alignment.End) {
                            if (formattedAmt != null) {
                                Text(
                                    text = formattedAmt,
                                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                                    color = activityColor(item.type)
                                )
                            }
                            item.statusLabel?.let { status ->
                                StatusPill(
                                    text = status,
                                    tone = when {
                                        item.isOverdue -> StatusPillTone.DESTRUCTIVE
                                        item.isPausedOrCompleted -> StatusPillTone.NEUTRAL
                                        else -> StatusPillTone.EMERALD
                                    }
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
