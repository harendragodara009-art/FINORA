const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const assert = require("node:assert/strict");
const fs = require("node:fs");

/**
 * FINORA — Phase 20 Cross-Device Data Sync Verification Suite (Firestore Emulator)
 *
 * Architecture:
 * - Spins up TWO completely independent Firebase SDK environments (`envDeviceA` and `envDeviceB`)
 *   against the same local Firestore Emulator instance running the real production `firestore.rules`.
 * - Both Device A and Device B authenticate as the SAME user (`ALICE_UID`), so neither client
 *   shares an in-memory SDK cache — every write/read/listener event crosses the real Firestore
 *   Emulator boundary under full production security rules.
 * - Does NOT claim physical two-phone hardware testing or live cloud production sync.
 */

let envDeviceA;
let envDeviceB;

const PROJECT_ID = process.env.GCP_PROJECT || "harendra-finance-app-c3afc";
const ALICE_UID = "alice_sync_user_001";
const BOB_UID = "bob_isolated_user_002";

const [emulatorHost, emulatorPortStr] = (
  process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085"
).split(":");
const emulatorPort = parseInt(emulatorPortStr, 10);

function pastDate(offsetMs = 5000) {
  return new Date(Date.now() - offsetMs);
}

function waitForSnapshot(queryOrRef, predicate, timeoutMs = 4000) {
  return new Promise((resolve, reject) => {
    let settled = false;
    const timer = setTimeout(() => {
      if (!settled) {
        settled = true;
        unsub();
        reject(new Error(`Timed out after ${timeoutMs}ms waiting for Firestore snapshot predicate`));
      }
    }, timeoutMs);

    const unsub = queryOrRef.onSnapshot(
      (snap) => {
        try {
          if (!settled && predicate(snap)) {
            settled = true;
            clearTimeout(timer);
            unsub();
            resolve(snap);
          }
        } catch (err) {
          if (!settled) {
            settled = true;
            clearTimeout(timer);
            unsub();
            reject(err);
          }
        }
      },
      (err) => {
        if (!settled) {
          settled = true;
          clearTimeout(timer);
          unsub();
          reject(err);
        }
      }
    );
  });
}

async function seedPersonalAndBusinessWorkspaces(deviceA) {
  const ts = pastDate(10_000);
  const personalWsId = `ws_personal_${ALICE_UID}`;
  const businessWsId = `ws_business_${ALICE_UID}`;

  for (const [wsId, name, type] of [
    [personalWsId, "Personal Finances", "PERSONAL"],
    [businessWsId, "Aureva Retail Co.", "BUSINESS"],
  ]) {
    const batch = deviceA.batch();
    batch.set(deviceA.collection("workspaces").doc(wsId), {
      name,
      type,
      ownerId: ALICE_UID,
      currency: "INR",
      memberUids: [ALICE_UID],
      revision: 1,
      createdAt: ts,
      updatedAt: ts,
    });
    batch.set(deviceA.collection("memberships").doc(`${wsId}_${ALICE_UID}`), {
      workspaceId: wsId,
      userId: ALICE_UID,
      role: "OWNER",
      status: "ACTIVE",
      createdAt: ts,
      updatedAt: ts,
    });
    await assertSucceeds(batch.commit());
  }
  return { personalWsId, businessWsId };
}

async function seedAccount(device, wsId, accountId, name = "Primary Bank", balanceMinor = 1000000) {
  const ts = pastDate(5000);
  await assertSucceeds(
    device.collection("workspaces").doc(wsId).collection("accounts").doc(accountId).set({
      workspaceId: wsId,
      createdByUid: ALICE_UID,
      memberUids: [ALICE_UID],
      name,
      accountType: "BANK",
      currency: "INR",
      balanceMinor,
      openingBalanceMinor: balanceMinor,
      revision: 1,
      createdAt: ts,
      updatedAt: ts,
    })
  );
}

before(async () => {
  const rules = fs.readFileSync("./firestore.rules", "utf8");
  envDeviceA = await initializeTestEnvironment({
    projectId: PROJECT_ID,
    firestore: { rules, host: emulatorHost, port: emulatorPort },
  });
  envDeviceB = await initializeTestEnvironment({
    projectId: PROJECT_ID,
    firestore: { rules, host: emulatorHost, port: emulatorPort },
  });
});

after(async () => {
  if (envDeviceA) await envDeviceA.cleanup();
  if (envDeviceB) await envDeviceB.cleanup();
});

beforeEach(async () => {
  if (envDeviceA) await envDeviceA.clearFirestore();
});

// =========================================================================
// 1. DEVICE A CREATES INCOME -> DEVICE B RECEIVES VIA LIVE LISTENER
// =========================================================================

test("Cross-device: Device A creates account + income entry; Device B receives both in real time", async () => {
  const deviceA = envDeviceA.authenticatedContext(ALICE_UID).firestore();
  const deviceB = envDeviceB.authenticatedContext(ALICE_UID).firestore();
  const { personalWsId } = await seedPersonalAndBusinessWorkspaces(deviceA);
  const ts = pastDate(3000);

  const accRefA = deviceA.collection("workspaces").doc(personalWsId).collection("accounts").doc("acc_hdfc_001");
  await assertSucceeds(
    accRefA.set({
      workspaceId: personalWsId,
      createdByUid: ALICE_UID,
      memberUids: [ALICE_UID],
      name: "HDFC Salary",
      accountType: "BANK",
      currency: "INR",
      balanceMinor: 1000000, // ₹10,000.00
      openingBalanceMinor: 1000000,
      revision: 1,
      createdAt: ts,
      updatedAt: ts,
    })
  );

  // Device B attaches live listener BEFORE Device A writes income transaction
  const txQueryB = deviceB
    .collection("workspaces")
    .doc(personalWsId)
    .collection("transactions")
    .where("memberUids", "array-contains", ALICE_UID);

  const waitForIncome = waitForSnapshot(txQueryB, (snap) => snap.docs.some((d) => d.id === "tx_inc_salary_001"));

  const batchA = deviceA.batch();
  batchA.set(
    deviceA.collection("workspaces").doc(personalWsId).collection("transactions").doc("tx_inc_salary_001"),
    {
      workspaceId: personalWsId,
      createdByUid: ALICE_UID,
      memberUids: [ALICE_UID],
      kind: "INCOME",
      title: "Monthly Salary",
      category: "Salary",
      accountId: "acc_hdfc_001",
      amountMinor: 8500000, // ₹85,000.00
      currency: "INR",
      fxRateToInrMicros: 1000000,
      reportingInrMinor: 8500000,
      dateEpochMs: Date.now() - 1000,
      recurring: true,
      idempotencyKey: "inc_salary_001",
      revision: 1,
      createdAt: ts,
      updatedAt: ts,
    }
  );
  batchA.update(accRefA, {
    balanceMinor: 9500000,
    revision: 2,
    updatedAt: pastDate(1000),
  });
  await assertSucceeds(batchA.commit());

  const snapB = await waitForIncome;
  const txDocB = snapB.docs.find((d) => d.id === "tx_inc_salary_001").data();
  assert.equal(txDocB.kind, "INCOME");
  assert.equal(txDocB.title, "Monthly Salary");
  assert.equal(txDocB.amountMinor, 8500000);

  const accSnapB = await deviceB
    .collection("workspaces")
    .doc(personalWsId)
    .collection("accounts")
    .doc("acc_hdfc_001")
    .get();
  assert.equal(accSnapB.data().balanceMinor, 9500000);
  assert.equal(accSnapB.data().revision, 2);
});

// =========================================================================
// 2. DEVICE B CREATES EXPENSE -> DEVICE A RECEIVES IN REAL TIME
// =========================================================================

test("Cross-device: Device B creates expense entry; Device A receives updated ledger and balance", async () => {
  const deviceA = envDeviceA.authenticatedContext(ALICE_UID).firestore();
  const deviceB = envDeviceB.authenticatedContext(ALICE_UID).firestore();
  const { personalWsId } = await seedPersonalAndBusinessWorkspaces(deviceA);
  const ts = pastDate(3000);

  await assertSucceeds(
    deviceA.collection("workspaces").doc(personalWsId).collection("accounts").doc("acc_cash_001").set({
      workspaceId: personalWsId,
      createdByUid: ALICE_UID,
      memberUids: [ALICE_UID],
      name: "Cash Wallet",
      accountType: "CASH",
      currency: "INR",
      balanceMinor: 500000,
      openingBalanceMinor: 500000,
      revision: 1,
      createdAt: ts,
      updatedAt: ts,
    })
  );

  const txQueryA = deviceA
    .collection("workspaces")
    .doc(personalWsId)
    .collection("transactions")
    .where("memberUids", "array-contains", ALICE_UID);

  const waitForExpenseOnA = waitForSnapshot(txQueryA, (snap) => snap.docs.some((d) => d.id === "tx_exp_groceries_001"));

  const batchB = deviceB.batch();
  batchB.set(
    deviceB.collection("workspaces").doc(personalWsId).collection("transactions").doc("tx_exp_groceries_001"),
    {
      workspaceId: personalWsId,
      createdByUid: ALICE_UID,
      memberUids: [ALICE_UID],
      kind: "EXPENSE",
      title: "Organic Groceries",
      category: "Groceries",
      accountId: "acc_cash_001",
      amountMinor: 125000,
      currency: "INR",
      fxRateToInrMicros: 1000000,
      reportingInrMinor: 125000,
      dateEpochMs: Date.now() - 1000,
      recurring: false,
      idempotencyKey: "exp_groceries_001",
      revision: 1,
      createdAt: ts,
      updatedAt: ts,
    }
  );
  batchB.update(
    deviceB.collection("workspaces").doc(personalWsId).collection("accounts").doc("acc_cash_001"),
    {
      balanceMinor: 375000,
      revision: 2,
      updatedAt: pastDate(1000),
    }
  );
  await assertSucceeds(batchB.commit());

  const snapA = await waitForExpenseOnA;
  const expDocA = snapA.docs.find((d) => d.id === "tx_exp_groceries_001").data();
  assert.equal(expDocA.kind, "EXPENSE");
  assert.equal(expDocA.amountMinor, 125000);

  const accA = await deviceA.collection("workspaces").doc(personalWsId).collection("accounts").doc("acc_cash_001").get();
  assert.equal(accA.data().balanceMinor, 375000);
});

// =========================================================================
// 3. BIDIRECTIONAL UPDATES & DELETIONS PROPAGATE IN BOTH DIRECTIONS
// =========================================================================

test("Cross-device: Updates and deletions propagate cleanly in both directions (A <-> B)", async () => {
  const deviceA = envDeviceA.authenticatedContext(ALICE_UID).firestore();
  const deviceB = envDeviceB.authenticatedContext(ALICE_UID).firestore();
  const { personalWsId } = await seedPersonalAndBusinessWorkspaces(deviceA);
  await seedAccount(deviceA, personalWsId, "acc_1", "Personal Bank");
  const ts = pastDate(4000);

  const txRefA = deviceA.collection("workspaces").doc(personalWsId).collection("transactions").doc("tx_bidir_001");
  const txRefB = deviceB.collection("workspaces").doc(personalWsId).collection("transactions").doc("tx_bidir_001");

  await assertSucceeds(
    txRefA.set({
      workspaceId: personalWsId,
      createdByUid: ALICE_UID,
      memberUids: [ALICE_UID],
      kind: "EXPENSE",
      title: "Electricity Bill",
      category: "Utilities",
      accountId: "acc_1",
      amountMinor: 240000,
      currency: "INR",
      fxRateToInrMicros: 1000000,
      reportingInrMinor: 240000,
      dateEpochMs: Date.now() - 2000,
      recurring: true,
      idempotencyKey: "bidir_001",
      revision: 1,
      createdAt: ts,
      updatedAt: ts,
    })
  );

  // Device B updates title & notes (revision 1 -> 2)
  await assertSucceeds(
    txRefB.update({
      title: "BSES Electricity Bill",
      notes: "Paid via UPI",
      revision: 2,
      updatedAt: pastDate(2000),
    })
  );
  const seenByA = await txRefA.get();
  assert.equal(seenByA.data().title, "BSES Electricity Bill");
  assert.equal(seenByA.data().notes, "Paid via UPI");
  assert.equal(seenByA.data().revision, 2);

  // Device A updates category (revision 2 -> 3)
  await assertSucceeds(
    txRefA.update({
      category: "Bills & Power",
      revision: 3,
      updatedAt: pastDate(1000),
    })
  );
  const seenByB = await txRefB.get();
  assert.equal(seenByB.data().category, "Bills & Power");
  assert.equal(seenByB.data().revision, 3);

  // Device B deletes transaction -> Device A observes deletion
  const waitDeleteOnA = waitForSnapshot(txRefA, (snap) => !snap.exists);
  await assertSucceeds(txRefB.delete());
  const deletedSnapA = await waitDeleteOnA;
  assert.equal(deletedSnapA.exists, false);
});

// =========================================================================
// 4. BUDGETS AND SAVINGS GOALS RESTORE ACCURATELY ACROSS DEVICES
// =========================================================================

test("Cross-device: Budgets and Savings Goals create, update, contribute, and restore accurately", async () => {
  const deviceA = envDeviceA.authenticatedContext(ALICE_UID).firestore();
  const deviceB = envDeviceB.authenticatedContext(ALICE_UID).firestore();
  const { personalWsId } = await seedPersonalAndBusinessWorkspaces(deviceA);
  const ts = pastDate(3000);

  const budgetId = "bdg_sync_food_001";
  const goalId = "goal_sync_emergency_001";

  await assertSucceeds(
    deviceA.collection("workspaces").doc(personalWsId).collection("budgets").doc(budgetId).set({
      workspaceId: personalWsId,
      createdByUid: ALICE_UID,
      memberUids: [ALICE_UID],
      category: "Food & Dining",
      limitMinor: 1500000,
      currency: "INR",
      period: "MONTHLY",
      revision: 1,
      createdAt: ts,
      updatedAt: ts,
    })
  );
  await assertSucceeds(
    deviceA.collection("workspaces").doc(personalWsId).collection("savingsGoals").doc(goalId).set({
      workspaceId: personalWsId,
      createdByUid: ALICE_UID,
      memberUids: [ALICE_UID],
      name: "Emergency Reserve",
      targetMinor: 30000000,
      savedMinor: 5000000,
      currency: "INR",
      targetDateLabel: "Dec 2027",
      revision: 1,
      createdAt: ts,
      updatedAt: ts,
    })
  );

  // Device B restores both & adds a savings contribution
  const bdgB = await deviceB.collection("workspaces").doc(personalWsId).collection("budgets").doc(budgetId).get();
  assert.equal(bdgB.data().category, "Food & Dining");
  assert.equal(bdgB.data().limitMinor, 1500000);

  const goalRefB = deviceB.collection("workspaces").doc(personalWsId).collection("savingsGoals").doc(goalId);
  const goalB = await goalRefB.get();
  assert.equal(goalB.data().savedMinor, 5000000);

  await assertSucceeds(
    goalRefB.update({
      savedMinor: 7500000,
      revision: 2,
      updatedAt: pastDate(1000),
    })
  );

  const goalA = await deviceA.collection("workspaces").doc(personalWsId).collection("savingsGoals").doc(goalId).get();
  assert.equal(goalA.data().savedMinor, 7500000);
  assert.equal(goalA.data().revision, 2);
});

// =========================================================================
// 5. KHATA MULTI-PARTY CONTACTS & COMPLETE LEDGERS STAY CONSISTENT
// =========================================================================

test("Cross-device: Digital Khata multi-party contacts, atomic opening entries, settlements, and edits stay consistent", async () => {
  const deviceA = envDeviceA.authenticatedContext(ALICE_UID).firestore();
  const deviceB = envDeviceB.authenticatedContext(ALICE_UID).firestore();
  const { personalWsId } = await seedPersonalAndBusinessWorkspaces(deviceA);
  const ts = pastDate(4000);

  const wsRefA = deviceA.collection("workspaces").doc(personalWsId);
  const wsRefB = deviceB.collection("workspaces").doc(personalWsId);

  // Atomic batch: create party Rahul + opening GIVEN entry on Device A
  const atomicBatchA = deviceA.batch();
  atomicBatchA.set(wsRefA.collection("contacts").doc("ct_rahul_001"), {
    workspaceId: personalWsId,
    createdByUid: ALICE_UID,
    memberUids: [ALICE_UID],
    fullName: "Rahul Verma",
    phoneNumber: "+919876543210",
    relationshipType: "CUSTOMER",
    importSource: "MANUAL",
    idempotencyKey: "rahul_001",
    revision: 1,
    createdAt: ts,
    updatedAt: ts,
  });
  atomicBatchA.set(wsRefA.collection("khataEntries").doc("kht_rahul_open_001"), {
    workspaceId: personalWsId,
    createdByUid: ALICE_UID,
    memberUids: [ALICE_UID],
    contactId: "ct_rahul_001",
    direction: "GIVEN",
    amountMinor: 500000, // ₹5,000
    currency: "INR",
    note: "Opening stock credit",
    dateEpochMs: Date.now() - 5000,
    settled: false,
    idempotencyKey: "rahul_open_001",
    revision: 1,
    createdAt: ts,
    updatedAt: ts,
  });
  await assertSucceeds(atomicBatchA.commit());

  // Device B adds a second distinct party (Priya - Supplier) + adds a RECEIVED entry to Rahul
  await assertSucceeds(
    wsRefB.collection("contacts").doc("ct_priya_002").set({
      workspaceId: personalWsId,
      createdByUid: ALICE_UID,
      memberUids: [ALICE_UID],
      fullName: "Priya Traders",
      phoneNumber: "+919988776655",
      relationshipType: "SUPPLIER",
      importSource: "MANUAL",
      idempotencyKey: "priya_002",
      revision: 1,
      createdAt: ts,
      updatedAt: ts,
    })
  );
  await assertSucceeds(
    wsRefB.collection("khataEntries").doc("kht_rahul_recv_002").set({
      workspaceId: personalWsId,
      createdByUid: ALICE_UID,
      memberUids: [ALICE_UID],
      contactId: "ct_rahul_001",
      direction: "RECEIVED",
      amountMinor: 200000, // ₹2,000
      currency: "INR",
      note: "Part UPI payment",
      dateEpochMs: Date.now() - 2000,
      settled: false,
      idempotencyKey: "rahul_recv_002",
      revision: 1,
      createdAt: ts,
      updatedAt: ts,
    })
  );

  // Device A reads full Khata state and computes independent net balance for Rahul (+300000) and Priya (0)
  const contactsA = await wsRefA.collection("contacts").where("memberUids", "array-contains", ALICE_UID).get();
  const entriesA = await wsRefA.collection("khataEntries").where("memberUids", "array-contains", ALICE_UID).get();
  assert.equal(contactsA.size, 2);
  assert.equal(entriesA.size, 2);

  const rahulNet = entriesA.docs
    .filter((d) => d.data().contactId === "ct_rahul_001")
    .reduce((acc, d) => acc + (d.data().direction === "GIVEN" ? d.data().amountMinor : -d.data().amountMinor), 0);
  const priyaNet = entriesA.docs
    .filter((d) => d.data().contactId === "ct_priya_002")
    .reduce((acc, d) => acc + (d.data().direction === "GIVEN" ? d.data().amountMinor : -d.data().amountMinor), 0);

  assert.equal(rahulNet, 300000);
  assert.equal(priyaNet, 0);
});

// =========================================================================
// 6. BUSINESS INVOICES, GST METADATA & LINE ITEM NOTES RESTORE CORRECTLY
// =========================================================================

test("Cross-device: Business invoices with GST breakdown and line-item notes restore accurately on Device B", async () => {
  const deviceA = envDeviceA.authenticatedContext(ALICE_UID).firestore();
  const deviceB = envDeviceB.authenticatedContext(ALICE_UID).firestore();
  const { businessWsId } = await seedPersonalAndBusinessWorkspaces(deviceA);
  const ts = pastDate(3000);

  const invRefA = deviceA.collection("workspaces").doc(businessWsId).collection("invoices").doc("inv_gst_2026_001");
  await assertSucceeds(
    invRefA.set({
      workspaceId: businessWsId,
      createdByUid: ALICE_UID,
      memberUids: [ALICE_UID],
      invoiceNumber: "INV-2026-042",
      customerName: "Apex Hardware Pvt Ltd",
      subtotalMinor: 1000000, // ₹10,000
      gstPercent: 18,
      gstMinor: 180000, // ₹1,800
      totalMinor: 1180000, // ₹11,800
      currency: "INR",
      status: "SENT",
      dueDateLabel: "30 Dec 2026",
      gstinOptional: "27ABCDE1234F1Z5",
      notes: "2x Router @ 3000; 4x Switch @ 1000",
      idempotencyKey: "gst_2026_001",
      revision: 1,
      createdAt: ts,
      updatedAt: ts,
    })
  );

  // Device B restores invoice & marks PAID
  const invRefB = deviceB.collection("workspaces").doc(businessWsId).collection("invoices").doc("inv_gst_2026_001");
  const snapB = await invRefB.get();
  assert.equal(snapB.data().invoiceNumber, "INV-2026-042");
  assert.equal(snapB.data().subtotalMinor, 1000000);
  assert.equal(snapB.data().gstPercent, 18);
  assert.equal(snapB.data().gstMinor, 180000);
  assert.equal(snapB.data().totalMinor, 1180000);
  assert.equal(snapB.data().gstinOptional, "27ABCDE1234F1Z5");
  assert.equal(snapB.data().notes, "2x Router @ 3000; 4x Switch @ 1000");

  await assertSucceeds(
    invRefB.update({
      status: "PAID",
      revision: 2,
      updatedAt: pastDate(1000),
    })
  );
  const snapA = await invRefA.get();
  assert.equal(snapA.data().status, "PAID");
  assert.equal(snapA.data().revision, 2);
});

// =========================================================================
// 7. WORKSPACE ISOLATION & CROSS-ACCOUNT ISOLATION
// =========================================================================

test("Cross-device: Workspace-specific data never leaks into another workspace or another user account", async () => {
  const deviceA = envDeviceA.authenticatedContext(ALICE_UID).firestore();
  const deviceB = envDeviceB.authenticatedContext(ALICE_UID).firestore();
  const bobDb = envDeviceB.authenticatedContext(BOB_UID).firestore();
  const { personalWsId, businessWsId } = await seedPersonalAndBusinessWorkspaces(deviceA);
  await seedAccount(deviceA, businessWsId, "acc_biz", "Business Current Account");
  const ts = pastDate(3000);

  await assertSucceeds(
    deviceA.collection("workspaces").doc(businessWsId).collection("transactions").doc("tx_biz_secret").set({
      workspaceId: businessWsId,
      createdByUid: ALICE_UID,
      memberUids: [ALICE_UID],
      kind: "INCOME",
      title: "Enterprise Retainer",
      category: "Client Revenue",
      accountId: "acc_biz",
      amountMinor: 25000000,
      currency: "INR",
      fxRateToInrMicros: 1000000,
      reportingInrMinor: 25000000,
      dateEpochMs: Date.now() - 1000,
      recurring: false,
      idempotencyKey: "biz_secret_001",
      revision: 1,
      createdAt: ts,
      updatedAt: ts,
    })
  );

  // Querying Personal workspace on Device B must return 0 business records
  const personalTxsB = await deviceB
    .collection("workspaces")
    .doc(personalWsId)
    .collection("transactions")
    .where("memberUids", "array-contains", ALICE_UID)
    .get();
  assert.equal(personalTxsB.size, 0);

  // Business workspace has exactly 1 record
  const bizTxsB = await deviceB
    .collection("workspaces")
    .doc(businessWsId)
    .collection("transactions")
    .where("memberUids", "array-contains", ALICE_UID)
    .get();
  assert.equal(bizTxsB.size, 1);

  // Cross-account outsider Bob is strictly denied read and write
  await assertFails(
    bobDb.collection("workspaces").doc(businessWsId).collection("transactions").doc("tx_biz_secret").get()
  );
  await assertFails(
    bobDb.collection("workspaces").doc(businessWsId).collection("transactions").where("memberUids", "array-contains", BOB_UID).get()
  );
});

// =========================================================================
// 8. USER UI PREFERENCES & NOTIFICATION SETTINGS RESTORE ACROSS DEVICES
// =========================================================================

test("Cross-device: User UI preferences (15 theme families, language, privacy) and notification settings restore on Device B", async () => {
  const deviceA = envDeviceA.authenticatedContext(ALICE_UID).firestore();
  const deviceB = envDeviceB.authenticatedContext(ALICE_UID).firestore();
  const ts = pastDate(5000);

  await assertSucceeds(
    deviceA.collection("users").doc(ALICE_UID).set({
      uid: ALICE_UID,
      displayName: "Alice Sharma",
      preferredLanguage: "en",
      preferredCurrency: "INR",
      themePreference: "light",
      accountStatus: "ACTIVE",
      onboardingCompleted: true,
      createdAt: ts,
      updatedAt: ts,
    })
  );

  const prefTs = Date.now() - 1000;
  await assertSucceeds(
    deviceA.collection("users").doc(ALICE_UID).update({
      themeFamily: "obsidian_gold",
      themePreference: "dark",
      preferredLanguage: "hi-Latn",
      hideBalanceOnDashboard: true,
      soundEffectsEnabled: false,
      hapticFeedbackEnabled: true,
      activeWorkspaceType: "BUSINESS",
      preferencesUpdatedAtMs: prefTs,
      updatedAt: pastDate(1000),
    })
  );

  await assertSucceeds(
    deviceA
      .collection("users")
      .doc(ALICE_UID)
      .collection("notificationSettings")
      .doc("default")
      .set({
        userId: ALICE_UID,
        categoryEnabled: { notif_security: true, notif_budget_warn: false, notif_bill_due: true },
        quietHoursEnabled: true,
        quietHoursStart: "23:00",
        quietHoursEnd: "06:30",
        timeZone: "Asia/Kolkata",
        hideSensitiveAmountsOnLockScreen: true,
        promotionalOptIn: false,
        updatedAt: pastDate(1000),
      })
  );

  const profileB = (await deviceB.collection("users").doc(ALICE_UID).get()).data();
  assert.equal(profileB.themeFamily, "obsidian_gold");
  assert.equal(profileB.themePreference, "dark");
  assert.equal(profileB.preferredLanguage, "hi-Latn");
  assert.equal(profileB.hideBalanceOnDashboard, true);
  assert.equal(profileB.soundEffectsEnabled, false);
  assert.equal(profileB.activeWorkspaceType, "BUSINESS");
  assert.equal(profileB.preferencesUpdatedAtMs, prefTs);

  const notifB = (
    await deviceB.collection("users").doc(ALICE_UID).collection("notificationSettings").doc("default").get()
  ).data();
  assert.equal(notifB.quietHoursEnabled, true);
  assert.equal(notifB.quietHoursStart, "23:00");
  assert.equal(notifB.hideSensitiveAmountsOnLockScreen, true);
  assert.equal(notifB.categoryEnabled.notif_budget_warn, false);
});

// =========================================================================
// 9. OFFLINE QUEUEING & RECONNECTION SYNC (disableNetwork -> enableNetwork)
// =========================================================================

test("Cross-device: Offline write on Device A synchronizes to Device B automatically upon reconnection", async () => {
  const deviceA = envDeviceA.authenticatedContext(ALICE_UID).firestore();
  const deviceB = envDeviceB.authenticatedContext(ALICE_UID).firestore();
  const { personalWsId } = await seedPersonalAndBusinessWorkspaces(deviceA);
  const ts = pastDate(3000);

  const budgetQueryB = deviceB
    .collection("workspaces")
    .doc(personalWsId)
    .collection("budgets")
    .where("memberUids", "array-contains", ALICE_UID);

  // Put Device A offline
  await deviceA.disableNetwork();

  // Queue a budget write while Device A is offline (do NOT await server ack yet)
  const offlineWritePromise = deviceA
    .collection("workspaces")
    .doc(personalWsId)
    .collection("budgets")
    .doc("bdg_offline_travel_001")
    .set({
      workspaceId: personalWsId,
      createdByUid: ALICE_UID,
      memberUids: [ALICE_UID],
      category: "Travel",
      limitMinor: 800000,
      currency: "INR",
      period: "MONTHLY",
      revision: 1,
      createdAt: ts,
      updatedAt: ts,
    });

  // While Device A is offline, Device B does not yet have it
  const beforeReconnectB = await budgetQueryB.get();
  assert.equal(beforeReconnectB.size, 0);

  // Reconnect Device A -> wait for Device B to receive it
  const waitOnB = waitForSnapshot(budgetQueryB, (snap) => snap.docs.some((d) => d.id === "bdg_offline_travel_001"));
  await deviceA.enableNetwork();
  await assertSucceeds(offlineWritePromise);

  const afterReconnectB = await waitOnB;
  assert.equal(afterReconnectB.size, 1);
  assert.equal(afterReconnectB.docs[0].data().category, "Travel");
  assert.equal(afterReconnectB.docs[0].data().limitMinor, 800000);
});

// =========================================================================
// 10. REPEATED RETRIES NEVER CREATE DUPLICATE ENTRIES (STABLE DOC IDs)
// =========================================================================

test("Cross-device: Repeated retries using deterministic stableDocId never create duplicate records", async () => {
  const deviceA = envDeviceA.authenticatedContext(ALICE_UID).firestore();
  const deviceB = envDeviceB.authenticatedContext(ALICE_UID).firestore();
  const { personalWsId } = await seedPersonalAndBusinessWorkspaces(deviceA);
  await seedAccount(deviceA, personalWsId, "acc_1", "Transit Wallet");
  const ts = pastDate(3000);

  const deterministicDocId = "tx_idem_retry_0001";
  const payload = {
    workspaceId: personalWsId,
    createdByUid: ALICE_UID,
    memberUids: [ALICE_UID],
    kind: "EXPENSE",
    title: "Metro Pass",
    category: "Transport",
    accountId: "acc_1",
    amountMinor: 100000,
    currency: "INR",
    fxRateToInrMicros: 1000000,
    reportingInrMinor: 100000,
    dateEpochMs: Date.now() - 1000,
    recurring: false,
    idempotencyKey: "idem_retry_0001",
    revision: 1,
    createdAt: ts,
    updatedAt: ts,
  };

  // Initial create succeeds
  await assertSucceeds(
    deviceA.collection("workspaces").doc(personalWsId).collection("transactions").doc(deterministicDocId).set(payload)
  );

  // Simulated blind retry with same revision=1 hits update rule (requires revision == existing.revision + 1)
  // so it is rejected AND never inserts a second document
  await assertFails(
    deviceA.collection("workspaces").doc(personalWsId).collection("transactions").doc(deterministicDocId).set(payload)
  );

  const allTxsOnB = await deviceB
    .collection("workspaces")
    .doc(personalWsId)
    .collection("transactions")
    .where("memberUids", "array-contains", ALICE_UID)
    .get();
  assert.equal(allTxsOnB.size, 1);
});

// =========================================================================
// 11. STALE DATA NEVER SILENTLY OVERWRITES NEWER DATA (OPTIMISTIC CONCURRENCY)
// =========================================================================

test("Cross-device: Stale write from out-of-date Device A is rejected by strict revision increment rules", async () => {
  const deviceA = envDeviceA.authenticatedContext(ALICE_UID).firestore();
  const deviceB = envDeviceB.authenticatedContext(ALICE_UID).firestore();
  const { personalWsId } = await seedPersonalAndBusinessWorkspaces(deviceA);
  const ts = pastDate(4000);

  const bdgRefA = deviceA.collection("workspaces").doc(personalWsId).collection("budgets").doc("bdg_conflict_001");
  const bdgRefB = deviceB.collection("workspaces").doc(personalWsId).collection("budgets").doc("bdg_conflict_001");

  await assertSucceeds(
    bdgRefA.set({
      workspaceId: personalWsId,
      createdByUid: ALICE_UID,
      memberUids: [ALICE_UID],
      category: "Dining",
      limitMinor: 500000,
      currency: "INR",
      period: "MONTHLY",
      revision: 1,
      createdAt: ts,
      updatedAt: ts,
    })
  );

  // Both devices initially read revision = 1. Device B updates first -> revision = 2
  await assertSucceeds(
    bdgRefB.update({
      limitMinor: 900000,
      revision: 2,
      updatedAt: pastDate(2000),
    })
  );

  // Stale Device A still thinks revision is 1 and tries to write revision = 2 -> MUST BE REJECTED!
  await assertFails(
    bdgRefA.update({
      limitMinor: 600000,
      revision: 2,
      updatedAt: pastDate(1000),
    })
  );

  // Newer Device B value remains intact
  const current = (await bdgRefB.get()).data();
  assert.equal(current.limitMinor, 900000);
  assert.equal(current.revision, 2);
});

// =========================================================================
// 12. DEVICE-SESSION RESTRICTIONS ENFORCED (SERVER-ONLY DEVICE REGISTRY)
// =========================================================================

test("Cross-device: Clients can read own active devices but cannot bypass server-enforced 3-device limit", async () => {
  const deviceA = envDeviceA.authenticatedContext(ALICE_UID).firestore();
  const deviceB = envDeviceB.authenticatedContext(ALICE_UID).firestore();
  const ts = pastDate(3000);

  // Direct client attempts to forge/self-register a 4th device or revoke records directly MUST fail
  await assertFails(
    deviceA.collection("users").doc(ALICE_UID).collection("devices").doc("forged_dev_4").set({
      deviceId: "forged_dev_4",
      platform: "ANDROID",
      status: "ACTIVE",
      createdAt: ts,
      updatedAt: ts,
    })
  );
  await assertFails(
    deviceB.collection("users").doc(ALICE_UID).collection("devices").doc("forged_dev_4").delete()
  );

  // Admin-seeded device sessions (representing Cloud Function registerDeviceSession) are readable by both devices
  await envDeviceA.withSecurityRulesDisabled(async (ctx) => {
    await ctx.firestore().collection("users").doc(ALICE_UID).collection("devices").doc("dev_android_a").set({
      deviceId: "dev_android_a",
      platform: "ANDROID",
      deviceLabel: "Pixel 8",
      status: "ACTIVE",
      createdAt: ts,
      updatedAt: ts,
    });
  });

  const devSnapB = await assertSucceeds(
    deviceB.collection("users").doc(ALICE_UID).collection("devices").doc("dev_android_a").get()
  );
  assert.equal(devSnapB.data().status, "ACTIVE");
});
