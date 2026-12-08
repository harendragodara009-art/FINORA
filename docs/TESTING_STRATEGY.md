# Testing & Quality Control Strategy

## 1. Automated Testing Pyramid
1. **Pure JVM Unit Tests (`app/src/test/.../MoneyAmountTest.kt`)**
   - Integer minor-unit arithmetic (`+`, `-`, overflow safety) without floating-point rounding drift.
   - Indian numbering INR formatting (`₹14,82,540.50`) and international currency formatting (`$1,250.00`, `€4,200.00`).
   - Multi-currency FX snapshot conversion (`exchangeRateToInrMicros`).
   - Domain invariants (`TRANSFER` excluded from expense totals; `REFUND` excluded from expense totals).
2. **Robolectric + Jetpack Compose UI Tests (`app/src/test/.../ExampleRobolectricTest.kt`)**
   - Brand identity sync (`R.string.app_name == BrandConfig.APP_NAME`).
   - Multilingual localization coverage (`en`, `hi`, `hi-Latn`) and English fallback on unknown keys.
   - Permission Manager invariants verifying SMS, Call Logs, Location, and Microphone are explicitly prohibited.
   - Full `ResponsiveAppShell` rendering, Dashboard demo disclosure verification, workspace switcher modal interaction, navigation across primary & secondary destinations, and Settings Light/Dark + Language controls.
3. **Firestore Security Rules Emulator Tests (Phase 2 — once Firebase is provisioned)**
   - `@firebase/rules-unit-testing` + `node:test` against single-database Firestore Emulator (`127.0.0.1:8085`).
   - Cross-user denial, cross-workspace isolation, 3-device limit verification, immutable `createdAt` and `auditLogs` guards.
4. **Responsive & Accessibility QA Matrix**
   - Verify Compact (< 600dp), Medium (600–839dp), and Expanded (>= 840dp) shell layouts.
   - Verify >= 48dp touch targets on all buttons, switches, workspace pills, and navigation controls.
   - Verify `Reduced Motion` mode sets transition durations to 0ms and stops shimmer/bar animations.

## 2. Execution Policy
- Never report a test as passed unless executed in the current session.
- Always run `gradle :app:testDebugUnitTest` and `compile_applet` after code changes.
