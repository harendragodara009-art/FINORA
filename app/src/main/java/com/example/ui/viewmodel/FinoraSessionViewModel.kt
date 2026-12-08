package com.example.ui.viewmodel

import android.app.Application
import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.BuildConfig
import com.example.core.backend.AcceptWorkspaceInvitationRequest
import com.example.core.backend.BackendCallResult
import com.example.core.backend.CreateWorkspaceInvitationRequest
import com.example.core.backend.CreateWorkspaceInvitationResponse
import com.example.core.backend.DeleteAccountRequest
import com.example.core.backend.DevicePlatformWire
import com.example.core.backend.DeviceSessionAccessState
import com.example.core.backend.DeviceSessionManager
import com.example.core.backend.FinoraBackendClient
import com.example.core.backend.FirebaseFunctionsCallableTransport
import com.example.core.backend.RegisterFcmTokenRequest
import com.example.core.backend.RevokeFcmTokenRequest
import com.example.core.backend.RevokeWorkspaceInvitationRequest
import com.example.core.config.BrandConfig
import com.example.core.config.FinoraFeatureFlags
import com.example.core.domain.FinoraBusinessEngine
import com.example.core.domain.FinoraCalendarEngine
import com.example.core.domain.FinoraDomainEngine
import com.example.core.domain.FinoraFamilyEngine
import com.example.core.domain.FinoraSavingsEngine
import com.example.core.domain.InFlightMutationGuard
import com.example.core.domain.WorkspaceAccessGuard
import com.example.core.export.WorkspaceExportSnapshot
import com.example.core.notifications.FinoraDeepLinkBus
import com.example.core.notifications.FinoraFirebaseMessagingService
import com.example.core.notifications.FinoraReminderScheduler
import com.example.core.storage.FinoraSignedStorageClient
import com.example.core.firebase.AccountDoc
import com.example.core.firebase.AccountKind
import com.example.core.firebase.BudgetDoc
import com.example.core.firebase.BudgetStatus
import com.example.core.firebase.ContactImportSource
import com.example.core.firebase.ContactRelationship
import com.example.core.firebase.DebtOrBillDoc
import com.example.core.firebase.DeviceSessionDoc
import com.example.core.firebase.FamilySplitDoc
import com.example.core.firebase.FinancialProfileOnboardingDoc
import com.example.core.firebase.FinancialReminderDoc
import com.example.core.firebase.FinoraFirestoreRepository
import com.example.core.firebase.FinoraLedgerRepository
import com.example.core.firebase.InventoryItemDoc
import com.example.core.firebase.InvoiceDoc
import com.example.core.firebase.KhataDirection
import com.example.core.firebase.KhataEntryDoc
import com.example.core.firebase.MembershipStatus
import com.example.core.firebase.NotificationDoc
import com.example.core.firebase.PaymentMethod
import com.example.core.firebase.PaymentStatus
import com.example.core.firebase.RecurringFrequency
import com.example.core.firebase.RecurringPaymentDoc
import com.example.core.firebase.SavingsContributionDoc
import com.example.core.firebase.SavingsContributionMode
import com.example.core.firebase.SavingsGoalDoc
import com.example.core.firebase.SavingsGoalStatus
import com.example.core.firebase.TransactionDoc
import com.example.core.firebase.TransactionKind
import com.example.core.firebase.UserProfileDoc
import com.example.core.firebase.WorkspaceContactDoc
import com.example.core.firebase.WorkspaceDoc
import com.example.core.firebase.WorkspaceInvitationDoc
import com.example.core.firebase.WorkspaceMembershipDoc
import com.example.core.firebase.WorkspaceRole
import com.example.core.firebase.friendlyFirestoreErrorMessage
import com.example.core.localization.AppLanguage
import com.example.core.localization.CountryRegionCatalog
import com.example.core.localization.CountryRegionConfig
import com.example.core.localization.CurrencySymbolPlacement
import com.example.core.localization.DigitGroupingStyle
import com.example.core.model.WorkspaceType
import com.example.core.notifications.NotificationCategory
import com.example.core.preferences.FinoraThemeFamily
import com.example.core.preferences.PreferencesStore
import com.example.core.preferences.ThemeMode
import com.example.core.preferences.UserUiPreferences
import com.example.ui.screens.personal.ReminderDraft
import com.example.ui.screens.personal.RichGoalInput
import kotlinx.coroutines.Dispatchers
import org.json.JSONArray
import org.json.JSONObject
import java.util.TimeZone
import java.util.UUID
import com.example.core.services.AiChatMessage
import com.example.core.services.AiErrorCategory
import com.example.core.services.AiRepository
import com.example.core.services.AiResponseState
import com.example.core.services.FinoraAiContextBuilder
import com.example.core.services.FinoraAiFinancialSnapshot
import com.example.core.services.FirebaseAiLogicRepository
import com.example.core.sync.OfflineSyncEngine
import com.example.core.sync.SyncMutationRecord
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

sealed interface CloudUiState<out T> {
    data object Loading : CloudUiState<Nothing>
    data class Success<T>(val data: T) : CloudUiState<T>
    data class Error(val message: String) : CloudUiState<Nothing>
}

data class SessionBannerMessage(
    val text: String,
    val isError: Boolean = false
)

/**
 * Authenticated FINORA Session ViewModel scoped to a single signed-in FirebaseUser UID.
 * Strictly real user data only — zero fake demo numbers or fabricated balances.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class FinoraSessionViewModel(
    val currentUserId: String,
    private val repository: FinoraFirestoreRepository,
    private val ledgerRepository: FinoraLedgerRepository,
    private val preferencesStore: PreferencesStore,
    private val syncEngine: OfflineSyncEngine = OfflineSyncEngine(),
    private val aiRepository: AiRepository = FirebaseAiLogicRepository(),
    private val backendClient: FinoraBackendClient = FinoraBackendClient(FirebaseFunctionsCallableTransport()),
    private val deviceSessionManager: DeviceSessionManager = DeviceSessionManager(
        backendClient = backendClient,
        deviceIdProvider = { preferencesStore.getOrCreateInstallationDeviceId() }
    ),
    val signedStorageClient: FinoraSignedStorageClient = FinoraSignedStorageClient(backendClient),
    private val appContext: Context? = null
) : ViewModel() {

    val isAiLiveBackendConnected: Boolean get() = aiRepository.isLiveBackendConnected

    val deviceSessionAccessState: StateFlow<DeviceSessionAccessState> = deviceSessionManager.state

    private val _currentInstallationDeviceId = MutableStateFlow<String?>(null)
    val currentInstallationDeviceId: StateFlow<String?> = _currentInstallationDeviceId.asStateFlow()

    val uiPreferences: StateFlow<UserUiPreferences> = preferencesStore.preferencesFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000L), UserUiPreferences())

    val userProfileState: StateFlow<CloudUiState<UserProfileDoc?>> =
        repository.observeUserProfile(currentUserId).toCloudState("Failed to load user profile.")

    val notificationSettingsState = repository.observeNotificationSettings(currentUserId)
        .toCloudState("Failed to load notification settings.")

    val financialProfileState: StateFlow<CloudUiState<FinancialProfileOnboardingDoc?>> =
        repository.observeFinancialProfile(currentUserId).toCloudState("Failed to load financial profile.")

    val notificationsState: StateFlow<CloudUiState<List<NotificationDoc>>> =
        repository.observeNotifications(currentUserId).toCloudState("Failed to load notifications.")

    val workspacesState: StateFlow<CloudUiState<List<WorkspaceDoc>>> =
        repository.observeWorkspaces(currentUserId).toCloudState("Failed to load workspaces.")

    val membershipsState: StateFlow<CloudUiState<List<WorkspaceMembershipDoc>>> =
        repository.observeMemberships(currentUserId).toCloudState("Failed to load workspace memberships.")

    val deviceSessionsState: StateFlow<CloudUiState<List<DeviceSessionDoc>>> =
        repository.observeDeviceSessions(currentUserId).toCloudState("Failed to load registered devices.")

    private val _selectedWorkspaceId = MutableStateFlow<String?>(null)

    val activeWorkspaceDoc: StateFlow<WorkspaceDoc?> = combine(
        workspacesState,
        _selectedWorkspaceId,
        uiPreferences
    ) { wsState, explicitId, prefs ->
        val workspaces = (wsState as? CloudUiState.Success)?.data.orEmpty()
        if (workspaces.isEmpty()) null
        else workspaces.firstOrNull { it.id == explicitId }
            ?: workspaces.firstOrNull { it.resolvedType() == prefs.activeWorkspace }
            ?: workspaces.first()
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000L), null)

    val activeWorkspaceRole: StateFlow<WorkspaceRole?> = combine(
        activeWorkspaceDoc,
        membershipsState
    ) { activeWs, memState ->
        val wsId = activeWs?.id ?: return@combine null
        val memberships = (memState as? CloudUiState.Success)?.data.orEmpty()
        memberships.firstOrNull { it.workspaceId == wsId && it.userId == currentUserId }?.resolvedRole()
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000L), null)

    private fun <T> observeActiveWorkspaceList(
        fallbackError: String,
        streamFactory: (workspaceId: String) -> Flow<List<T>>
    ): StateFlow<CloudUiState<List<T>>> = combine(
        workspacesState,
        activeWorkspaceDoc
    ) { wsState, workspace -> wsState to workspace }.flatMapLatest { (wsState, workspace) ->
        when {
            wsState is CloudUiState.Loading -> flowOf<CloudUiState<List<T>>>(CloudUiState.Loading)
            wsState is CloudUiState.Error && workspace == null ->
                flowOf<CloudUiState<List<T>>>(CloudUiState.Error(wsState.message))
            workspace == null || workspace.id.isBlank() ->
                flowOf<CloudUiState<List<T>>>(CloudUiState.Success(emptyList()))
            else -> {
                flow {
                    emit(CloudUiState.Loading)
                    emitAll(
                        streamFactory(workspace.id)
                            .map<List<T>, CloudUiState<List<T>>> { CloudUiState.Success(it) }
                            .catch { error ->
                                val firestoreError = generateSequence(error) { it.cause }
                                    .filterIsInstance<FirebaseFirestoreException>()
                                    .firstOrNull()
                                if (firestoreError == null && error is CancellationException) throw error
                                emit(CloudUiState.Error(friendlyFirestoreErrorMessage(firestoreError ?: error, fallbackError)))
                            }
                    )
                }
            }
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000L), CloudUiState.Loading)

    private val rawWorkspaceMembersState: StateFlow<CloudUiState<List<WorkspaceMembershipDoc>>> =
        observeActiveWorkspaceList("Failed to load workspace members.") { wsId ->
            repository.observeWorkspaceMembers(wsId, currentUserId)
        }

    val workspaceMembersState: StateFlow<CloudUiState<List<WorkspaceMembershipDoc>>> = combine(
        activeWorkspaceDoc,
        rawWorkspaceMembersState,
        membershipsState,
        userProfileState
    ) { activeWs, rawMemState, ownMemsState, profileState ->
        val wsId = activeWs?.id.orEmpty()
        if (wsId.isBlank()) return@combine CloudUiState.Success(emptyList())
        if (rawMemState is CloudUiState.Loading) return@combine CloudUiState.Loading
        val remoteList = (rawMemState as? CloudUiState.Success)?.data.orEmpty()
            .filter { it.workspaceId == wsId }
        val ownMembership = (ownMemsState as? CloudUiState.Success)?.data.orEmpty()
            .firstOrNull { it.workspaceId == wsId && it.userId == currentUserId }
        val currentProfile = (profileState as? CloudUiState.Success)?.data
        val mergedByUid = linkedMapOf<String, WorkspaceMembershipDoc>()
        remoteList.forEach { mergedByUid[it.userId] = it }
        if (ownMembership != null && !mergedByUid.containsKey(currentUserId)) {
            mergedByUid[currentUserId] = ownMembership
        }
        val enriched = mergedByUid.values.map { mem ->
            if (mem.userId == currentUserId && mem.memberDisplayName.isNullOrBlank() && currentProfile != null) {
                mem.copy(
                    memberDisplayName = currentProfile.displayName,
                    memberEmailMasked = mem.memberEmailMasked ?: currentProfile.email?.let { maskEmail(it) }
                )
            } else {
                mem
            }
        }.sortedWith(
            compareBy<WorkspaceMembershipDoc> { it.resolvedStatus() != MembershipStatus.ACTIVE }
                .thenBy {
                    when (it.resolvedRole()) {
                        WorkspaceRole.OWNER -> 0
                        WorkspaceRole.ADMIN -> 1
                        WorkspaceRole.MEMBER -> 2
                        WorkspaceRole.VIEWER -> 3
                    }
                }
                .thenBy { it.memberDisplayName ?: it.userId }
        )
        if (rawMemState is CloudUiState.Error && enriched.isEmpty()) rawMemState
        else CloudUiState.Success(enriched)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000L), CloudUiState.Loading)

    val workspaceInvitationsState: StateFlow<CloudUiState<List<WorkspaceInvitationDoc>>> =
        observeActiveWorkspaceList("Failed to load workspace invitations.") { wsId ->
            repository.observeWorkspaceInvitations(wsId, currentUserId)
        }

    val activeContactsState: StateFlow<CloudUiState<List<WorkspaceContactDoc>>> =
        observeActiveWorkspaceList("Failed to load workspace contacts.") { wsId ->
            repository.observeWorkspaceContacts(wsId, currentUserId)
        }

    val accountsState: StateFlow<CloudUiState<List<AccountDoc>>> =
        observeActiveWorkspaceList("Failed to load accounts.") { wsId ->
            ledgerRepository.observeAccounts(wsId, currentUserId)
        }

    val transactionsState: StateFlow<CloudUiState<List<TransactionDoc>>> =
        observeActiveWorkspaceList("Failed to load transactions.") { wsId ->
            ledgerRepository.observeTransactions(wsId, currentUserId)
        }

    val budgetsState: StateFlow<CloudUiState<List<BudgetDoc>>> =
        observeActiveWorkspaceList("Failed to load budgets.") { wsId ->
            ledgerRepository.observeBudgets(wsId, currentUserId)
        }

    private val cloudSavingsGoalsState: StateFlow<CloudUiState<List<SavingsGoalDoc>>> =
        observeActiveWorkspaceList("Failed to load savings goals.") { wsId ->
            ledgerRepository.observeSavingsGoals(wsId, currentUserId)
        }

    private val deletedGoalIds = MutableStateFlow<Set<String>>(emptySet())

    val savingsGoalsState: StateFlow<CloudUiState<List<SavingsGoalDoc>>> = combine(
        cloudSavingsGoalsState,
        preferencesStore.jsonCacheFlowForUser("savings_goal_meta", currentUserId),
        activeWorkspaceDoc,
        deletedGoalIds
    ) { cloudState, localMetaJson, activeWs, deletedIds ->
        val wsId = activeWs?.id.orEmpty()
        val localList = decodeGoalMetaJson(localMetaJson)
            .filter { it.workspaceId == wsId && !deletedIds.contains(it.id) }
        val localById = localList.associateBy { it.id }
        val cloudList = (cloudState as? CloudUiState.Success)?.data.orEmpty()
            .filter { !deletedIds.contains(it.id) }
        val merged = linkedMapOf<String, SavingsGoalDoc>()
        localList.forEach { merged[it.id] = it }
        cloudList.forEach { remote ->
            val local = localById[remote.id]
            merged[remote.id] = if (local == null) {
                remote
            } else {
                val preferLocalMeta = local.revision >= remote.revision
                remote.copy(
                    currency = if (remote.currency.isNotBlank()) remote.currency else local.currency,
                    savedMinor = maxOf(remote.savedMinor, if (preferLocalMeta) local.savedMinor else 0L),
                    targetDateLabel = remote.targetDateLabel ?: local.targetDateLabel,
                    targetDateEpochMs = remote.targetDateEpochMs ?: local.targetDateEpochMs,
                    description = remote.description ?: local.description,
                    category = if (remote.category != "Personal") remote.category else local.category,
                    status = if (preferLocalMeta) local.status else remote.status,
                    createdEpochMs = if (remote.createdEpochMs > 0L) remote.createdEpochMs else local.createdEpochMs
                )
            }
        }
        val result = merged.values.toList()
        if (cloudState is CloudUiState.Loading && result.isEmpty()) CloudUiState.Loading
        else CloudUiState.Success(result)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000L), CloudUiState.Loading)

    private val cloudSavingsContributionsState: StateFlow<CloudUiState<List<SavingsContributionDoc>>> =
        observeActiveWorkspaceList("Failed to load savings contributions.") { wsId ->
            ledgerRepository.observeSavingsContributions(wsId, currentUserId)
        }

    val savingsContributionsState: StateFlow<CloudUiState<List<SavingsContributionDoc>>> = combine(
        cloudSavingsContributionsState,
        preferencesStore.jsonCacheFlowForUser("savings_contributions", currentUserId),
        activeWorkspaceDoc,
        deletedGoalIds
    ) { cloudState, localJson, activeWs, deletedG ->
        val wsId = activeWs?.id.orEmpty()
        val localList = decodeContributionsJson(localJson)
            .filter { it.workspaceId == wsId && !deletedG.contains(it.goalId) }
        val cloudList = (cloudState as? CloudUiState.Success)?.data.orEmpty()
            .filter { !deletedG.contains(it.goalId) }
        val deduped = FinoraSavingsEngine.deduplicateContributions(cloudList + localList)
        if (cloudState is CloudUiState.Loading && deduped.isEmpty()) CloudUiState.Loading
        else CloudUiState.Success(deduped)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000L), CloudUiState.Loading)

    val debtsState: StateFlow<CloudUiState<List<DebtOrBillDoc>>> =
        observeActiveWorkspaceList("Failed to load bills and debts.") { wsId ->
            ledgerRepository.observeDebtsOrBills(wsId, currentUserId)
        }

    val khataEntriesState: StateFlow<CloudUiState<List<KhataEntryDoc>>> =
        observeActiveWorkspaceList("Failed to load Digital Udhar Khata entries.") { wsId ->
            ledgerRepository.observeKhataEntries(wsId, currentUserId)
        }

    val invoicesState: StateFlow<CloudUiState<List<InvoiceDoc>>> =
        observeActiveWorkspaceList("Failed to load invoices.") { wsId ->
            ledgerRepository.observeInvoices(wsId, currentUserId)
        }

    val familySplitsState: StateFlow<CloudUiState<List<FamilySplitDoc>>> =
        observeActiveWorkspaceList("Failed to load shared family expenses.") { wsId ->
            ledgerRepository.observeFamilySplits(wsId, currentUserId)
        }

    val inventoryState: StateFlow<CloudUiState<List<InventoryItemDoc>>> =
        observeActiveWorkspaceList("Failed to load inventory items.") { wsId ->
            ledgerRepository.observeInventoryItems(wsId, currentUserId)
        }

    private val cloudRecurringPaymentsState: StateFlow<CloudUiState<List<RecurringPaymentDoc>>> =
        observeActiveWorkspaceList("Failed to load recurring schedules.") { wsId ->
            ledgerRepository.observeRecurringPayments(wsId, currentUserId)
        }

    private val deletedRecurringIds = MutableStateFlow<Set<String>>(emptySet())

    val recurringPaymentsState: StateFlow<CloudUiState<List<RecurringPaymentDoc>>> = combine(
        cloudRecurringPaymentsState,
        preferencesStore.recurringPaymentsJsonFlowForUser(currentUserId),
        activeWorkspaceDoc,
        deletedRecurringIds
    ) { cloudState, localJson, activeWs, deletedIds ->
        val wsId = activeWs?.id.orEmpty()
        val localList = decodeRecurringPaymentsJson(localJson).filter { it.workspaceId == wsId && !deletedIds.contains(it.id) }
        val cloudList = (cloudState as? CloudUiState.Success)?.data.orEmpty().filter { !deletedIds.contains(it.id) }
        val mergedById = linkedMapOf<String, RecurringPaymentDoc>()
        localList.forEach { mergedById[it.id] = it }
        cloudList.forEach { remote ->
            val local = mergedById[remote.id]
            if (local == null || remote.revision >= local.revision) {
                mergedById[remote.id] = remote
            }
        }
        val sorted = mergedById.values.sortedWith(
            compareByDescending<RecurringPaymentDoc> { it.active }.thenBy { it.nextDueEpochMs }
        )
        if (cloudState is CloudUiState.Loading && sorted.isEmpty()) CloudUiState.Loading
        else CloudUiState.Success(sorted)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000L), CloudUiState.Loading)

    private val cloudFinancialRemindersState: StateFlow<CloudUiState<List<FinancialReminderDoc>>> =
        observeActiveWorkspaceList("Failed to load financial reminders.") { wsId ->
            ledgerRepository.observeFinancialReminders(wsId, currentUserId)
        }

    private val deletedReminderIds = MutableStateFlow<Set<String>>(emptySet())

    val financialRemindersState: StateFlow<CloudUiState<List<FinancialReminderDoc>>> = combine(
        cloudFinancialRemindersState,
        preferencesStore.jsonCacheFlowForUser("financial_reminders", currentUserId),
        activeWorkspaceDoc,
        deletedReminderIds
    ) { cloudState, localJson, activeWs, deletedIds ->
        val wsId = activeWs?.id.orEmpty()
        val localList = decodeRemindersJson(localJson).filter { it.workspaceId == wsId && !deletedIds.contains(it.id) }
        val cloudList = (cloudState as? CloudUiState.Success)?.data.orEmpty().filter { !deletedIds.contains(it.id) }
        val merged = linkedMapOf<String, FinancialReminderDoc>()
        localList.forEach { merged[it.id] = it }
        cloudList.forEach { remote ->
            val local = merged[remote.id]
            if (local == null || remote.revision >= local.revision) {
                merged[remote.id] = remote
            }
        }
        val sorted = merged.values.sortedBy { it.dueEpochMs }
        if (cloudState is CloudUiState.Loading && sorted.isEmpty()) CloudUiState.Loading
        else CloudUiState.Success(sorted)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000L), CloudUiState.Loading)

    val realCashflowSummary: StateFlow<FinoraDomainEngine.RealCashflowSummary> = transactionsState
        .map { state ->
            val txs = (state as? CloudUiState.Success)?.data.orEmpty()
            FinoraDomainEngine.computeRealCashflow(
                txs.map { FinoraDomainEngine.TxCalculationInput(it.kind, it.reportingInrMinor, it.category, it.dateEpochMs) }
            )
        }
        .stateIn(
            viewModelScope,
            SharingStarted.WhileSubscribed(5_000L),
            FinoraDomainEngine.RealCashflowSummary(false, 0L, 0L, 0L, emptyMap())
        )

    val unreadNotificationCount: StateFlow<Int> = notificationsState
        .map { state -> (state as? CloudUiState.Success)?.data?.count { !it.readState } ?: 0 }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000L), 0)

    val syncMutations: StateFlow<List<SyncMutationRecord>> = syncEngine.mutations

    private val _aiState = MutableStateFlow<AiResponseState>(AiResponseState.Idle)
    val aiState: StateFlow<AiResponseState> = _aiState.asStateFlow()

    private val _aiChatMessages = MutableStateFlow<List<AiChatMessage>>(emptyList())
    val aiChatMessages: StateFlow<List<AiChatMessage>> = _aiChatMessages.asStateFlow()

    private val _bannerMessage = MutableStateFlow<SessionBannerMessage?>(null)
    val bannerMessage: StateFlow<SessionBannerMessage?> = _bannerMessage.asStateFlow()

    private var bootstrapInitiated = false
    private val inFlightGuard = InFlightMutationGuard()

    init {
        viewModelScope.launch {
            _currentInstallationDeviceId.value = runCatching {
                preferencesStore.getOrCreateInstallationDeviceId()
            }.getOrNull()
        }
        viewModelScope.launch {
            val savedQueue = preferencesStore.syncQueueSnapshotFlowForUser(currentUserId).first()
            syncEngine.restoreFromSerialized(savedQueue)
            var lastPersisted = syncEngine.exportSerializedSnapshot()
            syncEngine.mutations.collect { records ->
                val currentSnapshot = syncEngine.exportSerializedSnapshot()
                if (currentSnapshot != lastPersisted) {
                    lastPersisted = currentSnapshot
                    preferencesStore.saveSyncQueueSnapshotForUser(currentUserId, currentSnapshot)
                }
                if (records.any { it.status == com.example.core.sync.SyncMutationStatus.SYNCED } &&
                    records.none {
                        it.status == com.example.core.sync.SyncMutationStatus.PENDING ||
                            it.status == com.example.core.sync.SyncMutationStatus.IN_FLIGHT ||
                            it.status == com.example.core.sync.SyncMutationStatus.FAILED_RETRYABLE
                    }
                ) {
                    preferencesStore.recordLastSuccessfulSync()
                }
            }
        }
        // Bidirectional cloud preference sync: restore synced preferences from users/{uid}
        viewModelScope.launch {
            userProfileState.collect { state ->
                val profile = (state as? CloudUiState.Success)?.data ?: return@collect
                preferencesStore.recordLastSuccessfulSync()
                val explicitPrefTs = profile.preferencesUpdatedAtMs ?: 0L
                val legacyTs = profile.updatedAt?.toDate()?.time ?: 0L
                val createdAtMs = profile.createdAt?.toDate()?.time ?: 0L
                if (createdAtMs > 0L) {
                    preferencesStore.anchorAdFreeStartWithCloudRegistration(createdAtMs)
                }
                preferencesStore.applyCloudProfilePreferencesIfNewer(
                    uid = currentUserId,
                    remoteUpdatedAtMs = explicitPrefTs,
                    preferredLanguage = profile.preferredLanguage,
                    preferredCurrency = profile.preferredCurrency,
                    themePreference = profile.themePreference,
                    themeFamily = profile.themeFamily,
                    reducedMotion = profile.reducedMotion,
                    soundEffectsEnabled = profile.soundEffectsEnabled,
                    soundVolume = profile.soundVolume?.toFloat(),
                    hapticFeedbackEnabled = profile.hapticFeedbackEnabled,
                    hideBalanceOnDashboard = profile.hideBalanceOnDashboard,
                    activeWorkspaceType = profile.activeWorkspaceType,
                    onboardingCompleted = profile.onboardingCompleted,
                    legacyFallbackUpdatedAtMs = legacyTs,
                    hideKhataBalances = profile.hideKhataBalances
                )
            }
        }
        // Bidirectional notification preference sync from users/{uid}/notificationSettings/default
        viewModelScope.launch {
            notificationSettingsState.collect { state ->
                val settings = (state as? CloudUiState.Success)?.data ?: return@collect
                val remoteTs = settings.updatedAt?.toDate()?.time ?: 0L
                preferencesStore.applyCloudNotificationSettingsIfNewer(
                    remoteUpdatedAtMs = remoteTs,
                    categoryEnabled = settings.categoryEnabled,
                    quietHoursEnabled = settings.quietHoursEnabled,
                    quietHoursStart = settings.quietHoursStart,
                    quietHoursEnd = settings.quietHoursEnd,
                    hideSensitiveAmountsOnLockScreen = settings.hideSensitiveAmountsOnLockScreen
                )
            }
        }
        if (appContext != null) {
            viewModelScope.launch(Dispatchers.IO) {
                combine(
                    combine(activeWorkspaceDoc, financialRemindersState, recurringPaymentsState) { ws, rems, recs ->
                        Triple(ws, rems, recs)
                    },
                    combine(debtsState, savingsGoalsState, uiPreferences) { debts, goals, prefs ->
                        Triple(debts, goals, prefs)
                    },
                    transactionsState
                ) { left, right, txState ->
                    val ws = left.first
                    val rems = (left.second as? CloudUiState.Success)?.data.orEmpty()
                    val recs = (left.third as? CloudUiState.Success)?.data.orEmpty()
                    val debts = (right.first as? CloudUiState.Success)?.data.orEmpty()
                    val goals = (right.second as? CloudUiState.Success)?.data.orEmpty()
                    val prefs = right.third
                    val txs = (txState as? CloudUiState.Success)?.data
                    Triple(Pair(ws?.id.orEmpty(), txs), Triple(rems, recs, debts), Pair(goals, prefs))
                }.collect { (wsAndTxs, items, tail) ->
                    val wsId = wsAndTxs.first
                    if (wsId.isBlank()) return@collect
                    runCatching {
                        FinoraReminderScheduler.syncAndScheduleAll(
                            context = appContext,
                            preferencesStore = preferencesStore,
                            workspaceId = wsId,
                            reminders = items.first,
                            recurringPayments = items.second,
                            debtsAndBills = items.third,
                            savingsGoals = tail.first,
                            prefs = tail.second,
                            transactions = wsAndTxs.second,
                            uid = currentUserId
                        )
                    }
                }
            }
        }
        Firebase.auth.currentUser?.takeIf { it.uid == currentUserId }?.let { user ->
            bootstrapSession(user)
        }
    }

    fun bootstrapSession(user: FirebaseUser) {
        if (bootstrapInitiated || user.uid != currentUserId) return
        bootstrapInitiated = true
        viewModelScope.launch {
            val prefs = uiPreferences.value
            val profileResult = repository.ensureUserProfile(
                user = user,
                preferredLanguage = prefs.language,
                themeMode = prefs.themeMode,
                preferredCurrency = prefs.primaryCurrency
            )
            if (profileResult.isFailure) {
                _bannerMessage.value = SessionBannerMessage(
                    text = friendlyFirestoreErrorMessage(
                        profileResult.exceptionOrNull() ?: Exception(),
                        "Could not sync cloud profile. Will retry automatically when online."
                    ),
                    isError = true
                )
            }
            val wsResult = repository.ensureDefaultWorkspace(currentUserId, prefs.primaryCurrency)
            wsResult.onSuccess { wsId ->
                if (_selectedWorkspaceId.value == null) _selectedWorkspaceId.value = wsId
            }

            // Phase 13: Register installation device session & bind FCM token when Cloud Functions are available
            val sessionState = deviceSessionManager.registerAfterSignIn()
            when (sessionState) {
                is DeviceSessionAccessState.Active -> syncFcmTokenForDevice(sessionState.deviceId)
                is DeviceSessionAccessState.BlockedDeviceLimit -> postBanner(sessionState.message, isError = true)
                is DeviceSessionAccessState.BlockedDeviceRevoked -> postBanner(sessionState.message, isError = true)
                else -> Unit
            }
        }
    }

    fun onAppForegrounded() {
        viewModelScope.launch {
            val state = deviceSessionManager.sendThrottledHeartbeat()
            if (state is DeviceSessionAccessState.BlockedDeviceRevoked) {
                postBanner(state.message, isError = true)
            }
        }
    }

    private suspend fun syncFcmTokenForDevice(deviceId: String) {
        val token = FinoraFirebaseMessagingService.fetchCurrentTokenSafely() ?: return
        preferencesStore.saveLastFcmToken(token)
        backendClient.registerFcmToken(
            RegisterFcmTokenRequest(
                token = token,
                deviceId = deviceId,
                platform = DevicePlatformWire.ANDROID,
                appVersion = BuildConfig.VERSION_NAME
            )
        )
    }

    fun clearBanner() {
        _bannerMessage.value = null
    }

    fun postBanner(text: String, isError: Boolean = false) {
        _bannerMessage.value = SessionBannerMessage(text, isError)
    }

    // --- Onboarding ---

    fun saveProfileSetup(
        displayName: String,
        language: AppLanguage,
        currency: String,
        countryRegion: String?,
        ageRange: String?,
        preferredCategories: List<String>,
        onComplete: (String?) -> Unit
    ) {
        val cleanName = displayName.trim()
        if (cleanName.isEmpty() || cleanName.length > 100) {
            onComplete("Please enter a display name (1–100 characters).")
            return
        }
        viewModelScope.launch {
            preferencesStore.setLanguage(language)
            preferencesStore.setPrimaryCurrency(currency)
            val result = repository.updateUserPreferences(
                userId = currentUserId,
                preferredLanguage = language,
                preferredCurrency = currency,
                displayName = cleanName,
                countryRegion = countryRegion,
                ageRange = ageRange,
                preferredCategories = preferredCategories
            )
            result.fold(
                onSuccess = { onComplete(null) },
                onFailure = { err -> onComplete(friendlyFirestoreErrorMessage(err, "Could not save profile.")) }
            )
        }
    }

    fun saveFinancialQuestionnaire(
        profile: FinancialProfileOnboardingDoc,
        onComplete: (String?) -> Unit
    ) {
        viewModelScope.launch {
            val result = repository.saveFinancialProfileOnboarding(currentUserId, profile)
            result.fold(
                onSuccess = { onComplete(null) },
                onFailure = { err -> onComplete(friendlyFirestoreErrorMessage(err, "Could not save financial preferences.")) }
            )
        }
    }

    fun markOnboardingCompleted(onComplete: () -> Unit = {}) {
        viewModelScope.launch {
            preferencesStore.setOnboardingCompletedFor(currentUserId)
            preferencesStore.setWelcomeCompleted(true)
            repository.updateUserPreferences(userId = currentUserId, onboardingCompleted = true)
            onComplete()
        }
    }

    // --- Workspace Selection & Management ---

    fun selectWorkspaceDoc(workspace: WorkspaceDoc) {
        _selectedWorkspaceId.value = workspace.id
        val ts = System.currentTimeMillis()
        viewModelScope.launch {
            preferencesStore.setWorkspace(workspace.resolvedType(), ts)
            repository.updateUserPreferences(
                userId = currentUserId,
                activeWorkspaceType = workspace.resolvedType().id,
                preferencesUpdatedAtMs = ts
            )
        }
    }

    fun selectWorkspaceType(workspaceType: WorkspaceType) {
        val workspaces = (workspacesState.value as? CloudUiState.Success)?.data.orEmpty()
        workspaces.firstOrNull { it.resolvedType() == workspaceType }?.let {
            _selectedWorkspaceId.value = it.id
        }
        val ts = System.currentTimeMillis()
        viewModelScope.launch {
            preferencesStore.setWorkspace(workspaceType, ts)
            repository.updateUserPreferences(
                userId = currentUserId,
                activeWorkspaceType = workspaceType.id,
                preferencesUpdatedAtMs = ts
            )
        }
    }

    fun createWorkspace(
        name: String,
        type: WorkspaceType,
        currency: String = uiPreferences.value.primaryCurrency,
        businessType: String? = null,
        countryCode: String? = null,
        timeZoneId: String? = null,
        dateFormatPattern: String? = null,
        businessAddress: String? = null,
        taxRegistrationNumber: String? = null,
        taxSystemLabel: String? = null,
        defaultTaxPercent: Double? = null,
        onComplete: (String?) -> Unit = {}
    ) {
        deviceSessionManager.state.value.writeBlockReason?.let { blocked ->
            onComplete(blocked)
            return
        }
        val cleanName = name.trim()
        if (cleanName.isEmpty() || cleanName.length > 80) {
            onComplete("Workspace name must be between 1 and 80 characters.")
            return
        }
        val profile = (userProfileState.value as? CloudUiState.Success)?.data
        val key = syncEngine.generateIdempotencyKey("ws_create")
        syncEngine.enqueueMutation("pending", "workspaces", "Create ${type.name} workspace '$cleanName'", 1L, key)
        viewModelScope.launch {
            repository.createWorkspace(
                userId = currentUserId,
                name = cleanName,
                type = type,
                currency = currency,
                businessType = businessType,
                countryCode = countryCode ?: uiPreferences.value.countryCode.takeIf { type == WorkspaceType.BUSINESS },
                timeZoneId = timeZoneId ?: uiPreferences.value.resolvedTimeZoneId().takeIf { type == WorkspaceType.BUSINESS },
                dateFormatPattern = dateFormatPattern ?: uiPreferences.value.dateFormatPattern.takeIf { type == WorkspaceType.BUSINESS },
                businessAddress = businessAddress,
                taxRegistrationNumber = taxRegistrationNumber,
                taxSystemLabel = taxSystemLabel ?: countryCode?.let { FinoraBusinessEngine.defaultTaxSystemForCountry(it) },
                defaultTaxPercent = defaultTaxPercent,
                ownerDisplayName = profile?.displayName,
                ownerEmailMasked = profile?.email?.let { maskEmail(it) }
            ).fold(
                onSuccess = { wsId ->
                    syncEngine.markSynced(key)
                    _selectedWorkspaceId.value = wsId
                    preferencesStore.setWorkspace(type)
                    postBanner("Workspace '$cleanName' created in Cloud Firestore.")
                    onComplete(null)
                },
                onFailure = { err ->
                    val msg = friendlyFirestoreErrorMessage(err, "Could not create workspace.")
                    syncEngine.markFailedRetryable(key, msg)
                    onComplete(msg)
                }
            )
        }
    }

    fun renameActiveWorkspace(newName: String, onComplete: (String?) -> Unit = {}) {
        val ws = requireWritableWorkspace(onError = onComplete) ?: return
        val effectiveRole = WorkspaceAccessGuard.resolveEffectiveRole(ws, activeWorkspaceRole.value, currentUserId)
        if (!WorkspaceAccessGuard.canEditWorkspaceSettings(effectiveRole)) {
            onComplete("Only the workspace Owner can rename workspaces.")
            return
        }
        viewModelScope.launch {
            repository.renameWorkspace(ws, newName).fold(
                onSuccess = {
                    postBanner("Workspace renamed to '${newName.trim()}'.")
                    onComplete(null)
                },
                onFailure = { onComplete(friendlyFirestoreErrorMessage(it, "Could not rename workspace.")) }
            )
        }
    }

    fun updateWorkspaceProfile(
        workspace: WorkspaceDoc,
        name: String = workspace.name,
        currency: String = workspace.currency,
        businessType: String? = workspace.businessType,
        countryCode: String? = workspace.countryCode,
        timeZoneId: String? = workspace.timeZoneId,
        dateFormatPattern: String? = workspace.dateFormatPattern,
        businessAddress: String? = workspace.businessAddress,
        taxRegistrationNumber: String? = workspace.taxRegistrationNumber,
        taxSystemLabel: String? = workspace.taxSystemLabel,
        defaultTaxPercent: Double? = workspace.defaultTaxPercent,
        onComplete: (String?) -> Unit = {}
    ) {
        requireWritableWorkspace(targetWorkspaceId = workspace.id, onError = onComplete) ?: return
        val effectiveRole = WorkspaceAccessGuard.resolveEffectiveRole(workspace, activeWorkspaceRole.value, currentUserId)
        if (!WorkspaceAccessGuard.canEditWorkspaceSettings(effectiveRole)) {
            onComplete("Only the workspace Owner can update workspace settings.")
            return
        }
        viewModelScope.launch {
            repository.updateWorkspaceProfile(
                workspace = workspace,
                name = name,
                currency = currency,
                businessType = businessType,
                countryCode = countryCode,
                timeZoneId = timeZoneId,
                dateFormatPattern = dateFormatPattern,
                businessAddress = businessAddress,
                taxRegistrationNumber = taxRegistrationNumber,
                taxSystemLabel = taxSystemLabel,
                defaultTaxPercent = defaultTaxPercent
            ).fold(
                onSuccess = {
                    postBanner("Workspace profile updated.")
                    onComplete(null)
                },
                onFailure = { onComplete(friendlyFirestoreErrorMessage(it, "Could not update workspace profile.")) }
            )
        }
    }

    fun changeWorkspaceMemberRole(
        targetMember: WorkspaceMembershipDoc,
        newRole: WorkspaceRole,
        onResult: (String?) -> Unit
    ) {
        val ws = requireWritableWorkspace(targetWorkspaceId = targetMember.workspaceId, onError = onResult) ?: return
        val actorRole = WorkspaceAccessGuard.resolveEffectiveRole(ws, activeWorkspaceRole.value, currentUserId)
        if (!WorkspaceAccessGuard.canChangeMemberRole(
                actorRole = actorRole,
                targetCurrentRole = targetMember.resolvedRole(),
                targetNewRole = newRole,
                isSelf = targetMember.userId == currentUserId
            )
        ) {
            onResult("Only the workspace Owner can change another member's role to ${newRole.name}.")
            return
        }
        viewModelScope.launch {
            repository.updateWorkspaceMemberRole(ws.id, targetMember.userId, newRole).fold(
                onSuccess = {
                    val label = FinoraFamilyEngine.resolveMemberDisplayName(targetMember.userId, listOf(targetMember), currentUserId)
                    postBanner("$label is now ${newRole.name}.")
                    onResult(null)
                },
                onFailure = { onResult(friendlyFirestoreErrorMessage(it, "Could not update member role.")) }
            )
        }
    }

    fun removeWorkspaceMember(
        targetMember: WorkspaceMembershipDoc,
        onResult: (String?) -> Unit
    ) {
        val ws = requireWritableWorkspace(targetWorkspaceId = targetMember.workspaceId, onError = onResult) ?: return
        val actorRole = WorkspaceAccessGuard.resolveEffectiveRole(ws, activeWorkspaceRole.value, currentUserId)
        if (!WorkspaceAccessGuard.canRemoveMember(
                actorRole = actorRole,
                targetRole = targetMember.resolvedRole(),
                isSelf = targetMember.userId == currentUserId
            )
        ) {
            onResult("Insufficient permissions to remove this member.")
            return
        }
        viewModelScope.launch {
            repository.removeWorkspaceMember(ws, targetMember, actorRole).fold(
                onSuccess = {
                    val label = FinoraFamilyEngine.resolveMemberDisplayName(targetMember.userId, listOf(targetMember), currentUserId)
                    postBanner("Removed $label from ${ws.name}.")
                    onResult(null)
                },
                onFailure = { onResult(friendlyFirestoreErrorMessage(it, "Could not remove member.")) }
            )
        }
    }

    private fun maskEmail(email: String): String {
        val parts = email.trim().split("@")
        if (parts.size != 2) return ""
        val local = parts[0]
        val maskedLocal = if (local.length <= 2) "${local.take(1)}***" else "${local.take(2)}***"
        return "$maskedLocal@${parts[1]}"
    }

    // --- Preferences & Profile (Bidirectional Local + Cloud Firestore Sync) ---

    fun setThemeFamily(family: FinoraThemeFamily) {
        val ts = System.currentTimeMillis()
        viewModelScope.launch {
            preferencesStore.setThemeFamily(family, ts)
            repository.updateUserPreferences(
                userId = currentUserId,
                themeFamily = family.key,
                preferencesUpdatedAtMs = ts
            )
        }
    }

    fun setThemeMode(mode: ThemeMode) {
        val ts = System.currentTimeMillis()
        viewModelScope.launch {
            preferencesStore.setThemeMode(mode, ts)
            repository.updateUserPreferences(
                userId = currentUserId,
                themeMode = mode,
                preferencesUpdatedAtMs = ts
            )
        }
    }

    fun setSoundEffectsEnabled(enabled: Boolean) {
        val ts = System.currentTimeMillis()
        viewModelScope.launch {
            preferencesStore.setSoundEffectsEnabled(enabled, ts)
            repository.updateUserPreferences(
                userId = currentUserId,
                soundEffectsEnabled = enabled,
                preferencesUpdatedAtMs = ts
            )
        }
    }

    fun setSoundVolume(volume: Float) {
        val ts = System.currentTimeMillis()
        viewModelScope.launch {
            preferencesStore.setSoundVolume(volume, ts)
            repository.updateUserPreferences(
                userId = currentUserId,
                soundVolume = volume,
                preferencesUpdatedAtMs = ts
            )
        }
    }

    fun setHapticFeedbackEnabled(enabled: Boolean) {
        val ts = System.currentTimeMillis()
        viewModelScope.launch {
            preferencesStore.setHapticFeedbackEnabled(enabled, ts)
            repository.updateUserPreferences(
                userId = currentUserId,
                hapticFeedbackEnabled = enabled,
                preferencesUpdatedAtMs = ts
            )
        }
    }

    fun setHideBalanceOnDashboard(hidden: Boolean) {
        val ts = System.currentTimeMillis()
        viewModelScope.launch {
            preferencesStore.setHideBalanceOnDashboard(hidden, ts)
            repository.updateUserPreferences(
                userId = currentUserId,
                hideBalanceOnDashboard = hidden,
                preferencesUpdatedAtMs = ts
            )
        }
    }

    fun setHideKhataBalances(hidden: Boolean) {
        val ts = System.currentTimeMillis()
        viewModelScope.launch {
            preferencesStore.setHideKhataBalances(hidden, ts)
            repository.updateUserPreferences(
                userId = currentUserId,
                hideKhataBalances = hidden,
                preferencesUpdatedAtMs = ts
            )
        }
    }

    fun setBiometricLockEnabled(enabled: Boolean) {
        viewModelScope.launch { preferencesStore.setBiometricLockEnabled(enabled) }
    }

    fun setAppPinEnabled(enabled: Boolean) {
        viewModelScope.launch { preferencesStore.setAppPinEnabled(enabled) }
    }

    fun setAutoLockTimeout(timeout: com.example.core.security.AutoLockTimeout) {
        viewModelScope.launch { preferencesStore.setAutoLockTimeout(timeout) }
    }

    fun setPreventRecentsPreview(enabled: Boolean) {
        viewModelScope.launch { preferencesStore.setPreventRecentsPreview(enabled) }
    }

    fun retryPendingSyncsNow() {
        viewModelScope.launch {
            onAppForegrounded()
            if (syncEngine.pendingOrRetryableRecords().isEmpty()) {
                preferencesStore.recordLastSuccessfulSync()
            }
        }
    }

    fun pruneSyncedMutationLog() {
        syncEngine.pruneSynced()
    }

    fun setLanguage(language: AppLanguage) {
        val ts = System.currentTimeMillis()
        viewModelScope.launch {
            preferencesStore.setLanguage(language, ts)
            repository.updateUserPreferences(
                userId = currentUserId,
                preferredLanguage = language,
                preferencesUpdatedAtMs = ts
            )
        }
    }

    fun setPrimaryCurrency(currencyCode: String) {
        val clean = currencyCode.trim().uppercase().take(3)
        if (clean.length != 3) return
        val ts = System.currentTimeMillis()
        viewModelScope.launch {
            preferencesStore.setPrimaryCurrency(clean, ts)
            repository.updateUserPreferences(
                userId = currentUserId,
                preferredCurrency = clean,
                preferencesUpdatedAtMs = ts
            )
            postBanner("Primary currency updated to $clean.")
        }
    }

    fun applyCountrySelection(
        config: CountryRegionConfig,
        overrideCurrency: String? = null,
        overrideLanguage: AppLanguage? = null,
        announce: Boolean = true
    ) {
        val ts = System.currentTimeMillis()
        val chosenCurrency = overrideCurrency?.trim()?.uppercase()?.takeIf { it.length == 3 } ?: config.defaultCurrency
        val chosenLanguage = overrideLanguage ?: config.defaultLanguage
        viewModelScope.launch {
            preferencesStore.applyCountryRegionConfig(
                config = config,
                overrideCurrency = chosenCurrency,
                overrideLanguage = chosenLanguage,
                updatedAtMs = ts
            )
            repository.updateUserPreferences(
                userId = currentUserId,
                preferredLanguage = chosenLanguage,
                preferredCurrency = chosenCurrency,
                countryRegion = config.countryName,
                preferencesUpdatedAtMs = ts
            )
            if (announce) {
                postBanner("Region set to ${config.countryName} ($chosenCurrency).")
            }
        }
    }

    fun setRegionalFormatting(
        countryCode: String? = null,
        dateFormatPattern: String? = null,
        timeZoneId: String? = null,
        firstDayOfWeek: Int? = null,
        digitGrouping: DigitGroupingStyle? = null,
        currencyPlacement: CurrencySymbolPlacement? = null,
        decimalPrecision: Int? = null
    ) {
        val ts = System.currentTimeMillis()
        viewModelScope.launch {
            preferencesStore.setRegionalFormatting(
                countryCode = countryCode,
                dateFormatPattern = dateFormatPattern,
                timeZoneId = timeZoneId,
                firstDayOfWeek = firstDayOfWeek,
                digitGrouping = digitGrouping,
                currencyPlacement = currencyPlacement,
                decimalPrecision = decimalPrecision,
                updatedAtMs = ts
            )
            val countryName = countryCode?.let { CountryRegionCatalog.findByIso(it).countryName }
            repository.updateUserPreferences(
                userId = currentUserId,
                countryRegion = countryName,
                preferencesUpdatedAtMs = ts
            )
        }
    }

    fun updateDisplayName(newName: String, onComplete: (String?) -> Unit = {}) {
        deviceSessionManager.state.value.writeBlockReason?.let { blocked ->
            onComplete(blocked)
            return
        }
        val clean = newName.trim()
        if (clean.isEmpty() || clean.length > 100) {
            onComplete("Display name must be between 1 and 100 characters.")
            return
        }
        viewModelScope.launch {
            repository.updateUserPreferences(userId = currentUserId, displayName = clean).fold(
                onSuccess = {
                    postBanner("Display name updated.")
                    onComplete(null)
                },
                onFailure = { onComplete(friendlyFirestoreErrorMessage(it, "Failed to update display name.")) }
            )
        }
    }

    fun setReducedMotion(enabled: Boolean) {
        val ts = System.currentTimeMillis()
        viewModelScope.launch {
            preferencesStore.setReducedMotion(enabled, ts)
            repository.updateUserPreferences(
                userId = currentUserId,
                reducedMotion = enabled,
                preferencesUpdatedAtMs = ts
            )
        }
    }

    private suspend fun syncNotificationPrefsToCloud(
        hideLockScreen: Boolean = uiPreferences.value.hideLockScreenAmounts,
        quietEnabled: Boolean = uiPreferences.value.quietHoursEnabled,
        quietWindow: String = uiPreferences.value.quietHoursWindow,
        disabledIds: Set<String> = uiPreferences.value.disabledNotificationIds
    ) {
        val parts = quietWindow.split("–", "-").map { it.trim() }
        val start = parts.getOrNull(0) ?: "22:00"
        val end = parts.getOrNull(1) ?: "07:00"
        val categoryMap = NotificationCategory.entries.associate { cat ->
            cat.id to (cat.isMandatorySecurity || !disabledIds.contains(cat.id))
        }
        repository.syncNotificationSettings(
            userId = currentUserId,
            categoryEnabled = categoryMap,
            quietHoursEnabled = quietEnabled,
            quietHoursStart = start,
            quietHoursEnd = end,
            hideSensitiveAmountsOnLockScreen = hideLockScreen,
            promotionalOptIn = false
        )
    }

    fun setHideLockScreenAmounts(enabled: Boolean) {
        viewModelScope.launch {
            preferencesStore.setHideLockScreenAmounts(enabled)
            syncNotificationPrefsToCloud(hideLockScreen = enabled)
        }
    }

    fun setNotificationVibrationEnabled(enabled: Boolean) {
        viewModelScope.launch {
            preferencesStore.setNotificationVibrationEnabled(enabled)
        }
    }

    fun setNotificationSoundEnabled(enabled: Boolean) {
        viewModelScope.launch {
            preferencesStore.setNotificationSoundEnabled(enabled)
        }
    }

    fun setIncomeRemindersEnabled(enabled: Boolean) {
        viewModelScope.launch {
            preferencesStore.setIncomeRemindersEnabled(enabled)
        }
    }

    fun setExpenseRemindersEnabled(enabled: Boolean) {
        viewModelScope.launch {
            preferencesStore.setExpenseRemindersEnabled(enabled)
        }
    }

    fun setDailyExpenseReminderEnabled(enabled: Boolean) {
        viewModelScope.launch {
            preferencesStore.setDailyExpenseReminderEnabled(enabled)
        }
    }

    fun setGeneralActivityRemindersEnabled(enabled: Boolean) {
        viewModelScope.launch {
            preferencesStore.setGeneralActivityRemindersEnabled(enabled)
        }
    }

    fun setQuietHours(enabled: Boolean, window: String = uiPreferences.value.quietHoursWindow) {
        viewModelScope.launch {
            preferencesStore.setQuietHours(enabled, window)
            syncNotificationPrefsToCloud(quietEnabled = enabled, quietWindow = window)
        }
    }

    fun toggleNotificationCategory(category: NotificationCategory, enabled: Boolean) {
        viewModelScope.launch {
            preferencesStore.toggleNotificationCategory(category, enabled)
            val nextDisabled = uiPreferences.value.disabledNotificationIds.toMutableSet().apply {
                if (enabled || category.isMandatorySecurity) remove(category.id) else add(category.id)
            }
            syncNotificationPrefsToCloud(disabledIds = nextDisabled)
        }
    }

    // --- Notification Center History ---

    fun createReminderNotification(category: NotificationCategory, title: String, message: String) {
        deviceSessionManager.state.value.writeBlockReason?.let { blocked ->
            postBanner(blocked, true)
            return
        }
        viewModelScope.launch {
            repository.createNotification(currentUserId, category.id, title, message).fold(
                onSuccess = { postBanner("Reminder added to Notification Center.") },
                onFailure = { postBanner(friendlyFirestoreErrorMessage(it, "Could not save notification."), true) }
            )
        }
    }

    fun markNotificationRead(notificationId: String, read: Boolean) {
        if (deviceSessionManager.state.value.isWriteBlocked) return
        viewModelScope.launch {
            repository.markNotificationRead(currentUserId, notificationId, read)
        }
    }

    fun deleteNotification(notificationId: String) {
        deviceSessionManager.state.value.writeBlockReason?.let { blocked ->
            postBanner(blocked, true)
            return
        }
        viewModelScope.launch {
            repository.deleteNotification(currentUserId, notificationId)
        }
    }

    // --- Real Financial CRUD ---

    private fun requireWritableWorkspace(
        targetWorkspaceId: String = "",
        onError: (String) -> Unit
    ): WorkspaceDoc? {
        val deviceBlock = deviceSessionManager.state.value.writeBlockReason
        if (deviceBlock != null) {
            onError(deviceBlock)
            return null
        }
        return when (
            val decision = WorkspaceAccessGuard.checkWriteAccess(
                activeWorkspace = activeWorkspaceDoc.value,
                explicitMembershipRole = activeWorkspaceRole.value,
                currentUserId = currentUserId,
                targetWorkspaceId = targetWorkspaceId
            )
        ) {
            is WorkspaceAccessGuard.AccessDecision.Allowed -> decision.workspace
            is WorkspaceAccessGuard.AccessDecision.Denied -> {
                onError(decision.reason)
                null
            }
        }
    }

    fun addAccount(
        name: String,
        kind: AccountKind,
        openingBalanceInput: String,
        currency: String,
        institutionNote: String?,
        onResult: (String?) -> Unit
    ) {
        val deviceBlock = deviceSessionManager.state.value.writeBlockReason
        if (deviceBlock != null) {
            onResult(deviceBlock)
            return
        }
        val cleanName = name.trim()
        val cleanCurrency = currency.trim().uppercase()
        if (cleanName.length < 2) {
            onResult("Please enter an account name (at least 2 characters).")
            return
        }
        if (cleanCurrency.length != 3) {
            onResult("Please select a valid 3-letter currency code.")
            return
        }
        val scale = CountryRegionCatalog.currencyScale(cleanCurrency)
        val openingMinor = if (openingBalanceInput.isBlank()) 0L
        else FinoraDomainEngine.parseMajorToMinorUnits(openingBalanceInput, scale)
            ?: return onResult("Enter a valid numeric opening balance (e.g., 5000 or 0.00).")

        val existingWs = activeWorkspaceDoc.value
        if (existingWs != null) {
            val ws = requireWritableWorkspace(onError = onResult) ?: return
            dispatchAddAccount(ws, cleanName, kind, openingMinor, cleanCurrency, institutionNote, onResult)
            return
        }

        // First-time user or delayed bootstrap: ensure Personal workspace on demand instead of dead-ending!
        viewModelScope.launch {
            val ensuredId = repository.ensureDefaultWorkspace(currentUserId, cleanCurrency).getOrElse { err ->
                onResult(friendlyFirestoreErrorMessage(err, "Could not prepare your workspace. Check connection and retry."))
                return@launch
            }
            if (_selectedWorkspaceId.value == null) _selectedWorkspaceId.value = ensuredId
            val resolvedWs = activeWorkspaceDoc.value ?: WorkspaceDoc(
                id = ensuredId,
                name = "Personal Finance",
                type = WorkspaceType.PERSONAL.name,
                ownerId = currentUserId,
                memberUids = listOf(currentUserId),
                currency = cleanCurrency
            )
            dispatchAddAccount(resolvedWs, cleanName, kind, openingMinor, cleanCurrency, institutionNote, onResult)
        }
    }

    private fun dispatchAddAccount(
        ws: WorkspaceDoc,
        cleanName: String,
        kind: AccountKind,
        openingMinor: Long,
        cleanCurrency: String,
        institutionNote: String?,
        onResult: (String?) -> Unit
    ) {
        val fp = "add_acc|${ws.id}|${cleanName.lowercase()}|${kind.wireValue}|$openingMinor|$cleanCurrency"
        if (!inFlightGuard.tryAcquire(fp)) {
            onResult("Already saving this account. Please wait a moment.")
            return
        }
        val key = syncEngine.generateIdempotencyKey("acc_create")
        syncEngine.enqueueMutation(ws.id, "workspaces/${ws.id}/accounts", "Create account '$cleanName'", 1L, key)
        viewModelScope.launch {
            try {
                ledgerRepository.addAccount(ws, cleanName, kind, openingMinor, cleanCurrency, institutionNote, key).fold(
                    onSuccess = {
                        syncEngine.markSynced(key)
                        postBanner("Account '$cleanName' saved.")
                        onResult(null)
                    },
                    onFailure = { err ->
                        val msg = friendlyFirestoreErrorMessage(err, "Could not create account.")
                        syncEngine.markFailedRetryable(key, msg)
                        onResult(msg)
                    }
                )
            } finally {
                inFlightGuard.release(fp)
            }
        }
    }

    fun updateAccount(
        account: AccountDoc,
        name: String,
        kind: AccountKind,
        institutionNote: String?,
        onResult: (String?) -> Unit
    ) {
        requireWritableWorkspace(targetWorkspaceId = account.workspaceId, onError = onResult) ?: return
        viewModelScope.launch {
            ledgerRepository.updateAccount(account, name, kind, institutionNote).fold(
                onSuccess = {
                    postBanner("Account '${name.trim()}' updated.")
                    onResult(null)
                },
                onFailure = { onResult(friendlyFirestoreErrorMessage(it, "Could not update account.")) }
            )
        }
    }

    fun deleteAccount(account: AccountDoc) {
        requireWritableWorkspace(targetWorkspaceId = account.workspaceId) { postBanner(it, true) } ?: return
        val fp = "del_acc|${account.workspaceId}|${account.id}"
        if (!inFlightGuard.tryAcquire(fp)) return
        viewModelScope.launch {
            try {
                ledgerRepository.deleteAccount(account.workspaceId, account.id).fold(
                    onSuccess = { postBanner("Account '${account.name}' deleted.") },
                    onFailure = { postBanner(friendlyFirestoreErrorMessage(it, "Could not delete account."), true) }
                )
            } finally {
                inFlightGuard.release(fp)
            }
        }
    }

    fun addTransaction(
        kind: TransactionKind,
        title: String,
        category: String,
        fromAccount: AccountDoc,
        toAccount: AccountDoc?,
        amountInput: String,
        notes: String?,
        recurring: Boolean,
        onResult: (String?) -> Unit,
        dateEpochMs: Long = System.currentTimeMillis(),
        paymentStatus: PaymentStatus = PaymentStatus.PAID,
        paymentMethod: PaymentMethod? = null,
        partyContactId: String? = null,
        partyName: String? = null,
        taxPercent: Double? = null,
        taxMinor: Long? = null,
        taxInclusive: Boolean? = null,
        fxRateToInrMicros: Long = 1_000_000L,
        fxSourceLabel: String? = null,
        fxCapturedAtEpochMs: Long? = null
    ) {
        val ws = requireWritableWorkspace(onError = onResult) ?: return
        val scale = CountryRegionCatalog.currencyScale(fromAccount.currency)
        val amountMinor = FinoraDomainEngine.parseMajorToMinorUnits(amountInput, scale)
            ?: return onResult("Enter a valid positive amount.")
        val fp = "add_tx|${ws.id}|${kind.wireValue}|${title.trim().lowercase()}|${fromAccount.id}|${toAccount?.id.orEmpty()}|$amountMinor|${paymentStatus.wireValue}"
        if (!inFlightGuard.tryAcquire(fp)) {
            onResult("Transaction submission already in progress.")
            return
        }
        val key = syncEngine.generateIdempotencyKey("tx_${kind.wireValue.lowercase()}")
        syncEngine.enqueueMutation(ws.id, "workspaces/${ws.id}/transactions", "${kind.label}: $title", 1L, key)
        viewModelScope.launch {
            try {
                ledgerRepository.addTransactionWithBalanceUpdate(
                    workspace = ws,
                    kind = kind,
                    title = title,
                    category = category,
                    fromAccount = fromAccount,
                    toAccount = toAccount,
                    amountMinor = amountMinor,
                    notes = notes,
                    recurring = recurring,
                    idempotencyKey = key,
                    dateEpochMs = dateEpochMs,
                    fxRateToInrMicros = fxRateToInrMicros,
                    paymentStatus = paymentStatus,
                    paymentMethod = paymentMethod,
                    partyContactId = partyContactId,
                    partyName = partyName,
                    taxPercent = taxPercent,
                    taxMinor = taxMinor,
                    taxInclusive = taxInclusive,
                    fxSourceLabel = fxSourceLabel,
                    fxCapturedAtEpochMs = fxCapturedAtEpochMs
                ).fold(
                    onSuccess = {
                        syncEngine.markSynced(key)
                        val msg = if (paymentStatus == PaymentStatus.PENDING && kind != TransactionKind.TRANSFER) {
                            "${kind.label} saved as Pending (balance unchanged until Paid)."
                        } else {
                            "${kind.label} recorded and account balance updated."
                        }
                        postBanner(msg)
                        onResult(null)
                    },
                    onFailure = { err ->
                        val msg = friendlyFirestoreErrorMessage(err, "Could not record transaction.")
                        syncEngine.markFailedRetryable(key, msg)
                        onResult(msg)
                    }
                )
            } finally {
                inFlightGuard.release(fp)
            }
        }
    }

    fun toggleTransactionPaymentStatus(
        tx: TransactionDoc,
        targetStatus: PaymentStatus,
        onResult: (String?) -> Unit = {}
    ) {
        requireWritableWorkspace(targetWorkspaceId = tx.workspaceId, onError = onResult) ?: return
        val fp = "toggle_tx_pay|${tx.workspaceId}|${tx.id}|${targetStatus.wireValue}"
        if (!inFlightGuard.tryAcquire(fp)) {
            onResult("Updating payment status...")
            return
        }
        val currentAccounts = (accountsState.value as? CloudUiState.Success)?.data.orEmpty()
        val fromAccount = currentAccounts.firstOrNull { it.id == tx.accountId }
        val toAccount = tx.toAccountId?.let { id -> currentAccounts.firstOrNull { it.id == id } }
        viewModelScope.launch {
            try {
                ledgerRepository.toggleTransactionPaymentStatus(tx, fromAccount, toAccount, targetStatus).fold(
                    onSuccess = {
                        postBanner("'${tx.title}' marked ${targetStatus.label}.")
                        onResult(null)
                    },
                    onFailure = { err ->
                        val msg = friendlyFirestoreErrorMessage(err, "Could not update payment status.")
                        postBanner(msg, true)
                        onResult(msg)
                    }
                )
            } finally {
                inFlightGuard.release(fp)
            }
        }
    }

    fun updateTransaction(
        tx: TransactionDoc,
        title: String,
        category: String,
        notes: String?,
        recurring: Boolean,
        onResult: (String?) -> Unit,
        paymentMethod: PaymentMethod? = tx.resolvedPaymentMethod(),
        partyContactId: String? = tx.partyContactId,
        partyName: String? = tx.partyName
    ) {
        requireWritableWorkspace(targetWorkspaceId = tx.workspaceId, onError = onResult) ?: return
        viewModelScope.launch {
            ledgerRepository.updateTransaction(
                tx = tx,
                title = title,
                category = category,
                notes = notes,
                recurring = recurring,
                paymentMethod = paymentMethod,
                partyContactId = partyContactId,
                partyName = partyName
            ).fold(
                onSuccess = {
                    postBanner("Transaction updated.")
                    onResult(null)
                },
                onFailure = { onResult(friendlyFirestoreErrorMessage(it, "Could not update transaction.")) }
            )
        }
    }

    fun deleteTransaction(tx: TransactionDoc) {
        requireWritableWorkspace(targetWorkspaceId = tx.workspaceId) { postBanner(it, true) } ?: return
        val fp = "del_tx|${tx.workspaceId}|${tx.id}"
        if (!inFlightGuard.tryAcquire(fp)) return
        val currentAccounts = (accountsState.value as? CloudUiState.Success)?.data.orEmpty()
        val fromAccount = currentAccounts.firstOrNull { it.id == tx.accountId }
        val toAccount = tx.toAccountId?.let { id -> currentAccounts.firstOrNull { it.id == id } }
        val key = syncEngine.generateIdempotencyKey("tx_del")
        syncEngine.enqueueMutation(tx.workspaceId, "workspaces/${tx.workspaceId}/transactions/${tx.id}", "Delete & reverse '${tx.title}'", tx.revision, key)
        viewModelScope.launch {
            try {
                ledgerRepository.deleteTransactionWithBalanceReversal(tx, fromAccount, toAccount).fold(
                    onSuccess = {
                        syncEngine.markSynced(key)
                        postBanner("Transaction removed and account balance restored.")
                    },
                    onFailure = { err ->
                        val msg = friendlyFirestoreErrorMessage(err, "Could not remove transaction.")
                        syncEngine.markFailedRetryable(key, msg)
                        postBanner(msg, true)
                    }
                )
            } finally {
                inFlightGuard.release(fp)
            }
        }
    }

    fun addBudget(
        category: String,
        limitInput: String,
        period: String,
        onResult: (String?) -> Unit,
        name: String? = null,
        status: BudgetStatus = BudgetStatus.ACTIVE,
        startDateEpochMs: Long? = null,
        endDateEpochMs: Long? = null,
        notes: String? = null
    ) {
        val ws = requireWritableWorkspace(onError = onResult) ?: return
        val scale = CountryRegionCatalog.currencyScale(ws.currency)
        val limitMinor = FinoraDomainEngine.parseMajorToMinorUnits(limitInput, scale)
            ?: return onResult("Enter a valid positive budget limit.")
        val fp = "add_bud|${ws.id}|${name?.trim()?.lowercase().orEmpty()}|${category.trim().lowercase()}|$limitMinor|${period.trim().lowercase()}"
        if (!inFlightGuard.tryAcquire(fp)) {
            onResult("Already saving this budget.")
            return
        }
        val key = syncEngine.generateIdempotencyKey("bdg_create")
        syncEngine.enqueueMutation(ws.id, "workspaces/${ws.id}/budgets", "Create budget '${name?.trim()?.ifEmpty { null } ?: category.trim()}'", 1L, key)
        viewModelScope.launch {
            try {
                ledgerRepository.addBudget(
                    workspace = ws,
                    category = category,
                    limitMinor = limitMinor,
                    period = period,
                    idempotencyKey = key,
                    name = name,
                    status = status,
                    startDateEpochMs = startDateEpochMs,
                    endDateEpochMs = endDateEpochMs,
                    notes = notes
                ).fold(
                    onSuccess = {
                        syncEngine.markSynced(key)
                        postBanner("Budget created for ${name?.trim()?.ifEmpty { null } ?: category}.")
                        onResult(null)
                    },
                    onFailure = { err ->
                        val msg = friendlyFirestoreErrorMessage(err, "Could not create budget.")
                        syncEngine.markFailedRetryable(key, msg)
                        onResult(msg)
                    }
                )
            } finally {
                inFlightGuard.release(fp)
            }
        }
    }

    fun updateBudget(
        budget: BudgetDoc,
        category: String,
        limitInput: String,
        period: String,
        onResult: (String?) -> Unit,
        name: String? = budget.name,
        status: BudgetStatus = budget.resolvedStatus(),
        startDateEpochMs: Long? = budget.startDateEpochMs,
        endDateEpochMs: Long? = budget.endDateEpochMs,
        notes: String? = budget.notes
    ) {
        requireWritableWorkspace(targetWorkspaceId = budget.workspaceId, onError = onResult) ?: return
        val scale = CountryRegionCatalog.currencyScale(budget.currency)
        val limitMinor = FinoraDomainEngine.parseMajorToMinorUnits(limitInput, scale)
            ?: return onResult("Enter a valid positive budget limit.")
        viewModelScope.launch {
            ledgerRepository.updateBudget(
                budget = budget,
                category = category,
                limitMinor = limitMinor,
                period = period,
                name = name,
                status = status,
                startDateEpochMs = startDateEpochMs,
                endDateEpochMs = endDateEpochMs,
                notes = notes
            ).fold(
                onSuccess = { postBanner("Budget updated for ${name?.trim()?.ifEmpty { null } ?: category}."); onResult(null) },
                onFailure = { onResult(friendlyFirestoreErrorMessage(it, "Could not update budget.")) }
            )
        }
    }

    fun updateBudgetStatus(budget: BudgetDoc, status: BudgetStatus) {
        requireWritableWorkspace(targetWorkspaceId = budget.workspaceId) { postBanner(it, true) } ?: return
        viewModelScope.launch {
            ledgerRepository.updateBudget(
                budget = budget,
                category = budget.category,
                limitMinor = budget.limitMinor,
                period = budget.period,
                name = budget.name,
                status = status,
                startDateEpochMs = budget.startDateEpochMs,
                endDateEpochMs = budget.endDateEpochMs,
                notes = budget.notes
            ).fold(
                onSuccess = { postBanner("Budget '${budget.resolvedTitle()}' marked ${status.label}.") },
                onFailure = { postBanner(friendlyFirestoreErrorMessage(it, "Could not update budget status."), true) }
            )
        }
    }

    fun deleteBudget(budget: BudgetDoc) {
        requireWritableWorkspace(targetWorkspaceId = budget.workspaceId) { postBanner(it, true) } ?: return
        viewModelScope.launch {
            ledgerRepository.deleteBudget(budget.workspaceId, budget.id).fold(
                onSuccess = { postBanner("Budget deleted.") },
                onFailure = { postBanner(friendlyFirestoreErrorMessage(it, "Could not delete budget."), true) }
            )
        }
    }

    fun addSavingsGoal(name: String, targetInput: String, targetDate: String?, onResult: (String?) -> Unit) {
        val defaultCurrency = activeWorkspaceDoc.value?.currency ?: uiPreferences.value.primaryCurrency
        addSavingsGoalRich(
            input = RichGoalInput(
                name = name,
                targetInput = targetInput,
                currency = defaultCurrency,
                description = null,
                category = "Personal",
                targetDateLabel = targetDate,
                targetDateEpochMs = null,
                initialContributionInput = "",
                initialFundingMode = SavingsContributionMode.MANUAL,
                initialSourceAccount = null
            ),
            onResult = onResult
        )
    }

    fun addSavingsGoalRich(input: RichGoalInput, onResult: (String?) -> Unit) {
        val ws = requireWritableWorkspace(onError = onResult) ?: return
        val cleanName = input.name.trim()
        if (cleanName.isEmpty()) {
            onResult("Please enter a goal name.")
            return
        }
        val scale = CountryRegionCatalog.currencyScale(input.currency)
        val targetMinor = FinoraDomainEngine.parseMajorToMinorUnits(input.targetInput, scale)
            ?: return onResult("Enter a valid positive savings target.")
        val initMinor = if (input.initialContributionInput.isBlank()) 0L else {
            FinoraDomainEngine.parseMajorToMinorUnits(input.initialContributionInput, scale)
                ?: return onResult("Enter a valid non-negative initial contribution.")
        }
        if (initMinor > 0L && input.initialFundingMode == SavingsContributionMode.ACCOUNT_TRANSFER) {
            val acc = input.initialSourceAccount
            if (acc == null) {
                onResult("Select a ${input.currency} source account or use Manual Progress.")
                return
            }
            if (!acc.currency.equals(input.currency, ignoreCase = true)) {
                onResult("Source account currency (${acc.currency}) must match goal currency (${input.currency}).")
                return
            }
        }
        val tz = TimeZone.getTimeZone(uiPreferences.value.resolvedTimeZoneId())
        val parsedDateEpoch = input.targetDateEpochMs
            ?: input.targetDateLabel?.trim()?.takeIf { it.isNotEmpty() }?.let { raw ->
                FinoraSavingsEngine.parseStrictDateEpochMs(raw, tz)
            }
        val fp = "add_goal|${ws.id}|${cleanName.lowercase()}|$targetMinor|$initMinor"
        if (!inFlightGuard.tryAcquire(fp)) {
            onResult("Already saving this savings goal.")
            return
        }
        val nowMs = System.currentTimeMillis()
        val key = syncEngine.generateIdempotencyKey("goal_create")
        syncEngine.enqueueMutation(ws.id, "workspaces/${ws.id}/savingsGoals", "Create savings goal '$cleanName'", 1L, key)
        viewModelScope.launch {
            try {
                ledgerRepository.addSavingsGoal(
                    workspace = ws,
                    name = cleanName,
                    targetMinor = targetMinor,
                    targetDateLabel = input.targetDateLabel,
                    idempotencyKey = key,
                    currency = input.currency,
                    description = input.description,
                    category = input.category,
                    targetDateEpochMs = parsedDateEpoch,
                    initialContributionMinor = initMinor,
                    initialFundingMode = input.initialFundingMode,
                    initialSourceAccount = input.initialSourceAccount,
                    nowEpochMs = nowMs
                ).fold(
                    onSuccess = { goalId ->
                        syncEngine.markSynced(key)
                        val goalDoc = SavingsGoalDoc(
                            id = goalId,
                            workspaceId = ws.id,
                            createdByUid = currentUserId,
                            memberUids = ws.memberUids.ifEmpty { listOf(currentUserId) },
                            name = cleanName.take(80),
                            targetMinor = targetMinor,
                            savedMinor = initMinor,
                            currency = input.currency.trim().uppercase().take(3),
                            targetDateLabel = input.targetDateLabel?.trim()?.takeIf { it.isNotEmpty() }?.take(40),
                            targetDateEpochMs = parsedDateEpoch,
                            description = input.description?.trim()?.takeIf { it.isNotEmpty() }?.take(300),
                            category = input.category.trim().ifBlank { "Personal" }.take(40),
                            status = if (initMinor >= targetMinor) SavingsGoalStatus.COMPLETED.wireValue else SavingsGoalStatus.ACTIVE.wireValue,
                            createdEpochMs = nowMs,
                            idempotencyKey = key,
                            revision = 1L
                        )
                        upsertLocalGoalMeta(goalDoc)
                        if (initMinor > 0L) {
                            val initContribKey = "${key}_init"
                            upsertLocalContribution(
                                SavingsContributionDoc(
                                    id = "sc_${UUID.randomUUID().toString().replace("-", "").take(14)}",
                                    workspaceId = ws.id,
                                    createdByUid = currentUserId,
                                    memberUids = ws.memberUids.ifEmpty { listOf(currentUserId) },
                                    goalId = goalId,
                                    amountMinor = initMinor,
                                    currency = goalDoc.currency,
                                    fundingMode = input.initialFundingMode.wireValue,
                                    sourceAccountId = input.initialSourceAccount?.id,
                                    dateEpochMs = nowMs,
                                    note = "Initial contribution",
                                    isInitialContribution = true,
                                    idempotencyKey = initContribKey,
                                    revision = 1L
                                )
                            )
                        }
                        postBanner("Savings goal '$cleanName' created.")
                        onResult(null)
                    },
                    onFailure = { err ->
                        val msg = friendlyFirestoreErrorMessage(err, "Could not create savings goal.")
                        syncEngine.markFailedRetryable(key, msg)
                        onResult(msg)
                    }
                )
            } finally {
                inFlightGuard.release(fp)
            }
        }
    }

    fun contributeToSavingsGoal(goal: SavingsGoalDoc, amountInput: String, onResult: (String?) -> Unit) {
        addSavingsContributionRich(
            goal = goal,
            amountInput = amountInput,
            fundingMode = SavingsContributionMode.MANUAL,
            sourceAccount = null,
            dateEpochMs = System.currentTimeMillis(),
            note = null,
            onResult = onResult
        )
    }

    fun addSavingsContributionRich(
        goal: SavingsGoalDoc,
        amountInput: String,
        fundingMode: SavingsContributionMode,
        sourceAccount: AccountDoc?,
        dateEpochMs: Long,
        note: String?,
        onResult: (String?) -> Unit
    ) {
        val ws = requireWritableWorkspace(targetWorkspaceId = goal.workspaceId, onError = onResult) ?: return
        val scale = CountryRegionCatalog.currencyScale(goal.currency)
        val amountMinor = FinoraDomainEngine.parseMajorToMinorUnits(amountInput, scale)
            ?: return onResult("Enter a valid positive contribution amount.")
        if (fundingMode == SavingsContributionMode.ACCOUNT_TRANSFER) {
            if (sourceAccount == null) {
                onResult("Select a ${goal.currency} source account or use Manual Progress.")
                return
            }
            if (!sourceAccount.currency.equals(goal.currency, ignoreCase = true)) {
                onResult("Source account currency (${sourceAccount.currency}) must match goal currency (${goal.currency}).")
                return
            }
        }
        val fp = "contrib_goal|${goal.workspaceId}|${goal.id}|$amountMinor|${fundingMode.wireValue}|$dateEpochMs"
        if (!inFlightGuard.tryAcquire(fp)) {
            onResult("Contribution already in progress.")
            return
        }
        val key = syncEngine.generateIdempotencyKey("scontrib")
        syncEngine.enqueueMutation(
            ws.id,
            "workspaces/${ws.id}/savingsContributions",
            "Contribute to '${goal.name}'",
            goal.revision + 1L,
            key
        )
        viewModelScope.launch {
            try {
                ledgerRepository.addSavingsContributionRecord(
                    goal = goal,
                    amountMinor = amountMinor,
                    fundingMode = fundingMode,
                    sourceAccount = sourceAccount,
                    dateEpochMs = dateEpochMs,
                    note = note,
                    idempotencyKey = key
                ).fold(
                    onSuccess = { contribId ->
                        syncEngine.markSynced(key)
                        val nextSaved = Math.addExact(goal.savedMinor, amountMinor)
                        val nextStatus = when {
                            goal.resolvedStatus() == SavingsGoalStatus.ARCHIVED -> SavingsGoalStatus.ARCHIVED.wireValue
                            nextSaved >= goal.targetMinor -> SavingsGoalStatus.COMPLETED.wireValue
                            else -> SavingsGoalStatus.ACTIVE.wireValue
                        }
                        upsertLocalGoalMeta(
                            goal.copy(
                                savedMinor = nextSaved,
                                status = nextStatus,
                                revision = goal.revision + 1L
                            )
                        )
                        upsertLocalContribution(
                            SavingsContributionDoc(
                                id = contribId,
                                workspaceId = goal.workspaceId,
                                createdByUid = currentUserId,
                                memberUids = goal.memberUids.ifEmpty { listOf(currentUserId) },
                                goalId = goal.id,
                                amountMinor = amountMinor,
                                currency = goal.currency,
                                fundingMode = fundingMode.wireValue,
                                sourceAccountId = sourceAccount?.id,
                                dateEpochMs = dateEpochMs.coerceAtLeast(1L),
                                note = note?.trim()?.takeIf { it.isNotEmpty() }?.take(300),
                                isInitialContribution = false,
                                idempotencyKey = key,
                                revision = 1L
                            )
                        )
                        val banner = if (fundingMode == SavingsContributionMode.ACCOUNT_TRANSFER && sourceAccount != null) {
                            "Allocated to '${goal.name}' from ${sourceAccount.name}."
                        } else {
                            "Contribution added to '${goal.name}'."
                        }
                        postBanner(banner)
                        onResult(null)
                    },
                    onFailure = { err ->
                        val msg = friendlyFirestoreErrorMessage(err, "Could not update goal.")
                        syncEngine.markFailedRetryable(key, msg)
                        onResult(msg)
                    }
                )
            } finally {
                inFlightGuard.release(fp)
            }
        }
    }

    fun updateSavingsGoal(
        goal: SavingsGoalDoc,
        name: String,
        targetInput: String,
        targetDate: String?,
        onResult: (String?) -> Unit
    ) {
        updateSavingsGoalDetails(
            goal = goal,
            name = name,
            targetInput = targetInput,
            targetDateLabel = targetDate,
            description = goal.description,
            category = goal.category,
            targetDateEpochMs = goal.targetDateEpochMs,
            status = goal.resolvedStatus(),
            onResult = onResult
        )
    }

    fun updateSavingsGoalRich(goal: SavingsGoalDoc, input: RichGoalInput, onResult: (String?) -> Unit) {
        val tz = TimeZone.getTimeZone(uiPreferences.value.resolvedTimeZoneId())
        val parsedEpoch = input.targetDateEpochMs
            ?: input.targetDateLabel?.trim()?.takeIf { it.isNotEmpty() }?.let { raw ->
                FinoraSavingsEngine.parseStrictDateEpochMs(raw, tz)
            }
        updateSavingsGoalDetails(
            goal = goal,
            name = input.name,
            targetInput = input.targetInput,
            targetDateLabel = input.targetDateLabel,
            description = input.description,
            category = input.category,
            targetDateEpochMs = parsedEpoch,
            status = goal.resolvedStatus(),
            currency = input.currency,
            onResult = onResult
        )
    }

    fun updateSavingsGoalDetails(
        goal: SavingsGoalDoc,
        name: String,
        targetInput: String,
        targetDateLabel: String?,
        description: String?,
        category: String,
        targetDateEpochMs: Long?,
        status: SavingsGoalStatus,
        currency: String = goal.currency,
        onResult: (String?) -> Unit
    ) {
        requireWritableWorkspace(targetWorkspaceId = goal.workspaceId, onError = onResult) ?: return
        val scale = CountryRegionCatalog.currencyScale(currency)
        val targetMinor = FinoraDomainEngine.parseMajorToMinorUnits(targetInput, scale)
            ?: return onResult("Enter a valid positive savings target.")
        val cleanName = name.trim()
        if (cleanName.isEmpty()) return onResult("Please enter a goal name.")
        val fp = "upd_goal|${goal.workspaceId}|${goal.id}|${cleanName.lowercase()}|$targetMinor"
        if (!inFlightGuard.tryAcquire(fp)) {
            onResult("Saving goal update already in progress.")
            return
        }
        viewModelScope.launch {
            try {
                ledgerRepository.updateSavingsGoal(
                    goal = goal,
                    name = cleanName,
                    targetMinor = targetMinor,
                    targetDateLabel = targetDateLabel,
                    description = description,
                    category = category,
                    targetDateEpochMs = targetDateEpochMs,
                    status = status,
                    currency = currency
                ).fold(
                    onSuccess = {
                        upsertLocalGoalMeta(
                            goal.copy(
                                name = cleanName.take(80),
                                targetMinor = targetMinor,
                                currency = currency.trim().uppercase().take(3),
                                targetDateLabel = targetDateLabel?.trim()?.takeIf { it.isNotEmpty() }?.take(40),
                                targetDateEpochMs = targetDateEpochMs,
                                description = description?.trim()?.takeIf { it.isNotEmpty() }?.take(300),
                                category = category.trim().ifBlank { "Personal" }.take(40),
                                status = status.wireValue,
                                revision = goal.revision + 1L
                            )
                        )
                        postBanner("Savings goal '$cleanName' updated.")
                        onResult(null)
                    },
                    onFailure = { onResult(friendlyFirestoreErrorMessage(it, "Could not update goal.")) }
                )
            } finally {
                inFlightGuard.release(fp)
            }
        }
    }

    fun updateSavingsGoalStatus(goal: SavingsGoalDoc, status: SavingsGoalStatus) {
        requireWritableWorkspace(targetWorkspaceId = goal.workspaceId) { postBanner(it, true) } ?: return
        viewModelScope.launch {
            ledgerRepository.updateSavingsGoal(
                goal = goal,
                name = goal.name,
                targetMinor = goal.targetMinor,
                targetDateLabel = goal.targetDateLabel,
                description = goal.description,
                category = goal.category,
                targetDateEpochMs = goal.targetDateEpochMs,
                status = status,
                currency = goal.currency
            ).fold(
                onSuccess = {
                    upsertLocalGoalMeta(
                        goal.copy(status = status.wireValue, revision = goal.revision + 1L)
                    )
                    val label = when (status) {
                        SavingsGoalStatus.ACTIVE -> "resumed"
                        SavingsGoalStatus.PAUSED -> "paused"
                        SavingsGoalStatus.COMPLETED -> "marked completed"
                        SavingsGoalStatus.ARCHIVED -> "archived"
                    }
                    postBanner("'${goal.name}' $label.")
                },
                onFailure = { postBanner(friendlyFirestoreErrorMessage(it, "Could not update goal status."), true) }
            )
        }
    }

    fun deleteSavingsGoal(goal: SavingsGoalDoc) {
        requireWritableWorkspace(targetWorkspaceId = goal.workspaceId) { postBanner(it, true) } ?: return
        deletedGoalIds.value = deletedGoalIds.value + goal.id
        viewModelScope.launch {
            removeLocalGoalMeta(goal.id)
            ledgerRepository.deleteSavingsGoal(goal.workspaceId, goal.id).fold(
                onSuccess = { postBanner("Savings goal deleted.") },
                onFailure = { postBanner(friendlyFirestoreErrorMessage(it, "Could not delete goal."), true) }
            )
        }
    }

    fun addDebtOrBill(
        title: String,
        recordType: String,
        amountInput: String,
        dueDate: String?,
        onResult: (String?) -> Unit,
        dueEpochMs: Long? = null,
        contactId: String? = null,
        partyName: String? = null,
        notes: String? = null
    ) {
        val ws = requireWritableWorkspace(onError = onResult) ?: return
        val scale = CountryRegionCatalog.currencyScale(ws.currency)
        val amountMinor = FinoraDomainEngine.parseMajorToMinorUnits(amountInput, scale)
            ?: return onResult("Enter a valid positive amount.")
        val fp = "add_debt|${ws.id}|${title.trim().lowercase()}|$recordType|$amountMinor"
        if (!inFlightGuard.tryAcquire(fp)) {
            onResult("Already saving this bill or debt.")
            return
        }
        val key = syncEngine.generateIdempotencyKey("debt_create")
        syncEngine.enqueueMutation(ws.id, "workspaces/${ws.id}/debts", "Save record '${title.trim()}'", 1L, key)
        viewModelScope.launch {
            try {
                ledgerRepository.addDebtOrBill(
                    workspace = ws,
                    title = title,
                    recordType = recordType,
                    totalMinor = amountMinor,
                    dueDateLabel = dueDate,
                    idempotencyKey = key,
                    dueEpochMs = dueEpochMs,
                    contactId = contactId,
                    partyName = partyName,
                    notes = notes
                ).fold(
                    onSuccess = {
                        syncEngine.markSynced(key)
                        postBanner("'${title.trim()}' saved.")
                        onResult(null)
                    },
                    onFailure = { err ->
                        val msg = friendlyFirestoreErrorMessage(err, "Could not save record.")
                        syncEngine.markFailedRetryable(key, msg)
                        onResult(msg)
                    }
                )
            } finally {
                inFlightGuard.release(fp)
            }
        }
    }

    fun recordDebtOrBillPayment(
        record: DebtOrBillDoc,
        amountInput: String,
        onResult: (String?) -> Unit,
        settlementIdempotencyKey: String = syncEngine.generateIdempotencyKey("dbt_pay")
    ) {
        requireWritableWorkspace(targetWorkspaceId = record.workspaceId, onError = onResult) ?: return
        val scale = CountryRegionCatalog.currencyScale(record.currency)
        val paymentMinor = FinoraDomainEngine.parseMajorToMinorUnits(amountInput, scale)
            ?: return onResult("Enter a valid positive payment amount.")
        val fp = "pay_debt|${record.workspaceId}|${record.id}|$paymentMinor"
        if (!inFlightGuard.tryAcquire(fp)) {
            onResult("Payment submission already in progress.")
            return
        }
        viewModelScope.launch {
            try {
                ledgerRepository.recordDebtOrBillPayment(record, paymentMinor, settlementIdempotencyKey).fold(
                    onSuccess = { postBanner("Payment recorded for '${record.title}'."); onResult(null) },
                    onFailure = { onResult(friendlyFirestoreErrorMessage(it, "Could not record payment.")) }
                )
            } finally {
                inFlightGuard.release(fp)
            }
        }
    }

    fun markDebtOrBillPaid(record: DebtOrBillDoc) {
        requireWritableWorkspace(targetWorkspaceId = record.workspaceId) { postBanner(it, true) } ?: return
        viewModelScope.launch {
            ledgerRepository.markDebtOrBillPaid(record).fold(
                onSuccess = { postBanner("'${record.title}' marked as paid.") },
                onFailure = { postBanner(friendlyFirestoreErrorMessage(it, "Could not update record."), true) }
            )
        }
    }

    fun deleteDebtOrBill(record: DebtOrBillDoc) {
        requireWritableWorkspace(targetWorkspaceId = record.workspaceId) { postBanner(it, true) } ?: return
        viewModelScope.launch {
            ledgerRepository.deleteDebtOrBill(record.workspaceId, record.id).fold(
                onSuccess = { postBanner("Record deleted.") },
                onFailure = { postBanner(friendlyFirestoreErrorMessage(it, "Could not delete record."), true) }
            )
        }
    }

    // --- Optional Manual Recurring Payment Tracker (No Auto-Debit / No Duplicate Tx) ---

    fun addRecurringPayment(
        name: String,
        amountInput: String,
        category: String,
        frequency: RecurringFrequency,
        nextDueEpochMs: Long,
        reminderEnabled: Boolean,
        notes: String?,
        onResult: (String?) -> Unit
    ) {
        val ws = requireWritableWorkspace(onError = onResult) ?: return
        val cleanName = name.trim()
        if (cleanName.isEmpty()) {
            onResult("Please enter a payment name.")
            return
        }
        val scale = CountryRegionCatalog.currencyScale(ws.currency)
        val amountMinor = FinoraDomainEngine.parseMajorToMinorUnits(amountInput, scale)
            ?: return onResult("Enter a valid positive amount.")
        if (amountMinor <= 0L) return onResult("Amount must be greater than zero.")
        val safeDue = nextDueEpochMs.coerceAtLeast(System.currentTimeMillis() - 86_400_000L)
        val paymentId = "rec_${UUID.randomUUID().toString().replace("-", "").take(14)}"
        val key = syncEngine.generateIdempotencyKey("rec_create")
        val doc = RecurringPaymentDoc(
            id = paymentId,
            workspaceId = ws.id,
            createdByUid = currentUserId,
            memberUids = ws.memberUids.ifEmpty { listOf(currentUserId) },
            name = cleanName.take(100),
            amountMinor = amountMinor,
            currency = ws.currency,
            category = category.trim().ifBlank { "Subscriptions" }.take(60),
            frequency = frequency.wireValue,
            nextDueEpochMs = safeDue,
            reminderEnabled = reminderEnabled,
            active = true,
            notes = notes?.trim()?.takeIf { it.isNotEmpty() }?.take(240),
            idempotencyKey = key,
            revision = 1L
        )
        viewModelScope.launch {
            upsertLocalRecurringPayment(doc)
            ledgerRepository.addRecurringPayment(
                workspace = ws,
                paymentId = paymentId,
                name = doc.name,
                amountMinor = doc.amountMinor,
                category = doc.category,
                frequency = frequency,
                nextDueEpochMs = doc.nextDueEpochMs,
                reminderEnabled = doc.reminderEnabled,
                notes = doc.notes,
                idempotencyKey = key
            )
            postBanner("Recurring reminder '${doc.name}' added.")
            onResult(null)
        }
    }

    fun updateRecurringPayment(
        payment: RecurringPaymentDoc,
        name: String,
        amountInput: String,
        category: String,
        frequency: RecurringFrequency,
        nextDueEpochMs: Long,
        reminderEnabled: Boolean,
        active: Boolean,
        notes: String?,
        onResult: (String?) -> Unit
    ) {
        val ws = requireWritableWorkspace(targetWorkspaceId = payment.workspaceId, onError = onResult) ?: return
        val cleanName = name.trim()
        if (cleanName.isEmpty()) {
            onResult("Please enter a payment name.")
            return
        }
        val scale = CountryRegionCatalog.currencyScale(ws.currency)
        val amountMinor = FinoraDomainEngine.parseMajorToMinorUnits(amountInput, scale)
            ?: return onResult("Enter a valid positive amount.")
        val updated = payment.copy(
            name = cleanName.take(100),
            amountMinor = amountMinor,
            category = category.trim().ifBlank { "Subscriptions" }.take(60),
            frequency = frequency.wireValue,
            nextDueEpochMs = nextDueEpochMs.coerceAtLeast(1L),
            reminderEnabled = reminderEnabled,
            active = active,
            notes = notes?.trim()?.takeIf { it.isNotEmpty() }?.take(240),
            revision = payment.revision + 1L
        )
        viewModelScope.launch {
            upsertLocalRecurringPayment(updated)
            ledgerRepository.updateRecurringPayment(
                payment = payment,
                name = updated.name,
                amountMinor = updated.amountMinor,
                category = updated.category,
                frequency = frequency,
                nextDueEpochMs = updated.nextDueEpochMs,
                reminderEnabled = updated.reminderEnabled,
                active = updated.active,
                notes = updated.notes
            )
            postBanner("Updated '${updated.name}'.")
            onResult(null)
        }
    }

    fun toggleRecurringPaymentActive(payment: RecurringPaymentDoc) {
        requireWritableWorkspace(targetWorkspaceId = payment.workspaceId) { postBanner(it, true) } ?: return
        val nextActive = !payment.active
        val updated = payment.copy(active = nextActive, revision = payment.revision + 1L)
        viewModelScope.launch {
            upsertLocalRecurringPayment(updated)
            ledgerRepository.updateRecurringPayment(
                payment = payment,
                name = updated.name,
                amountMinor = updated.amountMinor,
                category = updated.category,
                frequency = updated.resolvedFrequency(),
                nextDueEpochMs = updated.nextDueEpochMs,
                reminderEnabled = updated.reminderEnabled,
                active = nextActive,
                notes = updated.notes
            )
            postBanner(if (nextActive) "Resumed '${payment.name}'." else "Paused '${payment.name}'.")
        }
    }

    fun deleteRecurringPayment(payment: RecurringPaymentDoc) {
        requireWritableWorkspace(targetWorkspaceId = payment.workspaceId) { postBanner(it, true) } ?: return
        deletedRecurringIds.value = deletedRecurringIds.value + payment.id
        viewModelScope.launch {
            removeLocalRecurringPayment(payment.id)
            ledgerRepository.deleteRecurringPayment(payment.workspaceId, payment.id)
            postBanner("Removed recurring schedule '${payment.name}'.")
        }
    }

    fun triggerRecurringReminder(payment: RecurringPaymentDoc) {
        if (!payment.reminderEnabled) {
            postBanner("Enable reminders on '${payment.name}' to schedule alerts.", true)
            return
        }
        val prefs = uiPreferences.value
        val formattedDate = FinoraDomainEngine.formatDateWithPattern(
            epochMs = payment.nextDueEpochMs,
            pattern = prefs.dateFormatPattern,
            timeZoneId = prefs.resolvedTimeZoneId()
        )
        val formattedAmt = com.example.core.money.MoneyAmount(
            minorUnits = payment.amountMinor,
            currencyCode = payment.currency
        ).formatWithConfig(
            grouping = prefs.digitGrouping,
            placement = prefs.currencyPlacement,
            precisionOverride = CountryRegionCatalog.currencyScale(payment.currency)
        )
        createReminderNotification(
            category = NotificationCategory.BILL_DUE_REMINDERS,
            title = "Upcoming Recurring Payment: ${payment.name}",
            message = "$formattedAmt (${payment.resolvedFrequency().label}) due $formattedDate."
        )
    }

    // --- Financial Calendar Reminders & Recurring Mark-Paid ---

    fun saveFinancialReminder(draft: ReminderDraft, onResult: (String?) -> Unit) {
        val ws = requireWritableWorkspace(onError = onResult) ?: return
        val cleanTitle = draft.title.trim().take(120)
        if (cleanTitle.isEmpty()) {
            onResult("Please enter a reminder title.")
            return
        }
        if (draft.dueEpochMs <= 0L) {
            onResult("Select a valid reminder date.")
            return
        }
        val existingList = (financialRemindersState.value as? CloudUiState.Success)?.data.orEmpty()
        val existing = draft.id?.let { id -> existingList.firstOrNull { it.id == id } }
        val reminderId = existing?.id ?: "rem_${UUID.randomUUID().toString().replace("-", "").take(14)}"
        val key = existing?.idempotencyKey?.ifBlank { null } ?: syncEngine.generateIdempotencyKey("rem_create")
        val doc = FinancialReminderDoc(
            id = reminderId,
            workspaceId = ws.id,
            createdByUid = existing?.createdByUid ?: currentUserId,
            memberUids = existing?.memberUids?.ifEmpty { listOf(currentUserId) } ?: ws.memberUids.ifEmpty { listOf(currentUserId) },
            title = cleanTitle,
            notes = draft.notes?.trim()?.takeIf { it.isNotEmpty() }?.take(300),
            dueEpochMs = draft.dueEpochMs,
            leadMinutes = draft.leadMinutes.coerceIn(0L, 43_200L),
            enabled = draft.enabled,
            completed = draft.completed,
            linkedEntityType = existing?.linkedEntityType,
            linkedEntityId = existing?.linkedEntityId,
            idempotencyKey = key,
            revision = (existing?.revision ?: 0L) + 1L
        )
        viewModelScope.launch {
            upsertLocalReminder(doc)
            if (existing != null) {
                ledgerRepository.updateFinancialReminder(doc)
            } else {
                ledgerRepository.addFinancialReminder(doc)
            }
            postBanner(if (existing != null) "Reminder updated." else "Reminder saved to Financial Calendar.")
            onResult(null)
        }
    }

    fun deleteFinancialReminder(reminder: FinancialReminderDoc) {
        requireWritableWorkspace(targetWorkspaceId = reminder.workspaceId) { postBanner(it, true) } ?: return
        deletedReminderIds.value = deletedReminderIds.value + reminder.id
        viewModelScope.launch {
            removeLocalReminder(reminder.id)
            ledgerRepository.deleteFinancialReminder(reminder.workspaceId, reminder.id)
            postBanner("Reminder deleted.")
        }
    }

    fun markRecurringPaymentPaid(
        payment: RecurringPaymentDoc,
        account: AccountDoc?,
        onResult: (String?) -> Unit
    ) {
        val ws = requireWritableWorkspace(targetWorkspaceId = payment.workspaceId, onError = onResult) ?: return
        val tz = TimeZone.getTimeZone(uiPreferences.value.resolvedTimeZoneId())
        val occKey = FinoraCalendarEngine.recurringOccurrenceKey(payment.id, payment.nextDueEpochMs, tz)
        val existingTxs = (transactionsState.value as? CloudUiState.Success)?.data.orEmpty()
        if (
            payment.lastPaidOccurrenceKey == occKey ||
            existingTxs.any { it.recurringPaymentId == payment.id && it.recurringOccurrenceKey == occKey }
        ) {
            onResult("This scheduled occurrence has already been marked paid.")
            return
        }
        if (account != null && !account.currency.equals(payment.currency, ignoreCase = true)) {
            onResult("Account currency (${account.currency}) must match recurring payment (${payment.currency}).")
            return
        }
        val fp = "rec_paid|${payment.id}|$occKey"
        if (!inFlightGuard.tryAcquire(fp)) {
            onResult("Already recording payment...")
            return
        }
        viewModelScope.launch {
            try {
                val paidKeysRaw = preferencesStore.jsonCacheFlowForUser("paid_recurring_keys", currentUserId).first()
                val paidKeys = paidKeysRaw.split(",").filter { it.isNotBlank() }.toMutableSet()
                if (occKey in paidKeys) {
                    onResult("This scheduled occurrence has already been marked paid.")
                    return@launch
                }
                if (account != null) {
                    val txKey = syncEngine.generateIdempotencyKey("rec_tx_$occKey")
                    val txRes = ledgerRepository.addTransactionWithBalanceUpdate(
                        workspace = ws,
                        kind = TransactionKind.EXPENSE,
                        title = payment.name,
                        category = payment.category,
                        fromAccount = account,
                        toAccount = null,
                        amountMinor = payment.amountMinor,
                        notes = "Recurring ${payment.resolvedFrequency().label} payment",
                        recurring = true,
                        idempotencyKey = txKey,
                        recurringPaymentId = payment.id,
                        recurringOccurrenceKey = occKey
                    )
                    if (txRes.isFailure) {
                        onResult(friendlyFirestoreErrorMessage(txRes.exceptionOrNull()!!, "Could not record recurring expense."))
                        return@launch
                    }
                }
                paidKeys.add(occKey)
                preferencesStore.saveJsonCacheForUser("paid_recurring_keys", currentUserId, paidKeys.toList().takeLast(200).joinToString(","))

                val nextDue = FinoraDomainEngine.computeNextRecurringDueEpochMs(
                    currentDueEpochMs = payment.nextDueEpochMs,
                    frequency = payment.frequency,
                    timeZone = tz
                )
                val paidNow = System.currentTimeMillis()
                val updated = payment.copy(
                    nextDueEpochMs = nextDue,
                    lastPaidOccurrenceKey = occKey,
                    lastPaidEpochMs = paidNow,
                    revision = payment.revision + 1L
                )
                upsertLocalRecurringPayment(updated)
                ledgerRepository.updateRecurringPayment(
                    payment = payment,
                    name = updated.name,
                    amountMinor = updated.amountMinor,
                    category = updated.category,
                    frequency = updated.resolvedFrequency(),
                    nextDueEpochMs = nextDue,
                    reminderEnabled = updated.reminderEnabled,
                    active = updated.active,
                    notes = updated.notes,
                    lastPaidOccurrenceKey = occKey,
                    lastPaidEpochMs = paidNow
                )
                postBanner(
                    if (account != null) "Marked '${payment.name}' paid and deducted from ${account.name}."
                    else "Marked '${payment.name}' paid and advanced schedule."
                )
                onResult(null)
            } finally {
                inFlightGuard.release(fp)
            }
        }
    }

    private suspend fun upsertLocalRecurringPayment(doc: RecurringPaymentDoc) {
        val currentJson = preferencesStore.recurringPaymentsJsonFlowForUser(currentUserId).first()
        val list = decodeRecurringPaymentsJson(currentJson).filterNot { it.id == doc.id } + doc
        preferencesStore.saveRecurringPaymentsJsonForUser(currentUserId, encodeRecurringPaymentsJson(list))
    }

    private suspend fun removeLocalRecurringPayment(paymentId: String) {
        val currentJson = preferencesStore.recurringPaymentsJsonFlowForUser(currentUserId).first()
        val list = decodeRecurringPaymentsJson(currentJson).filterNot { it.id == paymentId }
        preferencesStore.saveRecurringPaymentsJsonForUser(currentUserId, encodeRecurringPaymentsJson(list))
    }

    private fun encodeRecurringPaymentsJson(list: List<RecurringPaymentDoc>): String {
        val arr = JSONArray()
        list.forEach { p ->
            arr.put(
                JSONObject().apply {
                    put("id", p.id)
                    put("workspaceId", p.workspaceId)
                    put("createdByUid", p.createdByUid)
                    put("name", p.name)
                    put("amountMinor", p.amountMinor)
                    put("currency", p.currency)
                    put("category", p.category)
                    put("frequency", p.frequency)
                    put("nextDueEpochMs", p.nextDueEpochMs)
                    put("reminderEnabled", p.reminderEnabled)
                    put("active", p.active)
                    put("notes", p.notes ?: "")
                    put("lastPaidOccurrenceKey", p.lastPaidOccurrenceKey ?: "")
                    put("lastPaidEpochMs", p.lastPaidEpochMs ?: 0L)
                    put("idempotencyKey", p.idempotencyKey)
                    put("revision", p.revision)
                }
            )
        }
        return arr.toString()
    }

    private fun decodeRecurringPaymentsJson(raw: String): List<RecurringPaymentDoc> {
        if (raw.isBlank()) return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val paidEpoch = o.optLong("lastPaidEpochMs", 0L).takeIf { it > 0L }
                    add(
                        RecurringPaymentDoc(
                            id = o.optString("id"),
                            workspaceId = o.optString("workspaceId"),
                            createdByUid = o.optString("createdByUid"),
                            memberUids = listOf(currentUserId),
                            name = o.optString("name"),
                            amountMinor = o.optLong("amountMinor"),
                            currency = o.optString("currency", "INR"),
                            category = o.optString("category", "Subscriptions"),
                            frequency = o.optString("frequency", "MONTHLY"),
                            nextDueEpochMs = o.optLong("nextDueEpochMs"),
                            reminderEnabled = o.optBoolean("reminderEnabled", true),
                            active = o.optBoolean("active", true),
                            notes = o.optString("notes").takeIf { it.isNotBlank() },
                            lastPaidOccurrenceKey = o.optString("lastPaidOccurrenceKey").takeIf { it.isNotBlank() },
                            lastPaidEpochMs = paidEpoch,
                            idempotencyKey = o.optString("idempotencyKey"),
                            revision = o.optLong("revision", 1L)
                        )
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    private suspend fun upsertLocalGoalMeta(doc: SavingsGoalDoc) {
        val raw = preferencesStore.jsonCacheFlowForUser("savings_goal_meta", currentUserId).first()
        val list = decodeGoalMetaJson(raw).filterNot { it.id == doc.id } + doc
        val arr = JSONArray()
        list.forEach { g ->
            arr.put(
                JSONObject().apply {
                    put("id", g.id)
                    put("workspaceId", g.workspaceId)
                    put("createdByUid", g.createdByUid)
                    put("name", g.name)
                    put("targetMinor", g.targetMinor)
                    put("savedMinor", g.savedMinor)
                    put("currency", g.currency)
                    put("targetDateLabel", g.targetDateLabel ?: "")
                    put("targetDateEpochMs", g.targetDateEpochMs ?: 0L)
                    put("description", g.description ?: "")
                    put("category", g.category)
                    put("status", g.status)
                    put("createdEpochMs", g.createdEpochMs)
                    put("idempotencyKey", g.idempotencyKey)
                    put("revision", g.revision)
                }
            )
        }
        preferencesStore.saveJsonCacheForUser("savings_goal_meta", currentUserId, arr.toString())
    }

    private suspend fun removeLocalGoalMeta(goalId: String) {
        val raw = preferencesStore.jsonCacheFlowForUser("savings_goal_meta", currentUserId).first()
        val list = decodeGoalMetaJson(raw).filterNot { it.id == goalId }
        val arr = JSONArray()
        list.forEach { g ->
            arr.put(
                JSONObject().apply {
                    put("id", g.id)
                    put("workspaceId", g.workspaceId)
                    put("createdByUid", g.createdByUid)
                    put("name", g.name)
                    put("targetMinor", g.targetMinor)
                    put("savedMinor", g.savedMinor)
                    put("currency", g.currency)
                    put("targetDateLabel", g.targetDateLabel ?: "")
                    put("targetDateEpochMs", g.targetDateEpochMs ?: 0L)
                    put("description", g.description ?: "")
                    put("category", g.category)
                    put("status", g.status)
                    put("createdEpochMs", g.createdEpochMs)
                    put("idempotencyKey", g.idempotencyKey)
                    put("revision", g.revision)
                }
            )
        }
        preferencesStore.saveJsonCacheForUser("savings_goal_meta", currentUserId, arr.toString())
    }

    private fun decodeGoalMetaJson(raw: String): List<SavingsGoalDoc> {
        if (raw.isBlank()) return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    add(
                        SavingsGoalDoc(
                            id = o.optString("id"),
                            workspaceId = o.optString("workspaceId"),
                            createdByUid = o.optString("createdByUid"),
                            memberUids = listOf(currentUserId),
                            name = o.optString("name"),
                            targetMinor = o.optLong("targetMinor"),
                            savedMinor = o.optLong("savedMinor"),
                            currency = o.optString("currency", "INR"),
                            targetDateLabel = o.optString("targetDateLabel").takeIf { it.isNotBlank() },
                            targetDateEpochMs = o.optLong("targetDateEpochMs", 0L).takeIf { it > 0L },
                            description = o.optString("description").takeIf { it.isNotBlank() },
                            category = o.optString("category", "Personal"),
                            status = o.optString("status", "ACTIVE").ifBlank { "ACTIVE" },
                            createdEpochMs = o.optLong("createdEpochMs", 0L),
                            idempotencyKey = o.optString("idempotencyKey"),
                            revision = o.optLong("revision", 1L)
                        )
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    private suspend fun upsertLocalContribution(doc: SavingsContributionDoc) {
        val raw = preferencesStore.jsonCacheFlowForUser("savings_contributions", currentUserId).first()
        val list = FinoraSavingsEngine.deduplicateContributions(decodeContributionsJson(raw) + doc)
        val arr = JSONArray()
        list.forEach { c ->
            arr.put(
                JSONObject().apply {
                    put("id", c.id)
                    put("workspaceId", c.workspaceId)
                    put("createdByUid", c.createdByUid)
                    put("goalId", c.goalId)
                    put("amountMinor", c.amountMinor)
                    put("currency", c.currency)
                    put("fundingMode", c.fundingMode)
                    put("sourceAccountId", c.sourceAccountId ?: "")
                    put("dateEpochMs", c.dateEpochMs)
                    put("note", c.note ?: "")
                    put("isInitialContribution", c.isInitialContribution)
                    put("idempotencyKey", c.idempotencyKey)
                    put("revision", c.revision)
                }
            )
        }
        preferencesStore.saveJsonCacheForUser("savings_contributions", currentUserId, arr.toString())
    }

    private fun decodeContributionsJson(raw: String): List<SavingsContributionDoc> {
        if (raw.isBlank()) return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    add(
                        SavingsContributionDoc(
                            id = o.optString("id"),
                            workspaceId = o.optString("workspaceId"),
                            createdByUid = o.optString("createdByUid"),
                            memberUids = listOf(currentUserId),
                            goalId = o.optString("goalId"),
                            amountMinor = o.optLong("amountMinor"),
                            currency = o.optString("currency", "INR"),
                            fundingMode = o.optString("fundingMode", SavingsContributionMode.MANUAL.wireValue),
                            sourceAccountId = o.optString("sourceAccountId").takeIf { it.isNotBlank() },
                            dateEpochMs = o.optLong("dateEpochMs"),
                            note = o.optString("note").takeIf { it.isNotBlank() },
                            isInitialContribution = o.optBoolean("isInitialContribution", false),
                            idempotencyKey = o.optString("idempotencyKey"),
                            revision = o.optLong("revision", 1L)
                        )
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    private suspend fun upsertLocalReminder(doc: FinancialReminderDoc) {
        val raw = preferencesStore.jsonCacheFlowForUser("financial_reminders", currentUserId).first()
        val list = decodeRemindersJson(raw).filterNot { it.id == doc.id } + doc
        saveRemindersJson(list)
    }

    private suspend fun removeLocalReminder(reminderId: String) {
        val raw = preferencesStore.jsonCacheFlowForUser("financial_reminders", currentUserId).first()
        val list = decodeRemindersJson(raw).filterNot { it.id == reminderId }
        saveRemindersJson(list)
    }

    private suspend fun saveRemindersJson(list: List<FinancialReminderDoc>) {
        val arr = JSONArray()
        list.forEach { r ->
            arr.put(
                JSONObject().apply {
                    put("id", r.id)
                    put("workspaceId", r.workspaceId)
                    put("createdByUid", r.createdByUid)
                    put("title", r.title)
                    put("notes", r.notes ?: "")
                    put("dueEpochMs", r.dueEpochMs)
                    put("leadMinutes", r.leadMinutes)
                    put("enabled", r.enabled)
                    put("completed", r.completed)
                    put("linkedEntityType", r.linkedEntityType ?: "")
                    put("linkedEntityId", r.linkedEntityId ?: "")
                    put("idempotencyKey", r.idempotencyKey)
                    put("revision", r.revision)
                }
            )
        }
        preferencesStore.saveJsonCacheForUser("financial_reminders", currentUserId, arr.toString())
    }

    private fun decodeRemindersJson(raw: String): List<FinancialReminderDoc> {
        if (raw.isBlank()) return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    add(
                        FinancialReminderDoc(
                            id = o.optString("id"),
                            workspaceId = o.optString("workspaceId"),
                            createdByUid = o.optString("createdByUid"),
                            memberUids = listOf(currentUserId),
                            title = o.optString("title"),
                            notes = o.optString("notes").takeIf { it.isNotBlank() },
                            dueEpochMs = o.optLong("dueEpochMs"),
                            leadMinutes = o.optLong("leadMinutes", 60L),
                            enabled = o.optBoolean("enabled", true),
                            completed = o.optBoolean("completed", false),
                            linkedEntityType = o.optString("linkedEntityType").takeIf { it.isNotBlank() },
                            linkedEntityId = o.optString("linkedEntityId").takeIf { it.isNotBlank() },
                            idempotencyKey = o.optString("idempotencyKey"),
                            revision = o.optLong("revision", 1L)
                        )
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    // --- Contacts & Digital Udhar Khata ---

    fun confirmWorkspaceContact(
        fullName: String,
        phoneNumber: String,
        notes: String?,
        importSource: ContactImportSource,
        relationship: ContactRelationship = ContactRelationship.OTHER,
        onResult: (String?) -> Unit
    ) {
        addCustomerAndReturnId(
            fullName = fullName,
            phoneNumber = phoneNumber,
            notes = notes,
            importSource = importSource,
            relationship = relationship
        ) { _, err ->
            onResult(err)
        }
    }

    /**
     * Customer-First Khata workflow: registers an independent customer/party with a stable
     * unique document ID, validates name & mobile number, prevents normalized phone duplicates,
     * requires zero opening financial transaction, and returns the created contactId so the UI
     * can open that customer's profile & ledger immediately.
     */
    fun addCustomerAndReturnId(
        fullName: String,
        phoneNumber: String,
        notes: String?,
        importSource: ContactImportSource,
        relationship: ContactRelationship = ContactRelationship.CUSTOMER,
        onResult: (createdContactId: String?, error: String?) -> Unit
    ) {
        val workspace = requireWritableWorkspace(onError = { onResult(null, it) }) ?: return
        val cleanName = fullName.trim()
        val normalizedPhone = FinoraDomainEngine.normalizePhoneNumber(phoneNumber)
        if (cleanName.length < 2 || !FinoraDomainEngine.isValidPhoneNumber(normalizedPhone)) {
            onResult(null, "Please enter a valid full name (at least 2 characters) and mobile number (7–15 digits).")
            return
        }
        val currentContacts = (activeContactsState.value as? CloudUiState.Success)?.data.orEmpty()
        val candidateKey = FinoraDomainEngine.phoneDigitsMatchKey(normalizedPhone)
        val duplicate = currentContacts.firstOrNull {
            FinoraDomainEngine.phoneDigitsMatchKey(it.phoneNumber) == candidateKey
        }
        if (duplicate != null) {
            onResult(
                null,
                "Duplicate prevented: '${duplicate.fullName}' already uses $normalizedPhone in '${workspace.name}'."
            )
            return
        }
        val fp = "add_ct|${workspace.id}|$normalizedPhone"
        if (!inFlightGuard.tryAcquire(fp)) {
            onResult(null, "Already saving this customer.")
            return
        }
        val idempotencyKey = syncEngine.generateIdempotencyKey("khata_ct")
        syncEngine.enqueueMutation(
            workspace.id,
            "workspaces/${workspace.id}/contacts",
            "Save customer '$cleanName'",
            1L,
            idempotencyKey
        )
        viewModelScope.launch {
            try {
                repository.addWorkspaceContact(
                    workspace = workspace,
                    fullName = cleanName,
                    phoneNumber = normalizedPhone,
                    notes = notes,
                    relationship = relationship,
                    importSource = importSource,
                    idempotencyKey = idempotencyKey
                ).fold(
                    onSuccess = { contactId ->
                        syncEngine.markSynced(idempotencyKey)
                        postBanner("Customer '$cleanName' saved to ${workspace.name}.")
                        onResult(contactId, null)
                    },
                    onFailure = { err ->
                        val message = friendlyFirestoreErrorMessage(err, "Could not save customer.")
                        syncEngine.markFailedRetryable(idempotencyKey, message)
                        onResult(null, message)
                    }
                )
            } finally {
                inFlightGuard.release(fp)
            }
        }
    }

    fun updateWorkspaceContact(
        contact: WorkspaceContactDoc,
        fullName: String,
        phoneNumber: String,
        notes: String?,
        relationship: ContactRelationship,
        onResult: (String?) -> Unit
    ) {
        requireWritableWorkspace(targetWorkspaceId = contact.workspaceId, onError = onResult) ?: return
        val key = syncEngine.generateIdempotencyKey("khata_ct_upd")
        viewModelScope.launch {
            repository.updateWorkspaceContact(contact, fullName, phoneNumber, notes, relationship, key).fold(
                onSuccess = { postBanner("Contact updated."); onResult(null) },
                onFailure = { onResult(friendlyFirestoreErrorMessage(it, "Could not update contact.")) }
            )
        }
    }

    fun deleteWorkspaceContact(contact: WorkspaceContactDoc) {
        val wsId = contact.workspaceId.ifBlank { activeWorkspaceDoc.value?.id.orEmpty() }
        if (wsId.isBlank() || contact.id.isBlank()) return
        requireWritableWorkspace(targetWorkspaceId = wsId) { postBanner(it, true) } ?: return
        val fp = "del_ct|$wsId|${contact.id}"
        if (!inFlightGuard.tryAcquire(fp)) return
        val key = syncEngine.generateIdempotencyKey("khata_del")
        syncEngine.enqueueMutation(wsId, "workspaces/$wsId/contacts/${contact.id}", "Delete contact '${contact.fullName}'", contact.revision, key)
        viewModelScope.launch {
            try {
                repository.deleteWorkspaceContact(wsId, contact.id).fold(
                    onSuccess = {
                        syncEngine.markSynced(key)
                        postBanner("Contact '${contact.fullName}' removed.")
                    },
                    onFailure = { err ->
                        val msg = friendlyFirestoreErrorMessage(err, "Could not delete contact.")
                        syncEngine.markFailedRetryable(key, msg)
                        postBanner(msg, true)
                    }
                )
            } finally {
                inFlightGuard.release(fp)
            }
        }
    }

    fun addKhataEntry(
        contactId: String,
        direction: KhataDirection,
        amountInput: String,
        note: String?,
        dateEpochMs: Long = System.currentTimeMillis(),
        onResult: (String?) -> Unit
    ) {
        val ws = requireWritableWorkspace(onError = onResult) ?: return
        val scale = CountryRegionCatalog.currencyScale(ws.currency)
        val amountMinor = FinoraDomainEngine.parseMajorToMinorUnits(amountInput, scale)
            ?: return onResult("Enter a valid positive amount.")
        val fp = "add_khata|${ws.id}|$contactId|${direction.wireValue}|$amountMinor|$dateEpochMs"
        if (!inFlightGuard.tryAcquire(fp)) {
            onResult("Khata entry submission already in progress.")
            return
        }
        val key = syncEngine.generateIdempotencyKey("kht_${direction.wireValue.lowercase()}")
        syncEngine.enqueueMutation(ws.id, "workspaces/${ws.id}/khataEntries", "Khata ${direction.label}", 1L, key)
        viewModelScope.launch {
            try {
                ledgerRepository.addKhataEntry(ws, contactId, direction, amountMinor, note, key, dateEpochMs).fold(
                    onSuccess = {
                        syncEngine.markSynced(key)
                        postBanner("${direction.label} entry recorded.")
                        onResult(null)
                    },
                    onFailure = { err ->
                        val msg = friendlyFirestoreErrorMessage(err, "Could not save Khata entry.")
                        syncEngine.markFailedRetryable(key, msg)
                        onResult(msg)
                    }
                )
            } finally {
                inFlightGuard.release(fp)
            }
        }
    }

    /**
     * Guided 5-step Digital Khata save flow:
     * - If an existing party is selected OR matches an existing party's normalized phone number,
     *   appends the entry directly to that party's ledger (preventing duplicate parties).
     * - Otherwise atomically creates the new party AND their opening ledger entry in one WriteBatch.
     */
    fun saveGuidedKhataPersonAndEntry(
        existingContactId: String?,
        personName: String,
        personPhone: String,
        relationship: ContactRelationship,
        importSource: ContactImportSource,
        direction: KhataDirection,
        amountInput: String,
        note: String?,
        dateEpochMs: Long = System.currentTimeMillis(),
        onResult: (createdContactId: String?, error: String?) -> Unit
    ) {
        val ws = requireWritableWorkspace(onError = { onResult(null, it) }) ?: return
        val scale = CountryRegionCatalog.currencyScale(ws.currency)
        val amountMinor = FinoraDomainEngine.parseMajorToMinorUnits(amountInput, scale)
            ?: return onResult(null, "Enter a valid positive amount.")

        val currentContacts = (activeContactsState.value as? CloudUiState.Success)?.data.orEmpty()
        val normalizedPhone = FinoraDomainEngine.normalizePhoneNumber(personPhone)
        val candidateKey = FinoraDomainEngine.phoneDigitsMatchKey(normalizedPhone)
        val matchedContact = existingContactId?.takeIf { it.isNotBlank() }?.let { cid ->
            currentContacts.firstOrNull { it.id == cid }
        } ?: if (candidateKey.isNotBlank()) {
            currentContacts.firstOrNull {
                FinoraDomainEngine.phoneDigitsMatchKey(it.phoneNumber) == candidateKey
            }
        } else {
            null
        }

        if (matchedContact != null) {
            addKhataEntry(
                contactId = matchedContact.id,
                direction = direction,
                amountInput = amountInput,
                note = note,
                dateEpochMs = dateEpochMs
            ) { err ->
                onResult(if (err == null) matchedContact.id else null, err)
            }
            return
        }

        val cleanName = personName.trim()
        if (cleanName.isEmpty() || !FinoraDomainEngine.isValidPhoneNumber(normalizedPhone)) {
            onResult(null, "Enter a valid person name and 7–15 digit phone number.")
            return
        }

        val fp = "add_khata_guided|${ws.id}|$normalizedPhone|${direction.wireValue}|$amountMinor"
        if (!inFlightGuard.tryAcquire(fp)) {
            onResult(null, "Already saving this Khata entry.")
            return
        }
        val contactKey = syncEngine.generateIdempotencyKey("khata_ct")
        val entryKey = syncEngine.generateIdempotencyKey("kht_${direction.wireValue.lowercase()}")
        syncEngine.enqueueMutation(ws.id, "workspaces/${ws.id}/contacts", "Add Khata person '$cleanName'", 1L, entryKey)

        viewModelScope.launch {
            try {
                ledgerRepository.addKhataContactAndEntryAtomic(
                    workspace = ws,
                    fullName = cleanName,
                    phoneNumber = normalizedPhone,
                    contactNotes = null,
                    relationship = relationship,
                    importSource = importSource,
                    contactIdempotencyKey = contactKey,
                    direction = direction,
                    amountMinor = amountMinor,
                    entryNote = note,
                    entryIdempotencyKey = entryKey,
                    dateEpochMs = dateEpochMs
                ).fold(
                    onSuccess = { (newContactId, _) ->
                        syncEngine.markSynced(entryKey)
                        postBanner("Added $cleanName & recorded ${direction.label}.")
                        onResult(newContactId, null)
                    },
                    onFailure = { err ->
                        val msg = friendlyFirestoreErrorMessage(err, "Could not save Khata person & entry.")
                        syncEngine.markFailedRetryable(entryKey, msg)
                        onResult(null, msg)
                    }
                )
            } finally {
                inFlightGuard.release(fp)
            }
        }
    }

    fun markKhataEntrySettled(entry: KhataEntryDoc, settled: Boolean) {
        requireWritableWorkspace(targetWorkspaceId = entry.workspaceId) { postBanner(it, true) } ?: return
        viewModelScope.launch {
            ledgerRepository.markKhataEntrySettled(entry, settled).fold(
                onSuccess = { postBanner(if (settled) "Entry marked settled." else "Entry reopened.") },
                onFailure = { postBanner(friendlyFirestoreErrorMessage(it, "Could not update entry."), true) }
            )
        }
    }

    fun updateKhataEntryNote(entry: KhataEntryDoc, note: String?, onResult: (String?) -> Unit) {
        requireWritableWorkspace(targetWorkspaceId = entry.workspaceId, onError = onResult) ?: return
        viewModelScope.launch {
            ledgerRepository.updateKhataEntryNote(entry, note).fold(
                onSuccess = { postBanner("Khata note updated."); onResult(null) },
                onFailure = { onResult(friendlyFirestoreErrorMessage(it, "Could not update note.")) }
            )
        }
    }

    fun deleteKhataEntry(entry: KhataEntryDoc) {
        requireWritableWorkspace(targetWorkspaceId = entry.workspaceId) { postBanner(it, true) } ?: return
        viewModelScope.launch {
            ledgerRepository.deleteKhataEntry(entry.workspaceId, entry.id).fold(
                onSuccess = { postBanner("Khata entry deleted.") },
                onFailure = { postBanner(friendlyFirestoreErrorMessage(it, "Could not delete entry."), true) }
            )
        }
    }

    // --- Business Invoices & Inventory ---

    fun addInvoice(
        invoiceNumber: String,
        customerName: String,
        contactId: String?,
        subtotalInput: String,
        gstPercent: Int,
        dueDateLabel: String?,
        gstinOptional: String?,
        notes: String?,
        onResult: (String?) -> Unit
    ) {
        val ws = requireWritableWorkspace(onError = onResult) ?: return
        val subtotalMinor = FinoraDomainEngine.parseMajorToMinorUnits(subtotalInput)
            ?: return onResult("Enter a valid positive invoice subtotal.")
        val fp = "add_inv|${ws.id}|${invoiceNumber.trim().lowercase()}|$subtotalMinor|$gstPercent"
        if (!inFlightGuard.tryAcquire(fp)) {
            onResult("Already saving this invoice.")
            return
        }
        val key = syncEngine.generateIdempotencyKey("inv_create")
        syncEngine.enqueueMutation(ws.id, "workspaces/${ws.id}/invoices", "Create invoice $invoiceNumber", 1L, key)
        viewModelScope.launch {
            try {
                ledgerRepository.addInvoice(
                    workspace = ws,
                    invoiceNumber = invoiceNumber,
                    customerName = customerName,
                    contactId = contactId,
                    subtotalMinor = subtotalMinor,
                    gstPercent = gstPercent,
                    dueDateLabel = dueDateLabel,
                    gstinOptional = gstinOptional,
                    notes = notes,
                    idempotencyKey = key
                ).fold(
                    onSuccess = {
                        syncEngine.markSynced(key)
                        postBanner("Invoice $invoiceNumber saved.")
                        onResult(null)
                    },
                    onFailure = { err ->
                        val msg = friendlyFirestoreErrorMessage(err, "Could not create invoice.")
                        syncEngine.markFailedRetryable(key, msg)
                        onResult(msg)
                    }
                )
            } finally {
                inFlightGuard.release(fp)
            }
        }
    }

    fun updateInvoiceStatus(invoice: InvoiceDoc, status: String) {
        requireWritableWorkspace(targetWorkspaceId = invoice.workspaceId) { postBanner(it, true) } ?: return
        viewModelScope.launch {
            ledgerRepository.updateInvoiceStatus(invoice, status).fold(
                onSuccess = { postBanner("Invoice ${invoice.invoiceNumber} marked $status.") },
                onFailure = { postBanner(friendlyFirestoreErrorMessage(it, "Could not update invoice."), true) }
            )
        }
    }

    fun deleteInvoice(invoice: InvoiceDoc) {
        requireWritableWorkspace(targetWorkspaceId = invoice.workspaceId) { postBanner(it, true) } ?: return
        viewModelScope.launch {
            ledgerRepository.deleteInvoice(invoice.workspaceId, invoice.id).fold(
                onSuccess = { postBanner("Invoice deleted.") },
                onFailure = { postBanner(friendlyFirestoreErrorMessage(it, "Could not delete invoice."), true) }
            )
        }
    }

    fun addFamilySplit(
        title: String,
        amountInput: String,
        paidByName: String,
        splitMode: String,
        participantsSummary: String,
        onResult: (String?) -> Unit
    ) {
        val ws = requireWritableWorkspace(onError = onResult) ?: return
        val scale = CountryRegionCatalog.currencyScale(ws.currency)
        val totalMinor = FinoraDomainEngine.parseMajorToMinorUnits(amountInput, scale)
            ?: return onResult("Enter a valid positive shared expense amount.")
        val fp = "add_split|${ws.id}|${title.trim().lowercase()}|$totalMinor"
        if (!inFlightGuard.tryAcquire(fp)) {
            onResult("Already saving this shared expense.")
            return
        }
        val key = syncEngine.generateIdempotencyKey("spl_create")
        syncEngine.enqueueMutation(ws.id, "workspaces/${ws.id}/familySplits", "Save split '${title.trim()}'", 1L, key)
        viewModelScope.launch {
            try {
                ledgerRepository.addFamilySplit(ws, title, totalMinor, paidByName, splitMode, participantsSummary, key).fold(
                    onSuccess = {
                        syncEngine.markSynced(key)
                        postBanner("Shared expense split saved.")
                        onResult(null)
                    },
                    onFailure = { err ->
                        val msg = friendlyFirestoreErrorMessage(err, "Could not save shared split.")
                        syncEngine.markFailedRetryable(key, msg)
                        onResult(msg)
                    }
                )
            } finally {
                inFlightGuard.release(fp)
            }
        }
    }

    fun markFamilySplitSettled(split: FamilySplitDoc, settled: Boolean) {
        requireWritableWorkspace(targetWorkspaceId = split.workspaceId) { postBanner(it, true) } ?: return
        viewModelScope.launch {
            ledgerRepository.markFamilySplitSettled(split, settled).fold(
                onSuccess = { postBanner(if (settled) "Split marked settled." else "Split reopened.") },
                onFailure = { postBanner(friendlyFirestoreErrorMessage(it, "Could not update split."), true) }
            )
        }
    }

    fun deleteFamilySplit(split: FamilySplitDoc) {
        requireWritableWorkspace(targetWorkspaceId = split.workspaceId) { postBanner(it, true) } ?: return
        viewModelScope.launch {
            ledgerRepository.deleteFamilySplit(split.workspaceId, split.id).fold(
                onSuccess = { postBanner("Shared split deleted.") },
                onFailure = { postBanner(friendlyFirestoreErrorMessage(it, "Could not delete split."), true) }
            )
        }
    }

    fun addInventoryItem(name: String, sku: String?, qtyInput: String, priceInput: String, onResult: (String?) -> Unit) {
        val ws = requireWritableWorkspace(onError = onResult) ?: return
        val qty = qtyInput.trim().toLongOrNull()?.takeIf { it >= 0L }
            ?: return onResult("Enter a valid non-negative stock quantity.")
        val scale = CountryRegionCatalog.currencyScale(ws.currency)
        val priceMinor = FinoraDomainEngine.parseMajorToMinorUnits(priceInput, scale)
            ?: return onResult("Enter a valid unit price.")
        val fp = "add_inv_item|${ws.id}|${name.trim().lowercase()}|${sku?.trim()?.lowercase().orEmpty()}|$qty|$priceMinor"
        if (!inFlightGuard.tryAcquire(fp)) {
            onResult("Already saving this inventory item.")
            return
        }
        val key = syncEngine.generateIdempotencyKey("stk_create")
        syncEngine.enqueueMutation(ws.id, "workspaces/${ws.id}/inventoryItems", "Add inventory '${name.trim()}'", 1L, key)
        viewModelScope.launch {
            try {
                ledgerRepository.addInventoryItem(ws, name, sku, qty, priceMinor, key).fold(
                    onSuccess = {
                        syncEngine.markSynced(key)
                        postBanner("Inventory item '${name.trim()}' added.")
                        onResult(null)
                    },
                    onFailure = { err ->
                        val msg = friendlyFirestoreErrorMessage(err, "Could not add inventory item.")
                        syncEngine.markFailedRetryable(key, msg)
                        onResult(msg)
                    }
                )
            } finally {
                inFlightGuard.release(fp)
            }
        }
    }

    fun updateInventoryQuantity(item: InventoryItemDoc, newQty: Long) {
        requireWritableWorkspace(targetWorkspaceId = item.workspaceId) { postBanner(it, true) } ?: return
        viewModelScope.launch {
            ledgerRepository.updateInventoryQuantity(item, newQty).fold(
                onSuccess = { postBanner("Stock updated for '${item.name}'.") },
                onFailure = { postBanner(friendlyFirestoreErrorMessage(it, "Could not update stock."), true) }
            )
        }
    }

    fun deleteInventoryItem(item: InventoryItemDoc) {
        requireWritableWorkspace(targetWorkspaceId = item.workspaceId) { postBanner(it, true) } ?: return
        viewModelScope.launch {
            ledgerRepository.deleteInventoryItem(item.workspaceId, item.id).fold(
                onSuccess = { postBanner("Inventory item deleted.") },
                onFailure = { postBanner(friendlyFirestoreErrorMessage(it, "Could not delete item."), true) }
            )
        }
    }

    // --- AI Assistant (Strictly Authenticated & Active-Workspace Scoped) ---

    fun buildScopedAiContext(): String {
        val activeWs = activeWorkspaceDoc.value
        val activeType = activeWs?.resolvedType() ?: uiPreferences.value.activeWorkspace
        return FinoraAiContextBuilder.buildScopedContext(
            FinoraAiFinancialSnapshot(
                authenticatedUserId = currentUserId,
                workspace = activeWs,
                workspaceType = activeType,
                primaryCurrency = activeWs?.currency ?: uiPreferences.value.primaryCurrency,
                accounts = (accountsState.value as? CloudUiState.Success)?.data.orEmpty(),
                transactions = (transactionsState.value as? CloudUiState.Success)?.data.orEmpty(),
                budgets = (budgetsState.value as? CloudUiState.Success)?.data.orEmpty(),
                savingsGoals = (savingsGoalsState.value as? CloudUiState.Success)?.data.orEmpty(),
                debts = (debtsState.value as? CloudUiState.Success)?.data.orEmpty(),
                contacts = (activeContactsState.value as? CloudUiState.Success)?.data.orEmpty(),
                khataEntries = (khataEntriesState.value as? CloudUiState.Success)?.data.orEmpty(),
                invoices = (invoicesState.value as? CloudUiState.Success)?.data.orEmpty(),
                familySplits = (familySplitsState.value as? CloudUiState.Success)?.data.orEmpty(),
                inventory = (inventoryState.value as? CloudUiState.Success)?.data.orEmpty()
            )
        )
    }

    fun askAiAssistant(prompt: String) {
        val cleaned = prompt.trim()
        if (cleaned.isEmpty()) {
            _aiState.value = AiResponseState.Error(
                message = "Please enter a financial question for FINORA AI.",
                category = AiErrorCategory.VALIDATION
            )
            return
        }
        val userMsgId = "usr_${System.currentTimeMillis()}_${_aiChatMessages.value.size}"
        val aiMsgId = "ai_${System.currentTimeMillis()}_${_aiChatMessages.value.size + 1}"
        _aiChatMessages.value = _aiChatMessages.value + AiChatMessage(
            id = userMsgId,
            isUser = true,
            text = cleaned
        )

        if (!FinoraFeatureFlags.AI_ASSISTANT_LIVE) {
            val activeType = activeWorkspaceDoc.value?.resolvedType() ?: uiPreferences.value.activeWorkspace
            _aiChatMessages.value = _aiChatMessages.value + AiChatMessage(
                id = aiMsgId,
                isUser = false,
                text = FinoraFeatureFlags.AI_COMING_SOON_REPLY,
                isStreaming = false
            )
            _aiState.value = AiResponseState.Idle
            return
        }

        viewModelScope.launch {
            _aiState.value = AiResponseState.Loading
            val activeType = activeWorkspaceDoc.value?.resolvedType() ?: uiPreferences.value.activeWorkspace
            val scopedContext = buildScopedAiContext()

            val result = aiRepository.askAssistant(
                prompt = cleaned,
                activeWorkspace = activeType,
                scopedFinancialContext = scopedContext,
                onStreamChunk = { partial ->
                    _aiState.value = AiResponseState.Streaming(partial)
                    val existing = _aiChatMessages.value
                    val hasPlaceholder = existing.any { it.id == aiMsgId }
                    _aiChatMessages.value = if (hasPlaceholder) {
                        existing.map { if (it.id == aiMsgId) it.copy(text = partial, isStreaming = true) else it }
                    } else {
                        existing + AiChatMessage(id = aiMsgId, isUser = false, text = partial, isStreaming = true)
                    }
                }
            )

            _aiState.value = result
            when (result) {
                is AiResponseState.Success -> {
                    val existing = _aiChatMessages.value
                    val finalMsg = AiChatMessage(id = aiMsgId, isUser = false, text = result.responseText, isStreaming = false)
                    _aiChatMessages.value = if (existing.any { it.id == aiMsgId }) {
                        existing.map { if (it.id == aiMsgId) finalMsg else it }
                    } else {
                        existing + finalMsg
                    }
                }
                is AiResponseState.SamplePreview -> {
                    _aiChatMessages.value = _aiChatMessages.value + AiChatMessage(
                        id = aiMsgId,
                        isUser = false,
                        text = result.responseText
                    )
                }
                is AiResponseState.Error -> {
                    val errMsg = AiChatMessage(
                        id = aiMsgId,
                        isUser = false,
                        text = result.message,
                        isStreaming = false,
                        isError = true,
                        errorCategory = result.category
                    )
                    val existing = _aiChatMessages.value
                    _aiChatMessages.value = if (existing.any { it.id == aiMsgId }) {
                        existing.map { if (it.id == aiMsgId) errMsg else it }
                    } else {
                        existing + errMsg
                    }
                }
                else -> Unit
            }
        }
    }

    fun clearAiState() {
        _aiState.value = AiResponseState.Idle
        _aiChatMessages.value = emptyList()
    }

    // --- Real Data Export & Server-Verified Account Deletion ---

    fun buildExportSnapshot(): WorkspaceExportSnapshot = WorkspaceExportSnapshot(
        workspace = activeWorkspaceDoc.value,
        exportedByUid = currentUserId,
        activeWorkspaceRole = activeWorkspaceRole.value?.name ?: "OWNER",
        userProfile = (userProfileState.value as? CloudUiState.Success)?.data,
        preferences = uiPreferences.value,
        accounts = (accountsState.value as? CloudUiState.Success)?.data.orEmpty(),
        transactions = (transactionsState.value as? CloudUiState.Success)?.data.orEmpty(),
        budgets = (budgetsState.value as? CloudUiState.Success)?.data.orEmpty(),
        savingsGoals = (savingsGoalsState.value as? CloudUiState.Success)?.data.orEmpty(),
        savingsContributions = (savingsContributionsState.value as? CloudUiState.Success)?.data.orEmpty(),
        recurringPayments = (recurringPaymentsState.value as? CloudUiState.Success)?.data.orEmpty(),
        financialReminders = (financialRemindersState.value as? CloudUiState.Success)?.data.orEmpty(),
        debts = (debtsState.value as? CloudUiState.Success)?.data.orEmpty(),
        contacts = (activeContactsState.value as? CloudUiState.Success)?.data.orEmpty(),
        khataEntries = (khataEntriesState.value as? CloudUiState.Success)?.data.orEmpty(),
        invoices = (invoicesState.value as? CloudUiState.Success)?.data.orEmpty(),
        familySplits = (familySplitsState.value as? CloudUiState.Success)?.data.orEmpty(),
        inventory = (inventoryState.value as? CloudUiState.Success)?.data.orEmpty()
    )

    fun requestAccountDeletion(
        confirmationPhrase: String,
        onResult: (message: String, isError: Boolean) -> Unit
    ) {
        viewModelScope.launch {
            when (val res = backendClient.deleteUserAccount(
                DeleteAccountRequest(
                    targetUid = currentUserId,
                    confirmationPhrase = confirmationPhrase
                )
            )) {
                is BackendCallResult.Success -> {
                    // Clean up local Keystore PIN vault, lock prefs, and offline queues immediately on confirmed deletion
                    appContext?.let { ctx ->
                        runCatching {
                            com.example.core.security.FinoraPinVault.forContext(ctx)
                                .clearPinWithoutVerification(currentUserId)
                        }
                    }
                    runCatching { preferencesStore.setAppPinEnabled(false) }
                    runCatching { preferencesStore.setBiometricLockEnabled(false) }
                    clearSensitiveMemoryOnLogout()
                    onResult("Account permanently deleted (Audit ID: ${res.data.auditId}). Local caches and PIN vault cleared.", false)
                }
                is BackendCallResult.ValidationRejected -> onResult(res.message, true)
                is BackendCallResult.BackendNotDeployed -> onResult(res.message, true)
                is BackendCallResult.RecentAuthRequired -> onResult(res.message, true)
                is BackendCallResult.SharedWorkspaceTransferRequired -> onResult(res.message, true)
                is BackendCallResult.Unauthenticated -> onResult(res.message, true)
                is BackendCallResult.DeviceRevoked -> onResult(res.message, true)
                is BackendCallResult.DeviceLimitReached -> onResult(res.message, true)
                is BackendCallResult.Error -> onResult(res.message, true)
            }
        }
    }

    fun revokeDeviceSession(
        targetDeviceId: String?,
        revokeAll: Boolean = false,
        onResult: (message: String, isError: Boolean) -> Unit
    ) {
        viewModelScope.launch {
            when (val res = deviceSessionManager.revokeDevice(targetDeviceId = targetDeviceId, revokeAll = revokeAll)) {
                is BackendCallResult.Success -> {
                    val msg = if (res.data.allRevoked) {
                        "Revoked ${res.data.revokedCount} active device(s) and invalidated ${res.data.tokensInvalidatedCount} push token(s)."
                    } else {
                        "Device session revoked (${res.data.tokensInvalidatedCount} push token(s) invalidated)."
                    }
                    postBanner(msg, isError = false)
                    // If this device was previously blocked by the 3-device limit and another slot was freed, retry registration cleanly
                    if (!revokeAll && deviceSessionManager.state.value is DeviceSessionAccessState.BlockedDeviceLimit) {
                        deviceSessionManager.registerAfterSignIn(force = true)
                    }
                    onResult(msg, false)
                }
                is BackendCallResult.BackendNotDeployed -> onResult(res.message, true)
                is BackendCallResult.ValidationRejected -> onResult(res.message, true)
                is BackendCallResult.Unauthenticated -> onResult(res.message, true)
                is BackendCallResult.DeviceRevoked -> onResult(res.message, true)
                is BackendCallResult.DeviceLimitReached -> onResult(res.message, true)
                is BackendCallResult.RecentAuthRequired -> onResult(res.message, true)
                is BackendCallResult.SharedWorkspaceTransferRequired -> onResult(res.message, true)
                is BackendCallResult.Error -> onResult(res.message, true)
            }
        }
    }

    fun createWorkspaceInvitation(
        targetEmail: String,
        role: String,
        onResult: (CreateWorkspaceInvitationResponse?, String?) -> Unit
    ) {
        val ws = requireWritableWorkspace(onError = { onResult(null, it) }) ?: return
        viewModelScope.launch {
            when (
                val res = backendClient.createWorkspaceInvitation(
                    CreateWorkspaceInvitationRequest(
                        workspaceId = ws.id,
                        targetEmail = targetEmail,
                        role = role
                    )
                )
            ) {
                is BackendCallResult.Success -> {
                    postBanner("Invitation created (${res.data.targetEmailMasked}).")
                    onResult(res.data, null)
                }
                is BackendCallResult.BackendNotDeployed -> onResult(null, res.message)
                is BackendCallResult.ValidationRejected -> onResult(null, res.message)
                is BackendCallResult.Unauthenticated -> onResult(null, res.message)
                is BackendCallResult.DeviceRevoked -> onResult(null, res.message)
                is BackendCallResult.DeviceLimitReached -> onResult(null, res.message)
                is BackendCallResult.RecentAuthRequired -> onResult(null, res.message)
                is BackendCallResult.SharedWorkspaceTransferRequired -> onResult(null, res.message)
                is BackendCallResult.Error -> onResult(null, res.message)
            }
        }
    }

    fun acceptWorkspaceInvitation(
        invitationId: String,
        inviteCode: String,
        onResult: (message: String, isError: Boolean) -> Unit
    ) {
        deviceSessionManager.state.value.writeBlockReason?.let { blocked ->
            onResult(blocked, true)
            return
        }
        viewModelScope.launch {
            when (
                val res = backendClient.acceptWorkspaceInvitation(
                    AcceptWorkspaceInvitationRequest(
                        invitationId = invitationId,
                        inviteCode = inviteCode
                    )
                )
            ) {
                is BackendCallResult.Success -> {
                    val msg = "Joined workspace as ${res.data.role}."
                    postBanner(msg, isError = false)
                    onResult(msg, false)
                }
                is BackendCallResult.BackendNotDeployed -> onResult(res.message, true)
                is BackendCallResult.ValidationRejected -> onResult(res.message, true)
                is BackendCallResult.Unauthenticated -> onResult(res.message, true)
                is BackendCallResult.DeviceRevoked -> onResult(res.message, true)
                is BackendCallResult.DeviceLimitReached -> onResult(res.message, true)
                is BackendCallResult.RecentAuthRequired -> onResult(res.message, true)
                is BackendCallResult.SharedWorkspaceTransferRequired -> onResult(res.message, true)
                is BackendCallResult.Error -> onResult(res.message, true)
            }
        }
    }

    fun revokeWorkspaceInvitation(
        invitationId: String,
        onResult: (message: String, isError: Boolean) -> Unit
    ) {
        deviceSessionManager.state.value.writeBlockReason?.let { blocked ->
            onResult(blocked, true)
            return
        }
        viewModelScope.launch {
            when (
                val res = backendClient.revokeWorkspaceInvitation(
                    RevokeWorkspaceInvitationRequest(invitationId = invitationId)
                )
            ) {
                is BackendCallResult.Success -> {
                    val msg = if (res.data.alreadyRevoked) "Invitation was already revoked." else "Invitation revoked."
                    postBanner(msg, isError = false)
                    onResult(msg, false)
                }
                is BackendCallResult.BackendNotDeployed -> onResult(res.message, true)
                is BackendCallResult.ValidationRejected -> onResult(res.message, true)
                is BackendCallResult.Unauthenticated -> onResult(res.message, true)
                is BackendCallResult.DeviceRevoked -> onResult(res.message, true)
                is BackendCallResult.DeviceLimitReached -> onResult(res.message, true)
                is BackendCallResult.RecentAuthRequired -> onResult(res.message, true)
                is BackendCallResult.SharedWorkspaceTransferRequired -> onResult(res.message, true)
                is BackendCallResult.Error -> onResult(res.message, true)
            }
        }
    }

    /**
     * Best-effort bounded server cleanup executed right BEFORE Firebase.auth.signOut():
     * revokes this device's FCM token and active device session so push notifications
     * never continue arriving after logout. Bounded to 3s so offline sign-out never hangs.
     */
    suspend fun prepareBackendLogoutCleanup() {
        kotlinx.coroutines.withTimeoutOrNull(3_000L) {
            runCatching {
                val deviceId = preferencesStore.getOrCreateInstallationDeviceId()
                val lastToken = preferencesStore.getLastFcmToken()
                if (!lastToken.isNullOrBlank()) {
                    backendClient.revokeFcmToken(
                        RevokeFcmTokenRequest(token = lastToken, deviceId = deviceId)
                    )
                } else {
                    backendClient.revokeFcmToken(
                        RevokeFcmTokenRequest(deviceId = deviceId)
                    )
                }
                deviceSessionManager.revokeDevice(targetDeviceId = deviceId, revokeAll = false)
            }
        }
    }

    fun clearSensitiveMemoryOnLogout() {
        inFlightGuard.clear()
        syncEngine.clearSensitiveState()
        deviceSessionManager.resetLocalSessionState()
        FinoraDeepLinkBus.consume()
        val uidToClear = currentUserId
        kotlinx.coroutines.CoroutineScope(
            kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.Dispatchers.IO
        ).launch {
            runCatching { preferencesStore.clearSyncQueueSnapshotForUser(uidToClear) }
            runCatching { preferencesStore.clearSeenNotificationIdsForUser(uidToClear) }
            runCatching { preferencesStore.clearPhase2LocalCachesForUser(uidToClear) }
            runCatching { preferencesStore.clearLastFcmToken() }
            runCatching {
                appContext?.let { FinoraReminderScheduler.clearAllScheduledAlarms(it, preferencesStore) }
            }
        }
        _aiState.value = AiResponseState.Idle
        _aiChatMessages.value = emptyList()
        _bannerMessage.value = null
        _selectedWorkspaceId.value = null
    }

    private fun <T> Flow<T>.toCloudState(fallbackError: String): StateFlow<CloudUiState<T>> {
        return this
            .map<T, CloudUiState<T>> { CloudUiState.Success(it) }
            .catch { error ->
                val firestoreError = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (firestoreError == null && error is CancellationException) throw error
                emit(CloudUiState.Error(friendlyFirestoreErrorMessage(firestoreError ?: error, fallbackError)))
            }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000L), CloudUiState.Loading)
    }

    companion object {
        fun provideFactory(
            application: Application,
            currentUserId: String
        ): ViewModelProvider.Factory = viewModelFactory {
            initializer {
                val appContext = application.applicationContext
                val baseRepo = FinoraFirestoreRepository(appContext)
                FinoraSessionViewModel(
                    currentUserId = currentUserId,
                    repository = baseRepo,
                    ledgerRepository = FinoraLedgerRepository(baseRepo),
                    preferencesStore = PreferencesStore(appContext),
                    appContext = appContext
                )
            }
        }
    }
}
