package com.example.core.sync

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.UUID
import kotlin.math.min

enum class SyncMutationStatus(val label: String) {
    PENDING("Pending Sync"),
    IN_FLIGHT("Syncing"),
    SYNCED("Synced"),
    CONFLICT_DETECTED("Conflict Detected"),
    FAILED_RETRYABLE("Retry Scheduled")
}

data class SyncMutationRecord(
    val idempotencyKey: String,
    val workspaceId: String,
    val documentPath: String,
    val operationLabel: String,
    val expectedRevision: Long,
    val attemptCount: Int = 0,
    val status: SyncMutationStatus = SyncMutationStatus.PENDING,
    val lastError: String? = null,
    val createdAtEpochMs: Long = System.currentTimeMillis()
)

sealed interface SyncConflictResult {
    data object NoConflict : SyncConflictResult

    /**
     * Explicit conflict detection that rejects silent Last-Write-Wins overwrites
     * for financial and workspace metadata records.
     */
    data class ConflictDetected(
        val localBaseRevision: Long,
        val serverRevision: Long,
        val resolutionGuidance: String
    ) : SyncConflictResult
}

/**
 * Offline & Sync Foundation Engine for FINORA:
 * - Generates unique idempotency keys per write mutation.
 * - Tracks pending / in-flight / synced / failed / conflict states for UI observability.
 * - Supports deterministic persistence serialization/deserialization across app restarts
 *   (in-flight mutations automatically transition back to PENDING on cold restart).
 * - Enforces optimistic concurrency revision checks (rejecting naive Last-Write-Wins).
 * - Computes bounded exponential backoff delays for transient retries.
 * - Clears all state cleanly upon logout.
 */
class OfflineSyncEngine(
    private val onPersistSnapshot: ((String) -> Unit)? = null
) {
    private val _mutations = MutableStateFlow<List<SyncMutationRecord>>(emptyList())
    val mutations: StateFlow<List<SyncMutationRecord>> = _mutations.asStateFlow()

    fun generateIdempotencyKey(prefix: String = "finora_op"): String {
        val cleanPrefix = prefix.filter { it.isLetterOrDigit() || it == '_' || it == '-' }.take(24)
        return "${cleanPrefix}_${UUID.randomUUID().toString().replace("-", "").take(20)}"
    }

    fun detectRevisionConflict(
        localBaseRevision: Long,
        serverRevision: Long
    ): SyncConflictResult {
        if (localBaseRevision < 1L || serverRevision < 1L) {
            return SyncConflictResult.ConflictDetected(
                localBaseRevision = localBaseRevision,
                serverRevision = serverRevision,
                resolutionGuidance = "Invalid revision metadata detected. Reload the server record before saving."
            )
        }
        return if (localBaseRevision != serverRevision) {
            SyncConflictResult.ConflictDetected(
                localBaseRevision = localBaseRevision,
                serverRevision = serverRevision,
                resolutionGuidance = "Record moved from revision $localBaseRevision to $serverRevision on another device. Naive Last-Write-Wins is disabled; refresh and merge before retrying."
            )
        } else {
            SyncConflictResult.NoConflict
        }
    }

    fun computeBackoffDelayMs(attempt: Int, baseDelayMs: Long = 1_000L, maxDelayMs: Long = 32_000L): Long {
        val safeAttempt = attempt.coerceIn(0, 10)
        val exponential = baseDelayMs * (1L shl safeAttempt)
        return min(exponential, maxDelayMs)
    }

    fun enqueueMutation(
        workspaceId: String,
        documentPath: String,
        operationLabel: String,
        expectedRevision: Long = 1L,
        idempotencyKey: String = generateIdempotencyKey(),
        initialStatus: SyncMutationStatus = SyncMutationStatus.IN_FLIGHT
    ): SyncMutationRecord {
        val existing = _mutations.value.firstOrNull { it.idempotencyKey == idempotencyKey }
        if (existing != null) return existing

        val record = SyncMutationRecord(
            idempotencyKey = idempotencyKey,
            workspaceId = workspaceId,
            documentPath = documentPath,
            operationLabel = operationLabel,
            expectedRevision = expectedRevision,
            attemptCount = if (initialStatus == SyncMutationStatus.IN_FLIGHT) 1 else 0,
            status = initialStatus
        )
        setMutations((listOf(record) + _mutations.value).take(MAX_RETAINED_RECORDS))
        return record
    }

    fun markInFlight(idempotencyKey: String) {
        updateRecord(idempotencyKey) {
            it.copy(
                status = SyncMutationStatus.IN_FLIGHT,
                attemptCount = it.attemptCount + 1,
                lastError = null
            )
        }
    }

    fun markSynced(idempotencyKey: String) {
        updateRecord(idempotencyKey) {
            it.copy(status = SyncMutationStatus.SYNCED, lastError = null)
        }
    }

    fun markConflict(idempotencyKey: String, message: String) {
        updateRecord(idempotencyKey) {
            it.copy(status = SyncMutationStatus.CONFLICT_DETECTED, lastError = message)
        }
    }

    fun markFailedRetryable(idempotencyKey: String, message: String) {
        updateRecord(idempotencyKey) {
            it.copy(
                status = SyncMutationStatus.FAILED_RETRYABLE,
                attemptCount = it.attemptCount + 1,
                lastError = message
            )
        }
    }

    fun pendingOrRetryableRecords(): List<SyncMutationRecord> =
        _mutations.value.filter {
            it.status == SyncMutationStatus.PENDING || it.status == SyncMutationStatus.FAILED_RETRYABLE
        }

    fun pruneSynced() {
        setMutations(_mutations.value.filterNot { it.status == SyncMutationStatus.SYNCED })
    }

    /**
     * Restores persisted sync records after process restart.
     * Any record that was IN_FLIGHT when the process died is safely reset to PENDING
     * so it is never mistakenly treated as synced.
     */
    fun restoreFromSerialized(serialized: String?) {
        if (serialized.isNullOrBlank()) return
        val restored = deserializeRecords(serialized).map { rec ->
            if (rec.status == SyncMutationStatus.IN_FLIGHT) {
                rec.copy(status = SyncMutationStatus.PENDING)
            } else {
                rec
            }
        }
        if (restored.isNotEmpty()) {
            val merged = (restored + _mutations.value)
                .distinctBy { it.idempotencyKey }
                .take(MAX_RETAINED_RECORDS)
            _mutations.value = merged
        }
    }

    fun exportSerializedSnapshot(): String = serializeRecords(_mutations.value)

    fun clearSensitiveState() {
        _mutations.value = emptyList()
        onPersistSnapshot?.invoke("")
    }

    private fun setMutations(next: List<SyncMutationRecord>) {
        _mutations.value = next
        onPersistSnapshot?.invoke(serializeRecords(next))
    }

    private fun updateRecord(
        idempotencyKey: String,
        transform: (SyncMutationRecord) -> SyncMutationRecord
    ) {
        setMutations(
            _mutations.value.map { record ->
                if (record.idempotencyKey == idempotencyKey) transform(record) else record
            }
        )
    }

    companion object {
        private const val MAX_RETAINED_RECORDS = 40
        private const val FIELD_SEP = "\u001F"
        private const val RECORD_SEP = "\u001E"

        fun serializeRecords(records: List<SyncMutationRecord>): String {
            if (records.isEmpty()) return ""
            return records.joinToString(RECORD_SEP) { rec ->
                listOf(
                    escapeField(rec.idempotencyKey),
                    escapeField(rec.workspaceId),
                    escapeField(rec.documentPath),
                    escapeField(rec.operationLabel),
                    rec.expectedRevision.toString(),
                    rec.attemptCount.toString(),
                    rec.status.name,
                    escapeField(rec.lastError.orEmpty()),
                    rec.createdAtEpochMs.toString()
                ).joinToString(FIELD_SEP)
            }
        }

        fun deserializeRecords(raw: String): List<SyncMutationRecord> {
            if (raw.isBlank()) return emptyList()
            return raw.split(RECORD_SEP).mapNotNull { line ->
                val parts = line.split(FIELD_SEP)
                if (parts.size < 9) return@mapNotNull null
                val key = unescapeField(parts[0])
                if (key.isBlank()) return@mapNotNull null
                val status = SyncMutationStatus.entries.firstOrNull { it.name == parts[6] }
                    ?: SyncMutationStatus.PENDING
                SyncMutationRecord(
                    idempotencyKey = key,
                    workspaceId = unescapeField(parts[1]),
                    documentPath = unescapeField(parts[2]),
                    operationLabel = unescapeField(parts[3]),
                    expectedRevision = parts[4].toLongOrNull() ?: 1L,
                    attemptCount = parts[5].toIntOrNull() ?: 0,
                    status = status,
                    lastError = unescapeField(parts[7]).ifBlank { null },
                    createdAtEpochMs = parts[8].toLongOrNull() ?: 0L
                )
            }
        }

        private fun escapeField(value: String): String =
            value.replace("\\", "\\\\").replace(FIELD_SEP, "\\u001F").replace(RECORD_SEP, "\\u001E")

        private fun unescapeField(value: String): String =
            value.replace("\\u001E", RECORD_SEP).replace("\\u001F", FIELD_SEP).replace("\\\\", "\\")
    }
}
