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

- `app/google-services.json` registers the active debug keystore (`debug.keystore` / `debug.keystore.base64`) for `com.wesal.messaging.wesalff549`:
  - **SHA-1:** `F4:8B:F1:37:EE:C1:35:EF:73:80:93:73:93:50:51:D7:FC:13:27:71` (`f48bf137eec135ef73809373935051d7fc132771`)
  - **SHA-256:** `04:28:36:A4:DD:A1:38:80:C3:B7:B8:B3:83:F8:B2:ED:78:AE:BC:D9:5A:39:71:64:CF:CF:7F:5A:5C:D5:B1:FC`
- `:app:validateBackendConfig` fails the build if the active debug keystore SHA-1 is missing from `app/google-services.json` (`oauth_client[client_type=1]` for `com.wesal.messaging.wesalff549`). If Google Sign-In throws `DEVELOPER_ERROR` (code 10) on a buyer or CI build using a different certificate, register that certificate's SHA-1/SHA-256 in Firebase Console (`wesal-ff549` -> `com.wesal.messaging.wesalff549`) and re-download `app/google-services.json`.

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

### Buyer & Release Handover (Phase 3)
- `BUYER_SETUP_GUIDE.md` — Master ownership transfer & fresh-backend setup guide
- `FIREBASE_BUYER_SETUP.md` — Firebase project, Google OAuth, SHA fingerprints, Functions & App Check setup
- `SUPABASE_BUYER_SETUP.md` — Supabase buckets, private secrets, Edge Functions & TURN setup
- `RELEASE_SIGNING_GUIDE.md` — Upload keystore generation, CI env vars, Play App Signing & R8 guide
- `SECURITY_DEPLOYMENT_GUIDE.md` — Production security checklist & actual TLS (non-E2EE) disclosure
- `BACKEND_HANDOVER_CHECKLIST.md` — Sign-off checklist for buyer transfer & two-device QA
- `backend-config.example.properties` — Clean non-secret client config template

### Engineering & Architecture (Phases 1–2)
- `ARCHITECTURE.md` — Layered MVVM architecture, modular packages, listeners, Outbox & WebRTC flows
- `PROJECT_STRUCTURE.md` — Directory-by-directory map of the codebase
- `DATABASE_ARCHITECTURE.md` — Firebase vs Supabase split, Firestore cache vs Room evaluation, username policy
- `MESSAGING_LIFECYCLE.md` — 7-state monotonic delivery machine, retries, dedupe & TLS model
- `NOTIFICATION_ARCHITECTURE.md` — FCM lifecycle, channels, lock-screen privacy & cross-account protection
- `CALLS_ARCHITECTURE.md` — WebRTC signaling, `turn-ice`, audio/Bluetooth routing & cleanup
- `ENGINEERING_AUDIT.md` — Forensic audit findings and completed remediations
- `PERFORMANCE_REPORT.md` — Scoped listener, lazy observer, startup sync, and LazyColumn optimizations
- `ANDROID_COMPATIBILITY.md` — API 24–36 compatibility fixes, Photo Picker, PiP, and RTL layout guarantees
- `SECURITY_AUDIT.md` — Client PII/intent/receiver hardening & verified Firestore/Supabase rules
- `SUPABASE_SETUP.md` — Current test project (`fdljfaohfwlqdcroxpen`) reference & verification

