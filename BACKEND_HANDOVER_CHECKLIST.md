# Backend Handover Checklist — Wesal (وصال)

Use this checklist during ownership transfer or white-label deployment to a buyer's backend.

## Firebase
- [ ] Ownership of Firebase project `wesal-ff549` transferred **OR** new Firebase project created.
- [ ] Google Sign-In enabled in Firebase Authentication.
- [ ] SHA-1 & SHA-256 registered for Debug, Upload, and Play App Signing keys.
- [ ] `app/google-services.json` matches target project, package name, Web OAuth client (`client_type: 3`), and Android OAuth clients (`client_type: 1`).
- [ ] `app/src/main/res/values/firebase_applet_config.xml` uses `(default)`.
- [ ] `firestore.rules` and `firestore.indexes.json` deployed and verified with Firebase Rules Emulator (`firestore.test.js`).
- [ ] `functions/index.js` deployed with `SUPABASE_URL` and `SUPABASE_SERVICE_ROLE_KEY` server secrets.
- [ ] Firebase App Check configured with **Play Integrity** for release builds and tested on a real Play-installed build.
- [ ] Developer's old debug App Check token revoked/replaced.

## Supabase & TURN
- [ ] Ownership of Supabase project `fdljfaohfwlqdcroxpen` transferred **OR** new Supabase project created.
- [ ] SQL migration `supabase/migrations/20260101000000_storage_setup.sql` applied (`wesal-voice`, `wesal-chat-media`, `wesal-statuses`, `wesal-avatars`).
- [ ] Private Supabase secrets set (`FIREBASE_PROJECT_ID`, `FIRESTORE_DATABASE_ID`, `SUPABASE_URL`, `SUPABASE_SERVICE_ROLE_KEY`, plus Metered TURN secrets).
- [ ] `media-gate` and `turn-ice` deployed with `--no-verify-jwt`.
- [ ] Edge Function tests pass: `node --test supabase/functions/media-gate/media_gate_authz.test.mjs supabase/functions/turn-ice/turn_ice_authz.test.mjs`.
- [ ] `backend-config.properties` contains only public `SUPABASE_URL` and `SUPABASE_ANON_KEY` (publishable key).

## Android Build & QA
- [ ] `validateBackendConfig` updated if changing project IDs, package ID, or Supabase ref, and passes.
- [ ] Release keystore generated and configured solely through CI environment variables.
- [ ] Signed release AAB/APK built, uploaded to Google Play Internal Testing, and smoke-tested on **two physical Android devices** (Google Sign-In, messaging, offline queue, media upload/download, FCM push on locked screen/cold start, 1:1 audio/video WebRTC call over cellular/Wi-Fi, Bluetooth routing, account switching).
