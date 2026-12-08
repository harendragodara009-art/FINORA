package com.example

import com.example.core.firebase.ContactImportSource
import com.example.core.firebase.MembershipStatus
import com.example.core.firebase.WorkspaceRole
import com.example.core.sync.OfflineSyncEngine
import com.example.core.sync.SyncConflictResult
import com.example.core.sync.SyncMutationStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class OfflineSyncEngineTest {

    @Test
    fun `generates unique bounded idempotency keys`() {
        val engine = OfflineSyncEngine()
        val k1 = engine.generateIdempotencyKey("khata_ct")
        val k2 = engine.generateIdempotencyKey("khata_ct")
        assertNotEquals(k1, k2)
        assertTrue(k1.startsWith("khata_ct_"))
        assertTrue(k1.length in 8..128)
    }

    @Test
    fun `deduplicates repeated enqueue with identical idempotency key`() {
        val engine = OfflineSyncEngine()
        val first = engine.enqueueMutation(
            workspaceId = "ws_1",
            documentPath = "workspaces/ws_1/transactions/tx_1",
            operationLabel = "Add Expense",
            idempotencyKey = "tx_idem_12345678"
        )
        val duplicate = engine.enqueueMutation(
            workspaceId = "ws_1",
            documentPath = "workspaces/ws_1/transactions/tx_1",
            operationLabel = "Add Expense",
            idempotencyKey = "tx_idem_12345678"
        )
        assertEquals(first.idempotencyKey, duplicate.idempotencyKey)
        assertEquals(1, engine.mutations.value.size)
    }

    @Test
    fun `rejects naive last-write-wins when server revision diverges or metadata invalid`() {
        val engine = OfflineSyncEngine()
        assertEquals(SyncConflictResult.NoConflict, engine.detectRevisionConflict(3L, 3L))

        val conflict = engine.detectRevisionConflict(localBaseRevision = 2L, serverRevision = 4L)
        assertTrue(conflict is SyncConflictResult.ConflictDetected)
        val detected = conflict as SyncConflictResult.ConflictDetected
        assertEquals(2L, detected.localBaseRevision)
        assertEquals(4L, detected.serverRevision)
        assertTrue(detected.resolutionGuidance.contains("Last-Write-Wins"))

        val invalidRev = engine.detectRevisionConflict(localBaseRevision = 0L, serverRevision = 1L)
        assertTrue(invalidRev is SyncConflictResult.ConflictDetected)
    }

    @Test
    fun `computes bounded exponential backoff delays`() {
        val engine = OfflineSyncEngine()
        assertEquals(1_000L, engine.computeBackoffDelayMs(0))
        assertEquals(2_000L, engine.computeBackoffDelayMs(1))
        assertEquals(4_000L, engine.computeBackoffDelayMs(2))
        assertEquals(32_000L, engine.computeBackoffDelayMs(8))
    }

    @Test
    fun `persists queue across simulated cold restart and resets IN_FLIGHT back to PENDING`() {
        var persistedBlob = ""
        val firstSession = OfflineSyncEngine(onPersistSnapshot = { persistedBlob = it })

        val inflightOp = firstSession.enqueueMutation(
            workspaceId = "ws_personal",
            documentPath = "workspaces/ws_personal/transactions/tx_a",
            operationLabel = "Record Expense: Rent",
            expectedRevision = 2L,
            idempotencyKey = "op_inflight_0001",
            initialStatus = SyncMutationStatus.IN_FLIGHT
        )
        val failedOp = firstSession.enqueueMutation(
            workspaceId = "ws_personal",
            documentPath = "workspaces/ws_personal/khataEntries/k_1",
            operationLabel = "Khata Entry",
            expectedRevision = 1L,
            idempotencyKey = "op_retryable_0002",
            initialStatus = SyncMutationStatus.IN_FLIGHT
        )
        firstSession.markFailedRetryable(failedOp.idempotencyKey, "Network offline")

        val syncedOp = firstSession.enqueueMutation(
            workspaceId = "ws_personal",
            documentPath = "workspaces/ws_personal/accounts/acc_1",
            operationLabel = "Add Account",
            idempotencyKey = "op_synced_0003"
        )
        firstSession.markSynced(syncedOp.idempotencyKey)

        assertTrue(persistedBlob.isNotBlank())

        // Simulate cold app restart into a fresh OfflineSyncEngine instance
        val restartedSession = OfflineSyncEngine()
        restartedSession.restoreFromSerialized(persistedBlob)

        val restored = restartedSession.mutations.value.associateBy { it.idempotencyKey }
        assertEquals(3, restored.size)
        // Crucial: IN_FLIGHT at crash time MUST transition to PENDING on restart
        assertEquals(SyncMutationStatus.PENDING, restored[inflightOp.idempotencyKey]?.status)
        assertEquals(SyncMutationStatus.FAILED_RETRYABLE, restored[failedOp.idempotencyKey]?.status)
        assertEquals("Network offline", restored[failedOp.idempotencyKey]?.lastError)
        assertEquals(SyncMutationStatus.SYNCED, restored[syncedOp.idempotencyKey]?.status)

        val retryables = restartedSession.pendingOrRetryableRecords()
        assertEquals(2, retryables.size)

        // Retry IN_FLIGHT transition & prune synced
        restartedSession.markInFlight(inflightOp.idempotencyKey)
        assertEquals(SyncMutationStatus.IN_FLIGHT, restartedSession.mutations.value.first { it.idempotencyKey == inflightOp.idempotencyKey }.status)
        restartedSession.pruneSynced()
        assertEquals(2, restartedSession.mutations.value.size)
        assertTrue(restartedSession.mutations.value.none { it.status == SyncMutationStatus.SYNCED })
    }

    @Test
    fun `tracks conflict state and wipes persisted queue cleanly on logout`() {
        var persistedBlob = "non_empty"
        val engine = OfflineSyncEngine(onPersistSnapshot = { persistedBlob = it })
        val op = engine.enqueueMutation(
            workspaceId = "ws_1",
            documentPath = "workspaces/ws_1/contacts/c_1",
            operationLabel = "Update Contact",
            expectedRevision = 2L
        )
        engine.markConflict(op.idempotencyKey, "Revision mismatch (local 2 vs server 3)")
        assertEquals(SyncMutationStatus.CONFLICT_DETECTED, engine.mutations.value.first().status)

        engine.clearSensitiveState()
        assertTrue(engine.mutations.value.isEmpty())
        assertEquals("", persistedBlob)
    }

    @Test
    fun `enum wire parsers safely degrade to least privilege on schema drift`() {
        assertEquals(WorkspaceRole.VIEWER, WorkspaceRole.fromWire("UNKNOWN_FUTURE_ROLE"))
        assertEquals(MembershipStatus.REVOKED, MembershipStatus.fromWire("UNKNOWN_STATUS"))
        assertEquals(ContactImportSource.MANUAL, ContactImportSource.fromWire("UNKNOWN_SOURCE"))
        assertTrue(WorkspaceRole.OWNER.canWriteRecords)
        assertTrue(WorkspaceRole.MEMBER.canWriteRecords)
        assertTrue(!WorkspaceRole.VIEWER.canWriteRecords)
    }
}
