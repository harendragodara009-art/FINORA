package com.example.ui.screens.personal

import androidx.compose.foundation.Canvas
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import com.example.ui.icons.AccountBalanceWallet
import androidx.compose.material.icons.rounded.Add
import com.example.ui.icons.Archive
import androidx.compose.material.icons.rounded.CheckCircle
import com.example.ui.icons.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import com.example.ui.icons.PauseCircleOutline
import com.example.ui.icons.PlayCircleOutline
import com.example.ui.icons.Savings
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.core.domain.FinoraDomainEngine
import com.example.core.domain.FinoraSavingsEngine
import com.example.core.firebase.AccountDoc
import com.example.core.firebase.SavingsContributionDoc
import com.example.core.firebase.SavingsContributionMode
import com.example.core.firebase.SavingsGoalCategories
import com.example.core.firebase.SavingsGoalDoc
import com.example.core.firebase.SavingsGoalStatus
import com.example.core.localization.CountryRegionCatalog
import com.example.core.money.MoneyAmount
import com.example.core.preferences.UserUiPreferences
import com.example.core.validation.FinoraFormValidator
import com.example.ui.components.AurevaButton
import com.example.ui.components.AurevaButtonSize
import com.example.ui.components.AurevaButtonVariant
import com.example.ui.components.AurevaFilterChips
import com.example.ui.components.AurevaHeroCard
import com.example.ui.components.AurevaModalDialog
import com.example.ui.components.AurevaTextField
import com.example.ui.components.EditorialDestructiveConfirmDialog
import com.example.ui.components.EditorialEmptyState
import com.example.ui.components.EditorialLedgerSection
import com.example.ui.components.EditorialListRow
import com.example.ui.components.EditorialMetricItem
import com.example.ui.components.EditorialMetricStrip
import com.example.ui.components.EditorialPageHeader
import com.example.ui.components.EditorialSectionHeader
import com.example.ui.components.StatusPill
import com.example.ui.components.StatusPillTone
import com.example.ui.theme.FinancialTextStyles
import com.example.ui.tokens.AurevaSpacing
import com.example.ui.tokens.LocalAurevaColors
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone

@Composable
internal fun SavingsGoalFormDialog(
    existingGoal: SavingsGoalDoc?,
    defaultCurrency: String,
    accounts: List<AccountDoc>,
    timeZone: TimeZone,
    onDismiss: () -> Unit,
    onSave: (RichGoalInput, (String?) -> Unit) -> Unit
) {
    val isEditing = existingGoal != null
    val initialCurr = existingGoal?.currency?.ifBlank { defaultCurrency } ?: defaultCurrency
    val scale = CountryRegionCatalog.currencyScale(initialCurr)

    var goalName by remember(existingGoal?.id) { mutableStateOf(existingGoal?.name.orEmpty()) }
    var targetInput by remember(existingGoal?.id) {
        mutableStateOf(
            existingGoal?.let {
                if (scale == 0) it.targetMinor.toString()
                else if (it.targetMinor % 100L == 0L) (it.targetMinor / 100L).toString()
                else "%.2f".format(Locale.US, it.targetMinor / 100.0)
            }.orEmpty()
        )
    }
    var selectedCurrency by remember(existingGoal?.id) { mutableStateOf(initialCurr) }
    var description by remember(existingGoal?.id) { mutableStateOf(existingGoal?.description.orEmpty()) }
    var selectedCategory by remember(existingGoal?.id) {
        mutableStateOf(existingGoal?.category?.ifBlank { "Personal" } ?: "Personal")
    }
    var targetDateInput by remember(existingGoal?.id) { mutableStateOf(existingGoal?.targetDateLabel.orEmpty()) }
    var initialContribInput by remember(existingGoal?.id) { mutableStateOf("") }
    var fundingMode by remember(existingGoal?.id) { mutableStateOf(SavingsContributionMode.MANUAL) }
    var selectedAccount by remember(existingGoal?.id, selectedCurrency) {
        mutableStateOf(accounts.firstOrNull { it.currency.equals(selectedCurrency, ignoreCase = true) })
    }
    var nameError by remember { mutableStateOf<String?>(null) }
    var targetError by remember { mutableStateOf<String?>(null) }
    var dateError by remember { mutableStateOf<String?>(null) }
    var initialContribError by remember { mutableStateOf<String?>(null) }
    var errMsg by remember { mutableStateOf<String?>(null) }
    var confirmExceedTarget by remember { mutableStateOf(false) }
    var submitting by remember { mutableStateOf(false) }

    val matchingAccounts = remember(accounts, selectedCurrency) {
        accounts.filter { it.currency.equals(selectedCurrency, ignoreCase = true) }
    }

    fun submitValidated() {
        val validation = FinoraFormValidator.validateSavingsGoalForm(
            name = goalName,
            targetInput = targetInput,
            currency = selectedCurrency
        )
        nameError = validation.nameError
        targetError = validation.targetError
        dateError = null
        initialContribError = null
        errMsg = null
        if (!validation.isValid) {
            return
        }
        val cleanName = goalName.trim()
        val targetScale = CountryRegionCatalog.currencyScale(selectedCurrency)
        val parsedTarget = FinoraDomainEngine.parseMajorToMinorUnits(targetInput, targetScale) ?: return

        val cleanDate = targetDateInput.trim()
        val parsedDateEpoch = if (cleanDate.isEmpty()) null else {
            val strict = FinoraSavingsEngine.parseStrictDateEpochMs(cleanDate, timeZone)
            // Enforce strict validation if input looks like a numeric date (contains '/' or '-')
            if (strict == null && (cleanDate.contains("-") || cleanDate.contains("/"))) {
                dateError = "Enter a valid calendar date (e.g., 2026-12-31 or 31/12/2026)."
                return
            }
            strict
        }

        if (!isEditing && initialContribInput.isNotBlank()) {
            val initMinor = FinoraDomainEngine.parseMajorToMinorUnits(initialContribInput, targetScale)
            if (initMinor == null || initMinor < 0L) {
                initialContribError = "Enter a valid initial contribution amount."
                return
            }
            if (initMinor > parsedTarget && !confirmExceedTarget) {
                confirmExceedTarget = true
                return
            }
            if (initMinor > 0L && fundingMode == SavingsContributionMode.ACCOUNT_TRANSFER && selectedAccount == null) {
                initialContribError = "Select a matching-currency account or switch to Manual Progress."
                return
            }
        }

        submitting = true
        onSave(
            RichGoalInput(
                name = cleanName,
                targetInput = targetInput,
                currency = selectedCurrency,
                description = description.trim().takeIf { it.isNotEmpty() },
                category = selectedCategory.trim().ifBlank { "Personal" },
                targetDateLabel = cleanDate.takeIf { it.isNotEmpty() },
                targetDateEpochMs = parsedDateEpoch,
                initialContributionInput = initialContribInput.trim(),
                initialFundingMode = fundingMode,
                initialSourceAccount = if (fundingMode == SavingsContributionMode.ACCOUNT_TRANSFER) selectedAccount else null
            )
        ) { err ->
            submitting = false
            if (err == null) {
                onDismiss()
            } else {
                errMsg = err
            }
        }
    }

    if (confirmExceedTarget) {
        AurevaModalDialog(
            title = "Initial Contribution Exceeds Target",
            subtitle = "Confirm goal completion on creation",
            icon = Icons.Rounded.Savings,
            onDismiss = { confirmExceedTarget = false },
            primaryActionLabel = "Confirm & Create",
            onPrimaryAction = { submitValidated() },
            secondaryActionLabel = "Adjust Amount",
            onSecondaryAction = { confirmExceedTarget = false }
        ) {
            Text(
                text = "Your initial contribution is equal to or higher than your target amount, so this goal will be marked Completed immediately.",
                style = MaterialTheme.typography.bodyMedium,
                color = LocalAurevaColors.current.textSecondary
            )
        }
        return
    }

    AurevaModalDialog(
        title = if (isEditing) "Edit Savings Goal" else "Set Savings Goal",
        icon = Icons.Rounded.Savings,
        onDismiss = onDismiss,
        primaryActionLabel = if (isEditing) "Save Changes" else "Create Goal",
        primaryLoading = submitting,
        onPrimaryAction = {
            if (!submitting) submitValidated()
        },
        secondaryActionLabel = "Cancel",
        onSecondaryAction = onDismiss
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(AurevaSpacing.sm)
        ) {
            AurevaTextField(
                value = goalName,
                onValueChange = { goalName = it.take(80); nameError = null; errMsg = null },
                label = "Goal Name *",
                placeholder = "e.g., Emergency Fund",
                errorText = nameError,
                testTag = "savings_goal_name_input"
            )
            AurevaTextField(
                value = targetInput,
                onValueChange = { targetInput = it; targetError = null; errMsg = null },
                label = "Target Amount ($selectedCurrency) *",
                placeholder = "e.g., 100000",
                errorText = targetError ?: errMsg,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                testTag = "savings_goal_target_input"
            )
            if (!isEditing) {
                Text(
                    text = "Currency",
                    style = MaterialTheme.typography.labelMedium,
                    color = LocalAurevaColors.current.textSecondary
                )
                AurevaFilterChips(
                    options = FinoraDomainEngine.supportedCurrencies.take(6),
                    selectedOption = selectedCurrency,
                    onSelect = { curr ->
                        selectedCurrency = curr
                        selectedAccount = accounts.firstOrNull { it.currency.equals(curr, ignoreCase = true) }
                        errMsg = null
                    }
                )
            }
            Text(
                text = "Category",
                style = MaterialTheme.typography.labelMedium,
                color = LocalAurevaColors.current.textSecondary
            )
            AurevaFilterChips(
                options = SavingsGoalCategories.defaults,
                selectedOption = selectedCategory,
                onSelect = { selectedCategory = it }
            )
            AurevaTextField(
                value = targetDateInput,
                onValueChange = { targetDateInput = it.take(40); dateError = null; errMsg = null },
                label = "Target Date (Optional — YYYY-MM-DD)",
                placeholder = "e.g., 2027-06-30 or Dec 2027",
                errorText = dateError,
                testTag = "savings_goal_date_input"
            )
            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.horizontalScroll(rememberScrollState())
            ) {
                listOf("+3 Mo" to 3, "+6 Mo" to 6, "+1 Yr" to 12).forEach { (label, months) ->
                    FilterChip(
                        selected = false,
                        onClick = {
                            val cal = Calendar.getInstance(timeZone).apply {
                                add(Calendar.MONTH, months)
                            }
                            targetDateInput = FinoraSavingsEngine.formatEpochDate(cal.timeInMillis, "yyyy-MM-dd", timeZone)
                            errMsg = null
                        },
                        label = { Text(label) }
                    )
                }
            }
            AurevaTextField(
                value = description,
                onValueChange = { description = it.take(300) },
                label = "Notes / Purpose (Optional)",
                placeholder = "e.g., 6 months household buffer",
                testTag = "savings_goal_description_input"
            )
            if (!isEditing) {
                AurevaTextField(
                    value = initialContribInput,
                    onValueChange = { initialContribInput = it; initialContribError = null; errMsg = null },
                    label = "Initial Contribution (Optional)",
                    placeholder = "0",
                    errorText = initialContribError,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    testTag = "savings_goal_initial_contrib_input"
                )
                if (initialContribInput.isNotBlank()) {
                    AurevaFilterChips(
                        options = SavingsContributionMode.entries.map { it.label },
                        selectedOption = fundingMode.label,
                        onSelect = { chosen ->
                            fundingMode = SavingsContributionMode.entries.first { it.label == chosen }
                        }
                    )
                    if (fundingMode == SavingsContributionMode.ACCOUNT_TRANSFER) {
                        if (matchingAccounts.isEmpty()) {
                            Text(
                                text = "No $selectedCurrency account available. Switch to Manual Progress or add a $selectedCurrency account first.",
                                style = MaterialTheme.typography.bodySmall,
                                color = LocalAurevaColors.current.destructive
                            )
                        } else {
                            AurevaFilterChips(
                                options = matchingAccounts.map { it.name },
                                selectedOption = selectedAccount?.name ?: matchingAccounts.first().name,
                                onSelect = { name ->
                                    selectedAccount = matchingAccounts.firstOrNull { it.name == name }
                                }
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun SavingsContributionDialog(
    goal: SavingsGoalDoc,
    accounts: List<AccountDoc>,
    prefs: UserUiPreferences,
    onDismiss: () -> Unit,
    onSave: (String, SavingsContributionMode, AccountDoc?, Long, String?, (String?) -> Unit) -> Unit
) {
    val extended = LocalAurevaColors.current
    var amountInput by remember { mutableStateOf("") }
    var noteInput by remember { mutableStateOf("") }
    var dateEpochMs by remember { mutableLongStateOf(System.currentTimeMillis()) }
    var fundingMode by remember { mutableStateOf(SavingsContributionMode.MANUAL) }
    val matchingAccounts = remember(accounts, goal.currency) {
        accounts.filter { it.currency.equals(goal.currency, ignoreCase = true) }
    }
    var selectedAccount by remember(matchingAccounts) { mutableStateOf(matchingAccounts.firstOrNull()) }
    var errMsg by remember { mutableStateOf<String?>(null) }
    var submitting by remember { mutableStateOf(false) }

    AurevaModalDialog(
        title = "Add Contribution",
        subtitle = "${goal.name} (${goal.currency})",
        icon = Icons.Rounded.Savings,
        onDismiss = onDismiss,
        primaryActionLabel = "Save Contribution",
        primaryLoading = submitting,
        onPrimaryAction = {
            if (submitting) return@AurevaModalDialog
            val scale = CountryRegionCatalog.currencyScale(goal.currency)
            val minor = FinoraDomainEngine.parseMajorToMinorUnits(amountInput, scale)
            if (minor == null || minor <= 0L) {
                errMsg = "Enter a valid positive contribution amount."
                return@AurevaModalDialog
            }
            if (fundingMode == SavingsContributionMode.ACCOUNT_TRANSFER && selectedAccount == null) {
                errMsg = "Select a ${goal.currency} source account or switch to Manual Progress."
                return@AurevaModalDialog
            }
            submitting = true
            onSave(amountInput, fundingMode, selectedAccount, dateEpochMs, noteInput.trim().ifBlank { null }) { err ->
                submitting = false
                if (err == null) onDismiss() else errMsg = err
            }
        },
        secondaryActionLabel = "Cancel",
        onSecondaryAction = onDismiss
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(AurevaSpacing.sm)
        ) {
            AurevaTextField(
                value = amountInput,
                onValueChange = { amountInput = it; errMsg = null },
                label = "Contribution Amount (${goal.currency}) *",
                placeholder = "e.g., 2500",
                errorText = errMsg,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                testTag = "savings_contrib_amount_input"
            )
            Text(
                text = "Contribution Type (never counted as Income or Expense)",
                style = MaterialTheme.typography.labelSmall,
                color = extended.textMuted
            )
            AurevaFilterChips(
                options = SavingsContributionMode.entries.map { it.label },
                selectedOption = fundingMode.label,
                onSelect = { chosen ->
                    fundingMode = SavingsContributionMode.entries.first { it.label == chosen }
                    errMsg = null
                }
            )
            if (fundingMode == SavingsContributionMode.ACCOUNT_TRANSFER) {
                if (matchingAccounts.isEmpty()) {
                    Text(
                        text = "No ${goal.currency} account found. Manual Progress tracks savings without modifying bank accounts.",
                        style = MaterialTheme.typography.bodySmall,
                        color = extended.destructive
                    )
                } else {
                    AurevaFilterChips(
                        options = matchingAccounts.map { "${it.name} (${formatGoalMoney(it.balanceMinor, it.currency, prefs)})" },
                        selectedOption = selectedAccount?.let { "${it.name} (${formatGoalMoney(it.balanceMinor, it.currency, prefs)})" } ?: "",
                        onSelect = { label ->
                            selectedAccount = matchingAccounts.firstOrNull { label.startsWith(it.name) }
                        }
                    )
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(
                    selected = true,
                    onClick = { dateEpochMs = System.currentTimeMillis() },
                    label = { Text("Today") }
                )
                FilterChip(
                    selected = false,
                    onClick = { dateEpochMs = System.currentTimeMillis() - 86_400_000L },
                    label = { Text("Yesterday") }
                )
            }
            AurevaTextField(
                value = noteInput,
                onValueChange = { noteInput = it.take(300) },
                label = "Note (Optional)",
                placeholder = "e.g., Monthly salary allocation",
                testTag = "savings_contrib_note_input"
            )
        }
    }
}

@Composable
fun SavingsGoalDetailScreen(
    goal: SavingsGoalDoc?,
    contributions: List<SavingsContributionDoc>,
    accounts: List<AccountDoc>,
    prefs: UserUiPreferences,
    canWrite: Boolean,
    onAddContribution: (SavingsGoalDoc, String, SavingsContributionMode, AccountDoc?, Long, String?, (String?) -> Unit) -> Unit,
    onEditGoal: (SavingsGoalDoc, String, String, String?, String?, String, Long?, SavingsGoalStatus, (String?) -> Unit) -> Unit,
    onUpdateStatus: (SavingsGoalDoc, SavingsGoalStatus) -> Unit,
    onDeleteGoal: (SavingsGoalDoc) -> Unit,
    onBack: () -> Unit
) {
    val extended = LocalAurevaColors.current
    val tz = remember(prefs.timeZoneId) { TimeZone.getTimeZone(prefs.resolvedTimeZoneId()) }
    var showContrib by remember { mutableStateOf(false) }
    var showEdit by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }

    if (goal == null) {
        LazyColumn(
            modifier = Modifier.fillMaxSize().testTag("savings_goal_detail_missing"),
            contentPadding = PaddingValues(AurevaSpacing.md)
        ) {
            item { EditorialPageHeader(eyebrow = "SAVINGS GOAL", title = "Goal Not Found", onBack = onBack) }
            item {
                EditorialEmptyState(
                    title = "Savings goal unavailable",
                    message = "This goal may have been removed or belongs to another workspace.",
                    primaryActionLabel = "Back to Savings",
                    onPrimaryAction = onBack
                )
            }
        }
        return
    }

    val planning = remember(goal, tz) { FinoraSavingsEngine.computeGoalPlanning(goal, timeZone = tz) }
    val accountMap = remember(accounts) { accounts.associateBy { it.id } }
    val goalContribs = remember(contributions, goal.id) {
        FinoraSavingsEngine.deduplicateContributions(contributions).filter { it.goalId == goal.id }
    }
    val hide = prefs.hideBalanceOnDashboard

    if (confirmDelete) {
        EditorialDestructiveConfirmDialog(
            title = "Delete '${goal.name}'?",
            message = "This removes this savings goal. Account transactions remain untouched.",
            onConfirm = {
                confirmDelete = false
                onDeleteGoal(goal)
                onBack()
            },
            onDismiss = { confirmDelete = false }
        )
    }

    if (showContrib) {
        SavingsContributionDialog(
            goal = goal,
            accounts = accounts,
            prefs = prefs,
            onDismiss = { showContrib = false },
            onSave = { amt, mode, acc, dateMs, note, cb ->
                onAddContribution(goal, amt, mode, acc, dateMs, note, cb)
            }
        )
    }

    if (showEdit) {
        SavingsGoalFormDialog(
            existingGoal = goal,
            defaultCurrency = goal.currency,
            accounts = accounts,
            timeZone = tz,
            onDismiss = { showEdit = false },
            onSave = { input, cb ->
                onEditGoal(
                    goal,
                    input.name,
                    input.targetInput,
                    input.targetDateLabel,
                    input.description,
                    input.category,
                    input.targetDateEpochMs,
                    planning.status,
                    cb
                )
            }
        )
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .testTag("savings_goal_detail_screen"),
        contentPadding = PaddingValues(AurevaSpacing.md),
        verticalArrangement = Arrangement.spacedBy(AurevaSpacing.md)
    ) {
        item(key = "detail_header") {
            EditorialPageHeader(
                eyebrow = goal.category.uppercase(),
                title = goal.name,
                subtitle = goal.description ?: "Dedicated savings goal ledger",
                onBack = onBack
            )
        }

        item(key = "detail_hero") {
            AurevaHeroCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        StatusPill(
                            text = planning.status.label,
                            tone = when (planning.status) {
                                SavingsGoalStatus.COMPLETED -> StatusPillTone.EMERALD
                                SavingsGoalStatus.PAUSED -> StatusPillTone.WARNING
                                SavingsGoalStatus.ARCHIVED -> StatusPillTone.NEUTRAL
                                SavingsGoalStatus.ACTIVE -> if (planning.isOverdue) StatusPillTone.DESTRUCTIVE else StatusPillTone.GOLD
                            }
                        )
                        Text(
                            text = if (hide) "••••" else formatGoalMoney(goal.savedMinor, goal.currency, prefs),
                            style = FinancialTextStyles.heroAmount,
                            color = extended.heroOnGradient
                        )
                        Text(
                            text = if (hide) "${planning.percentComplete}% complete"
                            else "of ${formatGoalMoney(goal.targetMinor, goal.currency, prefs)} target (${planning.percentComplete}%)",
                            style = MaterialTheme.typography.bodySmall,
                            color = extended.heroOnGradient.copy(alpha = 0.8f)
                        )
                    }
                    Box(modifier = Modifier.size(64.dp), contentAlignment = Alignment.Center) {
                        val track = extended.heroOnGradient.copy(alpha = 0.2f)
                        val fill = extended.brandEmerald
                        Canvas(modifier = Modifier.fillMaxSize()) {
                            val stroke = 6.dp.toPx()
                            drawArc(track, -90f, 360f, false, style = Stroke(stroke, cap = StrokeCap.Round))
                            drawArc(fill, -90f, (planning.percentComplete / 100f) * 360f, false, style = Stroke(stroke, cap = StrokeCap.Round))
                        }
                        Text(
                            text = "${planning.percentComplete}%",
                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                            color = extended.heroOnGradient
                        )
                    }
                }
            }
        }

        item(key = "detail_metrics") {
            EditorialMetricStrip(
                items = listOf(
                    EditorialMetricItem(
                        label = "Remaining",
                        value = if (hide) "••••" else formatGoalMoney(planning.remainingMinor, goal.currency, prefs),
                        valueColor = extended.textPrimary
                    ),
                    EditorialMetricItem(
                        label = "Weekly Pace",
                        value = when {
                            hide -> "••••"
                            planning.requiredWeeklyMinor != null -> formatGoalMoney(planning.requiredWeeklyMinor, goal.currency, prefs)
                            else -> "—"
                        },
                        valueColor = extended.brandEmerald
                    ),
                    EditorialMetricItem(
                        label = "Monthly Pace",
                        value = when {
                            hide -> "••••"
                            planning.requiredMonthlyMinor != null -> formatGoalMoney(planning.requiredMonthlyMinor, goal.currency, prefs)
                            else -> "—"
                        },
                        valueColor = extended.brandEmerald
                    )
                )
            )
        }

        item(key = "detail_planning_note") {
            EditorialLedgerSection {
                Column(
                    modifier = Modifier.padding(AurevaSpacing.md),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text("Planning Insight", style = MaterialTheme.typography.titleSmall, color = extended.textPrimary)
                    Text(planning.guidanceSummary, style = MaterialTheme.typography.bodySmall, color = extended.textSecondary)
                    val meta = buildList {
                        if (goal.createdEpochMs > 0L) {
                            add("Created ${FinoraSavingsEngine.formatEpochDate(goal.createdEpochMs, "dd MMM yyyy", tz)}")
                        }
                        goal.targetDateLabel?.takeIf { it.isNotBlank() }?.let { add("Target: $it") }
                    }.joinToString(" • ")
                    if (meta.isNotBlank()) {
                        Text(meta, style = MaterialTheme.typography.labelSmall, color = extended.textMuted)
                    }
                }
            }
        }

        if (canWrite) {
            item(key = "detail_actions") {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (planning.status != SavingsGoalStatus.ARCHIVED) {
                        AurevaButton(
                            text = "Add Contribution",
                            onClick = { showContrib = true },
                            leadingIcon = Icons.Rounded.Add,
                            modifier = Modifier.fillMaxWidth(),
                            testTag = "detail_add_contribution_button"
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        AurevaButton(
                            text = "Edit",
                            onClick = { showEdit = true },
                            variant = AurevaButtonVariant.OUTLINE,
                            size = AurevaButtonSize.SMALL,
                            leadingIcon = Icons.Rounded.Edit,
                            modifier = Modifier.weight(1f),
                            testTag = "detail_edit_goal_button"
                        )
                        if (planning.status == SavingsGoalStatus.PAUSED || planning.status == SavingsGoalStatus.ARCHIVED) {
                            AurevaButton(
                                text = "Resume",
                                onClick = { onUpdateStatus(goal, SavingsGoalStatus.ACTIVE) },
                                variant = AurevaButtonVariant.OUTLINE,
                                size = AurevaButtonSize.SMALL,
                                leadingIcon = Icons.Rounded.PlayCircleOutline,
                                modifier = Modifier.weight(1f),
                                testTag = "detail_resume_goal_button"
                            )
                        } else if (planning.status == SavingsGoalStatus.ACTIVE) {
                            AurevaButton(
                                text = "Pause",
                                onClick = { onUpdateStatus(goal, SavingsGoalStatus.PAUSED) },
                                variant = AurevaButtonVariant.OUTLINE,
                                size = AurevaButtonSize.SMALL,
                                leadingIcon = Icons.Rounded.PauseCircleOutline,
                                modifier = Modifier.weight(1f),
                                testTag = "detail_pause_goal_button"
                            )
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        if (planning.status != SavingsGoalStatus.COMPLETED && planning.status != SavingsGoalStatus.ARCHIVED) {
                            AurevaButton(
                                text = "Mark Completed",
                                onClick = { onUpdateStatus(goal, SavingsGoalStatus.COMPLETED) },
                                variant = AurevaButtonVariant.OUTLINE,
                                size = AurevaButtonSize.SMALL,
                                leadingIcon = Icons.Rounded.CheckCircle,
                                modifier = Modifier.weight(1f),
                                testTag = "detail_complete_goal_button"
                            )
                        }
                        if (planning.status != SavingsGoalStatus.ARCHIVED) {
                            AurevaButton(
                                text = "Archive",
                                onClick = { onUpdateStatus(goal, SavingsGoalStatus.ARCHIVED) },
                                variant = AurevaButtonVariant.GHOST,
                                size = AurevaButtonSize.SMALL,
                                leadingIcon = Icons.Rounded.Archive,
                                modifier = Modifier.weight(1f),
                                testTag = "detail_archive_goal_button"
                            )
                        }
                        AurevaButton(
                            text = "Delete",
                            onClick = { confirmDelete = true },
                            variant = AurevaButtonVariant.DESTRUCTIVE,
                            size = AurevaButtonSize.SMALL,
                            leadingIcon = Icons.Rounded.DeleteOutline,
                            modifier = Modifier.weight(1f),
                            testTag = "detail_delete_goal_button"
                        )
                    }
                }
            }
        }

        item(key = "detail_history_header") {
            EditorialSectionHeader(
                eyebrow = "CONTRIBUTIONS",
                title = "Contribution History (${goalContribs.size})"
            )
        }

        if (goalContribs.isEmpty()) {
            item(key = "detail_history_empty") {
                EditorialEmptyState(
                    title = "No contribution entries yet",
                    message = "Contributions you log (manual or from an account) will appear chronologically here."
                )
            }
        } else {
            item(key = "detail_history_list") {
                EditorialLedgerSection {
                    goalContribs.forEachIndexed { idx, contrib ->
                        val accName = contrib.sourceAccountId?.let { accountMap[it]?.name }
                        val modeText = if (accName != null) "From $accName" else "Manual progress"
                        val dateStr = FinoraSavingsEngine.formatEpochDate(contrib.dateEpochMs, "dd MMM yyyy", tz)
                        EditorialListRow(
                            title = if (hide) "••••" else formatGoalMoney(contrib.amountMinor, contrib.currency, prefs),
                            subtitle = buildString {
                                append("$dateStr • $modeText")
                                contrib.note?.takeIf { it.isNotBlank() }?.let { append(" • $it") }
                            },
                            leadingIcon = if (accName != null) Icons.Rounded.AccountBalanceWallet else Icons.Rounded.Savings,
                            leadingTint = extended.positive,
                            showBottomDivider = idx < goalContribs.lastIndex,
                            testTag = "goal_contrib_row_${contrib.id}"
                        )
                    }
                }
            }
        }
    }
}
