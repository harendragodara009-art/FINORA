package com.example.core.domain

import com.example.core.firebase.AccountDoc
import com.example.core.firebase.DebtOrBillDoc
import com.example.core.firebase.FinancialReminderDoc
import com.example.core.firebase.KhataDirection
import com.example.core.firebase.KhataEntryDoc
import com.example.core.firebase.RecurringPaymentDoc
import com.example.core.firebase.SavingsContributionDoc
import com.example.core.firebase.SavingsGoalDoc
import com.example.core.firebase.SavingsGoalStatus
import com.example.core.firebase.TransactionDoc
import com.example.core.firebase.TransactionKind
import com.example.core.firebase.WorkspaceContactDoc
import com.example.core.model.FinoraRoutes
import java.util.Calendar
import java.util.TimeZone

enum class CalendarActivityType(val wireValue: String, val label: String) {
    INCOME("INCOME", "Income"),
    EXPENSE("EXPENSE", "Expenses"),
    TRANSFER("TRANSFER", "Transfers"),
    KHATA("KHATA", "Digital Khata"),
    RECURRING("RECURRING", "Recurring"),
    BILL_DEBT("BILL_DEBT", "Bills & Debts"),
    SAVINGS_CONTRIBUTION("SAVINGS_CONTRIBUTION", "Savings"),
    SAVINGS_TARGET("SAVINGS_TARGET", "Goal Targets"),
    REMINDER("REMINDER", "Reminders")
}

/**
 * Pure Kotlin Financial Calendar Aggregator & Date Grid Engine (minSdk 24+ safe).
 *
 * Architectural & Accounting Guarantees:
 * - Single source of truth: aggregates live repository streams without creating duplicate ledger documents.
 * - DST, leap-year, and timezone safe via explicit [TimeZone] Calendar arithmetic at 12:00 noon boundaries.
 * - Respects user regional `firstDayOfWeek` (`Calendar.SUNDAY`, `Calendar.MONDAY`, `Calendar.SATURDAY`).
 * - Excludes Transfers, Khata entries, and Savings Contributions from Personal Income & Expense sums.
 * - Never sums different currencies together without explicit FX conversion.
 * - Refunds reduce net Expense for the selected period while remaining visible in chronological timelines.
 */
object FinoraCalendarEngine {

    data class CalendarActivityItem(
        val id: String,
        val sourceEntityId: String,
        val type: CalendarActivityType,
        val title: String,
        val subtitle: String,
        val amountMinor: Long?,
        val currency: String?,
        val isRefund: Boolean = false,
        val timestampEpochMs: Long,
        val dayKey: Long,
        val statusLabel: String? = null,
        val isOverdue: Boolean = false,
        val isPausedOrCompleted: Boolean = false,
        val targetRoute: String,
        val searchText: String
    )

    data class CalendarDayCell(
        val year: Int,
        val monthZeroBased: Int,
        val dayOfMonth: Int,
        val dayKey: Long,
        val epochNoonMs: Long,
        val isCurrentMonth: Boolean,
        val isToday: Boolean,
        val isPast: Boolean,
        val isFuture: Boolean,
        val items: List<CalendarActivityItem>,
        val distinctTypes: List<CalendarActivityType>
    )

    data class CurrencyCalendarMetrics(
        val currency: String,
        val incomeMinor: Long,
        val expenseMinor: Long,
        val transferMinor: Long,
        val netCashflowMinor: Long,
        val upcomingPaymentsMinor: Long,
        val savingsContributionsMinor: Long
    )

    data class CalendarPeriodSummary(
        val primaryCurrency: String,
        val primary: CurrencyCalendarMetrics,
        val otherCurrencies: Map<String, CurrencyCalendarMetrics>
    )

    fun dayKeyForEpoch(
        epochMs: Long,
        timeZone: TimeZone = TimeZone.getDefault()
    ): Long {
        val cal = Calendar.getInstance(timeZone).apply {
            timeInMillis = epochMs
        }
        val year = cal.get(Calendar.YEAR).toLong()
        val month = (cal.get(Calendar.MONTH) + 1).toLong()
        val day = cal.get(Calendar.DAY_OF_MONTH).toLong()
        return year * 10_000L + month * 100L + day
    }

    fun dayKeyFromYmd(year: Int, monthZeroBased: Int, dayOfMonth: Int): Long =
        year.toLong() * 10_000L + (monthZeroBased + 1).toLong() * 100L + dayOfMonth.toLong()

    fun yearFromDayKey(dayKey: Long): Int = (dayKey / 10_000L).toInt()
    fun monthZeroFromDayKey(dayKey: Long): Int = (((dayKey % 10_000L) / 100L).toInt() - 1).coerceIn(0, 11)
    fun dayOfMonthFromDayKey(dayKey: Long): Int = (dayKey % 100L).toInt().coerceIn(1, 31)

    fun epochForDayKeyNoon(
        dayKey: Long,
        timeZone: TimeZone = TimeZone.getDefault()
    ): Long {
        val cal = Calendar.getInstance(timeZone).apply {
            clear()
            set(Calendar.YEAR, yearFromDayKey(dayKey))
            set(Calendar.MONTH, monthZeroFromDayKey(dayKey))
            set(Calendar.DAY_OF_MONTH, dayOfMonthFromDayKey(dayKey))
            set(Calendar.HOUR_OF_DAY, 12)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        return cal.timeInMillis
    }

    fun shiftMonth(year: Int, monthZeroBased: Int, deltaMonths: Int): Pair<Int, Int> {
        val cal = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply {
            clear()
            set(Calendar.YEAR, year)
            set(Calendar.MONTH, monthZeroBased)
            set(Calendar.DAY_OF_MONTH, 1)
            add(Calendar.MONTH, deltaMonths)
        }
        return cal.get(Calendar.YEAR) to cal.get(Calendar.MONTH)
    }

    fun shiftDayKey(
        dayKey: Long,
        deltaDays: Int,
        timeZone: TimeZone = TimeZone.getDefault()
    ): Long {
        val cal = Calendar.getInstance(timeZone).apply {
            timeInMillis = epochForDayKeyNoon(dayKey, timeZone)
            add(Calendar.DAY_OF_YEAR, deltaDays)
        }
        return dayKeyForEpoch(cal.timeInMillis, timeZone)
    }

    fun orderedWeekdayIndices(firstDayOfWeek: Int): List<Int> {
        val start = if (firstDayOfWeek in Calendar.SUNDAY..Calendar.SATURDAY) firstDayOfWeek else Calendar.MONDAY
        return (0 until 7).map { offset -> ((start - 1 + offset) % 7) + 1 }
    }

    fun shortWeekdayLabel(dayOfWeekConst: Int): String = when (dayOfWeekConst) {
        Calendar.SUNDAY -> "Sun"
        Calendar.MONDAY -> "Mon"
        Calendar.TUESDAY -> "Tue"
        Calendar.WEDNESDAY -> "Wed"
        Calendar.THURSDAY -> "Thu"
        Calendar.FRIDAY -> "Fri"
        Calendar.SATURDAY -> "Sat"
        else -> ""
    }

    fun recurringOccurrenceKey(
        paymentId: String,
        dueEpochMs: Long,
        timeZone: TimeZone = TimeZone.getDefault()
    ): String = "${paymentId}_${dayKeyForEpoch(dueEpochMs, timeZone)}"

    fun buildMonthGrid(
        year: Int,
        monthZeroBased: Int,
        firstDayOfWeek: Int,
        todayDayKey: Long,
        itemsByDay: Map<Long, List<CalendarActivityItem>>,
        timeZone: TimeZone = TimeZone.getDefault()
    ): List<CalendarDayCell> {
        val validFirstDay = if (firstDayOfWeek in Calendar.SUNDAY..Calendar.SATURDAY) firstDayOfWeek else Calendar.MONDAY
        val firstOfMonth = Calendar.getInstance(timeZone).apply {
            clear()
            set(Calendar.YEAR, year)
            set(Calendar.MONTH, monthZeroBased)
            set(Calendar.DAY_OF_MONTH, 1)
            set(Calendar.HOUR_OF_DAY, 12)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val daysInMonth = firstOfMonth.getActualMaximum(Calendar.DAY_OF_MONTH)
        val firstDow = firstOfMonth.get(Calendar.DAY_OF_WEEK)
        val leadingDays = (firstDow - validFirstDay + 7) % 7
        val totalSlots = if (leadingDays + daysInMonth > 35) 42 else 35

        val cursor = (firstOfMonth.clone() as Calendar).apply {
            add(Calendar.DAY_OF_MONTH, -leadingDays)
        }

        val cells = ArrayList<CalendarDayCell>(totalSlots)
        repeat(totalSlots) {
            val cy = cursor.get(Calendar.YEAR)
            val cm = cursor.get(Calendar.MONTH)
            val cd = cursor.get(Calendar.DAY_OF_MONTH)
            val key = dayKeyFromYmd(cy, cm, cd)
            val dayItems = itemsByDay[key].orEmpty()
            cells.add(
                CalendarDayCell(
                    year = cy,
                    monthZeroBased = cm,
                    dayOfMonth = cd,
                    dayKey = key,
                    epochNoonMs = cursor.timeInMillis,
                    isCurrentMonth = (cy == year && cm == monthZeroBased),
                    isToday = key == todayDayKey,
                    isPast = key < todayDayKey,
                    isFuture = key > todayDayKey,
                    items = dayItems,
                    distinctTypes = dayItems.map { it.type }.distinct()
                )
            )
            cursor.add(Calendar.DAY_OF_MONTH, 1)
        }
        return cells
    }

    fun buildWeekStrip(
        anchorDayKey: Long,
        firstDayOfWeek: Int,
        todayDayKey: Long,
        itemsByDay: Map<Long, List<CalendarActivityItem>>,
        timeZone: TimeZone = TimeZone.getDefault()
    ): List<CalendarDayCell> {
        val validFirstDay = if (firstDayOfWeek in Calendar.SUNDAY..Calendar.SATURDAY) firstDayOfWeek else Calendar.MONDAY
        val cal = Calendar.getInstance(timeZone).apply {
            timeInMillis = epochForDayKeyNoon(anchorDayKey, timeZone)
        }
        val currentDow = cal.get(Calendar.DAY_OF_WEEK)
        val backOffset = (currentDow - validFirstDay + 7) % 7
        cal.add(Calendar.DAY_OF_MONTH, -backOffset)
        val anchorYear = yearFromDayKey(anchorDayKey)
        val anchorMonth = monthZeroFromDayKey(anchorDayKey)

        return (0 until 7).map {
            val cy = cal.get(Calendar.YEAR)
            val cm = cal.get(Calendar.MONTH)
            val cd = cal.get(Calendar.DAY_OF_MONTH)
            val key = dayKeyFromYmd(cy, cm, cd)
            val dayItems = itemsByDay[key].orEmpty()
            val cell = CalendarDayCell(
                year = cy,
                monthZeroBased = cm,
                dayOfMonth = cd,
                dayKey = key,
                epochNoonMs = cal.timeInMillis,
                isCurrentMonth = (cy == anchorYear && cm == anchorMonth),
                isToday = key == todayDayKey,
                isPast = key < todayDayKey,
                isFuture = key > todayDayKey,
                items = dayItems,
                distinctTypes = dayItems.map { it.type }.distinct()
            )
            cal.add(Calendar.DAY_OF_MONTH, 1)
            cell
        }
    }

    fun buildAllActivities(
        transactions: List<TransactionDoc>,
        khataEntries: List<KhataEntryDoc>,
        contacts: List<WorkspaceContactDoc>,
        recurringPayments: List<RecurringPaymentDoc>,
        debtsAndBills: List<DebtOrBillDoc>,
        savingsGoals: List<SavingsGoalDoc>,
        savingsContributions: List<SavingsContributionDoc>,
        reminders: List<FinancialReminderDoc>,
        accounts: List<AccountDoc>,
        nowEpochMs: Long = System.currentTimeMillis(),
        timeZone: TimeZone = TimeZone.getDefault()
    ): List<CalendarActivityItem> {
        val todayKey = dayKeyForEpoch(nowEpochMs, timeZone)
        val contactMap = contacts.associateBy { it.id }
        val accountMap = accounts.associateBy { it.id }
        val goalMap = savingsGoals.associateBy { it.id }
        val dedupContributions = FinoraSavingsEngine.deduplicateContributions(savingsContributions)
        val results = ArrayList<CalendarActivityItem>(
            transactions.size + khataEntries.size + recurringPayments.size +
                debtsAndBills.size + dedupContributions.size + savingsGoals.size + reminders.size
        )

        // 1, 2, 3: Transactions (Income, Expense/Refund, Transfer)
        transactions.forEach { tx ->
            if (tx.dateEpochMs <= 0L) return@forEach
            val accName = accountMap[tx.accountId]?.name.orEmpty()
            val destAccName = tx.toAccountId?.let { accountMap[it]?.name }.orEmpty()
            val kind = tx.resolvedKind()
            val type = when (kind) {
                TransactionKind.INCOME -> CalendarActivityType.INCOME
                TransactionKind.TRANSFER -> CalendarActivityType.TRANSFER
                TransactionKind.EXPENSE, TransactionKind.REFUND -> CalendarActivityType.EXPENSE
            }
            val sub = buildString {
                append(tx.category)
                if (accName.isNotBlank()) {
                    append(" • ")
                    append(accName)
                }
                if (kind == TransactionKind.TRANSFER && destAccName.isNotBlank()) {
                    append(" → ")
                    append(destAccName)
                }
                if (kind == TransactionKind.REFUND) {
                    append(" • Refund")
                }
            }
            val status = if (kind == TransactionKind.REFUND) "Refund" else null
            results.add(
                CalendarActivityItem(
                    id = "cal_tx_${tx.id}",
                    sourceEntityId = tx.id,
                    type = type,
                    title = tx.title,
                    subtitle = sub,
                    amountMinor = tx.amountMinor,
                    currency = tx.currency,
                    isRefund = kind == TransactionKind.REFUND,
                    timestampEpochMs = tx.dateEpochMs,
                    dayKey = dayKeyForEpoch(tx.dateEpochMs, timeZone),
                    statusLabel = status,
                    targetRoute = FinoraRoutes.transactionDetail(tx.id),
                    searchText = listOf(tx.title, tx.category, accName, destAccName, tx.notes.orEmpty(), kind.label)
                        .joinToString(" ").lowercase()
                )
            )
        }

        // 4: Digital Khata
        khataEntries.forEach { entry ->
            if (entry.dateEpochMs <= 0L) return@forEach
            val customer = contactMap[entry.contactId]
            val customerName = customer?.fullName?.ifBlank { "Khata Party" } ?: "Khata Party"
            val dir = entry.resolvedDirection()
            val dirText = when (dir) {
                KhataDirection.GIVEN -> "You Gave"
                KhataDirection.RECEIVED -> "You Got"
                KhataDirection.SETTLEMENT -> "Settlement"
            }
            results.add(
                CalendarActivityItem(
                    id = "cal_khata_${entry.id}",
                    sourceEntityId = entry.id,
                    type = CalendarActivityType.KHATA,
                    title = "$customerName • $dirText",
                    subtitle = entry.note?.takeIf { it.isNotBlank() } ?: "Digital Khata ledger entry",
                    amountMinor = entry.amountMinor,
                    currency = entry.currency,
                    timestampEpochMs = entry.dateEpochMs,
                    dayKey = dayKeyForEpoch(entry.dateEpochMs, timeZone),
                    statusLabel = if (entry.settled) "Settled" else dirText,
                    isPausedOrCompleted = entry.settled,
                    targetRoute = FinoraRoutes.khataPersonLedger(entry.contactId),
                    searchText = listOf(customerName, customer?.phoneNumber.orEmpty(), dirText, entry.note.orEmpty(), "khata")
                        .joinToString(" ").lowercase()
                )
            )
        }

        // 5: Recurring Payments
        recurringPayments.forEach { rec ->
            if (rec.nextDueEpochMs <= 0L) return@forEach
            val key = dayKeyForEpoch(rec.nextDueEpochMs, timeZone)
            val overdue = rec.active && key < todayKey
            val dueToday = rec.active && key == todayKey
            val status = when {
                !rec.active -> "Paused"
                overdue -> "Overdue"
                dueToday -> "Due Today"
                else -> rec.resolvedFrequency().label
            }
            results.add(
                CalendarActivityItem(
                    id = "cal_rec_${rec.id}",
                    sourceEntityId = rec.id,
                    type = CalendarActivityType.RECURRING,
                    title = rec.name,
                    subtitle = "${rec.category} • ${rec.resolvedFrequency().label}",
                    amountMinor = rec.amountMinor,
                    currency = rec.currency,
                    timestampEpochMs = rec.nextDueEpochMs,
                    dayKey = key,
                    statusLabel = status,
                    isOverdue = overdue,
                    isPausedOrCompleted = !rec.active,
                    targetRoute = FinoraRoutes.PERSONAL_RECURRING,
                    searchText = listOf(rec.name, rec.category, rec.resolvedFrequency().label, rec.notes.orEmpty(), "recurring")
                        .joinToString(" ").lowercase()
                )
            )
        }

        // 6: Bills & Debts (with explicit epoch or strict parsed date)
        debtsAndBills.forEach { bill ->
            val epochMs = bill.dueEpochMs?.takeIf { it > 0L }
                ?: bill.dueDateLabel?.let { FinoraSavingsEngine.parseStrictDateEpochMs(it, timeZone) }
                ?: return@forEach
            val key = dayKeyForEpoch(epochMs, timeZone)
            val isPaid = bill.status.equals("PAID", ignoreCase = true) || bill.remainingMinor <= 0L
            val overdue = !isPaid && key < todayKey
            val status = when {
                isPaid -> "Paid"
                overdue -> "Overdue"
                key == todayKey -> "Due Today"
                else -> "Upcoming"
            }
            val typeLabel = when (bill.recordType) {
                "LOAN" -> "Loan / EMI"
                "CREDIT_DUE" -> "Credit Due"
                else -> "Bill"
            }
            results.add(
                CalendarActivityItem(
                    id = "cal_bill_${bill.id}",
                    sourceEntityId = bill.id,
                    type = CalendarActivityType.BILL_DEBT,
                    title = bill.title,
                    subtitle = "$typeLabel${bill.dueDateLabel?.let { " • $it" } ?: ""}",
                    amountMinor = if (isPaid) bill.totalMinor else bill.remainingMinor,
                    currency = bill.currency,
                    timestampEpochMs = epochMs,
                    dayKey = key,
                    statusLabel = status,
                    isOverdue = overdue,
                    isPausedOrCompleted = isPaid,
                    targetRoute = FinoraRoutes.PERSONAL_BILLS,
                    searchText = listOf(bill.title, typeLabel, bill.dueDateLabel.orEmpty(), status)
                        .joinToString(" ").lowercase()
                )
            )
        }

        // 7: Savings Contributions
        dedupContributions.forEach { contrib ->
            if (contrib.dateEpochMs <= 0L) return@forEach
            val goalName = goalMap[contrib.goalId]?.name?.ifBlank { "Savings Goal" } ?: "Savings Goal"
            val accName = contrib.sourceAccountId?.let { accountMap[it]?.name }
            val sub = buildString {
                append(if (contrib.sourceAccountId != null && accName != null) "From $accName" else "Manual progress")
                contrib.note?.takeIf { it.isNotBlank() }?.let { append(" • $it") }
            }
            results.add(
                CalendarActivityItem(
                    id = "cal_sc_${contrib.id}",
                    sourceEntityId = contrib.goalId,
                    type = CalendarActivityType.SAVINGS_CONTRIBUTION,
                    title = "Saved to $goalName",
                    subtitle = sub,
                    amountMinor = contrib.amountMinor,
                    currency = contrib.currency,
                    timestampEpochMs = contrib.dateEpochMs,
                    dayKey = dayKeyForEpoch(contrib.dateEpochMs, timeZone),
                    statusLabel = "Savings",
                    targetRoute = FinoraRoutes.savingsGoalDetail(contrib.goalId),
                    searchText = listOf(goalName, accName.orEmpty(), contrib.note.orEmpty(), "savings contribution")
                        .joinToString(" ").lowercase()
                )
            )
        }

        // 8: Savings Goal Target Dates
        savingsGoals.forEach { goal ->
            val targetMs = FinoraSavingsEngine.resolveGoalTargetEpochMs(goal, timeZone) ?: return@forEach
            val key = dayKeyForEpoch(targetMs, timeZone)
            val status = goal.resolvedStatus()
            val remaining = (goal.targetMinor - goal.savedMinor).coerceAtLeast(0L)
            val overdue = status == SavingsGoalStatus.ACTIVE && remaining > 0L && key < todayKey
            results.add(
                CalendarActivityItem(
                    id = "cal_goaltgt_${goal.id}",
                    sourceEntityId = goal.id,
                    type = CalendarActivityType.SAVINGS_TARGET,
                    title = "Goal Target: ${goal.name}",
                    subtitle = "${goal.category} • ${status.label}",
                    amountMinor = goal.targetMinor,
                    currency = goal.currency,
                    timestampEpochMs = targetMs,
                    dayKey = key,
                    statusLabel = if (overdue) "Target Passed" else status.label,
                    isOverdue = overdue,
                    isPausedOrCompleted = (status == SavingsGoalStatus.COMPLETED || status == SavingsGoalStatus.ARCHIVED || status == SavingsGoalStatus.PAUSED),
                    targetRoute = FinoraRoutes.savingsGoalDetail(goal.id),
                    searchText = listOf(goal.name, goal.category, goal.description.orEmpty(), "goal target", status.label)
                        .joinToString(" ").lowercase()
                )
            )
        }

        // 9: User-Created Financial Reminders
        reminders.forEach { rem ->
            if (rem.dueEpochMs <= 0L) return@forEach
            val key = dayKeyForEpoch(rem.dueEpochMs, timeZone)
            val overdue = !rem.completed && rem.enabled && key < todayKey
            val status = when {
                rem.completed -> "Done"
                !rem.enabled -> "Muted"
                overdue -> "Overdue"
                else -> "Reminder"
            }
            results.add(
                CalendarActivityItem(
                    id = "cal_rem_${rem.id}",
                    sourceEntityId = rem.id,
                    type = CalendarActivityType.REMINDER,
                    title = rem.title,
                    subtitle = rem.notes?.takeIf { it.isNotBlank() } ?: "Personal financial reminder",
                    amountMinor = null,
                    currency = null,
                    timestampEpochMs = rem.dueEpochMs,
                    dayKey = key,
                    statusLabel = status,
                    isOverdue = overdue,
                    isPausedOrCompleted = rem.completed || !rem.enabled,
                    targetRoute = FinoraRoutes.PERSONAL_CALENDAR,
                    searchText = listOf(rem.title, rem.notes.orEmpty(), status, "reminder")
                        .joinToString(" ").lowercase()
                )
            )
        }

        return results.sortedWith(
            compareBy<CalendarActivityItem> { it.timestampEpochMs }.thenBy { it.type.ordinal }.thenBy { it.title }
        )
    }

    fun filterActivities(
        items: List<CalendarActivityItem>,
        selectedTypes: Set<CalendarActivityType>,
        searchQuery: String
    ): List<CalendarActivityItem> {
        val cleanQuery = searchQuery.trim().lowercase()
        return items.filter { item ->
            val typeOk = selectedTypes.isEmpty() || item.type in selectedTypes
            val queryOk = cleanQuery.isEmpty() || item.searchText.contains(cleanQuery)
            typeOk && queryOk
        }
    }

    fun groupByDay(items: List<CalendarActivityItem>): Map<Long, List<CalendarActivityItem>> =
        items.groupBy { it.dayKey }

    fun computePeriodSummary(
        dayKeys: Set<Long>,
        items: List<CalendarActivityItem>,
        primaryCurrency: String
    ): CalendarPeriodSummary {
        val targetPrimary = primaryCurrency.trim().uppercase().ifBlank { "INR" }
        val filtered = items.filter { it.dayKey in dayKeys }

        val incomeMap = linkedMapOf<String, Long>()
        val grossExpenseMap = linkedMapOf<String, Long>()
        val refundMap = linkedMapOf<String, Long>()
        val transferMap = linkedMapOf<String, Long>()
        val upcomingMap = linkedMapOf<String, Long>()
        val savingsMap = linkedMapOf<String, Long>()
        val seenCurrencies = linkedSetOf<String>()

        filtered.forEach { item ->
            val amt = item.amountMinor ?: return@forEach
            if (amt <= 0L) return@forEach
            val curr = item.currency?.trim()?.uppercase()?.ifBlank { targetPrimary } ?: targetPrimary
            seenCurrencies.add(curr)

            when (item.type) {
                CalendarActivityType.INCOME -> {
                    incomeMap[curr] = Math.addExact(incomeMap[curr] ?: 0L, amt)
                }
                CalendarActivityType.EXPENSE -> {
                    if (item.isRefund) {
                        refundMap[curr] = Math.addExact(refundMap[curr] ?: 0L, amt)
                    } else {
                        grossExpenseMap[curr] = Math.addExact(grossExpenseMap[curr] ?: 0L, amt)
                    }
                }
                CalendarActivityType.TRANSFER -> {
                    transferMap[curr] = Math.addExact(transferMap[curr] ?: 0L, amt)
                }
                CalendarActivityType.RECURRING, CalendarActivityType.BILL_DEBT -> {
                    if (!item.isPausedOrCompleted) {
                        upcomingMap[curr] = Math.addExact(upcomingMap[curr] ?: 0L, amt)
                    }
                }
                CalendarActivityType.SAVINGS_CONTRIBUTION -> {
                    savingsMap[curr] = Math.addExact(savingsMap[curr] ?: 0L, amt)
                }
                // KHATA, SAVINGS_TARGET, REMINDER never inflate income/expense/upcoming cashflow
                CalendarActivityType.KHATA, CalendarActivityType.SAVINGS_TARGET, CalendarActivityType.REMINDER -> Unit
            }
        }

        fun buildMetrics(curr: String): CurrencyCalendarMetrics {
            val inc = incomeMap[curr] ?: 0L
            val grossExp = grossExpenseMap[curr] ?: 0L
            val ref = refundMap[curr] ?: 0L
            val netExp = (grossExp - ref).coerceAtLeast(0L)
            return CurrencyCalendarMetrics(
                currency = curr,
                incomeMinor = inc,
                expenseMinor = netExp,
                transferMinor = transferMap[curr] ?: 0L,
                netCashflowMinor = inc - netExp,
                upcomingPaymentsMinor = upcomingMap[curr] ?: 0L,
                savingsContributionsMinor = savingsMap[curr] ?: 0L
            )
        }

        val primaryMetrics = buildMetrics(targetPrimary)
        val others = linkedMapOf<String, CurrencyCalendarMetrics>()
        seenCurrencies.filter { it != targetPrimary }.sorted().forEach { other ->
            others[other] = buildMetrics(other)
        }

        return CalendarPeriodSummary(
            primaryCurrency = targetPrimary,
            primary = primaryMetrics,
            otherCurrencies = others
        )
    }
}
