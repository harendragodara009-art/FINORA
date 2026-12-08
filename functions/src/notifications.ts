import { onCall, HttpsError } from "firebase-functions/v2/https";
import { Firestore, FieldValue } from "firebase-admin/firestore";
import { BatchResponse, MulticastMessage } from "firebase-admin/messaging";
import {
  FINORA_FUNCTIONS_REGION,
  getFinoraDb,
  getFinoraMessaging,
  logInfo,
  logWarn,
} from "./config";
import {
  DevicePlatform,
  NotificationCategoryId,
  claimIdempotencyKey,
  enforceRateLimit,
  hashSha256,
  isValidCategoryId,
  isValidDeviceId,
  isValidFcmToken,
  isValidPlatform,
  isValidTimeZone,
  sanitizeShortString,
} from "./shared/validation";

export interface UserNotificationPreferences {
  categoryEnabled: Record<string, boolean>;
  quietHoursEnabled: boolean;
  quietHoursStart: string; // "HH:mm" e.g. "22:00"
  quietHoursEnd: string;   // "HH:mm" e.g. "07:00"
  timeZone: string;        // IANA timezone e.g. "Asia/Kolkata"
  hideSensitiveAmountsOnLockScreen: boolean;
  promotionalOptIn: boolean;
}

export const DEFAULT_NOTIFICATION_PREFERENCES: UserNotificationPreferences = {
  categoryEnabled: {
    notif_bill_due: true,
    notif_budget_warn: true,
    notif_savings_goal: false,
    notif_udhar_due: true,
    notif_invoice_due: true,
    notif_family_activity: true,
    notif_business_payments: true,
    notif_security: true,
    notif_sync_status: true,
  },
  quietHoursEnabled: false,
  quietHoursStart: "22:00",
  quietHoursEnd: "07:00",
  timeZone: "Asia/Kolkata",
  hideSensitiveAmountsOnLockScreen: true,
  promotionalOptIn: false,
};

export interface MessagingAdapter {
  sendEachForMulticast(message: MulticastMessage): Promise<BatchResponse>;
}

export interface PolicyEvaluationResult {
  allowed: boolean;
  reason:
    | "ALLOWED"
    | "PROMOTIONAL_NOT_OPTED_IN"
    | "CATEGORY_DISABLED"
    | "QUIET_HOURS_ACTIVE";
}

export interface DispatchNotificationInput {
  uid: string;
  categoryId: NotificationCategoryId;
  idempotencyKey: string;
  title: string;
  detailedBody: string;
  lockScreenSafeBody?: string;
  deepLinkRoute?: string;
  workspaceId?: string;
  isPromotional?: boolean;
  nowUtc?: Date;
}

export interface DispatchNotificationResult {
  status:
    | "SENT"
    | "STORED_NO_ACTIVE_TOKENS"
    | "SUPPRESSED_PREFERENCE"
    | "SUPPRESSED_QUIET_HOURS"
    | "DUPLICATE_SKIPPED";
  notificationId?: string;
  deliveredCount: number;
  invalidTokensCleaned: number;
}

const PERMANENT_INVALID_TOKEN_CODES = new Set([
  "messaging/registration-token-not-registered",
  "messaging/invalid-registration-token",
  "messaging/mismatched-credential",
]);

function parseHhMmToMinutes(hhmm: string): number | null {
  const m = /^([01]\d|2[0-3]):([0-5]\d)$/.exec(hhmm);
  if (!m) return null;
  return parseInt(m[1], 10) * 60 + parseInt(m[2], 10);
}

/**
 * Computes local minutes-since-midnight [0..1439] for a UTC Date in an IANA time zone.
 */
export function getLocalMinutesInTimeZone(dateUtc: Date, timeZone: string): number {
  const safeTz = isValidTimeZone(timeZone) ? timeZone : "Asia/Kolkata";
  const parts = new Intl.DateTimeFormat("en-GB", {
    timeZone: safeTz,
    hour: "2-digit",
    minute: "2-digit",
    hour12: false,
  }).formatToParts(dateUtc);
  const hourStr = parts.find((p) => p.type === "hour")?.value ?? "0";
  const minStr = parts.find((p) => p.type === "minute")?.value ?? "0";
  const hour = parseInt(hourStr, 10) % 24;
  const minute = parseInt(minStr, 10);
  return hour * 60 + minute;
}

/**
 * Checks whether the current local time in the user's time zone falls inside quiet hours.
 * Handles both overnight ranges (e.g. 22:00 -> 07:00) and same-day ranges (e.g. 13:00 -> 15:00).
 */
export function isWithinQuietHours(
  prefs: UserNotificationPreferences,
  nowUtc: Date = new Date()
): boolean {
  if (!prefs.quietHoursEnabled) return false;
  const startMin = parseHhMmToMinutes(prefs.quietHoursStart);
  const endMin = parseHhMmToMinutes(prefs.quietHoursEnd);
  if (startMin === null || endMin === null || startMin === endMin) return false;

  const localMin = getLocalMinutesInTimeZone(nowUtc, prefs.timeZone);
  if (startMin < endMin) {
    return localMin >= startMin && localMin < endMin;
  }
  // Overnight quiet window (e.g. 22:00 to 07:00)
  return localMin >= startMin || localMin < endMin;
}

/**
 * Evaluates user notification preferences, mandatory security bypass, promotional opt-in,
 * and timezone-aware quiet hours before dispatching any push notification.
 */
export function evaluateNotificationPolicy(
  prefs: UserNotificationPreferences,
  categoryId: NotificationCategoryId,
  nowUtc: Date = new Date(),
  isPromotional: boolean = false
): PolicyEvaluationResult {
  // Never send promotional notifications unless explicitly opted in
  if (isPromotional && !prefs.promotionalOptIn) {
    return { allowed: false, reason: "PROMOTIONAL_NOT_OPTED_IN" };
  }

  // Mandatory security alerts bypass quiet hours and cannot be disabled
  if (categoryId === "notif_security") {
    return { allowed: true, reason: "ALLOWED" };
  }

  const enabled =
    prefs.categoryEnabled[categoryId] ??
    DEFAULT_NOTIFICATION_PREFERENCES.categoryEnabled[categoryId] ??
    false;

  if (!enabled) {
    return { allowed: false, reason: "CATEGORY_DISABLED" };
  }

  if (isWithinQuietHours(prefs, nowUtc)) {
    return { allowed: false, reason: "QUIET_HOURS_ACTIVE" };
  }

  return { allowed: true, reason: "ALLOWED" };
}

/**
 * Redacts currency symbols and numeric financial amounts from lock-screen push text
 * whenever hideSensitiveAmountsOnLockScreen is true (the default in FINORA).
 */
export function buildSafePushPayload(
  title: string,
  detailedBody: string,
  lockScreenSafeBody: string | undefined,
  hideSensitiveAmountsOnLockScreen: boolean
): { title: string; body: string; redacted: boolean } {
  const cleanTitle = sanitizeShortString(title, "FINORA Reminder", 100);
  if (!hideSensitiveAmountsOnLockScreen) {
    return {
      title: cleanTitle,
      body: sanitizeShortString(detailedBody, "Open FINORA to review details.", 240),
      redacted: false,
    };
  }

  if (lockScreenSafeBody && lockScreenSafeBody.trim().length > 0) {
    return {
      title: cleanTitle,
      body: sanitizeShortString(lockScreenSafeBody, "Open FINORA to view details.", 200),
      redacted: true,
    };
  }

  // Strip currency values (₹, Rs., Rs, $, €, £, INR, USD, AED, GBP, EUR + digits) if no explicit safe body given
  const stripped = detailedBody
    .replace(/(₹|Rs\.?|\$|€|£|INR|USD|EUR|GBP|AED)\s?[\d,]+(\.\d{1,2})?/gi, "[amount hidden]")
    .replace(/\b\d{1,3}(,\d{2,3})+(\.\d{1,2})?\b/g, "[amount hidden]");

  return {
    title: cleanTitle,
    body: sanitizeShortString(stripped, "Open FINORA to review your update.", 200),
    redacted: true,
  };
}

export async function loadUserNotificationPreferences(
  db: Firestore,
  uid: string
): Promise<UserNotificationPreferences> {
  const snap = await db
    .collection("users")
    .doc(uid)
    .collection("notificationSettings")
    .doc("default")
    .get();
  if (!snap.exists) {
    return { ...DEFAULT_NOTIFICATION_PREFERENCES };
  }
  const d = snap.data() || {};
  return {
    categoryEnabled: {
      ...DEFAULT_NOTIFICATION_PREFERENCES.categoryEnabled,
      ...((d.categoryEnabled as Record<string, boolean> | undefined) || {}),
    },
    quietHoursEnabled: Boolean(d.quietHoursEnabled ?? false),
    quietHoursStart:
      typeof d.quietHoursStart === "string" ? d.quietHoursStart : "22:00",
    quietHoursEnd:
      typeof d.quietHoursEnd === "string" ? d.quietHoursEnd : "07:00",
    timeZone: typeof d.timeZone === "string" ? d.timeZone : "Asia/Kolkata",
    hideSensitiveAmountsOnLockScreen:
      d.hideSensitiveAmountsOnLockScreen !== false,
    promotionalOptIn: d.promotionalOptIn === true,
  };
}

/**
 * Registers an FCM push token bound to an ACTIVE device owned by the authenticated user.
 * Stores token under SHA-256 hash ID so raw tokens never appear in document paths or logs.
 */
export async function registerFcmTokenCore(
  db: Firestore,
  uid: string,
  input: { token: string; deviceId: string; platform: DevicePlatform }
): Promise<{ tokenId: string; deviceId: string; active: true }> {
  if (!uid) {
    throw new HttpsError("unauthenticated", "Authentication required.");
  }
  if (!isValidFcmToken(input.token)) {
    throw new HttpsError("invalid-argument", "Invalid FCM registration token.");
  }
  if (!isValidDeviceId(input.deviceId)) {
    throw new HttpsError("invalid-argument", "Invalid deviceId.");
  }
  if (!isValidPlatform(input.platform)) {
    throw new HttpsError("invalid-argument", "Invalid platform.");
  }

  const deviceSnap = await db
    .collection("users")
    .doc(uid)
    .collection("devices")
    .doc(input.deviceId)
    .get();

  if (!deviceSnap.exists || deviceSnap.data()?.sessionStatus !== "ACTIVE") {
    throw new HttpsError(
      "failed-precondition",
      "Device must be actively registered before binding an FCM token."
    );
  }

  const tokenId = hashSha256(input.token);
  const tokenRef = db
    .collection("users")
    .doc(uid)
    .collection("fcmTokens")
    .doc(tokenId);
  const existingTokenSnap = await tokenRef.get();
  const now = FieldValue.serverTimestamp();
  const payload: Record<string, unknown> = {
    tokenHash: tokenId,
    token: input.token,
    userId: uid,
    deviceId: input.deviceId,
    platform: input.platform,
    active: true,
    updatedAt: now,
  };
  if (!existingTokenSnap.exists || !existingTokenSnap.data()?.createdAt) {
    payload.createdAt = now;
  }
  await tokenRef.set(payload, { merge: true });

  return { tokenId, deviceId: input.deviceId, active: true };
}

/**
 * Revokes a specific FCM token (by token string) or all tokens for a deviceId.
 */
export async function revokeFcmTokenCore(
  db: Firestore,
  uid: string,
  input: { token?: string; deviceId?: string }
): Promise<{ revokedCount: number }> {
  if (!uid) {
    throw new HttpsError("unauthenticated", "Authentication required.");
  }
  const tokensCol = db.collection("users").doc(uid).collection("fcmTokens");
  const now = FieldValue.serverTimestamp();

  if (input.token && isValidFcmToken(input.token)) {
    const tokenId = hashSha256(input.token);
    const ref = tokensCol.doc(tokenId);
    const snap = await ref.get();
    if (!snap.exists) return { revokedCount: 0 };
    await ref.delete();
    return { revokedCount: 1 };
  }

  if (input.deviceId && isValidDeviceId(input.deviceId)) {
    const snap = await tokensCol
      .where("deviceId", "==", input.deviceId)
      .where("active", "==", true)
      .get();
    if (snap.empty) return { revokedCount: 0 };
    const batch = db.batch();
    snap.docs.forEach((d) =>
      batch.update(d.ref, { active: false, revokedAt: now, updatedAt: now })
    );
    await batch.commit();
    return { revokedCount: snap.size };
  }

  throw new HttpsError(
    "invalid-argument",
    "Either token or deviceId must be provided."
  );
}

/**
 * Dispatches an idempotent, preference-aware, quiet-hours-aware, lock-screen-redacted
 * notification to all active FCM tokens of a user and cleans up any invalid/expired tokens.
 */
export async function dispatchUserNotificationCore(
  db: Firestore,
  messaging: MessagingAdapter,
  input: DispatchNotificationInput
): Promise<DispatchNotificationResult> {
  if (!isValidCategoryId(input.categoryId)) {
    throw new Error(`Invalid notification category: ${input.categoryId}`);
  }
  const nowUtc = input.nowUtc ?? new Date();

  // 1. Evaluate user preferences & quiet hours BEFORE claiming idempotency
  //    (so a quiet-hours suppressed reminder can be evaluated again later if still due)
  const prefs = await loadUserNotificationPreferences(db, input.uid);
  const policy = evaluateNotificationPolicy(
    prefs,
    input.categoryId,
    nowUtc,
    input.isPromotional === true
  );
  if (!policy.allowed) {
    return {
      status:
        policy.reason === "QUIET_HOURS_ACTIVE"
          ? "SUPPRESSED_QUIET_HOURS"
          : "SUPPRESSED_PREFERENCE",
      deliveredCount: 0,
      invalidTokensCleaned: 0,
    };
  }

  // 2. Atomic idempotency claim (prevents duplicate reminders & double triggers)
  const claimed = await claimIdempotencyKey(
    db,
    `notif:${input.uid}:${input.idempotencyKey}`,
    7 * 24 * 3600,
    nowUtc.getTime()
  );
  if (!claimed) {
    return {
      status: "DUPLICATE_SKIPPED",
      deliveredCount: 0,
      invalidTokensCleaned: 0,
    };
  }

  // 3. Build lock-screen safe push payload (never exposes sensitive financial amounts by default)
  const safePush = buildSafePushPayload(
    input.title,
    input.detailedBody,
    input.lockScreenSafeBody,
    prefs.hideSensitiveAmountsOnLockScreen
  );

  // 4. Load active FCM tokens (bounded query)
  const tokenSnap = await db
    .collection("users")
    .doc(input.uid)
    .collection("fcmTokens")
    .where("active", "==", true)
    .limit(50)
    .get();

  const tokenDocs = tokenSnap.docs.filter(
    (d) => typeof d.data()?.token === "string" && d.data().token.length >= 32
  );

  let deliveredCount = 0;
  let invalidTokensCleaned = 0;

  if (tokenDocs.length > 0) {
    const tokens = tokenDocs.map((d) => d.data().token as string);
    const multicast: MulticastMessage = {
      tokens,
      notification: {
        title: safePush.title,
        body: safePush.body,
      },
      data: {
        categoryId: input.categoryId,
        deepLinkRoute: input.deepLinkRoute || "notifications",
        workspaceId: input.workspaceId || "",
        redactedForLockScreen: String(safePush.redacted),
        targetUidHash: hashSha256(input.uid).slice(0, 16),
      },
      android: {
        priority: input.categoryId === "notif_security" ? "high" : "normal",
        notification: {
          visibility: safePush.redacted ? "private" : "public",
          channelId: input.categoryId,
        },
      },
    };

    const batchResult = await messaging.sendEachForMulticast(multicast);
    deliveredCount = batchResult.successCount;

    // 5. Clean up invalid or expired FCM tokens automatically
    const staleRefs = batchResult.responses
      .map((resp, idx) => ({ resp, docRef: tokenDocs[idx].ref }))
      .filter(
        ({ resp }) =>
          !resp.success &&
          resp.error?.code &&
          PERMANENT_INVALID_TOKEN_CODES.has(resp.error.code)
      )
      .map(({ docRef }) => docRef);

    if (staleRefs.length > 0) {
      const cleanupBatch = db.batch();
      staleRefs.forEach((ref) => cleanupBatch.delete(ref));
      await cleanupBatch.commit();
      invalidTokensCleaned = staleRefs.length;
      logWarn("fcm_stale_tokens_removed", {
        removedCount: staleRefs.length,
      });
    }
  }

  // 6. Store real notification history record in Firestore (/users/{uid}/notifications/{id})
  const notifRef = db
    .collection("users")
    .doc(input.uid)
    .collection("notifications")
    .doc();
  const now = FieldValue.serverTimestamp();
  await notifRef.set({
    userId: input.uid,
    categoryId: input.categoryId,
    title: safePush.title,
    message: sanitizeShortString(input.detailedBody, safePush.body, 400),
    lockScreenBody: safePush.body,
    redactedForLockScreen: safePush.redacted,
    deepLinkRoute: input.deepLinkRoute || "notifications",
    workspaceId: input.workspaceId || null,
    idempotencyKey: input.idempotencyKey,
    source: "SERVER",
    deliveryStatus: deliveredCount > 0 ? "DELIVERED" : "STORED_IN_APP_ONLY",
    readState: false,
    createdAt: now,
    updatedAt: now,
  });

  logInfo("notification_dispatched", {
    categoryId: input.categoryId,
    deliveredCount,
    invalidTokensCleaned,
  });

  return {
    status: deliveredCount > 0 ? "SENT" : "STORED_NO_ACTIVE_TOKENS",
    notificationId: notifRef.id,
    deliveredCount,
    invalidTokensCleaned,
  };
}

// --- Exported Firebase Callable Cloud Functions (v2) ---

export const registerFcmToken = onCall(
  { region: FINORA_FUNCTIONS_REGION, enforceAppCheck: false },
  async (request) => {
    const uid = request.auth?.uid;
    if (!uid) {
      throw new HttpsError("unauthenticated", "Authentication required.");
    }
    const db = getFinoraDb();
    await enforceRateLimit(db, `fcm_reg:${uid}`, 20, 60_000);
    const data = (request.data || {}) as {
      token?: string;
      deviceId?: string;
      platform?: DevicePlatform;
    };
    return registerFcmTokenCore(db, uid, {
      token: data.token || "",
      deviceId: data.deviceId || "",
      platform: data.platform as DevicePlatform,
    });
  }
);

export const revokeFcmToken = onCall(
  { region: FINORA_FUNCTIONS_REGION, enforceAppCheck: false },
  async (request) => {
    const uid = request.auth?.uid;
    if (!uid) {
      throw new HttpsError("unauthenticated", "Authentication required.");
    }
    const db = getFinoraDb();
    await enforceRateLimit(db, `fcm_rev:${uid}`, 20, 60_000);
    const data = (request.data || {}) as {
      token?: string;
      deviceId?: string;
    };
    return revokeFcmTokenCore(db, uid, data);
  }
);

export function createProductionMessagingAdapter(): MessagingAdapter {
  const messaging = getFinoraMessaging();
  return {
    sendEachForMulticast: (msg: MulticastMessage) =>
      messaging.sendEachForMulticast(msg),
  };
}
