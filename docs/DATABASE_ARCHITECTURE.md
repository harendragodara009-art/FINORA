# FINORA — Cloud Firestore Database Architecture

> **Status:** Phase 2 Provisioned & Verified — Firebase Project `harendra-finance-app-c3afc`
> **Named Firestore Database ID:** `ai-studio-android-aureva-f295190a-557b-4fff-b8b4-73edce0cb980`
> **Target India Production Region:** `asia-south1` (Mumbai) — verify database region in Firebase Console before production launch.

## 1. Currency-Safe Storage Rules
- **NEVER** store monetary amounts as IEEE-754 floating-point numbers (`Double`/`Float`).
- Store all amounts as **64-bit integer minor units** (`amountMinor: int64`, e.g., `125050` = `₹1,250.50`) alongside:
  - `currencyCode`: ISO-4217 3-letter uppercase string (`"INR"`, `"USD"`, `"EUR"`, `"AED"`).
  - `minorUnitScale`: integer (`2` for INR/USD/EUR, `0` for JPY).
  - `reportingCurrency`: `"INR"`.
  - `fxRateSnapshotMicros`: fixed-point integer (`84250000` = `84.250000 INR` per 1 original unit) locked at transaction time.
  - `reportingAmountMinor`: pre-computed INR minor units using the locked FX snapshot.

## 2. Core Collection Hierarchy (Phase 2 Implemented + Planned Extensions)
```text
/users/{userId}                                 # [PHASE 2 LIVE] Owner-only profile (uid, displayName, email?, photoUrl?, preferredLanguage, preferredCurrency, themePreference, accountStatus, createdAt, updatedAt)
  └── /devices/{deviceId}                       # [PHASE 2 LIVE - READ ONLY CLIENT] Server-enforced 3-active-device registry via Cloud Functions (/functions/src/deviceRegistry.ts)

/memberships/{workspaceId}_{userId}             # [PHASE 2 LIVE] Authoritative RBAC (workspaceId, userId, role: OWNER|ADMIN|MEMBER|VIEWER, status: ACTIVE|INVITED|REVOKED)

/workspaces/{workspaceId}                       # [PHASE 2 LIVE] Isolated Personal, Family, Business workspace (name, type, ownerId, memberUids, currency, revision, createdAt, updatedAt)
  ├── /contacts/{contactId}                     # [PHASE 2 LIVE] User-approved contacts ONLY (fullName, phoneNumber, notes?, importSource, idempotencyKey, revision, memberUids)
  ├── /auditLogs/{logId}                        # [PHASE 2 RULES LIVE - SERVER WRITE ONLY] Immutable financial/security audit trail
  ├── /accounts/{accountId}                     # [PHASE 3+] Bank, Cash, Card, Foreign Wallet (balanceMinor, revision)
  ├── /transactions/{txId}                      # [PHASE 3+] kind: INCOME|EXPENSE|TRANSFER|REFUND, linkedOriginalTxId?, idempotencyKey
  ├── /khataEntries/{entryId}                   # [PHASE 3+] RECEIVABLE|PAYABLE|SETTLEMENT linked to contactId
  ├── /invoices/{invoiceId}                     # [PHASE 4+] Business workspace invoices + payment linkage
  ├── /budgets/{budgetId}                       # [PHASE 4+] Category budgets (transfers excluded, refunds credited)
  └── /savingsGoals/{goalId}                    # [PHASE 4+] Target minor units + contribution ledger
```

## 3. Domain Accounting Invariants
1. **Transfers Are Never Expenses**: Queries calculating category spend or cashflow outflow explicitly filter `kind == "EXPENSE"` and exclude `kind == "TRANSFER"`.
2. **Linked Refunds**: `kind == "REFUND"` requires `linkedOriginalTxId` pointing to an existing transaction in the same `workspaceId`.
3. **Strict Workspace Isolation**: No cross-workspace foreign keys are allowed. Moving money between Personal and Business is modeled as an explicit Owner Draw / Capital Contribution in each workspace independently.
4. **Historical FX Integrity**: Re-running historical reports uses each transaction's immutable `fxRateSnapshotMicros` rather than retroactively overwriting history with today's exchange rate.
