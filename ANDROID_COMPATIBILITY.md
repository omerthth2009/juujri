# Wesal (وصال) — Android Compatibility Report (API 24 – 36)

**Minimum SDK:** `24` (Android 7.0 Nougat)  
**Target SDK:** `36` (Android 15/16)  
**Compile SDK:** `36.1`  
**Java / Kotlin Bytecode Target:** Java 11 (`sourceCompatibility = VERSION_11`, `targetCompatibility = VERSION_11`)

---

## 1. Android 12–16 (API 31–36) Hardening Applied in Phase 1

### A. Elimination of Notification Trampoline (`WesalNotificationHelper.kt`, `CallNotificationActionReceiver.kt`, `MainActivity.kt`)
- **Defect Resolved:** On Android 12+ (API 31+), invoking `startActivity(...)` from a `BroadcastReceiver` when tapping a notification action is blocked as a notification trampoline. Previously, `WesalNotificationHelper.showIncomingCallNotification` built its Accept action via `PendingIntent.getBroadcast` -> `CallNotificationActionReceiver` -> `context.startActivity(MainActivity)`.
- **Fix Implemented:**
  - `WesalNotificationHelper.showIncomingCallNotification` now builds `acceptPending` directly via `PendingIntent.getActivity(context, ..., MainActivity::class.java, FLAG_UPDATE_CURRENT or FLAG_IMMUTABLE)` with explicit package scoping, `ACTION_ACCEPT_CALL`, `EXTRA_CALL_ID`, and `EXTRA_AUTO_ACCEPT = true`.
  - `CallNotificationActionReceiver` no longer launches `MainActivity` from background broadcast execution; `ACTION_DECLINE_CALL` performs bounded asynchronous Firestore rejection (`goAsync()` + timeout).
  - `MainActivity.extractLaunchTarget` cancels the incoming call notification as soon as `callId` is extracted.
  - Verified by `Phase1EngineeringHardeningTest` on Robolectric SDK 36.

### B. Android 12+ Auto-Enter Picture-in-Picture (`MainActivity.kt`, `WesalNavigation.kt`)
- `MainActivity.updateAutoPipParams(eligible: Boolean)` configures `PictureInPictureParams.Builder().setAutoEnterEnabled(eligible)` on API 31+ (`Build.VERSION_CODES.S`) whenever an active video call is foregrounded (`MainAppNavHost` via `onVideoPipEligibilityChanged`).
- `onUserLeaveHint()` is guarded with `if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S)` so legacy API 26–30 devices still transition smoothly without conflicting with API 31+ system auto-enter PiP.

### C. API 24–36 Audio Focus Lifecycle (`core/media/WesalAudioFocusController.kt`, `data/media/VoiceNoteManager.kt`)
- **Defect Resolved:** `VoiceNoteManager` recorded and played voice messages without acquiring or releasing system `AudioFocus`, causing playback overlap with external music/calls.
- **Fix Implemented:**
  - `WesalAudioFocusController` requests transient exclusive focus for `VOICE_RECORDING` and transient focus for `VOICE_PLAYBACK` using `AudioFocusRequest.Builder` on API 26+ and `AudioManager.requestAudioFocus` on API 24–25.
  - Recording/playback automatically pauses on `AUDIOFOCUS_LOSS`, `AUDIOFOCUS_LOSS_TRANSIENT`, or `AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK`, and abandons focus cleanly on pause, stop, completion, or `release()`.

---

## 2. Preserved Multi-API Platform Safeguards

- **Bitmap Decoding & EXIF Orientation (`MediaCompressor.kt`):** Uses `ImageDecoder` on API 28+ and two-pass `inJustDecodeBounds` + power-of-two `inSampleSize` + `ExifInterface(InputStream)` rotation on API 24–27.
- **Transport Security (`AndroidManifest.xml`, `network_security_config.xml`):** Enforces `android:usesCleartextTraffic="false"` and `<base-config cleartextTrafficPermitted="false" />` consistently from API 24 through API 36.
- **Permissions (`AndroidManifest.xml`, Compose screens, `WebRtcCallManager.kt`):**
  - Android 13+ `POST_NOTIFICATIONS` checked via `WesalNotificationHelper.hasNotificationPermission` and requested at runtime.
  - Zero-permission `ActivityResultContracts.PickVisualMedia` used for image/video picking (no broad `READ_MEDIA_IMAGES` / `READ_MEDIA_VIDEO` permissions).
  - Android 12+ `BLUETOOTH_CONNECT` guarded gracefully in `WebRtcCallManager`.
- **Responsive RTL Layout:** `MainActivity` enforces RTL layout direction, edge-to-edge system bars, keyboard IME padding, and `BoxWithConstraints` tablet `NavigationRail` adaptation (`>= 600.dp`). Long alert/edit dialogs in split profile, story archive, group info, backup, and privacy screens include `verticalScroll(rememberScrollState())` to remain usable on compact viewports and large font scales.
