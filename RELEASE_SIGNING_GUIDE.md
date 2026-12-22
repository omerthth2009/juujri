# Release Signing Guide — Wesal (وصال)

## 1. Current Signing Configuration (`app/build.gradle.kts`)
- **Debug builds (`debugConfig`):** Uses repository-root `debug.keystore` (restorable from tracked `debug.keystore.base64` via `base64 -d debug.keystore.base64 > debug.keystore`).
  - Verified Debug SHA-1: `F4:8B:F1:37:EE:C1:35:EF:73:80:93:73:93:50:51:D7:FC:13:27:71`
  - Verified Debug SHA-256: `04:28:36:A4:DD:A1:38:80:C3:B7:B8:B3:83:F8:B2:ED:78:AE:BC:D9:5A:39:71:64:CF:CF:7F:5A:5C:D5:B1:FC`
- **Release builds (`release`):** Reads credentials from environment variables (**never commit `*.jks` or passwords!**):
  - `KEYSTORE_PATH` (defaults to `${rootDir}/my-upload-key.jks`)
  - `STORE_PASSWORD`
  - `KEY_PASSWORD`
  - `keyAlias = "upload"`
- **R8 & Resource Shrinking:** Enabled on release (`isMinifyEnabled = true`, `isShrinkResources = true`, `proguard-rules.pro`).

## 2. Generate a Buyer Upload Keystore
```bash
keytool -genkeypair -v \
  -keystore my-upload-key.jks \
  -alias upload \
  -keyalg RSA \
  -keysize 2048 \
  -validity 10000
```

Extract its fingerprints and register them in Firebase Console (for Google Sign-In & Play Integrity):
```bash
keytool -list -v -keystore my-upload-key.jks -alias upload
```

## 3. Build Release APK / App Bundle (AAB)
```bash
export KEYSTORE_PATH="/secure/path/to/my-upload-key.jks"
export STORE_PASSWORD="YOUR_STORE_PASSWORD"
export KEY_PASSWORD="YOUR_KEY_PASSWORD"

./gradlew :app:bundleRelease --console=plain
./gradlew :app:assembleRelease --console=plain
```

Outputs:
- AAB: `app/build/outputs/bundle/release/app-release.aab`
- APK: `app/build/outputs/apk/release/app-release.apk`

## 4. Google Play App Signing (Critical!)
After uploading the first AAB to Google Play Console with Play App Signing enabled, Google re-signs installs with a separate **App Signing Key**. Copy **both SHA-1 and SHA-256** from **Play Console → Setup → App Integrity → App signing key certificate** and register them inside Firebase Console → Project Settings → Your Android App, then re-download `app/google-services.json`. Otherwise Google Sign-In (`CredentialManager`) will return `DEVELOPER_ERROR` (code 10) for Play Store users.

## 5. Current Build Environment Blocker
In this cloud build container, `my-upload-key.jks`, `STORE_PASSWORD`, and `KEY_PASSWORD` are intentionally **not** provisioned; therefore signed release APK/AAB packaging is `BLOCKED` until the owner/buyer supplies their upload keystore via secure CI/environment variables.
