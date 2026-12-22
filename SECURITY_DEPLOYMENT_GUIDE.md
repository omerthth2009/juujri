# Security & Production Deployment Guide — Wesal (وصال)

## 1. Encryption Model Disclosure (Read Carefully)
- **In-Transit Security:** All connections to Firebase, Cloud Firestore, Supabase Storage, and Edge Functions enforce **TLS (HTTPS)** via `ConnectionSpec.MODERN_TLS` (`WesalHttpClients.kt`), `android:usesCleartextTraffic="false"`, and `network_security_config.xml`. Certificate validation is never disabled.
- **At-Rest Security:** Data is stored in Google Cloud Firestore and private Supabase Storage buckets protected by server-side access control (`firestore.rules`, `storage_setup.sql`, and `media-gate` / `turn-ice` Edge Functions).
- **Not End-to-End Encrypted (E2EE):** Wesal does **not** currently perform client-side E2EE key exchange for messages or media. Do not market TLS transport encryption as E2EE.

## 2. Pre-Launch Security Checklist
- [ ] **No Embedded Private Secrets:** Verify `backend-config.properties`, `app/google-services.json`, `.env.example`, and APK contents contain zero `SUPABASE_SERVICE_ROLE_KEY`, `sb_secret_*`, `METERED_API_KEY`, `METERED_TURN_CREDENTIAL`, or `*.jks` files (`:app:validateBackendConfig` enforces client config checks).
- [ ] **Release App Check (Play Integrity):** Confirm release builds use `PlayIntegrityAppCheckProviderFactory` (`app/src/release/java/com/example/data/ai/AppCheckProviderInstaller.kt`). **Play Integrity production verification is NOT yet verified until tested with a real Play Store / internal-testing build.**
- [ ] **Debug Token Hygiene:** `firebase-appcheck-debug` is scoped to `debugImplementation` and `app/src/debug` only. Rotate or replace the debug token in Firebase Console before handover and never add debug tokens to release builds.
- [ ] **Manifest & Component Exposure:**
  - `MainActivity`: `exported="true"` (launcher + `wesal://u/*` deep link sanitized via `sanitizeLaunchId` / `extractValidQrUsername`).
  - `FileProvider`: `exported="false"`, `grantUriPermissions="true"`, scoped to `shared_files/` and `media_cache/`.
  - `WesalMessagingService`: `exported="false"`.
  - `CallNotificationActionReceiver`: `exported="false"`, checks `EXTRA_EXPECTED_UID` against active Firebase user.
- [ ] **Backup & Data Extraction Rules:** `backup_rules.xml` and `data_extraction_rules.xml` back up only `datastore/wesal_prefs.preferences_pb` and explicitly exclude `datastore/wesal_session_prefs.preferences_pb` and all `sharedpref` files.
- [ ] **Firestore & Supabase Rules Deployment:** Deploy `firestore.rules` (enforces 4-char new usernames, preserves legacy 3-char handles) and verify `supabase/functions/media-gate` & `turn-ice` reject unauthenticated and unauthorized calls.
- [ ] **Cloud Functions FCM Alignment:** Deploy updated `functions/index.js` so push payloads carry `visibility: "PRIVATE"` (messages), `visibility: "PUBLIC"` (calls), `isGroup`, `callType`, `isVideo`, and `groupCall`.
- [ ] **PII & Error Logging:** `FirestoreErrorHandler.kt` redacts email addresses and gates `Log.e` behind `BuildConfig.DEBUG`. `WesalErrorMapper.kt` returns safe Arabic/English errors without raw stack traces.
