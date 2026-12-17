# Wesal (وصال) — Android Compatibility Report (API 24 – 36)

**Minimum SDK:** `24` (Android 7.0 Nougat)  
**Target SDK:** `36` (Android 15/16+)  
**Compile SDK:** `36.1`  
**Java / Kotlin Bytecode Target:** Java 11 (`sourceCompatibility = VERSION_11`, `targetCompatibility = VERSION_11`)

---

## 1. API-Level & Hardware Compatibility Fixes

### A. Pre-API-28 Bitmap Decoding & EXIF Orientation (`MediaCompressor.kt`)
- **Defect Resolved:** Below Android 9 (API 28), `MediaCompressor.decodeScaledBitmap` previously called `BitmapFactory.decodeStream(stream)` without downsampling or EXIF rotation, creating OOM risks on 12MP–48MP camera images and rotated photos on Android 7.0–8.1 devices (API 24–27).
- **Fix Implemented:**
  1. Added `calculateInSampleSize(rawWidth, rawHeight, maxDimension)` using power-of-two subsampling.
  2. Added two-pass `inJustDecodeBounds = true` sizing + `ExifInterface(InputStream)` orientation lookup (API 24+ safe) before decoding the subsampled bitmap and applying `rotateAndFlipBitmap(...)`, recycling intermediate bitmaps cleanly.

### B. Cleartext Traffic & Transport Security (`AndroidManifest.xml` & `network_security_config.xml`)
- Added `/app/src/main/res/xml/network_security_config.xml` with `<base-config cleartextTrafficPermitted="false" />`.
- Configured `android:usesCleartextTraffic="false"` and `android:networkSecurityConfig="@xml/network_security_config"` in `AndroidManifest.xml`.
- Ensures Android 7.0–15+ uniformly reject accidental HTTP traffic in favor of TLS/HTTPS.

### C. Adaptive & Runtime Permission Handling
- **Android 13+ (`POST_NOTIFICATIONS` / Photo Picker):**
  - Uses zero-permission `ActivityResultContracts.PickVisualMedia` instead of broad storage permissions (`READ_EXTERNAL_STORAGE`, `READ_MEDIA_IMAGES`, `READ_MEDIA_VIDEO`), complying with Android 13–15 scoped storage & Google Play Photo Picker rules.
  - Notification permission requests happen cleanly via `ActivityResultContracts.RequestPermission()`.
- **Android 12+ (`BLUETOOTH_CONNECT`):**
  - `WebRtcCallManager` guards Bluetooth audio routing with `Build.VERSION.SDK_INT < Build.VERSION_CODES.S || hasPermission(Manifest.permission.BLUETOOTH_CONNECT)` so Android 7–11 and Android 12–15+ operate safely without `SecurityException`.
- **Android 8.0+ Picture-in-Picture (`MainActivity`):**
  - `supportsPictureInPicture="true"` guarded with `if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O)` inside `enterVideoPipMode()`.

### D. Responsive & RTL Layout Compatibility
- `MainActivity` enforces RTL (`LayoutDirection.Rtl`) with safe `enableEdgeToEdge` bar styling.
- `MainShellScreen` and `GuestAppShell` use `BoxWithConstraints` (`maxWidth >= 600.dp`) to switch automatically between bottom glass dock (phones) and `NavigationRail` (tablets/foldables).
- All interactive controls maintain `48.dp` minimum touch targets (`WesalDimens.TouchMin`).
