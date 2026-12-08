import { getApps, initializeApp, App } from "firebase-admin/app";
import { getFirestore, Firestore } from "firebase-admin/firestore";
import { getAuth, Auth } from "firebase-admin/auth";
import { getMessaging, Messaging } from "firebase-admin/messaging";
import { getStorage, Storage } from "firebase-admin/storage";
import * as logger from "firebase-functions/logger";

/**
 * Preserved FINORA Firebase Infrastructure Constants.
 * Never change project ID or named Firestore database ID silently.
 */
export const FINORA_PROJECT_ID =
  process.env.GCLOUD_PROJECT ||
  process.env.FINORA_PROJECT_ID ||
  "harendra-finance-app-c3afc";

export const FINORA_FIRESTORE_DATABASE_ID =
  process.env.FINORA_FIRESTORE_DATABASE_ID ||
  "ai-studio-android-aureva-f295190a-557b-4fff-b8b4-73edce0cb980";

export const FINORA_FUNCTIONS_REGION =
  process.env.FINORA_FUNCTIONS_REGION || "asia-south1";

export const FINORA_STORAGE_BUCKET =
  process.env.FINORA_STORAGE_BUCKET ||
  "harendra-finance-app-c3afc.firebasestorage.app";

export const MAX_ACTIVE_DEVICES = 3;
export const RECENT_AUTH_WINDOW_SECONDS = 600; // 10 minutes for destructive account deletion
export const MAX_BATCH_OPS = 400; // Safe headroom under Firestore 500 write-op batch limit

let cachedApp: App | null = null;
let cachedDb: Firestore | null = null;

export function getFinoraApp(): App {
  if (cachedApp) return cachedApp;
  const existing = getApps();
  cachedApp =
    existing.length > 0
      ? existing[0]
      : initializeApp({
          projectId: FINORA_PROJECT_ID,
          storageBucket: FINORA_STORAGE_BUCKET,
        });
  return cachedApp;
}

/**
 * Returns the named Firestore database instance (or default in emulator when configured).
 * Always uses the provisioned FINORA named database ID in production.
 */
export function getFinoraDb(): Firestore {
  if (cachedDb) return cachedDb;
  const app = getFinoraApp();
  cachedDb = getFirestore(app, FINORA_FIRESTORE_DATABASE_ID);
  return cachedDb;
}

export function getFinoraAuth(): Auth {
  return getAuth(getFinoraApp());
}

export function getFinoraMessaging(): Messaging {
  return getMessaging(getFinoraApp());
}

export function getFinoraStorage(): Storage {
  return getStorage(getFinoraApp());
}

export function logInfo(event: string, meta: Record<string, unknown> = {}): void {
  logger.info(event, { service: "finora-backend", ...meta });
}

export function logWarn(event: string, meta: Record<string, unknown> = {}): void {
  logger.warn(event, { service: "finora-backend", ...meta });
}

export function logError(event: string, meta: Record<string, unknown> = {}): void {
  logger.error(event, { service: "finora-backend", ...meta });
}
