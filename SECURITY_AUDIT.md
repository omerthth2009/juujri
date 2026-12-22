# Wesal (وصال) — Security & Privacy Audit

**Audit Scope:** Client Android source code, Manifest/Network config, ProGuard rules, Firestore rules (`firestore.rules`), Storage rules (`storage.rules`), and Supabase Edge Functions (`media-gate`, `turn-ice`).

---

## 1. Client-Side Security Hardening Implemented

### A. PII Redaction in Error Telemetry (`FirestoreErrorHandler.kt`)
- **Finding:** `handleFirestoreError(...)` previously inserted raw `currentUser.email` and `provider.email` into JSON strings and emitted unconditional `Log.e("FirestoreError", ...)` in all builds.
- **Remediation:**
  - Stripped `email` and `provider.email` fields from diagnostic JSON while retaining non-PII `userId`, `providerId`, `emailVerified`, and `tenantId`.
  - Gated `Log.e("FirestoreError", ...)` behind `if (BuildConfig.DEBUG)`.

### B. Deep-Link & Intent Extra Validation (`MainActivity.kt`)
- **Finding:** Notification launch extras (`chatId`, `messageId`, `callId`) and `wesal://u/<username>` deep links lacked strict format enforcement prior to entering state.
- **Remediation:**
  - Added `sanitizeLaunchId(...)` enforcing `^[A-Za-z0-9_\\-]{1,128}$` on `chatId`, `messageId`, and `callId`.
  - Added `extractValidQrUsername(...)` validating `wesal://u/<username>` strictly through `UsernamePolicy.validate(...)` and stripping fragments/queries.

### C. BroadcastReceiver ANR & Timeout Protection (`CallNotificationActionReceiver.kt`)
- **Finding:** `ACTION_DECLINE_CALL` invoked `goAsync()` and `rejectCall` without timeout or structured failure isolation.
- **Remediation:**
  - Validated `callId` with `sanitizeCallId(...)` before dispatching work.
  - Wrapped `rejectCall(callId)` inside `withTimeoutOrNull(8_000L)` and `runCatching` (re-throwing `CancellationException`), ensuring `pendingResult.finish()` executes reliably inside `finally`.

### D. Network & Release Binary Hardening
- Enforced `android:usesCleartextTraffic="false"` and `@xml/network_security_config` in `AndroidManifest.xml`.
- Verified R8 minification & resource shrinking (`isMinifyEnabled = true`, `isShrinkResources = true`) with explicit keep rules in `app/proguard-rules.pro` for Firestore POJOs, WebRTC, WorkManager, Credential Manager, and Messaging services.

---

## 2. Backend Security Controls Audited (Preserved Intact)

### A. Cloud Firestore Security Rules (`firestore.rules`)
- Default deny; every collection requires `request.auth != null`.
- Document IDs validated via `isValidId` (`^[a-zA-Z0-9_\\-]+$`, `1..128`).
- Strict field allowlists (`keys().hasOnly(...)`) on user profiles, usernames registry, backups, restored messages, sessions, outbox, chats, messages, group activities, invites, statuses, calls, peer signals, reports, and contact requests.
- Group/Channel access & admin-only actions (`CHANNEL` posting restrictions, `adminIds` checks, atomic `inviteRedemptions`), status privacy (`audienceUids` / `excludedViewerIds`), and terminal-status immutability on `calls`.

### B. Supabase Storage & Edge Functions (`media-gate`, `turn-ice`, `storage_setup.sql`)
- All sensitive media buckets (`wesal-voice`, `wesal-chat-media`, `wesal-statuses`) are **private** (`public = false`) with RLS denying direct anon/authenticated access; only `wesal-avatars` uses public URLs while uploads/deletes stay strictly owner-gated.
- Both `media-gate` and `turn-ice` validate Firebase RS256 ID tokens via Google's official JWKS endpoint, cross-check `FIREBASE_PROJECT_ID == "wesal-ff549"` and `FIRESTORE_DATABASE_ID == "(default)"`, and query Firestore with the caller's token to verify conversation/call/status authorization before minting signed URLs or returning Metered TURN secrets.
- `SUPABASE_SERVICE_ROLE_KEY` and `METERED_*` credentials reside strictly in Supabase Edge Function secrets and never enter `backend-config.properties` or Android APKs (explicitly asserted by Gradle task `validateBackendConfig`).

---

## 3. Phase 2 Security Hardening Additions
- **Shared Pooled TLS Networking (`WesalHttpClients.kt`):** All Edge Function (`media-gate`, `turn-ice`) and media transfer calls share a pooled `OkHttpClient` enforcing `ConnectionSpec.MODERN_TLS`, explicit connect/read/write/call timeouts, `X-Idempotency-Key`, and bounded exponential backoff with jitter. `SSLException` / certificate errors and `401`/`403`/`404` are **never** retried blindly.
- **Actual Encryption Model:** Traffic is protected in transit by **TLS (HTTPS)** and at rest by cloud storage/Firestore security rules. Messages and media are **NOT end-to-end encrypted (E2EE)** with client-only keys; TLS must never be represented as E2EE.
- **Username Minimum Policy (`firestore.rules` + `UsernamePolicy`):** New `/usernames/{normalizedUsername}` claims require 4–30 chars (`isValidNewUsernameKey`). Legacy 3-char handles remain readable, deletable, and valid in unchanged profile updates (`isValidUsernameKey` + `UsernamePolicy.validateExisting`) without silent mutation.
- **Cross-Account Notification & Worker Isolation:**
  - `WesalNotificationHelper` embeds `EXTRA_EXPECTED_UID` on message, incoming-call, and missed-call intents, enforces `VISIBILITY_PRIVATE` with generic public lock-screen versions on messages and missed calls, and deduplicates message IDs in a bounded LRU cache cleared on sign-out.
  - `CallNotificationActionReceiver` checks `isExpectedAccountMatch(expectedUid, activeUid)` before invoking `rejectCall`.
  - `MessageOutboxWorker` explicitly propagates `expectedUid` across immediate and delayed WorkManager scheduling.
- **Bilingual Error Sanitization (`WesalErrorMapper.kt`):** Centralizes Arabic/English error messages, prevents raw SDK exception strings from reaching UI, preserves security/TLS/permission failures as `isSecurityFailure = true`, and adds `ErrorAlertDeduplicator` to prevent repeated alert storms.
- **Verification Scope:** Unit tests (`Phase2BackendReliabilityTest`), Edge Function tests (`node --test`), and rules syntax (`node --check firestore.test.js`) run locally. Live Firestore emulator, live FCM delivery, live Supabase upload, and live two-device WebRTC calls are **`NOT RUN`** in this container.

