# Wesal (وصال) — Clean GitHub Import & Backend Verification Guide

This procedure verifies a clean clone/import of Wesal in **any** Google AI Studio workspace, Android Studio environment, or CI runner **without invoking Firebase provisioning (`ProvisionFirebase`) or creating any new Firebase/Supabase project**.

## 1. Single Authoritative Configuration Map

| Concern | Single Authoritative File (Tracked in GitHub) | Expected Value |
|---|---|---|
| Android `applicationId` | `app/build.gradle.kts` | `com.wesal.messaging.wesalff549` |
| Firebase Project & OAuth | `app/google-services.json` | Project `wesal-ff549` (`88281940418`), Android App ID `1:88281940418:android:09cc7d6eff5f30b85f965b`, Web OAuth `88281940418-s96d4im4tfvbt0am8tgjr333ohu6q3eu.apps.googleusercontent.com` |
| Firestore Database ID | `app/src/main/res/values/firebase_applet_config.xml` & `firebase.json` | `(default)` |
| Supabase Client URL & Publishable Key | `backend-config.properties` | `https://fdljfaohfwlqdcroxpen.supabase.co` & `sb_publishable_HtPkF9lBmXfhqV1LhQH4cw_JLu61cFq` |
| Supabase Project Ref & Edge Function Config | `supabase/config.toml` | `project_id = "fdljfaohfwlqdcroxpen"`, `[functions.media-gate] verify_jwt = false` |
| Debug Signing Certificate | `debug.keystore.base64` -> `debug.keystore` | Alias `androiddebugkey`, SHA-1 `55:5F:DB:BF:BA:A7:A9:94:7F:04:2A:92:73:DA:4A:EB:F8:C6:2D:C4` |

Conflicting `.env` or environment variable overrides for `SUPABASE_URL` / `SUPABASE_ANON_KEY`, `googleServices.missing.passthrough=true`, and any missing/mismatched `app/google-services.json` automatically fail the Gradle build via `validateBackendConfig`.

---

## 2. Clean Import Verification Procedure (Zero Backend Creation)

1. **Import from GitHub** into any AI Studio workspace or local machine.
   - **NEVER** click/run AI Studio `ProvisionFirebase` / Firebase setup wizard — `app/google-services.json` and `firebase_applet_config.xml` are already tracked.
   - **NEVER** add `SUPABASE_URL` or `SUPABASE_ANON_KEY` to `.env` or AI Studio Secrets (`backend-config.properties` is authoritative).
   - **NEVER** add `SUPABASE_SERVICE_ROLE_KEY` or `sb_secret_*` to `.env` or client files.
2. **Materialize Debug Keystore (if `debug.keystore` is absent):**
   ```bash
   base64 -d debug.keystore.base64 > debug.keystore
   ```
3. **Run Automated Clean-Import & Consistency Validation:**
   ```bash
   gradle verifyCleanImport
   ```
   This task (`validateBackendConfig` + keystore integrity check) validates every Firebase & Supabase identifier across `app/build.gradle.kts`, `app/google-services.json`, `firebase_applet_config.xml`, `firebase.json`, `backend-config.properties`, `supabase/config.toml`, `supabase/functions/media-gate/index.ts`, `gradle.properties`, and `debug.keystore.base64`.
4. **Run Unit & Backend Parity Tests:**
   ```bash
   gradle :app:testDebugUnitTest
   ```
5. **Build Debug APK (runs `validateBackendConfig` automatically on `preBuild`):**
   ```bash
   gradle :app:assembleDebug
   ```

---

## 3. Debug vs Release Signing Requirements

### Debug Signing (Active in Debug Builds)
- Keystore file: `debug.keystore` (decoded from `debug.keystore.base64`), alias `androiddebugkey`.
- Fingerprints:
  - **SHA-1:** `55:5F:DB:BF:BA:A7:A9:94:7F:04:2A:92:73:DA:4A:EB:F8:C6:2D:C4` (`555fdbbfbaa7a9947f042a9273da4aebf8c62dc4`)
  - **SHA-256:** `CB:89:28:B8:89:0C:41:33:27:22:14:73:46:AD:E0:84:4D:62:C2:BA:24:C2:CF:D8:E3:0D:16:5F:19:84:F5:2F`
- Both SHA-1 and SHA-256 must be registered in Firebase Console -> Project `wesal-ff549` -> Android app `com.wesal.messaging.wesalff549` (`1:88281940418:android:09cc7d6eff5f30b85f965b`), followed by downloading the updated `app/google-services.json`.

### Release Signing (Separate Production Requirement)
- `app/build.gradle.kts` (`signingConfigs.release`) reads:
  - `KEYSTORE_PATH` (default `${rootDir}/my-upload-key.jks`, never committed)
  - `STORE_PASSWORD`, `KEY_PASSWORD`, alias `upload`
- Before distributing a Release APK/AAB:
  1. Register your **Upload Key** SHA-1 & SHA-256 (and, if using Google Play App Signing, the **Play App Signing** SHA-1 & SHA-256) in Firebase Console (`wesal-ff549`).
  2. Ensure `recaptcha_site_key` in `app/src/main/res/values/firebase_applet_config.xml` is populated for Release Firebase App Check (or Play Integrity if configured) before enforcing strict App Check on release builds.

---

## 4. Supabase `media-gate` Server Verification & Deployment
Server secrets live strictly on Supabase (`fdljfaohfwlqdcroxpen`):
```bash
supabase link --project-ref fdljfaohfwlqdcroxpen
supabase secrets set \
  FIREBASE_PROJECT_ID=wesal-ff549 \
  FIRESTORE_DATABASE_ID="(default)"
supabase functions deploy media-gate --no-verify-jwt
```
`SUPABASE_URL` and `SUPABASE_SERVICE_ROLE_KEY` are injected automatically by Supabase on Edge Function execution and never leave the server.
