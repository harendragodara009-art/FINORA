import { onCall, HttpsError } from "firebase-functions/v2/https";
import { Firestore, FieldValue } from "firebase-admin/firestore";
import {
  FINORA_FUNCTIONS_REGION,
  FINORA_STORAGE_BUCKET,
  MAX_BATCH_OPS,
  RECENT_AUTH_WINDOW_SECONDS,
  getFinoraAuth,
  getFinoraDb,
  getFinoraStorage,
  logInfo,
  logWarn,
} from "./config";
import {
  enforceRateLimit,
  hashSha256,
  isValidId,
} from "./shared/validation";
import { syncWorkspaceSubcollectionMemberUids } from "./shared/workspaceSync";

export const ACCOUNT_DELETION_CONFIRMATION_PHRASE = "DELETE FINORA ACCOUNT";

const WORKSPACE_SUBCOLLECTIONS = [
  "accounts",
  "transactions",
  "budgets",
  "savingsGoals",
  "savingsContributions",
  "financialReminders",
  "recurringPayments",
  "debts",
  "khataEntries",
  "invoices",
  "familySplits",
  "inventoryItems",
  "contacts",
  "attachments",
  "auditLogs",
] as const;

const USER_PRIVATE_SUBCOLLECTIONS = [
  "onboarding",
  "notifications",
  "devices",
  "deviceRegistryState",
  "fcmTokens",
  "notificationSettings",
  "attachments",
  "deletionRequests",
] as const;

export interface AccountDeletionInput {
  targetUid?: string;
  confirmationPhrase?: string;
  /**
   * Optional explicit transfer map for multi-member workspaces owned by the user:
   * { [workspaceId]: successorUid }
   * Successor MUST already be an ACTIVE ADMIN or MEMBER of that workspace.
   */
  ownershipTransfers?: Record<string, string>;
}

export interface AuthDeletionAdapter {
  revokeRefreshTokens(uid: string): Promise<void>;
  deleteUser(uid: string): Promise<void>;
}

export interface StorageDeletionAdapter {
  deletePrefix(prefix: string): Promise<number>;
}

export interface AccountDeletionSummary {
  deleted: true;
  auditId: string;
  deletedSoloWorkspacesCount: number;
  transferredWorkspacesCount: number;
  leftSharedWorkspacesCount: number;
  revokedDevicesCount: number;
  revokedTokensCount: number;
  deletedStorageFilesCount: number;
}

/**
 * Deletes all documents in a collection reference in bounded batches (<= 400 docs/batch).
 */
async function deleteCollectionBounded(
  db: Firestore,
  colRef: FirebaseFirestore.CollectionReference
): Promise<number> {
  let deleted = 0;
  while (true) {
    const snap = await colRef.limit(MAX_BATCH_OPS).get();
    if (snap.empty) break;
    const batch = db.batch();
    snap.docs.forEach((doc) => batch.delete(doc.ref));
    await batch.commit();
    deleted += snap.size;
    if (snap.size < MAX_BATCH_OPS) break;
  }
  return deleted;
}

/**
 * Core server-side account deletion engine implementing strict FINORA data-stewardship rules:
 * 1. Verifies authenticated requester owns the target account.
 * 2. Requires recent authentication (auth_time within RECENT_AUTH_WINDOW_SECONDS).
 * 3. Requires explicit confirmation phrase ("DELETE FINORA ACCOUNT").
 * 4. Protects multi-member workspaces: NEVER deletes another user's shared workspace data.
 *    - Sole-owner single-member workspaces are safely deleted along with subcollections & Storage.
 *    - Multi-member owned workspaces require explicit transfer to an active ADMIN/MEMBER
 *      (or block deletion with clear guidance listing affected workspaces).
 *    - Non-owner memberships cleanly remove the caller from memberUids & memberships.
 * 5. Cleans up user-private Firestore records, devices, FCM tokens, and Storage files.
 * 6. Revokes refresh tokens and deletes the Firebase Auth account.
 * 7. Records a minimal PII-free audit log under /deletionAuditLogs/{auditId}.
 */
export async function executeAccountDeletionCore(
  db: Firestore,
  authAdapter: AuthDeletionAdapter,
  storageAdapter: StorageDeletionAdapter,
  caller: { uid: string; authTimeSeconds: number },
  input: AccountDeletionInput,
  nowMs: number = Date.now()
): Promise<AccountDeletionSummary> {
  if (!caller.uid || !isValidId(caller.uid)) {
    throw new HttpsError("unauthenticated", "Authentication required.");
  }

  // 1. Verify requester owns the account being deleted
  if (input.targetUid && input.targetUid !== caller.uid) {
    logWarn("account_deletion_cross_user_denied", {
      callerHash: hashSha256(caller.uid).slice(0, 12),
    });
    throw new HttpsError(
      "permission-denied",
      "You can only delete your own FINORA account."
    );
  }

  // 2. Require recent authentication
  const nowSec = Math.floor(nowMs / 1000);
  if (
    typeof caller.authTimeSeconds !== "number" ||
    caller.authTimeSeconds <= 0 ||
    nowSec - caller.authTimeSeconds > RECENT_AUTH_WINDOW_SECONDS
  ) {
    throw new HttpsError(
      "failed-precondition",
      "RECENT_AUTH_REQUIRED: Please sign in again recently before permanently deleting your account.",
      { reason: "RECENT_AUTH_REQUIRED" }
    );
  }

  // 3. Require explicit user confirmation phrase
  if (input.confirmationPhrase?.trim() !== ACCOUNT_DELETION_CONFIRMATION_PHRASE) {
    throw new HttpsError(
      "invalid-argument",
      `Explicit confirmation phrase '${ACCOUNT_DELETION_CONFIRMATION_PHRASE}' is required.`
    );
  }

  const uid = caller.uid;
  const transfers = input.ownershipTransfers || {};

  // 4. Inspect ALL memberships and classify owned vs shared workspaces BEFORE mutating anything
  const membershipsSnap = await db
    .collection("memberships")
    .where("userId", "==", uid)
    .get();

  interface WorkspacePlan {
    workspaceId: string;
    workspaceName: string;
    action: "DELETE_SOLO" | "TRANSFER_OWNERSHIP" | "LEAVE_SHARED";
    membershipRef: FirebaseFirestore.DocumentReference;
    successorUid?: string;
    remainingMemberUids?: string[];
  }

  const plans: WorkspacePlan[] = [];
  const blockingWorkspaces: Array<{ workspaceId: string; name: string }> = [];

  for (const mDoc of membershipsSnap.docs) {
    const mData = mDoc.data();
    const workspaceId = String(mData.workspaceId || "");
    if (!workspaceId) continue;

    const wsRef = db.collection("workspaces").doc(workspaceId);
    const wsSnap = await wsRef.get();
    if (!wsSnap.exists) {
      plans.push({
        workspaceId,
        workspaceName: workspaceId,
        action: "LEAVE_SHARED",
        membershipRef: mDoc.ref,
      });
      continue;
    }

    const wsData = wsSnap.data()!;
    const ownerId = String(wsData.ownerId || "");
    const memberUids: string[] = Array.isArray(wsData.memberUids)
      ? wsData.memberUids.filter((id): id is string => typeof id === "string")
      : [];
    const otherMembers = memberUids.filter((id) => id !== uid);

    if (ownerId === uid) {
      if (otherMembers.length === 0) {
        plans.push({
          workspaceId,
          workspaceName: String(wsData.name || workspaceId),
          action: "DELETE_SOLO",
          membershipRef: mDoc.ref,
        });
      } else {
        // Multi-member owned workspace: require valid active successor or block deletion!
        const successorUid = transfers[workspaceId];
        if (!successorUid || !otherMembers.includes(successorUid)) {
          blockingWorkspaces.push({
            workspaceId,
            name: String(wsData.name || workspaceId),
          });
          continue;
        }
        const successorMemSnap = await db
          .collection("memberships")
          .doc(`${workspaceId}_${successorUid}`)
          .get();
        const successorData = successorMemSnap.data();
        const validSuccessor =
          successorMemSnap.exists &&
          successorData?.status === "ACTIVE" &&
          (successorData?.role === "ADMIN" || successorData?.role === "MEMBER");

        if (!validSuccessor) {
          blockingWorkspaces.push({
            workspaceId,
            name: String(wsData.name || workspaceId),
          });
          continue;
        }

        plans.push({
          workspaceId,
          workspaceName: String(wsData.name || workspaceId),
          action: "TRANSFER_OWNERSHIP",
          membershipRef: mDoc.ref,
          successorUid,
          remainingMemberUids: otherMembers,
        });
      }
    } else {
      plans.push({
        workspaceId,
        workspaceName: String(wsData.name || workspaceId),
        action: "LEAVE_SHARED",
        membershipRef: mDoc.ref,
        remainingMemberUids: otherMembers,
      });
    }
  }

  if (blockingWorkspaces.length > 0) {
    throw new HttpsError(
      "failed-precondition",
      `SHARED_WORKSPACE_OWNERSHIP_TRANSFER_REQUIRED: Transfer ownership of shared workspace(s) [${blockingWorkspaces
        .map((w) => w.name)
        .join(", ")}] to an active member before deleting your account.`,
      {
        reason: "SHARED_WORKSPACE_OWNERSHIP_TRANSFER_REQUIRED",
        workspaceIds: blockingWorkspaces.map((w) => w.workspaceId),
      }
    );
  }

  // 5. Execute verified workspace plans safely
  let deletedSoloWorkspacesCount = 0;
  let transferredWorkspacesCount = 0;
  let leftSharedWorkspacesCount = 0;
  let deletedStorageFilesCount = 0;

  for (const plan of plans) {
    const wsRef = db.collection("workspaces").doc(plan.workspaceId);

    if (plan.action === "DELETE_SOLO") {
      // Retry-safe ordering: delete Storage prefix & child records BEFORE removing workspace/membership
      // so a transient failure keeps the workspace discoverable on retry with zero orphaned objects.
      deletedStorageFilesCount += await storageAdapter.deletePrefix(
        `workspaces/${plan.workspaceId}/`
      );
      for (const sub of WORKSPACE_SUBCOLLECTIONS) {
        await deleteCollectionBounded(db, wsRef.collection(sub));
      }
      // Clean up any pending/historical invitations for the deleted solo workspace
      while (true) {
        const invSnap = await db
          .collection("workspaceInvitations")
          .where("workspaceId", "==", plan.workspaceId)
          .limit(MAX_BATCH_OPS)
          .get();
        if (invSnap.empty) break;
        const invBatch = db.batch();
        invSnap.docs.forEach((doc) => invBatch.delete(doc.ref));
        await invBatch.commit();
        if (invSnap.size < MAX_BATCH_OPS) break;
      }
      const batch = db.batch();
      batch.delete(wsRef);
      batch.delete(plan.membershipRef);
      await batch.commit();
      deletedSoloWorkspacesCount++;
    } else if (plan.action === "TRANSFER_OWNERSHIP" && plan.successorUid) {
      // Retry-safe ordering: scrub subcollection memberUids BEFORE deleting membership so retry
      // can cleanly resume if subcollection scrubbing hits a transient Firestore error.
      await syncWorkspaceSubcollectionMemberUids(db, plan.workspaceId, "remove", uid);
      const successorMemRef = db
        .collection("memberships")
        .doc(`${plan.workspaceId}_${plan.successorUid}`);
      const batch = db.batch();
      batch.update(wsRef, {
        ownerId: plan.successorUid,
        memberUids: plan.remainingMemberUids || [plan.successorUid],
        revision: FieldValue.increment(1),
        updatedAt: FieldValue.serverTimestamp(),
      });
      batch.update(successorMemRef, {
        role: "OWNER",
        updatedAt: FieldValue.serverTimestamp(),
      });
      batch.delete(plan.membershipRef);
      await batch.commit();
      transferredWorkspacesCount++;
    } else {
      const wsSnap = await wsRef.get();
      if (wsSnap.exists) {
        // Retry-safe ordering: scrub subcollections BEFORE removing membership doc.
        await syncWorkspaceSubcollectionMemberUids(db, plan.workspaceId, "remove", uid);
      }
      const batch = db.batch();
      if (wsSnap.exists) {
        batch.update(wsRef, {
          memberUids: FieldValue.arrayRemove(uid),
          revision: FieldValue.increment(1),
          updatedAt: FieldValue.serverTimestamp(),
        });
      }
      batch.delete(plan.membershipRef);
      await batch.commit();
      leftSharedWorkspacesCount++;
    }
  }

  // 6. Delete user's Firebase Storage files (profile/avatar images) BEFORE deleting user doc & Auth
  // so transient Storage failures never orphan files after Auth deletion.
  deletedStorageFilesCount += await storageAdapter.deletePrefix(`users/${uid}/`);

  // 7. Count & remove user's devices, FCM tokens, and private subcollections
  const userRef = db.collection("users").doc(uid);
  const revokedDevicesCount = (await userRef.collection("devices").get()).size;
  const revokedTokensCount = (await userRef.collection("fcmTokens").get()).size;

  for (const sub of USER_PRIVATE_SUBCOLLECTIONS) {
    await deleteCollectionBounded(db, userRef.collection(sub));
  }
  await userRef.delete();

  // 8. Revoke Auth refresh tokens and delete Firebase Auth record
  await authAdapter.revokeRefreshTokens(uid);
  await authAdapter.deleteUser(uid);

  // 9. Write minimal PII-free deletion audit record (zero email/name/phone retained)
  const auditRef = db.collection("deletionAuditLogs").doc();
  await auditRef.set({
    uidHash: hashSha256(uid),
    deletedAt: FieldValue.serverTimestamp(),
    deletedSoloWorkspacesCount,
    transferredWorkspacesCount,
    leftSharedWorkspacesCount,
    revokedDevicesCount,
    revokedTokensCount,
    deletedStorageFilesCount,
  });

  logInfo("account_deletion_completed", {
    auditId: auditRef.id,
    deletedSoloWorkspacesCount,
    transferredWorkspacesCount,
    leftSharedWorkspacesCount,
  });

  return {
    deleted: true,
    auditId: auditRef.id,
    deletedSoloWorkspacesCount,
    transferredWorkspacesCount,
    leftSharedWorkspacesCount,
    revokedDevicesCount,
    revokedTokensCount,
    deletedStorageFilesCount,
  };
}

export function isExplicitBucketNotFoundError(err: unknown): boolean {
  if (!err || typeof err !== "object") return false;
  const rec = err as { code?: unknown; status?: unknown; message?: unknown };
  const code = rec.code ?? rec.status;
  const msg = typeof rec.message === "string" ? rec.message : "";
  if (code === 404 || code === "404" || code === "storage/bucket-not-found") {
    return /bucket/i.test(msg) || code === "storage/bucket-not-found";
  }
  return /no such bucket|specified bucket does not exist/i.test(msg);
}

export function createProductionStorageDeletionAdapter(): StorageDeletionAdapter {
  const MAX_STORAGE_PAGES = 20;
  return {
    async deletePrefix(prefix: string): Promise<number> {
      try {
        const bucket = getFinoraStorage().bucket(FINORA_STORAGE_BUCKET);
        let totalDeleted = 0;
        let query: Record<string, unknown> | undefined = {
          prefix,
          maxResults: 500,
          autoPaginate: false,
        };
        for (let page = 0; page < MAX_STORAGE_PAGES && query; page++) {
          const [files, nextQuery] = await bucket.getFiles(query);
          if (files.length === 0) break;
          await Promise.all(
            files.map((file) => file.delete({ ignoreNotFound: true }))
          );
          totalDeleted += files.length;
          query = nextQuery as Record<string, unknown> | undefined;
        }
        return totalDeleted;
      } catch (err) {
        if (isExplicitBucketNotFoundError(err)) {
          logWarn("storage_prefix_cleanup_bucket_not_found", {
            prefix,
            reason: err instanceof Error ? err.message : String(err),
          });
          return 0;
        }
        // Fail safely on transient/network/IAM errors so account deletion can be retried cleanly
        // without orphaning Storage objects after Firestore/Auth removal.
        logWarn("storage_prefix_cleanup_failed", {
          prefix,
          reason: err instanceof Error ? err.message : String(err),
        });
        throw new HttpsError(
          "unavailable",
          "STORAGE_CLEANUP_FAILED: Unable to remove stored files right now. No account credentials were removed; please retry account deletion.",
          { reason: "STORAGE_CLEANUP_FAILED" }
        );
      }
    },
  };
}

// --- Exported Firebase Callable Cloud Function (v2) ---

export const deleteUserAccount = onCall(
  { region: FINORA_FUNCTIONS_REGION, enforceAppCheck: false },
  async (request) => {
    const uid = request.auth?.uid;
    const authTimeSeconds =
      typeof request.auth?.token?.auth_time === "number"
        ? request.auth.token.auth_time
        : 0;
    if (!uid) {
      throw new HttpsError("unauthenticated", "Authentication required.");
    }

    const db = getFinoraDb();
    await enforceRateLimit(db, `acct_del:${uid}`, 5, 300_000);
    const input = (request.data || {}) as AccountDeletionInput;
    const auth = getFinoraAuth();

    return executeAccountDeletionCore(
      db,
      {
        revokeRefreshTokens: (u) => auth.revokeRefreshTokens(u),
        deleteUser: (u) => auth.deleteUser(u),
      },
      createProductionStorageDeletionAdapter(),
      { uid, authTimeSeconds },
      input
    );
  }
);
