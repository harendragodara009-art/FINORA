# FINORA — Security & Privacy Architecture

## 1. Zero-Trust Enforcement Principle
Frontend visibility, disabled buttons, and client-side workspace switches are **never** security boundaries. Every data read, write, file upload, and AI query MUST be authorized server-side via Firebase Security Rules (`firestore.rules`, `storage.rules`), Cloud Functions, and App Check.

## 2. Workspace-Level Authorization & RBAC
- Every workspace document lives at `/workspaces/{workspaceId}` with `memberUids` and optimistic concurrency `revision`.
- Authoritative membership documents live at `/memberships/{workspaceId}_{userId}` storing `role` (`OWNER`, `ADMIN`, `MEMBER`, `VIEWER`) and `status` (`ACTIVE`, `INVITED`, `REVOKED`).
- Workspace creation is enforced atomically in a single `WriteBatch` using `existsAfter` / `getAfter` so no orphaned workspace can exist without its `OWNER` membership.
- `VIEWER` is strictly read-only; `MEMBER` can create/update workspace contacts but cannot alter workspace settings or memberships; `ADMIN` can only toggle `MEMBER`/`VIEWER` status; only `OWNER` can modify workspace settings or assign non-owner roles.

## 3. Authentication & 3-Active-Device Session Registry
- **Active in Android Build (Phase 2)**: Real Firebase Authentication via **Google Sign-In using Jetpack Credential Manager** (`GetSignInWithGoogleOption` for interactive sign-in and `GetGoogleIdOption` for silent startup restoration), root auth gating (`FinoraAuthScreen`), and `NonCancellable` safe sign-out.
- **Requires Manual Firebase Console Configuration**: Email/Password registration, Email Verification, and Password Reset require enabling the Email/Password provider in Firebase Console.
- **Server-Side Device Registry (`/users/{userId}/devices/{deviceId}`)**:
  - Client writes are strictly denied in `firestore.rules` (`allow create, update, delete: if false`).
  - Scaffolded Cloud Functions v2 (`/functions/src/deviceRegistry.ts`, targeting `asia-south1`) enforce a strict maximum of **3 active devices** transactionally and support revoking sessions once deployed via Firebase CLI.
  - No passwords, DOB, or raw refresh tokens are ever stored in insecure local storage.

## 4. Firebase App Check, API Keys & AI Isolation
- **App Check**: Play Integrity / reCAPTCHA Enterprise in production; debug tokens restricted strictly to local debug builds.
- **No Client Secrets**: Zero API keys, service account keys, or webhook secrets in Android APK, Flutter binary, or Web bundle.
- **Server-Side AI Authorization**: Every AI prompt executes under the caller's verified Firebase Auth UID + active `workspaceId`. The backend fetches only ledger summaries authorized for that `(uid, workspaceId)` pair, enforces per-user rate limits, and redacts PII before calling Gemini.

## 5. Audit Logging, File Validation & User Rights
- **Immutable Audit Logs**: `/workspaces/{workspaceId}/auditLogs/{logId}` written exclusively by Cloud Functions (`allow write: if false` for clients) capturing actor UID, device ID, action, timestamp, and before/after minor-unit deltas.
- **Upload Validation**: Receipt/invoice uploads enforce MIME allowlist (`image/jpeg`, `image/png`, `application/pdf`), max size limits (10 MB), and malware/content-type verification in Cloud Storage rules.
- **Data Export & Account Deletion**: Self-service full JSON/CSV export and cryptographic account deletion workflow that revokes sessions, removes personal workspaces, and transfers or archives shared workspace ownership cleanly.
