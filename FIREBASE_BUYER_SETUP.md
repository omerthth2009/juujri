# Firebase Buyer Setup Guide — Wesal (وصال)

## Developer Test Backend vs Buyer Backend
| Setting | Current Test Backend | Buyer Production Backend |
| :--- | :--- | :--- |
| Project ID | `wesal-ff549` | `YOUR_FIREBASE_PROJECT_ID` |
| Project Number | `88281940418` | `YOUR_PROJECT_NUMBER` |
| Android Package | `com.wesal.messaging.wesalff549` | Keep or update `applicationId` |
| Android App ID | `1:88281940418:android:09cc7d6eff5f30b85f965b` | From your Firebase Console |
| Firestore Database | `(default)` | `(default)` |

---

## 1. Create Project & Android App
1. Open [Firebase Console](https://console.firebase.google.com/) and create a new project.
2. Enable **Google Analytics / Crashlytics** (optional but recommended).
3. Add an Android app using your package name (`applicationId` in `app/build.gradle.kts`).
4. Register SHA-1 and SHA-256 fingerprints for **all** signing certificates:
   - Your local/CI debug keystore (`keytool -list -v -keystore debug.keystore -alias androiddebugkey`)
   - Your release upload keystore (`keytool -list -v -keystore my-upload-key.jks -alias upload`)
   - Your Google Play App Signing certificate (from Play Console → App Integrity)
5. Download the generated `google-services.json` and place it at `app/google-services.json`.

## 2. Enable Authentication (Google Sign-In)
1. In Firebase Console → **Authentication → Sign-in method**, enable **Google**.
2. Confirm a **Web OAuth client (`client_type: 3`)** exists inside `app/google-services.json` (required by Jetpack `CredentialManager`).
3. Confirm an **Android OAuth client (`client_type: 1`)** exists matching your package name and active keystore SHA-1.

## 3. Configure Firestore `(default)`
1. Create the `(default)` Cloud Firestore database in your target region.
2. Verify `app/src/main/res/values/firebase_applet_config.xml` has:
   ```xml
   <string name="firestore_database_id" translatable="false">(default)</string>
   ```
3. Deploy rules and indexes:
   ```bash
   firebase use YOUR_FIREBASE_PROJECT_ID
   firebase deploy --only firestore:rules,firestore:indexes,storage
   ```
4. Note: `firestore.rules` enforces a **4-character minimum** for new `/usernames` claims while preserving legacy 3-character handles for reads/deletes/unchanged profile updates.

## 4. Deploy Firebase Cloud Functions (`functions/index.js`)
The 2nd-Gen Cloud Functions handle message/call/contact-request FCM push notifications, expired story cleanup, and account deletion cleanup.
1. Upgrade your Firebase project to **Blaze** (required for scheduled functions and outbound HTTP requests).
2. Configure server-side environment secrets for `expireOldStories` if deleting expired Supabase status files:
   - `SUPABASE_URL=https://YOUR_SUPABASE_PROJECT_REF.supabase.co`
   - `SUPABASE_SERVICE_ROLE_KEY=YOUR_SUPABASE_SERVICE_ROLE_KEY` (server-side only!)
3. Deploy functions:
   ```bash
   cd functions && npm install
   firebase deploy --only functions
   ```

## 5. Enable Firebase App Check (Play Integrity)
1. In Firebase Console → **App Check**, register your Android app with **Play Integrity** (release builds already install `PlayIntegrityAppCheckProviderFactory` in `app/src/release/java/com/example/data/ai/AppCheckProviderInstaller.kt`).
2. For debug builds, register **your own** debug token in Firebase Console and supply it via `FIREBASE_APPCHECK_DEBUG_TOKEN` in your local untracked `.env` or CI environment variables (consumed cleanly via `BuildConfig.FIREBASE_APPCHECK_DEBUG_TOKEN`; never ship debug tokens in release builds).
3. Test in **Unenforced (Metrics)** mode first, then enable **Enforcement** once valid Play Integrity traffic is confirmed.

## 6. Update Build Validator Expectations
When migrating off `wesal-ff549`, update the expected constants in the `validateBackendConfig` task inside `app/build.gradle.kts` (`expectedFirebaseProjectId`, `expectedFirebaseProjectNumber`, `expectedAndroidAppId`, `expectedPackageName`, `expectedWebClientId`) so automated CI verification matches your new project.
