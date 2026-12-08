# FINORA — Kotlin Multiplatform (KMP) Architecture & Multi-Platform Roadmap

## 1. Strategic Architecture

FINORA is structured around a **pure-Kotlin shared business domain layer** so core accounting, formatting, phone validation, Khata running balances, and GST invoice math can be promoted directly into a Kotlin Multiplatform (`shared`) Gradle module targeting Android and iOS without duplicating financial rules.

### Layer Separation
1. **Shared Kotlin Domain Layer (`core/domain/`, `core/money/`, `core/sync/`)**:
   - **Zero Android framework imports** (`FinoraDomainEngine.kt`, `MoneyAmount`, `OfflineSyncEngine.kt`).
   - Exact integer minor-unit decimal parsing (`parseMajorToMinorUnits`).
   - Strict accounting invariants: internal `TRANSFER` transactions never inflate income or expense totals (`computeRealCashflow`).
   - Chronological Digital Udhar Khata running balances (`computeKhataRunningBalances`, `computeKhataNetBalance`).
   - Exact integer GST invoice totals (`computeInvoiceTotals`).
   - International phone number normalization & validation (`normalizePhoneNumber`, `isValidPhoneNumber`).
   - Empty vs. zero formatting semantics (`formatAmountOrNotSetUp` — distinguishes `"Not set up"` from genuine `₹0.00`).

2. **Native Mobile Presentation Layers**:
   - **Android (Live in this repository)**: Jetpack Compose + Material 3 editorial design system, Jetpack Credential Manager Google Sign-In, Firebase Android SDK (`firebase-auth`, `firebase-firestore`, named database ID).
   - **iOS (Planned KMP Target — NOT built or executed in this Android container)**: Native SwiftUI screens consuming the KMP `shared.xcframework` domain module + Firebase iOS SDK (`FirebaseAuth`, `FirebaseFirestore` targeting the exact same `harendra-finance-app-c3afc` project and named Firestore database).

3. **Separate Web Application (Planned)**:
   - React + TypeScript web application connecting to the same Cloud Firestore collections and `firestore.rules` RBAC security model (`users`, `workspaces`, `memberships`, and workspace subcollections).

## 2. Honest Execution Status (Phase 3)
- **Built & Verified**: Android Kotlin/Compose application, pure-Kotlin KMP-ready domain engine (`FinoraDomainEngine.kt`), Cloud Firestore schema & RBAC security rules (`firestore.rules`), JVM + Robolectric automated tests.
- **Not Built / Not Executed Here**: Xcode / SwiftUI iOS target and React Web workspace are intentionally architectural documentation only in this Android build environment.
