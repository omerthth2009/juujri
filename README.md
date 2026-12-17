# Wesal (وصال) — Commercial Handover & Engineering Guide

**Package ID:** `com.wesal.messaging.wesalff549`  
**Min / Target / Compile SDK:** `24` (Android 7.0) / `36` (Android 15/16+) / `36.1`  
**Firebase Project:** `wesal-ff549` (`(default)` Firestore database)  
**Supabase Project:** `fdljfaohfwlqdcroxpen`

---

## 1. Quick Build & Verification Commands

```bash
# 1. Verify backend consistency & tracked debug keystore integrity
./gradlew :app:validateBackendConfig :app:verifyCleanImport --console=plain

# 2. Compile Debug APK
./gradlew :app:assembleDebug --console=plain

# 3. Run full JVM + Robolectric test suite
./gradlew :app:testDebugUnitTest --console=plain

# 4. Run Android Lint
./gradlew :app:lintDebug --console=plain

# 5. Run Supabase Edge Function authorization tests
node --test supabase/functions/media-gate/media_gate_authz.test.mjs supabase/functions/turn-ice/turn_ice_authz.test.mjs

# 6. Syntax-check Firestore security rules test harness
NODE_PATH=/usr/local/lib/node_modules node --check firestore.test.js
```

---

## 2. Google Sign-In & Debug Keystore Note (Important for Buyers/Developers)

- `app/google-services.json` currently registers the legacy debug SHA-1 `55:5F:DB:BF:BA:A7:A9:94:7F:04:2A:92:73:DA:4A:EB:F8:C6:2D:C4`, whereas the active container `debug.keystore` (`debug.keystore.base64`) has:
  - **SHA-1:** `4C:A9:AB:68:C8:D8:9B:62:B7:10:77:16:0C:60:F5:2F:C2:EA:D8:77`
  - **SHA-256:** `A9:8B:34:BB:91:6F:0E:9C:86:E3:64:37:7A:64:D3:B1:F7:12:C1:50:70:FA:2B:14:F1:67:19:E4:34:91:0F:34`
- `:app:validateBackendConfig` intentionally emits a warning when the active debug SHA-1 differs from `app/google-services.json` until added in Firebase Console (`wesal-ff549` -> `com.wesal.messaging.wesalff549`). If Google Sign-In throws `DEVELOPER_ERROR` (code 10) on a developer build, register the active debug keystore SHA-1/SHA-256 (or the buyer's upload/Play App Signing certificate fingerprints) in Firebase Console and re-download `app/google-services.json`.

---

## 3. Commercial Ownership Transfer Checklist

1. **Firebase Transfer / Provisioning:**
   - Grant Owner access or update project ownership for `wesal-ff549`, OR update `app/google-services.json`, `app/src/main/res/values/firebase_applet_config.xml`, and `validateBackendConfig` expectations in `app/build.gradle.kts`.
   - Deploy security rules and indexes via `firebase deploy --only firestore:rules,firestore:indexes,storage`.
   - Enable **Play Integrity** under Firebase App Check for release builds.
2. **Supabase & TURN Edge Functions:**
   - Ensure secrets are provisioned server-side in Supabase (`SUPABASE_URL`, `SUPABASE_SERVICE_ROLE_KEY`, `FIREBASE_PROJECT_ID=wesal-ff549`, `FIRESTORE_DATABASE_ID=(default)`, plus `METERED_API_KEY` + `METERED_APP_DOMAIN` or `METERED_TURN_USERNAME` + `METERED_TURN_CREDENTIAL`).
   - Run SQL migration `supabase/migrations/20260101000000_storage_setup.sql` and deploy `media-gate` & `turn-ice` (`supabase functions deploy media-gate turn-ice --no-verify-jwt`).
   - Copy `backend-config.example.properties` to `backend-config.properties` if targeting a new Supabase ref (never put private keys inside client config).
3. **Release Signing & Google Play:**
   - Supply `KEYSTORE_PATH`, `STORE_PASSWORD`, and `KEY_PASSWORD` via CI environment variables (`keyAlias = "upload"`).
   - Register both Upload Key and Play App Signing SHA-1 / SHA-256 certificates in Firebase Console so Google Sign-In (`CredentialManager`) works in production Play Store builds.

---

## 4. Documentation Index

- `ARCHITECTURE.md` — Layered MVVM architecture, modular packages, listeners, Outbox & WebRTC flows
- `PROJECT_STRUCTURE.md` — Directory-by-directory map of the codebase
- `ENGINEERING_AUDIT.md` — Forensic audit findings and completed remediations
- `PERFORMANCE_REPORT.md` — Scoped listener, lazy observer, startup sync, and LazyColumn optimizations
- `ANDROID_COMPATIBILITY.md` — API 24–36 compatibility fixes, Photo Picker, PiP, and RTL layout guarantees
- `SECURITY_AUDIT.md` — Client PII/intent/receiver hardening & verified Firestore/Supabase rules
