package com.example.ui.layout

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import com.example.ui.icons.ReceiptLong
import com.example.ui.icons.AccountBalanceWallet
import com.example.ui.icons.AutoAwesome
import com.example.ui.icons.Book
import com.example.ui.icons.GridView
import com.example.ui.icons.AccountBalance
import com.example.ui.icons.ArrowDownward
import com.example.ui.icons.ArrowUpward
import com.example.ui.icons.BusinessCenter
import com.example.ui.icons.CalendarMonth
import com.example.ui.icons.Groups
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Notifications
import com.example.ui.icons.PictureAsPdf
import com.example.ui.icons.PieChart
import com.example.ui.icons.Repeat
import com.example.ui.icons.Savings
import androidx.compose.material.icons.rounded.Settings
import com.example.ui.icons.SwapHoriz
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.example.ui.icons.Logout
import androidx.compose.ui.graphics.Color
import com.example.core.config.BrandConfig
import com.example.core.domain.FinoraAnalyticsEngine
import com.example.core.domain.FinoraDomainEngine
import com.example.core.domain.FinoraFamilyEngine
import com.example.core.domain.WorkspaceAccessGuard
import java.util.TimeZone
import com.example.core.feedback.FinoraFeedbackEvent
import com.example.core.feedback.LocalFinoraFeedback
import com.example.core.firebase.ContactRelationship
import com.example.core.firebase.KhataDirection
import com.example.core.firebase.TransactionKind
import com.example.core.localization.LocalAppStrings
import com.example.core.model.FinoraRoutes
import com.example.core.model.WorkspaceType
import com.example.core.money.MoneyAmount
import com.example.core.notifications.FinoraDeepLinkBus
import com.example.core.notifications.NotificationCategory
import com.example.ui.components.AurevaButton
import com.example.ui.components.AurevaButtonSize
import com.example.ui.components.AurevaButtonVariant
import com.example.ui.components.BrandMarkVariant
import com.example.ui.components.BusinessWorkspaceProfileDialog
import com.example.ui.components.CreateWorkspaceDialog
import com.example.ui.components.EditorialDestructiveConfirmDialog
import com.example.ui.components.EditorialLedgerSection
import com.example.ui.components.EditorialListRow
import com.example.ui.components.EditorialPageHeader
import com.example.ui.components.EditorialSectionHeader
import com.example.ui.components.FinoraGradientHeroCard
import com.example.ui.components.FinoraSymbol
import com.example.ui.components.FinoraWordmarkLockup
import com.example.ui.components.WorkspaceSwitcherDialog
import com.example.ui.screens.AiAssistantScreen
import com.example.ui.screens.business.BusinessCreateInvoiceScreen
import com.example.ui.screens.business.BusinessDirectoryScreen
import com.example.ui.screens.business.BusinessInventoryScreen
import com.example.ui.screens.business.BusinessInvoiceDetailScreen
import com.example.ui.screens.business.BusinessInvoicesScreen
import com.example.ui.screens.business.BusinessMetaSubscreen
import com.example.ui.screens.business.BusinessOverviewScreen
import com.example.ui.screens.business.BusinessReceivablesPayablesScreen
import com.example.ui.screens.business.BusinessRegisterScreen
import com.example.ui.screens.family.FamilyActivityScreen
import com.example.ui.screens.family.FamilyContributionsAndReportsScreen
import com.example.ui.screens.family.FamilyInvitationsScreen
import com.example.ui.screens.family.FamilyMembersAndRolesScreen
import com.example.ui.screens.family.FamilyOverviewScreen
import com.example.ui.screens.family.FamilySharedExpensesScreen
import com.example.ui.screens.khata.KhataAddCustomerScreen
import com.example.ui.screens.khata.KhataAddEntryScreen
import com.example.ui.screens.khata.KhataFilteredSubscreen
import com.example.ui.screens.khata.KhataOverviewScreen
import com.example.ui.screens.khata.KhataPeopleScreen
import com.example.ui.screens.khata.KhataPersonLedgerScreen
import com.example.core.security.FinoraPinVault
import com.example.ui.screens.export.ExportMyDataScreen
import com.example.ui.screens.export.PdfFinancialReportsScreen
import com.example.ui.screens.security.ActiveDevicesManagementScreen
import com.example.ui.screens.security.AppLockSettingsScreen
import com.example.ui.screens.security.PrivacySecurityCenterScreen
import com.example.ui.screens.security.SyncHealthSummary
import com.example.ui.screens.security.SyncStatusCenterScreen
import com.example.ui.screens.security.isDeviceNetworkOnline
import com.example.ui.screens.notifications.NotificationCenterScreen
import com.example.ui.screens.personal.AccountDetailScreen
import com.example.ui.screens.personal.AccountsListScreen
import com.example.ui.screens.personal.AddAccountScreen
import com.example.ui.screens.personal.AddTransactionScreen
import com.example.ui.screens.personal.BalanceDetailsScreen
import com.example.ui.screens.personal.BillsAndDebtsScreen
import com.example.ui.screens.personal.BudgetsScreen
import com.example.ui.screens.personal.ExpensesModuleScreen
import com.example.ui.screens.personal.FinancialCalendarScreen
import com.example.ui.screens.personal.IncomeModuleScreen
import com.example.ui.screens.personal.NetWorthTrackerScreen
import com.example.ui.screens.personal.PersonalOverviewScreen
import com.example.ui.screens.personal.PersonalReportsScreen
import com.example.ui.screens.personal.RecurringPaymentsScreen
import com.example.ui.screens.personal.SavingsGoalDetailScreen
import com.example.ui.screens.personal.SavingsGoalsScreen
import com.example.ui.screens.personal.SpendingCategoriesScreen
import com.example.ui.screens.personal.TransactionDetailScreen
import com.example.ui.screens.personal.TransactionsListScreen
import com.example.ui.screens.settings.SettingsDetailPage
import com.example.ui.screens.settings.SettingsHubScreen
import com.example.ui.tokens.AurevaBreakpoints
import com.example.ui.tokens.AurevaControlSize
import com.example.ui.tokens.AurevaMotion
import com.example.ui.tokens.AurevaPalette
import com.example.ui.tokens.AurevaRadii
import com.example.ui.tokens.AurevaSpacing
import com.example.ui.tokens.LocalAurevaColors
import com.example.ui.tokens.LocalReducedMotion
import com.example.ui.viewmodel.CloudUiState
import com.example.ui.viewmodel.FinoraSessionViewModel

internal data class PrimaryNavTab(
    val route: String,
    val testTagKey: String,
    val labelKey: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector
)

internal val primaryTabs = listOf(
    PrimaryNavTab(FinoraRoutes.PERSONAL_OVERVIEW, "overview", "nav.overview", Icons.Rounded.AccountBalanceWallet, Icons.Outlined.AccountBalanceWallet),
    PrimaryNavTab(FinoraRoutes.PERSONAL_TRANSACTIONS, "ledger", "nav.ledger", Icons.AutoMirrored.Rounded.ReceiptLong, Icons.AutoMirrored.Outlined.ReceiptLong),
    PrimaryNavTab(FinoraRoutes.KHATA_OVERVIEW, "khata", "nav.khata", Icons.Rounded.Book, Icons.Outlined.Book),
    PrimaryNavTab(FinoraRoutes.AI_ASSISTANT, "ai", "nav.ai", Icons.Rounded.AutoAwesome, Icons.Outlined.AutoAwesome),
    PrimaryNavTab(FinoraRoutes.MORE_DIRECTORY, "more", "nav.more", Icons.Rounded.GridView, Icons.Outlined.GridView)
)

/**
 * Editorial FINORA App Shell:
 * - Clean Top Bar: FINORA mark + Workspace selector pill + Notification Center bell (ZERO Light/Dark toggle on dashboard/top bar!).
 * - Adaptive navigation: Bottom Bar (Compact), Navigation Rail (Medium/Expanded).
 * - Full multi-page NavHost wiring every Personal, Family, Business, Khata, Notification, AI, and Settings route.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ResponsiveAppShell(
    viewModel: FinoraSessionViewModel,
    signedInEmail: String?,
    signedInDisplayName: String?,
    onSignOut: () -> Unit,
    navController: NavHostController = rememberNavController()
) {
    val prefs by viewModel.uiPreferences.collectAsStateWithLifecycle()
    val userProfileState by viewModel.userProfileState.collectAsStateWithLifecycle()
    val workspacesState by viewModel.workspacesState.collectAsStateWithLifecycle()
    val membershipsState by viewModel.membershipsState.collectAsStateWithLifecycle()
    val workspaceMembersState by viewModel.workspaceMembersState.collectAsStateWithLifecycle()
    val workspaceInvitationsState by viewModel.workspaceInvitationsState.collectAsStateWithLifecycle()
    val deviceSessionsState by viewModel.deviceSessionsState.collectAsStateWithLifecycle()
    val activeWorkspaceDoc by viewModel.activeWorkspaceDoc.collectAsStateWithLifecycle()
    val activeRole by viewModel.activeWorkspaceRole.collectAsStateWithLifecycle()
    val contactsState by viewModel.activeContactsState.collectAsStateWithLifecycle()
    val accountsState by viewModel.accountsState.collectAsStateWithLifecycle()
    val transactionsState by viewModel.transactionsState.collectAsStateWithLifecycle()
    val budgetsState by viewModel.budgetsState.collectAsStateWithLifecycle()
    val goalsState by viewModel.savingsGoalsState.collectAsStateWithLifecycle()
    val savingsContributionsState by viewModel.savingsContributionsState.collectAsStateWithLifecycle()
    val debtsState by viewModel.debtsState.collectAsStateWithLifecycle()
    val khataEntriesState by viewModel.khataEntriesState.collectAsStateWithLifecycle()
    val invoicesState by viewModel.invoicesState.collectAsStateWithLifecycle()
    val familySplitsState by viewModel.familySplitsState.collectAsStateWithLifecycle()
    val inventoryState by viewModel.inventoryState.collectAsStateWithLifecycle()
    val recurringPaymentsState by viewModel.recurringPaymentsState.collectAsStateWithLifecycle()
    val financialRemindersState by viewModel.financialRemindersState.collectAsStateWithLifecycle()
    val notificationsState by viewModel.notificationsState.collectAsStateWithLifecycle()
    val cashflow by viewModel.realCashflowSummary.collectAsStateWithLifecycle()
    val unreadNotifs by viewModel.unreadNotificationCount.collectAsStateWithLifecycle()
    val syncMutations by viewModel.syncMutations.collectAsStateWithLifecycle()
    val aiState by viewModel.aiState.collectAsStateWithLifecycle()
    val aiChatMessages by viewModel.aiChatMessages.collectAsStateWithLifecycle()
    val bannerMessage by viewModel.bannerMessage.collectAsStateWithLifecycle()
    val deviceSessionAccessState by viewModel.deviceSessionAccessState.collectAsStateWithLifecycle()
    val pendingDeepLink by FinoraDeepLinkBus.pendingRoute.collectAsStateWithLifecycle()

    val cloudWorkspaces = (workspacesState as? CloudUiState.Success)?.data.orEmpty()
    val memberships = (membershipsState as? CloudUiState.Success)?.data.orEmpty()
    val workspaceMembers = (workspaceMembersState as? CloudUiState.Success)?.data.orEmpty()
    val workspaceInvitations = (workspaceInvitationsState as? CloudUiState.Success)?.data.orEmpty()
    val devices = (deviceSessionsState as? CloudUiState.Success)?.data.orEmpty()
    val userProfile = (userProfileState as? CloudUiState.Success)?.data
    val contacts = (contactsState as? CloudUiState.Success)?.data.orEmpty()
    val accounts = (accountsState as? CloudUiState.Success)?.data.orEmpty()
    val transactions = (transactionsState as? CloudUiState.Success)?.data.orEmpty()
    val budgets = (budgetsState as? CloudUiState.Success)?.data.orEmpty()
    val goals = (goalsState as? CloudUiState.Success)?.data.orEmpty()
    val savingsContributions = (savingsContributionsState as? CloudUiState.Success)?.data.orEmpty()
    val debts = (debtsState as? CloudUiState.Success)?.data.orEmpty()
    val khataEntries = (khataEntriesState as? CloudUiState.Success)?.data.orEmpty()
    val invoices = (invoicesState as? CloudUiState.Success)?.data.orEmpty()
    val familySplits = (familySplitsState as? CloudUiState.Success)?.data.orEmpty()
    val inventory = (inventoryState as? CloudUiState.Success)?.data.orEmpty()
    val recurringPayments = (recurringPaymentsState as? CloudUiState.Success)?.data.orEmpty()
    val financialReminders = (financialRemindersState as? CloudUiState.Success)?.data.orEmpty()
    val notifications = (notificationsState as? CloudUiState.Success)?.data.orEmpty()

    val effectiveWorkspaceType = activeWorkspaceDoc?.resolvedType() ?: prefs.activeWorkspace
    val effectiveCurrency = activeWorkspaceDoc?.currency ?: prefs.primaryCurrency
    val effectiveRole = WorkspaceAccessGuard.resolveEffectiveRole(activeWorkspaceDoc, activeRole, viewModel.currentUserId)
    val canWrite = WorkspaceAccessGuard.canShowCreateActions(
        activeWorkspace = activeWorkspaceDoc,
        explicitMembershipRole = activeRole,
        currentUserId = viewModel.currentUserId,
        isDeviceWriteBlocked = deviceSessionAccessState.isWriteBlocked
    )
    val canEditWorkspaceSettings = !deviceSessionAccessState.isWriteBlocked &&
        WorkspaceAccessGuard.canEditWorkspaceSettings(effectiveRole)
    val resolvedUserName = userProfile?.displayName?.ifBlank { signedInDisplayName }
        ?: signedInDisplayName
        ?: "Me"
    val strings = LocalAppStrings.current

    val extended = LocalAurevaColors.current
    val reducedMotion = LocalReducedMotion.current
    val feedback = LocalFinoraFeedback.current
    val snackbarHostState = remember { SnackbarHostState() }
    val unsavedChangesController = remember { FinoraUnsavedChangesController() }

    LaunchedEffect(bannerMessage) {
        val msg = bannerMessage ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(msg.text)
        viewModel.clearBanner()
    }

    val overviewListState = rememberLazyListState()
    val overviewQuickActionsScrollState = rememberScrollState()
    var overviewScrollResetTick by remember { mutableIntStateOf(0) }
    var pendingOverviewTopJump by remember { mutableStateOf(false) }

    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = navBackStackEntry?.destination?.route ?: FinoraRoutes.PERSONAL_OVERVIEW
    val activePrimaryTab = FinoraRoutes.tabForRoute(currentRoute)
    val topBarMode = FinoraRoutes.topBarModeForRoute(currentRoute)

    // Smart top-bar collapse/expand on vertical list scroll (resets cleanly on route change)
    var topBarCollapsed by remember { mutableStateOf(false) }
    LaunchedEffect(currentRoute) {
        topBarCollapsed = false
    }

    LaunchedEffect(overviewScrollResetTick) {
        if (overviewScrollResetTick > 0) {
            topBarCollapsed = false
            if (overviewQuickActionsScrollState.value > 0) {
                if (reducedMotion) overviewQuickActionsScrollState.scrollTo(0)
                else overviewQuickActionsScrollState.animateScrollTo(0)
            }
            if (overviewListState.firstVisibleItemIndex > 0 || overviewListState.firstVisibleItemScrollOffset > 0) {
                if (reducedMotion) overviewListState.scrollToItem(0)
                else overviewListState.animateScrollToItem(0)
            }
        }
    }

    LaunchedEffect(currentRoute, pendingOverviewTopJump) {
        if (pendingOverviewTopJump && currentRoute == FinoraRoutes.PERSONAL_OVERVIEW) {
            pendingOverviewTopJump = false
            topBarCollapsed = false
            overviewQuickActionsScrollState.scrollTo(0)
            overviewListState.scrollToItem(0)
        }
    }

    LaunchedEffect(pendingDeepLink) {
        val target = pendingDeepLink ?: return@LaunchedEffect
        FinoraDeepLinkBus.consume()
        unsavedChangesController.requestNavigation {
            runCatching {
                if (target == FinoraRoutes.PERSONAL_OVERVIEW) {
                    pendingOverviewTopJump = true
                    FinoraShellNavigation.navigateToOverview(navController)
                } else {
                    navController.navigate(target) {
                        launchSingleTop = true
                    }
                }
            }
        }
    }
    val smartScrollConnection = remember(reducedMotion, topBarMode) {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                if (topBarMode == FinoraRoutes.ShellTopBarMode.SUBSCREEN_HIDDEN) return Offset.Zero
                if (available.y < -18f) {
                    topBarCollapsed = true
                } else if (available.y > 14f) {
                    topBarCollapsed = false
                }
                return Offset.Zero
            }
        }
    }

    var showWorkspaceDialog by remember { mutableStateOf(false) }
    var showCreateWorkspaceDialog by remember { mutableStateOf(false) }
    var createWorkspaceInitialType by remember { mutableStateOf(WorkspaceType.FAMILY) }
    var showEditBusinessProfileDialog by remember { mutableStateOf(false) }
    val isAdFreePeriod = prefs.isWithinFirst24Hours()

    fun navigateTopTab(route: String) {
        if (feedback.hapticsEnabled) feedback.playHapticOnly(FinoraFeedbackEvent.NAVIGATION)
        if (currentRoute == route) {
            topBarCollapsed = false
            if (route == FinoraRoutes.PERSONAL_OVERVIEW) {
                overviewScrollResetTick++
            }
            return
        }
        unsavedChangesController.requestNavigation {
            topBarCollapsed = false
            if (route == FinoraRoutes.PERSONAL_OVERVIEW) {
                pendingOverviewTopJump = true
            }
            FinoraShellNavigation.navigateToPrimaryTab(navController, route)
        }
    }

    fun navigatePage(route: String) {
        if (currentRoute == route) return
        if (route == FinoraRoutes.PERSONAL_OVERVIEW) {
            navigateTopTab(FinoraRoutes.PERSONAL_OVERVIEW)
            return
        }
        unsavedChangesController.requestNavigation {
            navController.navigate(route) {
                launchSingleTop = true
            }
        }
    }

    fun navigateToSettings() {
        if (currentRoute == FinoraRoutes.SETTINGS_HUB) return
        unsavedChangesController.requestNavigation {
            if (currentRoute.startsWith("settings/")) {
                val popped = navController.popBackStack(FinoraRoutes.SETTINGS_HUB, inclusive = false)
                if (!popped) {
                    navController.navigate(FinoraRoutes.SETTINGS_HUB) {
                        launchSingleTop = true
                    }
                }
            } else {
                navController.navigate(FinoraRoutes.SETTINGS_HUB) {
                    launchSingleTop = true
                }
            }
        }
    }

    UnsavedChangesShellDialogHost(unsavedChangesController)

    if (showWorkspaceDialog) {
        WorkspaceSwitcherDialog(
            activeWorkspace = effectiveWorkspaceType,
            onSelectWorkspace = viewModel::selectWorkspaceType,
            onDismiss = { showWorkspaceDialog = false },
            cloudWorkspaces = cloudWorkspaces,
            activeWorkspaceDocId = activeWorkspaceDoc?.id,
            onSelectWorkspaceDoc = viewModel::selectWorkspaceDoc,
            onOpenCreateWorkspace = {
                createWorkspaceInitialType = WorkspaceType.FAMILY
                showCreateWorkspaceDialog = true
            }
        )
    }

    if (showCreateWorkspaceDialog) {
        CreateWorkspaceDialog(
            onDismiss = { showCreateWorkspaceDialog = false },
            onCreate = { name, type, curr, cb -> viewModel.createWorkspace(name, type, curr, onComplete = cb) },
            initialType = createWorkspaceInitialType,
            onCreateRich = { name, type, curr, bizType, country, tz, datePat, addr, taxReg, taxSys, defTax, cb ->
                viewModel.createWorkspace(
                    name = name,
                    type = type,
                    currency = curr,
                    businessType = bizType,
                    countryCode = country,
                    timeZoneId = tz,
                    dateFormatPattern = datePat,
                    businessAddress = addr,
                    taxRegistrationNumber = taxReg,
                    taxSystemLabel = taxSys,
                    defaultTaxPercent = defTax,
                    onComplete = cb
                )
            }
        )
    }

    if (showEditBusinessProfileDialog && activeWorkspaceDoc != null) {
        BusinessWorkspaceProfileDialog(
            workspace = activeWorkspaceDoc!!,
            onDismiss = { showEditBusinessProfileDialog = false },
            onSave = viewModel::updateWorkspaceProfile
        )
    }

    CompositionLocalProvider(LocalUnsavedChangesController provides unsavedChangesController) {
    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(extended.canvasBackground)
            .nestedScroll(smartScrollConnection)
    ) {
        val useRail = maxWidth >= AurevaBreakpoints.compactMax

        val navHostBody: @Composable (PaddingValues) -> Unit = { innerPadding ->
            val duration = AurevaMotion.duration(AurevaMotion.normalMs, reducedMotion)
            val needsTopInsetPadding = topBarMode == FinoraRoutes.ShellTopBarMode.SUBSCREEN_HIDDEN || topBarCollapsed
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .then(if (needsTopInsetPadding) Modifier.statusBarsPadding() else Modifier),
                contentAlignment = Alignment.TopCenter
            ) {
                NavHost(
                    navController = navController,
                    startDestination = FinoraRoutes.PERSONAL_OVERVIEW,
                    enterTransition = {
                        if (reducedMotion) fadeIn(tween(1))
                        else fadeIn(tween(duration, easing = androidx.compose.animation.core.FastOutSlowInEasing)) +
                            slideInHorizontally(tween(duration, easing = androidx.compose.animation.core.FastOutSlowInEasing)) { it / 18 }
                    },
                    exitTransition = {
                        if (reducedMotion) fadeOut(tween(1))
                        else fadeOut(tween((duration * 0.85f).toInt().coerceAtLeast(120), easing = androidx.compose.animation.core.FastOutSlowInEasing)) +
                            slideOutHorizontally(tween(duration, easing = androidx.compose.animation.core.FastOutSlowInEasing)) { -it / 24 }
                    },
                    popEnterTransition = {
                        if (reducedMotion) fadeIn(tween(1))
                        else fadeIn(tween(duration, easing = androidx.compose.animation.core.FastOutSlowInEasing)) +
                            slideInHorizontally(tween(duration, easing = androidx.compose.animation.core.FastOutSlowInEasing)) { -it / 18 }
                    },
                    popExitTransition = {
                        if (reducedMotion) fadeOut(tween(1))
                        else fadeOut(tween((duration * 0.85f).toInt().coerceAtLeast(120), easing = androidx.compose.animation.core.FastOutSlowInEasing)) +
                            slideOutHorizontally(tween(duration, easing = androidx.compose.animation.core.FastOutSlowInEasing)) { it / 18 }
                    },
                    modifier = Modifier
                        .fillMaxSize()
                        .widthIn(max = AurevaBreakpoints.contentMaxWidth)
                ) {
                    composable(FinoraRoutes.PERSONAL_OVERVIEW) {
                        PersonalOverviewScreen(
                            workspace = activeWorkspaceDoc,
                            role = activeRole,
                            canWrite = canWrite,
                            accountsState = accountsState,
                            transactionsState = transactionsState,
                            khataEntriesState = khataEntriesState,
                            cashflow = cashflow,
                            primaryCurrency = effectiveCurrency,
                            onNavigate = ::navigatePage,
                            budgets = budgets,
                            debts = debts,
                            goals = goals,
                            syncMutations = syncMutations,
                            hideBalance = prefs.hideBalanceOnDashboard,
                            onToggleHideBalance = viewModel::setHideBalanceOnDashboard,
                            listState = overviewListState,
                            quickActionsScrollState = overviewQuickActionsScrollState,
                            isAdFreePeriod = isAdFreePeriod,
                            prefs = prefs,
                            recurringPayments = recurringPayments,
                            onNavigateToCategoryExpenses = { category ->
                                navigatePage(FinoraRoutes.expensesCategory(category))
                            },
                            workspacesLoading = workspacesState is CloudUiState.Loading,
                            userDisplayName = resolvedUserName,
                            onOpenAddAccount = { navigatePage(FinoraRoutes.PERSONAL_ADD_ACCOUNT) }
                        )
                    }
                    composable(FinoraRoutes.PERSONAL_BALANCE_DETAILS) {
                        BalanceDetailsScreen(
                            accounts = accounts,
                            transactions = transactions,
                            primaryCurrency = effectiveCurrency,
                            hideBalance = prefs.hideBalanceOnDashboard,
                            onOpenAccount = { id -> navigatePage(FinoraRoutes.accountDetail(id)) },
                            onOpenTransaction = { txId -> navigatePage(FinoraRoutes.transactionDetail(txId)) },
                            onOpenAccountsList = { navigatePage(FinoraRoutes.PERSONAL_ACCOUNTS) },
                            onAddTransaction = { navigatePage(FinoraRoutes.PERSONAL_ADD_EXPENSE) },
                            onBack = { navController.popBackStack() },
                            onAddAccount = { navigatePage(FinoraRoutes.PERSONAL_ADD_ACCOUNT) }
                        )
                    }
                    composable(FinoraRoutes.PERSONAL_ACCOUNTS) {
                        AccountsListScreen(
                            accountsState = accountsState,
                            primaryCurrency = effectiveCurrency,
                            canWrite = canWrite,
                            onAddAccount = viewModel::addAccount,
                            onOpenAccount = { id -> navigatePage(FinoraRoutes.accountDetail(id)) },
                            onBack = { navController.popBackStack() },
                            hideBalance = prefs.hideBalanceOnDashboard,
                            onOpenAddAccount = { navigatePage(FinoraRoutes.PERSONAL_ADD_ACCOUNT) }
                        )
                    }
                    composable(FinoraRoutes.PERSONAL_ADD_ACCOUNT) {
                        AddAccountScreen(
                            primaryCurrency = effectiveCurrency,
                            workspaceName = activeWorkspaceDoc?.name ?: "Personal Finance",
                            onSaveAccount = viewModel::addAccount,
                            onAccountCreated = { navController.popBackStack() },
                            onBack = { navController.popBackStack() }
                        )
                    }
                    composable(
                        route = FinoraRoutes.PERSONAL_ACCOUNT_DETAIL,
                        arguments = listOf(navArgument("accountId") { type = NavType.StringType })
                    ) { entry ->
                        val accId = entry.arguments?.getString("accountId").orEmpty()
                        AccountDetailScreen(
                            account = accounts.firstOrNull { it.id == accId },
                            transactions = transactions,
                            canWrite = canWrite,
                            onUpdateAccount = viewModel::updateAccount,
                            onDeleteAccount = viewModel::deleteAccount,
                            onOpenTransaction = { txId -> navigatePage(FinoraRoutes.transactionDetail(txId)) },
                            onBack = { navController.popBackStack() },
                            hideBalance = prefs.hideBalanceOnDashboard
                        )
                    }
                    composable(FinoraRoutes.PERSONAL_TRANSACTIONS) {
                        TransactionsListScreen(
                            transactionsState = transactionsState,
                            canWrite = canWrite,
                            onAddExpense = { navigatePage(FinoraRoutes.PERSONAL_ADD_EXPENSE) },
                            onAddIncome = { navigatePage(FinoraRoutes.PERSONAL_ADD_INCOME) },
                            onOpenDetail = { txId -> navigatePage(FinoraRoutes.transactionDetail(txId)) },
                            onOpenIncomeModule = { navigatePage(FinoraRoutes.PERSONAL_INCOME) },
                            onOpenExpensesModule = { navigatePage(FinoraRoutes.PERSONAL_EXPENSES) },
                            onOpenTransfers = { navigatePage(FinoraRoutes.PERSONAL_TRANSFERS) },
                            hideBalance = prefs.hideBalanceOnDashboard
                        )
                    }
                    composable(FinoraRoutes.PERSONAL_INCOME) {
                        IncomeModuleScreen(
                            transactionsState = transactionsState,
                            currency = effectiveCurrency,
                            canWrite = canWrite,
                            onAddIncome = { navigatePage(FinoraRoutes.PERSONAL_ADD_INCOME) },
                            onOpenDetail = { txId -> navigatePage(FinoraRoutes.transactionDetail(txId)) },
                            onOpenLedger = { navigateTopTab(FinoraRoutes.PERSONAL_TRANSACTIONS) },
                            onBack = { navController.popBackStack() }
                        )
                    }
                    composable(FinoraRoutes.PERSONAL_EXPENSES) {
                        ExpensesModuleScreen(
                            transactionsState = transactionsState,
                            currency = effectiveCurrency,
                            canWrite = canWrite,
                            onAddExpense = { navigatePage(FinoraRoutes.PERSONAL_ADD_EXPENSE) },
                            onOpenDetail = { txId -> navigatePage(FinoraRoutes.transactionDetail(txId)) },
                            onOpenBudgets = { navigatePage(FinoraRoutes.PERSONAL_BUDGETS) },
                            onOpenLedger = { navigateTopTab(FinoraRoutes.PERSONAL_TRANSACTIONS) },
                            onBack = { navController.popBackStack() }
                        )
                    }
                    composable(
                        route = FinoraRoutes.PERSONAL_EXPENSES_CATEGORY,
                        arguments = listOf(
                            navArgument("category") {
                                type = NavType.StringType
                                nullable = true
                                defaultValue = null
                            }
                        )
                    ) { entry ->
                        val rawCategory = entry.arguments?.getString("category")
                        val decodedCategory = rawCategory?.let {
                            runCatching { java.net.URLDecoder.decode(it, "UTF-8") }.getOrDefault(it)
                        }
                        ExpensesModuleScreen(
                            transactionsState = transactionsState,
                            currency = effectiveCurrency,
                            canWrite = canWrite,
                            onAddExpense = { navigatePage(FinoraRoutes.PERSONAL_ADD_EXPENSE) },
                            onOpenDetail = { txId -> navigatePage(FinoraRoutes.transactionDetail(txId)) },
                            onOpenBudgets = { navigatePage(FinoraRoutes.PERSONAL_BUDGETS) },
                            onOpenLedger = { navigateTopTab(FinoraRoutes.PERSONAL_TRANSACTIONS) },
                            onBack = { navController.popBackStack() },
                            initialCategory = decodedCategory
                        )
                    }
                    composable(
                        route = FinoraRoutes.PERSONAL_TRANSACTION_DETAIL,
                        arguments = listOf(navArgument("txId") { type = NavType.StringType })
                    ) { entry ->
                        val txId = entry.arguments?.getString("txId").orEmpty()
                        TransactionDetailScreen(
                            tx = transactions.firstOrNull { it.id == txId },
                            accounts = accounts,
                            canWrite = canWrite,
                            onUpdate = viewModel::updateTransaction,
                            onDelete = viewModel::deleteTransaction,
                            onBack = { navController.popBackStack() },
                            onTogglePaymentStatus = viewModel::toggleTransactionPaymentStatus,
                            prefs = prefs
                        )
                    }
                    composable(FinoraRoutes.PERSONAL_ADD_INCOME) {
                        AddTransactionScreen(
                            initialKind = TransactionKind.INCOME,
                            accounts = accounts,
                            onSave = viewModel::addTransaction,
                            onCreateAccountFirst = { navigatePage(FinoraRoutes.PERSONAL_ADD_ACCOUNT) },
                            onBack = { navController.popBackStack() },
                            isBusinessMode = effectiveWorkspaceType == WorkspaceType.BUSINESS,
                            defaultTaxPercent = activeWorkspaceDoc?.defaultTaxPercent,
                            contacts = contacts,
                            prefs = prefs,
                            onSaveRich = { kind, title, category, fromAcc, toAcc, amt, notes, rec, status, method, cid, partyName, taxPct, taxMinor, taxIncl, cb ->
                                viewModel.addTransaction(
                                    kind = kind,
                                    title = title,
                                    category = category,
                                    fromAccount = fromAcc,
                                    toAccount = toAcc,
                                    amountInput = amt,
                                    notes = notes,
                                    recurring = rec,
                                    onResult = cb,
                                    paymentStatus = status,
                                    paymentMethod = method,
                                    partyContactId = cid,
                                    partyName = partyName,
                                    taxPercent = taxPct,
                                    taxMinor = taxMinor,
                                    taxInclusive = taxIncl
                                )
                            }
                        )
                    }
                    composable(FinoraRoutes.PERSONAL_ADD_EXPENSE) {
                        AddTransactionScreen(
                            initialKind = TransactionKind.EXPENSE,
                            accounts = accounts,
                            onSave = viewModel::addTransaction,
                            onCreateAccountFirst = { navigatePage(FinoraRoutes.PERSONAL_ADD_ACCOUNT) },
                            onBack = { navController.popBackStack() },
                            isBusinessMode = effectiveWorkspaceType == WorkspaceType.BUSINESS,
                            defaultTaxPercent = activeWorkspaceDoc?.defaultTaxPercent,
                            contacts = contacts,
                            prefs = prefs,
                            onSaveRich = { kind, title, category, fromAcc, toAcc, amt, notes, rec, status, method, cid, partyName, taxPct, taxMinor, taxIncl, cb ->
                                viewModel.addTransaction(
                                    kind = kind,
                                    title = title,
                                    category = category,
                                    fromAccount = fromAcc,
                                    toAccount = toAcc,
                                    amountInput = amt,
                                    notes = notes,
                                    recurring = rec,
                                    onResult = cb,
                                    paymentStatus = status,
                                    paymentMethod = method,
                                    partyContactId = cid,
                                    partyName = partyName,
                                    taxPercent = taxPct,
                                    taxMinor = taxMinor,
                                    taxInclusive = taxIncl
                                )
                            }
                        )
                    }
                    composable(FinoraRoutes.PERSONAL_TRANSFERS) {
                        AddTransactionScreen(
                            initialKind = TransactionKind.TRANSFER,
                            accounts = accounts,
                            onSave = viewModel::addTransaction,
                            onCreateAccountFirst = { navigatePage(FinoraRoutes.PERSONAL_ADD_ACCOUNT) },
                            onBack = { navController.popBackStack() },
                            isBusinessMode = effectiveWorkspaceType == WorkspaceType.BUSINESS,
                            defaultTaxPercent = activeWorkspaceDoc?.defaultTaxPercent,
                            contacts = contacts,
                            prefs = prefs,
                            onSaveRich = { kind, title, category, fromAcc, toAcc, amt, notes, rec, status, method, cid, partyName, taxPct, taxMinor, taxIncl, cb ->
                                viewModel.addTransaction(
                                    kind = kind,
                                    title = title,
                                    category = category,
                                    fromAccount = fromAcc,
                                    toAccount = toAcc,
                                    amountInput = amt,
                                    notes = notes,
                                    recurring = rec,
                                    onResult = cb,
                                    paymentStatus = status,
                                    paymentMethod = method,
                                    partyContactId = cid,
                                    partyName = partyName,
                                    taxPercent = taxPct,
                                    taxMinor = taxMinor,
                                    taxInclusive = taxIncl
                                )
                            }
                        )
                    }
                    composable(FinoraRoutes.PERSONAL_RECURRING) {
                        RecurringPaymentsScreen(
                            transactions = transactions,
                            onAddRecurringExpense = { navigatePage(FinoraRoutes.PERSONAL_ADD_EXPENSE) },
                            onOpenDetail = { txId -> navigatePage(FinoraRoutes.transactionDetail(txId)) },
                            onBack = { navController.popBackStack() },
                            recurringPayments = recurringPayments,
                            currency = effectiveCurrency,
                            canWrite = canWrite,
                            prefs = prefs,
                            onAddRecurringPayment = viewModel::addRecurringPayment,
                            onUpdateRecurringPayment = viewModel::updateRecurringPayment,
                            onToggleActive = viewModel::toggleRecurringPaymentActive,
                            onDeleteRecurringPayment = viewModel::deleteRecurringPayment,
                            onSendReminder = viewModel::triggerRecurringReminder
                        )
                    }
                    composable(FinoraRoutes.PERSONAL_BILLS) {
                        BillsAndDebtsScreen(
                            isDebtTrackerMode = false,
                            records = debts,
                            canWrite = canWrite,
                            onAddRecord = viewModel::addDebtOrBill,
                            onMarkPaid = viewModel::markDebtOrBillPaid,
                            onDelete = viewModel::deleteDebtOrBill,
                            onRecordPayment = viewModel::recordDebtOrBillPayment,
                            onLogReminder = { rec ->
                                viewModel.createReminderNotification(
                                    NotificationCategory.BILL_DUE_REMINDERS,
                                    "Bill Due: ${rec.title}",
                                    "Reminder scheduled for ${rec.title}${rec.dueDateLabel?.let { " ($it)" } ?: ""}."
                                )
                            },
                            onBack = { navController.popBackStack() }
                        )
                    }
                    composable(FinoraRoutes.PERSONAL_CATEGORIES) {
                        SpendingCategoriesScreen(
                            cashflow = cashflow,
                            currency = effectiveCurrency,
                            onBack = { navController.popBackStack() }
                        )
                    }
                    composable(FinoraRoutes.PERSONAL_BUDGETS) {
                        BudgetsScreen(
                            budgets = budgets,
                            cashflow = cashflow,
                            canWrite = canWrite,
                            onAddBudget = { cat, lim, per, cb -> viewModel.addBudget(cat, lim, per, cb) },
                            onUpdateBudget = { b, cat, lim, per, cb -> viewModel.updateBudget(b, cat, lim, per, cb) },
                            onDeleteBudget = viewModel::deleteBudget,
                            onBack = { navController.popBackStack() },
                            transactions = transactions,
                            prefs = prefs,
                            workspaceCurrency = effectiveCurrency,
                            isFamilyMode = effectiveWorkspaceType == WorkspaceType.FAMILY,
                            onAddRichBudget = { name, cat, lim, per, startMs, endMs, notes, cb ->
                                viewModel.addBudget(
                                    category = cat,
                                    limitInput = lim,
                                    period = per,
                                    onResult = cb,
                                    name = name,
                                    startDateEpochMs = startMs,
                                    endDateEpochMs = endMs,
                                    notes = notes
                                )
                            },
                            onUpdateRichBudget = { b, name, cat, lim, per, status, startMs, endMs, notes, cb ->
                                viewModel.updateBudget(
                                    budget = b,
                                    category = cat,
                                    limitInput = lim,
                                    period = per,
                                    onResult = cb,
                                    name = name,
                                    status = status,
                                    startDateEpochMs = startMs,
                                    endDateEpochMs = endMs,
                                    notes = notes
                                )
                            },
                            onUpdateBudgetStatus = viewModel::updateBudgetStatus
                        )
                    }
                    composable(FinoraRoutes.PERSONAL_SAVINGS) {
                        SavingsGoalsScreen(
                            goals = goals,
                            canWrite = canWrite,
                            onAddGoal = viewModel::addSavingsGoal,
                            onContribute = viewModel::contributeToSavingsGoal,
                            onEditGoal = viewModel::updateSavingsGoal,
                            onDeleteGoal = viewModel::deleteSavingsGoal,
                            onBack = { navController.popBackStack() },
                            contributions = savingsContributions,
                            accounts = accounts,
                            prefs = prefs,
                            onOpenGoalDetail = { goalId -> navigatePage(FinoraRoutes.savingsGoalDetail(goalId)) },
                            onAddRichGoal = viewModel::addSavingsGoalRich,
                            onEditRichGoal = viewModel::updateSavingsGoalRich,
                            onAddRichContribution = viewModel::addSavingsContributionRich
                        )
                    }
                    composable(
                        route = FinoraRoutes.PERSONAL_SAVINGS_DETAIL,
                        arguments = listOf(navArgument("goalId") { type = NavType.StringType })
                    ) { entry ->
                        val goalId = entry.arguments?.getString("goalId").orEmpty()
                        SavingsGoalDetailScreen(
                            goal = goals.firstOrNull { it.id == goalId },
                            contributions = savingsContributions,
                            accounts = accounts,
                            prefs = prefs,
                            canWrite = canWrite,
                            onAddContribution = viewModel::addSavingsContributionRich,
                            onEditGoal = { goal, name, targetInput, targetLabel, desc, category, targetMs, status, cb ->
                                viewModel.updateSavingsGoalDetails(
                                    goal = goal,
                                    name = name,
                                    targetInput = targetInput,
                                    targetDateLabel = targetLabel,
                                    description = desc,
                                    category = category,
                                    targetDateEpochMs = targetMs,
                                    status = status,
                                    currency = goal.currency,
                                    onResult = cb
                                )
                            },
                            onUpdateStatus = viewModel::updateSavingsGoalStatus,
                            onDeleteGoal = viewModel::deleteSavingsGoal,
                            onBack = { navController.popBackStack() }
                        )
                    }
                    composable(FinoraRoutes.PERSONAL_CALENDAR) {
                        FinancialCalendarScreen(
                            transactions = transactions,
                            khataEntries = khataEntries,
                            contacts = contacts,
                            recurringPayments = recurringPayments,
                            debtsAndBills = debts,
                            savingsGoals = goals,
                            savingsContributions = savingsContributions,
                            reminders = financialReminders,
                            accounts = accounts,
                            prefs = prefs,
                            canWrite = canWrite,
                            onNavigate = ::navigatePage,
                            onSaveReminder = viewModel::saveFinancialReminder,
                            onDeleteReminder = viewModel::deleteFinancialReminder,
                            onMarkRecurringPaid = viewModel::markRecurringPaymentPaid,
                            onBack = { navController.popBackStack() }
                        )
                    }
                    composable(FinoraRoutes.PERSONAL_DEBTS) {
                        BillsAndDebtsScreen(
                            isDebtTrackerMode = true,
                            records = debts,
                            canWrite = canWrite,
                            onAddRecord = viewModel::addDebtOrBill,
                            onMarkPaid = viewModel::markDebtOrBillPaid,
                            onDelete = viewModel::deleteDebtOrBill,
                            onRecordPayment = viewModel::recordDebtOrBillPayment,
                            onBack = { navController.popBackStack() }
                        )
                    }
                    composable(FinoraRoutes.PERSONAL_REPORTS) {
                        PersonalReportsScreen(
                            cashflow = cashflow,
                            transactions = transactions,
                            currency = effectiveCurrency,
                            onAddExpense = { navigatePage(FinoraRoutes.PERSONAL_ADD_EXPENSE) },
                            onBack = { navController.popBackStack() },
                            hideBalance = prefs.hideBalanceOnDashboard,
                            accounts = accounts,
                            budgets = budgets,
                            goals = goals,
                            prefs = prefs,
                            onOpenTransactionDetail = { txId -> navigatePage(FinoraRoutes.transactionDetail(txId)) },
                            onOpenCategoryExpenses = { category ->
                                navigatePage(FinoraRoutes.expensesCategory(category))
                            },
                            onOpenPdfReports = { navigatePage(FinoraRoutes.SETTINGS_PDF_REPORTS) }
                        )
                    }
                    composable(FinoraRoutes.PERSONAL_NET_WORTH) {
                        NetWorthTrackerScreen(
                            accounts = accounts,
                            goals = goals,
                            debts = debts,
                            khataEntries = khataEntries,
                            currency = effectiveCurrency,
                            onBack = { navController.popBackStack() },
                            hideBalance = prefs.hideBalanceOnDashboard
                        )
                    }

                    // --- DIGITAL UDHAR KHATA (10 pages) ---
                    composable(FinoraRoutes.KHATA_OVERVIEW) {
                        KhataOverviewScreen(
                            workspace = activeWorkspaceDoc,
                            contacts = contacts,
                            entries = khataEntries,
                            canWrite = canWrite,
                            onNavigate = ::navigatePage,
                            hideBalance = prefs.hideKhataBalances,
                            onToggleHideBalance = viewModel::setHideKhataBalances,
                            contactsLoading = contactsState is CloudUiState.Loading,
                            isAdFreePeriod = prefs.isWithinFirst24Hours(),
                            onSaveGuidedEntry = viewModel::saveGuidedKhataPersonAndEntry
                        )
                    }
                    composable(FinoraRoutes.KHATA_PEOPLE) {
                        KhataPeopleScreen(
                            workspace = activeWorkspaceDoc,
                            contacts = contacts,
                            canWrite = canWrite,
                            onAddContact = viewModel::confirmWorkspaceContact,
                            onUpdateContact = viewModel::updateWorkspaceContact,
                            onDeleteContact = viewModel::deleteWorkspaceContact,
                            onOpenLedger = { id -> navigatePage(FinoraRoutes.khataPersonLedger(id)) },
                            onBack = { navController.popBackStack() }
                        )
                    }
                    composable(FinoraRoutes.KHATA_ADD_CUSTOMER) {
                        KhataAddCustomerScreen(
                            workspace = activeWorkspaceDoc,
                            contacts = contacts,
                            onSaveCustomer = viewModel::addCustomerAndReturnId,
                            onOpenExistingLedger = { existingId ->
                                navController.navigate(FinoraRoutes.khataPersonLedger(existingId)) {
                                    popUpTo(FinoraRoutes.KHATA_ADD_CUSTOMER) { inclusive = true }
                                    launchSingleTop = true
                                }
                            },
                            onCustomerSavedNavigateToLedger = { createdId ->
                                // Sprint 3: Save new customer -> directly open preselected entry form (skip empty ledger screen)
                                navController.navigate(FinoraRoutes.khataAddEntryFor(createdId)) {
                                    popUpTo(FinoraRoutes.KHATA_ADD_CUSTOMER) { inclusive = true }
                                    launchSingleTop = true
                                }
                            },
                            onBack = { navController.popBackStack() }
                        )
                    }
                    composable(FinoraRoutes.KHATA_ADD_ENTRY) {
                        KhataAddEntryScreen(
                            contacts = contacts,
                            currency = effectiveCurrency,
                            onSaveEntry = { cid, dir, amt, note, dateMs, cb ->
                                viewModel.addKhataEntry(cid, dir, amt, note, dateMs, cb)
                            },
                            onAddPersonFirst = { navigatePage(FinoraRoutes.KHATA_ADD_CUSTOMER) },
                            onBack = { navController.popBackStack() },
                            onEntrySavedNavigateToLedger = { cid ->
                                navController.navigate(FinoraRoutes.khataPersonLedger(cid)) {
                                    popUpTo(FinoraRoutes.KHATA_ADD_ENTRY) { inclusive = true }
                                    launchSingleTop = true
                                }
                            }
                        )
                    }
                    composable(
                        route = FinoraRoutes.KHATA_ADD_ENTRY_FOR_CONTACT,
                        arguments = listOf(navArgument("contactId") { type = NavType.StringType })
                    ) { entry ->
                        val contactId = entry.arguments?.getString("contactId")
                        KhataAddEntryScreen(
                            contacts = contacts,
                            preselectedContactId = contactId,
                            currency = effectiveCurrency,
                            onSaveEntry = { cid, dir, amt, note, dateMs, cb ->
                                viewModel.addKhataEntry(cid, dir, amt, note, dateMs, cb)
                            },
                            onAddPersonFirst = { navigatePage(FinoraRoutes.KHATA_ADD_CUSTOMER) },
                            onBack = { navController.popBackStack() },
                            onEntrySavedNavigateToLedger = { cid ->
                                navController.navigate(FinoraRoutes.khataPersonLedger(cid)) {
                                    popUpTo(FinoraRoutes.KHATA_ADD_ENTRY_FOR_CONTACT) { inclusive = true }
                                    launchSingleTop = true
                                }
                            }
                        )
                    }
                    composable(FinoraRoutes.KHATA_ADD_GIVEN) {
                        KhataAddEntryScreen(
                            contacts = contacts,
                            initialDirection = KhataDirection.GIVEN,
                            lockDirection = true,
                            currency = effectiveCurrency,
                            onSaveEntry = { cid, dir, amt, note, dateMs, cb ->
                                viewModel.addKhataEntry(cid, dir, amt, note, dateMs, cb)
                            },
                            onAddPersonFirst = { navigatePage(FinoraRoutes.KHATA_ADD_CUSTOMER) },
                            onBack = { navController.popBackStack() }
                        )
                    }
                    composable(FinoraRoutes.KHATA_ADD_RECEIVED) {
                        KhataAddEntryScreen(
                            contacts = contacts,
                            initialDirection = KhataDirection.RECEIVED,
                            lockDirection = true,
                            currency = effectiveCurrency,
                            onSaveEntry = { cid, dir, amt, note, dateMs, cb ->
                                viewModel.addKhataEntry(cid, dir, amt, note, dateMs, cb)
                            },
                            onAddPersonFirst = { navigatePage(FinoraRoutes.KHATA_ADD_CUSTOMER) },
                            onBack = { navController.popBackStack() }
                        )
                    }
                    composable(
                        route = FinoraRoutes.KHATA_PERSON_LEDGER,
                        arguments = listOf(navArgument("contactId") { type = NavType.StringType })
                    ) { entry ->
                        val contactId = entry.arguments?.getString("contactId").orEmpty()
                        KhataPersonLedgerScreen(
                            contact = contacts.firstOrNull { it.id == contactId },
                            entries = khataEntries,
                            currency = effectiveCurrency,
                            canWrite = canWrite,
                            onAddEntry = { navigatePage(FinoraRoutes.khataAddEntryFor(contactId)) },
                            onMarkSettled = viewModel::markKhataEntrySettled,
                            onDeleteEntry = viewModel::deleteKhataEntry,
                            onBack = { navController.popBackStack() },
                            hideBalance = prefs.hideKhataBalances,
                            onToggleHideBalance = viewModel::setHideKhataBalances,
                            onUpdateEntryNote = viewModel::updateKhataEntryNote
                        )
                    }
                    composable(FinoraRoutes.KHATA_GIVEN) {
                        KhataFilteredSubscreen(
                            title = "Money Given",
                            subtitle = "Outgoing Udhar advances & expected returns",
                            contacts = contacts,
                            entries = khataEntries,
                            currency = effectiveCurrency,
                            mode = "GIVEN",
                            onPrimaryAction = if (canWrite) ({ navigatePage(FinoraRoutes.KHATA_ADD_GIVEN) }) else null,
                            primaryActionLabel = if (canWrite) "Give Money" else null,
                            onOpenLedger = { navigatePage(FinoraRoutes.khataPersonLedger(it)) },
                            onBack = { navController.popBackStack() }
                        )
                    }
                    composable(FinoraRoutes.KHATA_RECEIVED) {
                        KhataFilteredSubscreen(
                            title = "Money Received",
                            subtitle = "Incoming Udhar repayments & collections",
                            contacts = contacts,
                            entries = khataEntries,
                            currency = effectiveCurrency,
                            mode = "RECEIVED",
                            onPrimaryAction = if (canWrite) ({ navigatePage(FinoraRoutes.KHATA_ADD_RECEIVED) }) else null,
                            primaryActionLabel = if (canWrite) "Receive" else null,
                            onOpenLedger = { navigatePage(FinoraRoutes.khataPersonLedger(it)) },
                            onBack = { navController.popBackStack() }
                        )
                    }
                    composable(FinoraRoutes.KHATA_HISTORY) {
                        KhataFilteredSubscreen("Payment History", "Date filters, person statements & CSV preview", contacts, khataEntries, effectiveCurrency, "HISTORY", onOpenLedger = { navigatePage(FinoraRoutes.khataPersonLedger(it)) }, onBack = { navController.popBackStack() })
                    }
                    composable(FinoraRoutes.KHATA_SETTLEMENTS) {
                        KhataFilteredSubscreen("Settlements", "Completed & settled Udhar records", contacts, khataEntries, effectiveCurrency, "SETTLEMENTS", onOpenLedger = { navigatePage(FinoraRoutes.khataPersonLedger(it)) }, onBack = { navController.popBackStack() })
                    }
                    composable(FinoraRoutes.KHATA_REMINDERS) {
                        KhataFilteredSubscreen(
                            title = "Khata Reminders",
                            subtitle = "Log polite follow-up reminders to Notification Center",
                            contacts = contacts,
                            entries = khataEntries,
                            currency = effectiveCurrency,
                            mode = "REMINDERS",
                            onLogReminder = { person, dueMinor ->
                                val amountText = if (prefs.hideLockScreenAmounts) "an open balance" else MoneyAmount(dueMinor, effectiveCurrency).format()
                                viewModel.createReminderNotification(
                                    NotificationCategory.UDHAR_PAYMENT_REMINDERS,
                                    "Udhar Follow-Up: ${person.fullName}",
                                    "Polite payment reminder logged for ${person.fullName} ($amountText)."
                                )
                            },
                            onOpenLedger = { navigatePage(FinoraRoutes.khataPersonLedger(it)) },
                            onBack = { navController.popBackStack() }
                        )
                    }
                    composable(FinoraRoutes.KHATA_REPORTS) {
                        KhataFilteredSubscreen(
                            title = "Khata Insights & Reports",
                            subtitle = "Activity counts, history, reminders & person-wise balances",
                            contacts = contacts,
                            entries = khataEntries,
                            currency = effectiveCurrency,
                            mode = "REPORTS",
                            onOpenLedger = { navigatePage(FinoraRoutes.khataPersonLedger(it)) },
                            onBack = { navController.popBackStack() },
                            onNavigateRoute = ::navigatePage
                        )
                    }

                    // --- FAMILY FINANCE 2.0 (12 pages) ---
                    composable(FinoraRoutes.FAMILY_OVERVIEW) {
                        FamilyOverviewScreen(
                            activeWorkspace = activeWorkspaceDoc,
                            memberships = workspaceMembers,
                            splits = familySplits,
                            onOpenCreateFamilyWorkspace = {
                                createWorkspaceInitialType = WorkspaceType.FAMILY
                                showCreateWorkspaceDialog = true
                            },
                            onNavigate = ::navigatePage,
                            onBack = { navController.popBackStack() },
                            transactions = transactions,
                            budgets = budgets,
                            goals = goals,
                            contributions = savingsContributions,
                            debtsAndBills = debts,
                            recurringPayments = recurringPayments,
                            currentUserId = viewModel.currentUserId,
                            currentUserDisplayName = resolvedUserName,
                            effectiveRole = effectiveRole,
                            prefs = prefs
                        )
                    }
                    composable(FinoraRoutes.FAMILY_MEMBERS) {
                        FamilyMembersAndRolesScreen(
                            showRolesMatrix = false,
                            activeWorkspace = activeWorkspaceDoc,
                            memberships = workspaceMembers,
                            currentUserId = viewModel.currentUserId,
                            currentUserDisplayName = resolvedUserName,
                            actorRole = effectiveRole,
                            prefs = prefs,
                            onOpenInvitations = { navigatePage(FinoraRoutes.FAMILY_INVITATIONS) },
                            onChangeRole = viewModel::changeWorkspaceMemberRole,
                            onRemoveMember = viewModel::removeWorkspaceMember,
                            onBack = { navController.popBackStack() }
                        )
                    }
                    composable(FinoraRoutes.FAMILY_ROLES) {
                        FamilyMembersAndRolesScreen(
                            showRolesMatrix = true,
                            activeWorkspace = activeWorkspaceDoc,
                            memberships = workspaceMembers,
                            currentUserId = viewModel.currentUserId,
                            currentUserDisplayName = resolvedUserName,
                            actorRole = effectiveRole,
                            prefs = prefs,
                            onOpenInvitations = { navigatePage(FinoraRoutes.FAMILY_INVITATIONS) },
                            onChangeRole = viewModel::changeWorkspaceMemberRole,
                            onRemoveMember = viewModel::removeWorkspaceMember,
                            onBack = { navController.popBackStack() }
                        )
                    }
                    composable(FinoraRoutes.FAMILY_INVITATIONS) {
                        FamilyInvitationsScreen(
                            activeWorkspace = activeWorkspaceDoc,
                            canManageInvitations = !deviceSessionAccessState.isWriteBlocked &&
                                (effectiveRole == com.example.core.firebase.WorkspaceRole.OWNER ||
                                    effectiveRole == com.example.core.firebase.WorkspaceRole.ADMIN),
                            canInviteAdmin = effectiveRole == com.example.core.firebase.WorkspaceRole.OWNER,
                            invitations = workspaceInvitations,
                            prefs = prefs,
                            onCreateInvitation = viewModel::createWorkspaceInvitation,
                            onAcceptInvitation = viewModel::acceptWorkspaceInvitation,
                            onRevokeInvitation = viewModel::revokeWorkspaceInvitation,
                            onBack = { navController.popBackStack() }
                        )
                    }
                    composable(FinoraRoutes.FAMILY_SHARED_EXPENSES) {
                        FamilySharedExpensesScreen(
                            title = "Shared Expenses",
                            splits = familySplits,
                            defaultPaidBy = resolvedUserName,
                            canWrite = canWrite,
                            onAddSplit = viewModel::addFamilySplit,
                            onToggleSettled = viewModel::markFamilySplitSettled,
                            onDeleteSplit = viewModel::deleteFamilySplit,
                            onBack = { navController.popBackStack() },
                            prefs = prefs
                        )
                    }
                    composable(FinoraRoutes.FAMILY_SPLITTING) {
                        FamilySharedExpensesScreen(
                            title = "Expense Splitting",
                            splits = familySplits,
                            defaultPaidBy = resolvedUserName,
                            canWrite = canWrite,
                            onAddSplit = viewModel::addFamilySplit,
                            onToggleSettled = viewModel::markFamilySplitSettled,
                            onDeleteSplit = viewModel::deleteFamilySplit,
                            onBack = { navController.popBackStack() },
                            prefs = prefs
                        )
                    }
                    composable(FinoraRoutes.FAMILY_CONTRIBUTIONS) {
                        FamilyContributionsAndReportsScreen(
                            title = "Contribution Tracking",
                            splits = familySplits,
                            currency = effectiveCurrency,
                            onBack = { navController.popBackStack() },
                            transactions = transactions,
                            contributions = savingsContributions,
                            memberships = workspaceMembers,
                            currentUserId = viewModel.currentUserId,
                            currentUserDisplayName = resolvedUserName,
                            prefs = prefs
                        )
                    }
                    composable(FinoraRoutes.FAMILY_BUDGETS) {
                        BudgetsScreen(
                            budgets = budgets,
                            cashflow = cashflow,
                            canWrite = canWrite,
                            onAddBudget = { cat, lim, per, cb -> viewModel.addBudget(cat, lim, per, cb) },
                            onUpdateBudget = { b, cat, lim, per, cb -> viewModel.updateBudget(b, cat, lim, per, cb) },
                            onDeleteBudget = viewModel::deleteBudget,
                            onBack = { navController.popBackStack() },
                            transactions = transactions,
                            prefs = prefs,
                            workspaceCurrency = effectiveCurrency,
                            isFamilyMode = true,
                            onAddRichBudget = { name, cat, lim, per, startMs, endMs, notes, cb ->
                                viewModel.addBudget(
                                    category = cat,
                                    limitInput = lim,
                                    period = per,
                                    onResult = cb,
                                    name = name,
                                    startDateEpochMs = startMs,
                                    endDateEpochMs = endMs,
                                    notes = notes
                                )
                            },
                            onUpdateRichBudget = { b, name, cat, lim, per, status, startMs, endMs, notes, cb ->
                                viewModel.updateBudget(
                                    budget = b,
                                    category = cat,
                                    limitInput = lim,
                                    period = per,
                                    onResult = cb,
                                    name = name,
                                    status = status,
                                    startDateEpochMs = startMs,
                                    endDateEpochMs = endMs,
                                    notes = notes
                                )
                            },
                            onUpdateBudgetStatus = viewModel::updateBudgetStatus
                        )
                    }
                    composable(FinoraRoutes.FAMILY_SAVINGS) {
                        SavingsGoalsScreen(
                            goals = goals,
                            canWrite = canWrite,
                            onAddGoal = viewModel::addSavingsGoal,
                            onContribute = viewModel::contributeToSavingsGoal,
                            onEditGoal = viewModel::updateSavingsGoal,
                            onDeleteGoal = viewModel::deleteSavingsGoal,
                            onBack = { navController.popBackStack() },
                            contributions = savingsContributions,
                            accounts = accounts,
                            prefs = prefs,
                            onOpenGoalDetail = { goalId -> navigatePage(FinoraRoutes.savingsGoalDetail(goalId)) },
                            onAddRichGoal = viewModel::addSavingsGoalRich,
                            onEditRichGoal = viewModel::updateSavingsGoalRich,
                            onAddRichContribution = viewModel::addSavingsContributionRich
                        )
                    }
                    composable(FinoraRoutes.FAMILY_BILLS) {
                        BillsAndDebtsScreen(false, debts, canWrite, viewModel::addDebtOrBill, viewModel::markDebtOrBillPaid, viewModel::deleteDebtOrBill, viewModel::recordDebtOrBillPayment) { navController.popBackStack() }
                    }
                    composable(FinoraRoutes.FAMILY_ACTIVITY) {
                        val activityItems = remember(
                            transactions,
                            familySplits,
                            savingsContributions,
                            goals,
                            debts,
                            budgets,
                            workspaceMembers,
                            viewModel.currentUserId,
                            resolvedUserName,
                            effectiveCurrency,
                            prefs.timeZoneId
                        ) {
                            val tz = java.util.TimeZone.getTimeZone(prefs.resolvedTimeZoneId())
                            val budgetUtilItems = FinoraFamilyEngine.computeBudgetUtilizations(
                                budgets = budgets,
                                transactions = transactions,
                                workspaceCurrency = effectiveCurrency,
                                timeZone = tz
                            )
                            FinoraFamilyEngine.buildActivityFeed(
                                workspaceCurrency = effectiveCurrency,
                                transactions = transactions,
                                splits = familySplits,
                                contributions = savingsContributions,
                                goals = goals,
                                debtsAndBills = debts,
                                budgetItems = budgetUtilItems,
                                memberships = workspaceMembers,
                                currentUid = viewModel.currentUserId,
                                currentUserDisplayName = resolvedUserName
                            )
                        }
                        FamilyActivityScreen(
                            workspaceName = activeWorkspaceDoc?.name ?: "Family Workspace",
                            items = activityItems,
                            prefs = prefs,
                            onBack = { navController.popBackStack() }
                        )
                    }
                    composable(FinoraRoutes.FAMILY_REPORTS) {
                        FamilyContributionsAndReportsScreen(
                            title = "Family Reports",
                            splits = familySplits,
                            currency = effectiveCurrency,
                            onBack = { navController.popBackStack() },
                            transactions = transactions,
                            contributions = savingsContributions,
                            memberships = workspaceMembers,
                            currentUserId = viewModel.currentUserId,
                            currentUserDisplayName = resolvedUserName,
                            prefs = prefs
                        )
                    }

                    // --- BUSINESS FINANCE 2.0 (17 pages) ---
                    composable(FinoraRoutes.BUSINESS_OVERVIEW) {
                        BusinessOverviewScreen(
                            activeWorkspace = activeWorkspaceDoc,
                            invoices = invoices,
                            inventory = inventory,
                            cashflow = cashflow,
                            onCreateBusinessWorkspace = {
                                createWorkspaceInitialType = WorkspaceType.BUSINESS
                                showCreateWorkspaceDialog = true
                            },
                            onNavigate = ::navigatePage,
                            onBack = { navController.popBackStack() },
                            transactions = transactions,
                            accounts = accounts,
                            debtsAndBills = debts,
                            khataContacts = contacts,
                            khataEntries = khataEntries,
                            prefs = prefs,
                            canEditSettings = canEditWorkspaceSettings,
                            onEditBusinessProfile = { showEditBusinessProfileDialog = true }
                        )
                    }
                    composable(FinoraRoutes.BUSINESS_CUSTOMERS) {
                        BusinessDirectoryScreen(ContactRelationship.CUSTOMER, contacts, canWrite, viewModel::confirmWorkspaceContact, { navigatePage(FinoraRoutes.khataPersonLedger(it)) }) { navController.popBackStack() }
                    }
                    composable(FinoraRoutes.BUSINESS_SUPPLIERS) {
                        BusinessDirectoryScreen(ContactRelationship.SUPPLIER, contacts, canWrite, viewModel::confirmWorkspaceContact, { navigatePage(FinoraRoutes.khataPersonLedger(it)) }) { navController.popBackStack() }
                    }
                    composable(FinoraRoutes.BUSINESS_SALES) {
                        BusinessRegisterScreen(
                            title = "Sales Register",
                            subtitle = "Real business income entries",
                            transactions = transactions,
                            filterKind = TransactionKind.INCOME,
                            canWrite = canWrite,
                            onAddRecord = { navigatePage(FinoraRoutes.PERSONAL_ADD_INCOME) },
                            onOpenTransaction = { navigatePage(FinoraRoutes.transactionDetail(it)) },
                            onBack = { navController.popBackStack() },
                            prefs = prefs,
                            onTogglePaymentStatus = viewModel::toggleTransactionPaymentStatus
                        )
                    }
                    composable(FinoraRoutes.BUSINESS_PURCHASES) {
                        BusinessRegisterScreen(
                            title = "Purchase Register",
                            subtitle = "Vendor & stock purchase entries",
                            transactions = transactions,
                            filterKind = TransactionKind.EXPENSE,
                            canWrite = canWrite,
                            onAddRecord = { navigatePage(FinoraRoutes.PERSONAL_ADD_EXPENSE) },
                            onOpenTransaction = { navigatePage(FinoraRoutes.transactionDetail(it)) },
                            onBack = { navController.popBackStack() },
                            prefs = prefs,
                            onTogglePaymentStatus = viewModel::toggleTransactionPaymentStatus
                        )
                    }
                    composable(FinoraRoutes.BUSINESS_CASH_BOOK) {
                        BusinessRegisterScreen(
                            title = "Cash Book",
                            subtitle = "Complete business cash inflows & outflows",
                            transactions = transactions,
                            filterKind = null,
                            canWrite = canWrite,
                            onAddRecord = { navigatePage(FinoraRoutes.PERSONAL_ADD_EXPENSE) },
                            onOpenTransaction = { navigatePage(FinoraRoutes.transactionDetail(it)) },
                            onBack = { navController.popBackStack() },
                            prefs = prefs,
                            onTogglePaymentStatus = viewModel::toggleTransactionPaymentStatus
                        )
                    }
                    composable(FinoraRoutes.BUSINESS_EXPENSES) {
                        BusinessRegisterScreen(
                            title = "Business Expenses",
                            subtitle = "Operating & overhead expenses",
                            transactions = transactions,
                            filterKind = TransactionKind.EXPENSE,
                            canWrite = canWrite,
                            onAddRecord = { navigatePage(FinoraRoutes.PERSONAL_ADD_EXPENSE) },
                            onOpenTransaction = { navigatePage(FinoraRoutes.transactionDetail(it)) },
                            onBack = { navController.popBackStack() },
                            prefs = prefs,
                            onTogglePaymentStatus = viewModel::toggleTransactionPaymentStatus
                        )
                    }
                    composable(FinoraRoutes.BUSINESS_PAYMENTS) {
                        BusinessReceivablesPayablesScreen(
                            activeWorkspace = activeWorkspaceDoc,
                            records = debts,
                            transactions = transactions,
                            invoices = invoices,
                            khataContacts = contacts,
                            khataEntries = khataEntries,
                            canWrite = canWrite,
                            prefs = prefs,
                            onAddRecord = viewModel::addDebtOrBill,
                            onRecordPayment = viewModel::recordDebtOrBillPayment,
                            onMarkPaid = viewModel::markDebtOrBillPaid,
                            onDeleteRecord = viewModel::deleteDebtOrBill,
                            onToggleTxPaymentStatus = viewModel::toggleTransactionPaymentStatus,
                            onOpenTransaction = { navigatePage(FinoraRoutes.transactionDetail(it)) },
                            onOpenKhataLedger = { navigatePage(FinoraRoutes.khataPersonLedger(it)) },
                            onOpenInvoices = { navigatePage(FinoraRoutes.BUSINESS_INVOICES) },
                            onBack = { navController.popBackStack() }
                        )
                    }
                    composable(FinoraRoutes.BUSINESS_OUTSTANDING) {
                        BusinessReceivablesPayablesScreen(
                            activeWorkspace = activeWorkspaceDoc,
                            records = debts,
                            transactions = transactions,
                            invoices = invoices,
                            khataContacts = contacts,
                            khataEntries = khataEntries,
                            canWrite = canWrite,
                            prefs = prefs,
                            onAddRecord = viewModel::addDebtOrBill,
                            onRecordPayment = viewModel::recordDebtOrBillPayment,
                            onMarkPaid = viewModel::markDebtOrBillPaid,
                            onDeleteRecord = viewModel::deleteDebtOrBill,
                            onToggleTxPaymentStatus = viewModel::toggleTransactionPaymentStatus,
                            onOpenTransaction = { navigatePage(FinoraRoutes.transactionDetail(it)) },
                            onOpenKhataLedger = { navigatePage(FinoraRoutes.khataPersonLedger(it)) },
                            onOpenInvoices = { navigatePage(FinoraRoutes.BUSINESS_INVOICES) },
                            onBack = { navController.popBackStack() }
                        )
                    }
                    composable(FinoraRoutes.BUSINESS_INVENTORY) {
                        BusinessInventoryScreen(inventory, canWrite, viewModel::addInventoryItem, viewModel::updateInventoryQuantity, viewModel::deleteInventoryItem) { navController.popBackStack() }
                    }
                    composable(FinoraRoutes.BUSINESS_INVOICES) {
                        BusinessInvoicesScreen(false, invoices, canWrite, { navigatePage(FinoraRoutes.BUSINESS_CREATE_INVOICE) }, { navigatePage(FinoraRoutes.invoiceDetail(it)) }) { navController.popBackStack() }
                    }
                    composable(FinoraRoutes.BUSINESS_CREATE_INVOICE) {
                        BusinessCreateInvoiceScreen(effectiveCurrency, viewModel::addInvoice) { navController.popBackStack() }
                    }
                    composable(
                        route = FinoraRoutes.BUSINESS_INVOICE_DETAIL,
                        arguments = listOf(navArgument("invoiceId") { type = NavType.StringType })
                    ) { entry ->
                        val invId = entry.arguments?.getString("invoiceId").orEmpty()
                        BusinessInvoiceDetailScreen(invoices.firstOrNull { it.id == invId }, canWrite, viewModel::updateInvoiceStatus, viewModel::deleteInvoice) { navController.popBackStack() }
                    }
                    composable(FinoraRoutes.BUSINESS_INVOICE_TEMPLATES) {
                        BusinessMetaSubscreen(
                            title = "Invoice Templates",
                            subtitle = "Clean editorial invoice layout",
                            mode = "TEMPLATES",
                            invoices = invoices,
                            cashflow = cashflow,
                            currency = effectiveCurrency,
                            onBack = { navController.popBackStack() },
                            activeWorkspace = activeWorkspaceDoc,
                            transactions = transactions,
                            accounts = accounts,
                            debtsAndBills = debts,
                            khataContacts = contacts,
                            khataEntries = khataEntries,
                            prefs = prefs,
                            canEditSettings = canEditWorkspaceSettings,
                            onUpdateWorkspaceProfile = viewModel::updateWorkspaceProfile,
                            onOpenCreateBusinessWorkspace = {
                                createWorkspaceInitialType = WorkspaceType.BUSINESS
                                showCreateWorkspaceDialog = true
                            }
                        )
                    }
                    composable(FinoraRoutes.BUSINESS_GST_SETTINGS) {
                        BusinessMetaSubscreen(
                            title = "Tax / GST Bookkeeping",
                            subtitle = "Tax register, slabs & honest disclosure",
                            mode = "GST",
                            invoices = invoices,
                            cashflow = cashflow,
                            currency = effectiveCurrency,
                            onBack = { navController.popBackStack() },
                            activeWorkspace = activeWorkspaceDoc,
                            transactions = transactions,
                            accounts = accounts,
                            debtsAndBills = debts,
                            khataContacts = contacts,
                            khataEntries = khataEntries,
                            prefs = prefs,
                            canEditSettings = canEditWorkspaceSettings,
                            onUpdateWorkspaceProfile = viewModel::updateWorkspaceProfile,
                            onOpenCreateBusinessWorkspace = {
                                createWorkspaceInitialType = WorkspaceType.BUSINESS
                                showCreateWorkspaceDialog = true
                            }
                        )
                    }
                    composable(FinoraRoutes.BUSINESS_REPORTS) {
                        BusinessMetaSubscreen(
                            title = "Business Reports",
                            subtitle = "Real-data profit, tax & category analytics",
                            mode = "REPORTS",
                            invoices = invoices,
                            cashflow = cashflow,
                            currency = effectiveCurrency,
                            onBack = { navController.popBackStack() },
                            activeWorkspace = activeWorkspaceDoc,
                            transactions = transactions,
                            accounts = accounts,
                            debtsAndBills = debts,
                            khataContacts = contacts,
                            khataEntries = khataEntries,
                            prefs = prefs,
                            canEditSettings = canEditWorkspaceSettings,
                            onUpdateWorkspaceProfile = viewModel::updateWorkspaceProfile,
                            onOpenCreateBusinessWorkspace = {
                                createWorkspaceInitialType = WorkspaceType.BUSINESS
                                showCreateWorkspaceDialog = true
                            }
                        )
                    }
                    composable(FinoraRoutes.BUSINESS_SETTINGS) {
                        BusinessMetaSubscreen(
                            title = "Business Settings",
                            subtitle = activeWorkspaceDoc?.name ?: "Commercial Workspace",
                            mode = "SETTINGS",
                            invoices = invoices,
                            cashflow = cashflow,
                            currency = effectiveCurrency,
                            onBack = { navController.popBackStack() },
                            activeWorkspace = activeWorkspaceDoc,
                            transactions = transactions,
                            accounts = accounts,
                            debtsAndBills = debts,
                            khataContacts = contacts,
                            khataEntries = khataEntries,
                            prefs = prefs,
                            canEditSettings = canEditWorkspaceSettings,
                            onUpdateWorkspaceProfile = viewModel::updateWorkspaceProfile,
                            onOpenCreateBusinessWorkspace = {
                                createWorkspaceInitialType = WorkspaceType.BUSINESS
                                showCreateWorkspaceDialog = true
                            }
                        )
                    }

                    // --- NOTIFICATIONS, AI & MORE DIRECTORY ---
                    composable(FinoraRoutes.NOTIFICATIONS) {
                        NotificationCenterScreen(
                            preferences = prefs,
                            notifications = notifications,
                            onToggleCategory = viewModel::toggleNotificationCategory,
                            onToggleHideAmounts = viewModel::setHideLockScreenAmounts,
                            onToggleQuietHours = { viewModel.setQuietHours(it) },
                            onMarkRead = viewModel::markNotificationRead,
                            onDeleteNotification = viewModel::deleteNotification,
                            onBack = { navController.popBackStack() },
                            onToggleNotificationVibration = viewModel::setNotificationVibrationEnabled,
                            onToggleNotificationSound = viewModel::setNotificationSoundEnabled,
                            onToggleIncomeReminders = viewModel::setIncomeRemindersEnabled,
                            onToggleExpenseReminders = viewModel::setExpenseRemindersEnabled,
                            onToggleDailyExpenseReminder = viewModel::setDailyExpenseReminderEnabled,
                            onToggleGeneralActivityReminders = viewModel::setGeneralActivityRemindersEnabled,
                            onSelectQuietHoursWindow = { window -> viewModel.setQuietHours(true, window) }
                        )
                    }
                    composable(FinoraRoutes.AI_ASSISTANT) {
                        val resolvedTz = remember(prefs.timeZoneId) {
                            if (prefs.timeZoneId.isBlank()) TimeZone.getDefault() else TimeZone.getTimeZone(prefs.timeZoneId)
                        }
                        val aiInsights = remember(
                            transactions,
                            budgets,
                            goals,
                            effectiveCurrency,
                            prefs.digitGrouping,
                            prefs.currencyPlacement,
                            prefs.decimalPrecision,
                            prefs.firstDayOfWeek,
                            resolvedTz
                        ) {
                            FinoraAnalyticsEngine.analyzeDocs(
                                transactions = transactions,
                                budgets = budgets,
                                goals = goals,
                                period = FinoraDomainEngine.CashflowPeriodFilter.THIS_MONTH,
                                currencyCode = effectiveCurrency,
                                digitGrouping = prefs.digitGrouping,
                                currencyPlacement = prefs.currencyPlacement,
                                decimalPrecision = prefs.decimalPrecision,
                                timeZone = resolvedTz,
                                firstDayOfWeek = prefs.firstDayOfWeek
                            ).insights
                        }
                        AiAssistantScreen(
                            activeWorkspaceName = activeWorkspaceDoc?.name ?: "Personal Finance",
                            activeWorkspace = effectiveWorkspaceType,
                            messages = aiChatMessages,
                            aiState = aiState,
                            isLiveBackendConnected = viewModel.isAiLiveBackendConnected,
                            onAskPrompt = viewModel::askAiAssistant,
                            onClearChat = viewModel::clearAiState,
                            onBack = null,
                            realInsights = aiInsights,
                            hasFinancialData = accounts.isNotEmpty() || transactions.isNotEmpty(),
                            onNavigateToAddAccount = { navigatePage(FinoraRoutes.PERSONAL_ADD_ACCOUNT) },
                            onNavigateToAddExpense = { navigatePage(FinoraRoutes.PERSONAL_ADD_EXPENSE) }
                        )
                    }
                    composable(FinoraRoutes.MORE_DIRECTORY) {
                        MoreDirectoryScreen(
                            activeWorkspaceName = activeWorkspaceDoc?.name ?: "Personal Finance",
                            userDisplayName = userProfile?.displayName?.ifBlank { signedInDisplayName } ?: signedInDisplayName ?: "FINORA Account",
                            signedInEmail = signedInEmail,
                            unreadNotifications = unreadNotifs,
                            onNavigate = ::navigatePage,
                            onSignOut = onSignOut,
                            isAdFreePeriod = isAdFreePeriod
                        )
                    }

                    // --- SETTINGS SECTION ---
                    composable(FinoraRoutes.SETTINGS_HUB) {
                        SettingsHubScreen(prefs, userProfile, signedInEmail, ::navigatePage, onSignOut) { navController.popBackStack() }
                    }
                    composable(FinoraRoutes.SETTINGS_NOTIFICATIONS) {
                        NotificationCenterScreen(
                            preferences = prefs,
                            notifications = notifications,
                            onToggleCategory = viewModel::toggleNotificationCategory,
                            onToggleHideAmounts = viewModel::setHideLockScreenAmounts,
                            onToggleQuietHours = { viewModel.setQuietHours(it) },
                            onMarkRead = viewModel::markNotificationRead,
                            onDeleteNotification = viewModel::deleteNotification,
                            onBack = { navController.popBackStack() },
                            onToggleNotificationVibration = viewModel::setNotificationVibrationEnabled,
                            onToggleNotificationSound = viewModel::setNotificationSoundEnabled,
                            onToggleIncomeReminders = viewModel::setIncomeRemindersEnabled,
                            onToggleExpenseReminders = viewModel::setExpenseRemindersEnabled,
                            onToggleDailyExpenseReminder = viewModel::setDailyExpenseReminderEnabled,
                            onToggleGeneralActivityReminders = viewModel::setGeneralActivityRemindersEnabled,
                            onSelectQuietHoursWindow = { window -> viewModel.setQuietHours(true, window) }
                        )
                    }
                    composable(FinoraRoutes.SETTINGS_APP_LOCK) {
                        val ctx = androidx.compose.ui.platform.LocalContext.current
                        val pinVault = remember(ctx) { FinoraPinVault.forContext(ctx) }
                        AppLockSettingsScreen(
                            uid = viewModel.currentUserId,
                            preferences = prefs,
                            pinVault = pinVault,
                            onSetBiometricEnabled = viewModel::setBiometricLockEnabled,
                            onSetPinConfigured = viewModel::setAppPinEnabled,
                            onSetAutoLockTimeout = viewModel::setAutoLockTimeout,
                            onSetPreventRecentsPreview = viewModel::setPreventRecentsPreview,
                            onBack = { navController.popBackStack() }
                        )
                    }
                    composable(FinoraRoutes.SETTINGS_PRIVACY_CENTER) {
                        val ctx = androidx.compose.ui.platform.LocalContext.current
                        val pinVault = remember(ctx) { FinoraPinVault.forContext(ctx) }
                        val syncSummary = remember(syncMutations, prefs.lastSuccessfulSyncEpochMs, cloudWorkspaces) {
                            SyncHealthSummary.compute(
                                isOnline = isDeviceNetworkOnline(ctx),
                                mutations = syncMutations,
                                lastSuccessfulSyncEpochMs = prefs.lastSuccessfulSyncEpochMs,
                                workspaces = cloudWorkspaces
                            )
                        }
                        PrivacySecurityCenterScreen(
                            preferences = prefs,
                            hasActivePin = prefs.appPinEnabled && pinVault.hasPin(viewModel.currentUserId),
                            signedInEmail = signedInEmail,
                            devices = devices,
                            syncSummary = syncSummary,
                            onToggleHideDashboardBalance = viewModel::setHideBalanceOnDashboard,
                            onToggleHideKhataBalance = viewModel::setHideKhataBalances,
                            onToggleHideLockScreenAmounts = viewModel::setHideLockScreenAmounts,
                            onNavigate = ::navigatePage,
                            onBack = { navController.popBackStack() }
                        )
                    }
                    composable(FinoraRoutes.SETTINGS_DEVICES) {
                        val currentInstallDeviceId by viewModel.currentInstallationDeviceId.collectAsStateWithLifecycle()
                        ActiveDevicesManagementScreen(
                            currentDeviceId = currentInstallDeviceId,
                            devices = devices,
                            deviceSessionAccessState = deviceSessionAccessState,
                            onRevokeDeviceSession = viewModel::revokeDeviceSession,
                            onOpenSyncStatus = { navigatePage(FinoraRoutes.SETTINGS_SYNC_STATUS) },
                            onBack = { navController.popBackStack() }
                        )
                    }
                    composable(FinoraRoutes.SETTINGS_SYNC_STATUS) {
                        val ctx = androidx.compose.ui.platform.LocalContext.current
                        val syncSummary = remember(syncMutations, prefs.lastSuccessfulSyncEpochMs, cloudWorkspaces) {
                            SyncHealthSummary.compute(
                                isOnline = isDeviceNetworkOnline(ctx),
                                mutations = syncMutations,
                                lastSuccessfulSyncEpochMs = prefs.lastSuccessfulSyncEpochMs,
                                workspaces = cloudWorkspaces
                            )
                        }
                        SyncStatusCenterScreen(
                            syncSummary = syncSummary,
                            syncMutations = syncMutations,
                            onRetrySyncNow = viewModel::retryPendingSyncsNow,
                            onPruneSyncedHistory = viewModel::pruneSyncedMutationLog,
                            onBack = { navController.popBackStack() }
                        )
                    }
                    composable(FinoraRoutes.SETTINGS_EXPORT) {
                        ExportMyDataScreen(
                            snapshot = viewModel.buildExportSnapshot(),
                            workspaces = cloudWorkspaces,
                            onSelectWorkspace = viewModel::selectWorkspaceDoc,
                            onOpenPdfBuilder = { navigatePage(FinoraRoutes.SETTINGS_PDF_REPORTS) },
                            onBack = { navController.popBackStack() }
                        )
                    }
                    composable(FinoraRoutes.SETTINGS_PDF_REPORTS) {
                        PdfFinancialReportsScreen(
                            snapshot = viewModel.buildExportSnapshot(),
                            onBack = { navController.popBackStack() },
                            onOpenInteractiveAnalytics = { navigatePage(FinoraRoutes.PERSONAL_REPORTS) }
                        )
                    }
                    listOf(
                        FinoraRoutes.SETTINGS_PROFILE,
                        FinoraRoutes.SETTINGS_SECURITY,
                        FinoraRoutes.SETTINGS_APPEARANCE,
                        FinoraRoutes.SETTINGS_SOUND_HAPTICS,
                        FinoraRoutes.SETTINGS_LANGUAGE,
                        FinoraRoutes.SETTINGS_CURRENCY,
                        FinoraRoutes.SETTINGS_REGIONAL,
                        FinoraRoutes.SETTINGS_PRIVACY,
                        FinoraRoutes.SETTINGS_CONTACTS,
                        FinoraRoutes.SETTINGS_WORKSPACES,
                        FinoraRoutes.SETTINGS_DELETE_ACCOUNT,
                        FinoraRoutes.SETTINGS_HELP,
                        FinoraRoutes.SETTINGS_ABOUT
                    ).forEach { settingsRoute ->
                        composable(settingsRoute) {
                            SettingsDetailPage(
                                route = settingsRoute,
                                preferences = prefs,
                                userProfile = userProfile,
                                signedInEmail = signedInEmail,
                                currentUserId = viewModel.currentUserId,
                                workspaces = cloudWorkspaces,
                                memberships = memberships,
                                devices = devices,
                                syncMutations = syncMutations,
                                activeWorkspace = activeWorkspaceDoc,
                                onUpdateDisplayName = viewModel::updateDisplayName,
                                onSetThemeMode = viewModel::setThemeMode,
                                onSetReducedMotion = viewModel::setReducedMotion,
                                onSetLanguage = viewModel::setLanguage,
                                onSetCurrency = viewModel::setPrimaryCurrency,
                                onSetHideLockAmounts = viewModel::setHideLockScreenAmounts,
                                onOpenCreateWorkspace = { showCreateWorkspaceDialog = true },
                                onSelectWorkspace = viewModel::selectWorkspaceDoc,
                                onRenameActiveWorkspace = viewModel::renameActiveWorkspace,
                                onOpenKhataPeople = { navigatePage(FinoraRoutes.KHATA_PEOPLE) },
                                onSignOut = onSignOut,
                                onBack = { navController.popBackStack() },
                                exportSnapshot = viewModel.buildExportSnapshot(),
                                onRequestAccountDeletion = viewModel::requestAccountDeletion,
                                onSetThemeFamily = viewModel::setThemeFamily,
                                onSetSoundEffectsEnabled = viewModel::setSoundEffectsEnabled,
                                onSetSoundVolume = viewModel::setSoundVolume,
                                onSetHapticFeedbackEnabled = viewModel::setHapticFeedbackEnabled,
                                deviceSessionAccessState = deviceSessionAccessState,
                                onRevokeDeviceSession = viewModel::revokeDeviceSession,
                                onSelectCountryRegion = { cfg -> viewModel.applyCountrySelection(cfg) },
                                onSetRegionalFormatting = viewModel::setRegionalFormatting
                            )
                        }
                    }
                }
            }
        }

        val isSettingsRoute = currentRoute == FinoraRoutes.SETTINGS_HUB || currentRoute.startsWith("settings/")
        val isNotificationsRoute = currentRoute == FinoraRoutes.NOTIFICATIONS
        val showShellTopBar = topBarMode != FinoraRoutes.ShellTopBarMode.SUBSCREEN_HIDDEN && !topBarCollapsed

        val shellTopBar: @Composable () -> Unit = {
            AnimatedVisibility(
                visible = showShellTopBar,
                enter = if (reducedMotion) fadeIn(tween(1)) else expandVertically(tween(220)) + fadeIn(tween(180)),
                exit = if (reducedMotion) fadeOut(tween(1)) else shrinkVertically(tween(200)) + fadeOut(tween(150))
            ) {
                EditorialShellTopBar(
                    workspaceName = activeWorkspaceDoc?.name ?: "Personal Finance",
                    workspaceBadge = effectiveWorkspaceType.badgeCode,
                    unreadNotifications = unreadNotifs,
                    isNotificationsActive = isNotificationsRoute,
                    isSettingsActive = isSettingsRoute,
                    onOpenWorkspaceSwitcher = { showWorkspaceDialog = true },
                    onOpenNotifications = { navigatePage(FinoraRoutes.NOTIFICATIONS) },
                    onOpenSettings = ::navigateToSettings,
                    compactMode = topBarMode == FinoraRoutes.ShellTopBarMode.COMPACT_PRIMARY
                )
            }
        }

        if (useRail) {
            Row(modifier = Modifier.fillMaxSize()) {
                NavigationRail(
                    containerColor = extended.navBarSurface,
                    modifier = Modifier
                        .fillMaxHeight()
                        .statusBarsPadding()
                        .navigationBarsPadding()
                ) {
                    Spacer(modifier = Modifier.height(AurevaSpacing.sm))
                    FinoraSymbol(size = 34.dp, variant = if (extended.isDark) BrandMarkVariant.DARK_SURFACE else BrandMarkVariant.PRIMARY)
                    Spacer(modifier = Modifier.height(AurevaSpacing.md))
                    primaryTabs.forEach { tab ->
                        val selected = !isSettingsRoute && activePrimaryTab == tab.route
                        val tabLabel = strings[tab.labelKey]
                        val iconScale by animateFloatAsState(
                            targetValue = if (selected && !reducedMotion) 1.08f else 1f,
                            animationSpec = spring(stiffness = 520f, dampingRatio = 0.7f),
                            label = "rail_icon_scale_${tab.testTagKey}"
                        )
                        NavigationRailItem(
                            selected = selected,
                            onClick = { navigateTopTab(tab.route) },
                            icon = {
                                Icon(
                                    imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                    contentDescription = tabLabel,
                                    modifier = Modifier.scale(iconScale)
                                )
                            },
                            label = { Text(tabLabel, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis) },
                            colors = NavigationRailItemDefaults.colors(
                                selectedIconColor = extended.brandEmerald,
                                selectedTextColor = extended.brandEmerald,
                                indicatorColor = extended.navIndicator,
                                unselectedIconColor = extended.textSecondary,
                                unselectedTextColor = extended.textSecondary
                            )
                        )
                    }
                }
                VerticalDivider(color = extended.subtleBorder.copy(alpha = 0.7f))
                Scaffold(
                    modifier = Modifier.weight(1f),
                    containerColor = extended.canvasBackground,
                    contentWindowInsets = WindowInsets.navigationBars,
                    snackbarHost = { SnackbarHost(snackbarHostState) },
                    topBar = shellTopBar,
                    content = navHostBody
                )
            }
        } else {
            val imeVisible = WindowInsets.isImeVisible
            Scaffold(
                containerColor = extended.canvasBackground,
                contentWindowInsets = WindowInsets(0, 0, 0, 0),
                snackbarHost = { SnackbarHost(snackbarHostState) },
                topBar = shellTopBar,
                bottomBar = {
                    if (!imeVisible) {
                        Surface(
                            color = extended.navBarSurface,
                            modifier = Modifier.testTag("finora_bottom_nav_bar")
                        ) {
                            Column(modifier = Modifier.fillMaxWidth()) {
                                HorizontalDivider(color = extended.subtleBorder.copy(alpha = 0.65f), thickness = 1.dp)
                                NavigationBar(
                                    containerColor = extended.navBarSurface,
                                    tonalElevation = 0.dp,
                                    windowInsets = WindowInsets.navigationBars,
                                    modifier = Modifier.heightIn(min = 64.dp)
                                ) {
                                    primaryTabs.forEach { tab ->
                                        val selected = !isSettingsRoute && activePrimaryTab == tab.route
                                        val tabLabel = strings[tab.labelKey]
                                        val iconScale by animateFloatAsState(
                                            targetValue = if (selected && !reducedMotion) 1.08f else 1f,
                                            animationSpec = spring(stiffness = 520f, dampingRatio = 0.7f),
                                            label = "bottom_icon_scale_${tab.testTagKey}"
                                        )
                                        NavigationBarItem(
                                            selected = selected,
                                            onClick = { navigateTopTab(tab.route) },
                                            icon = {
                                                Icon(
                                                    imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                                    contentDescription = tabLabel,
                                                    modifier = Modifier
                                                        .size(22.dp)
                                                        .scale(iconScale)
                                                )
                                            },
                                            label = {
                                                Text(
                                                    text = tabLabel,
                                                    style = MaterialTheme.typography.labelSmall,
                                                    maxLines = 1,
                                                    softWrap = false,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            },
                                            alwaysShowLabel = true,
                                            colors = NavigationBarItemDefaults.colors(
                                                selectedIconColor = extended.brandEmerald,
                                                selectedTextColor = extended.brandEmerald,
                                                indicatorColor = extended.navIndicator,
                                                unselectedIconColor = extended.textSecondary,
                                                unselectedTextColor = extended.textSecondary
                                            ),
                                            modifier = Modifier.testTag("bottom_nav_${tab.testTagKey}")
                                        )
                                    }
                                }
                            }
                        }
                    }
                },
                content = navHostBody
            )
        }
    }
    }
}

/**
 * Fixed, high-reliability FINORA Top Bar:
 * - Left: Compact FINORA monogram + flexible workspace pill (truncates gracefully, NEVER squeezes actions).
 * - Right: Fixed 48x48dp Notification button + fixed 48x48dp Settings button (full surface clickable,
 *   no TooltipBox gesture interception, active state highlight, status-bar safe padding).
 */
@Composable
fun EditorialShellTopBar(
    workspaceName: String,
    workspaceBadge: String,
    unreadNotifications: Int,
    isNotificationsActive: Boolean = false,
    isSettingsActive: Boolean = false,
    onOpenWorkspaceSwitcher: () -> Unit,
    onOpenNotifications: () -> Unit,
    onOpenSettings: () -> Unit,
    compactMode: Boolean = false
) {
    val extended = LocalAurevaColors.current
    val feedback = LocalFinoraFeedback.current
    Surface(
        color = extended.cardSurface,
        modifier = Modifier.testTag("finora_top_bar")
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(horizontal = AurevaSpacing.md, vertical = if (compactMode) 4.dp else 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    FinoraSymbol(
                        size = if (compactMode) 26.dp else 30.dp,
                        variant = if (extended.isDark) BrandMarkVariant.DARK_SURFACE else BrandMarkVariant.PRIMARY
                    )

                    Surface(
                        onClick = {
                            if (feedback.hapticsEnabled) feedback.playHapticOnly(FinoraFeedbackEvent.TAP)
                            onOpenWorkspaceSwitcher()
                        },
                        shape = RoundedCornerShape(AurevaRadii.pill),
                        color = extended.elevatedSurface,
                        border = BorderStroke(1.dp, extended.subtleBorder.copy(alpha = 0.8f)),
                        modifier = Modifier
                            .weight(1f, fill = false)
                            .heightIn(min = 44.dp)
                            .testTag("workspace_selector_button")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(
                                text = workspaceName,
                                style = MaterialTheme.typography.labelLarge,
                                color = extended.textPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false)
                            )
                            Text(
                                text = workspaceBadge,
                                style = MaterialTheme.typography.labelSmall,
                                color = extended.brandEmerald,
                                maxLines = 1,
                                softWrap = false
                            )
                            Icon(
                                imageVector = Icons.Rounded.KeyboardArrowDown,
                                contentDescription = "Switch Workspace",
                                tint = extended.textSecondary,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }

                // Fixed 48x48dp Notification button — never shrinks or overlaps
                Surface(
                    onClick = {
                        if (feedback.hapticsEnabled) feedback.playHapticOnly(FinoraFeedbackEvent.TAP)
                        onOpenNotifications()
                    },
                    shape = RoundedCornerShape(14.dp),
                    color = if (isNotificationsActive) extended.brandEmeraldContainer else extended.elevatedSurface,
                    border = BorderStroke(
                        width = 1.dp,
                        color = if (isNotificationsActive) extended.brandEmerald.copy(alpha = 0.5f) else extended.subtleBorder.copy(alpha = 0.7f)
                    ),
                    modifier = Modifier
                        .requiredSize(AurevaControlSize.minTouchTarget)
                        .semantics {
                            contentDescription = "Notifications"
                            role = Role.Button
                        }
                        .testTag("top_notifications_button")
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        BadgedBox(
                            badge = {
                                if (unreadNotifications > 0) {
                                    Badge { Text(unreadNotifications.coerceAtMost(99).toString()) }
                                }
                            }
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Notifications,
                                contentDescription = null,
                                tint = if (isNotificationsActive) extended.brandEmerald else extended.textPrimary,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                    }
                }

                // Fixed 48x48dp Settings button — full surface clickable, zero gesture conflict, never shrinks
                Surface(
                    onClick = {
                        if (feedback.hapticsEnabled) feedback.playHapticOnly(FinoraFeedbackEvent.NAVIGATION)
                        onOpenSettings()
                    },
                    shape = RoundedCornerShape(14.dp),
                    color = if (isSettingsActive) extended.brandEmerald else extended.brandEmeraldContainer,
                    border = BorderStroke(
                        width = 1.dp,
                        color = extended.brandEmerald.copy(alpha = if (isSettingsActive) 1f else 0.45f)
                    ),
                    modifier = Modifier
                        .requiredSize(AurevaControlSize.minTouchTarget)
                        .semantics {
                            contentDescription = "Open Settings"
                            role = Role.Button
                        }
                        .testTag("top_settings_button")
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Rounded.Settings,
                            contentDescription = null,
                            tint = if (isSettingsActive) MaterialTheme.colorScheme.onPrimary else extended.brandEmerald,
                            modifier = Modifier.size(24.dp)
                        )
                    }
                }
            }
            HorizontalDivider(color = extended.subtleBorder.copy(alpha = 0.65f), thickness = 1.dp)
        }
    }
}

@Composable
internal fun MoreDirectoryScreen(
    activeWorkspaceName: String,
    userDisplayName: String,
    signedInEmail: String?,
    unreadNotifications: Int,
    onNavigate: (String) -> Unit,
    onSignOut: () -> Unit,
    isAdFreePeriod: Boolean = false
) {
    val extended = LocalAurevaColors.current
    var showSignOutDialog by remember { mutableStateOf(false) }

    if (showSignOutDialog) {
        EditorialDestructiveConfirmDialog(
            title = "Sign Out of FINORA?",
            message = "Your records stay safely backed up to your account. Local session data on this device will be cleared.",
            confirmLabel = "Sign Out",
            onConfirm = {
                showSignOutDialog = false
                onSignOut()
            },
            onDismiss = { showSignOutDialog = false }
        )
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .testTag("more_directory_screen"),
        contentPadding = PaddingValues(AurevaSpacing.md),
        verticalArrangement = Arrangement.spacedBy(AurevaSpacing.md)
    ) {
        item {
            FinoraGradientHeroCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = userDisplayName,
                            style = MaterialTheme.typography.headlineSmall,
                            color = extended.heroOnGradient,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (!signedInEmail.isNullOrBlank()) {
                            Text(
                                text = signedInEmail,
                                style = MaterialTheme.typography.bodySmall,
                                color = extended.heroOnGradient.copy(alpha = 0.82f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = activeWorkspaceName,
                            style = MaterialTheme.typography.labelMedium,
                            color = extended.heroOnGradient.copy(alpha = 0.92f)
                        )
                    }
                    Surface(
                        onClick = { showSignOutDialog = true },
                        shape = RoundedCornerShape(AurevaRadii.md),
                        color = Color.White.copy(alpha = 0.16f),
                        modifier = Modifier
                            .heightIn(min = AurevaControlSize.minTouchTarget)
                            .testTag("more_quick_sign_out_button")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.Logout,
                                contentDescription = null,
                                tint = extended.heroOnGradient,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = "Sign Out",
                                style = MaterialTheme.typography.labelLarge,
                                color = extended.heroOnGradient,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }
                }
            }
        }

        item(key = "more_featured_shortcuts") {
            val feedback = LocalFinoraFeedback.current
            EditorialSectionHeader(eyebrow = "QUICK ACCESS", title = "Calendar & Reports")
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("more_featured_shortcuts"),
                horizontalArrangement = Arrangement.spacedBy(AurevaSpacing.sm)
            ) {
                Surface(
                    onClick = {
                        feedback.playHapticOnly(FinoraFeedbackEvent.NAVIGATION)
                        onNavigate(FinoraRoutes.PERSONAL_CALENDAR)
                    },
                    shape = RoundedCornerShape(AurevaRadii.lg),
                    color = extended.cardSurface,
                    border = BorderStroke(1.dp, extended.brandEmerald.copy(alpha = 0.35f)),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 96.dp)
                        .testTag("more_nav_calendar")
                ) {
                    Column(
                        modifier = Modifier.padding(AurevaSpacing.md),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(36.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(extended.brandEmeraldContainer),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.CalendarMonth,
                                contentDescription = "Open Financial Calendar",
                                tint = extended.brandEmerald,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                        Text(
                            text = "Calendar",
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                            color = extended.textPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "Bills, income & due dates",
                            style = MaterialTheme.typography.labelSmall,
                            color = extended.textSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                Surface(
                    onClick = {
                        feedback.playHapticOnly(FinoraFeedbackEvent.NAVIGATION)
                        onNavigate(FinoraRoutes.SETTINGS_PDF_REPORTS)
                    },
                    shape = RoundedCornerShape(AurevaRadii.lg),
                    color = extended.cardSurface,
                    border = BorderStroke(1.dp, extended.brandGold.copy(alpha = 0.42f)),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 96.dp)
                        .testTag("more_nav_reports_growth")
                ) {
                    Column(
                        modifier = Modifier.padding(AurevaSpacing.md),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(36.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(extended.destructive.copy(alpha = 0.14f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.PictureAsPdf,
                                contentDescription = "Open Reports & Growth",
                                tint = extended.destructive,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                        Text(
                            text = "Reports & Growth",
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                            color = extended.textPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "PDF statements & analytics",
                            style = MaterialTheme.typography.labelSmall,
                            color = extended.textSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }

        item {
            EditorialSectionHeader(title = "Personal Finance")
            EditorialLedgerSection {
                EditorialListRow("Income", "Earnings and inflow history", leadingIcon = Icons.Rounded.ArrowDownward, leadingTint = extended.positive, showChevron = true, testTag = "more_nav_income", onClick = { onNavigate(FinoraRoutes.PERSONAL_INCOME) })
                EditorialListRow("Expenses", "Spending and categories", leadingIcon = Icons.Rounded.ArrowUpward, leadingTint = extended.destructive, showChevron = true, testTag = "more_nav_expenses", onClick = { onNavigate(FinoraRoutes.PERSONAL_EXPENSES) })
                EditorialListRow("Transfers", "Between your accounts", leadingIcon = Icons.Rounded.SwapHoriz, leadingTint = extended.brandEmerald, showChevron = true, testTag = "more_nav_transfers", onClick = { onNavigate(FinoraRoutes.PERSONAL_TRANSFERS) })
                EditorialListRow("Accounts", "Banks, cash and cards", leadingIcon = Icons.Rounded.AccountBalance, leadingTint = extended.brandEmerald, showChevron = true, onClick = { onNavigate(FinoraRoutes.PERSONAL_ACCOUNTS) })
                EditorialListRow("Budgets", "Monthly category limits", leadingIcon = Icons.Rounded.PieChart, leadingTint = extended.brandGoldInk, showChevron = true, onClick = { onNavigate(FinoraRoutes.PERSONAL_BUDGETS) })
                EditorialListRow("Savings Goals", "Milestones, pace and contributions", leadingIcon = Icons.Rounded.Savings, leadingTint = extended.positive, showChevron = true, testTag = "more_nav_savings", onClick = { onNavigate(FinoraRoutes.PERSONAL_SAVINGS) })
                EditorialListRow("Recurring Payments", "Manual subscription & rent reminders", leadingIcon = Icons.Rounded.Repeat, leadingTint = extended.brandEmerald, showChevron = true, testTag = "more_nav_recurring", onClick = { onNavigate(FinoraRoutes.PERSONAL_RECURRING) })
                EditorialListRow("Bills & Debts", "Due bills, EMIs and loans", leadingIcon = Icons.AutoMirrored.Rounded.ReceiptLong, leadingTint = extended.warning, showChevron = true, onClick = { onNavigate(FinoraRoutes.PERSONAL_DEBTS) })
                EditorialListRow("Net Worth Tracker", "Assets, liabilities and net balance", leadingIcon = Icons.Rounded.AccountBalanceWallet, leadingTint = extended.brandEmerald, showChevron = true, showBottomDivider = false, onClick = { onNavigate(FinoraRoutes.PERSONAL_NET_WORTH) })
            }
        }

        item {
            EditorialSectionHeader(title = "Workspaces")
            EditorialLedgerSection {
                EditorialListRow("Family Finance", "Shared budgets and splits", leadingIcon = Icons.Rounded.Groups, leadingTint = extended.brandEmerald, showChevron = true, testTag = "more_nav_family", onClick = { onNavigate(FinoraRoutes.FAMILY_OVERVIEW) })
                EditorialListRow("Business Finance", "Invoices, GST and stock", leadingIcon = Icons.Rounded.BusinessCenter, leadingTint = extended.brandGoldInk, showChevron = true, testTag = "more_nav_business", onClick = { onNavigate(FinoraRoutes.BUSINESS_OVERVIEW) })
                EditorialListRow("Digital Khata", "People, balances and settlements", leadingIcon = Icons.Rounded.Book, leadingTint = extended.positive, showChevron = true, showBottomDivider = false, onClick = { onNavigate(FinoraRoutes.KHATA_OVERVIEW) })
            }
        }

        item {
            EditorialSectionHeader(title = "Tools")
            EditorialLedgerSection {
                EditorialListRow(
                    title = "Notifications",
                    subtitle = if (unreadNotifications > 0) "$unreadNotifications unread" else "Reminders and quiet hours",
                    leadingIcon = Icons.Rounded.Notifications,
                    leadingTint = extended.warning,
                    showChevron = true,
                    testTag = "more_nav_notifications",
                    onClick = { onNavigate(FinoraRoutes.NOTIFICATIONS) }
                )
                EditorialListRow(
                    title = "Finance Assistant",
                    subtitle = "Workspace guidance",
                    leadingIcon = Icons.Rounded.AutoAwesome,
                    leadingTint = extended.brandEmerald,
                    showChevron = true,
                    showBottomDivider = false,
                    testTag = "more_nav_ai",
                    onClick = { onNavigate(FinoraRoutes.AI_ASSISTANT) }
                )
            }
        }
    }
}
