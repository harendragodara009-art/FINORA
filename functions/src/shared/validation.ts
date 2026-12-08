import * as crypto from "node:crypto";
import { Firestore, Timestamp, FieldValue } from "firebase-admin/firestore";
import { HttpsError } from "firebase-functions/v2/https";

export type DevicePlatform = "ANDROID" | "IOS" | "WEB";

export const VALID_PLATFORMS: readonly DevicePlatform[] = ["ANDROID", "IOS", "WEB"];

export const ALL_NOTIFICATION_CATEGORIES = [
  "notif_bill_due",
  "notif_budget_warn",
  "notif_savings_goal",
  "notif_udhar_due",
  "notif_invoice_due",
  "notif_family_activity",
  "notif_business_payments",
  "notif_security",
  "notif_sync_status",
] as const;

export type NotificationCategoryId = (typeof ALL_NOTIFICATION_CATEGORIES)[number];

export function isValidId(value: unknown): value is string {
  return (
    typeof value === "string" &&
    value.length >= 1 &&
    value.length <= 128 &&
    /^[a-zA-Z0-9_-]+$/.test(value)
  );
}

export function isValidDeviceId(value: unknown): value is string {
  return (
    typeof value === "string" &&
    value.length >= 12 &&
    value.length <= 128 &&
    /^[a-zA-Z0-9_-]+$/.test(value)
  );
}

export function isValidPlatform(value: unknown): value is DevicePlatform {
  return (
    typeof value === "string" &&
    (VALID_PLATFORMS as readonly string[]).includes(value)
  );
}

export function isValidFcmToken(value: unknown): value is string {
  return (
    typeof value === "string" &&
    value.length >= 32 &&
    value.length <= 4096 &&
    !/\s/.test(value)
  );
}

export function isValidCategoryId(value: unknown): value is NotificationCategoryId {
  return (
    typeof value === "string" &&
    (ALL_NOTIFICATION_CATEGORIES as readonly string[]).includes(value)
  );
}

export function isValidTimeZone(tz: unknown): tz is string {
  if (typeof tz !== "string" || tz.length < 3 || tz.length > 64) return false;
  try {
    Intl.DateTimeFormat("en-US", { timeZone: tz }).format(new Date());
    return true;
  } catch {
    return false;
  }
}

export function isValidHhMm(value: unknown): value is string {
  if (typeof value !== "string") return false;
  const match = /^([01]\d|2[0-3]):([0-5]\d)$/.exec(value);
  return match !== null;
}

export function sanitizeShortString(
  raw: unknown,
  fallback: string,
  maxLen: number
): string {
  if (typeof raw !== "string") return fallback;
  const cleaned = raw.replace(/[\r\n\t]+/g, " ").trim().slice(0, maxLen);
  return cleaned.length > 0 ? cleaned : fallback;
}

export function generateSecureDeviceId(platform: DevicePlatform): string {
  const prefix = platform.toLowerCase();
  const randomPart = crypto.randomBytes(18).toString("base64url");
  return `dev_${prefix}_${randomPart}`;
}

export function hashSha256(input: string): string {
  return crypto.createHash("sha256").update(input).digest("hex");
}

/**
 * Atomic Firestore idempotency lock using create() so concurrent or retried workers
 * never send duplicate reminders or notifications.
 * Returns true if the caller acquired the lock; false if already claimed.
 */
export async function claimIdempotencyKey(
  db: Firestore,
  key: string,
  ttlSeconds: number,
  nowMs: number = Date.now()
): Promise<boolean> {
  const safeId = hashSha256(key);
  const ref = db.collection("systemIdempotency").doc(safeId);
  const expiresAt = Timestamp.fromMillis(nowMs + ttlSeconds * 1000);
  try {
    await ref.create({
      keyHash: safeId,
      createdAt: FieldValue.serverTimestamp(),
      expiresAt,
    });
    return true;
  } catch (err: unknown) {
    const code = (err as { code?: number | string })?.code;
    if (code === 6 || code === "already-exists") {
      return false;
    }
    throw err;
  }
}

/**
 * Transactional per-user rate limiter backed by server-only /rateLimits/{scopeHash}.
 * Throws HttpsError("resource-exhausted") when the window quota is exceeded.
 */
export async function enforceRateLimit(
  db: Firestore,
  scopeKey: string,
  maxRequests: number,
  windowMs: number,
  nowMs: number = Date.now()
): Promise<void> {
  const docId = hashSha256(scopeKey);
  const ref = db.collection("rateLimits").doc(docId);

  await db.runTransaction(async (tx) => {
    const snap = await tx.get(ref);
    const data = snap.data();
    const windowStartMs =
      typeof data?.windowStartMs === "number" ? data.windowStartMs : 0;
    const count = typeof data?.count === "number" ? data.count : 0;

    if (!snap.exists || nowMs - windowStartMs >= windowMs) {
      tx.set(ref, {
        windowStartMs: nowMs,
        count: 1,
        expiresAt: Timestamp.fromMillis(nowMs + windowMs),
        updatedAt: FieldValue.serverTimestamp(),
      });
      return;
    }

    if (count >= maxRequests) {
      throw new HttpsError(
        "resource-exhausted",
        "Too many requests. Please wait a moment and try again."
      );
    }

    tx.update(ref, {
      count: count + 1,
      updatedAt: FieldValue.serverTimestamp(),
    });
  });
}
