package com.example

import android.content.Context
import android.media.AudioManager
import androidx.test.core.app.ApplicationProvider
import com.example.core.contacts.ContactAccessState
import com.example.core.contacts.DeviceContactParser
import com.example.core.contacts.DeviceContactsRepository
import com.example.core.contacts.RawPhoneRow
import com.example.core.domain.InFlightMutationGuard
import com.example.core.domain.WorkspaceAccessGuard
import com.example.core.feedback.AndroidFinoraFeedbackController
import com.example.core.feedback.FinoraFeedbackEvent
import com.example.core.feedback.SoundPlaybackOutcome
import com.example.core.firebase.WorkspaceContactDoc
import com.example.core.firebase.WorkspaceDoc
import com.example.core.firebase.WorkspaceRole
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * FINORA Phase 11 — Evidence-Based Hardening & Regression Suite.
 *
 * Verifies:
 * 1. Fail-closed workspace RBAC and cross-workspace target ownership checks (WorkspaceAccessGuard).
 * 2. Rapid double-tap duplicate submission prevention and logout cleanup (InFlightMutationGuard).
 * 3. Safe Audio/Haptics fallback, mute, disabled, and post-release lifecycle handling.
 * 4. Local-only device contacts permission gating and duplicate Khata party detection.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class Phase11AuditAndHardeningTest {

    private val sharedWorkspace = WorkspaceDoc(
        id = "ws_family_01",
        name = "Family Budget",
        type = "FAMILY",
        ownerId = "uid_owner_01",
        currency = "INR"
    )

    @Test
    fun `workspace access guard fails closed to VIEWER for non-owners when membership is unloaded`() {
        val role = WorkspaceAccessGuard.resolveEffectiveRole(
            activeWorkspace = sharedWorkspace,
            explicitMembershipRole = null,
            currentUserId = "uid_guest_99"
        )
        assertEquals(WorkspaceRole.VIEWER, role)
        assertFalse(role.canWriteRecords)

        val decision = WorkspaceAccessGuard.checkWriteAccess(
            activeWorkspace = sharedWorkspace,
            explicitMembershipRole = null,
            currentUserId = "uid_guest_99",
            targetWorkspaceId = sharedWorkspace.id
        )
        assertTrue(decision is WorkspaceAccessGuard.AccessDecision.Denied)
    }

    @Test
    fun `workspace access guard grants OWNER role to workspace owner while membership syncs`() {
        val role = WorkspaceAccessGuard.resolveEffectiveRole(
            activeWorkspace = sharedWorkspace,
            explicitMembershipRole = null,
            currentUserId = "uid_owner_01"
        )
        assertEquals(WorkspaceRole.OWNER, role)
        assertTrue(role.canWriteRecords)

        val decision = WorkspaceAccessGuard.checkWriteAccess(
            activeWorkspace = sharedWorkspace,
            explicitMembershipRole = null,
            currentUserId = "uid_owner_01",
            targetWorkspaceId = sharedWorkspace.id
        )
        assertTrue(decision is WorkspaceAccessGuard.AccessDecision.Allowed)
        assertEquals(WorkspaceRole.OWNER, (decision as WorkspaceAccessGuard.AccessDecision.Allowed).role)
    }

    @Test
    fun `workspace access guard blocks blank uid missing workspace explicit VIEWER and cross-workspace writes`() {
        val blankUidDecision = WorkspaceAccessGuard.checkWriteAccess(
            activeWorkspace = sharedWorkspace,
            explicitMembershipRole = WorkspaceRole.OWNER,
            currentUserId = "   "
        )
        assertTrue(blankUidDecision is WorkspaceAccessGuard.AccessDecision.Denied)

        val missingWorkspaceDecision = WorkspaceAccessGuard.checkWriteAccess(
            activeWorkspace = null,
            explicitMembershipRole = WorkspaceRole.OWNER,
            currentUserId = "uid_owner_01"
        )
        assertTrue(missingWorkspaceDecision is WorkspaceAccessGuard.AccessDecision.Denied)

        val explicitViewerDecision = WorkspaceAccessGuard.checkWriteAccess(
            activeWorkspace = sharedWorkspace,
            explicitMembershipRole = WorkspaceRole.VIEWER,
            currentUserId = "uid_member_02",
            targetWorkspaceId = sharedWorkspace.id
        )
        assertTrue(explicitViewerDecision is WorkspaceAccessGuard.AccessDecision.Denied)

        // Cross-workspace mismatch (e.g., stale delete callback from another workspace after switch)
        val crossWorkspaceDecision = WorkspaceAccessGuard.checkWriteAccess(
            activeWorkspace = sharedWorkspace,
            explicitMembershipRole = WorkspaceRole.OWNER,
            currentUserId = "uid_owner_01",
            targetWorkspaceId = "ws_other_business_99"
        )
        assertTrue(crossWorkspaceDecision is WorkspaceAccessGuard.AccessDecision.Denied)
    }

    @Test
    fun `workspace access guard permits OWNER ADMIN and MEMBER on matching workspace`() {
        listOf(WorkspaceRole.OWNER, WorkspaceRole.ADMIN, WorkspaceRole.MEMBER).forEach { role ->
            val decision = WorkspaceAccessGuard.checkWriteAccess(
                activeWorkspace = sharedWorkspace,
                explicitMembershipRole = role,
                currentUserId = "uid_collaborator",
                targetWorkspaceId = sharedWorkspace.id
            )
            assertTrue("Expected $role to be allowed", decision is WorkspaceAccessGuard.AccessDecision.Allowed)
            assertEquals(role, (decision as WorkspaceAccessGuard.AccessDecision.Allowed).role)
        }
    }

    @Test
    fun `in-flight mutation guard blocks rapid duplicate submissions and releases cleanly`() {
        val guard = InFlightMutationGuard()
        val txFingerprint = "add_tx|ws_1|EXPENSE|groceries|acc_1||50000"
        val distinctFingerprint = "add_tx|ws_1|EXPENSE|fuel|acc_1||25000"

        // Blank fingerprints are rejected safely
        assertFalse(guard.tryAcquire("   "))

        // First tap succeeds; immediate duplicate tap is blocked
        assertTrue(guard.tryAcquire(txFingerprint))
        assertFalse(guard.tryAcquire(txFingerprint))
        assertEquals(1, guard.activeCount())

        // Distinct mutation can proceed concurrently
        assertTrue(guard.tryAcquire(distinctFingerprint))
        assertEquals(2, guard.activeCount())

        // After completion release, sequential intentional re-submission is allowed
        guard.release(txFingerprint)
        assertEquals(1, guard.activeCount())
        assertTrue(guard.tryAcquire(txFingerprint))

        // Logout clears all in-flight entries
        guard.clear()
        assertEquals(0, guard.activeCount())
    }

    @Test
    fun `feedback engine handles mute disabled and post-release states safely without throwing`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val controller = AndroidFinoraFeedbackController(
            context = context,
            soundEnabled = false,
            soundVolume = 0.8f,
            hapticsEnabled = false
        )

        // Disabled state skips playback cleanly
        assertEquals(
            SoundPlaybackOutcome.SKIPPED_DISABLED,
            controller.playSoundOnly(FinoraFeedbackEvent.SAVE_SUCCESS)
        )

        // Enable sound with muted media stream -> SKIPPED_MEDIA_MUTED
        controller.updateSettings(soundEnabled = true, soundVolume = 1.5f, hapticsEnabled = true)
        assertEquals(1.0f, controller.soundVolume, 0.001f)
        val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, 0, 0)
        assertTrue(controller.isMediaVolumeMuted())
        assertEquals(
            SoundPlaybackOutcome.SKIPPED_MEDIA_MUTED,
            controller.playSoundOnly(FinoraFeedbackEvent.TRANSACTION_COMPLETE)
        )

        // Release clears state and prevents any post-release playback attempts
        controller.release()
        assertFalse(controller.isSoundReady(FinoraFeedbackEvent.TAP))
        assertEquals(
            SoundPlaybackOutcome.SKIPPED_RELEASED,
            controller.playSoundOnly(FinoraFeedbackEvent.KHATA_ENTRY)
        )
        controller.trigger(FinoraFeedbackEvent.ERROR)
        assertEquals(SoundPlaybackOutcome.SKIPPED_RELEASED, controller.lastPlaybackOutcome)
    }

    @Test
    fun `device contacts repository enforces local permission gate and detects duplicate Khata parties`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val repo = DeviceContactsRepository(context)

        // Without READ_CONTACTS permission, loadContacts fails cleanly with SecurityException and returns empty cache
        assertFalse(repo.hasReadContactsPermission())
        assertEquals(ContactAccessState.NOT_REQUESTED, repo.currentAccessState(wasDeniedExplicitly = false))
        assertEquals(ContactAccessState.DENIED, repo.currentAccessState(wasDeniedExplicitly = true))
        assertTrue(repo.getCachedContactsOrEmpty().isEmpty())

        val loadResult = repo.loadContacts(forceRefresh = true)
        assertTrue(loadResult.isFailure)
        assertTrue(loadResult.exceptionOrNull() is SecurityException)

        // Pure parser groups multi-number contacts cleanly and detects duplicate Khata parties across formats
        val parsed = DeviceContactParser.buildRecords(
            listOf(
                RawPhoneRow("c1", "Ramesh Sharma", "+91 98765-43210", "Mobile"),
                RawPhoneRow("c1", "Ramesh Sharma", "+91 98765 43210", "Home"),
                RawPhoneRow("c1", "Ramesh Sharma", "022-24001122", "Work"),
                RawPhoneRow("c2", "Invalid Only", "123", "Mobile")
            )
        )
        assertEquals(1, parsed.size)
        assertEquals(2, parsed.first().phones.size)

        val existingParties = listOf(
            WorkspaceContactDoc(
                id = "party_1",
                workspaceId = "ws_1",
                fullName = "Ramesh Sharma",
                phoneNumber = "+919876543210"
            )
        )
        val duplicate = DeviceContactParser.findDuplicateKhataParty(existingParties, "+91 98765-43210")
        assertNotNull(duplicate)
        assertEquals("party_1", duplicate?.id)

        // Editing the same party ID ignores itself cleanly
        val selfEdit = DeviceContactParser.findDuplicateKhataParty(
            existingParties,
            "+91 98765-43210",
            ignoreContactId = "party_1"
        )
        assertNull(selfEdit)
    }
}
