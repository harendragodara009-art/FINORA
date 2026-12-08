import { onCall, HttpsError } from "firebase-functions/v2/https";
import { Firestore, FieldValue } from "firebase-admin/firestore";
import {
  FINORA_FUNCTIONS_REGION,
  MAX_ACTIVE_DEVICES,
  getFinoraAuth,
  getFinoraDb,
  logInfo,
  logWarn,
} from "./config";
import {
  DevicePlatform,
  enforceRateLimit,
  generateSecureDeviceId,
  isValidDeviceId,
  isValidPlatform,
  sanitizeShortString,
} from "./shared/validation";

export interface RegisterDeviceInput {
  deviceId?: string;
  platform: DevicePlatform;
  deviceLabel?: string;
  osVersion?: string;
  appVersion?: string;
  modelName?: string;
}

export interface RegisterDeviceResult {
  deviceId: string;
  platform: DevicePlatform;
  sessionStatus: "ACTIVE";
  activeDeviceCount: number;
  maxActiveDevices: number;
  reRegisteredExisting: boolean;
}

export interface RevokeDeviceResult {
  revokedCount: number;
  revokedDeviceId?: string;
  allRevoked: boolean;
  tokensInvalidatedCount: number;
}

export interface AuthTokenRevoker {
  revokeRefreshTokens(uid: string): Promise<void>;
}

/**
 * Pure, transaction-safe core logic enforcing the strict 3-active-device cap per user.
 * Uses a per-user server-only serialization document (/users/{uid}/deviceRegistryState/meta)
 * inside db.runTransaction so concurrent 3rd & 4th registrations serialize deterministically.
 * Never trusts client-provided device counts.
 */
export async function registerDeviceSessionCore(
  db: Firestore,
  uid: string,
  input: RegisterDeviceInput
): Promise<RegisterDeviceResult> {
  if (!uid || uid.trim().length === 0) {
    throw new HttpsError("unauthenticated", "Authentication required.");
  }
  if (!isValidPlatform(input.platform)) {
    throw new HttpsError(
      "invalid-argument",
      "platform must be ANDROID, IOS, or WEB."
    );
  }

  const resolvedDeviceId =
    input.deviceId !== undefined && input.deviceId !== ""
      ? input.deviceId
      : generateSecureDeviceId(input.platform);

  if (!isValidDeviceId(resolvedDeviceId)) {
    throw new HttpsError(
      "invalid-argument",
      "deviceId must be 12-128 alphanumeric, underscore, or hyphen characters."
    );
  }

  const safeLabel = sanitizeShortString(
    input.deviceLabel,
    `${input.platform} Device`,
    80
  );
  const safeOsVersion = sanitizeShortString(input.osVersion, "Unknown", 40);
  const safeAppVersion = sanitizeShortString(input.appVersion, "1.0.0", 32);
  const safeModelName = sanitizeShortString(input.modelName, safeLabel, 64);

  const userRef = db.collection("users").doc(uid);
  const devicesCol = userRef.collection("devices");
  const targetDoc = devicesCol.doc(resolvedDeviceId);
  const metaDoc = userRef.collection("deviceRegistryState").doc("meta");

  return db.runTransaction(async (tx) => {
    // 1. Read serialization lock doc + target doc + active device list inside the SAME transaction
    const metaSnap = await tx.get(metaDoc);
    const existingTarget = await tx.get(targetDoc);
    const activeSnap = await tx.get(
      devicesCol.where("sessionStatus", "==", "ACTIVE")
    );

    const existingData = existingTarget.data();
    const alreadyActive =
      existingTarget.exists && existingData?.sessionStatus === "ACTIVE";

    // Authoritative active device count from server Firestore state only
    const activeIds = new Set<string>(activeSnap.docs.map((d) => d.id));
    if (alreadyActive) {
      activeIds.add(resolvedDeviceId);
    }

    if (!alreadyActive && activeIds.size >= MAX_ACTIVE_DEVICES) {
      logWarn("device_registration_rejected_limit", {
        uidHash: uid.slice(0, 8),
        activeCount: activeIds.size,
        maxActiveDevices: MAX_ACTIVE_DEVICES,
        platform: input.platform,
      });
      throw new HttpsError(
        "resource-exhausted",
        `Maximum of ${MAX_ACTIVE_DEVICES} active devices reached. Revoke an existing device before signing in on a new device.`,
        { reason: "DEVICE_LIMIT_EXCEEDED", maxActiveDevices: MAX_ACTIVE_DEVICES }
      );
    }

    const now = FieldValue.serverTimestamp();
    const nextActiveCount = alreadyActive ? activeIds.size : activeIds.size + 1;
    const prevVersion =
      typeof metaSnap.data()?.lockVersion === "number"
        ? metaSnap.data()!.lockVersion
        : 0;

    tx.set(
      targetDoc,
      {
        deviceId: resolvedDeviceId,
        userId: uid,
        platform: input.platform,
        deviceLabel: safeLabel,
        osVersion: safeOsVersion,
        appVersion: safeAppVersion,
        modelName: safeModelName,
        sessionStatus: "ACTIVE",
        registeredAt: existingTarget.exists
          ? existingData?.registeredAt || now
          : now,
        lastActiveAt: now,
        revokedAt: null,
      },
      { merge: true }
    );

    // Mutate serialization lock doc on every registration so racing transactions retry cleanly
    tx.set(
      metaDoc,
      {
        userId: uid,
        activeDeviceCount: nextActiveCount,
        maxActiveDevices: MAX_ACTIVE_DEVICES,
        lockVersion: prevVersion + 1,
        updatedAt: now,
      },
      { merge: true }
    );

    return {
      deviceId: resolvedDeviceId,
      platform: input.platform,
      sessionStatus: "ACTIVE",
      activeDeviceCount: nextActiveCount,
      maxActiveDevices: MAX_ACTIVE_DEVICES,
      reRegisteredExisting: alreadyActive,
    };
  });
}

/**
 * Updates lastActiveAt for an already-registered ACTIVE device.
 * Explicitly rejects REVOKED or unregistered devices so clients invalidate revoked sessions.
 */
export async function heartbeatDeviceSessionCore(
  db: Firestore,
  uid: string,
  deviceId: string
): Promise<{ status: "ACTIVE"; deviceId: string }> {
  if (!uid) {
    throw new HttpsError("unauthenticated", "Authentication required.");
  }
  if (!isValidDeviceId(deviceId)) {
    throw new HttpsError("invalid-argument", "Invalid deviceId.");
  }

  const targetDoc = db
    .collection("users")
    .doc(uid)
    .collection("devices")
    .doc(deviceId);

  return db.runTransaction(async (tx) => {
    const snap = await tx.get(targetDoc);
    if (!snap.exists) {
      throw new HttpsError(
        "not-found",
        "DEVICE_NOT_REGISTERED: Device session is not registered.",
        { reason: "DEVICE_NOT_REGISTERED" }
      );
    }
    if (snap.data()?.sessionStatus !== "ACTIVE") {
      throw new HttpsError(
        "permission-denied",
        "DEVICE_REVOKED: This device session was revoked. Please sign in again.",
        { reason: "DEVICE_REVOKED" }
      );
    }
    tx.update(targetDoc, {
      lastActiveAt: FieldValue.serverTimestamp(),
    });
    return { status: "ACTIVE", deviceId };
  });
}

/**
 * Revokes either a single device owned by the caller or all active devices.
 * Deactivates FCM tokens bound to revoked device(s), updates the serialization lock doc,
 * and revokes Firebase Auth refresh tokens on revokeAll (or when requested).
 */
export async function revokeDeviceSessionCore(
  db: Firestore,
  authRevoker: AuthTokenRevoker,
  uid: string,
  params: { deviceId?: string; revokeAll?: boolean }
): Promise<RevokeDeviceResult> {
  if (!uid) {
    throw new HttpsError("unauthenticated", "Authentication required.");
  }

  const userRef = db.collection("users").doc(uid);
  const devicesCol = userRef.collection("devices");
  const tokensCol = userRef.collection("fcmTokens");
  const metaDoc = userRef.collection("deviceRegistryState").doc("meta");
  const now = FieldValue.serverTimestamp();

  if (params.revokeAll === true) {
    const activeDevicesSnap = await devicesCol
      .where("sessionStatus", "==", "ACTIVE")
      .get();
    const activeTokensSnap = await tokensCol.where("active", "==", true).get();

    const batch = db.batch();
    activeDevicesSnap.docs.forEach((doc) => {
      batch.update(doc.ref, {
        sessionStatus: "REVOKED",
        revokedAt: now,
        lastActiveAt: now,
      });
    });
    activeTokensSnap.docs.forEach((doc) => {
      batch.update(doc.ref, {
        active: false,
        revokedAt: now,
        updatedAt: now,
      });
    });
    batch.set(
      metaDoc,
      {
        userId: uid,
        activeDeviceCount: 0,
        maxActiveDevices: MAX_ACTIVE_DEVICES,
        lockVersion: FieldValue.increment(1),
        updatedAt: now,
      },
      { merge: true }
    );
    await batch.commit();
    await authRevoker.revokeRefreshTokens(uid);

    logInfo("device_sessions_revoked_all", {
      revokedCount: activeDevicesSnap.size,
      tokensInvalidated: activeTokensSnap.size,
    });

    return {
      revokedCount: activeDevicesSnap.size,
      allRevoked: true,
      tokensInvalidatedCount: activeTokensSnap.size,
    };
  }

  const deviceId = params.deviceId;
  if (!isValidDeviceId(deviceId)) {
    throw new HttpsError("invalid-argument", "A valid deviceId is required.");
  }

  const targetRef = devicesCol.doc(deviceId);
  let revokedNow = false;

  await db.runTransaction(async (tx) => {
    const metaSnap = await tx.get(metaDoc);
    const snap = await tx.get(targetRef);
    const activeSnap = await tx.get(
      devicesCol.where("sessionStatus", "==", "ACTIVE")
    );

    if (!snap.exists || snap.data()?.userId !== uid) {
      throw new HttpsError(
        "not-found",
        "Device not found for the authenticated user.",
        { reason: "DEVICE_NOT_FOUND" }
      );
    }

    const wasActive = snap.data()?.sessionStatus === "ACTIVE";
    revokedNow = wasActive;
    const remainingActive = Math.max(
      0,
      activeSnap.docs.filter((d) => d.id !== deviceId).length
    );
    const prevVersion =
      typeof metaSnap.data()?.lockVersion === "number"
        ? metaSnap.data()!.lockVersion
        : 0;

    tx.update(targetRef, {
      sessionStatus: "REVOKED",
      revokedAt: now,
      lastActiveAt: now,
    });
    tx.set(
      metaDoc,
      {
        userId: uid,
        activeDeviceCount: remainingActive,
        maxActiveDevices: MAX_ACTIVE_DEVICES,
        lockVersion: prevVersion + 1,
        updatedAt: now,
      },
      { merge: true }
    );
  });

  // Invalidate any FCM tokens bound to this revoked device
  const boundTokens = await tokensCol
    .where("deviceId", "==", deviceId)
    .where("active", "==", true)
    .get();
  if (!boundTokens.empty) {
    const tokenBatch = db.batch();
    boundTokens.docs.forEach((doc) => {
      tokenBatch.update(doc.ref, {
        active: false,
        revokedAt: now,
        updatedAt: now,
      });
    });
    await tokenBatch.commit();
  }

  // Revoke Auth refresh tokens so a stolen/revoked session cannot silently refresh
  if (revokedNow) {
    await authRevoker.revokeRefreshTokens(uid);
  }

  logInfo("device_session_revoked_single", {
    revokedNow,
    tokensInvalidated: boundTokens.size,
  });

  return {
    revokedCount: revokedNow ? 1 : 0,
    revokedDeviceId: deviceId,
    allRevoked: false,
    tokensInvalidatedCount: boundTokens.size,
  };
}

// --- Exported Firebase Callable Cloud Functions (v2) ---

export const registerDeviceSession = onCall(
  { region: FINORA_FUNCTIONS_REGION, enforceAppCheck: false },
  async (request) => {
    const uid = request.auth?.uid;
    if (!uid) {
      throw new HttpsError("unauthenticated", "Authentication required.");
    }
    const db = getFinoraDb();
    await enforceRateLimit(db, `device_reg:${uid}`, 20, 60_000);
    const data = (request.data || {}) as RegisterDeviceInput;
    return registerDeviceSessionCore(db, uid, data);
  }
);

export const heartbeatDeviceSession = onCall(
  { region: FINORA_FUNCTIONS_REGION, enforceAppCheck: false },
  async (request) => {
    const uid = request.auth?.uid;
    if (!uid) {
      throw new HttpsError("unauthenticated", "Authentication required.");
    }
    const db = getFinoraDb();
    await enforceRateLimit(db, `device_hb:${uid}`, 60, 60_000);
    const { deviceId } = (request.data || {}) as { deviceId?: string };
    return heartbeatDeviceSessionCore(db, uid, deviceId || "");
  }
);

export const revokeDeviceSession = onCall(
  { region: FINORA_FUNCTIONS_REGION, enforceAppCheck: false },
  async (request) => {
    const uid = request.auth?.uid;
    if (!uid) {
      throw new HttpsError("unauthenticated", "Authentication required.");
    }
    const db = getFinoraDb();
    await enforceRateLimit(db, `device_rev:${uid}`, 15, 60_000);
    const data = (request.data || {}) as {
      deviceId?: string;
      revokeAll?: boolean;
    };
    return revokeDeviceSessionCore(db, getFinoraAuth(), uid, data);
  }
);
