import { onSchedule } from "firebase-functions/v2/scheduler";
import { Firestore, Query, QueryDocumentSnapshot, Timestamp } from "firebase-admin/firestore";
import { getStorage } from "firebase-admin/storage";
import {
  FINORA_FUNCTIONS_REGION,
  FINORA_STORAGE_BUCKET,
  MAX_BATCH_OPS,
  getFinoraDb,
  logInfo,
  logWarn,
} from "./config";
import {
  MessagingAdapter,
  createProductionMessagingAdapter,
  dispatchUserNotificationCore,
} from "./notifications";
import { isValidTimeZone } from "./shared/validation";

export interface ScheduledReminderSummary {
  billsProcessed: number;
  invoicesProcessed: number;
  khataProcessed: number;
  recurringProcessed: number;
  sentOrStoredCount: number;
  skippedDuplicateCount: number;
  suppressedByPolicyCount: number;
  skippedUnauthorizedCount: number;
  failedRecordCount: number;
}

const PAGE_SIZE = 150;
const MAX_PAGES_PER_COLLECTION = 5;

/**
 * Formats a UTC Date as YYYY-MM-DD in a specific IANA timezone for idempotency keys
 * and user-date comparisons, safely falling back to Asia/Kolkata on invalid timezones.
 */
export function formatDateKeyInTimeZone(dateUtc: Date, timeZone: string): string {
  const safeTz = isValidTimeZone(timeZone) ? timeZone : "Asia/Kolkata";
  const parts = new Intl.DateTimeFormat("en-CA", {
    timeZone: safeTz,
    year: "numeric",
    month: "2-digit",
    day: "2-digit",
  }).formatToParts(dateUtc);
  const y = parts.find((p) => p.type === "year")?.value ?? "1970";
  const m = parts.find((p) => p.type === "month")?.value ?? "01";
  const d = parts.find((p) => p.type === "day")?.value ?? "01";
  return `${y}-${m}-${d}`;
}

/**
 * Evaluates whether a real user-configured due date label (YYYY-MM-DD) or dueEpochMs
 * is due today or within `advanceDays` (default 2 days), without fabricating dates.
 */
export function isRecordDueSoon(
  dueDateLabel: unknown,
  dueEpochMs: unknown,
  nowUtc: Date,
  advanceDays: number = 2
): boolean {
  const nowMs = nowUtc.getTime();
  const windowEndMs = nowMs + advanceDays * 24 * 3600 * 1000;

  if (typeof dueEpochMs === "number" && dueEpochMs > 0) {
    return dueEpochMs <= windowEndMs;
  }

  if (typeof dueDateLabel === "string") {
    const trimmed = dueDateLabel.trim();
    if (/^\d{4}-\d{2}-\d{2}$/.test(trimmed)) {
      const parsedMs = Date.parse(`${trimmed}T23:59:59Z`);
      if (!Number.isNaN(parsedMs)) {
        return parsedMs <= windowEndMs;
      }
    }
  }
  return false;
}

/**
 * Fetches up to MAX_PAGES_PER_COLLECTION bounded pages via cursor pagination
 * so active records beyond the first 150 are still processed without unbounded scans.
 */
async function fetchBoundedPages(baseQuery: Query): Promise<QueryDocumentSnapshot[]> {
  const collected: QueryDocumentSnapshot[] = [];
  let cursor: QueryDocumentSnapshot | undefined;
  for (let page = 0; page < MAX_PAGES_PER_COLLECTION; page++) {
    const q = cursor ? baseQuery.startAfter(cursor).limit(PAGE_SIZE) : baseQuery.limit(PAGE_SIZE);
    const snap = await q.get();
    if (snap.empty) break;
    collected.push(...snap.docs);
    if (snap.size < PAGE_SIZE) break;
    cursor = snap.docs[snap.docs.length - 1];
  }
  return collected;
}

/**
 * Verifies the reminder recipient is still an authorized member of the workspace
 * before dispatching any workspace financial reminder (prevents leaking reminders
 * to removed/revoked workspace members).
 */
async function isAuthorizedWorkspaceRecipient(
  db: Firestore,
  cache: Map<string, boolean>,
  workspaceId: string,
  uid: string,
  docMemberUids: unknown
): Promise<boolean> {
  if (!Array.isArray(docMemberUids) || !docMemberUids.includes(uid)) {
    return false;
  }
  const cacheKey = `${workspaceId}_${uid}`;
  const cached = cache.get(cacheKey);
  if (cached !== undefined) return cached;

  const membershipSnap = await db.collection("memberships").doc(cacheKey).get();
  if (membershipSnap.exists) {
    const allowed = membershipSnap.data()?.status === "ACTIVE";
    cache.set(cacheKey, allowed);
    return allowed;
  }

  const wsSnap = await db.collection("workspaces").doc(workspaceId).get();
  if (wsSnap.exists) {
    const wsMembers = wsSnap.data()?.memberUids;
    const allowed = Array.isArray(wsMembers) && wsMembers.includes(uid);
    cache.set(cacheKey, allowed);
    return allowed;
  }

  // Fail closed: never send financial reminders for orphaned/deleted workspaces
  cache.set(cacheKey, false);
  return false;
}

/**
 * Cost-controlled scheduled reminder processor:
 * - Uses bounded, paginated collection-group queries targeting ONLY active/unsettled records
 *   (never scans every user's entire database).
 * - Verifies active workspace membership before sending any workspace reminder.
 * - Isolates per-record errors so one malformed document cannot abort the hourly sweep.
 * - Processes strictly real user records with real user-configured dates.
 * - Uses deterministic per-day idempotency keys to guarantee zero duplicate reminders.
 */
export async function processScheduledRemindersCore(
  db: Firestore,
  messaging: MessagingAdapter,
  nowUtc: Date = new Date()
): Promise<ScheduledReminderSummary> {
  const summary: ScheduledReminderSummary = {
    billsProcessed: 0,
    invoicesProcessed: 0,
    khataProcessed: 0,
    recurringProcessed: 0,
    sentOrStoredCount: 0,
    skippedDuplicateCount: 0,
    suppressedByPolicyCount: 0,
    skippedUnauthorizedCount: 0,
    failedRecordCount: 0,
  };

  const todayKeyUtc = formatDateKeyInTimeZone(nowUtc, "UTC");
  const authCache = new Map<string, boolean>();

  // 1. Upcoming Bills & Debt Dues (collectionGroup: debts where status == ACTIVE)
  const activeDebts = await fetchBoundedPages(
    db.collectionGroup("debts").where("status", "==", "ACTIVE")
  );

  for (const doc of activeDebts) {
    const d = doc.data();
    const uid = typeof d.createdByUid === "string" ? d.createdByUid : "";
    const workspaceId = typeof d.workspaceId === "string" ? d.workspaceId : "";
    const title = typeof d.title === "string" ? d.title : "Bill";
    if (!uid || !workspaceId) continue;

    if (!isRecordDueSoon(d.dueDateLabel, d.dueEpochMs, nowUtc, 2)) continue;
    if (!(await isAuthorizedWorkspaceRecipient(db, authCache, workspaceId, uid, d.memberUids))) {
      summary.skippedUnauthorizedCount++;
      continue;
    }
    summary.billsProcessed++;

    try {
      const res = await dispatchUserNotificationCore(db, messaging, {
        uid,
        categoryId: "notif_bill_due",
        idempotencyKey: `rem_bill_${workspaceId}_${doc.id}_${todayKeyUtc}`,
        title: "Upcoming Bill Reminder",
        detailedBody: `Bill '${title}' has an upcoming due date (${d.dueDateLabel || "scheduled"}).`,
        lockScreenSafeBody: "You have an upcoming bill reminder in FINORA.",
        deepLinkRoute: "personal/bills",
        workspaceId,
        nowUtc,
      });
      tallyDispatchResult(summary, res.status);
    } catch (err) {
      summary.failedRecordCount++;
      logWarn("scheduled_reminder_record_failed", {
        collection: "debts",
        docId: doc.id,
        reason: err instanceof Error ? err.message : String(err),
      });
    }
  }

  // 2. Overdue / Due Business Invoices (collectionGroup: invoices where status in [SENT, PARTIAL, OVERDUE])
  const unpaidInvoices = await fetchBoundedPages(
    db.collectionGroup("invoices").where("status", "in", ["SENT", "PARTIAL", "OVERDUE"])
  );

  for (const doc of unpaidInvoices) {
    const d = doc.data();
    const uid = typeof d.createdByUid === "string" ? d.createdByUid : "";
    const workspaceId = typeof d.workspaceId === "string" ? d.workspaceId : "";
    const invNumber =
      typeof d.invoiceNumber === "string" ? d.invoiceNumber : doc.id;
    if (!uid || !workspaceId) continue;

    const isDue =
      d.status === "OVERDUE" ||
      isRecordDueSoon(d.dueDateLabel, d.dueEpochMs, nowUtc, 2);
    if (!isDue) continue;
    if (!(await isAuthorizedWorkspaceRecipient(db, authCache, workspaceId, uid, d.memberUids))) {
      summary.skippedUnauthorizedCount++;
      continue;
    }
    summary.invoicesProcessed++;

    try {
      const res = await dispatchUserNotificationCore(db, messaging, {
        uid,
        categoryId: "notif_invoice_due",
        idempotencyKey: `rem_inv_${workspaceId}_${doc.id}_${todayKeyUtc}`,
        title: "Invoice Payment Reminder",
        detailedBody: `Invoice ${invNumber} is due or awaiting payment.`,
        lockScreenSafeBody: "An invoice payment follow-up is ready in FINORA.",
        deepLinkRoute: `business/invoices/${doc.id}`,
        workspaceId,
        nowUtc,
      });
      tallyDispatchResult(summary, res.status);
    } catch (err) {
      summary.failedRecordCount++;
      logWarn("scheduled_reminder_record_failed", {
        collection: "invoices",
        docId: doc.id,
        reason: err instanceof Error ? err.message : String(err),
      });
    }
  }

  // 3. Unsettled Udhar Khata Entries with an explicit user-configured reminderDateLabel / reminderEpochMs
  const openKhata = await fetchBoundedPages(
    db.collectionGroup("khataEntries").where("settled", "==", false)
  );

  for (const doc of openKhata) {
    const d = doc.data();
    const uid = typeof d.createdByUid === "string" ? d.createdByUid : "";
    const workspaceId = typeof d.workspaceId === "string" ? d.workspaceId : "";
    if (!uid || !workspaceId) continue;

    // Only notify when the user explicitly configured a due/reminder date on this Khata entry
    if (!d.dueDateLabel && !d.reminderEpochMs) continue;
    if (!isRecordDueSoon(d.dueDateLabel, d.reminderEpochMs, nowUtc, 1)) continue;
    if (!(await isAuthorizedWorkspaceRecipient(db, authCache, workspaceId, uid, d.memberUids))) {
      summary.skippedUnauthorizedCount++;
      continue;
    }
    summary.khataProcessed++;

    try {
      const res = await dispatchUserNotificationCore(db, messaging, {
        uid,
        categoryId: "notif_udhar_due",
        idempotencyKey: `rem_khata_${workspaceId}_${doc.id}_${todayKeyUtc}`,
        title: "Udhar Khata Follow-up",
        detailedBody: "A scheduled Udhar Khata settlement reminder is due today.",
        lockScreenSafeBody: "You have a scheduled Khata reminder in FINORA.",
        deepLinkRoute: "khata/reminders",
        workspaceId,
        nowUtc,
      });
      tallyDispatchResult(summary, res.status);
    } catch (err) {
      summary.failedRecordCount++;
      logWarn("scheduled_reminder_record_failed", {
        collection: "khataEntries",
        docId: doc.id,
        reason: err instanceof Error ? err.message : String(err),
      });
    }
  }

  // 4. User-enabled Recurring Transactions with explicit nextReminderEpochMs
  const recurringTxs = await fetchBoundedPages(
    db.collectionGroup("transactions").where("recurring", "==", true)
  );

  for (const doc of recurringTxs) {
    const d = doc.data();
    const uid = typeof d.createdByUid === "string" ? d.createdByUid : "";
    const workspaceId = typeof d.workspaceId === "string" ? d.workspaceId : "";
    const title = typeof d.title === "string" ? d.title : "Recurring item";
    if (!uid || !workspaceId) continue;
    if (!d.nextReminderDateLabel && !d.nextReminderEpochMs) continue;
    if (
      !isRecordDueSoon(
        d.nextReminderDateLabel,
        d.nextReminderEpochMs,
        nowUtc,
        1
      )
    ) {
      continue;
    }
    if (!(await isAuthorizedWorkspaceRecipient(db, authCache, workspaceId, uid, d.memberUids))) {
      summary.skippedUnauthorizedCount++;
      continue;
    }
    summary.recurringProcessed++;

    try {
      const res = await dispatchUserNotificationCore(db, messaging, {
        uid,
        categoryId: "notif_bill_due",
        idempotencyKey: `rem_rec_${workspaceId}_${doc.id}_${todayKeyUtc}`,
        title: "Recurring Entry Reminder",
        detailedBody: `Recurring entry '${title}' is scheduled for review.`,
        lockScreenSafeBody: "A recurring entry reminder is due in FINORA.",
        deepLinkRoute: "personal/recurring",
        workspaceId,
        nowUtc,
      });
      tallyDispatchResult(summary, res.status);
    } catch (err) {
      summary.failedRecordCount++;
      logWarn("scheduled_reminder_record_failed", {
        collection: "transactions",
        docId: doc.id,
        reason: err instanceof Error ? err.message : String(err),
      });
    }
  }

  logInfo("scheduled_reminders_completed", { ...summary });
  return summary;
}

function tallyDispatchResult(
  summary: ScheduledReminderSummary,
  status: string
): void {
  if (status === "SENT" || status === "STORED_NO_ACTIVE_TOKENS") {
    summary.sentOrStoredCount++;
  } else if (status === "DUPLICATE_SKIPPED") {
    summary.skippedDuplicateCount++;
  } else {
    summary.suppressedByPolicyCount++;
  }
}

export interface StorageObjectDeleter {
  deleteObjectIfExists(objectPath: string): Promise<boolean>;
}

export function createFirebaseStorageObjectDeleter(
  bucketName: string = FINORA_STORAGE_BUCKET
): StorageObjectDeleter {
  return {
    async deleteObjectIfExists(objectPath: string): Promise<boolean> {
      const file = getStorage().bucket(bucketName).file(objectPath);
      const [exists] = await file.exists();
      if (!exists) return false;
      await file.delete({ ignoreNotFound: true });
      return true;
    },
  };
}

const PENDING_UPLOAD_CLEANUP_GRACE_MS = 60_000;

/**
 * Bounded batch cleanup of expired operational records (systemIdempotency, rateLimits,
 * and abandoned/expired PENDING_UPLOAD signed-storage attachments) to keep storage
 * overhead, orphaned objects, and billing strictly controlled.
 */
export async function cleanupExpiredOperationalRecordsCore(
  db: Firestore,
  nowUtc: Date = new Date(),
  storageDeleter?: StorageObjectDeleter
): Promise<{
  deletedIdempotency: number;
  deletedRateLimits: number;
  deletedExpiredPendingUploads: number;
  deletedOrphanStorageObjects: number;
}> {
  const cutoff = Timestamp.fromDate(nowUtc);
  const cutoffMs = nowUtc.getTime();

  const expiredIdemp = await db
    .collection("systemIdempotency")
    .where("expiresAt", "<=", cutoff)
    .limit(MAX_BATCH_OPS)
    .get();

  if (!expiredIdemp.empty) {
    const batch = db.batch();
    expiredIdemp.docs.forEach((doc) => batch.delete(doc.ref));
    await batch.commit();
  }

  const expiredRates = await db
    .collection("rateLimits")
    .where("expiresAt", "<=", cutoff)
    .limit(MAX_BATCH_OPS)
    .get();

  if (!expiredRates.empty) {
    const batch = db.batch();
    expiredRates.docs.forEach((doc) => batch.delete(doc.ref));
    await batch.commit();
  }

  // Cleanup abandoned / expired PENDING_UPLOAD signed-storage records (never touches CONFIRMED)
  const pendingAttachments = await db
    .collectionGroup("attachments")
    .where("status", "==", "PENDING_UPLOAD")
    .limit(MAX_BATCH_OPS)
    .get();

  const expiredPendingDocs = pendingAttachments.docs.filter((doc) => {
    const data = doc.data();
    if (data?.status !== "PENDING_UPLOAD") return false;
    const expiresAtMs =
      data.uploadUrlExpiresAt instanceof Timestamp
        ? data.uploadUrlExpiresAt.toMillis()
        : 0;
    return expiresAtMs > 0 && expiresAtMs + PENDING_UPLOAD_CLEANUP_GRACE_MS <= cutoffMs;
  });

  let deletedOrphanStorageObjects = 0;
  if (expiredPendingDocs.length > 0) {
    if (storageDeleter) {
      for (const doc of expiredPendingDocs) {
        const objectPath = doc.data()?.objectPath;
        if (typeof objectPath === "string" && objectPath.length > 0) {
          try {
            const removed = await storageDeleter.deleteObjectIfExists(objectPath);
            if (removed) deletedOrphanStorageObjects++;
          } catch (err) {
            logWarn("pending_upload_orphan_delete_failed", {
              attachmentId: doc.id,
              message: err instanceof Error ? err.message : "unknown",
            });
          }
        }
      }
    }
    const batch = db.batch();
    expiredPendingDocs.forEach((doc) => batch.delete(doc.ref));
    await batch.commit();
  }

  return {
    deletedIdempotency: expiredIdemp.size,
    deletedRateLimits: expiredRates.size,
    deletedExpiredPendingUploads: expiredPendingDocs.length,
    deletedOrphanStorageObjects,
  };
}

// --- Exported Firebase Scheduled Cloud Functions (v2) ---

export const runScheduledReminders = onSchedule(
  {
    region: FINORA_FUNCTIONS_REGION,
    schedule: "0 * * * *", // Hourly timezone-aware sweep
    timeZone: "Asia/Kolkata",
    retryCount: 2,
  },
  async () => {
    const db = getFinoraDb();
    const messaging = createProductionMessagingAdapter();
    await processScheduledRemindersCore(db, messaging, new Date());
  }
);

export const cleanupExpiredOperationalRecords = onSchedule(
  {
    region: FINORA_FUNCTIONS_REGION,
    schedule: "30 3 * * *", // Daily at 03:30 IST
    timeZone: "Asia/Kolkata",
    retryCount: 1,
  },
  async () => {
    const db = getFinoraDb();
    const storageDeleter = createFirebaseStorageObjectDeleter();
    const result = await cleanupExpiredOperationalRecordsCore(db, new Date(), storageDeleter);
    logInfo("operational_cleanup_completed", result);
  }
);
