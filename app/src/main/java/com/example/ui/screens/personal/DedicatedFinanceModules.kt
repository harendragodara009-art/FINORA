package com.example.ui.screens.personal

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import com.example.ui.icons.TrendingDown
import com.example.ui.icons.TrendingUp
import androidx.compose.material.icons.rounded.Add
import com.example.ui.icons.ArrowDownward
import com.example.ui.icons.ArrowUpward
import androidx.compose.material.icons.rounded.Info
import com.example.ui.icons.PieChart
import com.example.ui.icons.SwapHoriz
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.core.domain.FinoraDomainEngine
import com.example.core.feedback.FinoraFeedbackEvent
import com.example.core.feedback.LocalFinoraFeedback
import com.example.core.firebase.TransactionDoc
import com.example.core.firebase.TransactionKind
import com.example.core.money.MoneyAmount
import com.example.ui.components.AnimatedFinoraAmount
import com.example.ui.components.AurevaButton
import com.example.ui.components.AurevaButtonSize
import com.example.ui.components.AurevaButtonVariant
import com.example.ui.components.AurevaFilterChips
import com.example.ui.components.AurevaSearchField
import com.example.ui.components.EditorialEmptyState
import com.example.ui.components.EditorialLedgerSection
import com.example.ui.components.EditorialListRow
import com.example.ui.components.EditorialMetricItem
import com.example.ui.components.EditorialMetricStrip
import com.example.ui.components.EditorialPageHeader
import com.example.ui.components.EditorialSectionHeader
import com.example.ui.components.FinoraLoadingSkeleton
import com.example.ui.components.NoticeBanner
import com.example.ui.components.StatusPillTone
import com.example.ui.theme.FinancialTextStyles
import com.example.ui.tokens.AurevaMotion
import com.example.ui.tokens.AurevaPalette
import com.example.ui.tokens.AurevaRadii
import com.example.ui.tokens.AurevaSpacing
import com.example.ui.tokens.LocalAurevaColors
import com.example.ui.tokens.LocalReducedMotion
import com.example.ui.viewmodel.CloudUiState
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

private val moduleDateRanges = listOf("All Time", "7 Days", "30 Days", "This Month", "This Year")

private fun filterByDateRange(epochMs: Long, selectedRange: String): Boolean {
    if (selectedRange == "All Time") return true
    val now = Calendar.getInstance()
    val cutoffMs = when (selectedRange) {
        "7 Days" -> System.currentTimeMillis() - 7L * 24L * 60L * 60L * 1000L
        "30 Days" -> System.currentTimeMillis() - 30L * 24L * 60L * 60L * 1000L
        "This Month" -> (now.clone() as Calendar).apply {
            set(Calendar.DAY_OF_MONTH, 1)
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
        "This Year" -> (now.clone() as Calendar).apply {
            set(Calendar.MONTH, Calendar.JANUARY)
            set(Calendar.DAY_OF_MONTH, 1)
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
        else -> 0L
    }
    return epochMs >= cutoffMs
}

private fun formatModuleDate(epochMs: Long): String {
    if (epochMs <= 0L) return "Recorded"
    return SimpleDateFormat("dd MMM yyyy", Locale.getDefault()).format(Date(epochMs))
}

/**
 * Dedicated Income Module — reads directly from the single-source-of-truth transactions stream
 * (filtering INCOME + REFUND records only, never counting internal Transfers).
 */
@Composable
fun IncomeModuleScreen(
    transactionsState: CloudUiState<List<TransactionDoc>>,
    currency: String,
    canWrite: Boolean,
    onAddIncome: () -> Unit,
    onOpenDetail: (String) -> Unit,
    onOpenLedger: () -> Unit,
    onBack: () -> Unit
) {
    val extended = LocalAurevaColors.current
    val feedback = LocalFinoraFeedback.current
    val reducedMotion = LocalReducedMotion.current
    val allTx = (transactionsState as? CloudUiState.Success)?.data.orEmpty()

    val allIncomeTx = remember(allTx) {
        allTx.filter {
            val k = it.resolvedKind()
            k == TransactionKind.INCOME || k == TransactionKind.REFUND
        }.sortedByDescending { it.dateEpochMs }
    }

    var searchQuery by remember { mutableStateOf("") }
    var selectedRange by remember { mutableStateOf("All Time") }
    var selectedCategory by remember { mutableStateOf("All") }

    val availableCategories = remember(allIncomeTx) {
        val fromData = allIncomeTx.map { it.category }.distinct()
        listOf("All") + (fromData + FinoraDomainEngine.incomeCategories).distinct()
    }

    val filteredIncome = remember(allIncomeTx, searchQuery, selectedRange, selectedCategory) {
        allIncomeTx.filter { tx ->
            val rangeOk = filterByDateRange(tx.dateEpochMs, selectedRange)
            val catOk = selectedCategory == "All" || tx.category.equals(selectedCategory, ignoreCase = true)
            val qOk = searchQuery.isBlank() ||
                tx.title.contains(searchQuery, ignoreCase = true) ||
                tx.category.contains(searchQuery, ignoreCase = true) ||
                (tx.notes?.contains(searchQuery, ignoreCase = true) == true)
            rangeOk && catOk && qOk
        }
    }

    val filteredTotalMinor = remember(filteredIncome) { filteredIncome.sumOf { it.reportingInrMinor } }
    val allTimeTotalMinor = remember(allIncomeTx) { allIncomeTx.sumOf { it.reportingInrMinor } }
    val categoryBreakdown = remember(filteredIncome) {
        filteredIncome.groupBy { it.category }
            .mapValues { (_, list) -> list.sumOf { it.reportingInrMinor } }
            .entries
            .sortedByDescending { it.value }
    }
    val topSource = categoryBreakdown.firstOrNull()?.key ?: "None yet"
    val averageIncomeMinor = if (filteredIncome.isNotEmpty()) filteredTotalMinor / filteredIncome.size else 0L

    // Distinctive Emerald / Teal Income gradient hero
    val incomeHeroBrush = Brush.linearGradient(
        colors = if (extended.isDark) {
            listOf(Color(0xFF064E3B), Color(0xFF0F766E))
        } else {
            listOf(Color(0xFF047857), Color(0xFF0D9488))
        }
    )

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .testTag("income_module_screen"),
        contentPadding = PaddingValues(AurevaSpacing.md),
        verticalArrangement = Arrangement.spacedBy(AurevaSpacing.md)
    ) {
        item {
            EditorialPageHeader(
                eyebrow = "Income",
                title = "Income",
                subtitle = "Earnings, salary & refunds",
                onBack = onBack,
                trailing = if (canWrite) {
                    {
                        AurevaButton(
                            text = "Add Income",
                            onClick = onAddIncome,
                            size = AurevaButtonSize.SMALL,
                            leadingIcon = Icons.Rounded.Add,
                            testTag = "income_module_add_button"
                        )
                    }
                } else null
            )
        }

        // Distinctive Emerald Income Hero Card
        item {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(AurevaRadii.xl),
                color = Color.Transparent
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(incomeHeroBrush)
                        .padding(AurevaSpacing.lg)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(34.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(Color.White.copy(alpha = 0.2f)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Rounded.TrendingUp,
                                    contentDescription = null,
                                    tint = Color.White,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                            Text(
                                text = "Total Income ($selectedRange)",
                                style = MaterialTheme.typography.labelMedium,
                                color = Color.White.copy(alpha = 0.88f)
                            )
                        }
                        Surface(
                            color = Color.White.copy(alpha = 0.18f),
                            shape = RoundedCornerShape(AurevaRadii.pill)
                        ) {
                            Text(
                                text = "${filteredIncome.size} ${if (filteredIncome.size == 1) "entry" else "entries"}",
                                style = MaterialTheme.typography.labelSmall,
                                color = Color.White,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(AurevaSpacing.sm))
                    AnimatedFinoraAmount(
                        amountText = MoneyAmount(filteredTotalMinor, currency).format(),
                        style = FinancialTextStyles.heroAmount,
                        color = Color.White,
                        modifier = Modifier.testTag("income_module_total_text")
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = if (allIncomeTx.isEmpty()) {
                            "Record salary, business payouts, or refunds to build your income report."
                        } else {
                            "Top source: $topSource • All-time: ${MoneyAmount(allTimeTotalMinor, currency).format()}"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = Color.White.copy(alpha = 0.84f)
                    )
                }
            }
        }

        // Report Summary Metrics
        item {
            EditorialMetricStrip(
                items = listOf(
                    EditorialMetricItem(
                        label = "Average Entry",
                        value = MoneyAmount(averageIncomeMinor, currency).format(),
                        valueColor = extended.positive,
                        caption = "Across ${filteredIncome.size} filtered"
                    ),
                    EditorialMetricItem(
                        label = "Top Category",
                        value = topSource,
                        valueColor = extended.textPrimary,
                        caption = "${categoryBreakdown.size} active source(s)"
                    )
                )
            )
        }

        // Search & Filters
        item {
            AurevaSearchField(
                query = searchQuery,
                onQueryChange = { searchQuery = it },
                placeholder = "Search income by source, title, or note",
                testTag = "income_module_search_input"
            )
        }
        item {
            AurevaFilterChips(
                options = moduleDateRanges,
                selectedOption = selectedRange,
                onSelect = {
                    feedback.trigger(FinoraFeedbackEvent.SELECTION)
                    selectedRange = it
                }
            )
        }
        item {
            AurevaFilterChips(
                options = availableCategories,
                selectedOption = selectedCategory,
                onSelect = {
                    feedback.trigger(FinoraFeedbackEvent.SELECTION)
                    selectedCategory = it
                }
            )
        }

        // Income Category Breakdown (Animated bars)
        if (categoryBreakdown.isNotEmpty() && filteredTotalMinor > 0L) {
            item {
                EditorialSectionHeader(eyebrow = "INCOME REPORT", title = "Income Sources Breakdown")
                EditorialLedgerSection {
                    Column(
                        modifier = Modifier.padding(AurevaSpacing.md),
                        verticalArrangement = Arrangement.spacedBy(AurevaSpacing.sm)
                    ) {
                        categoryBreakdown.take(5).forEach { (cat, totalMinor) ->
                            val rawRatio = (totalMinor.toFloat() / filteredTotalMinor.toFloat()).coerceIn(0f, 1f)
                            val animRatio by animateFloatAsState(
                                targetValue = rawRatio,
                                animationSpec = tween(AurevaMotion.duration(420, reducedMotion)),
                                label = "income_cat_$cat"
                            )
                            val pct = (rawRatio * 100f).toInt()
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(cat, style = MaterialTheme.typography.titleSmall, color = extended.textPrimary)
                                    Text(
                                        text = "${MoneyAmount(totalMinor, currency).format()} ($pct%)",
                                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                        color = extended.positive
                                    )
                                }
                                LinearProgressIndicator(
                                    progress = { animRatio },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(8.dp)
                                        .clip(RoundedCornerShape(4.dp)),
                                    color = extended.positive,
                                    trackColor = extended.elevatedSurface
                                )
                            }
                        }
                    }
                }
            }
        }

        // Income History (single-source-of-truth transactions stream)
        item {
            EditorialSectionHeader(
                eyebrow = "INCOME HISTORY",
                title = "Recorded Earnings (${filteredIncome.size})",
                actionLabel = "Full Ledger",
                onAction = onOpenLedger
            )
        }

        when {
            transactionsState is CloudUiState.Error -> {
                item {
                    NoticeBanner(
                        title = "Could Not Load Income",
                        message = transactionsState.message,
                        icon = Icons.Rounded.Info,
                        tone = StatusPillTone.DESTRUCTIVE
                    )
                }
            }
            transactionsState is CloudUiState.Loading -> {
                item { FinoraLoadingSkeleton(lines = 3) }
            }
            filteredIncome.isEmpty() -> {
                item {
                    EditorialEmptyState(
                        title = if (allIncomeTx.isEmpty()) "No income recorded yet" else "No matching income entries",
                        message = if (allIncomeTx.isEmpty()) {
                            "Record your salary, business income, or refunds. Entries appear automatically in both Income and the consolidated Ledger without duplicating data."
                        } else {
                            "Try selecting All Time or clearing your search and category filters."
                        },
                        primaryActionLabel = if (canWrite && allIncomeTx.isEmpty()) "Add First Income" else null,
                        onPrimaryAction = if (canWrite && allIncomeTx.isEmpty()) onAddIncome else null
                    )
                }
            }
            else -> {
                items(
                    items = filteredIncome,
                    key = { tx -> tx.id.ifBlank { "${tx.dateEpochMs}_${tx.title}_${tx.amountMinor}" } }
                ) { tx ->
                    EditorialLedgerSection {
                        EditorialListRow(
                            title = tx.title,
                            subtitle = "${tx.category} • ${formatModuleDate(tx.dateEpochMs)}${if (tx.recurring) " • Recurring" else ""}",
                            trailingPrimary = "+${MoneyAmount(tx.amountMinor, tx.currency).format()}",
                            trailingSecondary = tx.resolvedKind().label,
                            trailingColor = extended.positive,
                            leadingIcon = Icons.Rounded.ArrowDownward,
                            leadingTint = extended.positive,
                            showChevron = true,
                            showBottomDivider = false,
                            onClick = { onOpenDetail(tx.id) }
                        )
                    }
                }
            }
        }
    }
}

/**
 * Dedicated Expenses Module — reads directly from the single-source-of-truth transactions stream
 * (filtering EXPENSE records only; internal Transfers are strictly excluded).
 */
@Composable
fun ExpensesModuleScreen(
    transactionsState: CloudUiState<List<TransactionDoc>>,
    currency: String,
    canWrite: Boolean,
    onAddExpense: () -> Unit,
    onOpenDetail: (String) -> Unit,
    onOpenBudgets: () -> Unit,
    onOpenLedger: () -> Unit,
    onBack: () -> Unit,
    initialCategory: String? = null
) {
    val extended = LocalAurevaColors.current
    val feedback = LocalFinoraFeedback.current
    val reducedMotion = LocalReducedMotion.current
    val allTx = (transactionsState as? CloudUiState.Success)?.data.orEmpty()

    val allExpenseTx = remember(allTx) {
        allTx.filter { it.resolvedKind() == TransactionKind.EXPENSE }
            .sortedByDescending { it.dateEpochMs }
    }

    var searchQuery by remember { mutableStateOf("") }
    var selectedRange by remember { mutableStateOf("All Time") }
    var selectedCategory by remember(initialCategory) {
        mutableStateOf(initialCategory?.trim()?.takeIf { it.isNotEmpty() } ?: "All")
    }

    val availableCategories = remember(allExpenseTx) {
        val fromData = allExpenseTx.map { it.category }.distinct()
        listOf("All") + (fromData + FinoraDomainEngine.expenseCategories).distinct()
    }

    val filteredExpenses = remember(allExpenseTx, searchQuery, selectedRange, selectedCategory) {
        allExpenseTx.filter { tx ->
            val rangeOk = filterByDateRange(tx.dateEpochMs, selectedRange)
            val catOk = selectedCategory == "All" || tx.category.equals(selectedCategory, ignoreCase = true)
            val qOk = searchQuery.isBlank() ||
                tx.title.contains(searchQuery, ignoreCase = true) ||
                tx.category.contains(searchQuery, ignoreCase = true) ||
                (tx.notes?.contains(searchQuery, ignoreCase = true) == true)
            rangeOk && catOk && qOk
        }
    }

    val filteredTotalMinor = remember(filteredExpenses) { filteredExpenses.sumOf { it.reportingInrMinor } }
    val allTimeTotalMinor = remember(allExpenseTx) { allExpenseTx.sumOf { it.reportingInrMinor } }
    val categoryBreakdown = remember(filteredExpenses) {
        filteredExpenses.groupBy { it.category }
            .mapValues { (_, list) -> list.sumOf { it.reportingInrMinor } }
            .entries
            .sortedByDescending { it.value }
    }
    val topCategory = categoryBreakdown.firstOrNull()?.key ?: "None yet"
    val averageExpenseMinor = if (filteredExpenses.isNotEmpty()) filteredTotalMinor / filteredExpenses.size else 0L

    // Distinctive Warm Crimson / Coral Expenses gradient hero
    val expenseHeroBrush = Brush.linearGradient(
        colors = if (extended.isDark) {
            listOf(Color(0xFF7F1D1D), Color(0xFF9A3412))
        } else {
            listOf(Color(0xFFBE123C), Color(0xFFEA580C))
        }
    )

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .testTag("expenses_module_screen"),
        contentPadding = PaddingValues(AurevaSpacing.md),
        verticalArrangement = Arrangement.spacedBy(AurevaSpacing.md)
    ) {
        item {
            EditorialPageHeader(
                eyebrow = "Expenses",
                title = "Expenses",
                subtitle = "Spending & category breakdown",
                onBack = onBack,
                trailing = if (canWrite) {
                    {
                        AurevaButton(
                            text = "Add Expense",
                            onClick = onAddExpense,
                            size = AurevaButtonSize.SMALL,
                            leadingIcon = Icons.Rounded.Add,
                            testTag = "expenses_module_add_button"
                        )
                    }
                } else null
            )
        }

        // Distinctive Warm Crimson Expenses Hero Card
        item {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(AurevaRadii.xl),
                color = Color.Transparent
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(expenseHeroBrush)
                        .padding(AurevaSpacing.lg)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(34.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(Color.White.copy(alpha = 0.2f)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Rounded.TrendingDown,
                                    contentDescription = null,
                                    tint = Color.White,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                            Text(
                                text = "Total Spending ($selectedRange)",
                                style = MaterialTheme.typography.labelMedium,
                                color = Color.White.copy(alpha = 0.88f)
                            )
                        }
                        Surface(
                            color = Color.White.copy(alpha = 0.18f),
                            shape = RoundedCornerShape(AurevaRadii.pill)
                        ) {
                            Text(
                                text = "${filteredExpenses.size} ${if (filteredExpenses.size == 1) "expense" else "expenses"}",
                                style = MaterialTheme.typography.labelSmall,
                                color = Color.White,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(AurevaSpacing.sm))
                    AnimatedFinoraAmount(
                        amountText = MoneyAmount(filteredTotalMinor, currency).format(),
                        style = FinancialTextStyles.heroAmount,
                        color = Color.White,
                        modifier = Modifier.testTag("expenses_module_total_text")
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = if (allExpenseTx.isEmpty()) {
                            "Internal account transfers are excluded so your real spending stays accurate."
                        } else {
                            "Highest category: $topCategory • All-time: ${MoneyAmount(allTimeTotalMinor, currency).format()}"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = Color.White.copy(alpha = 0.84f)
                    )
                }
            }
        }

        // Report Summary Metrics
        item {
            EditorialMetricStrip(
                items = listOf(
                    EditorialMetricItem(
                        label = "Average Expense",
                        value = MoneyAmount(averageExpenseMinor, currency).format(),
                        valueColor = extended.destructive,
                        caption = "Across ${filteredExpenses.size} filtered"
                    ),
                    EditorialMetricItem(
                        label = "Top Category",
                        value = topCategory,
                        valueColor = extended.textPrimary,
                        caption = "${categoryBreakdown.size} category(ies)"
                    )
                )
            )
        }

        // Quick jump to Budgets
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(AurevaSpacing.sm)) {
                AurevaButton(
                    text = "Budgets & Limits",
                    onClick = onOpenBudgets,
                    variant = AurevaButtonVariant.OUTLINE,
                    size = AurevaButtonSize.SMALL,
                    leadingIcon = Icons.Rounded.PieChart,
                    modifier = Modifier.weight(1f)
                )
                AurevaButton(
                    text = "Full Ledger",
                    onClick = onOpenLedger,
                    variant = AurevaButtonVariant.OUTLINE,
                    size = AurevaButtonSize.SMALL,
                    leadingIcon = Icons.Rounded.SwapHoriz,
                    modifier = Modifier.weight(1f)
                )
            }
        }

        // Search & Filters
        item {
            AurevaSearchField(
                query = searchQuery,
                onQueryChange = { searchQuery = it },
                placeholder = "Search expenses by title, category, or note",
                testTag = "expenses_module_search_input"
            )
        }
        item {
            AurevaFilterChips(
                options = moduleDateRanges,
                selectedOption = selectedRange,
                onSelect = {
                    feedback.trigger(FinoraFeedbackEvent.SELECTION)
                    selectedRange = it
                }
            )
        }
        item {
            AurevaFilterChips(
                options = availableCategories,
                selectedOption = selectedCategory,
                onSelect = {
                    feedback.trigger(FinoraFeedbackEvent.SELECTION)
                    selectedCategory = it
                }
            )
        }

        // Expense Category Breakdown (Animated bars)
        if (categoryBreakdown.isNotEmpty() && filteredTotalMinor > 0L) {
            item {
                EditorialSectionHeader(eyebrow = "EXPENSE REPORT", title = "Spending by Category")
                EditorialLedgerSection {
                    Column(
                        modifier = Modifier.padding(AurevaSpacing.md),
                        verticalArrangement = Arrangement.spacedBy(AurevaSpacing.sm)
                    ) {
                        categoryBreakdown.take(5).forEach { (cat, totalMinor) ->
                            val rawRatio = (totalMinor.toFloat() / filteredTotalMinor.toFloat()).coerceIn(0f, 1f)
                            val animRatio by animateFloatAsState(
                                targetValue = rawRatio,
                                animationSpec = tween(AurevaMotion.duration(420, reducedMotion)),
                                label = "expense_cat_$cat"
                            )
                            val pct = (rawRatio * 100f).toInt()
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(cat, style = MaterialTheme.typography.titleSmall, color = extended.textPrimary)
                                    Text(
                                        text = "${MoneyAmount(totalMinor, currency).format()} ($pct%)",
                                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                        color = AurevaPalette.AccentRose
                                    )
                                }
                                LinearProgressIndicator(
                                    progress = { animRatio },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(8.dp)
                                        .clip(RoundedCornerShape(4.dp)),
                                    color = AurevaPalette.AccentRose,
                                    trackColor = extended.elevatedSurface
                                )
                            }
                        }
                    }
                }
            }
        }

        // Expense History
        item {
            EditorialSectionHeader(
                eyebrow = "EXPENSE HISTORY",
                title = "Recorded Spending (${filteredExpenses.size})"
            )
        }

        when {
            transactionsState is CloudUiState.Error -> {
                item {
                    NoticeBanner(
                        title = "Could Not Load Expenses",
                        message = transactionsState.message,
                        icon = Icons.Rounded.Info,
                        tone = StatusPillTone.DESTRUCTIVE
                    )
                }
            }
            transactionsState is CloudUiState.Loading -> {
                item { FinoraLoadingSkeleton(lines = 3) }
            }
            filteredExpenses.isEmpty() -> {
                item {
                    EditorialEmptyState(
                        title = if (allExpenseTx.isEmpty()) "No expenses recorded yet" else "No matching expenses",
                        message = if (allExpenseTx.isEmpty()) {
                            "Record your groceries, bills, travel, or dining expenses. Every entry stays synchronized with your accounts and Ledger."
                        } else {
                            "Try selecting All Time or clearing your search and category filters."
                        },
                        primaryActionLabel = if (canWrite && allExpenseTx.isEmpty()) "Add First Expense" else null,
                        onPrimaryAction = if (canWrite && allExpenseTx.isEmpty()) onAddExpense else null
                    )
                }
            }
            else -> {
                items(
                    items = filteredExpenses,
                    key = { tx -> tx.id.ifBlank { "${tx.dateEpochMs}_${tx.title}_${tx.amountMinor}" } }
                ) { tx ->
                    EditorialLedgerSection {
                        EditorialListRow(
                            title = tx.title,
                            subtitle = "${tx.category} • ${formatModuleDate(tx.dateEpochMs)}${if (tx.recurring) " • Recurring" else ""}",
                            trailingPrimary = "-${MoneyAmount(tx.amountMinor, tx.currency).format()}",
                            trailingSecondary = "Expense",
                            trailingColor = extended.destructive,
                            leadingIcon = Icons.Rounded.ArrowUpward,
                            leadingTint = AurevaPalette.AccentRose,
                            showChevron = true,
                            showBottomDivider = false,
                            onClick = { onOpenDetail(tx.id) }
                        )
                    }
                }
            }
        }
    }
}
