package com.example

import android.content.Context
import android.content.Intent
import androidx.test.core.app.ApplicationProvider
import com.example.core.domain.FinoraDomainEngine
import com.example.core.firebase.AccountDoc
import com.example.core.firebase.AppCheckProviderInstaller
import com.example.core.firebase.BudgetDoc
import com.example.core.firebase.ContactRelationship
import com.example.core.firebase.DebtOrBillDoc
import com.example.core.firebase.FamilySplitDoc
import com.example.core.firebase.FinoraLedgerRepository
import com.example.core.firebase.InventoryItemDoc
import com.example.core.firebase.InvoiceDoc
import com.example.core.firebase.KhataEntryDoc
import com.example.core.firebase.SavingsGoalDoc
import com.example.core.firebase.TransactionDoc
import com.example.core.firebase.WorkspaceContactDoc
import com.example.core.firebase.WorkspaceDoc
import com.example.core.localization.AppLanguage
import com.example.core.model.WorkspaceType
import com.example.core.notifications.NotificationCategory
import com.example.core.preferences.FinoraThemeFamily
import com.example.core.preferences.PreferencesStore
import com.example.core.preferences.ThemeMode
import com.example.core.services.AiErrorCategory
import com.example.core.services.AiModelStreamTransport
import com.example.core.services.AiResponseState
import com.example.core.services.FinoraAiContextBuilder
import com.example.core.services.FinoraAiFinancialSnapshot
import com.example.core.services.FirebaseAiLogicRepository
import com.example.core.sync.OfflineSyncEngine
import com.example.core.sync.SyncMutationStatus
import com.google.firebase.Timestamp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.IOException
import java.net.UnknownHostException
import java.util.Date

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class Phase20SyncAiKhataHardeningTest {

    // =========================================================================
    // 1. AI ASSISTANT — 10+ DETERMINISTIC MOCKED TRANSPORT & CONTEXT TESTS
    // =========================================================================

    private fun sampleScopedContext(
        uid: String = "uid_alice_p20",
        workspaceId: String = "ws_personal_p20",
        workspaceType: WorkspaceType = WorkspaceType.PERSONAL
    ): String {
        val ws = WorkspaceDoc(
            id = workspaceId,
            name = if (workspaceType == WorkspaceType.BUSINESS) "Aureva Retail" else "Personal",
            type = workspaceType.name,
            ownerId = uid,
            currency = "INR",
            memberUids = listOf(uid)
        )
        return FinoraAiContextBuilder.buildScopedContext(
            FinoraAiFinancialSnapshot(
                authenticatedUserId = uid,
                workspace = ws,
                workspaceType = workspaceType,
                primaryCurrency = "INR",
                accounts = listOf(
                    AccountDoc(id = "acc_1", workspaceId = workspaceId, name = "HDFC Bank", accountType = "BANK", balanceMinor = 5000000, currency = "INR")
                ),
                transactions = listOf(
                    TransactionDoc(id = "tx_1", workspaceId = workspaceId, kind = "INCOME", title = "Salary", category = "Salary", amountMinor = 9000000, reportingInrMinor = 9000000),
                    TransactionDoc(id = "tx_2", workspaceId = workspaceId, kind = "EXPENSE", title = "Rent", category = "Housing", amountMinor = 2500000, reportingInrMinor = 2500000)
                ),
                budgets = listOf(
                    BudgetDoc(id = "bdg_1", workspaceId = workspaceId, category = "Housing", limitMinor = 3000000, currency = "INR", period = "MONTHLY")
                ),
                savingsGoals = listOf(
                    SavingsGoalDoc(id = "g_1", workspaceId = workspaceId, name = "Emergency Fund", targetMinor = 10000000, savedMinor = 4000000, currency = "INR")
                ),
                debts = listOf(
                    DebtOrBillDoc(id = "d_1", workspaceId = workspaceId, title = "Home EMI", recordType = "LOAN", totalMinor = 5000000, remainingMinor = 3500000, status = "ACTIVE")
                ),
                contacts = listOf(
                    WorkspaceContactDoc(id = "ct_1", workspaceId = workspaceId, fullName = "Rahul Verma", phoneNumber = "+919876543210", relationshipType = "CUSTOMER")
                ),
                khataEntries = listOf(
                    KhataEntryDoc(id = "k_1", workspaceId = workspaceId, contactId = "ct_1", direction = "GIVEN", amountMinor = 450000)
                ),
                invoices = listOf(
                    InvoiceDoc(id = "inv_1", workspaceId = workspaceId, invoiceNumber = "INV-101", customerName = "Apex Corp", subtotalMinor = 1000000, gstPercent = 18, gstMinor = 180000, totalMinor = 1180000, status = "SENT")
                ),
                familySplits = listOf(
                    FamilySplitDoc(id = "spl_1", workspaceId = workspaceId, title = "Weekend Trip", totalMinor = 600000, paidByName = "Alice", splitMode = "EQUAL", participantsSummary = "Alice, Bob", settled = false)
                ),
                inventory = listOf(
                    InventoryItemDoc(id = "stk_1", workspaceId = workspaceId, name = "Router X1", sku = "RTX1", quantity = 5, unitPriceMinor = 300000)
                )
            )
        )
    }

    @Test
    fun ai_defaultModelIdentifierIsGemini38Flash() {
        assertEquals("gemini-3.8-flash", FirebaseAiLogicRepository.DEFAULT_MODEL_NAME)
        val repo = FirebaseAiLogicRepository(transport = AiModelStreamTransport { flow { emit("ok") } })
        assertEquals("gemini-3.8-flash", repo.modelName)
    }

    @Test
    fun ai_mockedTransport_successfulMultiChunkStreaming() = runTest {
        val observedPartials = mutableListOf<String>()
        val repo = FirebaseAiLogicRepository(
            transport = AiModelStreamTransport {
                flow {
                    emit("Your net cashflow ")
                    emit("") // empty chunk ignored
                    emit("is +₹65,000.00.")
                }
            }
        )

        val result = repo.askAssistant(
            prompt = "Summarize my cashflow",
            activeWorkspace = WorkspaceType.PERSONAL,
            scopedFinancialContext = sampleScopedContext(),
            onStreamChunk = { observedPartials.add(it) }
        )

        assertTrue(result is AiResponseState.Success)
        val success = result as AiResponseState.Success
        assertEquals("Your net cashflow is +₹65,000.00.", success.responseText)
        assertEquals("gemini-3.8-flash", success.modelId)
        assertEquals(WorkspaceType.PERSONAL, success.workspace)
        assertEquals(
            listOf("Your net cashflow ", "Your net cashflow is +₹65,000.00."),
            observedPartials
        )
    }

    @Test
    fun ai_mockedTransport_emptyResponseReturnsHonestErrorWithoutFabrication() = runTest {
        val repo = FirebaseAiLogicRepository(
            transport = AiModelStreamTransport {
                flow {
                    emit("")
                    emit("   ")
                }
            }
        )

        val result = repo.askAssistant(
            prompt = "What is my balance?",
            activeWorkspace = WorkspaceType.PERSONAL,
            scopedFinancialContext = sampleScopedContext()
        )

        assertTrue(result is AiResponseState.Error)
        val err = result as AiResponseState.Error
        assertEquals(AiErrorCategory.UNKNOWN, err.category)
        assertTrue(err.message.contains("empty response", ignoreCase = true))
    }

    @Test
    fun ai_mockedTransport_timeoutHandledCleanly() = runTest {
        val repo = FirebaseAiLogicRepository(
            transport = AiModelStreamTransport {
                flow {
                    delay(5_000L)
                    emit("Never reached")
                }
            },
            requestTimeoutMs = 50L
        )

        val result = repo.askAssistant(
            prompt = "Analyze my spending",
            activeWorkspace = WorkspaceType.PERSONAL,
            scopedFinancialContext = sampleScopedContext()
        )

        assertTrue(result is AiResponseState.Error)
        val err = result as AiResponseState.Error
        assertEquals(AiErrorCategory.TIMEOUT, err.category)
        assertFalse(err.isConfigurationIssue)
    }

    @Test
    fun ai_mockedTransport_networkFailureClassifiedHonestly() = runTest {
        val repo = FirebaseAiLogicRepository(
            transport = AiModelStreamTransport {
                flow { throw UnknownHostException("Unable to resolve host firebasevertexai.googleapis.com") }
            }
        )

        val result = repo.askAssistant(
            prompt = "Check my budgets",
            activeWorkspace = WorkspaceType.PERSONAL,
            scopedFinancialContext = sampleScopedContext()
        )

        assertTrue(result is AiResponseState.Error)
        assertEquals(AiErrorCategory.NETWORK, (result as AiResponseState.Error).category)

        val ioRepo = FirebaseAiLogicRepository(
            transport = AiModelStreamTransport { flow { throw IOException("Socket closed") } }
        )
        val ioResult = ioRepo.askAssistant("Check", WorkspaceType.PERSONAL, sampleScopedContext())
        assertEquals(AiErrorCategory.NETWORK, (ioResult as AiResponseState.Error).category)
    }

    @Test
    fun ai_mockedTransport_quotaErrorClassifiedHonestly() = runTest {
        val repo = FirebaseAiLogicRepository(
            transport = AiModelStreamTransport {
                flow { throw RuntimeException("HTTP 429 RESOURCE_EXHAUSTED: Quota exceeded for gemini-3.8-flash") }
            }
        )

        val result = repo.askAssistant(
            prompt = "Forecast savings",
            activeWorkspace = WorkspaceType.PERSONAL,
            scopedFinancialContext = sampleScopedContext()
        )

        assertTrue(result is AiResponseState.Error)
        assertEquals(AiErrorCategory.QUOTA, (result as AiResponseState.Error).category)
    }

    @Test
    fun ai_mockedTransport_authenticationFailureClassifiedHonestly() = runTest {
        // Case A: Blank scoped context (unauthenticated caller)
        val repo = FirebaseAiLogicRepository(
            transport = AiModelStreamTransport { flow { emit("should not run") } }
        )
        val blankContextResult = repo.askAssistant("Help", WorkspaceType.PERSONAL, scopedFinancialContext = "")
        assertTrue(blankContextResult is AiResponseState.Error)
        assertEquals(AiErrorCategory.UNAUTHENTICATED, (blankContextResult as AiResponseState.Error).category)

        // Case B: Backend returns HTTP 401 UNAUTHENTICATED
        val repo401 = FirebaseAiLogicRepository(
            transport = AiModelStreamTransport {
                flow { throw RuntimeException("HTTP 401 UNAUTHENTICATED: Invalid ID token") }
            }
        )
        val authErrResult = repo401.askAssistant("Help", WorkspaceType.PERSONAL, sampleScopedContext())
        assertTrue(authErrResult is AiResponseState.Error)
        assertEquals(AiErrorCategory.UNAUTHENTICATED, (authErrResult as AiResponseState.Error).category)

        // Case C: Context builder fails closed on blank UID
        var failedClosed = false
        try {
            FinoraAiContextBuilder.buildScopedContext(
                FinoraAiFinancialSnapshot(
                    authenticatedUserId = "   ",
                    workspace = null,
                    workspaceType = WorkspaceType.PERSONAL,
                    primaryCurrency = "INR",
                    accounts = emptyList(),
                    transactions = emptyList(),
                    budgets = emptyList(),
                    savingsGoals = emptyList(),
                    debts = emptyList(),
                    contacts = emptyList(),
                    khataEntries = emptyList(),
                    invoices = emptyList(),
                    familySplits = emptyList(),
                    inventory = emptyList()
                )
            )
        } catch (_: IllegalArgumentException) {
            failedClosed = true
        }
        assertTrue("Context builder must reject blank authenticatedUserId", failedClosed)
    }

    @Test
    fun ai_mockedTransport_missingFirebaseConfigAndAppCheckError() = runTest {
        val repoAppCheck = FirebaseAiLogicRepository(
            transport = AiModelStreamTransport {
                flow { throw IllegalStateException("HTTP 403 Firebase App Check attestation failed") }
            }
        )
        val res1 = repoAppCheck.askAssistant("Status", WorkspaceType.PERSONAL, sampleScopedContext())
        assertTrue(res1 is AiResponseState.Error)
        assertEquals(AiErrorCategory.APP_CHECK_OR_CONFIG, (res1 as AiResponseState.Error).category)
        assertTrue(res1.isConfigurationIssue)

        val repoUninit = FirebaseAiLogicRepository(
            transport = AiModelStreamTransport {
                flow { throw IllegalStateException("Default FirebaseApp is not initialized in this process") }
            }
        )
        val res2 = repoUninit.askAssistant("Status", WorkspaceType.PERSONAL, sampleScopedContext())
        assertTrue(res2 is AiResponseState.Error)
        assertEquals(AiErrorCategory.APP_CHECK_OR_CONFIG, (res2 as AiResponseState.Error).category)
        assertTrue(res2.isConfigurationIssue)
    }

    @Test
    fun ai_contextIsolation_neverLeaksOtherWorkspaceOrPiiAndIncludesAllCategories() {
        val wsPersonal = WorkspaceDoc(id = "ws_p", name = "Personal Vault", type = "PERSONAL", ownerId = "uid_secret_owner_1", currency = "INR")
        val context = FinoraAiContextBuilder.buildScopedContext(
            FinoraAiFinancialSnapshot(
                authenticatedUserId = "uid_secret_owner_1",
                workspace = wsPersonal,
                workspaceType = WorkspaceType.PERSONAL,
                primaryCurrency = "INR",
                accounts = listOf(
                    AccountDoc(id = "a1", workspaceId = "ws_p", name = "Personal SBI", balanceMinor = 250000),
                    AccountDoc(id = "a2", workspaceId = "ws_biz", name = "SECRET_BIZ_ACCOUNT", balanceMinor = 99999900)
                ),
                transactions = listOf(
                    TransactionDoc(id = "t1", workspaceId = "ws_p", kind = "EXPENSE", title = "Coffee", category = "Dining", amountMinor = 25000, reportingInrMinor = 25000),
                    TransactionDoc(id = "t2", workspaceId = "ws_biz", kind = "INCOME", title = "SECRET_BIZ_TX", category = "Sales", amountMinor = 88888800, reportingInrMinor = 88888800)
                ),
                budgets = listOf(
                    BudgetDoc(id = "b1", workspaceId = "ws_p", category = "Dining", limitMinor = 100000),
                    BudgetDoc(id = "b2", workspaceId = "ws_biz", category = "SECRET_BIZ_BUDGET", limitMinor = 500000)
                ),
                savingsGoals = listOf(
                    SavingsGoalDoc(id = "g1", workspaceId = "ws_p", name = "Laptop", targetMinor = 8000000, savedMinor = 2000000),
                    SavingsGoalDoc(id = "g2", workspaceId = "ws_biz", name = "SECRET_BIZ_GOAL", targetMinor = 50000000, savedMinor = 1000000)
                ),
                debts = listOf(
                    DebtOrBillDoc(id = "d1", workspaceId = "ws_p", title = "Car EMI", totalMinor = 5000000, remainingMinor = 2000000, status = "ACTIVE"),
                    DebtOrBillDoc(id = "d2", workspaceId = "ws_biz", title = "SECRET_BIZ_LOAN", totalMinor = 9000000, remainingMinor = 9000000, status = "ACTIVE")
                ),
                contacts = listOf(
                    WorkspaceContactDoc(id = "c1", workspaceId = "ws_p", fullName = "Ankit Mehta", phoneNumber = "+919876543210"),
                    WorkspaceContactDoc(id = "c2", workspaceId = "ws_biz", fullName = "SECRET_VENDOR", phoneNumber = "+911111222233")
                ),
                khataEntries = listOf(
                    KhataEntryDoc(id = "k1", workspaceId = "ws_p", contactId = "c1", direction = "GIVEN", amountMinor = 150000),
                    KhataEntryDoc(id = "k2", workspaceId = "ws_biz", contactId = "c2", direction = "GIVEN", amountMinor = 9500000)
                ),
                invoices = listOf(
                    InvoiceDoc(id = "i1", workspaceId = "ws_p", invoiceNumber = "INV-P1", customerName = "Freelance Client", totalMinor = 500000, gstMinor = 90000, status = "SENT"),
                    InvoiceDoc(id = "i2", workspaceId = "ws_biz", invoiceNumber = "SECRET_INV", customerName = "SECRET_CORP", totalMinor = 9500000, gstMinor = 1710000, status = "SENT")
                ),
                familySplits = listOf(
                    FamilySplitDoc(id = "f1", workspaceId = "ws_p", title = "Dinner Split", totalMinor = 120000, paidByName = "Alice", settled = false),
                    FamilySplitDoc(id = "f2", workspaceId = "ws_biz", title = "SECRET_SPLIT", totalMinor = 990000, paidByName = "Bob", settled = false)
                ),
                inventory = listOf(
                    InventoryItemDoc(id = "s1", workspaceId = "ws_p", name = "Camera Lens", quantity = 1, unitPriceMinor = 4000000),
                    InventoryItemDoc(id = "s2", workspaceId = "ws_biz", name = "SECRET_SKU", quantity = 100, unitPriceMinor = 500000)
                )
            )
        )

        // Authorized Personal workspace categories included
        assertTrue(context.contains("Personal SBI"))
        assertTrue(context.contains("Dining"))
        assertTrue(context.contains("Laptop"))
        assertTrue(context.contains("Car EMI"))
        assertTrue(context.contains("Ankit Mehta"))
        assertTrue(context.contains("Invoices: 1 total"))
        assertTrue(context.contains("Inventory Items: 1"))
        assertTrue(context.contains("Shared Splits: 1 total, 1 open"))

        // Other workspace strictly excluded (neither names nor inflated amounts)
        assertFalse(context.contains("SECRET_BIZ_ACCOUNT"))
        assertFalse(context.contains("SECRET_BIZ_TX"))
        assertFalse(context.contains("SECRET_BIZ_BUDGET"))
        assertFalse(context.contains("SECRET_BIZ_GOAL"))
        assertFalse(context.contains("SECRET_BIZ_LOAN"))
        assertFalse(context.contains("SECRET_VENDOR"))
        assertFalse(context.contains("SECRET_INV"))
        assertFalse(context.contains("SECRET_SKU"))
        assertFalse(context.contains("SECRET_SPLIT"))

        // PII (phone numbers, raw UID) excluded from AI prompt
        assertFalse(context.contains("+919876543210"))
        assertFalse(context.contains("9876543210"))
        assertFalse(context.contains("uid_secret_owner_1"))
    }

    @Test
    fun ai_emptyFinancialData_andAntiFabricationGuardrailsVerified() {
        val ws = WorkspaceDoc(id = "ws_empty", name = "Fresh Personal", type = "PERSONAL", ownerId = "u_new", currency = "INR")
        val emptyContext = FinoraAiContextBuilder.buildScopedContext(
            FinoraAiFinancialSnapshot(
                authenticatedUserId = "u_new",
                workspace = ws,
                workspaceType = WorkspaceType.PERSONAL,
                primaryCurrency = "INR",
                accounts = emptyList(),
                transactions = emptyList(),
                budgets = emptyList(),
                savingsGoals = emptyList(),
                debts = emptyList(),
                contacts = emptyList(),
                khataEntries = emptyList(),
                invoices = emptyList(),
                familySplits = emptyList(),
                inventory = emptyList()
            )
        )

        assertTrue(emptyContext.contains("No accounts set up yet."))
        assertTrue(emptyContext.contains("No transactions recorded yet."))
        assertTrue(emptyContext.contains("No budgets configured yet."))
        assertTrue(emptyContext.contains("No savings goals created yet."))
        assertTrue(emptyContext.contains("No active unpaid bills or debts."))
        assertTrue(emptyContext.contains("No Khata people or entries recorded yet."))

        // Anti-fabrication system instruction contract
        val sys = FinoraAiContextBuilder.SYSTEM_INSTRUCTION
        assertTrue(sys.contains("NEVER invent, guess, or fabricate"))
        assertTrue(sys.contains("ACTIVE WORKSPACE CONTEXT"))
    }

    @Test
    fun ai_mockedTransport_cancellationPropagatesWithoutSwallowing() = runTest {
        val repo = FirebaseAiLogicRepository(
            transport = AiModelStreamTransport {
                flow {
                    delay(10_000L)
                    emit("late")
                }
            }
        )

        var caughtCancellation = false
        val job = launch {
            try {
                repo.askAssistant("Wait", WorkspaceType.PERSONAL, sampleScopedContext())
            } catch (_: CancellationException) {
                caughtCancellation = true
            }
        }
        delay(50L)
        job.cancel()
        job.join()
        assertTrue("CancellationException must propagate cooperatively", caughtCancellation)
    }

    @Test
    fun appCheckDebugInstaller_supportsStandardAndLegacyTokenAndCommitsSynchronously() {
        val context: Context = ApplicationProvider.getApplicationContext()
        val validUuid = "12345678-1234-4abc-8def-1234567890ab"
        val legacyUuid = "abcdef12-3456-4789-9abc-def123456789"

        val standardIntent = Intent().putExtra("FIREBASE_APPCHECK_DEBUG_TOKEN", validUuid)
        assertEquals(validUuid, AppCheckProviderInstaller.extractDebugSecret(standardIntent))

        val legacyIntent = Intent().putExtra("firebase_appcheck_debug_secret", legacyUuid)
        assertEquals(legacyUuid, AppCheckProviderInstaller.extractDebugSecret(legacyIntent))

        assertTrue(AppCheckProviderInstaller.persistDebugSecretSync(context, "test_key_p20", validUuid))
        val saved = context.getSharedPreferences(
            "com.google.firebase.appcheck.debug.store.test_key_p20",
            Context.MODE_PRIVATE
        ).getString(AppCheckProviderInstaller.DEBUG_SECRET_PREF_KEY, null)
        assertEquals(validUuid, saved)

        // Malformed secret rejected
        assertFalse(AppCheckProviderInstaller.persistDebugSecretSync(context, "test_key_p20", "not-a-uuid"))
    }

    // =========================================================================
    // 2. SYNC RELIABILITY, IDEMPOTENCY & RESTART RECOVERY TESTS
    // =========================================================================

    @Test
    fun sync_stableDocIdIsDeterministicAcrossAllWorkspaceEntities() {
        val key = "op_2026_abc12345"
        for (prefix in listOf("acc", "tx", "bdg", "goal", "dbt", "ct", "kht", "inv", "spl", "stk")) {
            val id1 = FinoraLedgerRepository.stableDocId(prefix, key)
            val id2 = FinoraLedgerRepository.stableDocId(prefix, key)
            assertEquals("Expected deterministic docId for $prefix", id1, id2)
            assertEquals("${prefix}_$key", id1)
        }
        val r1 = FinoraLedgerRepository.stableDocId("bdg", null)
        val r2 = FinoraLedgerRepository.stableDocId("bdg", null)
        assertNotEquals(r1, r2)
    }

    @Test
    fun sync_offlineQueuePersistsPendingMutationsAcrossColdRestartAndPreventsDuplicates() = runTest {
        val context: Context = ApplicationProvider.getApplicationContext()
        val store = PreferencesStore(context)
        val uid = "uid_restart_test"
        store.clearSyncQueueSnapshotForUser(uid)

        val engineBeforeCrash = OfflineSyncEngine()
        val k1 = engineBeforeCrash.generateIdempotencyKey("tx_expense")
        val k2 = engineBeforeCrash.generateIdempotencyKey("bdg_create")
        engineBeforeCrash.enqueueMutation("ws_1", "workspaces/ws_1/transactions", "Expense: Cab", 1L, k1)
        engineBeforeCrash.enqueueMutation("ws_1", "workspaces/ws_1/budgets", "Budget: Travel", 1L, k2)
        // Duplicate enqueue with identical idempotencyKey must be ignored
        val dup = engineBeforeCrash.enqueueMutation("ws_1", "workspaces/ws_1/transactions", "Expense: Cab", 1L, k1)
        assertEquals(k1, dup.idempotencyKey)
        assertEquals(2, engineBeforeCrash.mutations.value.size)

        // Mark k1 in-flight and simulate app process death
        engineBeforeCrash.markInFlight(k1)
        val persistedSnapshot = engineBeforeCrash.exportSerializedSnapshot()
        store.saveSyncQueueSnapshotForUser(uid, persistedSnapshot)

        // Cold restart: reload into brand-new OfflineSyncEngine instance
        val reloadedRaw = store.syncQueueSnapshotFlowForUser(uid).first()
        val engineAfterRestart = OfflineSyncEngine()
        engineAfterRestart.restoreFromSerialized(reloadedRaw)

        assertEquals(2, engineAfterRestart.mutations.value.size)
        val restoredK1 = engineAfterRestart.mutations.value.first { it.idempotencyKey == k1 }
        // IN_FLIGHT mutation safely resets to PENDING so it can be retried cleanly
        assertEquals(SyncMutationStatus.PENDING, restoredK1.status)
        assertEquals(2, engineAfterRestart.pendingOrRetryableRecords().size)
    }

    @Test
    fun sync_preferencesAndNotificationTimestampsAreIsolatedAndRejectStaleOverwrites() = runTest {
        val context: Context = ApplicationProvider.getApplicationContext()
        val store = PreferencesStore(context)
        val uid = "uid_pref_conflict"
        val initialSnapshot = store.preferencesFlow.first()
        val baseTs = maxOf(
            initialSnapshot.preferencesUpdatedAtMs,
            initialSnapshot.notificationSettingsUpdatedAtMs,
            10_000L
        ) + 100_000L

        // Device sets theme at baseTs + 5000
        store.setThemeFamily(FinoraThemeFamily.OBSIDIAN_GOLD, updatedAtMs = baseTs + 5000L)
        store.setThemeMode(ThemeMode.DARK, updatedAtMs = baseTs + 5000L)

        // Stale remote profile (baseTs + 4000) MUST NOT overwrite local Obsidian Gold / Dark
        store.applyCloudProfilePreferencesIfNewer(
            uid = uid,
            remoteUpdatedAtMs = baseTs + 4000L,
            preferredLanguage = "hi",
            preferredCurrency = "USD",
            themePreference = "light",
            themeFamily = "royal_sapphire",
            reducedMotion = true,
            soundEffectsEnabled = false,
            soundVolume = 0.2f,
            hapticFeedbackEnabled = false,
            hideBalanceOnDashboard = true,
            activeWorkspaceType = "BUSINESS",
            onboardingCompleted = true
        )
        var current = store.preferencesFlow.first()
        assertEquals(FinoraThemeFamily.OBSIDIAN_GOLD, current.themeFamily)
        assertEquals(ThemeMode.DARK, current.themeMode)

        // ensureUserProfile bumping updatedAt on another device (remoteUpdatedAtMs == 0L, legacyFallback == baseTs + 9000L)
        // MUST NOT overwrite newer local preference edits when localTs > 0!
        store.applyCloudProfilePreferencesIfNewer(
            uid = uid,
            remoteUpdatedAtMs = 0L,
            preferredLanguage = "hi",
            preferredCurrency = "EUR",
            themePreference = "light",
            themeFamily = "arctic_silver",
            reducedMotion = null,
            soundEffectsEnabled = null,
            soundVolume = null,
            hapticFeedbackEnabled = null,
            hideBalanceOnDashboard = null,
            activeWorkspaceType = null,
            onboardingCompleted = true,
            legacyFallbackUpdatedAtMs = baseTs + 9000L
        )
        current = store.preferencesFlow.first()
        assertEquals(FinoraThemeFamily.OBSIDIAN_GOLD, current.themeFamily)
        assertEquals(ThemeMode.DARK, current.themeMode)

        // Independent notification settings sync at baseTs + 3000 MUST STILL APPLY even though UI prefs are at baseTs + 5000!
        store.applyCloudNotificationSettingsIfNewer(
            remoteUpdatedAtMs = baseTs + 3000L,
            categoryEnabled = mapOf(
                NotificationCategory.SECURITY_ALERTS.id to true,
                NotificationCategory.BUDGET_WARNINGS.id to false
            ),
            quietHoursEnabled = true,
            quietHoursStart = "22:30",
            quietHoursEnd = "07:30",
            hideSensitiveAmountsOnLockScreen = true
        )
        current = store.preferencesFlow.first()
        assertTrue(current.quietHoursEnabled)
        assertEquals("22:30 – 07:30", current.quietHoursWindow)
        assertTrue(current.disabledNotificationIds.contains(NotificationCategory.BUDGET_WARNINGS.id))
        assertEquals(baseTs + 3000L, current.notificationSettingsUpdatedAtMs)

        // Newer cloud UI preferences at baseTs + 7000 restore cleanly
        store.applyCloudProfilePreferencesIfNewer(
            uid = uid,
            remoteUpdatedAtMs = baseTs + 7000L,
            preferredLanguage = AppLanguage.HINGLISH.code,
            preferredCurrency = "INR",
            themePreference = ThemeMode.LIGHT.key,
            themeFamily = FinoraThemeFamily.ROYAL_SAPPHIRE.key,
            reducedMotion = false,
            soundEffectsEnabled = true,
            soundVolume = 0.75f,
            hapticFeedbackEnabled = true,
            hideBalanceOnDashboard = true,
            activeWorkspaceType = "PERSONAL",
            onboardingCompleted = true
        )
        current = store.preferencesFlow.first()
        assertEquals(FinoraThemeFamily.ROYAL_SAPPHIRE, current.themeFamily)
        assertEquals(AppLanguage.HINGLISH, current.language)
        assertTrue(current.hideBalanceOnDashboard)
    }

    // =========================================================================
    // 3. KHATA MULTI-PARTY INTEGRITY & LEGACY BACKWARD COMPATIBILITY TESTS
    // =========================================================================

    @Test
    fun khata_multiPartyIndependentBalances_givenReceivedSettlement_andRecencySorting() {
        val rahul = WorkspaceContactDoc(
            id = "ct_rahul",
            workspaceId = "ws_1",
            fullName = "Rahul Verma",
            phoneNumber = "+919876543210",
            relationshipType = "CUSTOMER",
            createdAt = Timestamp(Date(1_000_000L))
        )
        val priya = WorkspaceContactDoc(
            id = "ct_priya",
            workspaceId = "ws_1",
            fullName = "Priya Traders",
            phoneNumber = "+919988776655",
            relationshipType = "SUPPLIER",
            createdAt = Timestamp(Date(2_000_000L))
        )
        val amit = WorkspaceContactDoc(
            id = "ct_amit",
            workspaceId = "ws_1",
            fullName = "Amit Sharma",
            phoneNumber = "+919111222333",
            relationshipType = "FRIEND",
            createdAt = Timestamp(Date(3_000_000L))
        )
        // Legacy record with missing relationshipType, blank idempotencyKey, null createdAt, null note
        val legacyContact = WorkspaceContactDoc(
            id = "ct_legacy",
            workspaceId = "ws_1",
            fullName = "Old Kirana Ledger",
            phoneNumber = "9811001100",
            relationshipType = "",
            idempotencyKey = "",
            createdAt = null
        )

        val entries = listOf(
            // Rahul: GIVEN 10,000 - RECEIVED 3,000 - SETTLEMENT 2,000 = +5,000 receivable
            KhataEntryDoc(id = "e1", contactId = "ct_rahul", direction = "GIVEN", amountMinor = 1_000_000, dateEpochMs = 10_000L),
            KhataEntryDoc(id = "e2", contactId = "ct_rahul", direction = "RECEIVED", amountMinor = 300_000, dateEpochMs = 20_000L),
            KhataEntryDoc(id = "e3", contactId = "ct_rahul", direction = "SETTLEMENT", amountMinor = 200_000, dateEpochMs = 50_000L),
            // Priya: RECEIVED 8,000 - GIVEN 2,000 = -6,000 payable
            KhataEntryDoc(id = "e4", contactId = "ct_priya", direction = "RECEIVED", amountMinor = 800_000, dateEpochMs = 30_000L),
            KhataEntryDoc(id = "e5", contactId = "ct_priya", direction = "GIVEN", amountMinor = 200_000, dateEpochMs = 80_000L),
            // Amit: GIVEN 1,500 - SETTLEMENT 1,500 = 0 settled
            KhataEntryDoc(id = "e6", contactId = "ct_amit", direction = "GIVEN", amountMinor = 150_000, dateEpochMs = 15_000L),
            KhataEntryDoc(id = "e7", contactId = "ct_amit", direction = "SETTLEMENT", amountMinor = 150_000, dateEpochMs = 40_000L),
            // Legacy entry: missing note, blank idempotencyKey, null createdAt
            KhataEntryDoc(id = "e_legacy", contactId = "ct_legacy", direction = "GIVEN", amountMinor = 250_000, note = null, dateEpochMs = 5_000L, settled = false, idempotencyKey = "", createdAt = null)
        )

        val contacts = listOf(rahul, priya, amit, legacyContact)

        // Independent per-party net balances
        val balances = contacts.associate { c ->
            val partyEntries = entries.filter { it.contactId == c.id }
                .map { FinoraDomainEngine.KhataLedgerEntryInput(it.id, it.direction, it.amountMinor, it.dateEpochMs) }
            c.id to FinoraDomainEngine.computeKhataNetBalance(partyEntries)
        }
        assertEquals(500_000L, balances["ct_rahul"])
        assertEquals(-600_000L, balances["ct_priya"])
        assertEquals(0L, balances["ct_amit"])
        assertEquals(250_000L, balances["ct_legacy"])

        // Running balance verification for Rahul
        val rahulRunning = FinoraDomainEngine.computeKhataRunningBalances(
            entries.filter { it.contactId == "ct_rahul" }
                .map { FinoraDomainEngine.KhataLedgerEntryInput(it.id, it.direction, it.amountMinor, it.dateEpochMs) }
        )
        assertEquals(1_000_000L, rahulRunning["e1"])
        assertEquals(700_000L, rahulRunning["e2"])
        assertEquals(500_000L, rahulRunning["e3"])

        // Legacy contact resolves safely to OTHER without throwing
        assertEquals(ContactRelationship.OTHER, legacyContact.resolvedRelationship())
        assertNull(legacyContact.createdAt)

        // Duplicate phone normalization catches formatted variants
        val inputNormalized = FinoraDomainEngine.normalizePhoneNumber("+91 98765-43210")
        assertTrue(contacts.any { FinoraDomainEngine.normalizePhoneNumber(it.phoneNumber) == inputNormalized })

        // Recent activity sorting: Priya (80k) > Rahul (50k) > Amit (40k) > Legacy (5k)
        val sortedByRecent = contacts.sortedWith(
            compareByDescending<WorkspaceContactDoc> { c ->
                entries.filter { it.contactId == c.id }.maxOfOrNull { it.dateEpochMs }
                    ?: (c.createdAt?.toDate()?.time ?: 0L)
            }.thenBy { it.fullName.lowercase() }
        )
        assertEquals(listOf("ct_priya", "ct_rahul", "ct_amit", "ct_legacy"), sortedByRecent.map { it.id })

        // Aggregate summary across all parties
        val totalReceivable = balances.values.filter { it > 0L }.sum()
        val totalPayable = balances.values.filter { it < 0L }.sumOf { -it }
        assertEquals(750_000L, totalReceivable) // Rahul 5k + Legacy 2.5k
        assertEquals(600_000L, totalPayable)    // Priya 6k
    }
}
