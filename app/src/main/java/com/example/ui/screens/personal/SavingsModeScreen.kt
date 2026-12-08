package com.example.ui.screens.personal

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import com.example.ui.icons.DeleteOutline
import com.example.ui.icons.DirectionsCar
import androidx.compose.material.icons.rounded.Edit
import com.example.ui.icons.FlightTakeoff
import androidx.compose.material.icons.rounded.Home
import com.example.ui.icons.LaptopMac
import com.example.ui.icons.Savings
import com.example.ui.icons.School
import com.example.ui.icons.Shield
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.core.domain.FinoraSavingsEngine
import com.example.core.firebase.AccountDoc
import com.example.core.firebase.SavingsContributionDoc
import com.example.core.firebase.SavingsContributionMode
import com.example.core.firebase.SavingsGoalDoc
import com.example.core.firebase.SavingsGoalStatus
import com.example.core.localization.CountryRegionCatalog
import com.example.core.money.MoneyAmount
import com.example.core.preferences.UserUiPreferences
import com.example.ui.components.AurevaButton
import com.example.ui.components.AurevaButtonSize
import com.example.ui.components.AurevaButtonVariant
import com.example.ui.components.AurevaHeroCard
import com.example.ui.components.EditorialDestructiveConfirmDialog
import com.example.ui.components.EditorialEmptyState
import com.example.ui.components.EditorialLedgerSection
import com.example.ui.components.EditorialPageHeader
import com.example.ui.components.EditorialSectionHeader
import com.example.ui.components.ExpandableFinoraSection
import com.example.ui.components.RealBudgetProgressBar
import com.example.ui.components.StatusPill
import com.example.ui.components.StatusPillTone
import com.example.ui.theme.FinancialTextStyles
import com.example.ui.tokens.AurevaSpacing
import com.example.ui.tokens.LocalAurevaColors
import java.util.TimeZone

data class RichGoalInput(
    val name: String,
    val targetInput: String,
    val currency: String,
    val description: String?,
    val category: String,
    val targetDateLabel: String?,
    val targetDateEpochMs: Long?,
    val initialContributionInput: String,
    val initialFundingMode: SavingsContributionMode,
    val initialSourceAccount: AccountDoc?
)

internal fun goalCategoryIcon(category: String): ImageVector = when (category.trim().lowercase()) {
    "education" -> Icons.Rounded.School
    "travel" -> Icons.Rounded.FlightTakeoff
    "emergency fund" -> Icons.Rounded.Shield
    "technology" -> Icons.Rounded.LaptopMac
    "vehicle" -> Icons.Rounded.DirectionsCar
    "home" -> Icons.Rounded.Home
    else -> Icons.Rounded.Savings
}

internal fun formatGoalMoney(minor: Long, currency: String, prefs: UserUiPreferences): String =
    MoneyAmount(minor, currency).formatWithConfig(
        grouping = prefs.digitGrouping,
        placement = prefs.currencyPlacement,
        precisionOverride = CountryRegionCatalog.currencyScale(currency)
    )

/**
 * Dedicated Savings Mode screen displaying active, paused, completed, and archived goals,
 * isolated multi-currency progress summaries, pace projections, and real contribution tracking.
 */
@Composable
fun SavingsGoalsScreen(
    goals: List<SavingsGoalDoc>,
    canWrite: Boolean,
    onAddGoal: (String, String, String?, (String?) -> Unit) -> Unit,
    onContribute: (SavingsGoalDoc, String, (String?) -> Unit) -> Unit,
    onDeleteGoal: (SavingsGoalDoc) -> Unit,
    onBack: () -> Unit,
    onEditGoal: (SavingsGoalDoc, String, String, String?, (String?) -> Unit) -> Unit = { _, _, _, _, cb -> cb(null) },
    contributions: List<SavingsContributionDoc> = emptyList(),
    accounts: List<AccountDoc> = emptyList(),
    prefs: UserUiPreferences = UserUiPreferences(),
    onOpenGoalDetail: ((String) -> Unit)? = null,
    onAddRichGoal: ((RichGoalInput, (String?) -> Unit) -> Unit)? = null,
    onEditRichGoal: ((SavingsGoalDoc, RichGoalInput, (String?) -> Unit) -> Unit)? = null,
    onAddRichContribution: ((SavingsGoalDoc, String, SavingsContributionMode, AccountDoc?, Long, String?, (String?) -> Unit) -> Unit)? = null
) {
    val extended = LocalAurevaColors.current
    val tz = remember(prefs.timeZoneId) { TimeZone.getTimeZone(prefs.resolvedTimeZoneId()) }
    val summary = remember(goals, prefs.primaryCurrency) {
        FinoraSavingsEngine.computeWorkspaceSummary(goals, prefs.primaryCurrency)
    }

    var showAdd by remember { mutableStateOf(false) }
    var editingGoal by remember { mutableStateOf<SavingsGoalDoc?>(null) }
    var activeGoalForContrib by remember { mutableStateOf<SavingsGoalDoc?>(null) }
    var pendingDeleteGoal by remember { mutableStateOf<SavingsGoalDoc?>(null) }

    val activeGoals = remember(goals) { goals.filter { it.resolvedStatus() == SavingsGoalStatus.ACTIVE } }
    val pausedGoals = remember(goals) { goals.filter { it.resolvedStatus() == SavingsGoalStatus.PAUSED } }
    val completedGoals = remember(goals) { goals.filter { it.resolvedStatus() == SavingsGoalStatus.COMPLETED } }
    val archivedGoals = remember(goals) { goals.filter { it.resolvedStatus() == SavingsGoalStatus.ARCHIVED } }

    if (pendingDeleteGoal != null) {
        val target = pendingDeleteGoal!!
        EditorialDestructiveConfirmDialog(
            title = "Delete Savings Goal?",
            message = "This permanently removes '${target.name}' from your savings goals without modifying bank balances.",
            onConfirm = {
                pendingDeleteGoal = null
                onDeleteGoal(target)
            },
            onDismiss = { pendingDeleteGoal = null }
        )
    }

    if (showAdd || editingGoal != null) {
        SavingsGoalFormDialog(
            existingGoal = editingGoal,
            defaultCurrency = prefs.primaryCurrency,
            accounts = accounts,
            timeZone = tz,
            onDismiss = {
                showAdd = false
                editingGoal = null
            },
            onSave = { input, cb ->
                val targetEdit = editingGoal
                if (targetEdit != null) {
                    if (onEditRichGoal != null) {
                        onEditRichGoal(targetEdit, input, cb)
                    } else {
                        onEditGoal(targetEdit, input.name, input.targetInput, input.targetDateLabel, cb)
                    }
                } else {
                    if (onAddRichGoal != null) {
                        onAddRichGoal(input, cb)
                    } else {
                        onAddGoal(input.name, input.targetInput, input.targetDateLabel, cb)
                    }
                }
            }
        )
    }

    if (activeGoalForContrib != null) {
        val g = activeGoalForContrib!!
        SavingsContributionDialog(
            goal = g,
            accounts = accounts,
            prefs = prefs,
            onDismiss = { activeGoalForContrib = null },
            onSave = { amtInput, mode, sourceAcc, dateMs, note, cb ->
                if (onAddRichContribution != null) {
                    onAddRichContribution(g, amtInput, mode, sourceAcc, dateMs, note, cb)
                } else {
                    onContribute(g, amtInput, cb)
                }
            }
        )
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .testTag("savings_goals_screen"),
        contentPadding = PaddingValues(AurevaSpacing.md),
        verticalArrangement = Arrangement.spacedBy(AurevaSpacing.md)
    ) {
        item(key = "goals_header") {
            EditorialPageHeader(
                eyebrow = "PLANNING",
                title = "Savings Mode",
                subtitle = "Goal reserves stay separate from bank & cash balances",
                onBack = onBack,
                trailing = if (canWrite) {
                    {
                        AurevaButton(
                            text = "New Goal",
                            onClick = {
                                editingGoal = null
                                showAdd = true
                            },
                            size = AurevaButtonSize.SMALL,
                            leadingIcon = Icons.Rounded.Add,
                            testTag = "savings_new_goal_button"
                        )
                    }
                } else null
            )
        }

        if (goals.isNotEmpty()) {
            item(key = "savings_summary_hero") {
                SavingsOverviewHeroCard(
                    summary = summary,
                    prefs = prefs,
                    hideAmounts = prefs.hideBalanceOnDashboard
                )
            }
        }

        if (goals.isEmpty()) {
            item(key = "goals_empty") {
                EditorialEmptyState(
                    title = "Build purposeful savings",
                    message = "Create your first goal — emergency buffer, travel, education, or home — and track real contributions over time.",
                    primaryActionLabel = if (canWrite) "Create Savings Goal" else null,
                    onPrimaryAction = if (canWrite) ({
                        editingGoal = null
                        showAdd = true
                    }) else null,
                    actionTestTag = "savings_empty_cta"
                )
            }
        } else {
            if (activeGoals.isNotEmpty()) {
                item(key = "active_goals_section_header") {
                    EditorialSectionHeader(
                        eyebrow = "IN PROGRESS",
                        title = "Active Goals (${activeGoals.size})"
                    )
                }
                items(
                    items = activeGoals,
                    key = { g -> "goal_active_${g.id.ifBlank { g.name }}" }
                ) { g ->
                    val planning = remember(g, tz) { FinoraSavingsEngine.computeGoalPlanning(g, timeZone = tz) }
                    SavingsGoalListCard(
                        goal = g,
                        planning = planning,
                        prefs = prefs,
                        canWrite = canWrite,
                        onOpenDetail = { onOpenGoalDetail?.invoke(g.id) },
                        onEdit = { editingGoal = g },
                        onContribute = { activeGoalForContrib = g },
                        onDelete = { pendingDeleteGoal = g }
                    )
                }
            }

            if (pausedGoals.isNotEmpty()) {
                item(key = "paused_goals_section_header") {
                    EditorialSectionHeader(
                        eyebrow = "ON HOLD",
                        title = "Paused Goals (${pausedGoals.size})"
                    )
                }
                items(
                    items = pausedGoals,
                    key = { g -> "goal_paused_${g.id.ifBlank { g.name }}" }
                ) { g ->
                    val planning = remember(g, tz) { FinoraSavingsEngine.computeGoalPlanning(g, timeZone = tz) }
                    SavingsGoalListCard(
                        goal = g,
                        planning = planning,
                        prefs = prefs,
                        canWrite = canWrite,
                        onOpenDetail = { onOpenGoalDetail?.invoke(g.id) },
                        onEdit = { editingGoal = g },
                        onContribute = { activeGoalForContrib = g },
                        onDelete = { pendingDeleteGoal = g }
                    )
                }
            }

            if (completedGoals.isNotEmpty()) {
                item(key = "completed_goals_section_header") {
                    EditorialSectionHeader(
                        eyebrow = "TARGET REACHED",
                        title = "Completed Goals (${completedGoals.size})"
                    )
                }
                items(
                    items = completedGoals,
                    key = { g -> "goal_completed_${g.id.ifBlank { g.name }}" }
                ) { g ->
                    val planning = remember(g, tz) { FinoraSavingsEngine.computeGoalPlanning(g, timeZone = tz) }
                    SavingsGoalListCard(
                        goal = g,
                        planning = planning,
                        prefs = prefs,
                        canWrite = canWrite,
                        onOpenDetail = { onOpenGoalDetail?.invoke(g.id) },
                        onEdit = { editingGoal = g },
                        onContribute = { activeGoalForContrib = g },
                        onDelete = { pendingDeleteGoal = g }
                    )
                }
            }

            if (archivedGoals.isNotEmpty()) {
                item(key = "archived_goals_section") {
                    ExpandableFinoraSection(
                        title = "Archived Goals (${archivedGoals.size})",
                        summary = "Historical goals kept for contribution logs",
                        initiallyExpanded = false,
                        testTag = "savings_archived_section"
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(AurevaSpacing.sm)) {
                            archivedGoals.forEach { g ->
                                val planning = remember(g, tz) { FinoraSavingsEngine.computeGoalPlanning(g, timeZone = tz) }
                                SavingsGoalListCard(
                                    goal = g,
                                    planning = planning,
                                    prefs = prefs,
                                    canWrite = canWrite,
                                    onOpenDetail = { onOpenGoalDetail?.invoke(g.id) },
                                    onEdit = { editingGoal = g },
                                    onContribute = { activeGoalForContrib = g },
                                    onDelete = { pendingDeleteGoal = g }
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SavingsOverviewHeroCard(
    summary: FinoraSavingsEngine.WorkspaceSavingsSummary,
    prefs: UserUiPreferences,
    hideAmounts: Boolean
) {
    val extended = LocalAurevaColors.current
    val r = summary.primaryRollup
    AurevaHeroCard(modifier = Modifier.testTag("savings_summary_hero_card")) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = "Active Goal Reserves (${summary.primaryCurrency})",
                    style = MaterialTheme.typography.labelLarge,
                    color = extended.heroOnGradient.copy(alpha = 0.82f)
                )
                Text(
                    text = if (hideAmounts) "••••••" else formatGoalMoney(r.activeSavedMinor, summary.primaryCurrency, prefs),
                    style = FinancialTextStyles.heroAmount,
                    color = extended.heroOnGradient
                )
                Text(
                    text = if (hideAmounts) {
                        "${r.overallPercent}% funded • ${summary.activeCount} active, ${summary.completedCount} done"
                    } else {
                        "Target ${formatGoalMoney(r.activeTargetMinor, summary.primaryCurrency, prefs)} • Remaining ${formatGoalMoney(r.activeRemainingMinor, summary.primaryCurrency, prefs)}"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = extended.heroOnGradient.copy(alpha = 0.78f)
                )
            }
            Box(
                modifier = Modifier.size(68.dp),
                contentAlignment = Alignment.Center
            ) {
                val track = extended.heroOnGradient.copy(alpha = 0.20f)
                val fill = extended.brandEmerald
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val stroke = 7.dp.toPx()
                    drawArc(
                        color = track,
                        startAngle = -90f,
                        sweepAngle = 360f,
                        useCenter = false,
                        style = Stroke(width = stroke, cap = StrokeCap.Round)
                    )
                    drawArc(
                        color = fill,
                        startAngle = -90f,
                        sweepAngle = (r.overallPercent.coerceIn(0, 100) / 100f) * 360f,
                        useCenter = false,
                        style = Stroke(width = stroke, cap = StrokeCap.Round)
                    )
                }
                Text(
                    text = "${r.overallPercent}%",
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                    color = extended.heroOnGradient
                )
            }
        }
        Spacer(modifier = Modifier.height(AurevaSpacing.sm))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            StatusPill(text = "${summary.activeCount} Active", tone = StatusPillTone.EMERALD)
            StatusPill(text = "${summary.completedCount} Completed", tone = StatusPillTone.GOLD)
            if (summary.pausedCount > 0) {
                StatusPill(text = "${summary.pausedCount} Paused", tone = StatusPillTone.WARNING)
            }
        }
        if (summary.otherCurrencyRollups.isNotEmpty()) {
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = "Other currencies: " + summary.otherCurrencyRollups.entries.joinToString(" • ") { (curr, curR) ->
                    if (hideAmounts) "$curr (••••)"
                    else "$curr ${formatGoalMoney(curR.activeSavedMinor, curr, prefs)} / ${formatGoalMoney(curR.activeTargetMinor, curr, prefs)}"
                },
                style = MaterialTheme.typography.labelSmall,
                color = extended.heroOnGradient.copy(alpha = 0.75f)
            )
        }
    }
}

@Composable
private fun SavingsGoalListCard(
    goal: SavingsGoalDoc,
    planning: FinoraSavingsEngine.GoalPlanningMetrics,
    prefs: UserUiPreferences,
    canWrite: Boolean,
    onOpenDetail: () -> Unit,
    onEdit: () -> Unit,
    onContribute: () -> Unit,
    onDelete: () -> Unit
) {
    val extended = LocalAurevaColors.current
    val hide = prefs.hideBalanceOnDashboard
    val statusTone = when (planning.status) {
        SavingsGoalStatus.COMPLETED -> StatusPillTone.EMERALD
        SavingsGoalStatus.PAUSED -> StatusPillTone.WARNING
        SavingsGoalStatus.ARCHIVED -> StatusPillTone.NEUTRAL
        SavingsGoalStatus.ACTIVE -> if (planning.isOverdue) StatusPillTone.DESTRUCTIVE else StatusPillTone.GOLD
    }
    val statusBadgeText = when {
        planning.status == SavingsGoalStatus.ACTIVE && planning.isOverdue -> "Target Passed"
        planning.status == SavingsGoalStatus.ACTIVE && planning.isApproachingDeadline -> "Due Soon"
        else -> planning.status.label
    }

    EditorialLedgerSection(
        modifier = Modifier
            .clickable { onOpenDetail() }
            .testTag("savings_goal_item_${goal.id}")
    ) {
        Column(
            modifier = Modifier.padding(AurevaSpacing.md),
            verticalArrangement = Arrangement.spacedBy(AurevaSpacing.xs)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = goalCategoryIcon(goal.category),
                        contentDescription = null,
                        tint = if (planning.status == SavingsGoalStatus.COMPLETED) extended.positive else extended.brandEmerald,
                        modifier = Modifier.size(22.dp)
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = goal.name,
                                style = MaterialTheme.typography.titleSmall,
                                color = extended.textPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            StatusPill(text = statusBadgeText, tone = statusTone)
                        }
                        Text(
                            text = buildString {
                                append(goal.category.ifBlank { "Personal" })
                                append(" • ")
                                if (hide) {
                                    append("•••• saved of ••••")
                                } else {
                                    append("${formatGoalMoney(goal.savedMinor, goal.currency, prefs)} saved of ${formatGoalMoney(goal.targetMinor, goal.currency, prefs)}")
                                }
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = extended.textSecondary
                        )
                    }
                }
                if (canWrite) {
                    Row {
                        IconButton(
                            onClick = onEdit,
                            modifier = Modifier.testTag("edit_goal_${goal.id}")
                        ) {
                            Icon(Icons.Rounded.Edit, contentDescription = "Edit goal", tint = extended.textSecondary)
                        }
                        IconButton(
                            onClick = onDelete,
                            modifier = Modifier.testTag("delete_goal_${goal.id}")
                        ) {
                            Icon(Icons.Rounded.DeleteOutline, contentDescription = "Delete goal", tint = extended.destructive)
                        }
                    }
                }
            }

            RealBudgetProgressBar(spentMinor = goal.savedMinor, limitMinor = goal.targetMinor)

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = buildString {
                        append("${planning.percentComplete}% complete")
                        if (planning.remainingMinor > 0L && !hide) {
                            append(" • ${formatGoalMoney(planning.remainingMinor, goal.currency, prefs)} left")
                        }
                        goal.targetDateLabel?.takeIf { it.isNotBlank() }?.let { append(" • $it") }
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = if (planning.isOverdue) extended.destructive else extended.textMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                if (planning.requiredMonthlyMinor != null && planning.requiredMonthlyMinor > 0L && !hide) {
                    Text(
                        text = "~${formatGoalMoney(planning.requiredMonthlyMinor, goal.currency, prefs)}/mo",
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = extended.brandEmerald
                    )
                }
            }

            if (canWrite && planning.status == SavingsGoalStatus.ACTIVE) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(AurevaSpacing.xs),
                    modifier = Modifier.padding(top = 2.dp)
                ) {
                    AurevaButton(
                        text = "Add Contribution",
                        onClick = onContribute,
                        variant = AurevaButtonVariant.OUTLINE,
                        size = AurevaButtonSize.SMALL,
                        testTag = "contribute_goal_${goal.id}"
                    )
                    AurevaButton(
                        text = "Details",
                        onClick = onOpenDetail,
                        variant = AurevaButtonVariant.GHOST,
                        size = AurevaButtonSize.SMALL,
                        testTag = "detail_goal_${goal.id}"
                    )
                }
            }
        }
    }
}
