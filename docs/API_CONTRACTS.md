# Shared Backend API Contract Outline

All three target clients (Android Jetpack Compose, future Flutter Mobile, and future React/TypeScript Web) consume the same typed Cloud Functions / Cloud Run HTTPS endpoints.

## 1. Conventions
- **Authentication**: Firebase ID Token (`Authorization: Bearer <idToken>`) + verified Firebase App Check token (`X-Firebase-AppCheck`).
- **Idempotency**: Every mutating call requires header `X-Idempotency-Key: <uuidv7>`.
- **Workspace Scope**: Every financial request passes explicit `workspaceId`; backend validates active membership and role before executing.
- **Money Serialization**: `{ "minorUnits": "125050", "currencyCode": "INR", "minorUnitScale": 2 }` (stringified 64-bit integer in JSON to prevent JavaScript `Number.MAX_SAFE_INTEGER` precision loss on Web).

## 2. Endpoint Groups (Phase 2+ Implementation)
| Group | Endpoint / Callable | Purpose |
|---|---|---|
| **Auth & Sessions** | `POST /v1/sessions/register` | Registers device, enforces max 3 active devices, returns active slots |
| **Auth & Sessions** | `POST /v1/sessions/revoke` | Revokes a single `deviceId` or all sessions (`logoutAll: true`) |
| **Workspaces** | `POST /v1/workspaces` | Creates isolated Personal, Family, or Business workspace |
| **Workspaces** | `POST /v1/workspaces/{id}/members` | Invites or revokes Family/Business member roles |
| **Transactions** | `POST /v1/workspaces/{id}/transactions` | Idempotent append of Income, Expense, Transfer, or Linked Refund with FX snapshot |
| **Digital Khata** | `POST /v1/workspaces/{id}/khata/contacts` | Saves explicitly user-confirmed contact after duplicate phone validation |
| **Invoices** | `POST /v1/workspaces/{id}/invoices/{invId}/payments` | Atomically records payment & updates customer receivable ledger |
| **Reports** | `GET /v1/workspaces/{id}/reports/cashflow` | Server-aggregated INR cashflow excluding internal transfers |
| **AI Assistant** | `POST /v1/workspaces/{id}/ai/query` | Authorized server-side Gemini call scoped strictly to caller's workspace |
| **Privacy / GDPR** | `POST /v1/account/export` | Generates signed encrypted archive of user's owned financial records |
| **Privacy / GDPR** | `DELETE /v1/account` | Revokes tokens and executes compliant data deletion |
