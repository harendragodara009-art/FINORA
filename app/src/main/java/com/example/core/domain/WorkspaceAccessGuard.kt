package com.example.core.domain

import com.example.core.firebase.WorkspaceDoc
import com.example.core.firebase.WorkspaceRole
import java.util.concurrent.ConcurrentHashMap

/**
 * Pure, fail-closed client-side workspace RBAC & record ownership guard.
 * Server-side Firestore Security Rules remain the authoritative enforcement boundary;
 * this guard prevents read-only VIEWERs or stale cross-workspace callbacks from
 * dispatching invalid writes or polluting the offline sync queue.
 */
object WorkspaceAccessGuard {

    sealed interface AccessDecision {
        data class Allowed(val workspace: WorkspaceDoc, val role: WorkspaceRole) : AccessDecision
        data class Denied(val reason: String) : AccessDecision
    }

    /**
     * Resolves the effective workspace role fail-closed:
     * - Explicit membership role wins when loaded.
     * - Workspace owner retains OWNER rights even while memberships are syncing.
     * - Non-owners default to read-only VIEWER until membership confirms write access.
     */
    fun resolveEffectiveRole(
        activeWorkspace: WorkspaceDoc?,
        explicitMembershipRole: WorkspaceRole?,
        currentUserId: String
    ): WorkspaceRole {
        if (explicitMembershipRole != null) return explicitMembershipRole
        if (activeWorkspace != null && currentUserId.isNotBlank() && activeWorkspace.ownerId == currentUserId) {
            return WorkspaceRole.OWNER
        }
        return WorkspaceRole.VIEWER
    }

    /**
     * UI-level affordance guard: explicit VIEWER memberships remain strictly read-only,
     * while a signed-in user whose default Personal workspace is still bootstrapping
     * still sees primary creation actions (and write paths auto-ensure their workspace).
     */
    fun canShowCreateActions(
        activeWorkspace: WorkspaceDoc?,
        explicitMembershipRole: WorkspaceRole?,
        currentUserId: String,
        isDeviceWriteBlocked: Boolean
    ): Boolean {
        if (isDeviceWriteBlocked || currentUserId.isBlank()) return false
        if (activeWorkspace == null && explicitMembershipRole == null) return true
        return resolveEffectiveRole(activeWorkspace, explicitMembershipRole, currentUserId).canWriteRecords
    }

    fun checkWriteAccess(
        activeWorkspace: WorkspaceDoc?,
        explicitMembershipRole: WorkspaceRole?,
        currentUserId: String,
        targetWorkspaceId: String = ""
    ): AccessDecision {
        if (currentUserId.isBlank()) {
            return AccessDecision.Denied("You must be signed in to modify financial records.")
        }
        if (activeWorkspace == null) {
            return AccessDecision.Denied("Waiting for active cloud workspace sync. Please try again.")
        }
        if (targetWorkspaceId.isNotBlank() && activeWorkspace.id != targetWorkspaceId) {
            return AccessDecision.Denied("Workspace changed before this action completed. Please retry in the matching workspace.")
        }
        val effectiveRole = resolveEffectiveRole(activeWorkspace, explicitMembershipRole, currentUserId)
        if (!effectiveRole.canWriteRecords) {
            return AccessDecision.Denied("Viewer role is read-only and cannot modify records in '${activeWorkspace.name}'.")
        }
        return AccessDecision.Allowed(activeWorkspace, effectiveRole)
    }

    fun canInviteRole(actorRole: WorkspaceRole?, targetRole: WorkspaceRole): Boolean = when (actorRole) {
        WorkspaceRole.OWNER -> targetRole == WorkspaceRole.ADMIN || targetRole == WorkspaceRole.MEMBER || targetRole == WorkspaceRole.VIEWER
        WorkspaceRole.ADMIN -> targetRole == WorkspaceRole.MEMBER || targetRole == WorkspaceRole.VIEWER
        WorkspaceRole.MEMBER, WorkspaceRole.VIEWER, null -> false
    }

    fun canChangeMemberRole(
        actorRole: WorkspaceRole?,
        targetCurrentRole: WorkspaceRole,
        targetNewRole: WorkspaceRole,
        isSelf: Boolean
    ): Boolean {
        if (isSelf) return false
        if (actorRole != WorkspaceRole.OWNER) return false
        if (targetCurrentRole == WorkspaceRole.OWNER) return false
        if (targetNewRole == WorkspaceRole.OWNER) return false
        return true
    }

    fun canRemoveMember(
        actorRole: WorkspaceRole?,
        targetRole: WorkspaceRole,
        isSelf: Boolean
    ): Boolean {
        if (isSelf) return false
        if (targetRole == WorkspaceRole.OWNER) return false
        return when (actorRole) {
            WorkspaceRole.OWNER -> true
            WorkspaceRole.ADMIN -> targetRole == WorkspaceRole.MEMBER || targetRole == WorkspaceRole.VIEWER
            WorkspaceRole.MEMBER, WorkspaceRole.VIEWER, null -> false
        }
    }

    fun canEditWorkspaceSettings(actorRole: WorkspaceRole?): Boolean =
        actorRole == WorkspaceRole.OWNER
}

/**
 * Thread-safe in-flight mutation deduplicator that prevents rapid double-taps
 * across forms and modal dialogs from submitting duplicate financial records.
 */
class InFlightMutationGuard {
    private val activeKeys = ConcurrentHashMap.newKeySet<String>()

    fun tryAcquire(fingerprint: String): Boolean {
        val clean = fingerprint.trim()
        if (clean.isEmpty()) return false
        return activeKeys.add(clean)
    }

    fun release(fingerprint: String) {
        activeKeys.remove(fingerprint.trim())
    }

    fun clear() {
        activeKeys.clear()
    }

    fun activeCount(): Int = activeKeys.size
}
