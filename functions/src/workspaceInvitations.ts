import * as crypto from "node:crypto";
import { onCall, HttpsError } from "firebase-functions/v2/https";
import { Firestore, FieldValue, Timestamp } from "firebase-admin/firestore";
import {
  FINORA_FUNCTIONS_REGION,
  getFinoraDb,
  logInfo,
  logWarn,
} from "./config";
import {
  enforceRateLimit,
  hashSha256,
  isValidId,
  sanitizeShortString,
} from "./shared/validation";
import { syncWorkspaceSubcollectionMemberUids } from "./shared/workspaceSync";

export type InvitableWorkspaceRole = "ADMIN" | "MEMBER" | "VIEWER";

const ALLOWED_INVITE_ROLES: readonly InvitableWorkspaceRole[] = [
  "ADMIN",
  "MEMBER",
  "VIEWER",
];

const MAX_WORKSPACE_MEMBERS = 25;
const DEFAULT_INVITE_EXPIRY_HOURS = 168; // 7 days
const MIN_INVITE_EXPIRY_HOURS = 1;
const MAX_INVITE_EXPIRY_HOURS = 720; // 30 days
const EMAIL_REGEX = /^[^\s@]+@[^\s@]+\.[^\s@]{2,}$/;

export interface InvitationDeliveryPayload {
  invitationId: string;
  workspaceId: string;
  workspaceName: string;
  role: InvitableWorkspaceRole;
  targetEmailHash: string;
  targetEmailMasked: string;
  expiresAtEpochMs: number;
}

export interface InvitationDeliveryResult {
  delivered: boolean;
  deliveryStatus: "DELIVERED" | "DELIVERY_PROVIDER_NOT_CONFIGURED";
}

/**
 * Pluggable delivery interface for email/push invitation dispatch.
 * Default implementation does NOT send real emails or simulate delivery until
 * an authenticated email/push provider is configured and deployed.
 */
export interface InvitationDeliveryAdapter {
  deliverInvitation(
    payload: InvitationDeliveryPayload
  ): Promise<InvitationDeliveryResult>;
}

export class UnconfiguredInvitationDeliveryAdapter
  implements InvitationDeliveryAdapter
{
  async deliverInvitation(): Promise<InvitationDeliveryResult> {
    return {
      delivered: false,
      deliveryStatus: "DELIVERY_PROVIDER_NOT_CONFIGURED",
    };
  }
}

export interface CreateWorkspaceInvitationInput {
  workspaceId: string;
  targetEmail: string;
  role: InvitableWorkspaceRole;
  expiresInHours?: number;
}

export interface CreateWorkspaceInvitationResult {
  invitationId: string;
  inviteCode: string;
  workspaceId: string;
  role: InvitableWorkspaceRole;
  targetEmailMasked: string;
  status: "PENDING";
  expiresAtEpochMs: number;
  deliveryStatus: "DELIVERED" | "DELIVERY_PROVIDER_NOT_CONFIGURED";
}

export interface AcceptWorkspaceInvitationInput {
  invitationId: string;
  inviteCode: string;
}

export interface AcceptWorkspaceInvitationResult {
  invitationId: string;
  workspaceId: string;
  role: InvitableWorkspaceRole;
  status: "ACCEPTED";
}

export interface RevokeWorkspaceInvitationInput {
  invitationId: string;
}

export interface RevokeWorkspaceInvitationResult {
  invitationId: string;
  workspaceId: string;
  status: "REVOKED";
  alreadyRevoked: boolean;
}

export function normalizeAndValidateEmail(raw: unknown): string {
  if (typeof raw !== "string") {
    throw new HttpsError("invalid-argument", "A valid targetEmail is required.");
  }
  const normalized = raw.trim().toLowerCase();
  if (normalized.length < 5 || normalized.length > 254 || !EMAIL_REGEX.test(normalized)) {
    throw new HttpsError("invalid-argument", "targetEmail format is invalid.");
  }
  return normalized;
}

export function maskEmailForDisplay(normalizedEmail: string): string {
  const [local, domain] = normalizedEmail.split("@");
  if (!local || !domain) return "***";
  const prefix = local.slice(0, Math.min(2, local.length));
  return `${prefix}***@${domain}`;
}

function timingSafeHexEquals(expectedHex: string, candidateHex: string): boolean {
  if (expectedHex.length !== candidateHex.length) return false;
  const a = Buffer.from(expectedHex, "utf8");
  const b = Buffer.from(candidateHex, "utf8");
  return crypto.timingSafeEqual(a, b);
}

/**
 * Creates a server-verified workspace invitation with role authorization, duplicate-active
 * prevention, expiry bounds, hashed invite code, and PII-minimized audit logging.
 */
export async function createWorkspaceInvitationCore(
  db: Firestore,
  deliveryAdapter: InvitationDeliveryAdapter,
  caller: { uid: string; email?: string },
  input: CreateWorkspaceInvitationInput,
  nowMs: number = Date.now()
): Promise<CreateWorkspaceInvitationResult> {
  if (!caller.uid || !isValidId(caller.uid)) {
    throw new HttpsError("unauthenticated", "Authentication required.");
  }
  if (!isValidId(input.workspaceId)) {
    throw new HttpsError("invalid-argument", "Valid workspaceId is required.");
  }
  if (
    typeof input.role !== "string" ||
    !(ALLOWED_INVITE_ROLES as readonly string[]).includes(input.role)
  ) {
    throw new HttpsError(
      "invalid-argument",
      "Invitation role must be ADMIN, MEMBER, or VIEWER (OWNER cannot be minted via invite)."
    );
  }

  const normalizedEmail = normalizeAndValidateEmail(input.targetEmail);
  if (caller.email && caller.email.trim().toLowerCase() === normalizedEmail) {
    throw new HttpsError(
      "invalid-argument",
      "You cannot invite your own account to a workspace you already belong to."
    );
  }

  const expiryHoursRaw =
    input.expiresInHours === undefined
      ? DEFAULT_INVITE_EXPIRY_HOURS
      : input.expiresInHours;
  if (
    typeof expiryHoursRaw !== "number" ||
    !Number.isFinite(expiryHoursRaw) ||
    expiryHoursRaw < MIN_INVITE_EXPIRY_HOURS ||
    expiryHoursRaw > MAX_INVITE_EXPIRY_HOURS
  ) {
    throw new HttpsError(
      "invalid-argument",
      `expiresInHours must be between ${MIN_INVITE_EXPIRY_HOURS} and ${MAX_INVITE_EXPIRY_HOURS}.`
    );
  }

  const targetEmailHash = hashSha256(normalizedEmail);
  const targetEmailMasked = maskEmailForDisplay(normalizedEmail);
  const inviteCode = `FIN-${crypto.randomBytes(16).toString("base64url")}`;
  const inviteCodeHash = hashSha256(inviteCode);
  const invitationId = `inv_${crypto.randomUUID().replace(/-/g, "")}`;
  const expiresAtEpochMs = nowMs + Math.round(expiryHoursRaw * 3600 * 1000);

  const wsRef = db.collection("workspaces").doc(input.workspaceId);
  const callerMemRef = db
    .collection("memberships")
    .doc(`${input.workspaceId}_${caller.uid}`);
  const inviteRef = db.collection("workspaceInvitations").doc(invitationId);
  // Deterministic per-(workspaceId, targetEmailHash) lock doc guarantees strict
  // transactional serialization against concurrent duplicate invitation requests.
  const lockId = hashSha256(`${input.workspaceId}:${targetEmailHash}`);
  const lockRef = db.collection("workspaceInvitationLocks").doc(lockId);
  const activeInvitesQuery = db
    .collection("workspaceInvitations")
    .where("workspaceId", "==", input.workspaceId)
    .where("targetEmailHash", "==", targetEmailHash)
    .where("status", "==", "PENDING");

  let workspaceName = "Workspace";

  await db.runTransaction(async (tx) => {
    const [wsSnap, callerMemSnap, lockSnap, existingPendingSnap] = await Promise.all([
      tx.get(wsRef),
      tx.get(callerMemRef),
      tx.get(lockRef),
      tx.get(activeInvitesQuery),
    ]);

    if (!wsSnap.exists) {
      throw new HttpsError("not-found", "Workspace not found.", {
        reason: "WORKSPACE_NOT_FOUND",
      });
    }
    if (!callerMemSnap.exists || callerMemSnap.data()?.status !== "ACTIVE") {
      throw new HttpsError(
        "permission-denied",
        "Active workspace membership is required to send invitations."
      );
    }

    const callerRole = String(callerMemSnap.data()?.role || "");
    if (callerRole !== "OWNER" && callerRole !== "ADMIN") {
      throw new HttpsError(
        "permission-denied",
        "Only workspace OWNER or ADMIN can create invitations."
      );
    }
    if (callerRole === "ADMIN" && input.role === "ADMIN") {
      throw new HttpsError(
        "permission-denied",
        "Only the workspace OWNER can invite an ADMIN."
      );
    }

    const wsData = wsSnap.data()!;
    workspaceName = sanitizeShortString(wsData.name, "Workspace", 80);
    const memberUids = Array.isArray(wsData.memberUids)
      ? (wsData.memberUids as string[])
      : [];
    if (memberUids.length >= MAX_WORKSPACE_MEMBERS) {
      throw new HttpsError(
        "failed-precondition",
        `Workspace has reached the maximum of ${MAX_WORKSPACE_MEMBERS} members.`
      );
    }

    // Block duplicate non-expired pending invites via BOTH lock doc and query
    const lockData = lockSnap.exists ? lockSnap.data() : undefined;
    const lockExpiresAtMs =
      lockData?.expiresAt instanceof Timestamp ? lockData.expiresAt.toMillis() : 0;
    const lockIsActivePending =
      lockData?.status === "PENDING" && lockExpiresAtMs > nowMs;

    const hasUnexpiredDuplicate =
      lockIsActivePending ||
      existingPendingSnap.docs.some((doc) => {
        const exp = doc.data()?.expiresAt;
        const expMs = exp instanceof Timestamp ? exp.toMillis() : 0;
        return expMs > nowMs;
      });
    if (hasUnexpiredDuplicate) {
      throw new HttpsError(
        "already-exists",
        "An active invitation already exists for this email in this workspace.",
        { reason: "DUPLICATE_ACTIVE_INVITATION" }
      );
    }

    const now = FieldValue.serverTimestamp();
    const prevLockVersion =
      typeof lockData?.lockVersion === "number" ? lockData.lockVersion : 0;
    tx.set(lockRef, {
      workspaceId: input.workspaceId,
      targetEmailHash,
      activeInvitationId: invitationId,
      status: "PENDING",
      expiresAt: Timestamp.fromMillis(expiresAtEpochMs),
      lockVersion: prevLockVersion + 1,
      updatedAt: now,
    });

    tx.set(inviteRef, {
      invitationId,
      workspaceId: input.workspaceId,
      workspaceName,
      invitedByUid: caller.uid,
      invitedByRole: callerRole,
      role: input.role,
      targetEmailHash,
      targetEmailMasked,
      inviteCodeHash,
      status: "PENDING",
      expiresAt: Timestamp.fromMillis(expiresAtEpochMs),
      acceptedByUid: null,
      acceptedAt: null,
      revokedByUid: null,
      revokedAt: null,
      createdAt: now,
      updatedAt: now,
    });

    const auditRef = wsRef.collection("auditLogs").doc();
    tx.set(auditRef, {
      workspaceId: input.workspaceId,
      actorUidHash: hashSha256(caller.uid).slice(0, 16),
      action: "WORKSPACE_INVITATION_CREATED",
      invitationId,
      role: input.role,
      targetEmailHash: targetEmailHash.slice(0, 16),
      createdAt: now,
    });
  });

  const delivery = await deliveryAdapter.deliverInvitation({
    invitationId,
    workspaceId: input.workspaceId,
    workspaceName,
    role: input.role,
    targetEmailHash,
    targetEmailMasked,
    expiresAtEpochMs,
  });

  logInfo("workspace_invitation_created", {
    invitationId,
    workspaceId: input.workspaceId,
    role: input.role,
    deliveryStatus: delivery.deliveryStatus,
    actorUidHash: hashSha256(caller.uid).slice(0, 12),
  });

  return {
    invitationId,
    inviteCode,
    workspaceId: input.workspaceId,
    role: input.role,
    targetEmailMasked,
    status: "PENDING",
    expiresAtEpochMs,
    deliveryStatus: delivery.deliveryStatus,
  };
}

/**
 * Atomically accepts a single-use workspace invitation, verifying invite code, expiration,
 * authenticated email match, and workspace capacity before adding membership.
 */
export async function acceptWorkspaceInvitationCore(
  db: Firestore,
  caller: { uid: string; email?: string; emailVerified?: boolean },
  input: AcceptWorkspaceInvitationInput,
  nowMs: number = Date.now()
): Promise<AcceptWorkspaceInvitationResult> {
  if (!caller.uid || !isValidId(caller.uid)) {
    throw new HttpsError("unauthenticated", "Authentication required.");
  }
  if (caller.emailVerified !== true) {
    throw new HttpsError(
      "failed-precondition",
      "A verified email address is required before accepting a workspace invitation.",
      { reason: "EMAIL_NOT_VERIFIED" }
    );
  }
  if (!isValidId(input.invitationId)) {
    throw new HttpsError("invalid-argument", "Valid invitationId is required.");
  }
  if (typeof input.inviteCode !== "string" || input.inviteCode.trim().length < 12) {
    throw new HttpsError("invalid-argument", "Valid inviteCode is required.");
  }

  const callerEmail = normalizeAndValidateEmail(caller.email);
  const callerEmailHash = hashSha256(callerEmail);
  const candidateCodeHash = hashSha256(input.inviteCode.trim());

  const inviteRef = db.collection("workspaceInvitations").doc(input.invitationId);

  type TxOutcome =
    | { expired: true }
    | { expired: false; result: AcceptWorkspaceInvitationResult };

  const outcome: TxOutcome = await db.runTransaction(async (tx) => {
    const inviteSnap = await tx.get(inviteRef);
    if (!inviteSnap.exists) {
      throw new HttpsError("not-found", "Invitation not found.", {
        reason: "INVITATION_NOT_FOUND",
      });
    }

    const invite = inviteSnap.data()!;
    if (invite.status !== "PENDING") {
      throw new HttpsError(
        "failed-precondition",
        `Invitation cannot be accepted because its status is ${String(invite.status)}.`,
        { reason: "INVITATION_NOT_PENDING" }
      );
    }

    const workspaceId = String(invite.workspaceId || "");
    const expectedEmailHash = String(invite.targetEmailHash || "");
    const lockRef =
      workspaceId && expectedEmailHash
        ? db
            .collection("workspaceInvitationLocks")
            .doc(hashSha256(`${workspaceId}:${expectedEmailHash}`))
        : null;

    const expiresAtMs =
      invite.expiresAt instanceof Timestamp ? invite.expiresAt.toMillis() : 0;
    if (expiresAtMs <= nowMs) {
      const now = FieldValue.serverTimestamp();
      tx.update(inviteRef, {
        status: "EXPIRED",
        updatedAt: now,
      });
      if (lockRef) {
        tx.set(lockRef, { status: "EXPIRED", updatedAt: now }, { merge: true });
      }
      // Return sentinel so the transaction COMMITS the EXPIRED state before we throw!
      return { expired: true };
    }

    const storedCodeHash = String(invite.inviteCodeHash || "");
    if (!timingSafeHexEquals(storedCodeHash, candidateCodeHash)) {
      throw new HttpsError("permission-denied", "Invalid invitation code.", {
        reason: "INVALID_INVITE_CODE",
      });
    }

    if (!timingSafeHexEquals(expectedEmailHash, callerEmailHash)) {
      throw new HttpsError(
        "permission-denied",
        "This invitation was issued to a different email address.",
        { reason: "INVITATION_EMAIL_MISMATCH" }
      );
    }

    const role = String(invite.role || "") as InvitableWorkspaceRole;
    if (!isValidId(workspaceId) || !(ALLOWED_INVITE_ROLES as readonly string[]).includes(role)) {
      throw new HttpsError("failed-precondition", "Corrupted invitation record.");
    }

    const wsRef = db.collection("workspaces").doc(workspaceId);
    const membershipRef = db
      .collection("memberships")
      .doc(`${workspaceId}_${caller.uid}`);

    const [wsSnap, existingMemSnap] = await Promise.all([
      tx.get(wsRef),
      tx.get(membershipRef),
    ]);

    if (!wsSnap.exists) {
      throw new HttpsError("not-found", "Target workspace no longer exists.", {
        reason: "WORKSPACE_NOT_FOUND",
      });
    }

    const wsData = wsSnap.data()!;
    const memberUids = Array.isArray(wsData.memberUids)
      ? (wsData.memberUids as string[])
      : [];
    if (existingMemSnap.exists && existingMemSnap.data()?.status === "ACTIVE") {
      throw new HttpsError(
        "already-exists",
        "You are already an active member of this workspace."
      );
    }
    if (memberUids.length >= MAX_WORKSPACE_MEMBERS && !memberUids.includes(caller.uid)) {
      throw new HttpsError(
        "failed-precondition",
        `Workspace has reached the maximum of ${MAX_WORKSPACE_MEMBERS} members.`
      );
    }

    const now = FieldValue.serverTimestamp();
    tx.update(inviteRef, {
      status: "ACCEPTED",
      acceptedByUid: caller.uid,
      acceptedAt: now,
      updatedAt: now,
    });
    if (lockRef) {
      tx.set(lockRef, { status: "ACCEPTED", updatedAt: now }, { merge: true });
    }

    tx.set(
      membershipRef,
      {
        workspaceId,
        userId: caller.uid,
        role,
        status: "ACTIVE",
        createdAt: existingMemSnap.exists ? existingMemSnap.data()?.createdAt || now : now,
        updatedAt: now,
      },
      { merge: true }
    );

    tx.update(wsRef, {
      memberUids: FieldValue.arrayUnion(caller.uid),
      revision: FieldValue.increment(1),
      updatedAt: now,
    });

    const auditRef = wsRef.collection("auditLogs").doc();
    tx.set(auditRef, {
      workspaceId,
      actorUidHash: hashSha256(caller.uid).slice(0, 16),
      action: "WORKSPACE_INVITATION_ACCEPTED",
      invitationId: input.invitationId,
      role,
      createdAt: now,
    });

    logInfo("workspace_invitation_accepted", {
      invitationId: input.invitationId,
      workspaceId,
      role,
      actorUidHash: hashSha256(caller.uid).slice(0, 12),
    });

    return {
      expired: false,
      result: {
        invitationId: input.invitationId,
        workspaceId,
        role,
        status: "ACCEPTED",
      },
    };
  });

  if (outcome.expired) {
    throw new HttpsError(
      "deadline-exceeded",
      "This workspace invitation has expired.",
      { reason: "INVITATION_EXPIRED" }
    );
  }

  // Backfill denormalized memberUids across existing workspace subcollections so the
  // newly accepted member can immediately query existing shared financial records.
  await syncWorkspaceSubcollectionMemberUids(
    db,
    outcome.result.workspaceId,
    "add",
    caller.uid
  );

  return outcome.result;
}

/**
 * Revokes a pending workspace invitation. Only workspace OWNER or authorized ADMIN may revoke.
 */
export async function revokeWorkspaceInvitationCore(
  db: Firestore,
  callerUid: string,
  input: RevokeWorkspaceInvitationInput
): Promise<RevokeWorkspaceInvitationResult> {
  if (!callerUid || !isValidId(callerUid)) {
    throw new HttpsError("unauthenticated", "Authentication required.");
  }
  if (!isValidId(input.invitationId)) {
    throw new HttpsError("invalid-argument", "Valid invitationId is required.");
  }

  const inviteRef = db.collection("workspaceInvitations").doc(input.invitationId);

  return db.runTransaction(async (tx) => {
    const inviteSnap = await tx.get(inviteRef);
    if (!inviteSnap.exists) {
      throw new HttpsError("not-found", "Invitation not found.", {
        reason: "INVITATION_NOT_FOUND",
      });
    }

    const invite = inviteSnap.data()!;
    const workspaceId = String(invite.workspaceId || "");
    if (!isValidId(workspaceId)) {
      throw new HttpsError("failed-precondition", "Corrupted invitation workspaceId.");
    }

    const callerMemRef = db
      .collection("memberships")
      .doc(`${workspaceId}_${callerUid}`);
    const callerMemSnap = await tx.get(callerMemRef);
    if (!callerMemSnap.exists || callerMemSnap.data()?.status !== "ACTIVE") {
      throw new HttpsError("permission-denied", "Active workspace membership required.");
    }

    const callerRole = String(callerMemSnap.data()?.role || "");
    if (callerRole !== "OWNER" && callerRole !== "ADMIN") {
      throw new HttpsError(
        "permission-denied",
        "Only workspace OWNER or ADMIN can revoke invitations."
      );
    }
    if (callerRole === "ADMIN" && invite.role === "ADMIN") {
      throw new HttpsError(
        "permission-denied",
        "Only the workspace OWNER can revoke an ADMIN invitation."
      );
    }

    if (invite.status === "REVOKED") {
      return {
        invitationId: input.invitationId,
        workspaceId,
        status: "REVOKED",
        alreadyRevoked: true,
      };
    }
    if (invite.status === "ACCEPTED") {
      throw new HttpsError(
        "failed-precondition",
        "Accepted invitations cannot be revoked; revoke the membership instead."
      );
    }

    const now = FieldValue.serverTimestamp();
    tx.update(inviteRef, {
      status: "REVOKED",
      revokedByUid: callerUid,
      revokedAt: now,
      updatedAt: now,
    });
    const targetEmailHash = String(invite.targetEmailHash || "");
    if (targetEmailHash) {
      const lockRef = db
        .collection("workspaceInvitationLocks")
        .doc(hashSha256(`${workspaceId}:${targetEmailHash}`));
      tx.set(lockRef, { status: "REVOKED", updatedAt: now }, { merge: true });
    }

    const auditRef = db
      .collection("workspaces")
      .doc(workspaceId)
      .collection("auditLogs")
      .doc();
    tx.set(auditRef, {
      workspaceId,
      actorUidHash: hashSha256(callerUid).slice(0, 16),
      action: "WORKSPACE_INVITATION_REVOKED",
      invitationId: input.invitationId,
      createdAt: now,
    });

    logWarn("workspace_invitation_revoked", {
      invitationId: input.invitationId,
      workspaceId,
      actorUidHash: hashSha256(callerUid).slice(0, 12),
    });

    return {
      invitationId: input.invitationId,
      workspaceId,
      status: "REVOKED",
      alreadyRevoked: false,
    };
  });
}

// --- Exported Firebase Callable Cloud Functions (v2) ---

export const createWorkspaceInvitation = onCall(
  { region: FINORA_FUNCTIONS_REGION, enforceAppCheck: false },
  async (request) => {
    const uid = request.auth?.uid;
    if (!uid) {
      throw new HttpsError("unauthenticated", "Authentication required.");
    }
    const db = getFinoraDb();
    await enforceRateLimit(db, `ws_invite_create:${uid}`, 15, 60_000);
    const data = (request.data || {}) as CreateWorkspaceInvitationInput;
    const callerEmail =
      typeof request.auth?.token?.email === "string"
        ? request.auth.token.email
        : undefined;
    return createWorkspaceInvitationCore(
      db,
      new UnconfiguredInvitationDeliveryAdapter(),
      { uid, email: callerEmail },
      data
    );
  }
);

export const acceptWorkspaceInvitation = onCall(
  { region: FINORA_FUNCTIONS_REGION, enforceAppCheck: false },
  async (request) => {
    const uid = request.auth?.uid;
    if (!uid) {
      throw new HttpsError("unauthenticated", "Authentication required.");
    }
    const db = getFinoraDb();
    await enforceRateLimit(db, `ws_invite_accept:${uid}`, 15, 60_000);
    const data = (request.data || {}) as AcceptWorkspaceInvitationInput;
    const callerEmail =
      typeof request.auth?.token?.email === "string"
        ? request.auth.token.email
        : undefined;
    const callerEmailVerified = request.auth?.token?.email_verified === true;
    return acceptWorkspaceInvitationCore(
      db,
      { uid, email: callerEmail, emailVerified: callerEmailVerified },
      data
    );
  }
);

export const revokeWorkspaceInvitation = onCall(
  { region: FINORA_FUNCTIONS_REGION, enforceAppCheck: false },
  async (request) => {
    const uid = request.auth?.uid;
    if (!uid) {
      throw new HttpsError("unauthenticated", "Authentication required.");
    }
    const db = getFinoraDb();
    await enforceRateLimit(db, `ws_invite_revoke:${uid}`, 20, 60_000);
    const data = (request.data || {}) as RevokeWorkspaceInvitationInput;
    return revokeWorkspaceInvitationCore(db, uid, data);
  }
);
