# Downloading the Wesal Android APK from GitHub

Wesal includes the verified debug-signed APK directly in the repository at **`APK YU/Wesal.apk`** and uses GitHub Actions (`.github/workflows/build-apk.yml`) to validate backend configuration, run the unit/Robolectric test suite, rebuild and verify the APK, upload it as a downloadable artifact, and update **`APK YU/Wesal.apk`** when repository write permissions allow.

**Private keystores, passwords, and backend secrets are never committed to the repository.**

## 1. Install directly from the repository

You can download `APK YU/Wesal.apk` directly from the repository file browser on GitHub (`APK YU/Wesal.apk` -> **Download raw file**).

## 2. Push changes to GitHub

1. Create or open your GitHub repository.
2. Confirm that `debug.keystore.base64` and `APK YU/Wesal.apk` are tracked, while `debug.keystore`, `*.jks`, other `*.apk`, `*.aab`, `*.sha256`, and `.env` remain ignored (enforced by `.gitignore`).
3. Push your changes to the `main` branch:
   ```bash
   git add .
   git commit -m "Update Wesal repository and APK YU/Wesal.apk"
   git push origin main
   ```

> For automatic commit-back of `APK YU/Wesal.apk` by GitHub Actions, ensure **Settings -> Actions -> General -> Workflow permissions** is set to **Read and write permissions**.

## 3. Download from GitHub Actions Artifacts

1. Open the **Actions** tab in your GitHub repository.
2. Select **Build Wesal Android APK** (or click **Run workflow** to trigger `workflow_dispatch` manually).
3. Open the latest successful run and review the summary:
   - Package ID: `com.wesal.messaging.wesalff549`
   - Version: `1.0` (`versionCode` `1`)
   - File: `APK YU/Wesal.apk`
   - Verified signing certificate fingerprints, packaged ABIs, size, and SHA-256 checksum
4. Under **Artifacts**, download **`Wesal-Android-APK`** (retained for **30 days**), containing:
   - `APK YU/Wesal.apk`
   - `app/build/outputs/apk/debug/app-debug.apk.sha256`

## 4. Verify the SHA-256 checksum

- **Linux / macOS:**
  ```bash
  sha256sum "APK YU/Wesal.apk"
  ```
- **Windows (PowerShell):**
  ```powershell
  Get-FileHash ".\APK YU\Wesal.apk" -Algorithm SHA256
  ```

Compare the output against the SHA-256 recorded in the workflow summary or `app-debug.apk.sha256`.

## 5. Debug APK vs. Production-Signed Release APK

- **Debug APK (`APK YU/Wesal.apk`):**
  - Signed with the repository's shared debug key (`debug.keystore.base64` -> `debugConfig`).
  - Matches the SHA-1 registered in `app/google-services.json` for Google Sign-In during development and QA testing.
  - Suitable for sideloading and testing; **not** minified or signed for Google Play Store distribution.
- **Production Release APK / AAB:**
  - Configured in `app/build.gradle.kts` with R8 minification (`isMinifyEnabled = true`), resource shrinking (`isShrinkResources = true`), and `signingConfigs.release`.
  - Requires your private upload keystore (`KEYSTORE_PATH` / `my-upload-key.jks`), `STORE_PASSWORD`, and `KEY_PASSWORD` supplied outside git (for example, in GitHub Repository Secrets for CI release workflows).
  - Before distributing a release build with Google Sign-In, register the release keystore's SHA-1 and SHA-256 fingerprints in the Firebase Console (`wesal-ff549`).
