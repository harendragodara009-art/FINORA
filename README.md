# FINORA — Your Money. Your Control.

Production Android application (Kotlin + Jetpack Compose) and Firebase backend (Firestore Security Rules, Storage Security Rules, and 14 Cloud Functions v2 in TypeScript / Node.js 22).

## 1. Preserved Project Identity
- **App Name:** FINORA (`Your Money. Your Control.`)
- **Android Application ID:** `com.aistudio.aureva.kxqmzp` (`namespace = "com.example"`)
- **Firebase Project ID:** `harendra-finance-app-c3afc` (`146882326521`)
- **Named Firestore Database:** `ai-studio-android-aureva-f295190a-557b-4fff-b8b4-73edce0cb980`
- **Storage Bucket:** `harendra-finance-app-c3afc.firebasestorage.app`
- **Cloud Functions Region & Runtime:** `asia-south1`, `nodejs22`

## 2. Core Architecture
- **Android Client (`app/src/main/java/com/example/`):**
  - Material 3 Jetpack Compose UI with **15 theme families** (`FinoraThemeFamily`) in Light & Dark modes and **3 locales** (`en`, `hi`, `hi-Latn`).
  - Personal, Family, Business, and Digital Udhar Khata workspaces backed by Firestore offline persistence, idempotent sync queue (`OfflineSyncEngine`), and multi-currency balance isolation (`FinoraDomainEngine`).
  - Authentication via Google Sign-In (`CredentialManager`) and Email/Password (`FirebaseAuth`), plus max-3-device session enforcement (`DeviceSessionManager`).
  - App Check strict build separation: `debug` builds install `DebugAppCheckProviderFactory` (`src/debug`), while `release` builds install `PlayIntegrityAppCheckProviderFactory` exclusively (`src/release`, excluding `firebase-appcheck-debug`).
  - Signed Storage client (`FinoraSignedStorageClient`) for short-lived V4 Signed URL uploads/downloads with create-only immutability (`x-goog-if-generation-match: 0`).
- **Firebase Backend (`functions/src/`, `firestore.rules`, `firestore.indexes.json`, `storage.rules`):**
  - **12 Callable Cloud Functions v2 (`onCall`, `asia-south1`):** `registerDeviceSession`, `heartbeatDeviceSession`, `revokeDeviceSession`, `registerFcmToken`, `revokeFcmToken`, `deleteUserAccount`, `requestStorageUploadUrl`, `confirmStorageUpload`, `requestStorageDownloadUrl`, `createWorkspaceInvitation`, `acceptWorkspaceInvitation`, `revokeWorkspaceInvitation`.
  - **2 Scheduled Cloud Functions v2 (`onSchedule`, `Asia/Kolkata`):** `runScheduledReminders`, `cleanupExpiredOperationalRecords`.
  - **Zero-Trust Security Rules:** Workspace RBAC in `firestore.rules` and direct workspace access denial in `storage.rules` (enforcing Admin SDK V4 Signed URLs validated against the named Firestore DB).

## 3. Environment Configuration (Zero Secrets Committed)
All environment variables are documented as commented placeholders in `.env.example`:
- **Release Signing (CI/shell env only):** `KEYSTORE_PATH`, `STORE_PASSWORD`, `KEY_PASSWORD` (read via `System.getenv` in `app/build.gradle.kts`).
- **Debug App Check (debug-only workflow):** `FIREBASE_APPCHECK_DEBUG_TOKEN` (ignored by Secrets Gradle Plugin in `app/build.gradle.kts` and never shipped in release builds).
- **Cloud Functions Defaults (`functions/src/config.ts`):** `FINORA_PROJECT_ID`, `FINORA_FIRESTORE_DATABASE_ID`, `FINORA_FUNCTIONS_REGION`, `FINORA_STORAGE_BUCKET`.
- **Production IAM Prerequisite:** Grant `roles/iam.serviceAccountTokenCreator` to the Cloud Functions runtime service account on `harendra-finance-app-c3afc` before live V4 Signed URL minting.

## 4. Local Build & Automated Verification Commands
```bash
# Android unit + Robolectric Compose UI tests, release Kotlin compile, and Debug APK
gradle :app:testDebugUnitTest --rerun-tasks :app:compileReleaseKotlin :app:assembleDebug

# Cloud Functions TypeScript typecheck, build, and production vulnerability audit
npm --prefix functions run typecheck
npm --prefix functions run build
npm --prefix functions audit --omit=dev

# Firestore Security Rules + Cloud Functions Emulator integration tests
NODE_PATH=/usr/local/lib/node_modules firebase emulators:exec --only firestore --project demo-finora-backend-tests \
  "NODE_PATH=/usr/local/lib/node_modules node --test firestore.test.js && npm --prefix functions test"
```
