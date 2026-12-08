import { Firestore, FieldValue, QueryDocumentSnapshot } from "firebase-admin/firestore";
import { MAX_BATCH_OPS, logWarn } from "../config";

/**
 * Workspace subcollections whose documents store denormalized `memberUids`
 * for Firestore security-rule aligned list queries.
 */
export const WORKSPACE_MEMBER_SYNC_SUBCOLLECTIONS = [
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
] as const;

const SYNC_PAGE_SIZE = Math.min(250, MAX_BATCH_OPS);
const MAX_SYNC_PAGES_PER_SUBCOLLECTION = 20;

/**
 * Synchronizes denormalized `memberUids` across workspace subcollection documents
 * in bounded batches when a member joins (invitation accepted) or leaves (account deletion
 * / ownership transfer). Preserves optimistic revision counters and never touches another
 * workspace's documents.
 */
export async function syncWorkspaceSubcollectionMemberUids(
  db: Firestore,
  workspaceId: string,
  operation: "add" | "remove",
  targetUid: string
): Promise<number> {
  if (!workspaceId || !targetUid) return 0;

  const wsRef = db.collection("workspaces").doc(workspaceId);
  const mutation =
    operation === "add"
      ? FieldValue.arrayUnion(targetUid)
      : FieldValue.arrayRemove(targetUid);

  let totalUpdated = 0;

  for (const sub of WORKSPACE_MEMBER_SYNC_SUBCOLLECTIONS) {
    const colRef = wsRef.collection(sub);
    let cursor: QueryDocumentSnapshot | undefined;

    for (let page = 0; page < MAX_SYNC_PAGES_PER_SUBCOLLECTION; page++) {
      const q = cursor
        ? colRef.startAfter(cursor).limit(SYNC_PAGE_SIZE)
        : colRef.limit(SYNC_PAGE_SIZE);
      const snap = await q.get();
      if (snap.empty) break;

      const batch = db.batch();
      let opsInBatch = 0;

      for (const doc of snap.docs) {
        const data = doc.data();
        const currentMembers = Array.isArray(data?.memberUids)
          ? (data.memberUids as unknown[])
          : [];
        const hasMember = currentMembers.includes(targetUid);
        if ((operation === "add" && !hasMember) || (operation === "remove" && hasMember)) {
          batch.update(doc.ref, {
            memberUids: mutation,
            updatedAt: FieldValue.serverTimestamp(),
          });
          opsInBatch++;
        }
      }

      if (opsInBatch > 0) {
        await batch.commit();
        totalUpdated += opsInBatch;
      }

      if (snap.size < SYNC_PAGE_SIZE) break;
      cursor = snap.docs[snap.docs.length - 1];
    }
  }

  if (totalUpdated >= SYNC_PAGE_SIZE * MAX_SYNC_PAGES_PER_SUBCOLLECTION) {
    logWarn("workspace_member_sync_page_cap_reached", {
      workspaceId,
      operation,
      totalUpdated,
    });
  }

  return totalUpdated;
}
