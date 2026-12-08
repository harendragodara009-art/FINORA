import { test, before, after, beforeEach } from "node:test";
import * as assert from "node:assert/strict";
import * as fs from "node:fs";
import * as path from "node:path";
import { initializeApp, deleteApp, App } from "firebase-admin/app";
import { getFirestore, Firestore, Timestamp } from "firebase-admin/firestore";
import { BatchResponse, MulticastMessage } from "firebase-admin/messaging";
import {
  registerDeviceSessionCore,
  heartbeatDeviceSessionCore,
  revokeDeviceSessionCore,
} from "../deviceRegistry";
import {
  registerFcmTokenCore,
  revokeFcmTokenCore,
  dispatchUserNotificationCore,
  evaluateNotificationPolicy,
  buildSafePushPayload,
  isWithinQuietHours,
  DEFAULT_NOTIFICATION_PREFERENCES,
  MessagingAdapter,
} from "../notifications";
import {
  processScheduledRemindersCore,
  cleanupExpiredOperationalRecordsCore,
  StorageObjectDeleter,
} from "../scheduledReminders";
import * as indexExports from "../index";
import {
  ACCOUNT_DELETION_CONFIRMATION_PHRASE,
  executeAccountDeletionCore,
  isExplicitBucketNotFoundError,
} from "../accountDeletion";
import {
  GCS_IF_GENERATION_MATCH_HEADER,
  GCS_CREATE_ONLY_GENERATION_MATCH,
  UPLOAD_URL_TTL_SECONDS,
  requestStorageUploadUrlCore,
  confirmStorageUploadCore,
  requestStorageDownloadUrlCore,
  SignedStorageAdapter,
  StoredObjectMetadata,
} from "../signedStorage";
import {
  createWorkspaceInvitationCore,
  acceptWorkspaceInvitationCore,
  revokeWorkspaceInvitationCore,
  UnconfiguredInvitationDeliveryAdapter,
} from "../workspaceInvitations";

const TEST_PROJECT_ID = "demo-finora-backend-tests";
const TEST_DB_ID =
  process.env.FINORA_FIRESTORE_DATABASE_ID ||
  "ai-studio-android-aureva-f295190a-557b-4fff-b8b4-73edce0cb980";
const EMULATOR_HOST = process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085";

let app: App;
let db: Firestore;

async function clearEmulatorDb(): Promise<void> {
  const url = `http://${EMULATOR_HOST}/emulator/v1/projects/${TEST_PROJECT_ID}/databases/${TEST_DB_ID}/documents`;
  const resp = await fetch(url, { method: "DELETE" });
  if (!resp.ok) {
    throw new Error(`Failed to clear Firestore emulator (${resp.status}): ${await resp.text()}`);
  }
}

before(() => {
  process.env.FIRESTORE_EMULATOR_HOST = EMULATOR_HOST;
  app = initializeApp({ projectId: TEST_PROJECT_ID }, "finora-backend-test-app");
  db = getFirestore(app, TEST_DB_ID);
});

after(async () => {
  if (app) {
    await deleteApp(app);
  }
});

beforeEach(async () => {
  await clearEmulatorDb();
});

// =========================================================================
// 1. DEVICE REGISTRY (1st, 2nd, 3rd, 4th REJECT, REVOCATION, CONCURRENCY)
// =========================================================================

test("Device Registry: registers 1st, 2nd, and 3rd devices, rejects 4th, and allows re-registration after revocation", async () => {
  const uid = "user_dev_limit_01";
  const revokedRefreshUids: string[] = [];
  const authRevoker = {
    async revokeRefreshTokens(u: string) {
      revokedRefreshUids.push(u);
    },
  };

  // 1st device (ANDROID)
  const d1 = await registerDeviceSessionCore(db, uid, {
    platform: "ANDROID",
    deviceLabel: "Pixel 9",
  });
  assert.equal(d1.sessionStatus, "ACTIVE");
  assert.equal(d1.activeDeviceCount, 1);
  assert.ok(d1.deviceId.startsWith("dev_android_"));

  // 2nd device (IOS)
  const d2 = await registerDeviceSessionCore(db, uid, {
    platform: "IOS",
    deviceLabel: "iPhone 16",
  });
  assert.equal(d2.activeDeviceCount, 2);
  assert.ok(d2.deviceId.startsWith("dev_ios_"));

  // 3rd device (WEB)
  const d3 = await registerDeviceSessionCore(db, uid, {
    platform: "WEB",
    deviceLabel: "Chrome Desktop",
  });
  assert.equal(d3.activeDeviceCount, 3);
  assert.ok(d3.deviceId.startsWith("dev_web_"));

  // Idempotent re-registration of already-active 1st device succeeds without exceeding cap
  const d1Again = await registerDeviceSessionCore(db, uid, {
    deviceId: d1.deviceId,
    platform: "ANDROID",
    deviceLabel: "Pixel 9 Updated",
  });
  assert.equal(d1Again.reRegisteredExisting, true);
  assert.equal(d1Again.activeDeviceCount, 3);

  // 4th device MUST be rejected with resource-exhausted
  await assert.rejects(
    () =>
      registerDeviceSessionCore(db, uid, {
        platform: "ANDROID",
        deviceLabel: "Unauthorized 4th Device",
      }),
    (err: unknown) => {
      assert.equal((err as { code?: string }).code, "resource-exhausted");
      return true;
    }
  );

  // Bind an FCM token to d2, then revoke d2 -> token deactivated, refresh tokens revoked, heartbeat denied
  const tok = await registerFcmTokenCore(db, uid, {
    token: "fcm_token_valid_device_2_abcdefghijklmnopqrstuvwxyz_0123456789",
    deviceId: d2.deviceId,
    platform: "IOS",
  });
  assert.equal(tok.active, true);

  const rev = await revokeDeviceSessionCore(db, authRevoker, uid, {
    deviceId: d2.deviceId,
  });
  assert.equal(rev.revokedCount, 1);
  assert.equal(rev.tokensInvalidatedCount, 1);
  assert.deepEqual(revokedRefreshUids, [uid]);

  // Revoked device heartbeat MUST fail with permission-denied
  await assert.rejects(
    () => heartbeatDeviceSessionCore(db, uid, d2.deviceId),
    (err: unknown) => {
      assert.equal((err as { code?: string }).code, "permission-denied");
      return true;
    }
  );

  // Active device heartbeat succeeds
  const hb = await heartbeatDeviceSessionCore(db, uid, d1.deviceId);
  assert.equal(hb.status, "ACTIVE");

  // Now a new 3rd device succeeds because d2 was revoked
  const d4 = await registerDeviceSessionCore(db, uid, {
    platform: "ANDROID",
    deviceLabel: "Replacement Tablet",
  });
  assert.equal(d4.activeDeviceCount, 3);
  assert.equal(d4.sessionStatus, "ACTIVE");
});

test("Device Registry: concurrent registrations serialize safely and never exceed 3 active devices", async () => {
  const uid = "user_dev_concurrent_02";

  // Seed 2 active devices first
  await registerDeviceSessionCore(db, uid, {
    deviceId: "dev_android_slot_one_1111",
    platform: "ANDROID",
    deviceLabel: "Phone 1",
  });
  await registerDeviceSessionCore(db, uid, {
    deviceId: "dev_ios_slot_two_2222",
    platform: "IOS",
    deviceLabel: "Phone 2",
  });

  // Race 4 concurrent registrations for the single remaining slot (slot #3)
  const racers = [
    registerDeviceSessionCore(db, uid, {
      deviceId: "dev_web_race_alpha_3333",
      platform: "WEB",
      deviceLabel: "Race Alpha",
    }),
    registerDeviceSessionCore(db, uid, {
      deviceId: "dev_web_race_beta_4444",
      platform: "WEB",
      deviceLabel: "Race Beta",
    }),
    registerDeviceSessionCore(db, uid, {
      deviceId: "dev_web_race_gamma_5555",
      platform: "WEB",
      deviceLabel: "Race Gamma",
    }),
    registerDeviceSessionCore(db, uid, {
      deviceId: "dev_web_race_delta_6666",
      platform: "WEB",
      deviceLabel: "Race Delta",
    }),
  ];

  const results = await Promise.allSettled(racers);
  const succeeded = results.filter((r) => r.status === "fulfilled");
  const rejected = results.filter((r) => r.status === "rejected");

  assert.equal(succeeded.length, 1, "Exactly 1 racing device should win slot #3");
  assert.equal(rejected.length, 3, "Remaining 3 racing devices must be rejected");

  const activeSnap = await db
    .collection("users")
    .doc(uid)
    .collection("devices")
    .where("sessionStatus", "==", "ACTIVE")
    .get();
  assert.equal(activeSnap.size, 3, "Firestore must contain strictly 3 ACTIVE devices");
});

// =========================================================================
// 2. FCM PUSH PIPELINE, PREFERENCES, QUIET HOURS & INVALID TOKEN CLEANUP
// =========================================================================

test("FCM Notifications: enforces preferences, quiet hours, lock-screen amount redaction, and cleans up invalid FCM tokens", async () => {
  const uid = "user_fcm_policy_03";

  // Register an active device and two FCM tokens (1 valid, 1 expired)
  const dev = await registerDeviceSessionCore(db, uid, {
    platform: "ANDROID",
    deviceLabel: "Pixel 9",
  });

  const validToken = "fcm_valid_token_aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa";
  const expiredToken = "fcm_expired_token_bbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbb";

  await registerFcmTokenCore(db, uid, {
    token: validToken,
    deviceId: dev.deviceId,
    platform: "ANDROID",
  });
  await registerFcmTokenCore(db, uid, {
    token: expiredToken,
    deviceId: dev.deviceId,
    platform: "ANDROID",
  });

  // Configure user preferences: quiet hours 22:00-07:00 Asia/Kolkata, hideSensitiveAmounts=true, savings disabled
  await db
    .collection("users")
    .doc(uid)
    .collection("notificationSettings")
    .doc("default")
    .set({
      userId: uid,
      categoryEnabled: {
        ...DEFAULT_NOTIFICATION_PREFERENCES.categoryEnabled,
        notif_savings_goal: false,
        notif_bill_due: true,
      },
      quietHoursEnabled: true,
      quietHoursStart: "22:00",
      quietHoursEnd: "07:00",
      timeZone: "Asia/Kolkata",
      hideSensitiveAmountsOnLockScreen: true,
      promotionalOptIn: false,
      updatedAt: Timestamp.now(),
    });

  // Verify quiet hours enforcement: 18:00 UTC = 23:30 IST (inside 22:00-07:00)
  const quietUtc = new Date("2026-11-27T18:00:00Z");
  const daytimeUtc = new Date("2026-11-27T06:00:00Z"); // 11:30 IST (outside quiet hours)

  assert.equal(
    isWithinQuietHours(
      {
        ...DEFAULT_NOTIFICATION_PREFERENCES,
        quietHoursEnabled: true,
        quietHoursStart: "22:00",
        quietHoursEnd: "07:00",
        timeZone: "Asia/Kolkata",
      },
      quietUtc
    ),
    true
  );
  assert.equal(
    isWithinQuietHours(
      {
        ...DEFAULT_NOTIFICATION_PREFERENCES,
        quietHoursEnabled: true,
        quietHoursStart: "22:00",
        quietHoursEnd: "07:00",
        timeZone: "Asia/Kolkata",
      },
      daytimeUtc
    ),
    false
  );

  // Verify promotional rejected when promotionalOptIn is false
  const promoDecision = evaluateNotificationPolicy(
    DEFAULT_NOTIFICATION_PREFERENCES,
    "notif_bill_due",
    daytimeUtc,
    true
  );
  assert.equal(promoDecision.allowed, false);
  assert.equal(promoDecision.reason, "PROMOTIONAL_NOT_OPTED_IN");

  // Verify lock-screen redaction removes currency amounts by default
  const safePayload = buildSafePushPayload(
    "Bill Due",
    "Your electricity bill of ₹4,250.00 is due tomorrow.",
    undefined,
    true
  );
  assert.equal(safePayload.redacted, true);
  assert.ok(!safePayload.body.includes("4,250"), "Lock screen push must not leak financial amount");

  // Mock FCM adapter returning 1 success and 1 unregistered token error
  const sentMessages: MulticastMessage[] = [];
  const mockMessaging: MessagingAdapter = {
    async sendEachForMulticast(msg: MulticastMessage): Promise<BatchResponse> {
      sentMessages.push(msg);
      const responses = msg.tokens.map((t) =>
        t === expiredToken
          ? {
              success: false,
              error: {
                name: "FirebaseMessagingError",
                code: "messaging/registration-token-not-registered",
                message: "Requested entity was not found.",
                hasCode: (c: string) => c === "messaging/registration-token-not-registered",
                toJSON: () => ({}),
              },
            }
          : { success: true, messageId: "projects/test/messages/msg_1" }
      );
      return {
        successCount: responses.filter((r) => r.success).length,
        failureCount: responses.filter((r) => !r.success).length,
        responses,
      };
    },
  };

  // A. Quiet hours suppresses bill reminder at 23:30 IST
  const quietRes = await dispatchUserNotificationCore(db, mockMessaging, {
    uid,
    categoryId: "notif_bill_due",
    idempotencyKey: "bill_quiet_test_1",
    title: "Electricity Bill",
    detailedBody: "Bill of ₹2,100 due tomorrow.",
    nowUtc: quietUtc,
  });
  assert.equal(quietRes.status, "SUPPRESSED_QUIET_HOURS");
  assert.equal(sentMessages.length, 0);

  // B. Disabled category (notif_savings_goal) is suppressed even during daytime
  const disabledCatRes = await dispatchUserNotificationCore(db, mockMessaging, {
    uid,
    categoryId: "notif_savings_goal",
    idempotencyKey: "savings_disabled_1",
    title: "Savings Milestone",
    detailedBody: "Reached 50% of goal.",
    nowUtc: daytimeUtc,
  });
  assert.equal(disabledCatRes.status, "SUPPRESSED_PREFERENCE");

  // C. Mandatory security alert bypasses quiet hours and cleans up invalid FCM token!
  const secRes = await dispatchUserNotificationCore(db, mockMessaging, {
    uid,
    categoryId: "notif_security",
    idempotencyKey: "sec_alert_01",
    title: "New Sign-In",
    detailedBody: "A new Android session was verified.",
    nowUtc: quietUtc,
  });
  assert.equal(secRes.status, "SENT");
  assert.equal(secRes.deliveredCount, 1);
  assert.equal(secRes.invalidTokensCleaned, 1);

  // Confirm expired token was deleted from Firestore, valid token retained
  const remainingTokens = await db
    .collection("users")
    .doc(uid)
    .collection("fcmTokens")
    .get();
  assert.equal(remainingTokens.size, 1);
  assert.equal(remainingTokens.docs[0].data().token, validToken);

  // Explicit token revocation works cleanly
  const revokeTokRes = await revokeFcmTokenCore(db, uid, { token: validToken });
  assert.equal(revokeTokRes.revokedCount, 1);
});

// =========================================================================
// 3. SCHEDULED REMINDERS & DUPLICATE PREVENTION
// =========================================================================

test("Scheduled Reminders: sends reminders strictly for real due records and prevents duplicates via idempotency", async () => {
  const uid = "user_sched_04";
  const wsId = "ws_sched_personal_04";
  const nowUtc = new Date("2026-11-27T06:00:00Z"); // 11:30 IST (daytime)

  // Seed real workspace + active membership so fail-closed recipient check authorizes owner
  await db.collection("workspaces").doc(wsId).set({
    name: "Personal Space",
    type: "PERSONAL",
    ownerId: uid,
    memberUids: [uid],
  });
  await db.collection("memberships").doc(`${wsId}_${uid}`).set({
    workspaceId: wsId,
    userId: uid,
    role: "OWNER",
    status: "ACTIVE",
  });

  // Seed an orphaned-workspace bill (workspace & membership deleted) -> MUST fail closed and NOT send
  await db
    .collection("workspaces")
    .doc("ws_deleted_orphan_99")
    .collection("debts")
    .doc("bill_orphan_1")
    .set({
      workspaceId: "ws_deleted_orphan_99",
      createdByUid: uid,
      memberUids: [uid],
      title: "Orphaned Bill",
      recordType: "BILL_REMINDER",
      status: "ACTIVE",
      dueDateLabel: "2026-11-27",
    });

  // Seed real unpaid bill due today (2026-11-27) + real unpaid invoice due tomorrow (2026-11-28)
  await db
    .collection("workspaces")
    .doc(wsId)
    .collection("debts")
    .doc("bill_elec_1")
    .set({
      workspaceId: wsId,
      createdByUid: uid,
      memberUids: [uid],
      title: "Electricity Bill",
      recordType: "BILL_REMINDER",
      status: "ACTIVE",
      dueDateLabel: "2026-11-27",
    });

  await db
    .collection("workspaces")
    .doc(wsId)
    .collection("invoices")
    .doc("inv_biz_1")
    .set({
      workspaceId: wsId,
      createdByUid: uid,
      memberUids: [uid],
      invoiceNumber: "INV-2026-042",
      status: "SENT",
      dueDateLabel: "2026-11-28",
    });

  // Seed an unsettled Khata entry WITHOUT a user-configured reminder date -> MUST NOT fabricate a reminder
  await db
    .collection("workspaces")
    .doc(wsId)
    .collection("khataEntries")
    .doc("khata_no_date_1")
    .set({
      workspaceId: wsId,
      createdByUid: uid,
      memberUids: [uid],
      settled: false,
      direction: "GIVEN",
      amountMinor: 50000,
    });

  const noopMessaging: MessagingAdapter = {
    async sendEachForMulticast(): Promise<BatchResponse> {
      return { successCount: 0, failureCount: 0, responses: [] };
    },
  };

  // First run: processes 1 due bill + 1 due invoice (skips dateless Khata AND fails closed on orphaned workspace!)
  const firstRun = await processScheduledRemindersCore(db, noopMessaging, nowUtc);
  assert.equal(firstRun.billsProcessed, 1);
  assert.equal(firstRun.invoicesProcessed, 1);
  assert.equal(firstRun.khataProcessed, 0);
  assert.equal(firstRun.sentOrStoredCount, 2);
  assert.equal(firstRun.skippedDuplicateCount, 0);

  // Second run on same day (retry / duplicate trigger): MUST skip both as duplicates!
  const secondRun = await processScheduledRemindersCore(db, noopMessaging, nowUtc);
  assert.equal(secondRun.sentOrStoredCount, 0);
  assert.equal(secondRun.skippedDuplicateCount, 2);

  // Cleanup job removes expired operational docs cleanly
  await db.collection("systemIdempotency").doc("expired_key_1").set({
    keyHash: "expired_key_1",
    expiresAt: Timestamp.fromMillis(nowUtc.getTime() - 10_000),
  });
  const cleanup = await cleanupExpiredOperationalRecordsCore(db, nowUtc);
  assert.equal(cleanup.deletedIdempotency, 1);
});

// =========================================================================
// 4. ACCOUNT DELETION AUTHORIZATION & WORKSPACE OWNERSHIP PROTECTION
// =========================================================================

test("Account Deletion: enforces recent auth, confirmation phrase, owner match, shared workspace protection, ownership transfer, and PII-free audit", async () => {
  const aliceUid = "alice_del_05";
  const carolUid = "carol_coowner_05";
  const nowMs = Date.now();
  const recentAuthSec = Math.floor(nowMs / 1000) - 60;
  const staleAuthSec = Math.floor(nowMs / 1000) - 3600;

  const deletedAuthUids: string[] = [];
  const revokedAuthUids: string[] = [];
  const deletedPrefixes: string[] = [];

  const mockAuth = {
    async revokeRefreshTokens(u: string) {
      revokedAuthUids.push(u);
    },
    async deleteUser(u: string) {
      deletedAuthUids.push(u);
    },
  };
  const mockStorage = {
    async deletePrefix(prefix: string) {
      deletedPrefixes.push(prefix);
      return 2;
    },
  };

  // Seed Alice's profile, 1 solo workspace, 1 shared multi-member workspace owned by Alice, 1 shared workspace owned by Carol
  await db.collection("users").doc(aliceUid).set({
    uid: aliceUid,
    displayName: "Alice Test",
    email: "alice@test.example",
  });
  await registerDeviceSessionCore(db, aliceUid, {
    platform: "ANDROID",
    deviceLabel: "Alice Phone",
  });

  // Solo workspace
  await db.collection("workspaces").doc("ws_alice_solo").set({
    name: "Alice Personal",
    type: "PERSONAL",
    ownerId: aliceUid,
    memberUids: [aliceUid],
    revision: 1,
  });
  await db.collection("memberships").doc(`ws_alice_solo_${aliceUid}`).set({
    workspaceId: "ws_alice_solo",
    userId: aliceUid,
    role: "OWNER",
    status: "ACTIVE",
  });
  await db
    .collection("workspaces")
    .doc("ws_alice_solo")
    .collection("accounts")
    .doc("acc_solo_1")
    .set({ name: "Cash", balanceMinor: 0 });

  // Multi-member workspace owned by Alice (Carol is ACTIVE ADMIN)
  await db.collection("workspaces").doc("ws_family_shared").set({
    name: "Shared Family",
    type: "FAMILY",
    ownerId: aliceUid,
    memberUids: [aliceUid, carolUid],
    revision: 1,
  });
  await db.collection("memberships").doc(`ws_family_shared_${aliceUid}`).set({
    workspaceId: "ws_family_shared",
    userId: aliceUid,
    role: "OWNER",
    status: "ACTIVE",
  });
  await db.collection("memberships").doc(`ws_family_shared_${carolUid}`).set({
    workspaceId: "ws_family_shared",
    userId: carolUid,
    role: "ADMIN",
    status: "ACTIVE",
  });
  await db
    .collection("workspaces")
    .doc("ws_family_shared")
    .collection("accounts")
    .doc("acc_family_1")
    .set({ name: "Household Bank", balanceMinor: 50000 });

  // Shared workspace owned by Carol (Alice is MEMBER)
  await db.collection("workspaces").doc("ws_carol_biz").set({
    name: "Carol Business",
    type: "BUSINESS",
    ownerId: carolUid,
    memberUids: [carolUid, aliceUid],
    revision: 1,
  });
  await db.collection("memberships").doc(`ws_carol_biz_${aliceUid}`).set({
    workspaceId: "ws_carol_biz",
    userId: aliceUid,
    role: "MEMBER",
    status: "ACTIVE",
  });

  // 1. Cross-user deletion attempt MUST fail
  await assert.rejects(
    () =>
      executeAccountDeletionCore(
        db,
        mockAuth,
        mockStorage,
        { uid: carolUid, authTimeSeconds: recentAuthSec },
        { targetUid: aliceUid, confirmationPhrase: ACCOUNT_DELETION_CONFIRMATION_PHRASE },
        nowMs
      ),
    (err: unknown) => (err as { code?: string }).code === "permission-denied"
  );

  // 2. Stale auth_time MUST fail with RECENT_AUTH_REQUIRED
  await assert.rejects(
    () =>
      executeAccountDeletionCore(
        db,
        mockAuth,
        mockStorage,
        { uid: aliceUid, authTimeSeconds: staleAuthSec },
        { confirmationPhrase: ACCOUNT_DELETION_CONFIRMATION_PHRASE },
        nowMs
      ),
    (err: unknown) => (err as { code?: string }).code === "failed-precondition"
  );

  // 3. Missing/wrong confirmation phrase MUST fail
  await assert.rejects(
    () =>
      executeAccountDeletionCore(
        db,
        mockAuth,
        mockStorage,
        { uid: aliceUid, authTimeSeconds: recentAuthSec },
        { confirmationPhrase: "yes delete" },
        nowMs
      ),
    (err: unknown) => (err as { code?: string }).code === "invalid-argument"
  );

  // 4. Multi-member owned workspace WITHOUT ownership transfer MUST block deletion!
  await assert.rejects(
    () =>
      executeAccountDeletionCore(
        db,
        mockAuth,
        mockStorage,
        { uid: aliceUid, authTimeSeconds: recentAuthSec },
        { confirmationPhrase: ACCOUNT_DELETION_CONFIRMATION_PHRASE },
        nowMs
      ),
    (err: unknown) =>
      (err as { message?: string }).message?.includes(
        "SHARED_WORKSPACE_OWNERSHIP_TRANSFER_REQUIRED"
      ) === true
  );

  // 5. Verified deletion WITH explicit ownership transfer to active ADMIN Carol succeeds safely!
  const result = await executeAccountDeletionCore(
    db,
    mockAuth,
    mockStorage,
    { uid: aliceUid, authTimeSeconds: recentAuthSec },
    {
      confirmationPhrase: ACCOUNT_DELETION_CONFIRMATION_PHRASE,
      ownershipTransfers: { ws_family_shared: carolUid },
    },
    nowMs
  );

  assert.equal(result.deleted, true);
  assert.equal(result.deletedSoloWorkspacesCount, 1);
  assert.equal(result.transferredWorkspacesCount, 1);
  assert.equal(result.leftSharedWorkspacesCount, 1);
  assert.equal(result.revokedDevicesCount, 1);
  assert.deepEqual(deletedAuthUids, [aliceUid]);
  assert.deepEqual(revokedAuthUids, [aliceUid]);
  assert.ok(deletedPrefixes.includes("workspaces/ws_alice_solo/"));
  assert.ok(deletedPrefixes.includes(`users/${aliceUid}/`));
  assert.ok(
    !deletedPrefixes.includes("workspaces/ws_family_shared/"),
    "Must NEVER delete Storage files of transferred shared workspace"
  );

  // Verify solo workspace & Alice user doc are deleted
  assert.equal((await db.collection("workspaces").doc("ws_alice_solo").get()).exists, false);
  assert.equal((await db.collection("users").doc(aliceUid).get()).exists, false);

  // Verify shared family workspace survived intact under new OWNER Carol!
  const transferredWs = await db.collection("workspaces").doc("ws_family_shared").get();
  assert.equal(transferredWs.exists, true);
  assert.equal(transferredWs.data()?.ownerId, carolUid);
  assert.deepEqual(transferredWs.data()?.memberUids, [carolUid]);
  const preservedAcc = await db
    .collection("workspaces")
    .doc("ws_family_shared")
    .collection("accounts")
    .doc("acc_family_1")
    .get();
  assert.equal(preservedAcc.exists, true, "Shared family financial records MUST survive owner transfer");
  const carolRoleSnap = await db
    .collection("memberships")
    .doc(`ws_family_shared_${carolUid}`)
    .get();
  assert.equal(carolRoleSnap.data()?.role, "OWNER");

  // Verify Alice was cleanly removed from Carol's business workspace without deleting it
  const carolBiz = await db.collection("workspaces").doc("ws_carol_biz").get();
  assert.equal(carolBiz.exists, true);
  assert.deepEqual(carolBiz.data()?.memberUids, [carolUid]);

  // Verify deletion audit log contains ZERO PII (no email, displayName, or raw UID)
  const auditSnap = await db.collection("deletionAuditLogs").doc(result.auditId).get();
  assert.equal(auditSnap.exists, true);
  const auditJson = JSON.stringify(auditSnap.data());
  assert.ok(!auditJson.includes("alice@test.example"));
  assert.ok(!auditJson.includes("Alice Test"));
  assert.ok(!auditJson.includes(aliceUid));
});

// =========================================================================
// 5. FIREBASE STORAGE RULES VALIDATION (UNAUTHORIZED ACCESS & INVALID FILES)
// =========================================================================

test("Storage Rules: enforces deny-by-default, denies direct client workspace access in favor of signed URLs, and protects user profile paths", () => {
  const storageRulesPath = path.resolve(__dirname, "../../../storage.rules");
  const rulesText = fs.readFileSync(storageRulesPath, "utf8");

  // 1. Deny-by-default & direct workspace access strictly denied (named-DB cross-service blocker resolved)
  assert.ok(rulesText.includes("match /{allPaths=**}"), "Must include global deny-by-default");
  assert.ok(rulesText.includes("allow read, write: if false;"), "Default rule must deny all");
  assert.ok(
    rulesText.includes("match /workspaces/{workspaceId}/{allPaths=**}"),
    "Storage rules must explicitly deny all direct client workspace access"
  );
  assert.ok(
    !rulesText.includes("firestore.exists(") && !rulesText.includes("firestore.get("),
    "Storage rules must NOT rely on unsupported cross-service named-DB Firestore lookups"
  );

  // 2. Owner-only user profile/avatar paths present with 2 MB image cap
  assert.ok(rulesText.includes("match /users/{userId}/profile/{fileName}"));
  assert.ok(rulesText.includes("match /users/{userId}/avatar/{fileName}"));
  assert.ok(rulesText.includes("isUnderSize(2 * 1024 * 1024)"), "Profile image cap must be 2 MB");

  // 3. Replicate and unit-test exact regex predicates from storage.rules against malicious & valid inputs
  const safeNameRegex = /^[a-zA-Z0-9][a-zA-Z0-9._-]{1,118}[a-zA-Z0-9]$/;
  const dangerousExtRegex = /\.(exe|apk|sh|bat|cmd|ps1|js|mjs|cjs|html|htm|svg|php|jar|dex|so|dll|msi|vbs|scr|com)$/i;
  const imageMimeRegex = /^image\/(jpeg|png|webp)$/;

  const isSafeFile = (name: string) =>
    name.length >= 3 &&
    name.length <= 120 &&
    safeNameRegex.test(name) &&
    !name.includes("..") &&
    !dangerousExtRegex.test(name);

  assert.equal(isSafeFile("avatar_2026_11.jpg"), true);
  assert.equal(isSafeFile("profile.webp"), true);

  for (const badName of [
    "payload.exe",
    "trojan.apk",
    "exploit.sh",
    "xss.svg",
    "phishing.html",
    "script.js",
    "../other_user/avatar.png",
    ".hidden.png",
    "backdoor.php",
    "native.so",
  ]) {
    assert.equal(isSafeFile(badName), false, `Dangerous filename MUST be rejected: ${badName}`);
  }

  assert.equal(imageMimeRegex.test("image/jpeg"), true);
  assert.equal(imageMimeRegex.test("image/svg+xml"), false);
  assert.equal(imageMimeRegex.test("application/x-msdownload"), false);
});

// =========================================================================
// 6. PHASE 12: SECURITY & RELIABILITY REGRESSION TESTS
// =========================================================================

test("Phase 12: Scheduled reminders suppress revoked/removed workspace members and safely handle invalid user timezones", async () => {
  const revokedUid = "user_revoked_p12";
  const activeUid = "user_active_p12";
  const wsId = "ws_shared_p12";
  const nowUtc = new Date("2026-11-27T06:00:00Z"); // 11:30 IST

  // Workspace memberships: activeUid is ACTIVE, revokedUid is REVOKED
  await db.collection("workspaces").doc(wsId).set({
    name: "Family Shared P12",
    type: "FAMILY",
    ownerId: activeUid,
    memberUids: [activeUid],
    revision: 2,
  });
  await db.collection("memberships").doc(`${wsId}_${revokedUid}`).set({
    workspaceId: wsId,
    userId: revokedUid,
    role: "MEMBER",
    status: "REVOKED",
  });
  await db.collection("memberships").doc(`${wsId}_${activeUid}`).set({
    workspaceId: wsId,
    userId: activeUid,
    role: "OWNER",
    status: "ACTIVE",
  });

  // Seed invalid timezone for activeUid -> must NOT throw RangeError; must fall back to Asia/Kolkata
  await db
    .collection("users")
    .doc(activeUid)
    .collection("notificationSettings")
    .doc("default")
    .set({
      userId: activeUid,
      categoryEnabled: DEFAULT_NOTIFICATION_PREFERENCES.categoryEnabled,
      quietHoursEnabled: true,
      quietHoursStart: "22:00",
      quietHoursEnd: "07:00",
      timeZone: "Mars/Olympus_Mons",
      hideSensitiveAmountsOnLockScreen: true,
      promotionalOptIn: false,
      updatedAt: Timestamp.now(),
    });

  // Bill created by revokedUid (still listed on stale doc.memberUids) -> MUST BE SUPPRESSED
  await db.collection("workspaces").doc(wsId).collection("debts").doc("bill_revoked_1").set({
    workspaceId: wsId,
    createdByUid: revokedUid,
    memberUids: [activeUid, revokedUid],
    title: "Private Family Rent",
    recordType: "BILL_REMINDER",
    status: "ACTIVE",
    dueDateLabel: "2026-11-27",
  });

  // Bill created by activeUid -> MUST SUCCEED despite invalid timezone string
  await db.collection("workspaces").doc(wsId).collection("debts").doc("bill_active_1").set({
    workspaceId: wsId,
    createdByUid: activeUid,
    memberUids: [activeUid],
    title: "Water Utility",
    recordType: "BILL_REMINDER",
    status: "ACTIVE",
    dueDateLabel: "2026-11-27",
  });

  const noopMessaging: MessagingAdapter = {
    async sendEachForMulticast(): Promise<BatchResponse> {
      return { successCount: 0, failureCount: 0, responses: [] };
    },
  };

  const summary = await processScheduledRemindersCore(db, noopMessaging, nowUtc);
  assert.equal(summary.skippedUnauthorizedCount, 1);
  assert.equal(summary.billsProcessed, 1);
  assert.equal(summary.sentOrStoredCount, 1);
  assert.equal(summary.failedRecordCount, 0);

  // Confirm zero notifications were leaked to revokedUid
  const revokedNotifs = await db
    .collection("users")
    .doc(revokedUid)
    .collection("notifications")
    .get();
  assert.equal(revokedNotifs.size, 0);

  // Confirm activeUid received the reminder cleanly
  const activeNotifs = await db
    .collection("users")
    .doc(activeUid)
    .collection("notifications")
    .get();
  assert.equal(activeNotifs.size, 1);
});

test("Phase 12: FCM token refresh preserves original createdAt and Cloud Functions emit structured HttpsError details", async () => {
  const uid = "user_fcm_preserve_p12";
  const dev = await registerDeviceSessionCore(db, uid, {
    platform: "ANDROID",
    deviceLabel: "Pixel 9",
  });

  const token = "fcm_token_preserve_created_at_abcdefghijklmnopqrstuvwxyz_123456";
  const first = await registerFcmTokenCore(db, uid, {
    token,
    deviceId: dev.deviceId,
    platform: "ANDROID",
  });
  const firstSnap = await db
    .collection("users")
    .doc(uid)
    .collection("fcmTokens")
    .doc(first.tokenId)
    .get();
  const originalCreatedAt = firstSnap.data()?.createdAt?.toMillis();
  assert.ok(typeof originalCreatedAt === "number");

  await new Promise((r) => setTimeout(r, 25));
  await registerFcmTokenCore(db, uid, {
    token,
    deviceId: dev.deviceId,
    platform: "ANDROID",
  });
  const secondSnap = await db
    .collection("users")
    .doc(uid)
    .collection("fcmTokens")
    .doc(first.tokenId)
    .get();
  assert.equal(
    secondSnap.data()?.createdAt?.toMillis(),
    originalCreatedAt,
    "Refreshing an existing FCM token must preserve original createdAt"
  );

  // Verify structured details on unregistered device heartbeat
  await assert.rejects(
    () => heartbeatDeviceSessionCore(db, uid, "dev_unregistered_9999"),
    (err: unknown) => {
      const e = err as { code?: string; details?: { reason?: string } };
      assert.equal(e.code, "not-found");
      assert.equal(e.details?.reason, "DEVICE_NOT_REGISTERED");
      return true;
    }
  );

  // Verify structured details on stale-auth account deletion
  await assert.rejects(
    () =>
      executeAccountDeletionCore(
        db,
        { revokeRefreshTokens: async () => {}, deleteUser: async () => {} },
        { deletePrefix: async () => 0 },
        { uid, authTimeSeconds: Math.floor(Date.now() / 1000) - 3600 },
        { confirmationPhrase: ACCOUNT_DELETION_CONFIRMATION_PHRASE }
      ),
    (err: unknown) => {
      const e = err as { code?: string; details?: { reason?: string } };
      assert.equal(e.code, "failed-precondition");
      assert.equal(e.details?.reason, "RECENT_AUTH_REQUIRED");
      return true;
    }
  );
});

// =========================================================================
// 7. PHASE 13: SIGNED-URL STORAGE ARCHITECTURE (NAMED-DB RBAC)
// =========================================================================

test("Phase 13 Signed Storage: enforces auth, named-DB RBAC, VIEWER upload block, MIME/size/path safety, server confirmation, and zero signed URL persistence", async () => {
  const ownerUid = "alice_stor_owner";
  const memberUid = "dave_stor_member";
  const viewerUid = "eve_stor_viewer";
  const outsiderUid = "bob_stor_outsider";
  const wsId = "ws_signed_storage_01";
  const nowMs = Date.now();

  await db.collection("workspaces").doc(wsId).set({
    name: "Signed Storage Biz",
    type: "BUSINESS",
    ownerId: ownerUid,
    memberUids: [ownerUid, memberUid, viewerUid],
    revision: 1,
  });
  for (const [uid, role] of [
    [ownerUid, "OWNER"],
    [memberUid, "MEMBER"],
    [viewerUid, "VIEWER"],
  ] as const) {
    await db.collection("memberships").doc(`${wsId}_${uid}`).set({
      workspaceId: wsId,
      userId: uid,
      role,
      status: "ACTIVE",
    });
  }

  const fakeStorageObjects = new Map<string, StoredObjectMetadata>();
  const mockSigner: SignedStorageAdapter = {
    async createSignedUploadUrl({ objectPath, contentType, maxBytes, expiresAtMs }) {
      return {
        url: `https://storage.googleapis.com/harendra-finance-app-c3afc.firebasestorage.app/${objectPath}?X-Goog-Signature=ephemeral_up_${expiresAtMs}`,
        requiredHeaders: {
          "Content-Type": contentType,
          "x-goog-content-length-range": `1,${maxBytes}`,
        },
      };
    },
    async createSignedDownloadUrl({ objectPath, expiresAtMs }) {
      return `https://storage.googleapis.com/harendra-finance-app-c3afc.firebasestorage.app/${objectPath}?X-Goog-Signature=ephemeral_dl_${expiresAtMs}`;
    },
    async getObjectMetadata(objectPath) {
      return fakeStorageObjects.get(objectPath) || { exists: false, sizeBytes: 0, contentType: "" };
    },
  };

  // 1. Unauthenticated caller rejected
  await assert.rejects(
    () =>
      requestStorageUploadUrlCore(db, mockSigner, "", {
        bucketCategory: "WORKSPACE_RECEIPT",
        workspaceId: wsId,
        fileName: "receipt.jpg",
        mimeType: "image/jpeg",
        sizeBytes: 1024,
      }),
    (e: unknown) => (e as { code?: string }).code === "unauthenticated"
  );

  // 2. Outsider & VIEWER upload rejected
  await assert.rejects(
    () =>
      requestStorageUploadUrlCore(db, mockSigner, outsiderUid, {
        bucketCategory: "WORKSPACE_RECEIPT",
        workspaceId: wsId,
        fileName: "receipt.jpg",
        mimeType: "image/jpeg",
        sizeBytes: 1024,
      }),
    (e: unknown) => (e as { code?: string }).code === "permission-denied"
  );
  await assert.rejects(
    () =>
      requestStorageUploadUrlCore(db, mockSigner, viewerUid, {
        bucketCategory: "WORKSPACE_RECEIPT",
        workspaceId: wsId,
        fileName: "receipt.jpg",
        mimeType: "image/jpeg",
        sizeBytes: 1024,
      }),
    (e: unknown) => (e as { code?: string }).code === "permission-denied"
  );

  // 3. MEMBER cannot upload BUSINESS_DOCUMENT (OWNER/ADMIN only)
  await assert.rejects(
    () =>
      requestStorageUploadUrlCore(db, mockSigner, memberUid, {
        bucketCategory: "BUSINESS_DOCUMENT",
        workspaceId: wsId,
        fileName: "gst_report.csv",
        mimeType: "text/csv",
        sizeBytes: 2048,
      }),
    (e: unknown) => (e as { code?: string }).code === "permission-denied"
  );

  // 4. Invalid MIME, oversized file, and executable/traversal filenames rejected
  await assert.rejects(
    () =>
      requestStorageUploadUrlCore(db, mockSigner, memberUid, {
        bucketCategory: "WORKSPACE_RECEIPT",
        workspaceId: wsId,
        fileName: "script.svg",
        mimeType: "image/svg+xml",
        sizeBytes: 512,
      }),
    (e: unknown) => (e as { code?: string }).code === "invalid-argument"
  );
  await assert.rejects(
    () =>
      requestStorageUploadUrlCore(db, mockSigner, memberUid, {
        bucketCategory: "WORKSPACE_RECEIPT",
        workspaceId: wsId,
        fileName: "huge.jpg",
        mimeType: "image/jpeg",
        sizeBytes: 6 * 1024 * 1024,
      }),
    (e: unknown) => (e as { code?: string }).code === "invalid-argument"
  );
  await assert.rejects(
    () =>
      requestStorageUploadUrlCore(db, mockSigner, memberUid, {
        bucketCategory: "WORKSPACE_RECEIPT",
        workspaceId: wsId,
        fileName: "../escape.jpg",
        mimeType: "image/jpeg",
        sizeBytes: 1024,
      }),
    (e: unknown) => (e as { code?: string }).code === "invalid-argument"
  );

  // 5. MEMBER requests valid WORKSPACE_RECEIPT upload URL -> unpredictable path, zero URL persisted in Firestore
  const uploadTicket = await requestStorageUploadUrlCore(
    db,
    mockSigner,
    memberUid,
    {
      bucketCategory: "WORKSPACE_RECEIPT",
      workspaceId: wsId,
      fileName: "electricity_nov.jpg",
      mimeType: "image/jpeg",
      sizeBytes: 4096,
    },
    nowMs
  );
  assert.ok(uploadTicket.objectPath.startsWith(`workspaces/${wsId}/receipts/att_`));
  assert.ok(uploadTicket.objectPath.endsWith(".jpg"));
  assert.ok(!uploadTicket.objectPath.includes("electricity_nov"));
  assert.equal(uploadTicket.requiredHeaders["Content-Type"], "image/jpeg");

  const pendingMetaSnap = await db
    .collection("workspaces")
    .doc(wsId)
    .collection("attachments")
    .doc(uploadTicket.attachmentId)
    .get();
  assert.equal(pendingMetaSnap.exists, true);
  assert.equal(pendingMetaSnap.data()?.status, "PENDING_UPLOAD");
  const persistedJson = JSON.stringify(pendingMetaSnap.data());
  assert.ok(!persistedJson.includes("X-Goog-Signature"), "Signed URLs must NEVER be stored in Firestore");

  // 6. Confirming before bytes exist in Storage fails; downloading before confirm fails
  await assert.rejects(
    () =>
      confirmStorageUploadCore(
        db,
        mockSigner,
        memberUid,
        { attachmentId: uploadTicket.attachmentId, workspaceId: wsId },
        nowMs + 5_000
      ),
    (e: unknown) => (e as { code?: string }).code === "failed-precondition"
  );
  await assert.rejects(
    () =>
      requestStorageDownloadUrlCore(db, mockSigner, viewerUid, {
        attachmentId: uploadTicket.attachmentId,
        workspaceId: wsId,
      }),
    (e: unknown) => (e as { code?: string }).code === "failed-precondition"
  );

  // 7. Expired upload window rejected
  await assert.rejects(
    () =>
      confirmStorageUploadCore(
        db,
        mockSigner,
        memberUid,
        { attachmentId: uploadTicket.attachmentId, workspaceId: wsId },
        nowMs + 600_000
      ),
    (e: unknown) => (e as { code?: string }).code === "deadline-exceeded"
  );

  // 8. Simulate GCS PUT completion -> confirm succeeds and is idempotent
  fakeStorageObjects.set(uploadTicket.objectPath, {
    exists: true,
    sizeBytes: 4096,
    contentType: "image/jpeg",
  });
  const confirmed = await confirmStorageUploadCore(
    db,
    mockSigner,
    memberUid,
    { attachmentId: uploadTicket.attachmentId, workspaceId: wsId },
    nowMs + 10_000
  );
  assert.equal(confirmed.status, "CONFIRMED");
  assert.equal(confirmed.sizeBytes, 4096);

  // Idempotent repeat confirmation succeeds cleanly
  const confirmedAgain = await confirmStorageUploadCore(
    db,
    mockSigner,
    memberUid,
    { attachmentId: uploadTicket.attachmentId, workspaceId: wsId },
    nowMs + 12_000
  );
  assert.equal(confirmedAgain.status, "CONFIRMED");

  // 9. Active VIEWER can request download URL; outsider & path traversal are rejected
  const dlTicket = await requestStorageDownloadUrlCore(
    db,
    mockSigner,
    viewerUid,
    { attachmentId: uploadTicket.attachmentId, workspaceId: wsId },
    nowMs + 15_000
  );
  assert.ok(dlTicket.downloadUrl.includes("ephemeral_dl_"));
  assert.equal(dlTicket.objectPath, uploadTicket.objectPath);

  await assert.rejects(
    () =>
      requestStorageDownloadUrlCore(db, mockSigner, outsiderUid, {
        attachmentId: uploadTicket.attachmentId,
        workspaceId: wsId,
      }),
    (e: unknown) => (e as { code?: string }).code === "permission-denied"
  );
  await assert.rejects(
    () =>
      requestStorageDownloadUrlCore(db, mockSigner, memberUid, {
        objectPath: `workspaces/${wsId}/receipts/../../users/${ownerUid}/profile/a.jpg`,
      }),
    (e: unknown) => (e as { code?: string }).code === "invalid-argument"
  );
  await assert.rejects(
    () =>
      requestStorageDownloadUrlCore(db, mockSigner, memberUid, {
        objectPath: `users/${ownerUid}/profile/avatar.jpg`,
      }),
    (e: unknown) => (e as { code?: string }).code === "permission-denied"
  );
});

// =========================================================================
// 8. PHASE 13: FAMILY / SHARED WORKSPACE INVITATIONS LIFECYCLE
// =========================================================================

test("Phase 13 Workspace Invitations: enforces RBAC, duplicate prevention, expiration, single-use atomic acceptance, revocation, and PII-minimized audit logs", async () => {
  const ownerUid = "alice_inv_owner";
  const adminUid = "carol_inv_admin";
  const memberUid = "dave_inv_member";
  const inviteeUid = "priya_inv_target";
  const wrongUserUid = "bob_inv_wrong";
  const wsId = "ws_family_invites_01";
  const nowMs = Date.now();
  const delivery = new UnconfiguredInvitationDeliveryAdapter();

  await db.collection("workspaces").doc(wsId).set({
    name: "Sharma Family",
    type: "FAMILY",
    ownerId: ownerUid,
    memberUids: [ownerUid, adminUid, memberUid],
    revision: 1,
  });
  for (const [uid, role] of [
    [ownerUid, "OWNER"],
    [adminUid, "ADMIN"],
    [memberUid, "MEMBER"],
  ] as const) {
    await db.collection("memberships").doc(`${wsId}_${uid}`).set({
      workspaceId: wsId,
      userId: uid,
      role,
      status: "ACTIVE",
    });
  }

  // 1. MEMBER cannot create invitations; ADMIN cannot mint ADMIN; nobody can mint OWNER
  await assert.rejects(
    () =>
      createWorkspaceInvitationCore(
        db,
        delivery,
        { uid: memberUid, email: "dave@example.com" },
        { workspaceId: wsId, targetEmail: "priya@example.com", role: "VIEWER" },
        nowMs
      ),
    (e: unknown) => (e as { code?: string }).code === "permission-denied"
  );
  await assert.rejects(
    () =>
      createWorkspaceInvitationCore(
        db,
        delivery,
        { uid: adminUid, email: "carol@example.com" },
        { workspaceId: wsId, targetEmail: "priya@example.com", role: "ADMIN" },
        nowMs
      ),
    (e: unknown) => (e as { code?: string }).code === "permission-denied"
  );
  await assert.rejects(
    () =>
      createWorkspaceInvitationCore(
        db,
        delivery,
        { uid: ownerUid, email: "alice@example.com" },
        {
          workspaceId: wsId,
          targetEmail: "priya@example.com",
          role: "OWNER" as unknown as "MEMBER",
        },
        nowMs
      ),
    (e: unknown) => (e as { code?: string }).code === "invalid-argument"
  );

  // 2. OWNER creates valid MEMBER invitation -> returns DELIVERY_PROVIDER_NOT_CONFIGURED (no fake email)
  const created = await createWorkspaceInvitationCore(
    db,
    delivery,
    { uid: ownerUid, email: "alice@example.com" },
    { workspaceId: wsId, targetEmail: "Priya@Example.com", role: "MEMBER", expiresInHours: 24 },
    nowMs
  );
  assert.equal(created.status, "PENDING");
  assert.equal(created.deliveryStatus, "DELIVERY_PROVIDER_NOT_CONFIGURED");
  assert.equal(created.targetEmailMasked, "pr***@example.com");

  // Confirm raw email and raw inviteCode are NEVER stored in Firestore or audit logs
  const invDoc = await db.collection("workspaceInvitations").doc(created.invitationId).get();
  const invJson = JSON.stringify(invDoc.data());
  assert.ok(!invJson.includes("priya@example.com"), "Raw target email must not be stored");
  assert.ok(!invJson.includes(created.inviteCode), "Raw invite code must not be stored");

  // 3. Duplicate active invite for same workspace + email is rejected
  await assert.rejects(
    () =>
      createWorkspaceInvitationCore(
        db,
        delivery,
        { uid: ownerUid, email: "alice@example.com" },
        { workspaceId: wsId, targetEmail: "priya@example.com", role: "VIEWER" },
        nowMs + 1000
      ),
    (e: unknown) => (e as { code?: string }).code === "already-exists"
  );

  // 4. Wrong invite code & wrong user email rejected
  await assert.rejects(
    () =>
      acceptWorkspaceInvitationCore(
        db,
        { uid: inviteeUid, email: "priya@example.com", emailVerified: true },
        { invitationId: created.invitationId, inviteCode: "FIN-wrong-code-123456" },
        nowMs + 2000
      ),
    (e: unknown) => (e as { code?: string }).code === "permission-denied"
  );
  await assert.rejects(
    () =>
      acceptWorkspaceInvitationCore(
        db,
        { uid: wrongUserUid, email: "bob@example.com", emailVerified: true },
        { invitationId: created.invitationId, inviteCode: created.inviteCode },
        nowMs + 2000
      ),
    (e: unknown) => (e as { code?: string }).code === "permission-denied"
  );

  // 5. Valid single-use acceptance grants membership & updates workspace memberUids
  const accepted = await acceptWorkspaceInvitationCore(
    db,
    { uid: inviteeUid, email: "priya@example.com", emailVerified: true },
    { invitationId: created.invitationId, inviteCode: created.inviteCode },
    nowMs + 3000
  );
  assert.equal(accepted.status, "ACCEPTED");
  assert.equal(accepted.role, "MEMBER");

  const newMem = await db.collection("memberships").doc(`${wsId}_${inviteeUid}`).get();
  assert.equal(newMem.exists, true);
  assert.equal(newMem.data()?.role, "MEMBER");
  assert.equal(newMem.data()?.status, "ACTIVE");
  const wsAfter = await db.collection("workspaces").doc(wsId).get();
  assert.ok((wsAfter.data()?.memberUids as string[]).includes(inviteeUid));

  // 6. Replay / second acceptance MUST fail; revoking accepted invite MUST fail
  await assert.rejects(
    () =>
      acceptWorkspaceInvitationCore(
        db,
        { uid: inviteeUid, email: "priya@example.com", emailVerified: true },
        { invitationId: created.invitationId, inviteCode: created.inviteCode },
        nowMs + 4000
      ),
    (e: unknown) => (e as { code?: string }).code === "failed-precondition"
  );
  await assert.rejects(
    () => revokeWorkspaceInvitationCore(db, ownerUid, { invitationId: created.invitationId }),
    (e: unknown) => (e as { code?: string }).code === "failed-precondition"
  );

  // 7. Expiration check + revocation lifecycle
  const expInvite = await createWorkspaceInvitationCore(
    db,
    delivery,
    { uid: ownerUid, email: "alice@example.com" },
    { workspaceId: wsId, targetEmail: "late@example.com", role: "VIEWER", expiresInHours: 1 },
    nowMs
  );
  await assert.rejects(
    () =>
      acceptWorkspaceInvitationCore(
        db,
        { uid: "late_user", email: "late@example.com", emailVerified: true },
        { invitationId: expInvite.invitationId, inviteCode: expInvite.inviteCode },
        nowMs + 2 * 3600 * 1000
      ),
    (e: unknown) => (e as { code?: string }).code === "deadline-exceeded"
  );

  // Phase 14 fix verification: EXPIRED status must actually persist in Firestore (not rolled back!)
  const expDocAfter = await db.collection("workspaceInvitations").doc(expInvite.invitationId).get();
  assert.equal(expDocAfter.data()?.status, "EXPIRED");

  const revInvite = await createWorkspaceInvitationCore(
    db,
    delivery,
    { uid: ownerUid, email: "alice@example.com" },
    { workspaceId: wsId, targetEmail: "cancel@example.com", role: "VIEWER" },
    nowMs
  );
  const revRes = await revokeWorkspaceInvitationCore(db, ownerUid, {
    invitationId: revInvite.invitationId,
  });
  assert.equal(revRes.status, "REVOKED");
  assert.equal(revRes.alreadyRevoked, false);
  const revIdem = await revokeWorkspaceInvitationCore(db, ownerUid, {
    invitationId: revInvite.invitationId,
  });
  assert.equal(revIdem.alreadyRevoked, true);

  // Verify audit logs contain zero raw emails
  const audits = await db.collection("workspaces").doc(wsId).collection("auditLogs").get();
  assert.ok(audits.size >= 4);
  const auditsJson = JSON.stringify(audits.docs.map((d) => d.data()));
  assert.ok(!auditsJson.includes("priya@example.com"));
  assert.ok(!auditsJson.includes("cancel@example.com"));
});

// =========================================================================
// 9. PHASE 14: ADVERSARIAL SECURITY AUDIT REGRESSION SUITE
// =========================================================================

test("Phase 14 Adversarial Backend Security: email verification, concurrent invite race, subcollection memberUids sync, signed storage bypasses, account deletion cleanup, and targetUidHash", async () => {
  const ownerUid = "p14_owner_01";
  const adminUid = "p14_admin_02";
  const inviteeUid = "p14_invitee_03";
  const wsId = "ws_p14_security_01";
  const nowMs = Date.now();
  const delivery = new UnconfiguredInvitationDeliveryAdapter();

  await db.collection("workspaces").doc(wsId).set({
    name: "Phase 14 Audit Biz",
    type: "BUSINESS",
    ownerId: ownerUid,
    memberUids: [ownerUid, adminUid],
    revision: 1,
  });
  await db.collection("memberships").doc(`${wsId}_${ownerUid}`).set({
    workspaceId: wsId,
    userId: ownerUid,
    role: "OWNER",
    status: "ACTIVE",
  });
  await db.collection("memberships").doc(`${wsId}_${adminUid}`).set({
    workspaceId: wsId,
    userId: adminUid,
    role: "ADMIN",
    status: "ACTIVE",
  });
  await db.collection("workspaces").doc(wsId).collection("accounts").doc("acc_existing_1").set({
    workspaceId: wsId,
    name: "Existing Bank",
    memberUids: [ownerUid, adminUid],
  });

  // 1. Concurrent duplicate invitation creation serialized via deterministic lock doc
  const [race1, race2] = await Promise.allSettled([
    createWorkspaceInvitationCore(
      db,
      delivery,
      { uid: ownerUid, email: "owner@example.com" },
      { workspaceId: wsId, targetEmail: "race@example.com", role: "MEMBER" },
      nowMs
    ),
    createWorkspaceInvitationCore(
      db,
      delivery,
      { uid: ownerUid, email: "owner@example.com" },
      { workspaceId: wsId, targetEmail: "race@example.com", role: "MEMBER" },
      nowMs
    ),
  ]);
  const fulfilled = [race1, race2].filter((r) => r.status === "fulfilled");
  const rejected = [race1, race2].filter((r) => r.status === "rejected");
  assert.equal(fulfilled.length, 1, "Exactly one concurrent duplicate invite must succeed");
  assert.equal(rejected.length, 1, "Second concurrent duplicate invite must fail");
  const winnerInvite = (fulfilled[0] as PromiseFulfilledResult<Awaited<ReturnType<typeof createWorkspaceInvitationCore>>>).value;

  // 2. Unverified Email/Password account MUST NOT hijack workspace invitation
  await assert.rejects(
    () =>
      acceptWorkspaceInvitationCore(
        db,
        { uid: inviteeUid, email: "race@example.com", emailVerified: false },
        { invitationId: winnerInvite.invitationId, inviteCode: winnerInvite.inviteCode },
        nowMs + 1000
      ),
    (e: unknown) =>
      (e as { code?: string; details?: { reason?: string } }).code === "failed-precondition" &&
      (e as { details?: { reason?: string } }).details?.reason === "EMAIL_NOT_VERIFIED"
  );

  // 3. Verified invitee accepts -> existing subcollection memberUids backfilled immediately
  await acceptWorkspaceInvitationCore(
    db,
    { uid: inviteeUid, email: "race@example.com", emailVerified: true },
    { invitationId: winnerInvite.invitationId, inviteCode: winnerInvite.inviteCode },
    nowMs + 2000
  );
  const accAfterJoin = await db
    .collection("workspaces")
    .doc(wsId)
    .collection("accounts")
    .doc("acc_existing_1")
    .get();
  assert.ok(
    (accAfterJoin.data()?.memberUids as string[]).includes(inviteeUid),
    "Accepted member must be backfilled into existing workspace subcollection memberUids"
  );

  // 4. Signed Storage: unconfirmed objectPath download bypass, MIME mismatch confirm, and demoted admin confirm MUST fail
  const fakeObjects = new Map<string, StoredObjectMetadata>();
  const mockSigner: SignedStorageAdapter = {
    async createSignedUploadUrl({ objectPath, contentType, maxBytes, expiresAtMs }) {
      return {
        url: `https://storage.googleapis.com/harendra-finance-app-c3afc.firebasestorage.app/${objectPath}?X-Goog-Signature=p14_up_${expiresAtMs}`,
        requiredHeaders: {
          "Content-Type": contentType,
          "x-goog-content-length-range": `1,${maxBytes}`,
        },
      };
    },
    async createSignedDownloadUrl({ objectPath, expiresAtMs }) {
      return `https://storage.googleapis.com/harendra-finance-app-c3afc.firebasestorage.app/${objectPath}?X-Goog-Signature=p14_dl_${expiresAtMs}`;
    },
    async getObjectMetadata(objectPath) {
      return fakeObjects.get(objectPath) ?? { exists: false, sizeBytes: 0, contentType: "" };
    },
  };

  // 4a. Unconfirmed upload objectPath download MUST be rejected
  const pendingTicket = await requestStorageUploadUrlCore(db, mockSigner, ownerUid, {
    bucketCategory: "WORKSPACE_RECEIPT",
    workspaceId: wsId,
    fileName: "pending_receipt.jpg",
    mimeType: "image/jpeg",
    sizeBytes: 2048,
  });
  fakeObjects.set(pendingTicket.objectPath, {
    exists: true,
    sizeBytes: 2048,
    contentType: "image/jpeg",
  });
  await assert.rejects(
    () =>
      requestStorageDownloadUrlCore(db, mockSigner, ownerUid, {
        objectPath: pendingTicket.objectPath,
      }),
    (e: unknown) => (e as { code?: string }).code === "failed-precondition"
  );

  // 4b. Unregistered / arbitrary objectPath download MUST be rejected
  fakeObjects.set(`workspaces/${wsId}/receipts/unregistered_file.jpg`, {
    exists: true,
    sizeBytes: 1024,
    contentType: "image/jpeg",
  });
  await assert.rejects(
    () =>
      requestStorageDownloadUrlCore(db, mockSigner, ownerUid, {
        objectPath: `workspaces/${wsId}/receipts/unregistered_file.jpg`,
      }),
    (e: unknown) => (e as { code?: string }).code === "permission-denied"
  );
  // Forged server-style att_ filename without Firestore attachment record MUST reject with not-found
  const forgedPath = `workspaces/${wsId}/receipts/att_0123456789abcdef0123456789abcdef_0123456789abcdef.jpg`;
  fakeObjects.set(forgedPath, {
    exists: true,
    sizeBytes: 1024,
    contentType: "image/jpeg",
  });
  await assert.rejects(
    () =>
      requestStorageDownloadUrlCore(db, mockSigner, ownerUid, {
        objectPath: forgedPath,
      }),
    (e: unknown) => (e as { code?: string }).code === "not-found"
  );

  // 4c. MIME mismatch on confirmStorageUpload (attacker PUTs application/pdf into image/jpeg ticket) MUST be rejected
  const mimeTicket = await requestStorageUploadUrlCore(db, mockSigner, ownerUid, {
    bucketCategory: "WORKSPACE_RECEIPT",
    workspaceId: wsId,
    fileName: "mismatch.jpg",
    mimeType: "image/jpeg",
    sizeBytes: 2048,
  });
  fakeObjects.set(mimeTicket.objectPath, {
    exists: true,
    sizeBytes: 2048,
    contentType: "application/pdf",
  });
  await assert.rejects(
    () =>
      confirmStorageUploadCore(db, mockSigner, ownerUid, {
        attachmentId: mimeTicket.attachmentId,
        workspaceId: wsId,
      }),
    (e: unknown) => (e as { code?: string }).code === "failed-precondition"
  );

  // 4d. Demoted ADMIN (now MEMBER) confirming previously requested BUSINESS_DOCUMENT upload MUST be rejected
  const bizTicket = await requestStorageUploadUrlCore(db, mockSigner, adminUid, {
    bucketCategory: "BUSINESS_DOCUMENT",
    workspaceId: wsId,
    fileName: "tax_2026.pdf",
    mimeType: "application/pdf",
    sizeBytes: 4096,
  });
  fakeObjects.set(bizTicket.objectPath, {
    exists: true,
    sizeBytes: 4096,
    contentType: "application/pdf",
  });
  await db.collection("memberships").doc(`${wsId}_${adminUid}`).update({ role: "MEMBER" });
  await assert.rejects(
    () =>
      confirmStorageUploadCore(db, mockSigner, adminUid, {
        attachmentId: bizTicket.attachmentId,
        workspaceId: wsId,
      }),
    (e: unknown) => (e as { code?: string }).code === "permission-denied"
  );

  // 5. Account deletion cleans up solo workspace invitations AND scrubs departed UID from shared subcollections
  const soloWsId = "ws_p14_solo_del";
  await db.collection("workspaces").doc(soloWsId).set({
    name: "Invitee Solo Space",
    type: "PERSONAL",
    ownerId: inviteeUid,
    memberUids: [inviteeUid],
  });
  await db.collection("memberships").doc(`${soloWsId}_${inviteeUid}`).set({
    workspaceId: soloWsId,
    userId: inviteeUid,
    role: "OWNER",
    status: "ACTIVE",
  });
  await db.collection("workspaceInvitations").doc("inv_orphan_solo_1").set({
    invitationId: "inv_orphan_solo_1",
    workspaceId: soloWsId,
    status: "PENDING",
  });

  const delSummary = await executeAccountDeletionCore(
    db,
    {
      async revokeRefreshTokens() {},
      async deleteUser() {},
    },
    {
      async deletePrefix() {
        return 0;
      },
    },
    {
      uid: inviteeUid,
      authTimeSeconds: Math.floor(Date.now() / 1000) - 30,
    },
    {
      targetUid: inviteeUid,
      confirmationPhrase: ACCOUNT_DELETION_CONFIRMATION_PHRASE,
    }
  );
  assert.equal(delSummary.deleted, true);
  assert.equal(delSummary.deletedSoloWorkspacesCount, 1);
  assert.equal(delSummary.leftSharedWorkspacesCount, 1);

  const soloInvAfter = await db.collection("workspaceInvitations").doc("inv_orphan_solo_1").get();
  assert.equal(soloInvAfter.exists, false, "Solo workspace invitation must be deleted on account deletion");
  const accAfterLeave = await db
    .collection("workspaces")
    .doc(wsId)
    .collection("accounts")
    .doc("acc_existing_1")
    .get();
  assert.ok(
    !(accAfterLeave.data()?.memberUids as string[]).includes(inviteeUid),
    "Departed UID must be scrubbed from shared workspace subcollection memberUids"
  );

  // 6. Push notification payload emits targetUidHash and redacts Rs. / unformatted ₹ amounts
  const captured: MulticastMessage[] = [];
  const captureMessaging: MessagingAdapter = {
    async sendEachForMulticast(msg: MulticastMessage): Promise<BatchResponse> {
      captured.push(msg);
      return { successCount: msg.tokens.length, failureCount: 0, responses: [{ success: true }] };
    },
  };
  await registerDeviceSessionCore(db, ownerUid, {
    deviceId: "dev_p14_push_test_01",
    platform: "ANDROID",
    deviceLabel: "Pixel Audit",
    osVersion: "15",
    appVersion: "1.0",
    modelName: "Pixel",
  });
  await registerFcmTokenCore(db, ownerUid, {
    token: "fcm_p14_audit_token_1234567890abcdefghijklmnopqrstuvwxyz",
    deviceId: "dev_p14_push_test_01",
    platform: "ANDROID",
  });
  await dispatchUserNotificationCore(db, captureMessaging, {
    uid: ownerUid,
    categoryId: "notif_bill_due",
    title: "Bill Due",
    detailedBody: "Pay Rs. 4,500 and ₹50000 before midnight.",
    idempotencyKey: "p14_redaction_test_01",
    nowUtc: new Date("2026-11-27T06:00:00Z"),
  });
  assert.equal(captured.length, 1);
  assert.equal(captured[0].data?.targetUidHash?.length, 16);
  const lockBody = captured[0].notification?.body || "";
  assert.ok(!lockBody.includes("4,500"), `Expected Rs. 4,500 redacted, got: ${lockBody}`);
  assert.ok(!lockBody.includes("50000"), `Expected ₹50000 redacted, got: ${lockBody}`);
  assert.ok(!lockBody.includes("00"), `Expected no trailing digits leaked, got: ${lockBody}`);
});

// =========================================================================
// 10. PHASE 15: FOLLOW-UP 8B/8E (REPLAY PROTECTION), 8C (RETRY SAFETY), 8D (MULTI-DEVICE)
// =========================================================================

test("Phase 15 Follow-Up 8B/8E: Signed Upload URL enforces x-goog-if-generation-match: 0 create-only immutability, rejects replay overwrite (412), and enforces expiration", async () => {
  const uid = "p15_storage_owner";
  const wsId = "ws_p15_storage_01";
  const nowMs = Date.now();

  await db.collection("workspaces").doc(wsId).set({
    name: "Phase 15 Vault",
    type: "PERSONAL",
    ownerId: uid,
    memberUids: [uid],
  });
  await db.collection("memberships").doc(`${wsId}_${uid}`).set({
    workspaceId: wsId,
    userId: uid,
    role: "OWNER",
    status: "ACTIVE",
  });

  // In-memory GCS simulator enforcing x-goog-if-generation-match: "0" and URL expiry
  const gcsStore = new Map<string, { bytes: Buffer; contentType: string }>();
  const mockSigner: SignedStorageAdapter = {
    async createSignedUploadUrl({ objectPath, contentType, maxBytes, expiresAtMs }) {
      return {
        url: `https://storage.googleapis.com/harendra-finance-app-c3afc.firebasestorage.app/${objectPath}?X-Goog-Expires=${expiresAtMs}`,
        requiredHeaders: {
          "Content-Type": contentType,
          "x-goog-content-length-range": `1,${maxBytes}`,
          [GCS_IF_GENERATION_MATCH_HEADER]: GCS_CREATE_ONLY_GENERATION_MATCH,
        },
      };
    },
    async createSignedDownloadUrl({ objectPath, expiresAtMs }) {
      return `https://storage.googleapis.com/harendra-finance-app-c3afc.firebasestorage.app/${objectPath}?X-Goog-DL=${expiresAtMs}`;
    },
    async getObjectMetadata(objectPath): Promise<StoredObjectMetadata> {
      const obj = gcsStore.get(objectPath);
      if (!obj) return { exists: false, sizeBytes: 0, contentType: "" };
      return { exists: true, sizeBytes: obj.bytes.length, contentType: obj.contentType };
    },
  };

  function simulateGcsPut(
    objectPath: string,
    headers: Record<string, string>,
    body: Buffer,
    expiresAtMs: number,
    atMs: number
  ): number {
    if (atMs > expiresAtMs) return 403;
    if (headers[GCS_IF_GENERATION_MATCH_HEADER] === "0" && gcsStore.has(objectPath)) {
      return 412; // Precondition Failed — object already exists
    }
    gcsStore.set(objectPath, { bytes: body, contentType: headers["Content-Type"] || "" });
    return 200;
  }

  const ticket = await requestStorageUploadUrlCore(
    db,
    mockSigner,
    uid,
    {
      bucketCategory: "WORKSPACE_RECEIPT",
      workspaceId: wsId,
      fileName: "grocery_bill.jpg",
      mimeType: "image/jpeg",
      sizeBytes: 12,
    },
    nowMs
  );

  // 1. requiredHeaders MUST carry x-goog-if-generation-match: "0"
  assert.equal(ticket.requiredHeaders[GCS_IF_GENERATION_MATCH_HEADER], "0");
  assert.equal(ticket.expiresAtEpochMs, nowMs + UPLOAD_URL_TTL_SECONDS * 1000);

  // 2. First PUT succeeds; replayed PUT within TTL returns HTTP 412 and preserves original bytes
  const originalPayload = Buffer.from("REAL_RECEIPT");
  const tamperPayload = Buffer.from("TAMPERED_DOC");
  assert.equal(
    simulateGcsPut(ticket.objectPath, ticket.requiredHeaders, originalPayload, ticket.expiresAtEpochMs, nowMs + 1000),
    200
  );
  assert.equal(
    simulateGcsPut(ticket.objectPath, ticket.requiredHeaders, tamperPayload, ticket.expiresAtEpochMs, nowMs + 2000),
    412,
    "Replayed PUT against existing object with x-goog-if-generation-match: 0 must fail with HTTP 412"
  );
  assert.deepEqual(gcsStore.get(ticket.objectPath)?.bytes, originalPayload);

  // 3. Confirm succeeds and subsequent confirm is idempotent
  const confirmed = await confirmStorageUploadCore(
    db,
    mockSigner,
    uid,
    { attachmentId: ticket.attachmentId, workspaceId: wsId },
    nowMs + 5000
  );
  assert.equal(confirmed.status, "CONFIRMED");
  assert.equal(confirmed.sizeBytes, originalPayload.length);
  const confirmedAgain = await confirmStorageUploadCore(
    db,
    mockSigner,
    uid,
    { attachmentId: ticket.attachmentId, workspaceId: wsId },
    nowMs + 10_000
  );
  assert.equal(confirmedAgain.sizeBytes, originalPayload.length);

  // 4. Expired upload ticket rejects both PUT (403) and confirmation (deadline-exceeded)
  const expiredTicket = await requestStorageUploadUrlCore(
    db,
    mockSigner,
    uid,
    {
      bucketCategory: "WORKSPACE_RECEIPT",
      workspaceId: wsId,
      fileName: "late_bill.jpg",
      mimeType: "image/jpeg",
      sizeBytes: 12,
    },
    nowMs
  );
  assert.equal(
    simulateGcsPut(
      expiredTicket.objectPath,
      expiredTicket.requiredHeaders,
      originalPayload,
      expiredTicket.expiresAtEpochMs,
      expiredTicket.expiresAtEpochMs + 1000
    ),
    403
  );
  await assert.rejects(
    () =>
      confirmStorageUploadCore(
        db,
        mockSigner,
        uid,
        { attachmentId: expiredTicket.attachmentId, workspaceId: wsId },
        expiredTicket.expiresAtEpochMs + 120_000
      ),
    (e: unknown) => (e as { code?: string }).code === "deadline-exceeded"
  );
});

test("Phase 15 Follow-Up 8C: Account deletion is retry-safe after transient Storage failure with zero orphaned workspaces, files, or Auth state", async () => {
  const uid = "p15_retry_del_user";
  const soloWsId = "ws_p15_retry_solo";
  const nowSec = Math.floor(Date.now() / 1000);

  await db.collection("users").doc(uid).set({ uid, displayName: "Retry User" });
  await db.collection("workspaces").doc(soloWsId).set({
    name: "Solo Retry Space",
    type: "PERSONAL",
    ownerId: uid,
    memberUids: [uid],
  });
  await db.collection("memberships").doc(`${soloWsId}_${uid}`).set({
    workspaceId: soloWsId,
    userId: uid,
    role: "OWNER",
    status: "ACTIVE",
  });
  await db.collection("workspaces").doc(soloWsId).collection("accounts").doc("acc_r1").set({
    workspaceId: soloWsId,
    name: "HDFC",
    memberUids: [uid],
  });

  // Verify bucket-not-found helper distinguishes 404 bucket-not-found from 503/IAM errors
  assert.equal(isExplicitBucketNotFoundError({ code: 404, message: "The specified bucket does not exist." }), true);
  assert.equal(isExplicitBucketNotFoundError({ code: 503, message: "Service Unavailable" }), false);
  assert.equal(isExplicitBucketNotFoundError({ code: 403, message: "Permission denied" }), false);

  let authDeleted = false;
  let storageAttempts = 0;
  const deletedPrefixes: string[] = [];

  // Attempt 1: Transient Storage 503 fails BEFORE solo workspace, membership, user doc, or Auth are deleted
  await assert.rejects(
    () =>
      executeAccountDeletionCore(
        db,
        {
          async revokeRefreshTokens() {},
          async deleteUser() {
            authDeleted = true;
          },
        },
        {
          async deletePrefix(prefix: string) {
            storageAttempts++;
            if (storageAttempts === 1) {
              throw new Error("Simulated transient GCS 503 outage");
            }
            deletedPrefixes.push(prefix);
            return 2;
          },
        },
        { uid, authTimeSeconds: nowSec - 20 },
        { targetUid: uid, confirmationPhrase: ACCOUNT_DELETION_CONFIRMATION_PHRASE }
      ),
    /Simulated transient GCS 503 outage/
  );

  // Verify NOTHING was orphaned or prematurely deleted on attempt 1
  assert.equal(authDeleted, false, "Auth user must NOT be deleted when Storage cleanup fails");
  assert.equal((await db.collection("workspaces").doc(soloWsId).get()).exists, true);
  assert.equal((await db.collection("memberships").doc(`${soloWsId}_${uid}`).get()).exists, true);
  assert.equal((await db.collection("users").doc(uid).get()).exists, true);

  // Attempt 2: Retry succeeds cleanly and deletes both Storage prefixes, Firestore records, and Auth
  const retryResult = await executeAccountDeletionCore(
    db,
    {
      async revokeRefreshTokens() {},
      async deleteUser() {
        authDeleted = true;
      },
    },
    {
      async deletePrefix(prefix: string) {
        storageAttempts++;
        deletedPrefixes.push(prefix);
        return 2;
      },
    },
    { uid, authTimeSeconds: nowSec - 15 },
    { targetUid: uid, confirmationPhrase: ACCOUNT_DELETION_CONFIRMATION_PHRASE }
  );

  assert.equal(retryResult.deleted, true);
  assert.equal(retryResult.deletedSoloWorkspacesCount, 1);
  assert.equal(retryResult.deletedStorageFilesCount, 4);
  assert.equal(authDeleted, true);
  assert.ok(deletedPrefixes.includes(`workspaces/${soloWsId}/`));
  assert.ok(deletedPrefixes.includes(`users/${uid}/`));
  assert.equal((await db.collection("workspaces").doc(soloWsId).get()).exists, false);
  assert.equal((await db.collection("memberships").doc(`${soloWsId}_${uid}`).get()).exists, false);
  assert.equal((await db.collection("users").doc(uid).get()).exists, false);
});

test("Phase 15 Follow-Up 8D: Multi-device revokeDeviceSession calls revokeRefreshTokens(uid), keeps other active devices ACTIVE in Firestore, and blocks revoked device heartbeat", async () => {
  const uid = "p15_multidevice_user";
  let revokeCalls = 0;

  for (const [deviceId, label] of [
    ["dev_phone_primary", "Pixel 9"],
    ["dev_tablet_keep", "Galaxy Tab"],
    ["dev_lost_phone", "Old Phone"],
  ]) {
    await registerDeviceSessionCore(db, uid, {
      deviceId,
      platform: "ANDROID",
      deviceLabel: label,
      osVersion: "15",
      appVersion: "1.0",
      modelName: label,
    });
  }

  const revokeResult = await revokeDeviceSessionCore(
    db,
    {
      async revokeRefreshTokens(targetUid: string) {
        assert.equal(targetUid, uid);
        revokeCalls++;
      },
    },
    uid,
    { deviceId: "dev_lost_phone" }
  );

  assert.equal(revokeResult.revokedCount, 1);
  assert.equal(revokeResult.allRevoked, false);
  assert.equal(revokeCalls, 1);

  // Revoked device is blocked immediately on heartbeat with DEVICE_REVOKED
  await assert.rejects(
    () => heartbeatDeviceSessionCore(db, uid, "dev_lost_phone"),
    (e: unknown) =>
      (e as { code?: string; details?: { reason?: string } }).code === "permission-denied" &&
      (e as { details?: { reason?: string } }).details?.reason === "DEVICE_REVOKED"
  );

  // Primary phone & tablet remain ACTIVE in Firestore (they simply re-authenticate once their Auth refresh token rotates)
  const primaryHb = await heartbeatDeviceSessionCore(db, uid, "dev_phone_primary");
  const tabletHb = await heartbeatDeviceSessionCore(db, uid, "dev_tablet_keep");
  assert.equal(primaryHb.status, "ACTIVE");
  assert.equal(tabletHb.status, "ACTIVE");
});

// =========================================================================
// 10. PHASE 17: FUNCTION RECONCILIATION, 6-WAY CONCURRENCY & PENDING UPLOAD CLEANUP
// =========================================================================

test("Phase 17 Function Reconciliation: functions/src/index.ts exports exactly the 14 reconciled Cloud Functions (12 callable + 2 scheduled)", () => {
  const actualExports = Object.keys(indexExports).sort();
  const expectedExports = [
    "acceptWorkspaceInvitation",
    "cleanupExpiredOperationalRecords",
    "confirmStorageUpload",
    "createWorkspaceInvitation",
    "deleteUserAccount",
    "heartbeatDeviceSession",
    "registerDeviceSession",
    "registerFcmToken",
    "requestStorageDownloadUrl",
    "requestStorageUploadUrl",
    "revokeDeviceSession",
    "revokeFcmToken",
    "revokeWorkspaceInvitation",
    "runScheduledReminders",
  ].sort();

  assert.equal(actualExports.length, 14, "Must export strictly 14 Cloud Functions");
  assert.deepEqual(actualExports, expectedExports);
});

test("Phase 17 Device Concurrency: 6 simultaneous registrations from zero strictly admit 3 ACTIVE devices and reject 3 with DEVICE_LIMIT_EXCEEDED", async () => {
  const uid = "p17_six_way_race_user";
  const deviceIds = [
    "dev_p17_race_0001",
    "dev_p17_race_0002",
    "dev_p17_race_0003",
    "dev_p17_race_0004",
    "dev_p17_race_0005",
    "dev_p17_race_0006",
  ];

  const results = await Promise.allSettled(
    deviceIds.map((deviceId, idx) =>
      registerDeviceSessionCore(db, uid, {
        deviceId,
        platform: "ANDROID",
        deviceLabel: `Device ${idx + 1}`,
        osVersion: "15",
        appVersion: "1.0",
        modelName: `Phone-${idx + 1}`,
      })
    )
  );

  const succeeded = results.filter((r) => r.status === "fulfilled");
  const failed = results.filter((r) => r.status === "rejected");

  assert.equal(succeeded.length, 3, "Strictly 3 simultaneous registrations must succeed");
  assert.equal(failed.length, 3, "Strictly 3 excess simultaneous registrations must fail");

  for (const rej of failed) {
    const err = (rej as PromiseRejectedResult).reason as {
      code?: string;
      details?: { reason?: string; maxActiveDevices?: number };
    };
    assert.equal(err.code, "resource-exhausted");
    assert.equal(err.details?.reason, "DEVICE_LIMIT_EXCEEDED");
    assert.equal(err.details?.maxActiveDevices, 3);
  }

  const activeSnap = await db
    .collection("users")
    .doc(uid)
    .collection("devices")
    .where("sessionStatus", "==", "ACTIVE")
    .get();
  assert.equal(activeSnap.size, 3, "Firestore must store strictly 3 ACTIVE devices");
});

test("Phase 17 Signed Storage Cleanup: cleanupExpiredOperationalRecordsCore deletes expired PENDING_UPLOAD docs and orphaned GCS objects while preserving CONFIRMED and active pending uploads", async () => {
  const uid = "p17_cleanup_owner";
  const wsId = "ws_p17_cleanup_01";
  const nowMs = Date.now();

  const deletedObjects: string[] = [];
  const orphanObjectsInBucket = new Set<string>([
    `workspaces/${wsId}/receipts/att_expired_with_blob.jpg`,
    `workspaces/${wsId}/receipts/att_confirmed_keep.jpg`,
  ]);

  const storageDeleter: StorageObjectDeleter = {
    async deleteObjectIfExists(objectPath: string): Promise<boolean> {
      if (!orphanObjectsInBucket.has(objectPath)) return false;
      orphanObjectsInBucket.delete(objectPath);
      deletedObjects.push(objectPath);
      return true;
    },
  };

  // 1. Expired PENDING_UPLOAD with orphaned unconfirmed GCS blob (expired 10 minutes ago)
  const expiredWithBlobRef = db
    .collection("workspaces")
    .doc(wsId)
    .collection("attachments")
    .doc("att_expired_with_blob");
  await expiredWithBlobRef.set({
    attachmentId: "att_expired_with_blob",
    status: "PENDING_UPLOAD",
    objectPath: `workspaces/${wsId}/receipts/att_expired_with_blob.jpg`,
    ownerUid: uid,
    uploadUrlExpiresAt: Timestamp.fromMillis(nowMs - 10 * 60_000),
  });

  // 2. Expired PENDING_UPLOAD where client never uploaded bytes to GCS (expired 8 minutes ago)
  const expiredNoBlobRef = db
    .collection("users")
    .doc(uid)
    .collection("attachments")
    .doc("att_expired_no_blob");
  await expiredNoBlobRef.set({
    attachmentId: "att_expired_no_blob",
    status: "PENDING_UPLOAD",
    objectPath: `users/${uid}/avatars/att_expired_no_blob.png`,
    ownerUid: uid,
    uploadUrlExpiresAt: Timestamp.fromMillis(nowMs - 8 * 60_000),
  });

  // 3. Still-active PENDING_UPLOAD (expires in 4 minutes) — MUST be preserved
  const activePendingRef = db
    .collection("workspaces")
    .doc(wsId)
    .collection("attachments")
    .doc("att_active_pending");
  await activePendingRef.set({
    attachmentId: "att_active_pending",
    status: "PENDING_UPLOAD",
    objectPath: `workspaces/${wsId}/receipts/att_active_pending.jpg`,
    ownerUid: uid,
    uploadUrlExpiresAt: Timestamp.fromMillis(nowMs + 4 * 60_000),
  });

  // 4. CONFIRMED attachment with old uploadUrlExpiresAt — MUST be preserved
  const confirmedRef = db
    .collection("workspaces")
    .doc(wsId)
    .collection("attachments")
    .doc("att_confirmed_keep");
  await confirmedRef.set({
    attachmentId: "att_confirmed_keep",
    status: "CONFIRMED",
    objectPath: `workspaces/${wsId}/receipts/att_confirmed_keep.jpg`,
    ownerUid: uid,
    uploadUrlExpiresAt: Timestamp.fromMillis(nowMs - 24 * 3600_000),
  });

  const result = await cleanupExpiredOperationalRecordsCore(db, new Date(nowMs), storageDeleter);

  assert.equal(result.deletedExpiredPendingUploads, 2);
  assert.equal(result.deletedOrphanStorageObjects, 1);
  assert.deepEqual(deletedObjects, [`workspaces/${wsId}/receipts/att_expired_with_blob.jpg`]);

  assert.equal((await expiredWithBlobRef.get()).exists, false);
  assert.equal((await expiredNoBlobRef.get()).exists, false);
  assert.equal((await activePendingRef.get()).exists, true, "Active pending upload must be preserved");
  assert.equal((await confirmedRef.get()).exists, true, "Confirmed attachment must NEVER be deleted");
  assert.equal(
    orphanObjectsInBucket.has(`workspaces/${wsId}/receipts/att_confirmed_keep.jpg`),
    true,
    "Confirmed GCS object must NEVER be deleted"
  );
});



