package com.example.core.domain

import com.example.core.firebase.SavingsContributionDoc
import com.example.core.firebase.SavingsGoalDoc
import com.example.core.firebase.SavingsGoalStatus
import java.math.BigDecimal
import java.math.RoundingMode
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/**
 * Pure Kotlin Savings Planning & Accounting Engine (minSdk 24+ safe, zero Android imports).
 *
 * Financial correctness guarantees:
 * - Never sums multi-currency savings targets or saved amounts into a single number without FX conversion.
 * - Never confuses account cash balances with savings goal contributions.
 * - Deduplicates offline-cached and cloud-synced contributions using idempotency keys.
 * - Computes honest weekly/monthly pace projections from actual saved amounts and target dates.
 */
object FinoraSavingsEngine {

    data class CurrencySavingsRollup(
        val currency: String,
        val activeSavedMinor: Long,
        val activeTargetMinor: Long,
        val activeRemainingMinor: Long,
        val overallPercent: Int,
        val allGoalsSavedMinor: Long,
        val allGoalsTargetMinor: Long
    )

    data class WorkspaceSavingsSummary(
        val primaryCurrency: String,
        val primaryRollup: CurrencySavingsRollup,
        val otherCurrencyRollups: Map<String, CurrencySavingsRollup>,
        val activeCount: Int,
        val completedCount: Int,
        val pausedCount: Int,
        val archivedCount: Int,
        val totalGoalsCount: Int
    )

    data class GoalPlanningMetrics(
        val goalId: String,
        val status: SavingsGoalStatus,
        val targetMinor: Long,
        val savedMinor: Long,
        val remainingMinor: Long,
        val percentComplete: Int,
        val resolvedTargetEpochMs: Long?,
        val remainingDays: Long?,
        val requiredWeeklyMinor: Long?,
        val requiredMonthlyMinor: Long?,
        val isApproachingDeadline: Boolean,
        val isOverdue: Boolean,
        val guidanceSummary: String
    )

    fun deduplicateContributions(contributions: List<SavingsContributionDoc>): List<SavingsContributionDoc> {
        if (contributions.isEmpty()) return emptyList()
        val seen = linkedMapOf<String, SavingsContributionDoc>()
        contributions.forEach { item ->
            val dedupKey = item.idempotencyKey.trim().ifBlank { item.id }
            val existing = seen[dedupKey]
            if (existing == null || item.revision >= existing.revision) {
                seen[dedupKey] = item
            }
        }
        return seen.values.sortedByDescending { it.dateEpochMs }
    }

    fun computeWorkspaceSummary(
        goals: List<SavingsGoalDoc>,
        primaryCurrency: String
    ): WorkspaceSavingsSummary {
        val targetPrimary = primaryCurrency.trim().uppercase().ifBlank { "INR" }
        var activeCount = 0
        var completedCount = 0
        var pausedCount = 0
        var archivedCount = 0

        val activeByCurrency = linkedMapOf<String, MutableList<SavingsGoalDoc>>()
        val allByCurrency = linkedMapOf<String, MutableList<SavingsGoalDoc>>()

        goals.forEach { goal ->
            val status = goal.resolvedStatus()
            when (status) {
                SavingsGoalStatus.ACTIVE -> activeCount++
                SavingsGoalStatus.COMPLETED -> completedCount++
                SavingsGoalStatus.PAUSED -> pausedCount++
                SavingsGoalStatus.ARCHIVED -> archivedCount++
            }
            val curr = goal.currency.trim().uppercase().ifBlank { targetPrimary }
            allByCurrency.getOrPut(curr) { mutableListOf() }.add(goal)
            if (status == SavingsGoalStatus.ACTIVE) {
                activeByCurrency.getOrPut(curr) { mutableListOf() }.add(goal)
            }
        }

        fun buildRollup(curr: String): CurrencySavingsRollup {
            val activeList = activeByCurrency[curr].orEmpty()
            val allList = allByCurrency[curr].orEmpty()
            val activeSaved = activeList.fold(0L) { acc, g -> Math.addExact(acc, g.savedMinor.coerceAtLeast(0L)) }
            val activeTarget = activeList.fold(0L) { acc, g -> Math.addExact(acc, g.targetMinor.coerceAtLeast(0L)) }
            val activeRemaining = activeList.fold(0L) { acc, g ->
                Math.addExact(acc, (g.targetMinor - g.savedMinor).coerceAtLeast(0L))
            }
            val pct = if (activeTarget > 0L) {
                BigDecimal.valueOf(activeSaved)
                    .multiply(BigDecimal.valueOf(100L))
                    .divide(BigDecimal.valueOf(activeTarget), 0, RoundingMode.HALF_UP)
                    .intValueExact()
                    .coerceIn(0, 100)
            } else if (completedCount > 0 && activeList.isEmpty()) {
                100
            } else {
                0
            }
            val allSaved = allList.fold(0L) { acc, g -> Math.addExact(acc, g.savedMinor.coerceAtLeast(0L)) }
            val allTarget = allList.fold(0L) { acc, g -> Math.addExact(acc, g.targetMinor.coerceAtLeast(0L)) }
            return CurrencySavingsRollup(
                currency = curr,
                activeSavedMinor = activeSaved,
                activeTargetMinor = activeTarget,
                activeRemainingMinor = activeRemaining,
                overallPercent = pct,
                allGoalsSavedMinor = allSaved,
                allGoalsTargetMinor = allTarget
            )
        }

        val primaryRollup = buildRollup(targetPrimary)
        val others = linkedMapOf<String, CurrencySavingsRollup>()
        allByCurrency.keys.filter { it != targetPrimary }.sorted().forEach { otherCurr ->
            others[otherCurr] = buildRollup(otherCurr)
        }

        return WorkspaceSavingsSummary(
            primaryCurrency = targetPrimary,
            primaryRollup = primaryRollup,
            otherCurrencyRollups = others,
            activeCount = activeCount,
            completedCount = completedCount,
            pausedCount = pausedCount,
            archivedCount = archivedCount,
            totalGoalsCount = goals.size
        )
    }

    fun computeGoalPlanning(
        goal: SavingsGoalDoc,
        nowEpochMs: Long = System.currentTimeMillis(),
        timeZone: TimeZone = TimeZone.getDefault()
    ): GoalPlanningMetrics {
        val status = goal.resolvedStatus()
        val safeTarget = goal.targetMinor.coerceAtLeast(1L)
        val progress = FinoraDomainEngine.computeSavingsGoalProgress(safeTarget, goal.savedMinor)
        val resolvedTargetMs = resolveGoalTargetEpochMs(goal, timeZone)

        val remainingDays: Long? = resolvedTargetMs?.let { targetMs ->
            calendarDayDiff(nowEpochMs, targetMs, timeZone)
        }

        val isOverdue = status == SavingsGoalStatus.ACTIVE &&
            progress.remainingMinor > 0L &&
            remainingDays != null &&
            remainingDays < 0L

        val isApproaching = status == SavingsGoalStatus.ACTIVE &&
            progress.remainingMinor > 0L &&
            remainingDays != null &&
            remainingDays in 0L..14L

        val canProjectPace = status == SavingsGoalStatus.ACTIVE &&
            progress.remainingMinor > 0L &&
            remainingDays != null &&
            remainingDays >= 0L

        val weeklyRequired: Long?
        val monthlyRequired: Long?
        if (canProjectPace && remainingDays != null) {
            if (remainingDays <= 0L) {
                weeklyRequired = progress.remainingMinor
                monthlyRequired = progress.remainingMinor
            } else {
                val weeksRemaining = ((remainingDays + 6L) / 7L).coerceAtLeast(1L)
                val monthsRemaining = ((remainingDays + 29L) / 30L).coerceAtLeast(1L)
                weeklyRequired = ceilDivide(progress.remainingMinor, weeksRemaining)
                monthlyRequired = ceilDivide(progress.remainingMinor, monthsRemaining)
            }
        } else {
            weeklyRequired = null
            monthlyRequired = null
        }

        val guidance = when {
            status == SavingsGoalStatus.ARCHIVED -> "Archived goal — kept for historical records."
            status == SavingsGoalStatus.PAUSED -> "Paused — resume whenever you are ready to continue saving."
            status == SavingsGoalStatus.COMPLETED || progress.isCompleted -> "Target reached! All contributions are preserved in your log."
            isOverdue && remainingDays != null ->
                "Target date passed ${kotlin.math.abs(remainingDays)} day(s) ago. Adjust your target date or add contributions when ready."
            remainingDays == 0L -> "Target date is today. ${if (progress.remainingMinor > 0L) "Remaining balance tracked above." else "Goal funded."}"
            isApproaching && remainingDays != null ->
                "Approaching deadline: $remainingDays day(s) remaining."
            remainingDays != null ->
                "$remainingDays day(s) left toward target date."
            else ->
                "Add a target date anytime to view suggested weekly and monthly saving estimates."
        }

        return GoalPlanningMetrics(
            goalId = goal.id,
            status = status,
            targetMinor = safeTarget,
            savedMinor = progress.savedMinor,
            remainingMinor = progress.remainingMinor,
            percentComplete = progress.percentComplete,
            resolvedTargetEpochMs = resolvedTargetMs,
            remainingDays = remainingDays,
            requiredWeeklyMinor = weeklyRequired,
            requiredMonthlyMinor = monthlyRequired,
            isApproachingDeadline = isApproaching,
            isOverdue = isOverdue,
            guidanceSummary = guidance
        )
    }

    fun resolveGoalTargetEpochMs(
        goal: SavingsGoalDoc,
        timeZone: TimeZone = TimeZone.getDefault()
    ): Long? {
        goal.targetDateEpochMs?.takeIf { it > 0L }?.let { return it }
        val label = goal.targetDateLabel?.trim().orEmpty()
        if (label.isEmpty()) return null
        return parseStrictDateEpochMs(label, timeZone)
    }

    /**
     * Strictly parses user-entered target dates without lenient calendar rollover
     * (e.g., rejects Feb 30 or Feb 29 on non-leap years). Returns epoch millis at 12:00 noon
     * in [timeZone] to stay resilient across DST transitions.
     */
    fun parseStrictDateEpochMs(
        raw: String,
        timeZone: TimeZone = TimeZone.getDefault()
    ): Long? {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return null
        val patterns = listOf("yyyy-MM-dd", "dd/MM/yyyy", "MM/dd/yyyy", "dd-MM-yyyy", "dd MMM yyyy", "MMM yyyy")
        for (pattern in patterns) {
            val parsed = runCatching {
                val sdf = SimpleDateFormat(pattern, Locale.ENGLISH).apply {
                    isLenient = false
                    this.timeZone = timeZone
                }
                sdf.parse(trimmed)
            }.getOrNull()
            if (parsed != null) {
                val cal = Calendar.getInstance(timeZone).apply {
                    time = parsed
                    if (pattern == "MMM yyyy") {
                        set(Calendar.DAY_OF_MONTH, getActualMaximum(Calendar.DAY_OF_MONTH))
                    }
                    set(Calendar.HOUR_OF_DAY, 12)
                    set(Calendar.MINUTE, 0)
                    set(Calendar.SECOND, 0)
                    set(Calendar.MILLISECOND, 0)
                }
                return cal.timeInMillis
            }
        }
        return null
    }

    fun formatEpochDate(
        epochMs: Long,
        pattern: String = "dd MMM yyyy",
        timeZone: TimeZone = TimeZone.getDefault()
    ): String {
        val sdf = SimpleDateFormat(pattern, Locale.ENGLISH).apply {
            this.timeZone = timeZone
        }
        return sdf.format(Date(epochMs))
    }

    fun calendarDayDiff(
        fromEpochMs: Long,
        toEpochMs: Long,
        timeZone: TimeZone = TimeZone.getDefault()
    ): Long {
        val fromCal = Calendar.getInstance(timeZone).apply {
            timeInMillis = fromEpochMs
            set(Calendar.HOUR_OF_DAY, 12)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val toCal = Calendar.getInstance(timeZone).apply {
            timeInMillis = toEpochMs
            set(Calendar.HOUR_OF_DAY, 12)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val diffMs = toCal.timeInMillis - fromCal.timeInMillis
        return Math.round(diffMs.toDouble() / 86_400_000.0)
    }

    private fun ceilDivide(numerator: Long, denominator: Long): Long {
        require(denominator > 0L)
        return (numerator + denominator - 1L) / denominator
    }
}
