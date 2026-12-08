const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ALICE_UID = "alice_owner_123";
const BOB_UID = "bob_outsider_456";
const ADMIN_UID = "carol_admin_789";
const MEMBER_UID = "dave_member_101";
const VIEWER_UID = "eve_viewer_202";

const [emulatorHost, emulatorPortStr] = (
  process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085"
).split(":");
const emulatorPort = parseInt(emulatorPortStr, 10);

function pastDate(offsetMs = 5000) {
  return new Date(Date.now() - offsetMs);
}

function futureDate(offsetMs = 60000) {
  return new Date(Date.now() + offsetMs);
}

before(async () => {
  const rules = fs.readFileSync("./firestore.rules", "utf8");
  testEnv = await initializeTestEnvironment({
    projectId: PROJECT_ID,
    firestore: {
      rules,
      host: emulatorHost,
      port: emulatorPort,
    },
  });
});

after(async () => {
  if (testEnv) {
    await testEnv.cleanup();
  }
});

beforeEach(async () => {
  if (testEnv) {
    await testEnv.clearFirestore();
  }
});

// =========================================================================
// 1. UNAUTHENTICATED ACCESS DENIAL ACROSS ALL COLLECTIONS
// =========================================================================

test("Unauthenticated client is denied read and write across all collections", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  const ts = pastDate();

  await assertFails(unauthDb.collection("users").doc(ALICE_UID).get());
  await assertFails(unauthDb.collection("users").get());
  await assertFails(
    unauthDb.collection("users").doc(ALICE_UID).set({
      uid: ALICE_UID,
      displayName: "Unauth",
      preferredLanguage: "en",
      preferredCurrency: "INR",
      themePreference: "system",
      accountStatus: "ACTIVE",
      createdAt: ts,
      updatedAt: ts,
    })
  );
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).collection("devices").get());
  await assertFails(unauthDb.collection("workspaces").get());
  await assertFails(unauthDb.collection("memberships").get());
  await assertFails(
    unauthDb.collection("workspaces").doc("ws_1").collection("contacts").get()
  );
  await assertFails(
    unauthDb.collection("workspaces").doc("ws_1").collection("auditLogs").doc("log_1").get()
  );
});

// =========================================================================
// 2. USER PROFILE FOUNDATION (/users/{userId})
// =========================================================================

test("Owner can create, read, and update own profile; rejects cross-user, ghost keys, future timestamps, and status escalation", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const created = pastDate(10000);

  // Mirror FinoraFirestoreRepository.ensureUserProfile() create payload
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).set({
      uid: ALICE_UID,
      displayName: "Alice Sharma",
      email: "alice@example.com",
      preferredLanguage: "en",
      preferredCurrency: "INR",
      themePreference: "dark",
      accountStatus: "ACTIVE",
      createdAt: created,
      updatedAt: created,
    })
  );

  // Owner can read own profile; listing /users is strictly forbidden
  await assertSucceeds(aliceDb.collection("users").doc(ALICE_UID).get());
  await assertFails(aliceDb.collection("users").get());

  // Cross-user read & write denied
  await assertFails(bobDb.collection("users").doc(ALICE_UID).get());
  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).update({
      displayName: "Hijacked",
      updatedAt: pastDate(1000),
    })
  );

  // Valid partial update matching FinoraFirestoreRepository.updateUserPreferences()
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).update({
      displayName: "Alice S.",
      preferredLanguage: "hi",
      themePreference: "light",
      updatedAt: pastDate(1000),
    })
  );

  // Reject mutating immutable createdAt
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      createdAt: pastDate(500),
      updatedAt: pastDate(500),
    })
  );

  // Reject mutating accountStatus
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      accountStatus: "SUSPENDED",
      updatedAt: pastDate(500),
    })
  );

  // Reject profile delete
  await assertFails(aliceDb.collection("users").doc(ALICE_UID).delete());

  // Reject ghost field & future timestamp on create
  await assertFails(
    bobDb.collection("users").doc(BOB_UID).set({
      uid: BOB_UID,
      displayName: "Bob",
      preferredLanguage: "en",
      preferredCurrency: "INR",
      themePreference: "system",
      accountStatus: "ACTIVE",
      dob: "1990-01-01", // ghost / prohibited field
      createdAt: created,
      updatedAt: created,
    })
  );

  await assertFails(
    bobDb.collection("users").doc(BOB_UID).set({
      uid: BOB_UID,
      displayName: "Bob Future",
      preferredLanguage: "en",
      preferredCurrency: "INR",
      themePreference: "system",
      accountStatus: "ACTIVE",
      createdAt: futureDate(),
      updatedAt: futureDate(),
    })
  );
});

// =========================================================================
// 3. SERVER-CONTROLLED DEVICE REGISTRY (/users/{userId}/devices/{deviceId})
// =========================================================================

test("Owner can read own device sessions, but client writes are denied (server-only 3-device registry)", async () => {
  const ts = pastDate(10000);
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    await ctx
      .firestore()
      .collection("users")
      .doc(ALICE_UID)
      .collection("devices")
      .doc("dev_pixel_9")
      .set({
        deviceId: "dev_pixel_9",
        userId: ALICE_UID,
        platform: "ANDROID",
        deviceLabel: "Pixel 9 Pro",
        sessionStatus: "ACTIVE",
        registeredAt: ts,
        lastActiveAt: ts,
      });
  });

  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();

  // Owner can get & list own devices
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("devices").doc("dev_pixel_9").get()
  );
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("devices").get()
  );

  // Outsider cannot read Alice's devices
  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).collection("devices").get()
  );

  // Client cannot create, update, or delete devices directly
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("devices").doc("dev_fake").set({
      deviceId: "dev_fake",
      userId: ALICE_UID,
      platform: "ANDROID",
      deviceLabel: "Spoofed",
      sessionStatus: "ACTIVE",
      registeredAt: ts,
      lastActiveAt: ts,
    })
  );
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("devices").doc("dev_pixel_9").update({
      sessionStatus: "REVOKED",
    })
  );
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("devices").doc("dev_pixel_9").delete()
  );
});

// =========================================================================
// 4. WORKSPACES & ATOMIC MEMBERSHIP CREATION + QUERY ALIGNMENT
// =========================================================================

test("Workspace creation requires atomic WriteBatch with OWNER membership and aligns with memberUids list query", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const ts = pastDate(10000);
  const wsId = "ws_personal_abc123";

  // Standalone orphan workspace create without membership MUST FAIL
  await assertFails(
    aliceDb.collection("workspaces").doc("ws_orphan_1").set({
      name: "Orphan Workspace",
      type: "PERSONAL",
      ownerId: ALICE_UID,
      memberUids: [ALICE_UID],
      currency: "INR",
      revision: 1,
      createdAt: ts,
      updatedAt: ts,
    })
  );

  // Mirror FinoraFirestoreRepository.createWorkspace() atomic WriteBatch
  const batch = aliceDb.batch();
  batch.set(aliceDb.collection("workspaces").doc(wsId), {
    name: "Personal Finance",
    type: "PERSONAL",
    ownerId: ALICE_UID,
    memberUids: [ALICE_UID],
    currency: "INR",
    revision: 1,
    createdAt: ts,
    updatedAt: ts,
  });
  batch.set(aliceDb.collection("memberships").doc(`${wsId}_${ALICE_UID}`), {
    workspaceId: wsId,
    userId: ALICE_UID,
    role: "OWNER",
    status: "ACTIVE",
    createdAt: ts,
    updatedAt: ts,
  });
  await assertSucceeds(batch.commit());

  // Aligned list queries matching FinoraFirestoreRepository succeed
  await assertSucceeds(
    aliceDb.collection("workspaces").where("memberUids", "array-contains", ALICE_UID).get()
  );
  await assertSucceeds(
    aliceDb.collection("memberships").where("userId", "==", ALICE_UID).get()
  );

  // Unfiltered list queries MUST FAIL
  await assertFails(aliceDb.collection("workspaces").get());
  await assertFails(aliceDb.collection("memberships").get());

  // Outsider Bob cannot read or mutate Alice's workspace
  await assertFails(bobDb.collection("workspaces").doc(wsId).get());
  await assertFails(
    bobDb.collection("workspaces").doc(wsId).update({
      name: "Stolen",
      revision: 2,
      updatedAt: pastDate(1000),
    })
  );

  // Optimistic concurrency: stale revision update fails; incremented revision succeeds
  await assertFails(
    aliceDb.collection("workspaces").doc(wsId).update({
      name: "Stale Revision Rename",
      revision: 1,
      updatedAt: pastDate(1000),
    })
  );
  await assertSucceeds(
    aliceDb.collection("workspaces").doc(wsId).update({
      name: "Alice Personal Ledger",
      revision: 2,
      updatedAt: pastDate(1000),
    })
  );
});

// =========================================================================
// 5. RBAC ENFORCEMENT (OWNER, ADMIN, MEMBER, VIEWER) & CONTACTS ISOLATION
// =========================================================================

async function seedMultiRoleWorkspace(wsId) {
  const ts = pastDate(20000);
  const allMembers = [ALICE_UID, ADMIN_UID, MEMBER_UID, VIEWER_UID];
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore();
    await db.collection("workspaces").doc(wsId).set({
      name: "Family Household",
      type: "FAMILY",
      ownerId: ALICE_UID,
      memberUids: allMembers,
      currency: "INR",
      revision: 1,
      createdAt: ts,
      updatedAt: ts,
    });
    const roles = [
      [ALICE_UID, "OWNER"],
      [ADMIN_UID, "ADMIN"],
      [MEMBER_UID, "MEMBER"],
      [VIEWER_UID, "VIEWER"],
    ];
    for (const [uid, role] of roles) {
      await db.collection("memberships").doc(`${wsId}_${uid}`).set({
        workspaceId: wsId,
        userId: uid,
        role,
        status: "ACTIVE",
        createdAt: ts,
        updatedAt: ts,
      });
    }
    await db
      .collection("workspaces")
      .doc(wsId)
      .collection("contacts")
      .doc("ct_existing_1")
      .set({
        workspaceId: wsId,
        createdByUid: MEMBER_UID,
        memberUids: allMembers,
        fullName: "Ramesh Kirana",
        phoneNumber: "+919876543210",
        notes: "Monthly groceries",
        importSource: "MANUAL",
        idempotencyKey: "khata_ct_seed_12345678",
        revision: 1,
        createdAt: ts,
        updatedAt: ts,
      });
  });
}

test("RBAC enforces VIEWER read-only, MEMBER contact writes without workspace settings access, and ADMIN membership boundaries", async () => {
  const wsId = "ws_family_rbac_01";
  await seedMultiRoleWorkspace(wsId);

  const ownerDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const adminDb = testEnv.authenticatedContext(ADMIN_UID).firestore();
  const memberDb = testEnv.authenticatedContext(MEMBER_UID).firestore();
  const viewerDb = testEnv.authenticatedContext(VIEWER_UID).firestore();
  const outsiderDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const allMembers = [ALICE_UID, ADMIN_UID, MEMBER_UID, VIEWER_UID];
  const ts = pastDate(2000);

  // VIEWER can read workspace and query contacts, but CANNOT create/update/delete contacts or modify workspace
  await assertSucceeds(viewerDb.collection("workspaces").doc(wsId).get());
  await assertSucceeds(
    viewerDb
      .collection("workspaces")
      .doc(wsId)
      .collection("contacts")
      .where("memberUids", "array-contains", VIEWER_UID)
      .get()
  );
  await assertFails(
    viewerDb.collection("workspaces").doc(wsId).collection("contacts").doc("ct_viewer_try").set({
      workspaceId: wsId,
      createdByUid: VIEWER_UID,
      memberUids: allMembers,
      fullName: "Viewer Write",
      phoneNumber: "+919111111111",
      importSource: "MANUAL",
      idempotencyKey: "khata_ct_viewer_1234",
      revision: 1,
      createdAt: ts,
      updatedAt: ts,
    })
  );
  await assertFails(
    viewerDb.collection("workspaces").doc(wsId).collection("contacts").doc("ct_existing_1").delete()
  );

  // MEMBER can create & update contacts (with revision increment) and delete own contacts
  await assertSucceeds(
    memberDb.collection("workspaces").doc(wsId).collection("contacts").doc("ct_member_new").set({
      workspaceId: wsId,
      createdByUid: MEMBER_UID,
      memberUids: allMembers,
      fullName: "Suresh Electronics",
      phoneNumber: "+919822222222",
      importSource: "CONTACT_PICKER",
      idempotencyKey: "khata_ct_member_9999",
      revision: 1,
      createdAt: ts,
      updatedAt: ts,
    })
  );
  await assertSucceeds(
    memberDb.collection("workspaces").doc(wsId).collection("contacts").doc("ct_existing_1").update({
      notes: "Updated grocery credit terms",
      idempotencyKey: "khata_ct_update_2222",
      revision: 2,
      updatedAt: pastDate(1000),
    })
  );

  // MEMBER CANNOT modify workspace settings or invite members
  await assertFails(
    memberDb.collection("workspaces").doc(wsId).update({
      name: "Member Renamed",
      revision: 2,
      updatedAt: pastDate(1000),
    })
  );
  await assertFails(
    memberDb.collection("memberships").doc(`${wsId}_${BOB_UID}`).set({
      workspaceId: wsId,
      userId: BOB_UID,
      role: "VIEWER",
      status: "ACTIVE",
      createdAt: ts,
      updatedAt: ts,
    })
  );

  // ADMIN can revoke MEMBER status, but CANNOT promote role or touch OWNER membership
  await assertSucceeds(
    adminDb.collection("memberships").doc(`${wsId}_${MEMBER_UID}`).update({
      status: "REVOKED",
      updatedAt: pastDate(1000),
    })
  );
  await assertFails(
    adminDb.collection("memberships").doc(`${wsId}_${VIEWER_UID}`).update({
      role: "ADMIN",
      updatedAt: pastDate(1000),
    })
  );
  await assertFails(
    adminDb.collection("memberships").doc(`${wsId}_${ALICE_UID}`).update({
      status: "REVOKED",
      updatedAt: pastDate(1000),
    })
  );

  // OWNER can add a non-OWNER member, but CANNOT mint a second OWNER
  await assertSucceeds(
    ownerDb.collection("memberships").doc(`${wsId}_${BOB_UID}`).set({
      workspaceId: wsId,
      userId: BOB_UID,
      role: "VIEWER",
      status: "INVITED",
      createdAt: ts,
      updatedAt: ts,
    })
  );
  await assertFails(
    ownerDb.collection("memberships").doc(`${wsId}_second_owner`).set({
      workspaceId: wsId,
      userId: "second_owner",
      role: "OWNER",
      status: "ACTIVE",
      createdAt: ts,
      updatedAt: ts,
    })
  );

  // Outsider cannot query contacts in Alice's workspace
  await assertFails(
    outsiderDb
      .collection("workspaces")
      .doc(wsId)
      .collection("contacts")
      .where("memberUids", "array-contains", BOB_UID)
      .get()
  );

  // Client cannot write auditLogs directly (server-only)
  await assertFails(
    ownerDb.collection("workspaces").doc(wsId).collection("auditLogs").doc("log_1").set({
      workspaceId: wsId,
      actorUid: ALICE_UID,
      action: "TAMPER",
      targetPath: "workspaces/ws_1",
      createdAt: ts,
    })
  );
});

// =========================================================================
// 6. PHASE 3: USER ONBOARDING & NOTIFICATIONS (OWNER-ONLY)
// =========================================================================

test("Owner can manage own financial onboarding profile and notifications; outsider and unauthorized field mutations are denied", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  const ts = pastDate(5000);

  // Onboarding questionnaire doc
  await assertSucceeds(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("onboarding")
      .doc("financialProfile")
      .set({
        userId: ALICE_UID,
        primaryCurrency: "INR",
        monthlyIncomeRange: "₹50,000 - ₹1,50,000",
        primaryGoals: ["Emergency fund", "Monthly budgeting"],
        updatedAt: ts,
      })
  );
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("onboarding").doc("financialProfile").get()
  );
  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).collection("onboarding").doc("financialProfile").get()
  );
  await assertFails(
    unauthDb.collection("users").doc(ALICE_UID).collection("onboarding").doc("financialProfile").get()
  );

  // Notifications subcollection (non-privileged user reminder allowed; privileged server categories & server fields denied!)
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("notifications").doc("notif_1").set({
      userId: ALICE_UID,
      categoryId: "notif_budget_warn",
      title: "Budget created",
      message: "Your monthly groceries budget is active.",
      readState: false,
      createdAt: ts,
      updatedAt: ts,
    })
  );
  // Client CANNOT spoof privileged security or sync notifications or server-sourced fields
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("notifications").doc("notif_sec_spoof").set({
      userId: ALICE_UID,
      categoryId: "notif_security",
      title: "Fake Security Alert",
      message: "Spoofed by client",
      readState: false,
      createdAt: ts,
      updatedAt: ts,
    })
  );
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("notifications").doc("notif_server_spoof").set({
      userId: ALICE_UID,
      categoryId: "notif_bill_due",
      title: "Spoofed Server Push",
      message: "Trying to inject server delivery fields",
      readState: false,
      source: "SERVER",
      createdAt: ts,
      updatedAt: ts,
    })
  );
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("notifications").get()
  );
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("notifications").doc("notif_1").update({
      readState: true,
      updatedAt: pastDate(1000),
    })
  );
  // Cannot mutate title/message after creation
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("notifications").doc("notif_1").update({
      title: "Tampered",
      updatedAt: pastDate(1000),
    })
  );
  // Outsider denied read/write/delete
  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).collection("notifications").get()
  );
  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).collection("notifications").doc("notif_1").delete()
  );
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("notifications").doc("notif_1").delete()
  );

  // Notification Settings: owner can write valid default preferences; outsider & invalid quiet hours rejected
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("notificationSettings").doc("default").set({
      userId: ALICE_UID,
      categoryEnabled: { notif_bill_due: true, notif_savings_goal: false },
      quietHoursEnabled: true,
      quietHoursStart: "22:00",
      quietHoursEnd: "07:00",
      timeZone: "Asia/Kolkata",
      hideSensitiveAmountsOnLockScreen: true,
      promotionalOptIn: false,
      updatedAt: ts,
    })
  );
  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).collection("notificationSettings").doc("default").get()
  );

  // Server-only collections MUST deny client writes (and reads where applicable)
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("fcmTokens").doc("tok_1").set({
      token: "spoofed_token",
      userId: ALICE_UID,
      active: true,
    })
  );
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("deviceRegistryState").doc("meta").set({
      activeDeviceCount: 0,
      lockVersion: 1,
    })
  );
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("deletionRequests").doc("del_1").set({
      status: "APPROVED",
    })
  );
  await assertFails(
    aliceDb.collection("systemIdempotency").doc("key_1").set({ keyHash: "key_1" })
  );
  await assertFails(
    aliceDb.collection("rateLimits").doc("rl_1").set({ count: 0 })
  );
  await assertFails(
    aliceDb.collection("deletionAuditLogs").doc("aud_1").set({ uidHash: "fake" })
  );
  await assertFails(aliceDb.collection("deletionAuditLogs").get());
});

// =========================================================================
// 7. PHASE 3: REAL WORKSPACE FINANCIAL LEDGERS & RBAC ISOLATION
// =========================================================================

test("Workspace ledgers enforce strict RBAC (VIEWER read-only, MEMBER write + atomic tx batch, OWNER admin deletes, outsider denied)", async () => {
  const wsId = "ws_finora_ledgers_01";
  await seedMultiRoleWorkspace(wsId);

  const ownerDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const memberDb = testEnv.authenticatedContext(MEMBER_UID).firestore();
  const viewerDb = testEnv.authenticatedContext(VIEWER_UID).firestore();
  const outsiderDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const allMembers = [ALICE_UID, ADMIN_UID, MEMBER_UID, VIEWER_UID];
  const ts = pastDate(5000);
  const wsRef = (db) => db.collection("workspaces").doc(wsId);

  // 1. Account creation: MEMBER succeeds, VIEWER & outsider denied
  const accountPayload = {
    workspaceId: wsId,
    createdByUid: MEMBER_UID,
    memberUids: allMembers,
    name: "HDFC Savings",
    accountType: "BANK",
    currency: "INR",
    balanceMinor: 100000,
    openingBalanceMinor: 100000,
    institutionNote: "Primary bank",
    revision: 1,
    createdAt: ts,
    updatedAt: ts,
  };
  await assertSucceeds(wsRef(memberDb).collection("accounts").doc("acc_1").set(accountPayload));
  await assertFails(
    wsRef(viewerDb)
      .collection("accounts")
      .doc("acc_viewer")
      .set({ ...accountPayload, createdByUid: VIEWER_UID })
  );
  await assertFails(wsRef(outsiderDb).collection("accounts").doc("acc_1").get());

  // 2. Atomic Transaction + Account Balance WriteBatch (mirrors FinoraLedgerRepository.recordTransaction)
  const txBatch = memberDb.batch();
  txBatch.set(wsRef(memberDb).collection("transactions").doc("tx_1"), {
    workspaceId: wsId,
    createdByUid: MEMBER_UID,
    memberUids: allMembers,
    kind: "EXPENSE",
    title: "Electricity Bill",
    category: "Utilities",
    accountId: "acc_1",
    amountMinor: 25000,
    currency: "INR",
    fxRateToInrMicros: 1000000,
    reportingInrMinor: 25000,
    dateEpochMs: Date.now() - 5000,
    recurring: false,
    idempotencyKey: "tx_elec_2026_0001",
    revision: 1,
    createdAt: ts,
    updatedAt: ts,
  });
  txBatch.update(wsRef(memberDb).collection("accounts").doc("acc_1"), {
    balanceMinor: 75000,
    revision: 2,
    updatedAt: pastDate(1000),
  });
  await assertSucceeds(txBatch.commit());

  // Stale revision update on account MUST fail
  await assertFails(
    wsRef(memberDb).collection("accounts").doc("acc_1").update({
      balanceMinor: 50000,
      revision: 2,
      updatedAt: pastDate(500),
    })
  );

  // VIEWER can list accounts & transactions using memberUids query, cannot delete
  await assertSucceeds(
    wsRef(viewerDb).collection("accounts").where("memberUids", "array-contains", VIEWER_UID).get()
  );
  await assertSucceeds(
    wsRef(viewerDb)
      .collection("transactions")
      .where("memberUids", "array-contains", VIEWER_UID)
      .get()
  );
  await assertFails(wsRef(viewerDb).collection("transactions").doc("tx_1").delete());

  // 3. Budgets, Savings Goals, Debts, Khata Entries, Invoices, Family Splits, Inventory Items
  await assertSucceeds(
    wsRef(memberDb).collection("budgets").doc("b_1").set({
      workspaceId: wsId,
      createdByUid: MEMBER_UID,
      memberUids: allMembers,
      category: "Utilities",
      limitMinor: 500000,
      currency: "INR",
      period: "MONTHLY",
      revision: 1,
      createdAt: ts,
      updatedAt: ts,
    })
  );
  await assertSucceeds(
    wsRef(memberDb).collection("savingsGoals").doc("g_1").set({
      workspaceId: wsId,
      createdByUid: MEMBER_UID,
      memberUids: allMembers,
      name: "Emergency Fund",
      targetMinor: 10000000,
      savedMinor: 250000,
      currency: "INR",
      targetDateLabel: "Dec 2027",
      revision: 1,
      createdAt: ts,
      updatedAt: ts,
    })
  );
  await assertSucceeds(
    wsRef(memberDb).collection("debts").doc("d_1").set({
      workspaceId: wsId,
      createdByUid: MEMBER_UID,
      memberUids: allMembers,
      title: "Broadband Bill",
      recordType: "BILL_REMINDER",
      totalMinor: 99900,
      remainingMinor: 99900,
      currency: "INR",
      status: "ACTIVE",
      dueDateLabel: "5th Monthly",
      revision: 1,
      createdAt: ts,
      updatedAt: ts,
    })
  );
  await assertSucceeds(
    wsRef(memberDb).collection("khataEntries").doc("k_1").set({
      workspaceId: wsId,
      createdByUid: MEMBER_UID,
      memberUids: allMembers,
      contactId: "ct_existing_1",
      direction: "GIVEN",
      amountMinor: 150000,
      currency: "INR",
      dateEpochMs: Date.now() - 5000,
      settled: false,
      note: "Monthly kirana credit",
      idempotencyKey: "khata_entry_0001",
      revision: 1,
      createdAt: ts,
      updatedAt: ts,
    })
  );
  await assertSucceeds(
    wsRef(memberDb).collection("invoices").doc("inv_1").set({
      workspaceId: wsId,
      createdByUid: MEMBER_UID,
      memberUids: allMembers,
      invoiceNumber: "INV-2026-001",
      customerName: "Ramesh Kirana",
      subtotalMinor: 1000000,
      gstPercent: 18,
      gstMinor: 180000,
      totalMinor: 1180000,
      currency: "INR",
      status: "DRAFT",
      idempotencyKey: "inv_2026_001_key",
      revision: 1,
      createdAt: ts,
      updatedAt: ts,
    })
  );
  await assertSucceeds(
    wsRef(memberDb).collection("familySplits").doc("fs_1").set({
      workspaceId: wsId,
      createdByUid: MEMBER_UID,
      memberUids: allMembers,
      title: "Household Groceries",
      totalMinor: 420000,
      currency: "INR",
      paidByName: "Alice",
      splitMode: "EQUAL",
      participantsSummary: "Alice, Carol, Dave",
      dateEpochMs: Date.now() - 5000,
      settled: false,
      revision: 1,
      createdAt: ts,
      updatedAt: ts,
    })
  );
  await assertSucceeds(
    wsRef(memberDb).collection("inventoryItems").doc("item_1").set({
      workspaceId: wsId,
      createdByUid: MEMBER_UID,
      memberUids: allMembers,
      name: "Thermal Receipt Rolls",
      sku: "TR-80MM",
      quantity: 25,
      unitPriceMinor: 8500,
      currency: "INR",
      revision: 1,
      createdAt: ts,
      updatedAt: ts,
    })
  );

  // MEMBER cannot delete accounts, invoices, or inventoryItems (OWNER/ADMIN only)
  await assertFails(wsRef(memberDb).collection("accounts").doc("acc_1").delete());
  await assertFails(wsRef(memberDb).collection("invoices").doc("inv_1").delete());
  await assertFails(wsRef(memberDb).collection("inventoryItems").doc("item_1").delete());

  // OWNER can delete accounts, invoices, and inventoryItems
  await assertSucceeds(wsRef(ownerDb).collection("invoices").doc("inv_1").delete());
  await assertSucceeds(wsRef(ownerDb).collection("inventoryItems").doc("item_1").delete());
  await assertSucceeds(wsRef(ownerDb).collection("accounts").doc("acc_1").delete());
});

// =========================================================================
// 8. PHASE 12: MALICIOUS / TAMPERED FINANCIAL RECORDS & GHOST FIELDS
// =========================================================================

test("Phase 12: Rejects tampered invoice totals, invalid transfers, phantom account references, inconsistent debts, and ghost fields", async () => {
  const wsId = "ws_finora_integrity_01";
  await seedMultiRoleWorkspace(wsId);

  const memberDb = testEnv.authenticatedContext(MEMBER_UID).firestore();
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const allMembers = [ALICE_UID, ADMIN_UID, MEMBER_UID, VIEWER_UID];
  const ts = pastDate(5000);
  const wsRef = memberDb.collection("workspaces").doc(wsId);

  // Seed 2 valid accounts in this workspace
  await assertSucceeds(
    wsRef.collection("accounts").doc("acc_src").set({
      workspaceId: wsId,
      createdByUid: MEMBER_UID,
      memberUids: allMembers,
      name: "Bank A",
      accountType: "BANK",
      currency: "INR",
      balanceMinor: 500000,
      openingBalanceMinor: 500000,
      revision: 1,
      createdAt: ts,
      updatedAt: ts,
    })
  );
  await assertSucceeds(
    wsRef.collection("accounts").doc("acc_dst").set({
      workspaceId: wsId,
      createdByUid: MEMBER_UID,
      memberUids: allMembers,
      name: "Wallet B",
      accountType: "WALLET",
      currency: "INR",
      balanceMinor: 100000,
      openingBalanceMinor: 100000,
      revision: 1,
      createdAt: ts,
      updatedAt: ts,
    })
  );

  // A. Ghost field on account create MUST fail
  await assertFails(
    wsRef.collection("accounts").doc("acc_ghost").set({
      workspaceId: wsId,
      createdByUid: MEMBER_UID,
      memberUids: allMembers,
      name: "Ghost Bank",
      accountType: "BANK",
      currency: "INR",
      balanceMinor: 1000,
      openingBalanceMinor: 1000,
      injectedRole: "SUPERADMIN",
      revision: 1,
      createdAt: ts,
      updatedAt: ts,
    })
  );

  // B. Ghost field on onboarding doc MUST fail
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("onboarding").doc("financialProfile").set({
      userId: ALICE_UID,
      reportingCurrency: "INR",
      unauthorizedArbitraryBlob: "malicious",
      updatedAt: ts,
    })
  );

  // C. Transaction referencing non-existent / phantom accountId MUST fail
  await assertFails(
    wsRef.collection("transactions").doc("tx_phantom").set({
      workspaceId: wsId,
      createdByUid: MEMBER_UID,
      memberUids: allMembers,
      kind: "EXPENSE",
      title: "Phantom Account Expense",
      category: "Utilities",
      accountId: "acc_does_not_exist",
      amountMinor: 1000,
      currency: "INR",
      fxRateToInrMicros: 1000000,
      reportingInrMinor: 1000,
      dateEpochMs: Date.now() - 2000,
      recurring: false,
      idempotencyKey: "tx_phantom_123456",
      revision: 1,
      createdAt: ts,
      updatedAt: ts,
    })
  );

  // D. Self-transfer (accountId == toAccountId) and transfer missing toAccountId MUST fail
  await assertFails(
    wsRef.collection("transactions").doc("tx_self_transfer").set({
      workspaceId: wsId,
      createdByUid: MEMBER_UID,
      memberUids: allMembers,
      kind: "TRANSFER",
      title: "Self Transfer",
      category: "Transfer",
      accountId: "acc_src",
      toAccountId: "acc_src",
      amountMinor: 5000,
      currency: "INR",
      fxRateToInrMicros: 1000000,
      reportingInrMinor: 5000,
      dateEpochMs: Date.now() - 2000,
      recurring: false,
      idempotencyKey: "tx_self_12345678",
      revision: 1,
      createdAt: ts,
      updatedAt: ts,
    })
  );
  await assertFails(
    wsRef.collection("transactions").doc("tx_no_dest_transfer").set({
      workspaceId: wsId,
      createdByUid: MEMBER_UID,
      memberUids: allMembers,
      kind: "TRANSFER",
      title: "No Dest Transfer",
      category: "Transfer",
      accountId: "acc_src",
      amountMinor: 5000,
      currency: "INR",
      fxRateToInrMicros: 1000000,
      reportingInrMinor: 5000,
      dateEpochMs: Date.now() - 2000,
      recurring: false,
      idempotencyKey: "tx_nodest_123456",
      revision: 1,
      createdAt: ts,
      updatedAt: ts,
    })
  );

  // Valid distinct-account transfer MUST succeed
  await assertSucceeds(
    wsRef.collection("transactions").doc("tx_valid_transfer").set({
      workspaceId: wsId,
      createdByUid: MEMBER_UID,
      memberUids: allMembers,
      kind: "TRANSFER",
      title: "Bank to Wallet",
      category: "Transfer",
      accountId: "acc_src",
      toAccountId: "acc_dst",
      amountMinor: 5000,
      currency: "INR",
      fxRateToInrMicros: 1000000,
      reportingInrMinor: 5000,
      dateEpochMs: Date.now() - 2000,
      recurring: false,
      idempotencyKey: "tx_valid_tr_1234",
      revision: 1,
      createdAt: ts,
      updatedAt: ts,
    })
  );

  // E. Tampered invoice (totalMinor != subtotalMinor + gstMinor) MUST fail
  await assertFails(
    wsRef.collection("invoices").doc("inv_tampered").set({
      workspaceId: wsId,
      createdByUid: MEMBER_UID,
      memberUids: allMembers,
      invoiceNumber: "INV-TAMPER-1",
      customerName: "Ramesh Kirana",
      subtotalMinor: 100000,
      gstPercent: 18,
      gstMinor: 18000,
      totalMinor: 999999, // mismatched total
      currency: "INR",
      status: "SENT",
      idempotencyKey: "inv_tamper_12345",
      revision: 1,
      createdAt: ts,
      updatedAt: ts,
    })
  );

  // F. Inconsistent debt (remainingMinor > totalMinor or PAID with remainingMinor > 0) MUST fail
  await assertFails(
    wsRef.collection("debts").doc("dbt_over").set({
      workspaceId: wsId,
      createdByUid: MEMBER_UID,
      memberUids: allMembers,
      title: "Bad Debt",
      recordType: "LOAN",
      totalMinor: 10000,
      remainingMinor: 20000,
      currency: "INR",
      status: "ACTIVE",
      revision: 1,
      createdAt: ts,
      updatedAt: ts,
    })
  );
  await assertFails(
    wsRef.collection("debts").doc("dbt_paid_nonzero").set({
      workspaceId: wsId,
      createdByUid: MEMBER_UID,
      memberUids: allMembers,
      title: "Bad Paid Debt",
      recordType: "BILL_REMINDER",
      totalMinor: 10000,
      remainingMinor: 5000,
      currency: "INR",
      status: "PAID",
      revision: 1,
      createdAt: ts,
      updatedAt: ts,
    })
  );
});

// =========================================================================
// 9. PHASE 12: CROSS-WORKSPACE ISOLATION, IMMUTABLE OWNERSHIP & WORKSPACE DELETION
// =========================================================================

test("Phase 12: Enforces cross-workspace isolation, immutable ownership/financial fields, shared-workspace delete guard, and fcmTokens read isolation", async () => {
  const wsShared = "ws_shared_guard_01";
  const wsBob = "ws_bob_private_02";
  await seedMultiRoleWorkspace(wsShared);

  const ts = pastDate(10000);
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore();
    await db.collection("workspaces").doc(wsBob).set({
      name: "Bob Private",
      type: "PERSONAL",
      ownerId: BOB_UID,
      memberUids: [BOB_UID],
      currency: "INR",
      revision: 1,
      createdAt: ts,
      updatedAt: ts,
    });
    await db.collection("memberships").doc(`${wsBob}_${BOB_UID}`).set({
      workspaceId: wsBob,
      userId: BOB_UID,
      role: "OWNER",
      status: "ACTIVE",
      createdAt: ts,
      updatedAt: ts,
    });
    await db.collection("workspaces").doc(wsBob).collection("accounts").doc("acc_bob_1").set({
      workspaceId: wsBob,
      createdByUid: BOB_UID,
      memberUids: [BOB_UID],
      name: "Bob Bank",
      accountType: "BANK",
      currency: "INR",
      balanceMinor: 50000,
      openingBalanceMinor: 50000,
      revision: 1,
      createdAt: ts,
      updatedAt: ts,
    });
    await db.collection("users").doc(ALICE_UID).collection("fcmTokens").doc("tok_hash_alice").set({
      tokenHash: "tok_hash_alice",
      userId: ALICE_UID,
      deviceId: "dev_alice_123456",
      active: true,
    });
  });

  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();

  // 1. Cross-workspace account read & write MUST fail
  await assertFails(
    aliceDb.collection("workspaces").doc(wsBob).collection("accounts").doc("acc_bob_1").get()
  );
  await assertFails(
    aliceDb.collection("workspaces").doc(wsBob).collection("accounts").doc("acc_bob_1").update({
      balanceMinor: 0,
      revision: 2,
      updatedAt: pastDate(1000),
    })
  );

  // 2. Owner CANNOT mutate immutable ownerId or type on workspace
  await assertFails(
    aliceDb.collection("workspaces").doc(wsShared).update({
      ownerId: BOB_UID,
      revision: 2,
      updatedAt: pastDate(1000),
    })
  );
  await assertFails(
    aliceDb.collection("workspaces").doc(wsShared).update({
      type: "BUSINESS",
      revision: 2,
      updatedAt: pastDate(1000),
    })
  );

  // 3. Direct client deletion of a multi-member shared workspace MUST FAIL (must transfer/remove members first)
  await assertFails(aliceDb.collection("workspaces").doc(wsShared).delete());

  // 4. Direct deletion of a sole-member owned workspace by its owner SUCCEEDS
  await assertSucceeds(bobDb.collection("workspaces").doc(wsBob).delete());

  // 5. fcmTokens: owner can read own tokens, outsider CANNOT read Alice's tokens, neither can write/delete
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("fcmTokens").doc("tok_hash_alice").get()
  );
  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).collection("fcmTokens").doc("tok_hash_alice").get()
  );
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("fcmTokens").doc("tok_hash_alice").delete()
  );
});

// =========================================================================
// 10. PHASE 13: SERVER-CONTROLLED ATTACHMENTS & WORKSPACE INVITATIONS
// =========================================================================

test("Phase 13: Enforces server-only writes and RBAC-scoped reads for attachments and workspaceInvitations", async () => {
  const wsId = "ws_phase13_sec_01";
  await seedMultiRoleWorkspace(wsId);
  const ts = pastDate(5000);

  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore();
    await db
      .collection("workspaces")
      .doc(wsId)
      .collection("attachments")
      .doc("att_ws_1")
      .set({
        attachmentId: "att_ws_1",
        workspaceId: wsId,
        objectPath: `workspaces/${wsId}/receipts/att_ws_1_abcd.jpg`,
        status: "CONFIRMED",
        createdAt: ts,
      });
    await db
      .collection("users")
      .doc(ALICE_UID)
      .collection("attachments")
      .doc("att_user_1")
      .set({
        attachmentId: "att_user_1",
        ownerUid: ALICE_UID,
        objectPath: `users/${ALICE_UID}/profile/att_user_1_efgh.jpg`,
        status: "CONFIRMED",
        createdAt: ts,
      });
    await db.collection("workspaceInvitations").doc("inv_p13_1").set({
      invitationId: "inv_p13_1",
      workspaceId: wsId,
      role: "MEMBER",
      status: "PENDING",
      targetEmailMasked: "ne***@example.com",
      createdAt: ts,
    });
  });

  const ownerDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const adminDb = testEnv.authenticatedContext(ADMIN_UID).firestore();
  const memberDb = testEnv.authenticatedContext(MEMBER_UID).firestore();
  const viewerDb = testEnv.authenticatedContext(VIEWER_UID).firestore();
  const outsiderDb = testEnv.authenticatedContext(BOB_UID).firestore();

  // Workspace attachments: active members (including VIEWER) can read; outsider & ALL client writes denied
  await assertSucceeds(
    viewerDb.collection("workspaces").doc(wsId).collection("attachments").doc("att_ws_1").get()
  );
  await assertFails(
    outsiderDb.collection("workspaces").doc(wsId).collection("attachments").doc("att_ws_1").get()
  );
  await assertFails(
    ownerDb.collection("workspaces").doc(wsId).collection("attachments").doc("att_spoof").set({
      attachmentId: "att_spoof",
      status: "CONFIRMED",
    })
  );
  await assertFails(
    ownerDb.collection("workspaces").doc(wsId).collection("attachments").doc("att_ws_1").delete()
  );

  // User attachments: owner can read; outsider & client writes denied
  await assertSucceeds(
    ownerDb.collection("users").doc(ALICE_UID).collection("attachments").doc("att_user_1").get()
  );
  await assertFails(
    outsiderDb.collection("users").doc(ALICE_UID).collection("attachments").doc("att_user_1").get()
  );
  await assertFails(
    ownerDb.collection("users").doc(ALICE_UID).collection("attachments").doc("att_u_spoof").set({
      attachmentId: "att_u_spoof",
      status: "CONFIRMED",
    })
  );

  // Workspace invitations: OWNER & ADMIN can read; MEMBER/VIEWER/outsider denied; ALL client writes denied
  await assertSucceeds(ownerDb.collection("workspaceInvitations").doc("inv_p13_1").get());
  await assertSucceeds(adminDb.collection("workspaceInvitations").doc("inv_p13_1").get());
  await assertFails(memberDb.collection("workspaceInvitations").doc("inv_p13_1").get());
  await assertFails(viewerDb.collection("workspaceInvitations").doc("inv_p13_1").get());
  await assertFails(outsiderDb.collection("workspaceInvitations").doc("inv_p13_1").get());
  await assertFails(
    ownerDb.collection("workspaceInvitations").doc("inv_spoof").set({
      invitationId: "inv_spoof",
      workspaceId: wsId,
      role: "OWNER",
      status: "PENDING",
    })
  );
  await assertFails(
    ownerDb.collection("workspaceInvitations").doc("inv_p13_1").update({ status: "ACCEPTED" })
  );
});

// =========================================================================
// 11. PHASE 14: ADVERSARIAL RULES HARDENING (REVOKED MEMBER, SETTINGS MAP, INVITE LOCKS)
// =========================================================================

test("Phase 14: Denies revoked member workspace reads, rejects unknown notificationSettings map keys, and locks workspaceInvitationLocks", async () => {
  const wsId = "ws_p14_revoked_audit";
  const revokedUid = "revoked_user_p14";
  const ts = pastDate(5000);

  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore();
    await db.collection("workspaces").doc(wsId).set({
      name: "Shared Family Ledger",
      type: "FAMILY",
      ownerId: ALICE_UID,
      currency: "INR",
      memberUids: [ALICE_UID, revokedUid],
      revision: 1,
      createdAt: ts,
      updatedAt: ts,
    });
    await db.collection("memberships").doc(`${wsId}_${ALICE_UID}`).set({
      workspaceId: wsId,
      userId: ALICE_UID,
      role: "OWNER",
      status: "ACTIVE",
      joinedAt: ts,
      updatedAt: ts,
    });
    await db.collection("memberships").doc(`${wsId}_${revokedUid}`).set({
      workspaceId: wsId,
      userId: revokedUid,
      role: "MEMBER",
      status: "REVOKED",
      joinedAt: ts,
      updatedAt: ts,
    });
    await db.collection("workspaces").doc(wsId).collection("accounts").doc("acc_p14_1").set({
      workspaceId: wsId,
      createdByUid: ALICE_UID,
      memberUids: [ALICE_UID, revokedUid],
      name: "Family Bank",
      accountType: "BANK",
      currency: "INR",
      balanceMinor: 50000,
      openingBalanceMinor: 50000,
      revision: 1,
      createdAt: ts,
      updatedAt: ts,
    });
    await db.collection("workspaceInvitationLocks").doc("lock_abc_123").set({
      workspaceId: wsId,
      invitationId: "inv_1",
      createdAt: ts,
    });
  });

  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const revokedDb = testEnv.authenticatedContext(revokedUid).firestore();

  // Active owner can get & list workspace cleanly
  await assertSucceeds(aliceDb.collection("workspaces").doc(wsId).get());
  await assertSucceeds(
    aliceDb.collection("workspaces").where("memberUids", "array-contains", ALICE_UID).get()
  );

  // Revoked member MUST be denied workspace get, workspace update, and subcollection get & list even if stale memberUids contains their UID
  await assertFails(revokedDb.collection("workspaces").doc(wsId).get());
  await assertFails(
    revokedDb.collection("workspaces").doc(wsId).update({
      name: "Hijacked",
      revision: 2,
      updatedAt: pastDate(1000),
    })
  );
  await assertFails(
    revokedDb.collection("workspaces").doc(wsId).collection("accounts").doc("acc_p14_1").get()
  );
  await assertFails(
    revokedDb
      .collection("workspaces")
      .doc(wsId)
      .collection("accounts")
      .where("memberUids", "array-contains", revokedUid)
      .get()
  );

  // notificationSettings rejects arbitrary/unknown keys in categoryEnabled
  await assertFails(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("notificationSettings")
      .doc("default")
      .set({
        userId: ALICE_UID,
        categoryEnabled: {
          notif_bill_due: true,
          injected_arbitrary_key: true,
        },
        quietHoursEnabled: false,
        quietHoursStart: "22:00",
        quietHoursEnd: "07:00",
        timeZone: "Asia/Kolkata",
        hideSensitiveAmountsOnLockScreen: true,
        promotionalOptIn: false,
        updatedAt: ts,
      })
  );

  // Valid notificationSettings category keys succeed
  await assertSucceeds(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("notificationSettings")
      .doc("default")
      .set({
        userId: ALICE_UID,
        categoryEnabled: {
          notif_bill_due: true,
          notif_security: true,
        },
        quietHoursEnabled: false,
        quietHoursStart: "22:00",
        quietHoursEnd: "07:00",
        timeZone: "Asia/Kolkata",
        hideSensitiveAmountsOnLockScreen: true,
        promotionalOptIn: false,
        updatedAt: ts,
      })
  );

  // workspaceInvitationLocks denies all client reads and writes
  await assertFails(aliceDb.collection("workspaceInvitationLocks").doc("lock_abc_123").get());
  await assertFails(
    aliceDb.collection("workspaceInvitationLocks").doc("lock_spoof").set({
      workspaceId: wsId,
      invitationId: "inv_spoof",
    })
  );
  await assertFails(aliceDb.collection("workspaceInvitationLocks").doc("lock_abc_123").delete());
});

// =========================================================================
// 11. PHASE 17: NEGATIVE SECURITY RULES VERIFICATION (REVOKED, VIEWER, SERVER-ONLY)
// =========================================================================
test("Phase 17 Negative Rules: revoked member and VIEWER blocked from financial subcollection writes; all server-only collections deny client access", async () => {
  const wsId = "ws_p17_neg_rules";
  const viewerUid = "viewer_p17_uid";
  const revokedUid = "revoked_p17_uid";
  const ts = pastDate(5000);

  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore();
    await db.collection("workspaces").doc(wsId).set({
      name: "P17 Negative Security Space",
      type: "BUSINESS",
      ownerId: ALICE_UID,
      memberUids: [ALICE_UID, viewerUid, revokedUid],
      currency: "INR",
      revision: 1,
      createdAt: ts,
      updatedAt: ts,
    });
    await db.collection("memberships").doc(`${wsId}_${ALICE_UID}`).set({
      workspaceId: wsId,
      userId: ALICE_UID,
      role: "OWNER",
      status: "ACTIVE",
      createdAt: ts,
      updatedAt: ts,
    });
    await db.collection("memberships").doc(`${wsId}_${viewerUid}`).set({
      workspaceId: wsId,
      userId: viewerUid,
      role: "VIEWER",
      status: "ACTIVE",
      createdAt: ts,
      updatedAt: ts,
    });
    await db.collection("memberships").doc(`${wsId}_${revokedUid}`).set({
      workspaceId: wsId,
      userId: revokedUid,
      role: "MEMBER",
      status: "REVOKED",
      createdAt: ts,
      updatedAt: ts,
    });
  });

  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const viewerDb = testEnv.authenticatedContext(viewerUid).firestore();
  const revokedDb = testEnv.authenticatedContext(revokedUid).firestore();

  // Revoked member & VIEWER cannot write transactions, khataEntries, invoices, or budgets
  for (const [label, db, actorUid] of [
    ["VIEWER", viewerDb, viewerUid],
    ["REVOKED", revokedDb, revokedUid],
  ]) {
    await assertFails(
      db.collection("workspaces").doc(wsId).collection("transactions").doc(`tx_denied_${label}`).set({
        workspaceId: wsId,
        createdByUid: actorUid,
        memberUids: [ALICE_UID, viewerUid, revokedUid],
        kind: "EXPENSE",
        title: "Unauthorized Tx",
        category: "Groceries",
        accountId: "acc_1",
        amountMinor: 5000,
        currency: "INR",
        reportingInrMinor: 5000,
        dateEpochMs: Date.now(),
        recurring: false,
        idempotencyKey: "idem_denied_tx_1234",
        revision: 1,
        createdAt: ts,
        updatedAt: ts,
      })
    );
    await assertFails(
      db.collection("workspaces").doc(wsId).collection("khataEntries").doc(`kh_denied_${label}`).set({
        workspaceId: wsId,
        createdByUid: actorUid,
        memberUids: [ALICE_UID, viewerUid, revokedUid],
        contactId: "ct_1",
        direction: "GIVEN",
        amountMinor: 10000,
        currency: "INR",
        dateEpochMs: Date.now(),
        settled: false,
        idempotencyKey: "idem_denied_kh_1234",
        revision: 1,
        createdAt: ts,
        updatedAt: ts,
      })
    );
    await assertFails(
      db.collection("workspaces").doc(wsId).collection("invoices").doc(`inv_denied_${label}`).set({
        workspaceId: wsId,
        createdByUid: actorUid,
        memberUids: [ALICE_UID, viewerUid, revokedUid],
        invoiceNumber: "INV-DENIED",
        customerName: "Test",
        subtotalMinor: 10000,
        gstPercent: 18,
        gstMinor: 1800,
        totalMinor: 11800,
        currency: "INR",
        status: "DRAFT",
        idempotencyKey: "idem_denied_inv_1234",
        revision: 1,
        createdAt: ts,
        updatedAt: ts,
      })
    );
    await assertFails(
      db.collection("workspaces").doc(wsId).collection("budgets").doc(`bud_denied_${label}`).set({
        workspaceId: wsId,
        createdByUid: actorUid,
        memberUids: [ALICE_UID, viewerUid, revokedUid],
        category: "Groceries",
        limitMinor: 50000,
        currency: "INR",
        period: "MONTHLY",
        idempotencyKey: "idem_denied_bud_1234",
        revision: 1,
        createdAt: ts,
        updatedAt: ts,
      })
    );
  }

  // Client cannot write attachments directly in user or workspace scope
  await assertFails(
    aliceDb.collection("workspaces").doc(wsId).collection("attachments").doc("att_spoof").set({
      attachmentId: "att_spoof",
      status: "CONFIRMED",
      objectPath: `workspaces/${wsId}/receipts/att_spoof.jpg`,
    })
  );
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("attachments").doc("att_user_spoof").set({
      attachmentId: "att_user_spoof",
      status: "CONFIRMED",
      objectPath: `users/${ALICE_UID}/avatars/att_user_spoof.png`,
    })
  );

  // Server-managed collections strictly deny client reads & writes
  for (const col of ["systemIdempotency", "rateLimits", "deletionAuditLogs", "workspaceInvitationLocks"]) {
    await assertFails(aliceDb.collection(col).doc("doc_probe").get());
    await assertFails(aliceDb.collection(col).limit(5).get());
    await assertFails(aliceDb.collection(col).doc("doc_probe").set({ spoof: true }));
  }

  // Client cannot directly mutate deviceRegistryState, devices, fcmTokens, or deletionRequests
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("deviceRegistryState").doc("state").set({ activeCount: 0 })
  );
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("devices").doc("dev_spoof_123456").set({ status: "ACTIVE" })
  );
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("fcmTokens").doc("tok_spoof_123456").set({ active: true })
  );
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("deletionRequests").doc("del_spoof").set({ status: "COMPLETED" })
  );
});

// =========================================================================
// PHASE 19: CROSS-DEVICE USER UI PREFERENCE SYNC VALIDATION
// =========================================================================

test("Phase 19: owner can sync validated optional UI preferences on users/{uid}, invalid values or extra keys are rejected", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const ts = pastDate(5000);

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).set({
      uid: ALICE_UID,
      displayName: "Alice Finora",
      email: "alice@example.com",
      preferredCurrency: "INR",
      preferredLanguage: "en",
      themePreference: "dark",
      themeFamily: "obsidian_gold",
      reducedMotion: false,
      soundEffectsEnabled: true,
      soundVolume: 0.75,
      hapticFeedbackEnabled: true,
      hideBalanceOnDashboard: true,
      activeWorkspaceType: "personal",
      preferencesUpdatedAtMs: Date.now(),
      accountStatus: "ACTIVE",
      onboardingCompleted: true,
      createdAt: ts,
      updatedAt: ts,
    })
  );

  // Valid partial update of privacy & theme preference succeeds
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).update({
      hideBalanceOnDashboard: false,
      themeFamily: "emerald_prestige",
      soundVolume: 0.5,
      preferencesUpdatedAtMs: Date.now(),
      updatedAt: pastDate(1000),
    })
  );

  // Invalid soundVolume (> 1.0) MUST fail
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      soundVolume: 1.5,
      updatedAt: pastDate(500),
    })
  );

  // Invalid activeWorkspaceType MUST fail
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      activeWorkspaceType: "ADMIN_OVERRIDE",
      updatedAt: pastDate(500),
    })
  );

  // Unknown/extra key MUST fail
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      injectedSecretField: true,
      updatedAt: pastDate(500),
    })
  );

  // Outsider Bob CANNOT read or mutate Alice's synced preferences
  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).update({
      hideBalanceOnDashboard: false,
      updatedAt: pastDate(500),
    })
  );

  // French (fr) & Arabic (ar) language preferences succeed for owner
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).update({
      preferredLanguage: "fr",
      updatedAt: pastDate(400),
    })
  );
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).update({
      preferredLanguage: "ar",
      updatedAt: pastDate(300),
    })
  );
});

test("Recurring payments subcollection enforces workspace membership and field validation", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const ts = pastDate(5000);
  const wsId = "ws_rec_1";

  const batch = aliceDb.batch();
  batch.set(aliceDb.collection("workspaces").doc(wsId), {
    name: "Personal",
    type: "PERSONAL",
    ownerId: ALICE_UID,
    memberUids: [ALICE_UID],
    currency: "INR",
    revision: 1,
    createdAt: ts,
    updatedAt: ts,
  });
  batch.set(aliceDb.collection("memberships").doc(`${wsId}_${ALICE_UID}`), {
    workspaceId: wsId,
    userId: ALICE_UID,
    role: "OWNER",
    status: "ACTIVE",
    createdAt: ts,
    updatedAt: ts,
  });
  await assertSucceeds(batch.commit());

  const recRef = aliceDb.collection("workspaces").doc(wsId).collection("recurringPayments").doc("rec_1");
  await assertSucceeds(
    recRef.set({
      workspaceId: wsId,
      createdByUid: ALICE_UID,
      memberUids: [ALICE_UID],
      name: "Home Fiber Internet",
      amountMinor: 99900,
      currency: "INR",
      category: "Utilities & Bills",
      frequency: "MONTHLY",
      nextDueEpochMs: Date.now() + 86400000,
      reminderEnabled: true,
      active: true,
      idempotencyKey: "rec_idem_key_001",
      revision: 1,
      createdAt: ts,
      updatedAt: ts,
    })
  );

  // Pause update succeeds with revision bump
  await assertSucceeds(
    recRef.update({
      active: false,
      revision: 2,
      updatedAt: pastDate(1000),
    })
  );

  // Zero/negative amount is rejected
  await assertFails(
    aliceDb.collection("workspaces").doc(wsId).collection("recurringPayments").doc("rec_bad").set({
      workspaceId: wsId,
      createdByUid: ALICE_UID,
      memberUids: [ALICE_UID],
      name: "Invalid",
      amountMinor: 0,
      currency: "INR",
      category: "Subscriptions",
      frequency: "MONTHLY",
      nextDueEpochMs: Date.now() + 86400000,
      reminderEnabled: true,
      active: true,
      idempotencyKey: "rec_idem_key_bad",
      revision: 1,
      createdAt: ts,
      updatedAt: ts,
    })
  );

  // Outsider Bob is denied read/write
  await assertFails(
    bobDb.collection("workspaces").doc(wsId).collection("recurringPayments").doc("rec_1").get()
  );
});

test("Phase 2: SavingsGoal extensions, SavingsContribution, FinancialReminder & recurring tx occurrence keys enforce zero-trust RBAC and schemas", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const charlieDb = testEnv.authenticatedContext(VIEWER_UID).firestore();
  const ts = pastDate(5000);
  const wsId = "ws_phase2_sec_1";

  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore();
    await db.collection("workspaces").doc(wsId).set({
      name: "Phase 2 Shared",
      type: "FAMILY",
      ownerId: ALICE_UID,
      memberUids: [ALICE_UID, VIEWER_UID],
      currency: "INR",
      revision: 1,
      createdAt: ts,
      updatedAt: ts,
    });
    await db.collection("memberships").doc(`${wsId}_${ALICE_UID}`).set({
      workspaceId: wsId,
      userId: ALICE_UID,
      role: "OWNER",
      status: "ACTIVE",
      createdAt: ts,
      updatedAt: ts,
    });
    await db.collection("memberships").doc(`${wsId}_${VIEWER_UID}`).set({
      workspaceId: wsId,
      userId: VIEWER_UID,
      role: "VIEWER",
      status: "ACTIVE",
      createdAt: ts,
      updatedAt: ts,
    });
    await db.collection("workspaces").doc(wsId).collection("accounts").doc("acc_hdfc").set({
      workspaceId: wsId,
      createdByUid: ALICE_UID,
      memberUids: [ALICE_UID, VIEWER_UID],
      name: "HDFC Savings",
      accountType: "BANK",
      currency: "INR",
      balanceMinor: 10000000,
      openingBalanceMinor: 10000000,
      revision: 1,
      createdAt: ts,
      updatedAt: ts,
    });
  });

  // 1. Extended SavingsGoal with category, description, status, targetDateEpochMs, createdEpochMs succeeds
  const goalRef = aliceDb.collection("workspaces").doc(wsId).collection("savingsGoals").doc("goal_p2_1");
  await assertSucceeds(
    goalRef.set({
      workspaceId: wsId,
      createdByUid: ALICE_UID,
      memberUids: [ALICE_UID, VIEWER_UID],
      name: "Emergency Buffer",
      targetMinor: 10000000,
      savedMinor: 2500000,
      currency: "INR",
      targetDateLabel: "2027-06-30",
      targetDateEpochMs: Date.now() + 86400000 * 180,
      description: "Six months household buffer",
      category: "Emergency Fund",
      status: "ACTIVE",
      createdEpochMs: Date.now() - 10000,
      idempotencyKey: "goal_idem_p2_1",
      revision: 1,
      createdAt: ts,
      updatedAt: ts,
    })
  );

  // Pause & archive status update succeeds
  await assertSucceeds(
    goalRef.update({
      status: "PAUSED",
      revision: 2,
      updatedAt: pastDate(1000),
    })
  );

  // Viewer Charlie cannot mutate or create goal
  await assertFails(
    charlieDb.collection("workspaces").doc(wsId).collection("savingsGoals").doc("goal_p2_1").update({
      status: "ACTIVE",
      revision: 3,
      updatedAt: pastDate(500),
    })
  );

  // 2. SavingsContribution create by owner succeeds; zero amount & viewer write fail
  const contribRef = aliceDb.collection("workspaces").doc(wsId).collection("savingsContributions").doc("sc_p2_1");
  await assertSucceeds(
    contribRef.set({
      workspaceId: wsId,
      createdByUid: ALICE_UID,
      memberUids: [ALICE_UID, VIEWER_UID],
      goalId: "goal_p2_1",
      amountMinor: 500000,
      currency: "INR",
      fundingMode: "ACCOUNT_TRANSFER",
      sourceAccountId: "acc_hdfc",
      dateEpochMs: Date.now() - 2000,
      note: "Monthly salary allocation",
      isInitialContribution: false,
      idempotencyKey: "sc_idem_p2_1",
      revision: 1,
      createdAt: ts,
      updatedAt: ts,
    })
  );
  await assertFails(
    aliceDb.collection("workspaces").doc(wsId).collection("savingsContributions").doc("sc_bad_zero").set({
      workspaceId: wsId,
      createdByUid: ALICE_UID,
      memberUids: [ALICE_UID, VIEWER_UID],
      goalId: "goal_p2_1",
      amountMinor: 0,
      currency: "INR",
      fundingMode: "MANUAL",
      dateEpochMs: Date.now() - 2000,
      isInitialContribution: false,
      idempotencyKey: "sc_idem_bad",
      revision: 1,
      createdAt: ts,
      updatedAt: ts,
    })
  );
  await assertFails(
    bobDb.collection("workspaces").doc(wsId).collection("savingsContributions").doc("sc_p2_1").get()
  );

  // 3. FinancialReminder create/update/delete succeeds for owner, fails for outsider & viewer
  const remRef = aliceDb.collection("workspaces").doc(wsId).collection("financialReminders").doc("rem_p2_1");
  await assertSucceeds(
    remRef.set({
      workspaceId: wsId,
      createdByUid: ALICE_UID,
      memberUids: [ALICE_UID, VIEWER_UID],
      title: "Quarterly Advance Tax",
      notes: "Pay advance tax installment",
      dueEpochMs: Date.now() + 86400000 * 7,
      leadMinutes: 1440,
      enabled: true,
      completed: false,
      idempotencyKey: "rem_idem_p2_1",
      revision: 1,
      createdAt: ts,
      updatedAt: ts,
    })
  );
  await assertSucceeds(
    remRef.update({
      completed: true,
      revision: 2,
      updatedAt: pastDate(1000),
    })
  );
  await assertFails(
    charlieDb.collection("workspaces").doc(wsId).collection("financialReminders").doc("rem_charlie").set({
      workspaceId: wsId,
      createdByUid: VIEWER_UID,
      memberUids: [ALICE_UID, VIEWER_UID],
      title: "Viewer Cannot Write",
      dueEpochMs: Date.now() + 86400000,
      leadMinutes: 60,
      enabled: true,
      completed: false,
      idempotencyKey: "rem_idem_charlie",
      revision: 1,
      createdAt: ts,
      updatedAt: ts,
    })
  );
  await assertFails(
    bobDb.collection("workspaces").doc(wsId).collection("financialReminders").doc("rem_p2_1").get()
  );
  await assertSucceeds(remRef.delete());

  // 4. Transaction with recurringPaymentId & recurringOccurrenceKey succeeds
  await assertSucceeds(
    aliceDb.collection("workspaces").doc(wsId).collection("transactions").doc("tx_rec_occ_1").set({
      workspaceId: wsId,
      createdByUid: ALICE_UID,
      memberUids: [ALICE_UID, VIEWER_UID],
      kind: "EXPENSE",
      title: "Home Fiber Internet",
      category: "Utilities & Bills",
      accountId: "acc_hdfc",
      amountMinor: 99900,
      currency: "INR",
      reportingInrMinor: 99900,
      fxRateToInrMicros: 1000000,
      dateEpochMs: Date.now() - 1000,
      recurring: true,
      recurringPaymentId: "rec_1",
      recurringOccurrenceKey: "rec_1_20261205",
      idempotencyKey: "tx_rec_occ_key_1",
      revision: 1,
      createdAt: ts,
      updatedAt: ts,
    })
  );
});

// =========================================================================
// 19. PHASE 3: FAMILY WORKSPACE 2.0, BUSINESS FINANCE 2.0 & INTERNATIONAL RULES
// =========================================================================

test("Phase 3: Business extended profile is Owner-only editable and rejects invalid defaults", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const memberDb = testEnv.authenticatedContext(MEMBER_UID).firestore();
  const ts = pastDate(10000);
  const wsId = "ws_biz_p3_profile";

  const batch = aliceDb.batch();
  batch.set(aliceDb.collection("workspaces").doc(wsId), {
    name: "Noor Trading LLC",
    type: "BUSINESS",
    ownerId: ALICE_UID,
    memberUids: [ALICE_UID],
    currency: "AED",
    businessType: "Wholesale",
    countryCode: "AE",
    timeZoneId: "Asia/Dubai",
    dateFormatPattern: "dd/MM/yyyy",
    businessAddress: "Dubai Marina Tower 2",
    taxRegistrationNumber: "TRN100456789012345",
    taxSystemLabel: "VAT",
    defaultTaxPercent: 5,
    revision: 1,
    createdAt: ts,
    updatedAt: ts,
  });
  batch.set(aliceDb.collection("memberships").doc(`${wsId}_${ALICE_UID}`), {
    workspaceId: wsId,
    userId: ALICE_UID,
    role: "OWNER",
    status: "ACTIVE",
    memberDisplayName: "Alice Owner",
    createdAt: ts,
    updatedAt: ts,
  });
  await assertSucceeds(batch.commit());

  // Invite & register MEMBER_UID via Owner + update workspace memberUids via testEnv.withSecurityRulesDisabled for membership setup
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const adminFs = ctx.firestore();
    await adminFs.collection("workspaces").doc(wsId).update({
      memberUids: [ALICE_UID, MEMBER_UID],
    });
    await adminFs.collection("memberships").doc(`${wsId}_${MEMBER_UID}`).set({
      workspaceId: wsId,
      userId: MEMBER_UID,
      role: "MEMBER",
      status: "ACTIVE",
      memberDisplayName: "Dave Staff",
      createdAt: ts,
      updatedAt: ts,
    });
  });

  // Owner can update business tax & regional metadata
  await assertSucceeds(
    aliceDb.collection("workspaces").doc(wsId).update({
      name: "Noor Global Trading LLC",
      currency: "SAR",
      countryCode: "SA",
      timeZoneId: "Asia/Riyadh",
      dateFormatPattern: "dd/MM/yyyy",
      taxSystemLabel: "VAT",
      defaultTaxPercent: 15,
      revision: 2,
      updatedAt: pastDate(2000),
    })
  );

  // Member cannot modify business workspace settings
  await assertFails(
    memberDb.collection("workspaces").doc(wsId).update({
      name: "Hijacked Business",
      revision: 3,
      updatedAt: pastDate(1000),
    })
  );

  // Reject out-of-range tax percent
  await assertFails(
    aliceDb.collection("workspaces").doc(wsId).update({
      defaultTaxPercent: 150,
      revision: 3,
      updatedAt: pastDate(1000),
    })
  );
});

test("Phase 3: Family member role changes (Owner-only, non-OWNER targets) and member removal RBAC", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const adminDb = testEnv.authenticatedContext(ADMIN_UID).firestore();
  const memberDb = testEnv.authenticatedContext(MEMBER_UID).firestore();
  const ts = pastDate(10000);
  const wsId = "ws_fam_p3_rbac";

  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const adminFs = ctx.firestore();
    await adminFs.collection("workspaces").doc(wsId).set({
      name: "Sharma Household",
      type: "FAMILY",
      ownerId: ALICE_UID,
      memberUids: [ALICE_UID, ADMIN_UID, MEMBER_UID, VIEWER_UID],
      currency: "INR",
      revision: 1,
      createdAt: ts,
      updatedAt: ts,
    });
    await adminFs.collection("memberships").doc(`${wsId}_${ALICE_UID}`).set({
      workspaceId: wsId, userId: ALICE_UID, role: "OWNER", status: "ACTIVE", memberDisplayName: "Alice", createdAt: ts, updatedAt: ts,
    });
    await adminFs.collection("memberships").doc(`${wsId}_${ADMIN_UID}`).set({
      workspaceId: wsId, userId: ADMIN_UID, role: "ADMIN", status: "ACTIVE", memberDisplayName: "Carol", createdAt: ts, updatedAt: ts,
    });
    await adminFs.collection("memberships").doc(`${wsId}_${MEMBER_UID}`).set({
      workspaceId: wsId, userId: MEMBER_UID, role: "MEMBER", status: "ACTIVE", memberDisplayName: "Dave", createdAt: ts, updatedAt: ts,
    });
    await adminFs.collection("memberships").doc(`${wsId}_${VIEWER_UID}`).set({
      workspaceId: wsId, userId: VIEWER_UID, role: "VIEWER", status: "ACTIVE", memberDisplayName: "Eve", createdAt: ts, updatedAt: ts,
    });
  });

  // Owner can promote MEMBER -> ADMIN
  await assertSucceeds(
    aliceDb.collection("memberships").doc(`${wsId}_${MEMBER_UID}`).update({
      role: "ADMIN",
      updatedAt: pastDate(3000),
    })
  );

  // Owner CANNOT promote anyone to OWNER
  await assertFails(
    aliceDb.collection("memberships").doc(`${wsId}_${MEMBER_UID}`).update({
      role: "OWNER",
      updatedAt: pastDate(2500),
    })
  );

  // Admin & Member CANNOT change roles
  await assertFails(
    adminDb.collection("memberships").doc(`${wsId}_${VIEWER_UID}`).update({
      role: "MEMBER",
      updatedAt: pastDate(2000),
    })
  );
  await assertFails(
    memberDb.collection("memberships").doc(`${wsId}_${VIEWER_UID}`).update({
      role: "MEMBER",
      updatedAt: pastDate(1500),
    })
  );

  // Admin CANNOT delete memberships directly
  await assertFails(adminDb.collection("memberships").doc(`${wsId}_${VIEWER_UID}`).delete());

  // Owner CAN remove VIEWER membership and prune memberUids on workspace
  await assertSucceeds(aliceDb.collection("memberships").doc(`${wsId}_${VIEWER_UID}`).delete());
  await assertSucceeds(
    aliceDb.collection("workspaces").doc(wsId).update({
      memberUids: [ALICE_UID, ADMIN_UID, MEMBER_UID],
      revision: 2,
      updatedAt: pastDate(1000),
    })
  );
});

test("Phase 3: Extended Budgets 2.0 (custom name, status, date window), Business Transactions, and Receivables/Payables", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const memberDb = testEnv.authenticatedContext(MEMBER_UID).firestore();
  const viewerDb = testEnv.authenticatedContext(VIEWER_UID).firestore();
  const ts = pastDate(10000);
  const wsId = "ws_biz_p3_ledgers";

  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const adminFs = ctx.firestore();
    await adminFs.collection("workspaces").doc(wsId).set({
      name: "Kansai Supplies Co.",
      type: "BUSINESS",
      ownerId: ALICE_UID,
      memberUids: [ALICE_UID, MEMBER_UID, VIEWER_UID],
      currency: "JPY",
      revision: 1,
      createdAt: ts,
      updatedAt: ts,
    });
    await adminFs.collection("memberships").doc(`${wsId}_${ALICE_UID}`).set({
      workspaceId: wsId, userId: ALICE_UID, role: "OWNER", status: "ACTIVE", createdAt: ts, updatedAt: ts,
    });
    await adminFs.collection("memberships").doc(`${wsId}_${MEMBER_UID}`).set({
      workspaceId: wsId, userId: MEMBER_UID, role: "MEMBER", status: "ACTIVE", createdAt: ts, updatedAt: ts,
    });
    await adminFs.collection("memberships").doc(`${wsId}_${VIEWER_UID}`).set({
      workspaceId: wsId, userId: VIEWER_UID, role: "VIEWER", status: "ACTIVE", createdAt: ts, updatedAt: ts,
    });
    await adminFs.collection("workspaces").doc(wsId).collection("accounts").doc("acc_biz_bank").set({
      workspaceId: wsId,
      createdByUid: ALICE_UID,
      memberUids: [ALICE_UID, MEMBER_UID, VIEWER_UID],
      name: "Operating Bank",
      accountType: "BANK",
      currency: "JPY",
      balanceMinor: 500000,
      openingBalanceMinor: 500000,
      revision: 1,
      createdAt: ts,
      updatedAt: ts,
    });
  });

  // 1. Extended Budget 2.0 create & pause/archive + reject inverted date window
  const startMs = Date.now() - 86400000 * 5;
  const endMs = Date.now() + 86400000 * 25;
  const budgetRef = aliceDb.collection("workspaces").doc(wsId).collection("budgets").doc("bdg_p3_q4");
  await assertSucceeds(
    budgetRef.set({
      workspaceId: wsId,
      createdByUid: ALICE_UID,
      memberUids: [ALICE_UID, MEMBER_UID, VIEWER_UID],
      name: "Q4 Logistics Cap",
      category: "Logistics",
      limitMinor: 120000,
      currency: "JPY",
      period: "MONTHLY",
      status: "ACTIVE",
      startDateEpochMs: startMs,
      endDateEpochMs: endMs,
      notes: "Includes freight and courier charges",
      revision: 1,
      createdAt: ts,
      updatedAt: ts,
    })
  );
  await assertSucceeds(
    budgetRef.update({
      status: "PAUSED",
      notes: "Paused temporarily",
      revision: 2,
      updatedAt: pastDate(1000),
    })
  );
  await assertFails(
    aliceDb.collection("workspaces").doc(wsId).collection("budgets").doc("bdg_p3_bad_dates").set({
      workspaceId: wsId,
      createdByUid: ALICE_UID,
      memberUids: [ALICE_UID, MEMBER_UID, VIEWER_UID],
      name: "Invalid Window",
      category: "Logistics",
      limitMinor: 10000,
      currency: "JPY",
      period: "MONTHLY",
      status: "ACTIVE",
      startDateEpochMs: endMs,
      endDateEpochMs: startMs,
      revision: 1,
      createdAt: ts,
      updatedAt: ts,
    })
  );

  // 2. Extended Business Transaction create + paymentStatus toggle by Member; invalid paymentMethod & Viewer denied
  const txRef = memberDb.collection("workspaces").doc(wsId).collection("transactions").doc("tx_p3_sale_1");
  await assertSucceeds(
    txRef.set({
      workspaceId: wsId,
      createdByUid: MEMBER_UID,
      memberUids: [ALICE_UID, MEMBER_UID, VIEWER_UID],
      kind: "INCOME",
      title: "Wholesale Order #410",
      category: "Sales Revenue",
      accountId: "acc_biz_bank",
      amountMinor: 55000,
      currency: "JPY",
      reportingInrMinor: 3100000,
      fxRateToInrMicros: 560000,
      dateEpochMs: Date.now() - 3600000,
      recurring: false,
      paymentStatus: "PENDING",
      paymentMethod: "BANK_TRANSFER",
      partyContactId: "contact_osaka_1",
      partyName: "Osaka Retail",
      taxPercent: 10,
      taxMinor: 5000,
      taxInclusive: true,
      idempotencyKey: "tx_p3_sale_idem_1",
      revision: 1,
      createdAt: ts,
      updatedAt: ts,
    })
  );

  await assertSucceeds(
    memberDb.collection("workspaces").doc(wsId).collection("transactions").doc("tx_p3_sale_1").update({
      paymentStatus: "PAID",
      revision: 2,
      updatedAt: pastDate(1000),
    })
  );

  await assertFails(
    viewerDb.collection("workspaces").doc(wsId).collection("transactions").doc("tx_p3_sale_1").update({
      paymentStatus: "PENDING",
      revision: 3,
      updatedAt: pastDate(500),
    })
  );

  await assertFails(
    memberDb.collection("workspaces").doc(wsId).collection("transactions").doc("tx_p3_bad_method").set({
      workspaceId: wsId,
      createdByUid: MEMBER_UID,
      memberUids: [ALICE_UID, MEMBER_UID, VIEWER_UID],
      kind: "EXPENSE",
      title: "Invalid Method Entry",
      category: "Supplies",
      accountId: "acc_biz_bank",
      amountMinor: 1000,
      currency: "JPY",
      reportingInrMinor: 56000,
      fxRateToInrMicros: 560000,
      dateEpochMs: Date.now() - 1000,
      paymentStatus: "PAID",
      paymentMethod: "DIGITAL_WALLET",
      idempotencyKey: "tx_p3_bad_method_key",
      revision: 1,
      createdAt: ts,
      updatedAt: ts,
    })
  );

  // 3. RECEIVABLE & PAYABLE commercial dues with partial settlement & overpayment guard
  const recRef = aliceDb.collection("workspaces").doc(wsId).collection("debts").doc("rec_p3_1");
  await assertSucceeds(
    recRef.set({
      workspaceId: wsId,
      createdByUid: ALICE_UID,
      memberUids: [ALICE_UID, MEMBER_UID, VIEWER_UID],
      title: "Q4 Trade Credit - Osaka Retail",
      recordType: "RECEIVABLE",
      totalMinor: 100000,
      remainingMinor: 100000,
      currency: "JPY",
      status: "ACTIVE",
      contactId: "contact_osaka_1",
      partyName: "Osaka Retail",
      notes: "Net-30 payment terms",
      revision: 1,
      createdAt: ts,
      updatedAt: ts,
    })
  );
  await assertSucceeds(
    recRef.update({
      remainingMinor: 40000,
      lastSettlementIdempotencyKey: "settle_p3_part_1",
      revision: 2,
      updatedAt: pastDate(1000),
    })
  );
  // Reject overpayment or PAID status with remainingMinor > 0
  await assertFails(
    recRef.update({
      remainingMinor: 120000,
      revision: 3,
      updatedAt: pastDate(500),
    })
  );
  await assertFails(
    recRef.update({
      remainingMinor: 40000,
      status: "PAID",
      revision: 3,
      updatedAt: pastDate(500),
    })
  );
});







