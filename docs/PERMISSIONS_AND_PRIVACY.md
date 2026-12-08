# Mobile Permissions & Privacy-Preserving Contact Policy

## 1. Guiding Principles
1. **Never request permissions on first launch.** Every runtime permission is requested just-in-time with a clear pre-permission rationale.
2. **Prefer zero-permission OS pickers** (`PickContact`, Android Photo Picker `PickVisualMedia`, Storage Access Framework `OpenDocument`).
3. **Graceful degradation**: Denying any optional permission never blocks core ledger, budgeting, or Khata features.
4. **Hard Prohibitions**: No `READ_SMS`, `RECEIVE_SMS`, `READ_CALL_LOG`, `ACCESS_FINE_LOCATION`, or silent background address-book collection.

## 2. Complete Permission Matrix (Mirrors `PermissionManager.kt`)
| Capability | Android Mechanism | Policy Status | Denied Fallback |
|---|---|---|---|
| **Contacts (Khata)** | `ActivityResultContracts.PickContact()` | Zero-permission system picker | Manual name & phone entry with duplicate check |
| **Photos / Media** | `ActivityResultContracts.PickVisualMedia()` | Zero-permission Android Photo Picker | Save entry without image attachment |
| **Files (CSV/PDF/XLS)** | Storage Access Framework (`OpenDocument`) | Zero-permission system document picker | Manual entry |
| **Camera** | Runtime `CAMERA` | Just-in-time on "Scan Receipt" only | Photo Picker or manual entry |
| **Notifications** | Runtime `POST_NOTIFICATIONS` (API 33+) | Just-in-time when user enables reminders | In-app reminders inbox |
| **Biometrics** | `BiometricPrompt` | Opt-in App Lock in Settings | OS screen lock |
| **Internet** | Install-time `INTERNET` | Minimal install-time | Offline viewing & future queued sync |
| **Location** | None | Prohibited in initial release | N/A |
| **SMS** | None | Strictly prohibited | N/A |
| **Call Logs** | None | Strictly prohibited | N/A |
| **Microphone** | None | Prohibited in initial release | Text input |

## 3. Privacy-Preserving Contact Import Flow (Digital Khata)
1. User taps **Import from Contacts** inside Digital Khata.
2. Operating system launches the native contact picker (`PickContact`); the app never sees unselected contacts.
3. Selected contact's name and phone number populate an explicit **Review Before Saving** modal showing the target workspace.
4. User verifies, edits if needed, and taps **Confirm & Save** (duplicate phone numbers in the same workspace are rejected).
5. User can edit or permanently delete any imported Khata contact record independently, or revoke OS access at any time.
6. Unrelated contact fields (private notes, emails, birthdays, call history, SMS) are never read or uploaded.

## 4. Notification Privacy
- All 8 notification categories (Transaction reminders, Bill due, Udhar payment, Invoice due, Budget warnings, Savings goal updates, Sync status, Security alerts) are modeled cleanly in `NotificationArchitecture.kt`.
- **Lock-Screen Privacy by Default**: `hideSensitiveAmountsOnLockScreen = true` ensures push payloads never leak currency amounts on lock screens unless the user explicitly opts out.
