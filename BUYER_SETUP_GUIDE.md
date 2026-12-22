# Wesal (وصال) — Buyer Setup Guide

This guide explains how a new owner/buyer takes control of **Wesal** (`com.wesal.messaging.wesalff549`) using their own Firebase and Supabase backends **without** relying on the original developer's private credentials.

> **Important Distinction**
> - **Current Developer Testing Backend (preserved intact in this repository):**
>   - Firebase Project: `wesal-ff549` (Project Number `88281940418`, Android App ID `1:88281940418:android:09cc7d6eff5f30b85f965b`, Firestore `(default)`)
>   - Supabase Project: `fdljfaohfwlqdcroxpen` (`https://fdljfaohfwlqdcroxpen.supabase.co`)
> - **Buyer's Future Production Backend:** Provision your own Firebase project, Supabase project, TURN account (e.g., Metered), and Google Play upload keystore by following the guides below.

---

## Step-by-Step Ownership Setup

1. **Choose Your Strategy**
   - **Option A — Transfer Existing Projects:** Original owner transfers ownership of Firebase `wesal-ff549` and Supabase `fdljfaohfwlqdcroxpen`, then rotates any server-side secrets.
   - **Option B — Fresh Backend (Recommended for White-Label/New Launch):** Create a new Firebase project and a new Supabase project using the guides below.

2. **Configure Firebase**
   - Follow [`FIREBASE_BUYER_SETUP.md`](./FIREBASE_BUYER_SETUP.md) to set up Google Sign-In, Firestore `(default)`, `firestore.rules`, `firestore.indexes.json`, Cloud Functions (`functions/index.js`), and Play Integrity App Check.

3. **Configure Supabase & TURN Relay**
   - Follow [`SUPABASE_BUYER_SETUP.md`](./SUPABASE_BUYER_SETUP.md) to create buckets (`wesal-voice`, `wesal-chat-media`, `wesal-statuses`, `wesal-avatars`), run SQL migrations, store server-side secrets, and deploy `media-gate` and `turn-ice`.

4. **Update Client Configuration**
   - Copy [`backend-config.example.properties`](./backend-config.example.properties) to `backend-config.properties` and enter your public `SUPABASE_URL` and `SUPABASE_ANON_KEY` (publishable key only).
   - Replace `app/google-services.json` with the file downloaded from your Firebase Android app.
   - Update expected identifiers inside `validateBackendConfig` in `app/build.gradle.kts` (and `applicationId` if rebranding).
   - Never put `SUPABASE_SERVICE_ROLE_KEY`, `sb_secret_*`, `METERED_API_KEY`, or `METERED_TURN_CREDENTIAL` inside Android files or `.env`.

5. **Configure Release Signing & Play Store**
   - Follow [`RELEASE_SIGNING_GUIDE.md`](./RELEASE_SIGNING_GUIDE.md) to generate your own upload keystore and register both Upload Key and Play App Signing SHA-1 / SHA-256 fingerprints in Firebase.

6. **Run Security & Pre-Launch Checks**
   - Review [`SECURITY_DEPLOYMENT_GUIDE.md`](./SECURITY_DEPLOYMENT_GUIDE.md) and complete [`BACKEND_HANDOVER_CHECKLIST.md`](./BACKEND_HANDOVER_CHECKLIST.md).

---

## Clean Import Verification Commands

```bash
./gradlew :app:validateBackendConfig :app:verifyCleanImport --console=plain
./gradlew :app:testDebugUnitTest --console=plain
./gradlew :app:assembleDebug --console=plain
./gradlew :app:lintDebug --console=plain
node --test supabase/functions/media-gate/media_gate_authz.test.mjs supabase/functions/turn-ice/turn_ice_authz.test.mjs
NODE_PATH=/usr/local/lib/node_modules node --check firestore.test.js
```
