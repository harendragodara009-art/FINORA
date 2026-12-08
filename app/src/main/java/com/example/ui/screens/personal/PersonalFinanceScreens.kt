package com.example.ui.screens.personal

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import com.example.ui.icons.AccountBalance
import com.example.ui.icons.AccountBalanceWallet
import androidx.compose.material.icons.rounded.Add
import com.example.ui.icons.ArrowDownward
import com.example.ui.icons.ArrowUpward
import com.example.ui.icons.AutoAwesome
import com.example.ui.icons.Book
import com.example.ui.icons.CalendarMonth
import androidx.compose.material.icons.rounded.CheckCircle
import com.example.ui.icons.CloudOff
import com.example.ui.icons.CloudSync
import com.example.ui.icons.CreditCard
import com.example.ui.icons.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Info
import com.example.ui.icons.Insights
import com.example.ui.icons.PictureAsPdf
import com.example.ui.icons.PieChart
import com.example.ui.icons.ReceiptLong
import com.example.ui.icons.Repeat
import com.example.ui.icons.Savings
import com.example.ui.icons.SwapHoriz
import com.example.ui.icons.TrendingUp
import com.example.ui.icons.Visibility
import com.example.ui.icons.VisibilityOff
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.core.domain.DashboardBalanceRenderState
import com.example.core.domain.DashboardUserTier
import com.example.core.domain.FinoraAnalyticsEngine
import com.example.core.domain.FinoraBusinessEngine
import com.example.core.domain.FinoraDashboardStateEngine
import com.example.core.domain.FinoraDomainEngine
import com.example.core.validation.FinoraFormValidator
import kotlinx.coroutines.launch
import com.example.core.feedback.FinoraFeedbackEvent
import com.example.core.feedback.LocalFinoraFeedback
import com.example.core.firebase.AccountDoc
import com.example.core.firebase.AccountKind
import com.example.core.firebase.BudgetDoc
import com.example.core.firebase.DebtOrBillDoc
import com.example.core.firebase.KhataEntryDoc
import com.example.core.firebase.PaymentMethod
import com.example.core.firebase.PaymentStatus
import com.example.core.firebase.RecurringPaymentDoc
import com.example.core.firebase.SavingsGoalDoc
import com.example.core.firebase.TransactionDoc
import com.example.core.firebase.TransactionKind
import com.example.core.firebase.WorkspaceContactDoc
import com.example.core.firebase.WorkspaceDoc
import com.example.core.firebase.WorkspaceRole
import com.example.core.localization.CountryRegionCatalog
import com.example.core.preferences.UserUiPreferences
import java.math.BigDecimal
import com.example.core.localization.DateFormatPattern
import com.example.core.model.FinoraRoutes
import com.example.core.money.MoneyAmount
import com.example.core.sync.SyncMutationRecord
import com.example.core.sync.SyncMutationStatus
import com.example.ui.components.AnimatedFinoraAmount
import com.example.ui.components.AurevaButton
import com.example.ui.components.AurevaButtonSize
import com.example.ui.components.AurevaButtonVariant
import com.example.ui.components.AurevaFilterChips
import com.example.ui.components.AurevaModalDialog
import com.example.ui.components.AurevaSearchField
import com.example.ui.components.AurevaTextField
import com.example.ui.components.EditorialDestructiveConfirmDialog
import com.example.ui.components.EditorialEmptyState
import com.example.ui.components.EditorialLedgerSection
import com.example.ui.components.EditorialListRow
import com.example.ui.components.EditorialMetricItem
import com.example.ui.components.EditorialMetricStrip
import com.example.ui.components.EditorialPageHeader
import com.example.ui.components.EditorialSectionHeader
import com.example.ui.components.FinoraCashflowComparisonChart
import com.example.ui.components.FinoraExpenseRingGraphic
import com.example.ui.components.FinoraGradientHeroCard
import com.example.ui.components.FinoraLoadingSkeleton
import com.example.ui.components.FinoraOverviewAdBanner
import com.example.ui.components.FinoraSavingsProgressRing
import com.example.ui.components.NoticeBanner
import com.example.ui.components.StatusPill
import com.example.ui.components.StatusPillTone
import com.example.ui.components.UnsavedChangesConfirmDialog
import com.example.ui.layout.RegisterUnsavedChangesGuard
import com.example.ui.theme.FinancialTextStyles
import com.example.ui.tokens.AurevaControlSize
import com.example.ui.tokens.AurevaMotion
import com.example.ui.tokens.AurevaPalette
import com.example.ui.tokens.AurevaRadii
import com.example.ui.tokens.AurevaSpacing
import com.example.ui.tokens.LocalAurevaColors
import com.example.ui.tokens.LocalReducedMotion
import com.example.ui.viewmodel.CloudUiState
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

private fun formatEpochDate(
    epochMs: Long,
    pattern: String = "dd MMM yyyy",
    timeZoneId: String? = null
): String {
    if (epochMs <= 0L) return "Recorded"
    return FinoraDomainEngine.formatDateWithPattern(
        epochMs = epochMs,
        pattern = pattern,
        timeZoneId = timeZoneId
    )
}

@Composable
private fun FinanceModuleSummaryCard(
    title: String,
    amountText: String,
    caption: String,
    icon: ImageVector,
    accentColor: Color,
    testTag: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val extended = LocalAurevaColors.current
    val feedback = LocalFinoraFeedback.current
    Surface(
        modifier = modifier
            .heightIn(min = 104.dp)
            .clip(RoundedCornerShape(AurevaRadii.lg))
            .clickable {
                if (feedback.hapticsEnabled) feedback.playHapticOnly(FinoraFeedbackEvent.TAP)
                onClick()
            }
            .testTag(testTag),
        color = extended.cardSurface,
        shape = RoundedCornerShape(AurevaRadii.lg),
        border = BorderStroke(1.dp, extended.subtleBorder)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(AurevaSpacing.md),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(32.dp)
                        .clip(RoundedCornerShape(AurevaRadii.sm))
                        .background(accentColor.copy(alpha = if (extended.isDark) 0.22f else 0.12f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = accentColor,
                        modifier = Modifier.size(18.dp)
                    )
                }
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    color = extended.textPrimary,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Text(
                text = amountText,
                style = FinancialTextStyles.metricAmount,
                color = accentColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = caption,
                style = MaterialTheme.typography.bodySmall,
                color = extended.textSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun FullLabelActionPill(
    label: String,
    icon: ImageVector,
    tint: Color,
    testTag: String,
    onClick: () -> Unit
) {
    val extended = LocalAurevaColors.current
    val feedback = LocalFinoraFeedback.current
    Surface(
        modifier = Modifier
            .heightIn(min = AurevaControlSize.minTouchTarget)
            .clip(RoundedCornerShape(AurevaRadii.md))
            .clickable {
                if (feedback.hapticsEnabled) feedback.playHapticOnly(FinoraFeedbackEvent.TAP)
                onClick()
            }
            .testTag(testTag),
        color = extended.cardSurface,
        shape = RoundedCornerShape(AurevaRadii.md),
        border = BorderStroke(1.dp, extended.subtleBorder)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = tint,
                modifier = Modifier.size(18.dp)
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                color = extended.textPrimary,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun OutlinedAnimatedCtaButton(
    text: String,
    icon: ImageVector,
    testTag: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val extended = LocalAurevaColors.current
    val feedback = LocalFinoraFeedback.current
    val reducedMotion = LocalReducedMotion.current
    val borderAlpha = if (reducedMotion) {
        0.85f
    } else {
        val transition = rememberInfiniteTransition(label = "outlined_cta_pulse")
        val animated by transition.animateFloat(
            initialValue = 0.50f,
            targetValue = 1.0f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 1500),
                repeatMode = RepeatMode.Reverse
            ),
            label = "outlined_cta_border_alpha"
        )
        animated
    }
    Surface(
        onClick = {
            if (feedback.hapticsEnabled) feedback.playHapticOnly(FinoraFeedbackEvent.TAP)
            onClick()
        },
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp)
            .testTag(testTag),
        shape = RoundedCornerShape(AurevaRadii.md),
        color = extended.brandEmeraldContainer.copy(alpha = 0.28f),
        border = BorderStroke(1.5.dp, extended.brandEmerald.copy(alpha = borderAlpha))
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = AurevaSpacing.md, vertical = 14.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = extended.brandEmerald,
                modifier = Modifier.size(20.dp)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = text,
                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                color = extended.brandEmerald,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PersonalOverviewScreen(
    workspace: WorkspaceDoc?,
    role: WorkspaceRole?,
    canWrite: Boolean = role?.canWriteRecords ?: true,
    accountsState: CloudUiState<List<AccountDoc>>,
    transactionsState: CloudUiState<List<TransactionDoc>>,
    khataEntriesState: CloudUiState<List<KhataEntryDoc>>,
    cashflow: FinoraDomainEngine.RealCashflowSummary,
    primaryCurrency: String,
    onNavigate: (String) -> Unit,
    budgets: List<BudgetDoc> = emptyList(),
    debts: List<DebtOrBillDoc> = emptyList(),
    goals: List<SavingsGoalDoc> = emptyList(),
    syncMutations: List<SyncMutationRecord> = emptyList(),
    hideBalance: Boolean = false,
    onToggleHideBalance: (Boolean) -> Unit = {},
    listState: LazyListState = rememberLazyListState(),
    quickActionsScrollState: ScrollState = rememberScrollState(),
    isAdFreePeriod: Boolean = false,
    prefs: UserUiPreferences = UserUiPreferences(),
    recurringPayments: List<RecurringPaymentDoc> = emptyList(),
    onNavigateToCategoryExpenses: (String) -> Unit = { category ->
        onNavigate(FinoraRoutes.expensesCategory(category))
    },
    workspacesLoading: Boolean = false,
    isOnline: Boolean = true,
    userDisplayName: String = "",
    onOpenAddAccount: () -> Unit = { onNavigate(FinoraRoutes.PERSONAL_ADD_ACCOUNT) }
) {
    val extended = LocalAurevaColors.current
    val feedback = LocalFinoraFeedback.current
    val reducedMotion = LocalReducedMotion.current
    val accounts = (accountsState as? CloudUiState.Success)?.data.orEmpty()
    val transactions = (transactionsState as? CloudUiState.Success)?.data.orEmpty()
    val khataEntries = (khataEntriesState as? CloudUiState.Success)?.data.orEmpty()
    val currency = workspace?.currency ?: primaryCurrency
    val resolvedTimeZone = remember(prefs.timeZoneId) {
        if (prefs.timeZoneId.isBlank()) TimeZone.getDefault() else TimeZone.getTimeZone(prefs.timeZoneId)
    }
    val datePattern = remember(prefs.dateFormatPattern) {
        DateFormatPattern.fromCodeOrPattern(prefs.dateFormatPattern).pattern
    }

    var selectedPeriod by remember { mutableStateOf(FinoraDomainEngine.CashflowPeriodFilter.THIS_MONTH) }
    var customStartEpochMs by remember { mutableLongStateOf(System.currentTimeMillis() - 30L * 86_400_000L) }
    var customEndEpochMs by remember { mutableLongStateOf(System.currentTimeMillis()) }
    var showCustomRangeDialog by remember { mutableStateOf(false) }

    fun formatMoney(minorUnits: Long, curr: String = currency, includeSign: Boolean = false): String =
        MoneyAmount(minorUnits = minorUnits, currencyCode = curr).formatWithConfig(
            grouping = prefs.digitGrouping,
            placement = prefs.currencyPlacement,
            precisionOverride = if (curr.equals(currency, ignoreCase = true)) prefs.decimalPrecision else null,
            includeSign = includeSign
        )

    if (showCustomRangeDialog) {
        val isoFormatter = remember(resolvedTimeZone) {
            SimpleDateFormat("yyyy-MM-dd", Locale.ENGLISH).apply { timeZone = resolvedTimeZone }
        }
        var startInput by remember(showCustomRangeDialog) {
            mutableStateOf(isoFormatter.format(Date(customStartEpochMs)))
        }
        var endInput by remember(showCustomRangeDialog) {
            mutableStateOf(isoFormatter.format(Date(customEndEpochMs)))
        }
        var rangeError by remember(showCustomRangeDialog) { mutableStateOf<String?>(null) }

        AurevaModalDialog(
            title = "Select Custom Date Range",
            subtitle = "Choose a preset or enter YYYY-MM-DD dates",
            icon = Icons.Rounded.CalendarMonth,
            onDismiss = { showCustomRangeDialog = false },
            primaryActionLabel = "Apply Range",
            onPrimaryAction = {
                val parsedStart = runCatching { isoFormatter.parse(startInput.trim())?.time }.getOrNull()
                val parsedEnd = runCatching { isoFormatter.parse(endInput.trim())?.time }.getOrNull()
                when {
                    parsedStart == null || parsedEnd == null -> {
                        rangeError = "Use valid YYYY-MM-DD dates."
                    }
                    parsedEnd < parsedStart -> {
                        rangeError = "End date must be on or after start date."
                    }
                    else -> {
                        customStartEpochMs = parsedStart
                        customEndEpochMs = parsedEnd + 86_399_999L
                        selectedPeriod = FinoraDomainEngine.CashflowPeriodFilter.CUSTOM_RANGE
                        showCustomRangeDialog = false
                    }
                }
            },
            secondaryActionLabel = "Cancel",
            onSecondaryAction = { showCustomRangeDialog = false }
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(AurevaSpacing.sm)) {
                AurevaFilterChips(
                    options = listOf("Last 7d", "Last 30d", "Last 90d"),
                    selectedOption = "",
                    onSelect = { preset ->
                        val days = when (preset) {
                            "Last 7d" -> 7L
                            "Last 90d" -> 90L
                            else -> 30L
                        }
                        val now = System.currentTimeMillis()
                        startInput = isoFormatter.format(Date(now - days * 86_400_000L))
                        endInput = isoFormatter.format(Date(now))
                        rangeError = null
                    }
                )
                AurevaTextField(
                    value = startInput,
                    onValueChange = { startInput = it; rangeError = null },
                    label = "Start Date (YYYY-MM-DD)",
                    placeholder = "2026-01-01",
                    testTag = "overview_custom_start_input"
                )
                AurevaTextField(
                    value = endInput,
                    onValueChange = { endInput = it; rangeError = null },
                    label = "End Date (YYYY-MM-DD)",
                    placeholder = "2026-01-31",
                    errorText = rangeError,
                    testTag = "overview_custom_end_input"
                )
            }
        }
    }

    val analytics = remember(
        transactions,
        budgets,
        goals,
        selectedPeriod,
        currency,
        prefs.digitGrouping,
        prefs.currencyPlacement,
        prefs.decimalPrecision,
        prefs.firstDayOfWeek,
        resolvedTimeZone,
        customStartEpochMs,
        customEndEpochMs
    ) {
        FinoraAnalyticsEngine.analyzeDocs(
            transactions = transactions,
            budgets = budgets,
            goals = goals,
            period = selectedPeriod,
            currencyCode = currency,
            digitGrouping = prefs.digitGrouping,
            currencyPlacement = prefs.currencyPlacement,
            decimalPrecision = prefs.decimalPrecision,
            timeZone = resolvedTimeZone,
            firstDayOfWeek = prefs.firstDayOfWeek,
            customStartEpochMs = customStartEpochMs,
            customEndEpochMs = customEndEpochMs
        )
    }

    val isolatedBalances = remember(accounts, currency) {
        FinoraDomainEngine.computeCurrencyIsolatedBalances(
            accountBalances = accounts.map { it.currency to it.balanceMinor },
            primaryCurrency = currency
        )
    }
    val totalBalanceMinor = isolatedBalances.primaryBalanceMinor
    val rawBalanceDisplay = if (!isolatedBalances.hasPrimaryAccounts && accounts.isEmpty()) {
        "Not set up"
    } else if (!isolatedBalances.hasPrimaryAccounts) {
        formatMoney(0L, currency)
    } else {
        formatMoney(totalBalanceMinor, currency)
    }
    val balanceDisplay = if (hideBalance && accounts.isNotEmpty()) "••••••" else rawBalanceDisplay
    val otherCurrenciesSummary = remember(isolatedBalances, hideBalance) {
        if (isolatedBalances.otherCurrencyTotalsMinor.isEmpty()) null
        else if (hideBalance) "Plus ${isolatedBalances.otherCurrencyTotalsMinor.size} other currency account(s) (hidden)"
        else "Separate: " + isolatedBalances.otherCurrencyTotalsMinor.entries.joinToString(" • ") { (curr, amt) ->
            MoneyAmount(amt, curr).format()
        }
    }

    val incomeDisplay = if (hideBalance && analytics.hasTransactions) {
        "••••"
    } else {
        formatMoney(analytics.totalIncomeMinor, currency)
    }
    val expenseDisplay = if (hideBalance && analytics.hasTransactions) {
        "••••"
    } else {
        formatMoney(analytics.totalExpenseMinor, currency)
    }
    val netCashflowDisplay = if (hideBalance && analytics.hasTransactions) {
        "••••"
    } else {
        formatMoney(analytics.netCashflowMinor, currency, includeSign = analytics.netCashflowMinor != 0L)
    }

    val primarySavedMinor = remember(goals, currency) {
        goals.filter { it.currency.equals(currency, ignoreCase = true) }.sumOf { it.savedMinor.coerceAtLeast(0L) }
    }
    val primaryTargetMinor = remember(goals, currency) {
        goals.filter { it.currency.equals(currency, ignoreCase = true) }.sumOf { it.targetMinor.coerceAtLeast(0L) }
    }
    val remainingTargetMinor = (primaryTargetMinor - primarySavedMinor).coerceAtLeast(0L)
    val savingsDisplay = if (hideBalance && goals.isNotEmpty()) {
        "••••"
    } else {
        formatMoney(primarySavedMinor, currency)
    }

    val khataNetMinor = FinoraDomainEngine.computeKhataNetBalance(
        khataEntries.map {
            FinoraDomainEngine.KhataLedgerEntryInput(it.id, it.direction, it.amountMinor, it.dateEpochMs)
        }
    )
    val khataDisplay = if (hideBalance && khataEntries.isNotEmpty()) {
        "••••"
    } else if (khataEntries.isEmpty()) {
        "No entries"
    } else {
        formatMoney(khataNetMinor, currency, includeSign = khataNetMinor != 0L)
    }

    val streamError = (accountsState as? CloudUiState.Error)?.message
        ?: (transactionsState as? CloudUiState.Error)?.message
        ?: (khataEntriesState as? CloudUiState.Error)?.message

    val pendingSyncCount = remember(syncMutations) {
        syncMutations.count {
            it.status == SyncMutationStatus.PENDING ||
                it.status == SyncMutationStatus.IN_FLIGHT ||
                it.status == SyncMutationStatus.FAILED_RETRYABLE
        }
    }
    val retryableSyncCount = remember(syncMutations) {
        syncMutations.count { it.status == SyncMutationStatus.FAILED_RETRYABLE }
    }

    val upcomingBills = remember(debts) { debts.filter { it.status != "PAID" } }
    val activeRecurringCount = remember(recurringPayments, transactions) {
        if (recurringPayments.isNotEmpty()) recurringPayments.count { it.active }
        else transactions.count { it.recurring }
    }
    val overviewPeriodOptions = remember {
        listOf(
            FinoraDomainEngine.CashflowPeriodFilter.THIS_WEEK,
            FinoraDomainEngine.CashflowPeriodFilter.THIS_MONTH,
            FinoraDomainEngine.CashflowPeriodFilter.THIS_YEAR,
            FinoraDomainEngine.CashflowPeriodFilter.CUSTOM_RANGE
        )
    }

    val activeGoals = goals.filter { it.savedMinor < it.targetMinor }
    val completedGoalsCount = goals.count { it.savedMinor >= it.targetMinor }

    val dashboardState = remember(
        workspacesLoading,
        accountsState,
        transactionsState,
        budgets,
        goals,
        currency,
        syncMutations,
        isOnline
    ) {
        FinoraDashboardStateEngine.resolve(
            workspacesLoading = workspacesLoading,
            accountsState = accountsState,
            transactionsState = transactionsState,
            budgets = budgets,
            goals = goals,
            primaryCurrency = currency,
            syncMutations = syncMutations,
            isOnline = isOnline
        )
    }
    val greetingName = remember(userDisplayName) {
        userDisplayName.trim().substringBefore(" ").take(24)
    }

    LazyColumn(
        state = listState,
        modifier = Modifier
            .fillMaxSize()
            .testTag("personal_overview_screen"),
        contentPadding = PaddingValues(AurevaSpacing.md),
        verticalArrangement = Arrangement.spacedBy(AurevaSpacing.md)
    ) {
        if (streamError != null) {
            item {
                NoticeBanner(
                    title = "Sync Notice",
                    message = streamError,
                    icon = Icons.Rounded.Info,
                    tone = StatusPillTone.DESTRUCTIVE
                )
            }
        }
        if (dashboardState.balanceState is DashboardBalanceRenderState.OfflineDataAvailable) {
            item(key = "overview_offline_status_pill") {
                Surface(
                    shape = RoundedCornerShape(AurevaRadii.pill),
                    color = extended.elevatedSurface,
                    border = BorderStroke(1.dp, extended.subtleBorder),
                    modifier = Modifier.testTag("overview_offline_status_pill")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.CloudOff,
                            contentDescription = "Offline cached data",
                            tint = extended.textSecondary,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = "Offline mode — showing saved device data",
                            style = MaterialTheme.typography.labelMedium,
                            color = extended.textSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
        if (pendingSyncCount > 0) {
            item {
                Surface(
                    shape = RoundedCornerShape(AurevaRadii.pill),
                    color = extended.brandGoldContainer.copy(alpha = 0.7f),
                    border = BorderStroke(1.dp, extended.brandGoldInk.copy(alpha = 0.25f)),
                    modifier = Modifier.testTag("overview_sync_status_pill")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.CloudSync,
                            contentDescription = "Cloud sync status",
                            tint = extended.brandGoldInk,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = if (retryableSyncCount > 0) {
                                "Pending Offline Changes ($retryableSyncCount retrying)"
                            } else {
                                "Syncing $pendingSyncCount Pending Change(s)"
                            },
                            style = MaterialTheme.typography.labelMedium,
                            color = extended.brandGoldInk,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }

        // LOADING SKELETON GATE — Never flash "Not set up" or stale zero balance while startup streams resolve!
        if (dashboardState.userTier == DashboardUserTier.LOADING) {
            item(key = "overview_loading_skeleton_hero") {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("overview_loading_skeleton_hero"),
                    verticalArrangement = Arrangement.spacedBy(AurevaSpacing.md)
                ) {
                    FinoraLoadingSkeleton(lines = 4)
                    FinoraLoadingSkeleton(lines = 3)
                }
            }
            return@LazyColumn
        }

        // SECTION A1 — Executive Fintech Hero Balance Card (Deep Midnight Navy + Emerald accent gradient)
        item {
            val executiveBrush = Brush.linearGradient(
                colors = listOf(
                    Color(0xFF0B192C),
                    Color(0xFF102A43),
                    extended.brandEmerald.copy(alpha = if (extended.isDark) 0.72f else 0.85f)
                )
            )
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(AurevaRadii.xl),
                color = Color.Transparent,
                border = BorderStroke(1.dp, Color.White.copy(alpha = 0.14f)),
                tonalElevation = 2.dp
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(executiveBrush)
                        .padding(horizontal = AurevaSpacing.lg, vertical = AurevaSpacing.md),
                    verticalArrangement = Arrangement.spacedBy(AurevaSpacing.xs)
                ) {
                    if (greetingName.isNotEmpty()) {
                        Text(
                            text = "Welcome back, $greetingName",
                            style = MaterialTheme.typography.labelMedium,
                            color = Color.White.copy(alpha = 0.84f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Surface(
                            color = Color.White.copy(alpha = 0.14f),
                            shape = RoundedCornerShape(AurevaRadii.pill)
                        ) {
                            Text(
                                text = "${workspace?.name ?: "Personal Finance"} • $currency",
                                style = MaterialTheme.typography.labelMedium,
                                color = Color.White,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        IconButton(
                            onClick = {
                                if (feedback.hapticsEnabled) feedback.playHapticOnly(FinoraFeedbackEvent.TAP)
                                onToggleHideBalance(!hideBalance)
                            },
                            modifier = Modifier
                                .size(AurevaControlSize.minTouchTarget)
                                .testTag("overview_toggle_balance_button")
                        ) {
                            Icon(
                                imageVector = if (hideBalance) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                contentDescription = if (hideBalance) "Show balance" else "Hide balance",
                                tint = Color.White
                            )
                        }
                    }

                    Box(modifier = Modifier.fillMaxWidth()) {
                        Spacer(
                            modifier = Modifier
                                .matchParentSize()
                                .clip(RoundedCornerShape(AurevaRadii.md))
                                .clickable {
                                    if (feedback.hapticsEnabled) feedback.playHapticOnly(FinoraFeedbackEvent.NAVIGATION)
                                    if (accounts.isEmpty() && canWrite) {
                                        onOpenAddAccount()
                                    } else {
                                        onNavigate(FinoraRoutes.PERSONAL_BALANCE_DETAILS)
                                    }
                                }
                                .testTag("overview_total_balance_card")
                        )
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 2.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "Total Balance",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = Color.White.copy(alpha = 0.84f)
                                )
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                                ) {
                                    Text(
                                        text = if (accounts.isEmpty() && canWrite) "Set up" else "Details",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = Color.White.copy(alpha = 0.82f)
                                    )
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                                        contentDescription = "Open balance details",
                                        tint = Color.White.copy(alpha = 0.82f),
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            }
                            Spacer(modifier = Modifier.height(2.dp))
                            AnimatedFinoraAmount(
                                amountText = balanceDisplay,
                                style = FinancialTextStyles.heroAmount,
                                color = Color.White,
                                modifier = Modifier.testTag("overview_total_balance_text")
                            )
                            if (otherCurrenciesSummary != null) {
                                Spacer(modifier = Modifier.height(2.dp))
                                Text(
                                    text = otherCurrenciesSummary,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = Color.White.copy(alpha = 0.86f),
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.testTag("overview_other_currencies_text")
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(4.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Surface(
                            onClick = {
                                if (feedback.hapticsEnabled) feedback.playHapticOnly(FinoraFeedbackEvent.NAVIGATION)
                                when {
                                    accounts.isEmpty() && canWrite -> onOpenAddAccount()
                                    accounts.size == 1 -> onNavigate(FinoraRoutes.accountDetail(accounts.first().id))
                                    else -> onNavigate(FinoraRoutes.PERSONAL_ACCOUNTS)
                                }
                            },
                            color = Color.White.copy(alpha = 0.14f),
                            shape = RoundedCornerShape(AurevaRadii.pill),
                            modifier = Modifier
                                .heightIn(min = AurevaControlSize.minTouchTarget)
                                .testTag("overview_active_accounts_button")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Text(
                                    text = if (accounts.isEmpty()) {
                                        "Add an account to start"
                                    } else {
                                        "${accounts.size} active account${if (accounts.size == 1) "" else "s"}"
                                    },
                                    style = MaterialTheme.typography.labelMedium,
                                    color = Color.White.copy(alpha = 0.94f),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Icon(
                                    imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                                    contentDescription = "Open accounts",
                                    tint = Color.White.copy(alpha = 0.90f),
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                        if (analytics.hasTransactions) {
                            Text(
                                text = "Net $netCashflowDisplay",
                                style = MaterialTheme.typography.labelMedium,
                                color = Color(0xFF6EE7B7)
                            )
                        }
                    }
                }
            }
        }

        // STATE 1 (BRAND NEW USER) — Clean guided setup card with prominent outlined Add Your First Account CTA
        if (dashboardState.userTier == DashboardUserTier.BRAND_NEW && canWrite) {
            item(key = "overview_brand_new_setup_card") {
                EditorialLedgerSection(modifier = Modifier.testTag("overview_brand_new_setup_card")) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(AurevaSpacing.md),
                        verticalArrangement = Arrangement.spacedBy(AurevaSpacing.sm)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Get Started with FINORA",
                                style = MaterialTheme.typography.titleMedium,
                                color = extended.textPrimary
                            )
                            Text(
                                text = "${dashboardState.setupStepsCompleted}/${dashboardState.setupStepsTotal} ready",
                                style = MaterialTheme.typography.labelMedium,
                                color = extended.brandEmerald
                            )
                        }
                        Text(
                            text = "Start cleanly with zero sample numbers. Add your first real bank, cash, or wallet account to track live balances and unlock reports.",
                            style = MaterialTheme.typography.bodySmall,
                            color = extended.textSecondary
                        )
                        LinearProgressIndicator(
                            progress = { (dashboardState.setupStepsCompleted.toFloat() / dashboardState.setupStepsTotal.toFloat()).coerceIn(0.08f, 1f) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(6.dp)
                                .clip(RoundedCornerShape(3.dp)),
                            color = extended.brandEmerald,
                            trackColor = extended.elevatedSurface
                        )
                        OutlinedAnimatedCtaButton(
                            text = "Add Your First Account",
                            icon = Icons.Rounded.Add,
                            testTag = "overview_add_first_account_cta",
                            onClick = onOpenAddAccount
                        )
                    }
                }
            }
        } else if (dashboardState.userTier == DashboardUserTier.PARTIALLY_SET_UP && !dashboardState.nextRecommendedPrompt.isNullOrBlank()) {
            item(key = "overview_partial_setup_card") {
                EditorialLedgerSection(modifier = Modifier.testTag("overview_partial_setup_card")) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(AurevaSpacing.md),
                        verticalArrangement = Arrangement.spacedBy(AurevaSpacing.xs)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Setup Progress (${dashboardState.setupStepsCompleted}/${dashboardState.setupStepsTotal})",
                                style = MaterialTheme.typography.labelLarge,
                                color = extended.brandEmerald
                            )
                            Text(
                                text = "Analytics unlock automatically",
                                style = MaterialTheme.typography.labelSmall,
                                color = extended.textMuted
                            )
                        }
                        Text(
                            text = dashboardState.nextRecommendedPrompt,
                            style = MaterialTheme.typography.bodySmall,
                            color = extended.textSecondary
                        )
                        LinearProgressIndicator(
                            progress = { (dashboardState.setupStepsCompleted.toFloat() / dashboardState.setupStepsTotal.toFloat()).coerceIn(0.15f, 1f) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(6.dp)
                                .clip(RoundedCornerShape(3.dp)),
                            color = extended.brandEmerald,
                            trackColor = extended.elevatedSurface
                        )
                    }
                }
            }
        }

        // SECTION A2 — Inline Period Selector + 2x2 Financial Summary Bento Grid
        // Hidden for BRAND_NEW users (0 accounts & 0 transactions) to avoid misleading empty period filters and zero-value analytics clutter.
        if (dashboardState.userTier != DashboardUserTier.BRAND_NEW) {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(AurevaSpacing.sm)) {
                EditorialSectionHeader(
                    eyebrow = "FINANCIAL SUMMARY",
                    title = selectedPeriod.label,
                    actionLabel = if (selectedPeriod == FinoraDomainEngine.CashflowPeriodFilter.CUSTOM_RANGE) "Change Dates" else null,
                    onAction = if (selectedPeriod == FinoraDomainEngine.CashflowPeriodFilter.CUSTOM_RANGE) {
                        { showCustomRangeDialog = true }
                    } else null
                )
                AurevaFilterChips(
                    options = overviewPeriodOptions.map { it.label },
                    selectedOption = selectedPeriod.label,
                    onSelect = { label ->
                        val chosen = overviewPeriodOptions.first { it.label == label }
                        if (chosen == FinoraDomainEngine.CashflowPeriodFilter.CUSTOM_RANGE) {
                            showCustomRangeDialog = true
                        } else {
                            selectedPeriod = chosen
                        }
                    }
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(AurevaSpacing.sm)
                ) {
                    FinanceModuleSummaryCard(
                        title = "Income",
                        amountText = incomeDisplay,
                        caption = if (analytics.incomeCount > 0) "${analytics.incomeCount} inflow(s)" else "No inflows",
                        icon = Icons.Rounded.ArrowDownward,
                        accentColor = extended.positive,
                        testTag = "overview_open_income_module",
                        onClick = { onNavigate(FinoraRoutes.PERSONAL_INCOME) },
                        modifier = Modifier.weight(1f)
                    )
                    FinanceModuleSummaryCard(
                        title = "Expenses",
                        amountText = expenseDisplay,
                        caption = if (analytics.expenseCount > 0) "${analytics.expenseCount} expense(s)" else "No expenses",
                        icon = Icons.Rounded.ArrowUpward,
                        accentColor = extended.destructive,
                        testTag = "overview_open_expenses_module",
                        onClick = { onNavigate(FinoraRoutes.PERSONAL_EXPENSES) },
                        modifier = Modifier.weight(1f)
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(AurevaSpacing.sm)
                ) {
                    FinanceModuleSummaryCard(
                        title = "Savings",
                        amountText = savingsDisplay,
                        caption = if (goals.isEmpty()) "No goals yet" else "${activeGoals.size} active goal(s)",
                        icon = Icons.Rounded.Savings,
                        accentColor = extended.brandEmerald,
                        testTag = "overview_open_savings_card",
                        onClick = { onNavigate(FinoraRoutes.PERSONAL_SAVINGS) },
                        modifier = Modifier.weight(1f)
                    )
                    FinanceModuleSummaryCard(
                        title = "Available Balance",
                        amountText = if (accounts.isEmpty()) "Add Account" else "${accounts.size} ${if (accounts.size == 1) "Account" else "Accounts"}",
                        caption = if (hideBalance && accounts.isNotEmpty()) "Masked" else "Liquid: $rawBalanceDisplay",
                        icon = Icons.Rounded.AccountBalanceWallet,
                        accentColor = AurevaPalette.AccentBlue,
                        testTag = "overview_available_balance_card",
                        onClick = {
                            if (accounts.isEmpty() && canWrite) onOpenAddAccount()
                            else onNavigate(FinoraRoutes.PERSONAL_BALANCE_DETAILS)
                        },
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
        }

        // Primary Record Actions + Scrollable Full-Label Shortcuts
        if (canWrite) {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(AurevaSpacing.sm)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(AurevaSpacing.sm)
                    ) {
                        AurevaButton(
                            text = "Add Expense",
                            onClick = { onNavigate(FinoraRoutes.PERSONAL_ADD_EXPENSE) },
                            variant = AurevaButtonVariant.PRIMARY,
                            size = AurevaButtonSize.MEDIUM,
                            leadingIcon = Icons.Rounded.ArrowUpward,
                            modifier = Modifier.weight(1f),
                            testTag = "quick_add_expense_button"
                        )
                        AurevaButton(
                            text = "Add Income",
                            onClick = { onNavigate(FinoraRoutes.PERSONAL_ADD_INCOME) },
                            variant = AurevaButtonVariant.SECONDARY,
                            size = AurevaButtonSize.MEDIUM,
                            leadingIcon = Icons.Rounded.ArrowDownward,
                            modifier = Modifier.weight(1f),
                            testTag = "quick_add_income_button"
                        )
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(quickActionsScrollState),
                        horizontalArrangement = Arrangement.spacedBy(AurevaSpacing.sm)
                    ) {
                        FullLabelActionPill(
                            label = "Calendar",
                            icon = Icons.Rounded.CalendarMonth,
                            tint = extended.brandEmerald,
                            testTag = "overview_open_calendar_pill",
                            onClick = { onNavigate(FinoraRoutes.PERSONAL_CALENDAR) }
                        )
                        FullLabelActionPill(
                            label = "Reports & Growth",
                            icon = Icons.Rounded.PictureAsPdf,
                            tint = extended.destructive,
                            testTag = "overview_open_reports_growth_pill",
                            onClick = { onNavigate(FinoraRoutes.SETTINGS_PDF_REPORTS) }
                        )
                        FullLabelActionPill(
                            label = "Ask FINORA AI",
                            icon = Icons.Rounded.AutoAwesome,
                            tint = extended.brandEmerald,
                            testTag = "overview_open_ai_button",
                            onClick = { onNavigate(FinoraRoutes.AI_ASSISTANT) }
                        )
                        FullLabelActionPill(
                            label = "Transfers",
                            icon = Icons.Rounded.SwapHoriz,
                            tint = AurevaPalette.AccentBlue,
                            testTag = "overview_open_transfers_module",
                            onClick = { onNavigate(FinoraRoutes.PERSONAL_TRANSFERS) }
                        )
                        FullLabelActionPill(
                            label = "Accounts",
                            icon = Icons.Rounded.AccountBalanceWallet,
                            tint = extended.brandEmerald,
                            testTag = "quick_accounts_button",
                            onClick = { onNavigate(FinoraRoutes.PERSONAL_ACCOUNTS) }
                        )
                        FullLabelActionPill(
                            label = "Savings",
                            icon = Icons.Rounded.Savings,
                            tint = extended.positive,
                            testTag = "overview_open_savings_pill",
                            onClick = { onNavigate(FinoraRoutes.PERSONAL_SAVINGS) }
                        )
                        FullLabelActionPill(
                            label = "Recurring",
                            icon = Icons.Rounded.Repeat,
                            tint = AurevaPalette.AccentTeal,
                            testTag = "overview_open_recurring_pill",
                            onClick = { onNavigate(FinoraRoutes.PERSONAL_RECURRING) }
                        )
                    }
                }
            }
        }

        // SECTION B — Financial Overview (Shown ONLY when real cashflow data meets eligibility threshold!)
        if (dashboardState.showCashFlowSection) {
            item(key = "overview_cashflow_section") {
                EditorialSectionHeader(
                    eyebrow = "FINANCIAL OVERVIEW",
                    title = "Cash Flow & Budget",
                    actionLabel = "Full Analytics",
                    onAction = { onNavigate(FinoraRoutes.PERSONAL_REPORTS) }
                )
                EditorialLedgerSection(modifier = Modifier.testTag("overview_cashflow_section")) {
                    Column(
                        modifier = Modifier.padding(AurevaSpacing.md),
                        verticalArrangement = Arrangement.spacedBy(AurevaSpacing.md)
                    ) {
                        FinoraCashflowComparisonChart(
                            buckets = analytics.trendBuckets,
                            currencyCode = currency,
                            digitGrouping = prefs.digitGrouping,
                            currencyPlacement = prefs.currencyPlacement,
                            decimalPrecision = prefs.decimalPrecision,
                            hideValues = hideBalance
                        )
                        if (analytics.hasTransactions) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column {
                                    Text("Avg Daily Spend", style = MaterialTheme.typography.labelSmall, color = extended.textMuted)
                                    Text(
                                        text = if (hideBalance) "••••" else formatMoney(analytics.avgDailyExpenseMinor, currency),
                                        style = FinancialTextStyles.tableAmount,
                                        color = extended.textPrimary
                                    )
                                }
                                Column(horizontalAlignment = Alignment.End) {
                                    Text("Net Cash Flow", style = MaterialTheme.typography.labelSmall, color = extended.textMuted)
                                    Text(
                                        text = netCashflowDisplay,
                                        style = FinancialTextStyles.tableAmount,
                                        color = if (analytics.netCashflowMinor >= 0L) extended.positive else extended.destructive
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // Compact Budget Utilization Card ("Budget" header kept intact for scroll regression tests)
        item {
            EditorialSectionHeader(
                title = "Budget",
                actionLabel = if (budgets.isEmpty()) "Set budget" else "Manage",
                onAction = { onNavigate(FinoraRoutes.PERSONAL_BUDGETS) }
            )
            EditorialLedgerSection {
                val activeBudget = budgets.firstOrNull()
                if (activeBudget != null) {
                    val spent = analytics.expenseBreakdown.firstOrNull {
                        it.category.equals(activeBudget.category, ignoreCase = true)
                    }?.amountMinor ?: (cashflow.categorySpendMinor[activeBudget.category] ?: 0L)
                    val progress = FinoraDomainEngine.computeBudgetUtilization(
                        limitMinor = activeBudget.limitMinor.coerceAtLeast(1L),
                        spentMinor = spent
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                if (feedback.hapticsEnabled) feedback.playHapticOnly(FinoraFeedbackEvent.TAP)
                                onNavigate(FinoraRoutes.PERSONAL_BUDGETS)
                            }
                            .padding(AurevaSpacing.md),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(AurevaSpacing.md)
                    ) {
                        FinoraSavingsProgressRing(
                            percent = progress.percentUsed,
                            accentColor = if (progress.isOverBudget) extended.destructive else extended.brandEmerald
                        )
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(
                                text = activeBudget.category,
                                style = MaterialTheme.typography.titleSmall,
                                color = extended.textPrimary
                            )
                            Text(
                                text = if (hideBalance) "•••• / ••••" else "${formatMoney(spent, activeBudget.currency)} / ${formatMoney(activeBudget.limitMinor, activeBudget.currency)}",
                                style = MaterialTheme.typography.labelMedium,
                                color = if (progress.isOverBudget) extended.destructive else extended.brandEmerald
                            )
                            Text(
                                text = "${budgets.size} active budget limit(s) tracked",
                                style = MaterialTheme.typography.labelSmall,
                                color = extended.textMuted
                            )
                        }
                    }
                } else {
                    EditorialListRow(
                        title = "Monthly Budgets",
                        subtitle = "Set spending limits by category",
                        leadingIcon = Icons.Rounded.PieChart,
                        leadingTint = AurevaPalette.AccentOrange,
                        showChevron = true,
                        showBottomDivider = false,
                        onClick = { onNavigate(FinoraRoutes.PERSONAL_BUDGETS) }
                    )
                }
            }
        }

        // Single Canonical Mid-Content Banner Ad Slot (Sprint 3: visible after natural scroll,
        // clearly separated from financial actions, never repeated on other screens or buried at bottom)
        item(key = "overview_ad_banner_slot") {
            FinoraOverviewAdBanner(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = AurevaSpacing.xs),
                isAdFreePeriod = isAdFreePeriod
            )
        }

        // SECTION C — Expense Breakdown (Shown ONLY when >=2 real expenses exist; never empty clutter)
        if (dashboardState.showTopSpendingCategories && analytics.expenseBreakdown.isNotEmpty() && analytics.totalExpenseMinor > 0L) {
            item(key = "overview_top_spending_section") {
                EditorialSectionHeader(
                    eyebrow = "EXPENSE BREAKDOWN",
                    title = "Top Spending Categories",
                    actionLabel = "See All",
                    onAction = { onNavigate(FinoraRoutes.PERSONAL_EXPENSES) }
                )
                EditorialLedgerSection(modifier = Modifier.testTag("overview_top_spending_section")) {
                    Column(
                        modifier = Modifier.padding(AurevaSpacing.md),
                        verticalArrangement = Arrangement.spacedBy(AurevaSpacing.md)
                    ) {
                        FinoraExpenseRingGraphic(
                            items = analytics.expenseBreakdown,
                            totalExpenseMinor = analytics.totalExpenseMinor,
                            currencyCode = currency,
                            digitGrouping = prefs.digitGrouping,
                            currencyPlacement = prefs.currencyPlacement,
                            decimalPrecision = prefs.decimalPrecision,
                            hideValues = hideBalance
                        )
                        HorizontalDivider(color = extended.subtleBorder)
                        analytics.expenseBreakdown.take(5).forEach { item ->
                            val ratio = (item.percentOfTotal / 100f).coerceIn(0.02f, 1f)
                            val animRatio by animateFloatAsState(
                                targetValue = ratio,
                                animationSpec = tween(AurevaMotion.duration(360, reducedMotion)),
                                label = "overview_exp_cat_${item.category}"
                            )
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(AurevaRadii.sm))
                                    .clickable {
                                        if (feedback.hapticsEnabled) feedback.playHapticOnly(FinoraFeedbackEvent.NAVIGATION)
                                        onNavigateToCategoryExpenses(item.category)
                                    }
                                    .padding(vertical = 6.dp, horizontal = 4.dp)
                                    .testTag("overview_expense_category_${item.category}"),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = "${item.category} (${item.transactionCount})",
                                        style = MaterialTheme.typography.titleSmall,
                                        color = extended.textPrimary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f)
                                    )
                                    Text(
                                        text = if (hideBalance) "•••• (${item.percentOfTotal}%)" else "${formatMoney(item.amountMinor, currency)} (${item.percentOfTotal}%)",
                                        style = FinancialTextStyles.tableAmount,
                                        color = extended.textPrimary
                                    )
                                }
                                LinearProgressIndicator(
                                    progress = { animRatio },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(6.dp)
                                        .clip(RoundedCornerShape(3.dp)),
                                    color = extended.brandEmerald,
                                    trackColor = extended.elevatedSurface
                                )
                            }
                        }
                    }
                }
            }
        }

        // SECTION D — Income Sources (Shown ONLY for Active users with real income records)
        if (dashboardState.showIncomeSources && analytics.incomeSources.isNotEmpty() && analytics.totalIncomeMinor > 0L) {
            item(key = "overview_income_sources_section") {
                EditorialSectionHeader(
                    eyebrow = "INCOME SOURCES",
                    title = "Where Your Income Comes From",
                    actionLabel = "View Income",
                    onAction = { onNavigate(FinoraRoutes.PERSONAL_INCOME) }
                )
                EditorialLedgerSection(modifier = Modifier.testTag("overview_income_sources_section")) {
                    analytics.incomeSources.take(4).forEachIndexed { idx, src ->
                        EditorialListRow(
                            title = src.category,
                            subtitle = "${src.transactionCount} inflow(s) • ${src.percentOfTotal}% share",
                            trailingPrimary = if (hideBalance) "••••" else formatMoney(src.amountMinor, currency),
                            trailingColor = extended.positive,
                            leadingIcon = Icons.Rounded.ArrowDownward,
                            leadingTint = extended.positive,
                            showBottomDivider = idx < minOf(3, analytics.incomeSources.lastIndex),
                            onClick = { onNavigate(FinoraRoutes.PERSONAL_INCOME) }
                        )
                    }
                }
            }
        }

        // SECTION E — Savings Summary & ALL Active Savings Goals (Phase 21 guarantee preserved)
        item(key = "overview_goals_header") {
            EditorialSectionHeader(
                title = if (activeGoals.isEmpty()) "Savings Goals" else "Savings Goals (${activeGoals.size})",
                actionLabel = "View All Goals",
                onAction = { onNavigate(FinoraRoutes.PERSONAL_SAVINGS) },
                actionTestTag = "overview_view_all_goals_button"
            )
        }
        if (goals.isNotEmpty()) {
            item(key = "overview_savings_summary_strip") {
                EditorialMetricStrip(
                    items = listOf(
                        EditorialMetricItem(
                            label = "Total Saved",
                            value = if (hideBalance) "••••" else formatMoney(primarySavedMinor, currency),
                            valueColor = extended.brandEmerald
                        ),
                        EditorialMetricItem(
                            label = "Total Target",
                            value = if (hideBalance) "••••" else formatMoney(primaryTargetMinor, currency),
                            valueColor = extended.textPrimary
                        ),
                        EditorialMetricItem(
                            label = "Remaining",
                            value = if (hideBalance) "••••" else formatMoney(remainingTargetMinor, currency),
                            valueColor = extended.textSecondary
                        )
                    )
                )
            }
        }
        if (activeGoals.isEmpty()) {
            item(key = "overview_goals_empty") {
                EditorialLedgerSection(modifier = Modifier.testTag("overview_goals_empty_state")) {
                    EditorialEmptyState(
                        title = if (completedGoalsCount > 0) {
                            "All $completedGoalsCount goal${if (completedGoalsCount == 1) "" else "s"} completed"
                        } else {
                            "No savings goals yet"
                        },
                        message = if (completedGoalsCount > 0) {
                            "Your completed savings goals remain preserved in View All Goals."
                        } else {
                            "Create a goal for your emergency fund, travel, or milestones."
                        },
                        primaryActionLabel = if (completedGoalsCount > 0) "View All Goals" else if (canWrite) "Create Goal" else null,
                        onPrimaryAction = if (completedGoalsCount > 0 || canWrite) {
                            { onNavigate(FinoraRoutes.PERSONAL_SAVINGS) }
                        } else null,
                        actionTestTag = "overview_goals_empty_cta"
                    )
                }
            }
        } else {
            items(
                items = activeGoals,
                key = { goal -> "overview_goal_${goal.id.ifBlank { goal.name }}" }
            ) { goal ->
                val targetSafe = goal.targetMinor.coerceAtLeast(1L)
                val fraction = (goal.savedMinor.toFloat() / targetSafe.toFloat()).coerceIn(0f, 1f)
                val percentInt = ((goal.savedMinor * 100L) / targetSafe).coerceIn(0L, 100L).toInt()
                val animatedGoalProgress by animateFloatAsState(
                    targetValue = fraction,
                    animationSpec = tween(AurevaMotion.duration(420, reducedMotion)),
                    label = "overview_goal_progress_${goal.id}"
                )
                EditorialLedgerSection(
                    modifier = Modifier
                        .clickable {
                            if (feedback.hapticsEnabled) feedback.playHapticOnly(FinoraFeedbackEvent.TAP)
                            val target = if (goal.id.isNotBlank()) FinoraRoutes.savingsGoalDetail(goal.id) else FinoraRoutes.PERSONAL_SAVINGS
                            onNavigate(target)
                        }
                        .testTag("overview_goal_card_${goal.id}")
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(AurevaSpacing.md),
                        verticalArrangement = Arrangement.spacedBy(AurevaSpacing.xs)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = goal.name,
                                    style = MaterialTheme.typography.titleSmall,
                                    color = extended.textPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                if (!goal.targetDateLabel.isNullOrBlank()) {
                                    Text(
                                        text = "Target: ${goal.targetDateLabel}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = extended.textMuted
                                    )
                                }
                            }
                            Column(horizontalAlignment = Alignment.End) {
                                Text(
                                    text = if (hideBalance) "•••• / ••••" else "${formatMoney(goal.savedMinor, goal.currency)} / ${formatMoney(goal.targetMinor, goal.currency)}",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = extended.brandEmerald
                                )
                                Text(
                                    text = "$percentInt% saved",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = extended.textSecondary
                                )
                            }
                        }
                        LinearProgressIndicator(
                            progress = { animatedGoalProgress },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(8.dp)
                                .clip(RoundedCornerShape(4.dp)),
                            color = extended.brandEmerald,
                            trackColor = extended.elevatedSurface
                        )
                    }
                }
            }
        }

        // SECTION F — Recent Transactions
        item {
            EditorialSectionHeader(
                title = "Recent Transactions",
                actionLabel = "View all",
                onAction = { onNavigate(FinoraRoutes.PERSONAL_TRANSACTIONS) }
            )
        }

        if (transactionsState is CloudUiState.Loading && transactions.isEmpty()) {
            item { FinoraLoadingSkeleton(lines = 3) }
        } else if (transactions.isEmpty()) {
            item {
                EditorialEmptyState(
                    title = "No transactions yet",
                    message = if (accounts.isEmpty()) {
                        "Add a bank, cash, or wallet account to start tracking."
                    } else {
                        "Record your first income or expense to see activity here."
                    },
                    primaryActionLabel = if (accounts.isEmpty()) "Add Account" else "Record Expense",
                    onPrimaryAction = {
                        if (accounts.isEmpty()) onOpenAddAccount()
                        else onNavigate(FinoraRoutes.PERSONAL_ADD_EXPENSE)
                    },
                    actionTestTag = "overview_empty_cta_button"
                )
            }
        } else {
            item {
                EditorialLedgerSection {
                    transactions.take(4).forEachIndexed { idx, tx ->
                        val kind = tx.resolvedKind()
                        val prefix = when (kind) {
                            TransactionKind.INCOME, TransactionKind.REFUND -> "+"
                            TransactionKind.EXPENSE -> "-"
                            TransactionKind.TRANSFER -> "⇄ "
                        }
                        val color = when (kind) {
                            TransactionKind.INCOME, TransactionKind.REFUND -> extended.positive
                            TransactionKind.TRANSFER -> AurevaPalette.AccentBlue
                            TransactionKind.EXPENSE -> extended.textPrimary
                        }
                        val icon = when (kind) {
                            TransactionKind.INCOME, TransactionKind.REFUND -> Icons.Rounded.ArrowDownward
                            TransactionKind.TRANSFER -> Icons.Rounded.SwapHoriz
                            TransactionKind.EXPENSE -> Icons.Rounded.ArrowUpward
                        }
                        EditorialListRow(
                            title = tx.title,
                            subtitle = "${tx.category} • ${formatEpochDate(tx.dateEpochMs, datePattern, prefs.resolvedTimeZoneId())}",
                            trailingPrimary = if (hideBalance) "••••" else "$prefix${formatMoney(tx.amountMinor, tx.currency)}",
                            trailingSecondary = kind.label,
                            trailingColor = color,
                            leadingIcon = icon,
                            leadingTint = color,
                            showChevron = true,
                            showBottomDivider = idx < minOf(3, transactions.lastIndex),
                            onClick = { onNavigate(FinoraRoutes.transactionDetail(tx.id)) }
                        )
                    }
                }
            }
        }

        // Financial Insights moved out of main Dashboard into AI Insights hub (Section P4)

        // Separate Digital Khata, PDF Reports, Bills & Optional Manual Recurring Access
        item {
            EditorialSectionHeader(
                title = "Khata, Reports & Bills",
                actionLabel = "Open Khata",
                onAction = { onNavigate(FinoraRoutes.KHATA_OVERVIEW) }
            )
            EditorialLedgerSection {
                EditorialListRow(
                    title = "Digital Khata",
                    subtitle = if (khataEntries.isEmpty()) {
                        "Track money given & received"
                    } else if (khataNetMinor >= 0L) {
                        "Net receivable"
                    } else {
                        "Net payable"
                    },
                    trailingPrimary = khataDisplay,
                    trailingColor = if (khataEntries.isEmpty()) extended.textMuted else if (khataNetMinor >= 0L) extended.positive else extended.destructive,
                    leadingIcon = Icons.Rounded.Book,
                    leadingTint = extended.brandEmerald,
                    showChevron = true,
                    onClick = { onNavigate(FinoraRoutes.KHATA_OVERVIEW) }
                )
                EditorialListRow(
                    title = "Reports & Growth",
                    subtitle = "Analytics, growth comparisons & PDF statements",
                    leadingIcon = Icons.Rounded.PictureAsPdf,
                    leadingTint = extended.destructive,
                    showChevron = true,
                    testTag = "overview_pdf_reports_row",
                    onClick = { onNavigate(FinoraRoutes.SETTINGS_PDF_REPORTS) }
                )
                EditorialListRow(
                    title = "Financial Calendar",
                    subtitle = "Bills, income, savings & Khata by date",
                    leadingIcon = Icons.Rounded.CalendarMonth,
                    leadingTint = extended.brandEmerald,
                    showChevron = true,
                    testTag = "overview_calendar_row",
                    onClick = { onNavigate(FinoraRoutes.PERSONAL_CALENDAR) }
                )
                EditorialListRow(
                    title = if (upcomingBills.isEmpty()) "Bills & Debts" else "Bills & Debts (${upcomingBills.size} due)",
                    subtitle = if (upcomingBills.isEmpty()) {
                        "Track rent, EMIs & payables"
                    } else {
                        val nextBill = upcomingBills.first()
                        val billAmt = if (hideBalance) "••••" else formatMoney(nextBill.remainingMinor, nextBill.currency)
                        "Next: ${nextBill.title} • $billAmt"
                    },
                    leadingIcon = Icons.Rounded.ReceiptLong,
                    leadingTint = AurevaPalette.AccentBlue,
                    showChevron = true,
                    onClick = { onNavigate(FinoraRoutes.PERSONAL_BILLS) }
                )
                EditorialListRow(
                    title = "Recurring Payments (Manual)",
                    subtitle = if (activeRecurringCount == 0) {
                        "Optional reminder tracker for rent or SIPs"
                    } else {
                        "$activeRecurringCount active schedule(s) • Manual control"
                    },
                    leadingIcon = Icons.Rounded.Repeat,
                    leadingTint = AurevaPalette.AccentTeal,
                    showChevron = true,
                    showBottomDivider = false,
                    testTag = "overview_recurring_row",
                    onClick = { onNavigate(FinoraRoutes.PERSONAL_RECURRING) }
                )
            }
        }
    }
}

@Composable
fun AccountsListScreen(
    accountsState: CloudUiState<List<AccountDoc>>,
    primaryCurrency: String,
    canWrite: Boolean,
    onAddAccount: (String, AccountKind, String, String, String?, (String?) -> Unit) -> Unit,
    onOpenAccount: (String) -> Unit,
    onBack: () -> Unit,
    hideBalance: Boolean = false,
    onOpenAddAccount: (() -> Unit)? = null
) {
    val extended = LocalAurevaColors.current
    val accounts = (accountsState as? CloudUiState.Success)?.data.orEmpty()
    var showAddDialog by remember { mutableStateOf(false) }
    var name by remember { mutableStateOf("") }
    var kind by remember { mutableStateOf(AccountKind.BANK) }
    var openingBalance by remember { mutableStateOf("") }
    var currency by remember { mutableStateOf(primaryCurrency) }
    var note by remember { mutableStateOf("") }
    var nameError by remember { mutableStateOf<String?>(null) }
    var openingBalanceError by remember { mutableStateOf<String?>(null) }
    var errorMsg by remember { mutableStateOf<String?>(null) }
    var submitting by remember { mutableStateOf(false) }

    val triggerAddAccount: () -> Unit = {
        if (onOpenAddAccount != null) {
            onOpenAddAccount()
        } else {
            showAddDialog = true
        }
    }

    if (showAddDialog) {
        AurevaModalDialog(
            title = "Add Real Account",
            subtitle = "Enter your real opening balance (0.00 if starting empty)",
            icon = Icons.Rounded.AccountBalanceWallet,
            onDismiss = { showAddDialog = false },
            primaryActionLabel = "Save Account",
            primaryLoading = submitting,
            onPrimaryAction = {
                if (submitting) return@AurevaModalDialog
                val validation = FinoraFormValidator.validateAccountForm(
                    name = name,
                    openingBalanceInput = openingBalance,
                    currency = currency
                )
                nameError = validation.nameError
                openingBalanceError = validation.openingBalanceError
                errorMsg = validation.currencyError
                if (!validation.isValid) return@AurevaModalDialog

                submitting = true
                onAddAccount(name, kind, openingBalance, currency, note) { err ->
                    submitting = false
                    if (err == null) {
                        showAddDialog = false
                        name = ""
                        openingBalance = ""
                        note = ""
                        nameError = null
                        openingBalanceError = null
                        errorMsg = null
                    } else {
                        errorMsg = err
                    }
                }
            },
            secondaryActionLabel = "Cancel",
            onSecondaryAction = { showAddDialog = false }
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(AurevaSpacing.sm)) {
                AurevaTextField(
                    value = name,
                    onValueChange = { name = it; nameError = null; errorMsg = null },
                    label = "Account Name *",
                    placeholder = "e.g., Primary Bank, Cash Wallet",
                    errorText = nameError,
                    testTag = "add_account_name_input"
                )
                AurevaFilterChips(
                    options = AccountKind.entries.map { it.label },
                    selectedOption = kind.label,
                    onSelect = { label -> kind = AccountKind.entries.first { it.label == label } }
                )
                AurevaTextField(
                    value = openingBalance,
                    onValueChange = { openingBalance = it; openingBalanceError = null; errorMsg = null },
                    label = "Opening Balance",
                    placeholder = "0.00",
                    errorText = openingBalanceError ?: errorMsg,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    testTag = "add_account_balance_input"
                )
                AurevaFilterChips(
                    options = FinoraDomainEngine.supportedCurrencies,
                    selectedOption = currency,
                    onSelect = { currency = it }
                )
                AurevaTextField(
                    value = note,
                    onValueChange = { note = it.take(120) },
                    label = "Institution / Note (Optional)",
                    placeholder = "e.g., Savings account ending 4821"
                )
            }
        }
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .testTag("accounts_list_screen"),
        contentPadding = PaddingValues(AurevaSpacing.md),
        verticalArrangement = Arrangement.spacedBy(AurevaSpacing.md)
    ) {
        item {
            EditorialPageHeader(
                eyebrow = "PERSONAL FINANCE",
                title = "My Accounts",
                subtitle = if (accounts.isEmpty()) "No accounts configured yet" else "${accounts.size} active account(s)",
                onBack = onBack,
                trailing = if (canWrite) {
                    {
                        AurevaButton(
                            text = "Add Account",
                            onClick = triggerAddAccount,
                            size = AurevaButtonSize.SMALL,
                            leadingIcon = Icons.Rounded.Add,
                            testTag = "open_add_account_button"
                        )
                    }
                } else null
            )
        }

        if (accountsState is CloudUiState.Error) {
            item {
                NoticeBanner(
                    title = "Could Not Load Accounts",
                    message = accountsState.message,
                    icon = Icons.Rounded.Info,
                    tone = StatusPillTone.DESTRUCTIVE
                )
            }
        } else if (accountsState is CloudUiState.Loading) {
            item {
                FinoraLoadingSkeleton(lines = 4)
            }
        } else if (accounts.isEmpty()) {
            item {
                EditorialLedgerSection(modifier = Modifier.testTag("accounts_empty_state_card")) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(AurevaSpacing.lg),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(AurevaSpacing.sm)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.AccountBalanceWallet,
                            contentDescription = null,
                            tint = extended.brandEmerald,
                            modifier = Modifier.size(40.dp)
                        )
                        Text(
                            text = "No accounts yet",
                            style = MaterialTheme.typography.titleMedium,
                            color = extended.textPrimary,
                            textAlign = TextAlign.Center
                        )
                        Text(
                            text = "Add your real cash, bank, digital wallet, or credit card accounts. FINORA never inserts placeholder balances.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = extended.textSecondary,
                            textAlign = TextAlign.Center
                        )
                        if (canWrite) {
                            Spacer(modifier = Modifier.height(AurevaSpacing.xs))
                            OutlinedAnimatedCtaButton(
                                text = "Add Account",
                                icon = Icons.Rounded.Add,
                                testTag = "accounts_empty_add_button",
                                onClick = triggerAddAccount
                            )
                        }
                    }
                }
            }
        } else {
            item {
                EditorialLedgerSection {
                    accounts.forEachIndexed { idx, acc ->
                        EditorialListRow(
                            title = acc.name,
                            subtitle = listOfNotNull(acc.resolvedKind().label, acc.institutionNote).joinToString(" • "),
                            trailingPrimary = if (hideBalance) "••••••" else MoneyAmount(acc.balanceMinor, acc.currency).format(),
                            trailingSecondary = acc.currency,
                            trailingColor = if (acc.balanceMinor >= 0L) extended.textPrimary else extended.destructive,
                            leadingIcon = if (acc.resolvedKind() == AccountKind.CREDIT_CARD) Icons.Rounded.CreditCard else Icons.Rounded.AccountBalance,
                            showChevron = true,
                            showBottomDivider = idx < accounts.lastIndex,
                            onClick = { onOpenAccount(acc.id) }
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun AccountDetailScreen(
    account: AccountDoc?,
    transactions: List<TransactionDoc>,
    canWrite: Boolean,
    onUpdateAccount: (AccountDoc, String, AccountKind, String?, (String?) -> Unit) -> Unit = { _, _, _, _, cb -> cb(null) },
    onDeleteAccount: (AccountDoc) -> Unit,
    onOpenTransaction: (String) -> Unit,
    onBack: () -> Unit,
    hideBalance: Boolean = false
) {
    val extended = LocalAurevaColors.current
    var showDeleteConfirm by remember { mutableStateOf(false) }
    var showEditDialog by remember { mutableStateOf(false) }
    var editName by remember(account?.id) { mutableStateOf(account?.name.orEmpty()) }
    var editKind by remember(account?.id) { mutableStateOf(account?.resolvedKind() ?: AccountKind.BANK) }
    var editNote by remember(account?.id) { mutableStateOf(account?.institutionNote.orEmpty()) }
    var editError by remember { mutableStateOf<String?>(null) }

    if (account != null && showEditDialog) {
        AurevaModalDialog(
            title = "Edit Account",
            subtitle = "Opening balance & currency stay preserved for ledger integrity",
            icon = Icons.Rounded.Edit,
            onDismiss = { showEditDialog = false },
            primaryActionLabel = "Save Changes",
            onPrimaryAction = {
                onUpdateAccount(account, editName, editKind, editNote) { err ->
                    if (err == null) {
                        showEditDialog = false
                        editError = null
                    } else {
                        editError = err
                    }
                }
            },
            secondaryActionLabel = "Cancel",
            onSecondaryAction = { showEditDialog = false }
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(AurevaSpacing.sm)) {
                AurevaTextField(
                    value = editName,
                    onValueChange = { editName = it; editError = null },
                    label = "Account Name *",
                    errorText = editError,
                    testTag = "edit_account_name_input"
                )
                AurevaFilterChips(
                    options = AccountKind.entries.map { it.label },
                    selectedOption = editKind.label,
                    onSelect = { label -> editKind = AccountKind.entries.first { it.label == label } }
                )
                AurevaTextField(
                    value = editNote,
                    onValueChange = { editNote = it.take(120) },
                    label = "Institution / Note (Optional)"
                )
            }
        }
    }

    if (account != null && showDeleteConfirm) {
        EditorialDestructiveConfirmDialog(
            title = "Delete '${account.name}'?",
            message = "This permanently removes this account from your Cloud Firestore workspace.",
            onConfirm = {
                showDeleteConfirm = false
                onDeleteAccount(account)
                onBack()
            },
            onDismiss = { showDeleteConfirm = false }
        )
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(AurevaSpacing.md),
        verticalArrangement = Arrangement.spacedBy(AurevaSpacing.md)
    ) {
        item {
            EditorialPageHeader(
                eyebrow = "ACCOUNT DETAIL",
                title = account?.name ?: "Account Not Found",
                subtitle = account?.resolvedKind()?.label,
                onBack = onBack,
                trailing = if (account != null && canWrite) {
                    {
                        Row(horizontalArrangement = Arrangement.spacedBy(AurevaSpacing.xs)) {
                            AurevaButton(
                                text = "Edit",
                                onClick = {
                                    editName = account.name
                                    editKind = account.resolvedKind()
                                    editNote = account.institutionNote.orEmpty()
                                    editError = null
                                    showEditDialog = true
                                },
                                variant = AurevaButtonVariant.OUTLINE,
                                size = AurevaButtonSize.SMALL,
                                leadingIcon = Icons.Rounded.Edit,
                                testTag = "edit_account_button"
                            )
                            AurevaButton(
                                text = "Delete",
                                onClick = { showDeleteConfirm = true },
                                variant = AurevaButtonVariant.DESTRUCTIVE,
                                size = AurevaButtonSize.SMALL,
                                leadingIcon = Icons.Rounded.DeleteOutline
                            )
                        }
                    }
                } else null
            )
        }

        if (account == null) {
            item {
                EditorialEmptyState(
                    title = "Account unavailable",
                    message = "This account may have been deleted or belongs to another workspace."
                )
            }
        } else {
            item {
                EditorialMetricStrip(
                    items = listOf(
                        EditorialMetricItem(
                            label = "Current Balance",
                            value = if (hideBalance) "••••••" else MoneyAmount(account.balanceMinor, account.currency).format(),
                            valueColor = if (account.balanceMinor >= 0L) extended.positive else extended.destructive
                        ),
                        EditorialMetricItem(
                            label = "Opening Balance",
                            value = if (hideBalance) "••••••" else MoneyAmount(account.openingBalanceMinor, account.currency).format()
                        )
                    )
                )
            }
            val accountTxs = transactions.filter { it.accountId == account.id || it.toAccountId == account.id }
            item {
                EditorialSectionHeader(eyebrow = "HISTORY", title = "Account Transactions (${accountTxs.size})")
            }
            if (accountTxs.isEmpty()) {
                item {
                    EditorialEmptyState(
                        title = "No activity for this account",
                        message = "Income, expenses, and transfers linked to ${account.name} will appear here."
                    )
                }
            } else {
                item {
                    EditorialLedgerSection {
                        accountTxs.forEachIndexed { idx, tx ->
                            EditorialListRow(
                                title = tx.title,
                                subtitle = "${tx.category} • ${formatEpochDate(tx.dateEpochMs)}",
                                trailingPrimary = if (hideBalance) "••••" else MoneyAmount(tx.amountMinor, tx.currency).format(),
                                trailingSecondary = tx.resolvedKind().label,
                                showChevron = true,
                                showBottomDivider = idx < accountTxs.lastIndex,
                                onClick = { onOpenTransaction(tx.id) }
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun TransactionsListScreen(
    transactionsState: CloudUiState<List<TransactionDoc>>,
    canWrite: Boolean,
    onAddExpense: () -> Unit,
    onAddIncome: () -> Unit,
    onOpenDetail: (String) -> Unit,
    onOpenIncomeModule: () -> Unit = {},
    onOpenExpensesModule: () -> Unit = {},
    onOpenTransfers: () -> Unit = {},
    hideBalance: Boolean = false
) {
    val extended = LocalAurevaColors.current
    val feedback = LocalFinoraFeedback.current
    val allTx = (transactionsState as? CloudUiState.Success)?.data.orEmpty()
    var query by remember { mutableStateOf("") }
    var filterKind by remember { mutableStateOf("All") }
    var dateRange by remember { mutableStateOf("All Time") }

    val filtered = remember(allTx, query, filterKind, dateRange) {
        val nowMs = System.currentTimeMillis()
        val cutoffMs: Long? = when (dateRange) {
            "7 Days" -> nowMs - 7L * 24L * 60L * 60L * 1000L
            "30 Days" -> nowMs - 30L * 24L * 60L * 60L * 1000L
            else -> null
        }
        allTx.filter { tx ->
            val kindOk = filterKind == "All" || tx.resolvedKind().label == filterKind
            val dateOk = cutoffMs == null || tx.dateEpochMs >= cutoffMs
            val qOk = query.isBlank() ||
                tx.title.contains(query, ignoreCase = true) ||
                tx.category.contains(query, ignoreCase = true) ||
                (tx.notes?.contains(query, ignoreCase = true) == true)
            kindOk && dateOk && qOk
        }
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .testTag("transactions_list_screen"),
        contentPadding = PaddingValues(AurevaSpacing.md),
        verticalArrangement = Arrangement.spacedBy(AurevaSpacing.md)
    ) {
        item {
            EditorialPageHeader(
                eyebrow = "Ledger",
                title = "Transactions",
                subtitle = if (allTx.isEmpty()) "Income, expenses & transfers" else "${filtered.size} of ${allTx.size} recorded"
            )
        }

        // Horizontally scrollable full-label module strip (never clips Income / Expenses / Transfers!)
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(AurevaSpacing.sm)
            ) {
                FullLabelActionPill(
                    label = "Income",
                    icon = Icons.Rounded.ArrowDownward,
                    tint = extended.positive,
                    testTag = "ledger_open_income_module",
                    onClick = onOpenIncomeModule
                )
                FullLabelActionPill(
                    label = "Expenses",
                    icon = Icons.Rounded.ArrowUpward,
                    tint = extended.destructive,
                    testTag = "ledger_open_expenses_module",
                    onClick = onOpenExpensesModule
                )
                FullLabelActionPill(
                    label = "Transfers",
                    icon = Icons.Rounded.SwapHoriz,
                    tint = AurevaPalette.AccentBlue,
                    testTag = "ledger_open_transfers_module",
                    onClick = onOpenTransfers
                )
            }
        }

        if (canWrite) {
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(AurevaSpacing.sm)) {
                    AurevaButton(
                        text = "Add Income",
                        onClick = onAddIncome,
                        variant = AurevaButtonVariant.PRIMARY,
                        size = AurevaButtonSize.MEDIUM,
                        modifier = Modifier.weight(1f)
                    )
                    AurevaButton(
                        text = "Add Expense",
                        onClick = onAddExpense,
                        variant = AurevaButtonVariant.SECONDARY,
                        size = AurevaButtonSize.MEDIUM,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }

        item {
            AurevaSearchField(
                query = query,
                onQueryChange = { query = it },
                placeholder = "Search by title, category, or note",
                testTag = "tx_search_input"
            )
        }

        item {
            AurevaFilterChips(
                options = listOf("All", "Income", "Expense", "Transfer", "Refund"),
                selectedOption = filterKind,
                onSelect = {
                    feedback.trigger(FinoraFeedbackEvent.SELECTION)
                    filterKind = it
                }
            )
        }

        item {
            AurevaFilterChips(
                options = listOf("All Time", "7 Days", "30 Days"),
                selectedOption = dateRange,
                onSelect = {
                    feedback.trigger(FinoraFeedbackEvent.SELECTION)
                    dateRange = it
                }
            )
        }

        if (transactionsState is CloudUiState.Error) {
            item {
                NoticeBanner(
                    title = "Could Not Load Transactions",
                    message = transactionsState.message,
                    icon = Icons.Rounded.Info,
                    tone = StatusPillTone.DESTRUCTIVE
                )
            }
        } else if (transactionsState is CloudUiState.Loading) {
            item {
                FinoraLoadingSkeleton(lines = 4)
            }
        } else if (filtered.isEmpty()) {
            item {
                EditorialEmptyState(
                    title = if (allTx.isEmpty()) "No transactions yet" else "No matching transactions",
                    message = if (allTx.isEmpty()) {
                        "Every transaction you add updates your real account balance automatically."
                    } else {
                        "Try clearing your search, changing the date range, or selecting another transaction type."
                    }
                )
            }
        } else {
            items(
                items = filtered,
                key = { tx -> tx.id.ifBlank { "${tx.dateEpochMs}_${tx.title}_${tx.amountMinor}" } }
            ) { tx ->
                val kind = tx.resolvedKind()
                val prefix = when (kind) {
                    TransactionKind.INCOME, TransactionKind.REFUND -> "+"
                    TransactionKind.EXPENSE -> "-"
                    TransactionKind.TRANSFER -> "⇄ "
                }
                EditorialLedgerSection {
                    EditorialListRow(
                        title = tx.title,
                        subtitle = "${tx.category} • ${formatEpochDate(tx.dateEpochMs)}${if (tx.recurring) " • Recurring" else ""}",
                        trailingPrimary = if (hideBalance) "••••" else "$prefix${MoneyAmount(tx.amountMinor, tx.currency).format()}",
                        trailingSecondary = kind.label,
                        trailingColor = when (kind) {
                            TransactionKind.INCOME, TransactionKind.REFUND -> extended.positive
                            TransactionKind.TRANSFER -> extended.brandGoldInk
                            TransactionKind.EXPENSE -> extended.textPrimary
                        },
                        showChevron = true,
                        showBottomDivider = false,
                        onClick = { onOpenDetail(tx.id) }
                    )
                }
            }
        }
    }
}

@Composable
fun TransactionDetailScreen(
    tx: TransactionDoc?,
    accounts: List<AccountDoc>,
    canWrite: Boolean,
    onUpdate: (TransactionDoc, String, String, String?, Boolean, (String?) -> Unit) -> Unit = { _, _, _, _, _, cb -> cb(null) },
    onDelete: (TransactionDoc) -> Unit,
    onBack: () -> Unit,
    onTogglePaymentStatus: ((TransactionDoc, PaymentStatus, (String?) -> Unit) -> Unit)? = null,
    prefs: UserUiPreferences = UserUiPreferences()
) {
    val extended = LocalAurevaColors.current
    var confirmDelete by remember { mutableStateOf(false) }
    var showEdit by remember { mutableStateOf(false) }
    var editTitle by remember(tx?.id) { mutableStateOf(tx?.title.orEmpty()) }
    var editCategory by remember(tx?.id) { mutableStateOf(tx?.category.orEmpty()) }
    var editNotes by remember(tx?.id) { mutableStateOf(tx?.notes.orEmpty()) }
    var editRecurring by remember(tx?.id) { mutableStateOf(tx?.recurring ?: false) }
    var editErr by remember { mutableStateOf<String?>(null) }
    var editSubmitting by remember { mutableStateOf(false) }
    var statusUpdating by remember { mutableStateOf(false) }
    var statusErr by remember { mutableStateOf<String?>(null) }

    if (tx != null && showEdit) {
        val cats = when (tx.resolvedKind()) {
            TransactionKind.INCOME -> FinoraDomainEngine.incomeCategories
            TransactionKind.TRANSFER -> listOf("Internal Transfer")
            else -> FinoraDomainEngine.expenseCategories
        }
        AurevaModalDialog(
            title = "Edit Transaction",
            subtitle = "Amount & linked account stay immutable; delete & re-enter to change amount",
            icon = Icons.Rounded.Edit,
            onDismiss = { showEdit = false },
            primaryActionLabel = "Save Changes",
            primaryLoading = editSubmitting,
            onPrimaryAction = {
                if (editSubmitting) return@AurevaModalDialog
                editSubmitting = true
                onUpdate(tx, editTitle, editCategory, editNotes, editRecurring) { err ->
                    editSubmitting = false
                    if (err == null) {
                        showEdit = false
                        editErr = null
                    } else editErr = err
                }
            },
            secondaryActionLabel = "Cancel",
            onSecondaryAction = { showEdit = false }
        ) {
            Column(
                verticalArrangement = Arrangement.spacedBy(AurevaSpacing.sm)
            ) {
                AurevaTextField(
                    value = editTitle,
                    onValueChange = { editTitle = it; editErr = null },
                    label = "Description / Title *",
                    errorText = editErr,
                    testTag = "edit_tx_title_input"
                )
                AurevaFilterChips(
                    options = cats,
                    selectedOption = editCategory,
                    onSelect = { editCategory = it }
                )
                AurevaTextField(
                    value = editNotes,
                    onValueChange = { editNotes = it.take(300) },
                    label = "Notes (Optional)"
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Mark as Recurring", style = MaterialTheme.typography.titleSmall, color = extended.textPrimary)
                    Switch(checked = editRecurring, onCheckedChange = { editRecurring = it })
                }
            }
        }
    }

    if (tx != null && confirmDelete) {
        EditorialDestructiveConfirmDialog(
            title = "Delete Transaction?",
            message = "This removes '${tx.title}' and atomically restores the affected account balance(s) in Cloud Firestore.",
            onConfirm = {
                confirmDelete = false
                onDelete(tx)
                onBack()
            },
            onDismiss = { confirmDelete = false }
        )
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(AurevaSpacing.md),
        verticalArrangement = Arrangement.spacedBy(AurevaSpacing.md)
    ) {
        item {
            EditorialPageHeader(
                eyebrow = "TRANSACTION RECORD",
                title = tx?.title ?: "Transaction Not Found",
                subtitle = tx?.resolvedKind()?.label,
                onBack = onBack,
                trailing = if (tx != null && canWrite) {
                    {
                        Row(horizontalArrangement = Arrangement.spacedBy(AurevaSpacing.xs)) {
                            AurevaButton(
                                text = "Edit",
                                onClick = {
                                    editTitle = tx.title
                                    editCategory = tx.category
                                    editNotes = tx.notes.orEmpty()
                                    editRecurring = tx.recurring
                                    editErr = null
                                    showEdit = true
                                },
                                variant = AurevaButtonVariant.OUTLINE,
                                size = AurevaButtonSize.SMALL,
                                leadingIcon = Icons.Rounded.Edit,
                                testTag = "edit_tx_button"
                            )
                            AurevaButton(
                                text = "Delete",
                                onClick = { confirmDelete = true },
                                variant = AurevaButtonVariant.DESTRUCTIVE,
                                size = AurevaButtonSize.SMALL
                            )
                        }
                    }
                } else null
            )
        }
        if (tx != null) {
            val fromAcc = accounts.firstOrNull { it.id == tx.accountId }?.name ?: tx.accountId
            val toAcc = tx.toAccountId?.let { id -> accounts.firstOrNull { it.id == id }?.name ?: id }
            val scale = CountryRegionCatalog.currencyScale(tx.currency)
            val amtFormatted = MoneyAmount(tx.amountMinor, tx.currency).formatWithConfig(
                grouping = prefs.digitGrouping,
                placement = prefs.currencyPlacement,
                precisionOverride = scale
            )
            val dateFormatted = FinoraDomainEngine.formatDateWithPattern(
                tx.dateEpochMs,
                prefs.dateFormatPattern,
                prefs.resolvedTimeZoneId()
            )
            val payStatus = tx.resolvedPaymentStatus()
            val payMethod = tx.resolvedPaymentMethod()
            item {
                EditorialLedgerSection {
                    EditorialListRow(title = "Amount", trailingPrimary = amtFormatted)
                    EditorialListRow(title = "Type", trailingPrimary = tx.resolvedKind().label)
                    EditorialListRow(title = "Payment Status", trailingPrimary = payStatus.label)
                    if (payMethod != null) {
                        EditorialListRow(title = "Payment Method", trailingPrimary = payMethod.label)
                    }
                    if (!tx.partyName.isNullOrBlank()) {
                        EditorialListRow(title = "Party / Customer / Vendor", trailingPrimary = tx.partyName)
                    }
                    if (tx.taxMinor != null && tx.taxMinor > 0L) {
                        val taxLabel = MoneyAmount(tx.taxMinor, tx.currency).formatWithConfig(
                            grouping = prefs.digitGrouping,
                            placement = prefs.currencyPlacement,
                            precisionOverride = scale
                        )
                        val pctPart = tx.taxPercent?.let { " ($it%)" }.orEmpty()
                        val modePart = if (tx.taxInclusive == true) " • Incl." else " • Excl."
                        EditorialListRow(title = "Tax Breakdown$pctPart$modePart", trailingPrimary = taxLabel)
                    }
                    if (!tx.fxSourceLabel.isNullOrBlank()) {
                        EditorialListRow(title = "FX Snapshot", trailingPrimary = tx.fxSourceLabel)
                    }
                    EditorialListRow(title = "Category", trailingPrimary = tx.category)
                    EditorialListRow(title = "Account", trailingPrimary = fromAcc)
                    if (!toAcc.isNullOrBlank()) {
                        EditorialListRow(title = "Destination Account", trailingPrimary = toAcc)
                    }
                    EditorialListRow(title = "Date", trailingPrimary = dateFormatted)
                    EditorialListRow(title = "Recurring", trailingPrimary = if (tx.recurring) "Yes" else "No")
                    EditorialListRow(
                        title = "Notes",
                        subtitle = tx.notes ?: "None",
                        showBottomDivider = false
                    )
                }
            }
            if (canWrite && onTogglePaymentStatus != null && tx.resolvedKind() != TransactionKind.TRANSFER) {
                item {
                    val target = if (payStatus == PaymentStatus.PENDING) PaymentStatus.PAID else PaymentStatus.PENDING
                    AurevaButton(
                        text = if (payStatus == PaymentStatus.PENDING) "Mark Paid & Update Account Balance" else "Mark Pending & Reverse Balance Effect",
                        onClick = {
                            if (statusUpdating) return@AurevaButton
                            statusUpdating = true
                            statusErr = null
                            onTogglePaymentStatus(tx, target) { err ->
                                statusUpdating = false
                                statusErr = err
                            }
                        },
                        loading = statusUpdating,
                        variant = AurevaButtonVariant.OUTLINE,
                        modifier = Modifier.fillMaxWidth(),
                        testTag = "toggle_tx_payment_status_button"
                    )
                    if (!statusErr.isNullOrBlank()) {
                        Spacer(modifier = Modifier.height(AurevaSpacing.xs))
                        NoticeBanner(
                            title = "Status Update Failed",
                            message = statusErr!!,
                            icon = Icons.Rounded.Info,
                            tone = StatusPillTone.DESTRUCTIVE
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun AddTransactionScreen(
    initialKind: TransactionKind,
    accounts: List<AccountDoc>,
    onSave: (
        kind: TransactionKind,
        title: String,
        category: String,
        fromAccount: AccountDoc,
        toAccount: AccountDoc?,
        amountInput: String,
        notes: String?,
        recurring: Boolean,
        onResult: (String?) -> Unit
    ) -> Unit,
    onCreateAccountFirst: () -> Unit,
    onBack: () -> Unit,
    isBusinessMode: Boolean = false,
    defaultTaxPercent: Double? = null,
    contacts: List<WorkspaceContactDoc> = emptyList(),
    prefs: UserUiPreferences = UserUiPreferences(),
    onSaveRich: ((
        kind: TransactionKind,
        title: String,
        category: String,
        fromAccount: AccountDoc,
        toAccount: AccountDoc?,
        amountInput: String,
        notes: String?,
        recurring: Boolean,
        paymentStatus: PaymentStatus,
        paymentMethod: PaymentMethod?,
        partyContactId: String?,
        partyName: String?,
        taxPercent: Double?,
        taxMinor: Long?,
        taxInclusive: Boolean?,
        onResult: (String?) -> Unit
    ) -> Unit)? = null
) {
    val extended = LocalAurevaColors.current
    val feedback = LocalFinoraFeedback.current
    var kind by remember(initialKind) { mutableStateOf(initialKind) }
    var title by remember { mutableStateOf("") }
    var amount by remember { mutableStateOf("") }
    var selectedAccountId by remember { mutableStateOf(accounts.firstOrNull()?.id) }
    var selectedToAccountId by remember { mutableStateOf(accounts.drop(1).firstOrNull()?.id) }
    val selectedAccount = accounts.firstOrNull { it.id == selectedAccountId } ?: accounts.firstOrNull()
    val selectedToAccount = accounts.firstOrNull { it.id == selectedToAccountId && it.id != selectedAccount?.id }
        ?: accounts.firstOrNull { it.id != selectedAccount?.id }
    var category by remember(kind) {
        mutableStateOf(
            when (kind) {
                TransactionKind.INCOME -> FinoraDomainEngine.incomeCategories.first()
                TransactionKind.TRANSFER -> "Internal Transfer"
                else -> FinoraDomainEngine.expenseCategories.first()
            }
        )
    }
    var notes by remember { mutableStateOf("") }
    var recurring by remember { mutableStateOf(false) }

    // Business Finance 2.0 optional metadata
    var paymentStatus by remember { mutableStateOf(PaymentStatus.PAID) }
    var paymentMethod by remember { mutableStateOf<PaymentMethod?>(null) }
    var selectedPartyContactId by remember { mutableStateOf<String?>(null) }
    var partyNameInput by remember { mutableStateOf("") }
    var applyTax by remember(defaultTaxPercent) { mutableStateOf(isBusinessMode && (defaultTaxPercent ?: 0.0) > 0.0) }
    var taxPercentInput by remember(defaultTaxPercent) {
        mutableStateOf(defaultTaxPercent?.let { if (it % 1.0 == 0.0) it.toInt().toString() else it.toString() }.orEmpty())
    }
    var taxInclusive by remember { mutableStateOf(false) }

    var titleError by remember { mutableStateOf<String?>(null) }
    var amountError by remember { mutableStateOf<String?>(null) }
    var accountError by remember { mutableStateOf<String?>(null) }
    var toAccountError by remember { mutableStateOf<String?>(null) }
    var taxPercentError by remember { mutableStateOf<String?>(null) }
    var errorMsg by remember { mutableStateOf<String?>(null) }
    var submitting by remember { mutableStateOf(false) }
    var showDiscardDialog by remember { mutableStateOf(false) }
    val listState = rememberLazyListState()
    val coroutineScope = rememberCoroutineScope()

    val accountCurrency = selectedAccount?.currency ?: prefs.primaryCurrency
    val accountScale = CountryRegionCatalog.currencyScale(accountCurrency)
    val taxBreakdownPreview = remember(amount, applyTax, taxPercentInput, taxInclusive, accountScale, kind, isBusinessMode) {
        if (!isBusinessMode || !applyTax || kind == TransactionKind.TRANSFER || kind == TransactionKind.REFUND) null
        else {
            val enteredMinor = FinoraDomainEngine.parseMajorToMinorUnits(amount, accountScale) ?: return@remember null
            val pct = taxPercentInput.trim().toDoubleOrNull()?.takeIf { it > 0.0 && it <= 100.0 } ?: return@remember null
            FinoraBusinessEngine.calculateTaxBreakdown(enteredMinor, pct, taxInclusive)
        }
    }

    val hasUnsavedChanges = !submitting && (
        title.isNotBlank() || amount.isNotBlank() || notes.isNotBlank() || partyNameInput.isNotBlank()
    )
    RegisterUnsavedChangesGuard(
        ownerKey = "add_transaction_form",
        hasUnsavedChanges = hasUnsavedChanges,
        title = "Discard Transaction?",
        message = "You have unsaved details on this transaction form. Leaving now will discard them."
    )
    val handleBack: () -> Unit = {
        if (hasUnsavedChanges) showDiscardDialog = true else onBack()
    }
    BackHandler(enabled = hasUnsavedChanges) { showDiscardDialog = true }

    if (showDiscardDialog) {
        UnsavedChangesConfirmDialog(
            title = "Discard Transaction?",
            message = "You have unsaved details on this transaction form. Leaving now will discard them.",
            onKeepEditing = { showDiscardDialog = false },
            onDiscard = {
                showDiscardDialog = false
                onBack()
            }
        )
    }

    LazyColumn(
        state = listState,
        modifier = Modifier
            .fillMaxSize()
            .testTag("add_transaction_screen"),
        contentPadding = PaddingValues(AurevaSpacing.md),
        verticalArrangement = Arrangement.spacedBy(AurevaSpacing.md)
    ) {
        item {
            EditorialPageHeader(
                eyebrow = if (isBusinessMode) "BUSINESS LEDGER ENTRY" else "NEW LEDGER ENTRY",
                title = when (kind) {
                    TransactionKind.INCOME -> if (isBusinessMode) "Add Sale / Income" else "Add Income"
                    TransactionKind.EXPENSE -> if (isBusinessMode) "Add Purchase / Expense" else "Add Expense"
                    TransactionKind.TRANSFER -> "Account Transfer"
                    TransactionKind.REFUND -> "Record Refund"
                },
                subtitle = when {
                    kind == TransactionKind.TRANSFER -> "Internal transfers update both account balances without inflating income or expenses."
                    isBusinessMode && paymentStatus == PaymentStatus.PENDING -> "Pending entries appear in Receivables/Payables without modifying Cash/Bank until Paid."
                    else -> "Updates your selected account balance atomically in Cloud Firestore."
                },
                onBack = handleBack
            )
        }

        if (accounts.isEmpty()) {
            item {
                EditorialEmptyState(
                    title = "Create an account first",
                    message = "To keep your balances accurate, every transaction must link to a real cash, bank, wallet, or card account.",
                    primaryActionLabel = "Go to My Accounts",
                    onPrimaryAction = onCreateAccountFirst
                )
            }
        } else {
            item {
                AurevaFilterChips(
                    options = TransactionKind.entries.map { it.label },
                    selectedOption = kind.label,
                    onSelect = { label ->
                        kind = TransactionKind.entries.first { it.label == label }
                        category = when (kind) {
                            TransactionKind.INCOME -> FinoraDomainEngine.incomeCategories.first()
                            TransactionKind.TRANSFER -> "Internal Transfer"
                            else -> FinoraDomainEngine.expenseCategories.first()
                        }
                        errorMsg = null
                    }
                )
            }

            item {
                AurevaTextField(
                    value = title,
                    onValueChange = { title = it; titleError = null; errorMsg = null },
                    label = "Description / Title *",
                    placeholder = when (kind) {
                        TransactionKind.INCOME -> if (isBusinessMode) "e.g., Invoice #104 Wholesale Order" else "e.g., Monthly Salary"
                        TransactionKind.TRANSFER -> "e.g., Bank to Cash Withdrawal"
                        else -> if (isBusinessMode) "e.g., Supplier Stock Restock" else "e.g., Weekly Groceries"
                    },
                    errorText = titleError,
                    testTag = "tx_title_input"
                )
            }

            item {
                AurevaTextField(
                    value = amount,
                    onValueChange = { amount = it; amountError = null; errorMsg = null },
                    label = if (isBusinessMode && applyTax && !taxInclusive) "Subtotal Before Tax ($accountCurrency) *" else "Amount ($accountCurrency) *",
                    placeholder = "0.00",
                    errorText = amountError,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    testTag = "tx_amount_input"
                )
            }

            item {
                Text(
                    text = if (kind == TransactionKind.TRANSFER) "From Account *" else "Account *",
                    style = MaterialTheme.typography.labelLarge,
                    color = extended.textPrimary
                )
                Spacer(modifier = Modifier.height(AurevaSpacing.xs))
                AurevaFilterChips(
                    options = accounts.map { it.name },
                    selectedOption = selectedAccount?.name ?: "",
                    onSelect = { chosen ->
                        val picked = accounts.firstOrNull { it.name == chosen }
                        selectedAccountId = picked?.id
                        accountError = null
                        if (picked != null && selectedToAccountId == picked.id) {
                            selectedToAccountId = accounts.firstOrNull { it.id != picked.id }?.id
                        }
                    }
                )
                if (!accountError.isNullOrBlank()) {
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = accountError!!,
                        style = MaterialTheme.typography.bodySmall,
                        color = extended.destructive,
                        modifier = Modifier.testTag("tx_account_error")
                    )
                }
            }

            if (kind == TransactionKind.TRANSFER) {
                item {
                    if (accounts.size < 2) {
                        NoticeBanner(
                            title = "Second Account Needed",
                            message = "Add at least two accounts to record an internal transfer.",
                            icon = Icons.Rounded.SwapHoriz,
                            tone = StatusPillTone.GOLD
                        )
                    } else {
                        Text("To Account *", style = MaterialTheme.typography.labelLarge, color = extended.textPrimary)
                        Spacer(modifier = Modifier.height(AurevaSpacing.xs))
                        AurevaFilterChips(
                            options = accounts.filter { it.id != selectedAccount?.id }.map { it.name },
                            selectedOption = selectedToAccount?.name ?: "",
                            onSelect = { chosen ->
                                selectedToAccountId = accounts.firstOrNull { it.name == chosen }?.id
                                toAccountError = null
                            }
                        )
                        if (!toAccountError.isNullOrBlank()) {
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = toAccountError!!,
                                style = MaterialTheme.typography.bodySmall,
                                color = extended.destructive,
                                modifier = Modifier.testTag("tx_to_account_error")
                            )
                        }
                    }
                }
            } else {
                item {
                    val cats = if (kind == TransactionKind.INCOME) FinoraDomainEngine.incomeCategories
                    else FinoraDomainEngine.expenseCategories
                    Text("Category", style = MaterialTheme.typography.labelLarge, color = extended.textPrimary)
                    Spacer(modifier = Modifier.height(AurevaSpacing.xs))
                    AurevaFilterChips(
                        options = cats,
                        selectedOption = category,
                        onSelect = { category = it }
                    )
                }

                if (onSaveRich != null && (kind == TransactionKind.INCOME || kind == TransactionKind.EXPENSE)) {
                    item {
                        Column(verticalArrangement = Arrangement.spacedBy(AurevaSpacing.xs)) {
                            Text("Payment Method (Optional)", style = MaterialTheme.typography.labelLarge, color = extended.textPrimary)
                            AurevaFilterChips(
                                options = listOf("Unspecified") + PaymentMethod.entries.map { it.label },
                                selectedOption = paymentMethod?.label ?: "Unspecified",
                                onSelect = { lbl ->
                                    paymentMethod = PaymentMethod.entries.firstOrNull { it.label == lbl }
                                }
                            )
                        }
                    }
                }

                if (isBusinessMode && onSaveRich != null && (kind == TransactionKind.INCOME || kind == TransactionKind.EXPENSE)) {
                    item {
                        Column(verticalArrangement = Arrangement.spacedBy(AurevaSpacing.sm)) {
                            Text("Payment Status", style = MaterialTheme.typography.labelLarge, color = extended.textPrimary)
                            AurevaFilterChips(
                                options = listOf("Paid", "Pending"),
                                selectedOption = paymentStatus.label,
                                onSelect = { lbl ->
                                    paymentStatus = if (lbl == "Pending") PaymentStatus.PENDING else PaymentStatus.PAID
                                }
                            )
                            if (contacts.isNotEmpty()) {
                                Text(
                                    text = if (kind == TransactionKind.INCOME) "Customer (Optional)" else "Supplier / Vendor (Optional)",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = extended.textPrimary
                                )
                                val partyOptions = listOf("None") + contacts.take(8).map { it.fullName }
                                AurevaFilterChips(
                                    options = partyOptions,
                                    selectedOption = contacts.firstOrNull { it.id == selectedPartyContactId }?.fullName ?: "None",
                                    onSelect = { chosen ->
                                        val picked = contacts.firstOrNull { it.fullName == chosen }
                                        selectedPartyContactId = picked?.id
                                        partyNameInput = picked?.fullName.orEmpty()
                                    }
                                )
                            }
                            AurevaTextField(
                                value = partyNameInput,
                                onValueChange = {
                                    partyNameInput = it.take(80)
                                    if (selectedPartyContactId != null && contacts.firstOrNull { c -> c.id == selectedPartyContactId }?.fullName != it) {
                                        selectedPartyContactId = null
                                    }
                                },
                                label = if (kind == TransactionKind.INCOME) "Customer Name (Optional)" else "Supplier Name (Optional)",
                                placeholder = "Enter name or select saved contact above"
                            )

                            EditorialLedgerSection {
                                Column(
                                    modifier = Modifier.padding(AurevaSpacing.md),
                                    verticalArrangement = Arrangement.spacedBy(AurevaSpacing.sm)
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text("Include Tax / GST Bookkeeping", style = MaterialTheme.typography.titleSmall, color = extended.textPrimary)
                                            Text("Exact BigDecimal minor-unit calculation", style = MaterialTheme.typography.bodySmall, color = extended.textSecondary)
                                        }
                                        Switch(checked = applyTax, onCheckedChange = { applyTax = it })
                                    }
                                    if (applyTax) {
                                        AurevaTextField(
                                            value = taxPercentInput,
                                            onValueChange = { taxPercentInput = it; taxPercentError = null; errorMsg = null },
                                            label = "Tax Rate (%)",
                                            placeholder = "e.g., 18",
                                            errorText = taxPercentError,
                                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                            testTag = "tx_tax_percent_input"
                                        )
                                        AurevaFilterChips(
                                            options = listOf("Tax Exclusive", "Tax Inclusive"),
                                            selectedOption = if (taxInclusive) "Tax Inclusive" else "Tax Exclusive",
                                            onSelect = { taxInclusive = it == "Tax Inclusive" }
                                        )
                                        taxBreakdownPreview?.let { tb ->
                                            val baseStr = MoneyAmount(tb.baseMinor, accountCurrency).formatWithConfig(prefs.digitGrouping, prefs.currencyPlacement, accountScale)
                                            val taxStr = MoneyAmount(tb.taxMinor, accountCurrency).formatWithConfig(prefs.digitGrouping, prefs.currencyPlacement, accountScale)
                                            val totalStr = MoneyAmount(tb.totalMinor, accountCurrency).formatWithConfig(prefs.digitGrouping, prefs.currencyPlacement, accountScale)
                                            Text(
                                                text = "Base: $baseStr  •  Tax (${tb.taxPercent}%): $taxStr  •  Total: $totalStr",
                                                style = MaterialTheme.typography.labelMedium,
                                                color = extended.brandEmerald
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            item {
                AurevaTextField(
                    value = notes,
                    onValueChange = { notes = it.take(300) },
                    label = "Notes (Optional)",
                    placeholder = "Reference or receipt note"
                )
            }

            item {
                EditorialLedgerSection {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(AurevaSpacing.md),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Mark as Recurring", style = MaterialTheme.typography.titleSmall, color = extended.textPrimary)
                            Text("Include in your Recurring Payments view", style = MaterialTheme.typography.bodySmall, color = extended.textSecondary)
                        }
                        Switch(checked = recurring, onCheckedChange = { recurring = it })
                    }
                }
            }

            if (!errorMsg.isNullOrBlank()) {
                item {
                    NoticeBanner(
                        title = "Could Not Save ${kind.label}",
                        message = errorMsg!!,
                        icon = Icons.Rounded.Info,
                        tone = StatusPillTone.DESTRUCTIVE,
                        modifier = Modifier.testTag("tx_submit_error_banner")
                    )
                }
            }

            item {
                AurevaButton(
                    text = "Save ${kind.label}",
                    onClick = {
                        if (submitting) return@AurevaButton
                        val validation = FinoraFormValidator.validateTransactionForm(
                            title = title,
                            amountInput = amount,
                            currency = accountCurrency,
                            hasFromAccount = selectedAccount != null,
                            isTransfer = kind == TransactionKind.TRANSFER,
                            hasDistinctToAccount = selectedToAccount != null && selectedToAccount.id != selectedAccount?.id,
                            applyTax = isBusinessMode && applyTax && kind != TransactionKind.TRANSFER,
                            taxPercentInput = taxPercentInput
                        )
                        titleError = validation.titleError
                        amountError = validation.amountError
                        accountError = validation.accountError
                        toAccountError = validation.toAccountError
                        taxPercentError = validation.taxPercentError
                        errorMsg = null

                        if (!validation.isValid) {
                            feedback.trigger(FinoraFeedbackEvent.ERROR)
                            coroutineScope.launch {
                                val targetIdx = when (validation.firstInvalidFieldKey) {
                                    "title" -> 2
                                    "amount" -> 3
                                    "account" -> 4
                                    "toAccount" -> 5
                                    else -> 2
                                }
                                listState.animateScrollToItem(targetIdx)
                            }
                            return@AurevaButton
                        }

                        val acc = selectedAccount ?: return@AurevaButton
                        val parsedPct = if (isBusinessMode && applyTax && kind != TransactionKind.TRANSFER) {
                            taxPercentInput.trim().toDoubleOrNull()
                        } else null
                        val tb = taxBreakdownPreview
                        val effectiveAmountInput = if (tb != null && !tb.taxInclusive) {
                            BigDecimal.valueOf(tb.totalMinor).movePointLeft(accountScale).toPlainString()
                        } else {
                            amount
                        }
                        submitting = true
                        if (onSaveRich != null) {
                            onSaveRich(
                                kind,
                                title,
                                category,
                                acc,
                                if (kind == TransactionKind.TRANSFER) selectedToAccount else null,
                                effectiveAmountInput,
                                notes,
                                recurring,
                                if (isBusinessMode && kind != TransactionKind.TRANSFER) paymentStatus else PaymentStatus.PAID,
                                paymentMethod,
                                selectedPartyContactId,
                                partyNameInput.trim().ifBlank { null },
                                parsedPct,
                                tb?.taxMinor,
                                if (parsedPct != null) taxInclusive else null
                            ) { err ->
                                submitting = false
                                if (err == null) {
                                    feedback.trigger(FinoraFeedbackEvent.TRANSACTION_COMPLETE)
                                    onBack()
                                } else {
                                    feedback.trigger(FinoraFeedbackEvent.ERROR)
                                    errorMsg = err
                                }
                            }
                        } else {
                            onSave(kind, title, category, acc, if (kind == TransactionKind.TRANSFER) selectedToAccount else null, amount, notes, recurring) { err ->
                                submitting = false
                                if (err == null) {
                                    feedback.trigger(FinoraFeedbackEvent.TRANSACTION_COMPLETE)
                                    onBack()
                                } else {
                                    feedback.trigger(FinoraFeedbackEvent.ERROR)
                                    errorMsg = err
                                }
                            }
                        }
                    },
                    loading = submitting,
                    enabled = !submitting && (kind != TransactionKind.TRANSFER || accounts.size >= 2),
                    size = AurevaButtonSize.LARGE,
                    modifier = Modifier.fillMaxWidth(),
                    testTag = "save_transaction_button"
                )
            }
        }
    }
}

@Composable
fun BalanceDetailsScreen(
    accounts: List<AccountDoc>,
    transactions: List<TransactionDoc>,
    primaryCurrency: String,
    hideBalance: Boolean = false,
    onOpenAccount: (String) -> Unit,
    onOpenTransaction: (String) -> Unit,
    onOpenAccountsList: () -> Unit,
    onAddTransaction: () -> Unit,
    onBack: () -> Unit,
    onAddAccount: (() -> Unit)? = null
) {
    val extended = LocalAurevaColors.current
    val isolated = remember(accounts, primaryCurrency) {
        FinoraDomainEngine.computeCurrencyIsolatedBalances(
            accountBalances = accounts.map { it.currency to it.balanceMinor },
            primaryCurrency = primaryCurrency
        )
    }
    val openingPrimaryMinor = remember(accounts, primaryCurrency) {
        accounts.filter { it.currency.equals(primaryCurrency, ignoreCase = true) }
            .sumOf { it.openingBalanceMinor }
    }
    var filterKind by remember { mutableStateOf("All") }
    val filteredTxs = remember(transactions, filterKind) {
        when (filterKind) {
            "Income" -> transactions.filter { it.resolvedKind() == TransactionKind.INCOME }
            "Expense" -> transactions.filter { it.resolvedKind() == TransactionKind.EXPENSE }
            "Transfer" -> transactions.filter { it.resolvedKind() == TransactionKind.TRANSFER }
            "Refund" -> transactions.filter { it.resolvedKind() == TransactionKind.REFUND }
            else -> transactions
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .testTag("balance_details_screen")
    ) {
        EditorialPageHeader(
            title = "Balance Details",
            subtitle = "Live account totals & transaction ledger",
            onBack = onBack
        )
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .testTag("balance_details_list"),
            contentPadding = PaddingValues(AurevaSpacing.md),
            verticalArrangement = Arrangement.spacedBy(AurevaSpacing.md)
        ) {
            item {
                FinoraGradientHeroCard {
                    Text(
                        text = "Calculated Total ($primaryCurrency)",
                        style = MaterialTheme.typography.bodyMedium,
                        color = extended.heroOnGradient.copy(alpha = 0.85f)
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = when {
                            accounts.isEmpty() -> "Not set up"
                            hideBalance -> "••••••"
                            else -> MoneyAmount(isolated.primaryBalanceMinor, primaryCurrency).format()
                        },
                        style = FinancialTextStyles.heroAmount,
                        color = extended.heroOnGradient,
                        modifier = Modifier.testTag("balance_details_primary_total")
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    val openingLabel = if (hideBalance) "••••" else MoneyAmount(openingPrimaryMinor, primaryCurrency).format()
                    val deltaMinor = isolated.primaryBalanceMinor - openingPrimaryMinor
                    val deltaLabel = if (hideBalance) "••••" else FinoraDomainEngine.formatSignedMinor(deltaMinor, primaryCurrency)
                    Text(
                        text = if (accounts.isEmpty()) {
                            "No accounts recorded yet"
                        } else {
                            "${accounts.size} account${if (accounts.size == 1) "" else "s"} • Opening $openingLabel • Net $deltaLabel"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = extended.heroOnGradient.copy(alpha = 0.86f)
                    )
                    if (isolated.otherCurrencyTotalsMinor.isNotEmpty()) {
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = if (hideBalance) {
                                "Other currencies hidden"
                            } else {
                                "Separate currencies: " + isolated.otherCurrencyTotalsMinor.entries.joinToString(" • ") { (c, amt) ->
                                    MoneyAmount(amt, c).format()
                                }
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = extended.heroOnGradient.copy(alpha = 0.84f)
                        )
                    }
                }
            }

            item {
                EditorialSectionHeader(
                    title = "Accounts (${accounts.size})",
                    actionLabel = "Manage",
                    onAction = onOpenAccountsList
                )
                if (accounts.isEmpty()) {
                    EditorialLedgerSection {
                        EditorialEmptyState(
                            title = "No accounts yet",
                            message = "Add your bank, cash, or wallet accounts to see a live balance breakdown.",
                            primaryActionLabel = "Add Account",
                            onPrimaryAction = onAddAccount ?: onOpenAccountsList
                        )
                    }
                } else {
                    EditorialLedgerSection {
                        accounts.forEachIndexed { idx, acc ->
                            EditorialListRow(
                                title = acc.name,
                                subtitle = "${acc.resolvedKind().label} • ${acc.currency}",
                                trailingPrimary = if (hideBalance) "••••" else MoneyAmount(acc.balanceMinor, acc.currency).format(),
                                trailingColor = if (acc.balanceMinor >= 0L) extended.textPrimary else extended.destructive,
                                leadingIcon = Icons.Rounded.AccountBalanceWallet,
                                leadingTint = extended.brandEmerald,
                                showChevron = true,
                                showBottomDivider = idx < accounts.lastIndex,
                                testTag = "balance_details_account_${acc.id}",
                                onClick = { onOpenAccount(acc.id) }
                            )
                        }
                    }
                }
            }

            item {
                EditorialSectionHeader(
                    title = "Balance History (${filteredTxs.size})",
                    actionLabel = if (accounts.isNotEmpty()) "Add Entry" else null,
                    onAction = if (accounts.isNotEmpty()) onAddTransaction else null
                )
                AurevaFilterChips(
                    options = listOf("All", "Income", "Expense", "Transfer", "Refund"),
                    selectedOption = filterKind,
                    onSelect = { filterKind = it }
                )
            }

            if (filteredTxs.isEmpty()) {
                item {
                    EditorialLedgerSection {
                        EditorialEmptyState(
                            title = if (transactions.isEmpty()) "No transactions recorded" else "No $filterKind transactions",
                            message = if (transactions.isEmpty()) {
                                "Recorded income, expenses, and transfers will appear here with real amounts."
                            } else {
                                "Try switching the filter above to inspect other ledger entries."
                            },
                            primaryActionLabel = if (transactions.isEmpty() && accounts.isNotEmpty()) "Record Transaction" else null,
                            onPrimaryAction = if (transactions.isEmpty() && accounts.isNotEmpty()) onAddTransaction else null
                        )
                    }
                }
            } else {
                item {
                    EditorialLedgerSection {
                        filteredTxs.forEachIndexed { idx, tx ->
                            val kind = tx.resolvedKind()
                            val prefix = when (kind) {
                                TransactionKind.INCOME, TransactionKind.REFUND -> "+"
                                TransactionKind.EXPENSE -> "-"
                                TransactionKind.TRANSFER -> "⇄ "
                            }
                            val color = when (kind) {
                                TransactionKind.INCOME, TransactionKind.REFUND -> extended.positive
                                TransactionKind.TRANSFER -> AurevaPalette.AccentBlue
                                TransactionKind.EXPENSE -> extended.textPrimary
                            }
                            val icon = when (kind) {
                                TransactionKind.INCOME, TransactionKind.REFUND -> Icons.Rounded.ArrowDownward
                                TransactionKind.TRANSFER -> Icons.Rounded.SwapHoriz
                                TransactionKind.EXPENSE -> Icons.Rounded.ArrowUpward
                            }
                            EditorialListRow(
                                title = tx.title,
                                subtitle = "${tx.category} • ${formatEpochDate(tx.dateEpochMs)}",
                                trailingPrimary = if (hideBalance) "••••" else "$prefix${MoneyAmount(tx.amountMinor, tx.currency).format()}",
                                trailingSecondary = kind.label,
                                trailingColor = color,
                                leadingIcon = icon,
                                leadingTint = color,
                                showChevron = true,
                                showBottomDivider = idx < filteredTxs.lastIndex,
                                testTag = "balance_details_tx_${tx.id}",
                                onClick = { onOpenTransaction(tx.id) }
                            )
                        }
                    }
                }
            }
        }
    }
}
