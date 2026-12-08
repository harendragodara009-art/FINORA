# Multi-Platform Product Architecture

## 1. Platform Reality & Boundaries
- **Current Environment Output**: Native Android application foundation built with **Kotlin + Jetpack Compose + Material 3 + Navigation Compose + DataStore**.
- **Planned Mobile Target (Flutter/Dart)**: Native iOS & Android cross-platform delivery will be implemented in a dedicated Flutter repository consuming the exact same Firestore schemas, Cloud Functions API contracts, and Design Tokens defined in this Phase 1 specification.
- **Planned Web Target (React/TypeScript)**: Responsive web client will live in its own repository or monorepo package (`apps/web/`) sharing the exact same 13 routes, workspace isolation model, and API contracts.
- **No Fake Claims**: This repository does not include a compiled iOS `.ipa`, Flutter build, or React production bundle.

## 2. Regional Cloud & Backend Strategy
- **Database**: Cloud Firestore (Native/Enterprise mode).
- **Proposed Initial Region**: `asia-south1` (Mumbai) — to be benchmarked for latency, data residency, and India-first user compliance prior to production database creation.
- **Backend Services**: Firebase Authentication, Cloud Firestore, Firebase Storage (for receipts/invoices), Cloud Functions (Node.js/TypeScript), and Google Cloud Run for heavy reporting/export jobs and server-side AI orchestration.
- **AI Layer**: Gemini models invoked **strictly through secure server-side services or Firebase AI Logic with App Check** — never with client-embedded API keys.

## 3. Planned Web Application Folder Structure (`apps/web/` — React + TypeScript)
```text
apps/web/
├── public/
│   └── favicon.svg
├── src/
│   ├── assets/brand/           # Shared SVG assets from /brand/
│   ├── config/brand.config.ts  # Single configurable brand name file
│   ├── tokens/                 # Mirrors DesignTokens.kt (colors, spacing, radii, typography)
│   ├── themes/                 # Light & Dark CSS variables / Tailwind tokens
│   ├── localization/           # en.json, hi.json, hi-Latn.json (English fallback)
│   ├── types/                  # MoneyAmount (minorUnits bigint/number), Workspace, LedgerEntry
│   ├── routes/                 # All 13 primary routes + /auth
│   ├── layouts/                # ResponsiveShell (Sidebar >= 1024px, Rail 768-1023px, BottomNav < 768px)
│   ├── components/             # Button, Card, Input, Modal, DataTable, CashflowChart, WorkspaceSwitcher
│   ├── pages/                  # Dashboard, Transactions, Accounts, Khata, Family, Business, Invoices, etc.
│   ├── services/               # AuthClient, FirestoreClient, AiClient, OfflineSyncQueue
│   └── utils/                  # Indian INR formatter, FX snapshot converter, validation
└── tests/                      # Vitest + Playwright responsive & accessibility tests
```

## 4. Flutter Mobile Architecture Notes (`apps/mobile_flutter/`)
- **State Management**: Riverpod / Bloc with clean domain repositories mirroring the Kotlin `core/` package.
- **Design Token Parity**: Import the exact hex values, 8dp spacing grid, tabular numerals (`FontFeature.tabularFigures()`), and breakpoints from `DesignTokens.kt`.
- **Contact Import**: Use platform-native privacy-preserving contact pickers (`CNContactPickerViewController` on iOS, `ACTION_PICK` / `PickContact` on Android) — zero full address book sync.
- **Offline Storage**: Encrypted local SQLite (`drift` / SQLCipher) storing queued idempotent mutations with client-generated UUIDv7 keys and version vectors.
- **Biometrics**: `local_auth` opt-in app lock guarded behind OS keystore.

## 5. Offline-First & Conflict Resolution Architecture (Phase 2+)
Default Firestore Last-Write-Wins (LWW) is **insufficient** for financial ledgers because two offline edits to an invoice or Khata balance could silently drop a settlement.
- **Idempotency Keys**: Every client mutation carries a deterministic UUIDv7 `clientMutationId`. Cloud Functions deduplicate retries on network recovery.
- **Immutable Ledger Entries**: Transactions and Khata ledger entries are append-only; corrections use linked `adjustment` or `refund` entries rather than destructive overwrites.
- **Optimistic Concurrency**: Mutable entities (Budgets, Account metadata, Invoice drafts) carry a monotonic `revision: Long`. Server rejects stale revisions and surfaces a structured conflict resolution sheet to the user.
- **Safe Logout**: Before clearing credentials, warn if unsynced local mutations exist, detach all snapshot listeners, and purge local encrypted caches upon confirmed logout.
