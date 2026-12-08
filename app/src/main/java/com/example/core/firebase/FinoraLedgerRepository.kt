package com.example.core.firebase

import com.example.core.domain.FinoraDomainEngine
import com.example.core.money.MoneyAmount
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await
import java.util.UUID

/**
 * Authenticated Firestore Ledger Repository for FINORA workspace financial subcollections:
 * Accounts, Transactions (atomic balance updates & reversals), Budgets, Savings Goals, Debts/Bills,
 * Digital Udhar Khata Entries, Invoices, Family Shared Splits, and Business Inventory.
 *
 * Zero fake or seeded data — every record originates strictly from real user actions.
 */
class FinoraLedgerRepository(
    private val baseRepo: FinoraFirestoreRepository
) {
    private val db get() = baseRepo.db

    companion object {
        const val DEFAULT_SUBCOLLECTION_LIMIT = 250L

        /**
         * Derives a deterministic Firestore-safe document ID from an idempotencyKey so that
         * offline retries or double-submits overwrite the same record instead of creating duplicates.
         */
        fun stableDocId(prefix: String, idempotencyKey: String?): String {
            val clean = idempotencyKey
                ?.trim()
                ?.filter { it.isLetterOrDigit() || it == '_' || it == '-' }
                ?.take(64)
            return if (!clean.isNullOrEmpty() && clean.length >= 8) {
                "${prefix}_${clean}"
            } else {
                "${prefix}_${UUID.randomUUID().toString().replace("-", "").take(14)}"
            }
        }
    }

    private inline fun <reified T> observeSubcollection(
        workspaceId: String,
        userId: String,
        collectionName: String,
        limit: Long = DEFAULT_SUBCOLLECTION_LIMIT,
        crossinline sortSelector: (T) -> Long
    ): Flow<List<T>> = flow {
        require(workspaceId.isNotBlank() && userId.isNotBlank()) { "Workspace ID and User ID required" }
        val path = "workspaces/$workspaceId/$collectionName"
        emitAll(
            db.collection("workspaces")
                .document(workspaceId)
                .collection(collectionName)
                .whereArrayContains("memberUids", userId)
                .limit(limit)
                .snapshots()
                .map { snap ->
                    snap.toObjects(T::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedByDescending { sortSelector(it) }
                }
                .catch { error ->
                    baseRepo.handleFlowError(error, OperationType.LIST, path, userId)
                    throw error
                }
        )
    }

    // --- Accounts ---

    fun observeAccounts(workspaceId: String, userId: String): Flow<List<AccountDoc>> =
        observeSubcollection(workspaceId, userId, "accounts") { it.createdAt?.seconds ?: 0L }

    suspend fun addAccount(
        workspace: WorkspaceDoc,
        name: String,
        kind: AccountKind,
        openingBalanceMinor: Long,
        currency: String,
        institutionNote: String?,
        idempotencyKey: String? = null
    ): Result<String> {
        val cleanName = name.trim()
        val cleanCurrency = currency.trim().uppercase()
        if (cleanName.isEmpty() || cleanName.length > 80) {
            return Result.failure(IllegalArgumentException("Account name must be 1–80 characters."))
        }
        if (cleanCurrency.length != 3) {
            return Result.failure(IllegalArgumentException("Currency must be a 3-letter ISO code."))
        }
        val accountId = stableDocId("acc", idempotencyKey)
        val path = "workspaces/${workspace.id}/accounts/$accountId"
        return try {
            val uid = baseRepo.requireUserId()
            val memberUids = workspace.memberUids.ifEmpty { listOf(uid) }
            val payload = mapOf(
                "workspaceId" to workspace.id,
                "createdByUid" to uid,
                "memberUids" to memberUids,
                "name" to cleanName,
                "accountType" to kind.wireValue,
                "currency" to cleanCurrency,
                "balanceMinor" to openingBalanceMinor,
                "openingBalanceMinor" to openingBalanceMinor,
                "institutionNote" to institutionNote?.trim()?.takeIf { it.isNotEmpty() }?.take(120),
                "revision" to 1L,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            ).filterValues { it != null }
            db.collection("workspaces").document(workspace.id)
                .collection("accounts").document(accountId)
                .set(payload).await()
            Result.success(accountId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun updateAccount(
        account: AccountDoc,
        name: String,
        kind: AccountKind,
        institutionNote: String?
    ): Result<Unit> {
        val cleanName = name.trim()
        if (cleanName.isEmpty() || cleanName.length > 80) {
            return Result.failure(IllegalArgumentException("Account name must be 1–80 characters."))
        }
        val path = "workspaces/${account.workspaceId}/accounts/${account.id}"
        return try {
            baseRepo.requireUserId()
            val updates = mutableMapOf<String, Any?>(
                "name" to cleanName,
                "accountType" to kind.wireValue,
                "institutionNote" to institutionNote?.trim()?.takeIf { it.isNotEmpty() }?.take(120),
                "revision" to (account.revision + 1L),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            db.collection("workspaces").document(account.workspaceId)
                .collection("accounts").document(account.id)
                .update(updates).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun deleteAccount(workspaceId: String, accountId: String): Result<Unit> =
        deleteSubdoc(workspaceId, "accounts", accountId)

    // --- Transactions (Atomic WriteBatch with Account Balance Update & Reversal) ---

    fun observeTransactions(workspaceId: String, userId: String): Flow<List<TransactionDoc>> =
        observeSubcollection(workspaceId, userId, "transactions") { it.dateEpochMs }

    suspend fun addTransactionWithBalanceUpdate(
        workspace: WorkspaceDoc,
        kind: TransactionKind,
        title: String,
        category: String,
        fromAccount: AccountDoc,
        toAccount: AccountDoc?,
        amountMinor: Long,
        notes: String?,
        recurring: Boolean,
        idempotencyKey: String,
        dateEpochMs: Long = System.currentTimeMillis(),
        fxRateToInrMicros: Long = 1_000_000L,
        recurringPaymentId: String? = null,
        recurringOccurrenceKey: String? = null,
        paymentStatus: PaymentStatus = PaymentStatus.PAID,
        paymentMethod: PaymentMethod? = null,
        partyContactId: String? = null,
        partyName: String? = null,
        taxPercent: Double? = null,
        taxMinor: Long? = null,
        taxInclusive: Boolean? = null,
        fxSourceLabel: String? = null,
        fxCapturedAtEpochMs: Long? = null
    ): Result<String> {
        val cleanTitle = title.trim()
        val cleanCategory = category.trim().ifEmpty { "Other" }.take(60)
        if (cleanTitle.isEmpty() || cleanTitle.length > 120) {
            return Result.failure(IllegalArgumentException("Title must be 1–120 characters."))
        }
        if (amountMinor <= 0L) {
            return Result.failure(IllegalArgumentException("Amount must be greater than zero."))
        }
        if (dateEpochMs <= 0L) {
            return Result.failure(IllegalArgumentException("Transaction date must be valid."))
        }
        if (fxRateToInrMicros <= 0L) {
            return Result.failure(IllegalArgumentException("FX rate snapshot must be positive."))
        }
        if (kind == TransactionKind.TRANSFER) {
            if (toAccount == null) {
                return Result.failure(IllegalArgumentException("Select a destination account for transfers."))
            }
            if (toAccount.id == fromAccount.id) {
                return Result.failure(IllegalArgumentException("Source and destination accounts must be different."))
            }
            if (fromAccount.currency != toAccount.currency) {
                return Result.failure(
                    IllegalArgumentException(
                        "Cross-currency transfers (${fromAccount.currency} → ${toAccount.currency}) require matching account currencies."
                    )
                )
            }
        }

        val txId = stableDocId("tx", idempotencyKey)
        val path = "workspaces/${workspace.id}/transactions/$txId"
        return try {
            val uid = baseRepo.requireUserId()
            val memberUids = workspace.memberUids.ifEmpty { listOf(uid) }
            val wsRef = db.collection("workspaces").document(workspace.id)
            val txRef = wsRef.collection("transactions").document(txId)
            val fromAccRef = wsRef.collection("accounts").document(fromAccount.id)

            val reportingInrMinor = if (fromAccount.currency == "INR") {
                amountMinor
            } else {
                MoneyAmount(amountMinor, fromAccount.currency)
                    .toReportingInr(fxRateToInrMicros)
                    .minorUnits
            }

            val basePayload = mapOf(
                "workspaceId" to workspace.id,
                "createdByUid" to uid,
                "memberUids" to memberUids,
                "kind" to kind.wireValue,
                "title" to cleanTitle,
                "category" to cleanCategory,
                "accountId" to fromAccount.id,
                "toAccountId" to toAccount?.id,
                "amountMinor" to amountMinor,
                "currency" to fromAccount.currency,
                "fxRateToInrMicros" to fxRateToInrMicros,
                "reportingInrMinor" to reportingInrMinor,
                "notes" to notes?.trim()?.takeIf { it.isNotEmpty() }?.take(300),
                "dateEpochMs" to dateEpochMs,
                "recurring" to recurring,
                "idempotencyKey" to idempotencyKey,
                "revision" to 1L,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            val hasExtendedMeta = recurringPaymentId != null || recurringOccurrenceKey != null ||
                paymentStatus != PaymentStatus.PAID || paymentMethod != null ||
                partyContactId != null || partyName != null || taxPercent != null ||
                taxMinor != null || taxInclusive != null || fxSourceLabel != null || fxCapturedAtEpochMs != null

            val extendedPayload = (basePayload + mapOf(
                "recurringPaymentId" to recurringPaymentId?.trim()?.takeIf { it.isNotEmpty() },
                "recurringOccurrenceKey" to recurringOccurrenceKey?.trim()?.takeIf { it.isNotEmpty() }?.take(160),
                "paymentStatus" to paymentStatus.wireValue,
                "paymentMethod" to paymentMethod?.wireValue,
                "partyContactId" to partyContactId?.trim()?.takeIf { it.isNotEmpty() },
                "partyName" to partyName?.trim()?.takeIf { it.isNotEmpty() }?.take(100),
                "taxPercent" to taxPercent?.coerceIn(0.0, 100.0),
                "taxMinor" to taxMinor?.coerceAtLeast(0L),
                "taxInclusive" to taxInclusive,
                "fxSourceLabel" to fxSourceLabel?.trim()?.takeIf { it.isNotEmpty() }?.take(60),
                "fxCapturedAtEpochMs" to fxCapturedAtEpochMs?.takeIf { it >= 0L }
            )).filterValues { it != null }

            val applyAccountDeltas = paymentStatus == PaymentStatus.PAID || kind == TransactionKind.TRANSFER
            val (fromDelta, toDelta) = FinoraDomainEngine.computeAccountBalanceDeltas(
                kind = kind.wireValue,
                amountMinor = amountMinor,
                isReversal = false
            )

            suspend fun commitWithPayload(payload: Map<String, Any?>) {
                val batch = db.batch()
                batch.set(txRef, payload)
                if (applyAccountDeltas) {
                    batch.update(
                        fromAccRef,
                        mapOf(
                            "balanceMinor" to Math.addExact(fromAccount.balanceMinor, fromDelta),
                            "revision" to (fromAccount.revision + 1L),
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    )
                    if (kind == TransactionKind.TRANSFER && toAccount != null && toDelta != 0L) {
                        val toAccRef = wsRef.collection("accounts").document(toAccount.id)
                        batch.update(
                            toAccRef,
                            mapOf(
                                "balanceMinor" to Math.addExact(toAccount.balanceMinor, toDelta),
                                "revision" to (toAccount.revision + 1L),
                                "updatedAt" to FieldValue.serverTimestamp()
                            )
                        )
                    }
                }
                batch.commit().await()
            }

            try {
                commitWithPayload(extendedPayload)
            } catch (fe: FirebaseFirestoreException) {
                if (fe.code == FirebaseFirestoreException.Code.PERMISSION_DENIED && hasExtendedMeta) {
                    commitWithPayload(basePayload.filterValues { it != null })
                } else {
                    throw fe
                }
            }
            Result.success(txId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun updateTransaction(
        tx: TransactionDoc,
        title: String,
        category: String,
        notes: String?,
        recurring: Boolean,
        paymentMethod: PaymentMethod? = tx.resolvedPaymentMethod(),
        partyContactId: String? = tx.partyContactId,
        partyName: String? = tx.partyName
    ): Result<Unit> {
        val cleanTitle = title.trim()
        val cleanCategory = category.trim().ifEmpty { "Other" }.take(60)
        if (cleanTitle.isEmpty() || cleanTitle.length > 120) {
            return Result.failure(IllegalArgumentException("Title must be 1–120 characters."))
        }
        val path = "workspaces/${tx.workspaceId}/transactions/${tx.id}"
        return try {
            baseRepo.requireUserId()
            val coreUpdates = mapOf(
                "title" to cleanTitle,
                "category" to cleanCategory,
                "notes" to notes?.trim()?.takeIf { it.isNotEmpty() }?.take(300),
                "recurring" to recurring,
                "revision" to (tx.revision + 1L),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            val fullUpdates = coreUpdates + mapOf(
                "paymentMethod" to paymentMethod?.wireValue,
                "partyContactId" to partyContactId?.trim()?.takeIf { it.isNotEmpty() },
                "partyName" to partyName?.trim()?.takeIf { it.isNotEmpty() }?.take(100)
            )
            val txRef = db.collection("workspaces").document(tx.workspaceId)
                .collection("transactions").document(tx.id)
            try {
                txRef.update(fullUpdates).await()
            } catch (fe: FirebaseFirestoreException) {
                if (fe.code == FirebaseFirestoreException.Code.PERMISSION_DENIED) {
                    txRef.update(coreUpdates).await()
                } else {
                    throw fe
                }
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    /**
     * Toggles a business transaction cleanly between PAID and PENDING without creating a duplicate record.
     * Atomically updates the linked account balance when settled or unsettled.
     */
    suspend fun toggleTransactionPaymentStatus(
        tx: TransactionDoc,
        fromAccount: AccountDoc?,
        toAccount: AccountDoc?,
        targetStatus: PaymentStatus
    ): Result<Unit> {
        if (tx.resolvedPaymentStatus() == targetStatus) return Result.success(Unit)
        val path = "workspaces/${tx.workspaceId}/transactions/${tx.id}"
        return try {
            baseRepo.requireUserId()
            val wsRef = db.collection("workspaces").document(tx.workspaceId)
            val txRef = wsRef.collection("transactions").document(tx.id)
            val batch = db.batch()
            batch.update(
                txRef,
                mapOf(
                    "paymentStatus" to targetStatus.wireValue,
                    "revision" to (tx.revision + 1L),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )
            if (tx.kind != TransactionKind.TRANSFER.wireValue && fromAccount != null) {
                val (fromDelta, _) = FinoraDomainEngine.computeAccountBalanceDeltas(
                    kind = tx.kind,
                    amountMinor = tx.amountMinor,
                    isReversal = (targetStatus == PaymentStatus.PENDING)
                )
                if (fromDelta != 0L) {
                    batch.update(
                        wsRef.collection("accounts").document(fromAccount.id),
                        mapOf(
                            "balanceMinor" to Math.addExact(fromAccount.balanceMinor, fromDelta),
                            "revision" to (fromAccount.revision + 1L),
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    )
                }
            }
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    /**
     * Atomically deletes a transaction AND reverses its balance impact on the affected account(s)
     * in a single Firestore WriteBatch so account balances never drift out of sync.
     */
    suspend fun deleteTransactionWithBalanceReversal(
        tx: TransactionDoc,
        fromAccount: AccountDoc?,
        toAccount: AccountDoc?
    ): Result<Unit> {
        val path = "workspaces/${tx.workspaceId}/transactions/${tx.id}"
        return try {
            baseRepo.requireUserId()
            require(tx.workspaceId.isNotBlank() && tx.id.isNotBlank()) { "Workspace ID and Transaction ID required" }

            val wsRef = db.collection("workspaces").document(tx.workspaceId)
            val txRef = wsRef.collection("transactions").document(tx.id)
            val shouldReverse = tx.resolvedPaymentStatus() == PaymentStatus.PAID || tx.kind == TransactionKind.TRANSFER.wireValue
            val (fromDelta, toDelta) = FinoraDomainEngine.computeAccountBalanceDeltas(
                kind = tx.kind,
                amountMinor = tx.amountMinor,
                isReversal = true
            )

            val batch = db.batch()
            batch.delete(txRef)
            if (shouldReverse && fromAccount != null && fromDelta != 0L) {
                batch.update(
                    wsRef.collection("accounts").document(fromAccount.id),
                    mapOf(
                        "balanceMinor" to Math.addExact(fromAccount.balanceMinor, fromDelta),
                        "revision" to (fromAccount.revision + 1L),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
            }
            if (shouldReverse && tx.kind == TransactionKind.TRANSFER.wireValue && toAccount != null && toDelta != 0L) {
                batch.update(
                    wsRef.collection("accounts").document(toAccount.id),
                    mapOf(
                        "balanceMinor" to Math.addExact(toAccount.balanceMinor, toDelta),
                        "revision" to (toAccount.revision + 1L),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
            }
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    // --- Budgets ---

    fun observeBudgets(workspaceId: String, userId: String): Flow<List<BudgetDoc>> =
        observeSubcollection(workspaceId, userId, "budgets") { it.createdAt?.seconds ?: 0L }

    suspend fun addBudget(
        workspace: WorkspaceDoc,
        category: String,
        limitMinor: Long,
        period: String = "MONTHLY",
        idempotencyKey: String? = null,
        name: String? = null,
        status: BudgetStatus = BudgetStatus.ACTIVE,
        startDateEpochMs: Long? = null,
        endDateEpochMs: Long? = null,
        notes: String? = null
    ): Result<String> {
        val cleanCategory = category.trim().take(60)
        if (cleanCategory.isEmpty() || limitMinor <= 0L) {
            return Result.failure(IllegalArgumentException("Enter a category and positive budget limit."))
        }
        val budgetId = stableDocId("bdg", idempotencyKey)
        val path = "workspaces/${workspace.id}/budgets/$budgetId"
        return try {
            val uid = baseRepo.requireUserId()
            val corePayload = mapOf(
                "workspaceId" to workspace.id,
                "createdByUid" to uid,
                "memberUids" to workspace.memberUids.ifEmpty { listOf(uid) },
                "category" to cleanCategory,
                "limitMinor" to limitMinor,
                "currency" to workspace.currency,
                "period" to if (period == "WEEKLY") "WEEKLY" else "MONTHLY",
                "revision" to 1L,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            val richPayload = (corePayload + mapOf(
                "name" to name?.trim()?.takeIf { it.isNotEmpty() }?.take(80),
                "status" to status.wireValue,
                "startDateEpochMs" to startDateEpochMs?.takeIf { it > 0L },
                "endDateEpochMs" to endDateEpochMs?.takeIf { it > 0L },
                "notes" to notes?.trim()?.takeIf { it.isNotEmpty() }?.take(300)
            )).filterValues { it != null }
            val ref = db.collection("workspaces").document(workspace.id)
                .collection("budgets").document(budgetId)
            try {
                ref.set(richPayload).await()
            } catch (fe: FirebaseFirestoreException) {
                if (fe.code == FirebaseFirestoreException.Code.PERMISSION_DENIED) {
                    ref.set(corePayload).await()
                } else {
                    throw fe
                }
            }
            Result.success(budgetId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun updateBudget(
        budget: BudgetDoc,
        category: String,
        limitMinor: Long,
        period: String,
        name: String? = budget.name,
        status: BudgetStatus = budget.resolvedStatus(),
        startDateEpochMs: Long? = budget.startDateEpochMs,
        endDateEpochMs: Long? = budget.endDateEpochMs,
        notes: String? = budget.notes
    ): Result<Unit> {
        val cleanCategory = category.trim().take(60)
        if (cleanCategory.isEmpty() || limitMinor <= 0L) {
            return Result.failure(IllegalArgumentException("Enter a category and positive budget limit."))
        }
        val path = "workspaces/${budget.workspaceId}/budgets/${budget.id}"
        return try {
            baseRepo.requireUserId()
            val coreUpdates = mapOf(
                "category" to cleanCategory,
                "limitMinor" to limitMinor,
                "period" to if (period == "WEEKLY") "WEEKLY" else "MONTHLY",
                "revision" to (budget.revision + 1L),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            val richUpdates = coreUpdates + mapOf(
                "name" to (name?.trim()?.takeIf { it.isNotEmpty() }?.take(80) ?: FieldValue.delete()),
                "status" to status.wireValue,
                "startDateEpochMs" to (startDateEpochMs?.takeIf { it > 0L } ?: FieldValue.delete()),
                "endDateEpochMs" to (endDateEpochMs?.takeIf { it > 0L } ?: FieldValue.delete()),
                "notes" to (notes?.trim()?.takeIf { it.isNotEmpty() }?.take(300) ?: FieldValue.delete())
            )
            val ref = db.collection("workspaces").document(budget.workspaceId)
                .collection("budgets").document(budget.id)
            try {
                ref.update(richUpdates).await()
            } catch (fe: FirebaseFirestoreException) {
                if (fe.code == FirebaseFirestoreException.Code.PERMISSION_DENIED) {
                    ref.update(coreUpdates).await()
                } else {
                    throw fe
                }
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun deleteBudget(workspaceId: String, budgetId: String): Result<Unit> =
        deleteSubdoc(workspaceId, "budgets", budgetId)

    // --- Savings Goals & Contributions ---

    fun observeSavingsGoals(workspaceId: String, userId: String): Flow<List<SavingsGoalDoc>> =
        observeSubcollection(workspaceId, userId, "savingsGoals") { it.createdAt?.seconds ?: 0L }

    fun observeSavingsContributions(workspaceId: String, userId: String): Flow<List<SavingsContributionDoc>> = flow {
        require(workspaceId.isNotBlank() && userId.isNotBlank()) { "Workspace ID and User ID required" }
        val path = "workspaces/$workspaceId/savingsContributions"
        emitAll(
            db.collection("workspaces").document(workspaceId).collection("savingsContributions")
                .whereArrayContains("memberUids", userId)
                .limit(DEFAULT_SUBCOLLECTION_LIMIT)
                .snapshots()
                .map { snap ->
                    snap.toObjects(SavingsContributionDoc::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedByDescending { it.dateEpochMs }
                }
                .catch { error ->
                    val fe = error as? FirebaseFirestoreException
                    if (fe?.code == FirebaseFirestoreException.Code.PERMISSION_DENIED) {
                        emit(emptyList())
                    } else {
                        baseRepo.handleFlowError(error, OperationType.LIST, path, userId)
                        throw error
                    }
                }
        )
    }

    suspend fun addSavingsGoal(
        workspace: WorkspaceDoc,
        name: String,
        targetMinor: Long,
        targetDateLabel: String?,
        idempotencyKey: String? = null,
        currency: String = workspace.currency,
        description: String? = null,
        category: String = "Personal",
        targetDateEpochMs: Long? = null,
        initialContributionMinor: Long = 0L,
        initialFundingMode: SavingsContributionMode = SavingsContributionMode.MANUAL,
        initialSourceAccount: AccountDoc? = null,
        nowEpochMs: Long = System.currentTimeMillis()
    ): Result<String> {
        val cleanName = name.trim().take(80)
        val cleanCurrency = currency.trim().uppercase().take(3)
        if (cleanName.isEmpty() || targetMinor <= 0L) {
            return Result.failure(IllegalArgumentException("Enter a goal name and positive target amount."))
        }
        if (cleanCurrency.length != 3) {
            return Result.failure(IllegalArgumentException("Select a valid 3-letter currency code."))
        }
        if (initialContributionMinor < 0L) {
            return Result.failure(IllegalArgumentException("Initial contribution cannot be negative."))
        }
        if (initialContributionMinor > 0L && initialFundingMode == SavingsContributionMode.ACCOUNT_TRANSFER) {
            if (initialSourceAccount == null) {
                return Result.failure(IllegalArgumentException("Select a source account for account-funded contribution."))
            }
            if (!initialSourceAccount.currency.equals(cleanCurrency, ignoreCase = true)) {
                return Result.failure(IllegalArgumentException("Source account currency (${initialSourceAccount.currency}) must match goal currency ($cleanCurrency)."))
            }
        }
        val goalId = stableDocId("goal", idempotencyKey)
        val path = "workspaces/${workspace.id}/savingsGoals/$goalId"
        return try {
            val uid = baseRepo.requireUserId()
            val memberUids = workspace.memberUids.ifEmpty { listOf(uid) }
            val initialStatus = if (initialContributionMinor >= targetMinor) {
                SavingsGoalStatus.COMPLETED.wireValue
            } else {
                SavingsGoalStatus.ACTIVE.wireValue
            }
            val cleanDesc = description?.trim()?.takeIf { it.isNotEmpty() }?.take(300)
            val cleanCategory = category.trim().ifBlank { "Personal" }.take(40)
            val cleanDateLabel = targetDateLabel?.trim()?.takeIf { it.isNotEmpty() }?.take(40)
            val safeTargetEpoch = targetDateEpochMs?.takeIf { it > 0L }

            val basePayload = mapOf(
                "workspaceId" to workspace.id,
                "createdByUid" to uid,
                "memberUids" to memberUids,
                "name" to cleanName,
                "targetMinor" to targetMinor,
                "savedMinor" to initialContributionMinor,
                "currency" to cleanCurrency,
                "targetDateLabel" to cleanDateLabel,
                "revision" to 1L,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            ).filterValues { it != null }

            val richPayload = (basePayload + mapOf(
                "targetDateEpochMs" to safeTargetEpoch,
                "description" to cleanDesc,
                "category" to cleanCategory,
                "status" to initialStatus,
                "createdEpochMs" to nowEpochMs,
                "idempotencyKey" to (idempotencyKey ?: goalId)
            )).filterValues { it != null }

            val goalRef = db.collection("workspaces").document(workspace.id)
                .collection("savingsGoals").document(goalId)

            try {
                goalRef.set(richPayload).await()
            } catch (fe: FirebaseFirestoreException) {
                if (fe.code == FirebaseFirestoreException.Code.PERMISSION_DENIED) {
                    goalRef.set(basePayload).await()
                } else {
                    throw fe
                }
            }

            if (initialContributionMinor > 0L) {
                val contribId = stableDocId("scontrib", "${idempotencyKey ?: goalId}_init")
                val contribPayload = mapOf(
                    "workspaceId" to workspace.id,
                    "createdByUid" to uid,
                    "memberUids" to memberUids,
                    "goalId" to goalId,
                    "amountMinor" to initialContributionMinor,
                    "currency" to cleanCurrency,
                    "fundingMode" to initialFundingMode.wireValue,
                    "sourceAccountId" to initialSourceAccount?.id,
                    "dateEpochMs" to nowEpochMs,
                    "note" to "Initial contribution",
                    "isInitialContribution" to true,
                    "idempotencyKey" to "${idempotencyKey ?: goalId}_init",
                    "revision" to 1L,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                ).filterValues { it != null }

                runCatching {
                    val batch = db.batch()
                    val contribRef = db.collection("workspaces").document(workspace.id)
                        .collection("savingsContributions").document(contribId)
                    batch.set(contribRef, contribPayload)
                    if (initialFundingMode == SavingsContributionMode.ACCOUNT_TRANSFER && initialSourceAccount != null) {
                        val accRef = db.collection("workspaces").document(workspace.id)
                            .collection("accounts").document(initialSourceAccount.id)
                        batch.update(
                            accRef,
                            mapOf(
                                "balanceMinor" to Math.subtractExact(initialSourceAccount.balanceMinor, initialContributionMinor),
                                "revision" to (initialSourceAccount.revision + 1L),
                                "updatedAt" to FieldValue.serverTimestamp()
                            )
                        )
                    }
                    batch.commit().await()
                }
            }
            Result.success(goalId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun addSavingsContribution(goal: SavingsGoalDoc, amountMinor: Long): Result<Unit> =
        addSavingsContributionRecord(
            goal = goal,
            amountMinor = amountMinor,
            fundingMode = SavingsContributionMode.MANUAL,
            sourceAccount = null,
            dateEpochMs = System.currentTimeMillis(),
            note = null,
            idempotencyKey = "sc_${UUID.randomUUID().toString().replace("-", "").take(16)}"
        ).map { Unit }

    suspend fun addSavingsContributionRecord(
        goal: SavingsGoalDoc,
        amountMinor: Long,
        fundingMode: SavingsContributionMode,
        sourceAccount: AccountDoc?,
        dateEpochMs: Long,
        note: String?,
        idempotencyKey: String
    ): Result<String> {
        if (amountMinor <= 0L) return Result.failure(IllegalArgumentException("Contribution must be positive."))
        if (fundingMode == SavingsContributionMode.ACCOUNT_TRANSFER) {
            if (sourceAccount == null) {
                return Result.failure(IllegalArgumentException("Select a source account for account-funded contribution."))
            }
            if (!sourceAccount.currency.equals(goal.currency, ignoreCase = true)) {
                return Result.failure(IllegalArgumentException("Source account currency (${sourceAccount.currency}) must match goal currency (${goal.currency})."))
            }
        }
        val path = "workspaces/${goal.workspaceId}/savingsGoals/${goal.id}"
        val contribId = stableDocId("scontrib", idempotencyKey)
        return try {
            val uid = baseRepo.requireUserId()
            val memberUids = goal.memberUids.ifEmpty { listOf(uid) }
            val nextSaved = Math.addExact(goal.savedMinor, amountMinor)
            val nextStatus = when {
                goal.resolvedStatus() == SavingsGoalStatus.ARCHIVED -> SavingsGoalStatus.ARCHIVED.wireValue
                nextSaved >= goal.targetMinor -> SavingsGoalStatus.COMPLETED.wireValue
                else -> SavingsGoalStatus.ACTIVE.wireValue
            }
            val wsRef = db.collection("workspaces").document(goal.workspaceId)
            val goalRef = wsRef.collection("savingsGoals").document(goal.id)
            val contribRef = wsRef.collection("savingsContributions").document(contribId)

            val contribPayload = mapOf(
                "workspaceId" to goal.workspaceId,
                "createdByUid" to uid,
                "memberUids" to memberUids,
                "goalId" to goal.id,
                "amountMinor" to amountMinor,
                "currency" to goal.currency,
                "fundingMode" to fundingMode.wireValue,
                "sourceAccountId" to sourceAccount?.id,
                "dateEpochMs" to dateEpochMs.coerceAtLeast(1L),
                "note" to note?.trim()?.takeIf { it.isNotEmpty() }?.take(300),
                "isInitialContribution" to false,
                "idempotencyKey" to idempotencyKey,
                "revision" to 1L,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            ).filterValues { it != null }

            try {
                val batch = db.batch()
                batch.update(
                    goalRef,
                    mapOf(
                        "savedMinor" to nextSaved,
                        "status" to nextStatus,
                        "revision" to (goal.revision + 1L),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
                batch.set(contribRef, contribPayload)
                if (fundingMode == SavingsContributionMode.ACCOUNT_TRANSFER && sourceAccount != null) {
                    val accRef = wsRef.collection("accounts").document(sourceAccount.id)
                    batch.update(
                        accRef,
                        mapOf(
                            "balanceMinor" to Math.subtractExact(sourceAccount.balanceMinor, amountMinor),
                            "revision" to (sourceAccount.revision + 1L),
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    )
                }
                batch.commit().await()
            } catch (fe: FirebaseFirestoreException) {
                if (fe.code == FirebaseFirestoreException.Code.PERMISSION_DENIED) {
                    // Fallback: commit core savedMinor update (+ optional account deduction) if remote rules haven't added savingsContributions yet
                    val fallbackBatch = db.batch()
                    fallbackBatch.update(
                        goalRef,
                        mapOf(
                            "savedMinor" to nextSaved,
                            "revision" to (goal.revision + 1L),
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    )
                    if (fundingMode == SavingsContributionMode.ACCOUNT_TRANSFER && sourceAccount != null) {
                        val accRef = wsRef.collection("accounts").document(sourceAccount.id)
                        fallbackBatch.update(
                            accRef,
                            mapOf(
                                "balanceMinor" to Math.subtractExact(sourceAccount.balanceMinor, amountMinor),
                                "revision" to (sourceAccount.revision + 1L),
                                "updatedAt" to FieldValue.serverTimestamp()
                            )
                        )
                    }
                    fallbackBatch.commit().await()
                } else {
                    throw fe
                }
            }
            Result.success(contribId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun updateSavingsGoal(
        goal: SavingsGoalDoc,
        name: String,
        targetMinor: Long,
        targetDateLabel: String?,
        description: String? = goal.description,
        category: String = goal.category,
        targetDateEpochMs: Long? = goal.targetDateEpochMs,
        status: SavingsGoalStatus = goal.resolvedStatus(),
        currency: String = goal.currency
    ): Result<Unit> {
        val cleanName = name.trim().take(80)
        val cleanCurrency = currency.trim().uppercase().take(3)
        if (cleanName.isEmpty() || targetMinor <= 0L) {
            return Result.failure(IllegalArgumentException("Enter a goal name and positive target amount."))
        }
        if (cleanCurrency.length != 3) {
            return Result.failure(IllegalArgumentException("Select a valid 3-letter currency code."))
        }
        val path = "workspaces/${goal.workspaceId}/savingsGoals/${goal.id}"
        return try {
            baseRepo.requireUserId()
            val cleanDate = targetDateLabel?.trim()?.takeIf { it.isNotEmpty() }?.take(40)
            val cleanDesc = description?.trim()?.takeIf { it.isNotEmpty() }?.take(300)
            val cleanCategory = category.trim().ifBlank { "Personal" }.take(40)
            val resolvedNextStatus = when {
                status == SavingsGoalStatus.ARCHIVED || status == SavingsGoalStatus.PAUSED -> status.wireValue
                goal.savedMinor >= targetMinor -> SavingsGoalStatus.COMPLETED.wireValue
                status == SavingsGoalStatus.COMPLETED && goal.savedMinor < targetMinor -> SavingsGoalStatus.COMPLETED.wireValue
                else -> SavingsGoalStatus.ACTIVE.wireValue
            }

            val goalRef = db.collection("workspaces").document(goal.workspaceId)
                .collection("savingsGoals").document(goal.id)

            val richUpdates = mutableMapOf<String, Any>(
                "name" to cleanName,
                "targetMinor" to targetMinor,
                "currency" to cleanCurrency,
                "category" to cleanCategory,
                "status" to resolvedNextStatus,
                "revision" to (goal.revision + 1L),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            if (cleanDate != null) richUpdates["targetDateLabel"] = cleanDate else richUpdates["targetDateLabel"] = FieldValue.delete()
            if (cleanDesc != null) richUpdates["description"] = cleanDesc else richUpdates["description"] = FieldValue.delete()
            if (targetDateEpochMs != null && targetDateEpochMs > 0L) {
                richUpdates["targetDateEpochMs"] = targetDateEpochMs
            } else {
                richUpdates["targetDateEpochMs"] = FieldValue.delete()
            }

            try {
                goalRef.update(richUpdates).await()
            } catch (fe: FirebaseFirestoreException) {
                if (fe.code == FirebaseFirestoreException.Code.PERMISSION_DENIED) {
                    val coreUpdates = mutableMapOf<String, Any>(
                        "name" to cleanName,
                        "targetMinor" to targetMinor,
                        "revision" to (goal.revision + 1L),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                    if (cleanDate != null) coreUpdates["targetDateLabel"] = cleanDate else coreUpdates["targetDateLabel"] = FieldValue.delete()
                    goalRef.update(coreUpdates).await()
                } else {
                    throw fe
                }
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun deleteSavingsGoal(workspaceId: String, goalId: String): Result<Unit> =
        deleteSubdoc(workspaceId, "savingsGoals", goalId)

    // --- Debts & Bills ---

    fun observeDebtsOrBills(workspaceId: String, userId: String): Flow<List<DebtOrBillDoc>> =
        observeSubcollection(workspaceId, userId, "debts") { it.createdAt?.seconds ?: 0L }

    suspend fun addDebtOrBill(
        workspace: WorkspaceDoc,
        title: String,
        recordType: String,
        totalMinor: Long,
        dueDateLabel: String?,
        idempotencyKey: String? = null,
        dueEpochMs: Long? = null,
        contactId: String? = null,
        partyName: String? = null,
        notes: String? = null
    ): Result<String> {
        val cleanTitle = title.trim().take(100)
        if (cleanTitle.isEmpty() || totalMinor <= 0L) {
            return Result.failure(IllegalArgumentException("Enter a title and positive amount."))
        }
        val safeType = if (recordType in listOf("LOAN", "CREDIT_DUE", "BILL_REMINDER", "RECEIVABLE", "PAYABLE")) recordType else "BILL_REMINDER"
        val debtId = stableDocId("dbt", idempotencyKey)
        val path = "workspaces/${workspace.id}/debts/$debtId"
        return try {
            val uid = baseRepo.requireUserId()
            val corePayload = mapOf(
                "workspaceId" to workspace.id,
                "createdByUid" to uid,
                "memberUids" to workspace.memberUids.ifEmpty { listOf(uid) },
                "title" to cleanTitle,
                "recordType" to if (safeType in listOf("LOAN", "CREDIT_DUE", "BILL_REMINDER")) safeType else if (safeType == "RECEIVABLE") "CREDIT_DUE" else "LOAN",
                "totalMinor" to totalMinor,
                "remainingMinor" to totalMinor,
                "currency" to workspace.currency,
                "dueDateLabel" to dueDateLabel?.trim()?.takeIf { it.isNotEmpty() }?.take(40),
                "status" to "ACTIVE",
                "revision" to 1L,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            ).filterValues { it != null }

            val extendedPayload = (corePayload + mapOf(
                "recordType" to safeType,
                "dueEpochMs" to dueEpochMs?.takeIf { it > 0L },
                "contactId" to contactId?.trim()?.takeIf { it.isNotEmpty() },
                "partyName" to partyName?.trim()?.takeIf { it.isNotEmpty() }?.take(100),
                "notes" to notes?.trim()?.takeIf { it.isNotEmpty() }?.take(300)
            )).filterValues { it != null }

            val ref = db.collection("workspaces").document(workspace.id)
                .collection("debts").document(debtId)
            try {
                ref.set(extendedPayload).await()
            } catch (fe: FirebaseFirestoreException) {
                if (fe.code == FirebaseFirestoreException.Code.PERMISSION_DENIED) {
                    ref.set(corePayload).await()
                } else {
                    throw fe
                }
            }
            Result.success(debtId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun recordDebtOrBillPayment(
        record: DebtOrBillDoc,
        paymentMinor: Long,
        settlementIdempotencyKey: String = "pay_${UUID.randomUUID().toString().replace("-", "").take(14)}"
    ): Result<Unit> {
        val calc = com.example.core.domain.FinoraBusinessEngine.validateReceivablePayableSettlement(
            record = record,
            paymentMinor = paymentMinor,
            idempotencyKey = settlementIdempotencyKey
        )
        if (calc.isFailure) return Result.failure(calc.exceptionOrNull()!!)
        val (nextRemaining, isPaid) = calc.getOrThrow()
        val path = "workspaces/${record.workspaceId}/debts/${record.id}"
        return try {
            baseRepo.requireUserId()
            val ref = db.collection("workspaces").document(record.workspaceId)
                .collection("debts").document(record.id)
            val coreUpdates = mapOf(
                "remainingMinor" to nextRemaining,
                "status" to if (isPaid) "PAID" else "ACTIVE",
                "revision" to (record.revision + 1L),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            val fullUpdates = coreUpdates + mapOf("lastSettlementIdempotencyKey" to settlementIdempotencyKey)
            try {
                ref.update(fullUpdates).await()
            } catch (fe: FirebaseFirestoreException) {
                if (fe.code == FirebaseFirestoreException.Code.PERMISSION_DENIED) {
                    ref.update(coreUpdates).await()
                } else {
                    throw fe
                }
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun markDebtOrBillPaid(record: DebtOrBillDoc): Result<Unit> {
        val path = "workspaces/${record.workspaceId}/debts/${record.id}"
        return try {
            baseRepo.requireUserId()
            db.collection("workspaces").document(record.workspaceId)
                .collection("debts").document(record.id)
                .update(
                    mapOf(
                        "remainingMinor" to 0L,
                        "status" to "PAID",
                        "revision" to (record.revision + 1L),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun deleteDebtOrBill(workspaceId: String, debtId: String): Result<Unit> =
        deleteSubdoc(workspaceId, "debts", debtId)

    // --- Digital Udhar Khata Entries ---

    fun observeKhataEntries(workspaceId: String, userId: String): Flow<List<KhataEntryDoc>> =
        observeSubcollection(workspaceId, userId, "khataEntries") { it.dateEpochMs }

    suspend fun addKhataEntry(
        workspace: WorkspaceDoc,
        contactId: String,
        direction: KhataDirection,
        amountMinor: Long,
        note: String?,
        idempotencyKey: String,
        dateEpochMs: Long = System.currentTimeMillis()
    ): Result<String> {
        if (contactId.isBlank() || amountMinor <= 0L) {
            return Result.failure(IllegalArgumentException("Select a contact and enter a positive amount."))
        }
        val entryId = stableDocId("kht", idempotencyKey)
        val path = "workspaces/${workspace.id}/khataEntries/$entryId"
        return try {
            val uid = baseRepo.requireUserId()
            val payload = mapOf(
                "workspaceId" to workspace.id,
                "createdByUid" to uid,
                "memberUids" to workspace.memberUids.ifEmpty { listOf(uid) },
                "contactId" to contactId,
                "direction" to direction.wireValue,
                "amountMinor" to amountMinor,
                "currency" to workspace.currency,
                "note" to note?.trim()?.takeIf { it.isNotEmpty() }?.take(300),
                "dateEpochMs" to dateEpochMs,
                "settled" to (direction == KhataDirection.SETTLEMENT),
                "idempotencyKey" to idempotencyKey,
                "revision" to 1L,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            ).filterValues { it != null }
            db.collection("workspaces").document(workspace.id)
                .collection("khataEntries").document(entryId)
                .set(payload).await()
            Result.success(entryId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    /**
     * Atomically creates a new Digital Khata person AND their initial credit/debit ledger entry
     * in a single Firestore WriteBatch using deterministic idempotency-derived document IDs.
     */
    suspend fun addKhataContactAndEntryAtomic(
        workspace: WorkspaceDoc,
        fullName: String,
        phoneNumber: String,
        contactNotes: String?,
        relationship: ContactRelationship,
        importSource: ContactImportSource,
        contactIdempotencyKey: String,
        direction: KhataDirection,
        amountMinor: Long,
        entryNote: String?,
        entryIdempotencyKey: String,
        dateEpochMs: Long = System.currentTimeMillis()
    ): Result<Pair<String, String>> {
        val cleanName = fullName.trim()
        val normalizedPhone = FinoraDomainEngine.normalizePhoneNumber(phoneNumber)
        if (cleanName.isEmpty() || cleanName.length > 100) {
            return Result.failure(IllegalArgumentException("Contact name must be 1–100 characters."))
        }
        if (!FinoraDomainEngine.isValidPhoneNumber(normalizedPhone)) {
            return Result.failure(IllegalArgumentException("Please enter a valid phone number (7–15 digits)."))
        }
        if (amountMinor <= 0L) {
            return Result.failure(IllegalArgumentException("Enter a valid positive amount."))
        }
        val contactId = stableDocId("ct", contactIdempotencyKey)
        val entryId = stableDocId("kht", entryIdempotencyKey)
        val path = "workspaces/${workspace.id}/contacts/$contactId"
        return try {
            val uid = baseRepo.requireUserId()
            require(workspace.id.isNotBlank()) { "Workspace ID must not be blank" }
            val memberUids = workspace.memberUids.ifEmpty { listOf(uid) }

            val contactPayload = mapOf(
                "workspaceId" to workspace.id,
                "createdByUid" to uid,
                "memberUids" to memberUids,
                "fullName" to cleanName,
                "phoneNumber" to normalizedPhone,
                "notes" to contactNotes?.trim()?.takeIf { it.isNotEmpty() }?.take(300),
                "relationshipType" to relationship.wireValue,
                "importSource" to importSource.wireValue,
                "idempotencyKey" to contactIdempotencyKey,
                "revision" to 1L,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            ).filterValues { it != null }

            val entryPayload = mapOf(
                "workspaceId" to workspace.id,
                "createdByUid" to uid,
                "memberUids" to memberUids,
                "contactId" to contactId,
                "direction" to direction.wireValue,
                "amountMinor" to amountMinor,
                "currency" to workspace.currency,
                "note" to entryNote?.trim()?.takeIf { it.isNotEmpty() }?.take(300),
                "dateEpochMs" to dateEpochMs,
                "settled" to (direction == KhataDirection.SETTLEMENT),
                "idempotencyKey" to entryIdempotencyKey,
                "revision" to 1L,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            ).filterValues { it != null }

            val wsRef = db.collection("workspaces").document(workspace.id)
            val batch = db.batch()
            batch.set(wsRef.collection("contacts").document(contactId), contactPayload)
            batch.set(wsRef.collection("khataEntries").document(entryId), entryPayload)
            batch.commit().await()
            Result.success(contactId to entryId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun markKhataEntrySettled(entry: KhataEntryDoc, settled: Boolean): Result<Unit> {
        val path = "workspaces/${entry.workspaceId}/khataEntries/${entry.id}"
        return try {
            baseRepo.requireUserId()
            db.collection("workspaces").document(entry.workspaceId)
                .collection("khataEntries").document(entry.id)
                .update(
                    mapOf(
                        "settled" to settled,
                        "revision" to (entry.revision + 1L),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun updateKhataEntryNote(entry: KhataEntryDoc, note: String?): Result<Unit> {
        val path = "workspaces/${entry.workspaceId}/khataEntries/${entry.id}"
        return try {
            baseRepo.requireUserId()
            db.collection("workspaces").document(entry.workspaceId)
                .collection("khataEntries").document(entry.id)
                .update(
                    mapOf(
                        "note" to note?.trim()?.takeIf { it.isNotEmpty() }?.take(300),
                        "revision" to (entry.revision + 1L),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun deleteKhataEntry(workspaceId: String, entryId: String): Result<Unit> =
        deleteSubdoc(workspaceId, "khataEntries", entryId)

    // --- Business Invoices ---

    fun observeInvoices(workspaceId: String, userId: String): Flow<List<InvoiceDoc>> =
        observeSubcollection(workspaceId, userId, "invoices") { it.createdAt?.seconds ?: 0L }

    suspend fun addInvoice(
        workspace: WorkspaceDoc,
        invoiceNumber: String,
        customerName: String,
        contactId: String?,
        subtotalMinor: Long,
        gstPercent: Int,
        dueDateLabel: String?,
        gstinOptional: String?,
        notes: String?,
        idempotencyKey: String
    ): Result<String> {
        val cleanNo = invoiceNumber.trim().take(40)
        val cleanCust = customerName.trim().take(100)
        if (cleanNo.isEmpty() || cleanCust.isEmpty() || subtotalMinor <= 0L) {
            return Result.failure(IllegalArgumentException("Invoice number, customer name, and subtotal are required."))
        }
        val safeGst = gstPercent.coerceIn(0, 28)
        val (gstMinor, totalMinor) = FinoraDomainEngine.computeInvoiceTotals(subtotalMinor, safeGst)
        val invoiceId = stableDocId("inv", idempotencyKey)
        val path = "workspaces/${workspace.id}/invoices/$invoiceId"
        return try {
            val uid = baseRepo.requireUserId()
            val payload = mapOf(
                "workspaceId" to workspace.id,
                "createdByUid" to uid,
                "memberUids" to workspace.memberUids.ifEmpty { listOf(uid) },
                "invoiceNumber" to cleanNo,
                "customerName" to cleanCust,
                "contactId" to contactId?.takeIf { it.isNotBlank() },
                "subtotalMinor" to subtotalMinor,
                "gstPercent" to safeGst.toLong(),
                "gstMinor" to gstMinor,
                "totalMinor" to totalMinor,
                "currency" to workspace.currency,
                "status" to "SENT",
                "dueDateLabel" to dueDateLabel?.trim()?.takeIf { it.isNotEmpty() }?.take(40),
                "gstinOptional" to gstinOptional?.trim()?.uppercase()?.takeIf { it.isNotEmpty() }?.take(20),
                "notes" to notes?.trim()?.takeIf { it.isNotEmpty() }?.take(300),
                "idempotencyKey" to idempotencyKey,
                "revision" to 1L,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            ).filterValues { it != null }
            db.collection("workspaces").document(workspace.id)
                .collection("invoices").document(invoiceId)
                .set(payload).await()
            Result.success(invoiceId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun updateInvoiceStatus(invoice: InvoiceDoc, status: String): Result<Unit> =
        updateInvoiceMetadata(invoice, status, invoice.dueDateLabel, invoice.notes)

    suspend fun updateInvoiceMetadata(
        invoice: InvoiceDoc,
        status: String,
        dueDateLabel: String?,
        notes: String?
    ): Result<Unit> {
        val safeStatus = if (status in listOf("DRAFT", "SENT", "PARTIAL", "PAID", "OVERDUE")) status else "SENT"
        val path = "workspaces/${invoice.workspaceId}/invoices/${invoice.id}"
        return try {
            baseRepo.requireUserId()
            db.collection("workspaces").document(invoice.workspaceId)
                .collection("invoices").document(invoice.id)
                .update(
                    mapOf(
                        "status" to safeStatus,
                        "dueDateLabel" to dueDateLabel?.trim()?.takeIf { it.isNotEmpty() }?.take(40),
                        "notes" to notes?.trim()?.takeIf { it.isNotEmpty() }?.take(300),
                        "revision" to (invoice.revision + 1L),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun deleteInvoice(workspaceId: String, invoiceId: String): Result<Unit> =
        deleteSubdoc(workspaceId, "invoices", invoiceId)

    // --- Family Shared Splits ---

    fun observeFamilySplits(workspaceId: String, userId: String): Flow<List<FamilySplitDoc>> =
        observeSubcollection(workspaceId, userId, "familySplits") { it.dateEpochMs }

    suspend fun addFamilySplit(
        workspace: WorkspaceDoc,
        title: String,
        totalMinor: Long,
        paidByName: String,
        splitMode: String,
        participantsSummary: String,
        idempotencyKey: String? = null
    ): Result<String> {
        val cleanTitle = title.trim().take(100)
        val cleanPaidBy = paidByName.trim().take(80)
        val cleanSummary = participantsSummary.trim().take(200)
        if (cleanTitle.isEmpty() || totalMinor <= 0L || cleanPaidBy.isEmpty() || cleanSummary.isEmpty()) {
            return Result.failure(IllegalArgumentException("Complete all shared expense split fields."))
        }
        val splitId = stableDocId("spl", idempotencyKey)
        val path = "workspaces/${workspace.id}/familySplits/$splitId"
        return try {
            val uid = baseRepo.requireUserId()
            val payload = mapOf(
                "workspaceId" to workspace.id,
                "createdByUid" to uid,
                "memberUids" to workspace.memberUids.ifEmpty { listOf(uid) },
                "title" to cleanTitle,
                "totalMinor" to totalMinor,
                "currency" to workspace.currency,
                "paidByName" to cleanPaidBy,
                "splitMode" to if (splitMode == "CUSTOM") "CUSTOM" else "EQUAL",
                "participantsSummary" to cleanSummary,
                "settled" to false,
                "dateEpochMs" to System.currentTimeMillis(),
                "revision" to 1L,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            db.collection("workspaces").document(workspace.id)
                .collection("familySplits").document(splitId)
                .set(payload).await()
            Result.success(splitId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun markFamilySplitSettled(split: FamilySplitDoc, settled: Boolean): Result<Unit> {
        val path = "workspaces/${split.workspaceId}/familySplits/${split.id}"
        return try {
            baseRepo.requireUserId()
            db.collection("workspaces").document(split.workspaceId)
                .collection("familySplits").document(split.id)
                .update(
                    mapOf(
                        "settled" to settled,
                        "revision" to (split.revision + 1L),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun deleteFamilySplit(workspaceId: String, splitId: String): Result<Unit> =
        deleteSubdoc(workspaceId, "familySplits", splitId)

    // --- Business Stock / Inventory Foundation ---

    fun observeInventoryItems(workspaceId: String, userId: String): Flow<List<InventoryItemDoc>> =
        observeSubcollection(workspaceId, userId, "inventoryItems") { it.createdAt?.seconds ?: 0L }

    suspend fun addInventoryItem(
        workspace: WorkspaceDoc,
        name: String,
        sku: String?,
        quantity: Long,
        unitPriceMinor: Long,
        idempotencyKey: String? = null
    ): Result<String> {
        val cleanName = name.trim().take(100)
        if (cleanName.isEmpty() || quantity < 0L || unitPriceMinor < 0L) {
            return Result.failure(IllegalArgumentException("Enter valid item name, quantity, and unit price."))
        }
        val itemId = stableDocId("stk", idempotencyKey)
        val path = "workspaces/${workspace.id}/inventoryItems/$itemId"
        return try {
            val uid = baseRepo.requireUserId()
            val payload = mapOf(
                "workspaceId" to workspace.id,
                "createdByUid" to uid,
                "memberUids" to workspace.memberUids.ifEmpty { listOf(uid) },
                "name" to cleanName,
                "sku" to sku?.trim()?.takeIf { it.isNotEmpty() }?.take(40),
                "quantity" to quantity,
                "unitPriceMinor" to unitPriceMinor,
                "currency" to workspace.currency,
                "revision" to 1L,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            ).filterValues { it != null }
            db.collection("workspaces").document(workspace.id)
                .collection("inventoryItems").document(itemId)
                .set(payload).await()
            Result.success(itemId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun updateInventoryQuantity(item: InventoryItemDoc, newQuantity: Long): Result<Unit> {
        if (newQuantity < 0L) return Result.failure(IllegalArgumentException("Quantity cannot be negative."))
        val path = "workspaces/${item.workspaceId}/inventoryItems/${item.id}"
        return try {
            baseRepo.requireUserId()
            db.collection("workspaces").document(item.workspaceId)
                .collection("inventoryItems").document(item.id)
                .update(
                    mapOf(
                        "quantity" to newQuantity,
                        "revision" to (item.revision + 1L),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun deleteInventoryItem(workspaceId: String, itemId: String): Result<Unit> =
        deleteSubdoc(workspaceId, "inventoryItems", itemId)

    // --- Optional Manual Recurring Payment Schedules (/workspaces/{workspaceId}/recurringPayments/{paymentId}) ---

    fun observeRecurringPayments(workspaceId: String, currentUid: String): Flow<List<RecurringPaymentDoc>> = flow {
        require(workspaceId.isNotBlank() && currentUid.isNotBlank()) { "Workspace ID and UID required" }
        val path = "workspaces/$workspaceId/recurringPayments"
        emitAll(
            db.collection("workspaces").document(workspaceId).collection("recurringPayments")
                .whereArrayContains("memberUids", currentUid)
                .limit(100L)
                .snapshots()
                .map { snap ->
                    snap.toObjects(RecurringPaymentDoc::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedWith(compareByDescending<RecurringPaymentDoc> { it.active }.thenBy { it.nextDueEpochMs })
                }
                .catch { error ->
                    val fe = error as? FirebaseFirestoreException
                    if (fe?.code == FirebaseFirestoreException.Code.PERMISSION_DENIED) {
                        // Graceful empty emit when production Firestore rules haven't deployed the optional recurringPayments rule yet
                        emit(emptyList())
                    } else {
                        baseRepo.handleFlowError(error, OperationType.LIST, path, currentUid)
                        throw error
                    }
                }
        )
    }

    suspend fun addRecurringPayment(
        workspace: WorkspaceDoc,
        paymentId: String,
        name: String,
        amountMinor: Long,
        category: String,
        frequency: RecurringFrequency,
        nextDueEpochMs: Long,
        reminderEnabled: Boolean,
        notes: String?,
        idempotencyKey: String
    ): Result<String> {
        val cleanName = name.trim().take(100)
        if (cleanName.isEmpty()) return Result.failure(IllegalArgumentException("Payment name is required."))
        if (amountMinor <= 0L) return Result.failure(IllegalArgumentException("Amount must be greater than zero."))
        val path = "workspaces/${workspace.id}/recurringPayments/$paymentId"
        return try {
            val uid = baseRepo.requireUserId()
            val payload = mapOf(
                "workspaceId" to workspace.id,
                "createdByUid" to uid,
                "memberUids" to workspace.memberUids.ifEmpty { listOf(uid) },
                "name" to cleanName,
                "amountMinor" to amountMinor,
                "currency" to workspace.currency,
                "category" to category.trim().ifBlank { "Subscriptions" }.take(60),
                "frequency" to frequency.wireValue,
                "nextDueEpochMs" to nextDueEpochMs,
                "reminderEnabled" to reminderEnabled,
                "active" to true,
                "notes" to notes?.trim()?.takeIf { it.isNotEmpty() }?.take(240),
                "idempotencyKey" to idempotencyKey,
                "revision" to 1L,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            ).filterValues { it != null }
            db.collection("workspaces").document(workspace.id)
                .collection("recurringPayments").document(paymentId)
                .set(payload).await()
            Result.success(paymentId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun updateRecurringPayment(
        payment: RecurringPaymentDoc,
        name: String,
        amountMinor: Long,
        category: String,
        frequency: RecurringFrequency,
        nextDueEpochMs: Long,
        reminderEnabled: Boolean,
        active: Boolean,
        notes: String?,
        lastPaidOccurrenceKey: String? = payment.lastPaidOccurrenceKey,
        lastPaidEpochMs: Long? = payment.lastPaidEpochMs
    ): Result<Unit> {
        val cleanName = name.trim().take(100)
        if (cleanName.isEmpty()) return Result.failure(IllegalArgumentException("Payment name is required."))
        if (amountMinor <= 0L) return Result.failure(IllegalArgumentException("Amount must be greater than zero."))
        val path = "workspaces/${payment.workspaceId}/recurringPayments/${payment.id}"
        return try {
            baseRepo.requireUserId()
            val recRef = db.collection("workspaces").document(payment.workspaceId)
                .collection("recurringPayments").document(payment.id)
            val baseUpdates = mutableMapOf<String, Any?>(
                "name" to cleanName,
                "amountMinor" to amountMinor,
                "category" to category.trim().ifBlank { "Subscriptions" }.take(60),
                "frequency" to frequency.wireValue,
                "nextDueEpochMs" to nextDueEpochMs,
                "reminderEnabled" to reminderEnabled,
                "active" to active,
                "notes" to notes?.trim()?.take(240),
                "revision" to (payment.revision + 1L),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            val fullUpdates = baseUpdates + mapOf(
                "lastPaidOccurrenceKey" to lastPaidOccurrenceKey,
                "lastPaidEpochMs" to lastPaidEpochMs
            )
            try {
                recRef.update(fullUpdates).await()
            } catch (fe: FirebaseFirestoreException) {
                if (fe.code == FirebaseFirestoreException.Code.PERMISSION_DENIED) {
                    recRef.update(baseUpdates).await()
                } else {
                    throw fe
                }
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun deleteRecurringPayment(workspaceId: String, paymentId: String): Result<Unit> =
        deleteSubdoc(workspaceId, "recurringPayments", paymentId)

    // --- Financial Calendar Reminders (/workspaces/{workspaceId}/financialReminders/{reminderId}) ---

    fun observeFinancialReminders(workspaceId: String, currentUid: String): Flow<List<FinancialReminderDoc>> = flow {
        require(workspaceId.isNotBlank() && currentUid.isNotBlank()) { "Workspace ID and UID required" }
        val path = "workspaces/$workspaceId/financialReminders"
        emitAll(
            db.collection("workspaces").document(workspaceId).collection("financialReminders")
                .whereArrayContains("memberUids", currentUid)
                .limit(DEFAULT_SUBCOLLECTION_LIMIT)
                .snapshots()
                .map { snap ->
                    snap.toObjects(FinancialReminderDoc::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedBy { it.dueEpochMs }
                }
                .catch { error ->
                    val fe = error as? FirebaseFirestoreException
                    if (fe?.code == FirebaseFirestoreException.Code.PERMISSION_DENIED) {
                        emit(emptyList())
                    } else {
                        baseRepo.handleFlowError(error, OperationType.LIST, path, currentUid)
                        throw error
                    }
                }
        )
    }

    suspend fun addFinancialReminder(doc: FinancialReminderDoc): Result<String> {
        val path = "workspaces/${doc.workspaceId}/financialReminders/${doc.id}"
        return try {
            val uid = baseRepo.requireUserId()
            val payload = mapOf(
                "workspaceId" to doc.workspaceId,
                "createdByUid" to uid,
                "memberUids" to doc.memberUids.ifEmpty { listOf(uid) },
                "title" to doc.title.trim().take(120),
                "notes" to doc.notes?.trim()?.takeIf { it.isNotEmpty() }?.take(300),
                "dueEpochMs" to doc.dueEpochMs,
                "leadMinutes" to doc.leadMinutes.coerceIn(0L, 43_200L),
                "enabled" to doc.enabled,
                "completed" to doc.completed,
                "linkedEntityType" to doc.linkedEntityType,
                "linkedEntityId" to doc.linkedEntityId,
                "idempotencyKey" to doc.idempotencyKey,
                "revision" to 1L,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            ).filterValues { it != null }
            db.collection("workspaces").document(doc.workspaceId)
                .collection("financialReminders").document(doc.id)
                .set(payload).await()
            Result.success(doc.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun updateFinancialReminder(doc: FinancialReminderDoc): Result<Unit> {
        val path = "workspaces/${doc.workspaceId}/financialReminders/${doc.id}"
        return try {
            baseRepo.requireUserId()
            val updates = mutableMapOf<String, Any>(
                "title" to doc.title.trim().take(120),
                "dueEpochMs" to doc.dueEpochMs,
                "leadMinutes" to doc.leadMinutes.coerceIn(0L, 43_200L),
                "enabled" to doc.enabled,
                "completed" to doc.completed,
                "revision" to (doc.revision + 1L),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            doc.notes?.trim()?.takeIf { it.isNotEmpty() }?.take(300)?.let { updates["notes"] = it }
                ?: run { updates["notes"] = FieldValue.delete() }
            db.collection("workspaces").document(doc.workspaceId)
                .collection("financialReminders").document(doc.id)
                .update(updates).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun deleteFinancialReminder(workspaceId: String, reminderId: String): Result<Unit> =
        deleteSubdoc(workspaceId, "financialReminders", reminderId)

    private suspend fun deleteSubdoc(workspaceId: String, collection: String, docId: String): Result<Unit> {
        val path = "workspaces/$workspaceId/$collection/$docId"
        return try {
            baseRepo.requireUserId()
            require(workspaceId.isNotBlank() && docId.isNotBlank()) { "Workspace ID and Document ID required" }
            db.collection("workspaces").document(workspaceId)
                .collection(collection).document(docId)
                .delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }
}
