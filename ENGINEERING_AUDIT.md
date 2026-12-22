# Wesal (وصال) — Phase 1 Engineering & Codebase Audit

> **Phase Scope:** Codebase cleanup, package/layer architecture alignment, oversized screen splits, Android platform/media lifecycle hardening, and verification (`compile`, `validateBackendConfig`, `verifyCleanImport`, `lintDebug`, JVM/Robolectric unit suites, and Supabase Edge Function authorization tests).  
> **Authoritative Project Identity Preserved:**
> - Firebase Project: `wesal-ff549` (Project Number `88281940418`, Android App ID `1:88281940418:android:09cc7d6eff5f30b85f965b`, Firestore `(default)`)
> - Application ID: `com.wesal.messaging.wesalff549`
> - Supabase Project: `fdljfaohfwlqdcroxpen` (`https://fdljfaohfwlqdcroxpen.supabase.co`, buckets `wesal-voice`, `wesal-chat-media`, `wesal-statuses`, `wesal-avatars`, Edge Functions `turn-ice`, `media-gate`)
> **Non-Destructive Guarantee:** Zero live Firebase/Supabase projects, user data, credentials, TURN secrets, signing configs, or `debug.keystore*` files were altered or rotated.

---

## 1. Dead Code & Unused Dependency Removal

### Gradle Plugins, Dependencies & Resources Removed
| Item | Location | Reason for Removal |
|---|---|---|
| `com.google.devtools.ksp` plugin & `googleDevtoolsKsp` version | `gradle/libs.versions.toml`, `/build.gradle.kts` | No annotation processors (e.g., Room/Hilt/Moshi KSP) are used in the project. |
| `app.rive.android:rive-android` & Rive init/ProGuard rule | `gradle/libs.versions.toml`, `app/build.gradle.kts`, `app/proguard-rules.pro`, `WesalApplication.kt` | No `.riv` assets exist; `WesalRiveComponents.kt` renders pure Compose Vector/Lottie/Canvas animations without importing `app.rive.*`. Removing the native SDK trims native `.so` overhead and skips `Rive.init(...)` at app startup. |
| Unused `R.color.white` | `app/src/main/res/values/colors.xml` | Flagged by `:app:lintDebug` `[UnusedResources]` with zero code/XML/test references. |
| Redundant `android:label="@string/app_name"` on `.MainActivity` | `app/src/main/AndroidManifest.xml` | Inherited from `<application android:label="@string/app_name">`; removed per Lint `[RedundantLabel]`. |

### Dead Kotlin Code & Unused Imports Removed
- `AuthRepository.kt`: Removed unused `FirebaseAuth.authStateFlow()` extension function (verified zero references across `app/src`).
- `Color.kt`: Removed unused `StatusSeenMuted` and `ReactionChipBgDark` color constants.
- `WesalMaterialSystem.kt`: Removed unused `isWesalEmulatorDevice()` and `Modifier.wesalMirageLiquidMetal()`.
- `WesalSubsetIconsPart1.kt`, `WesalSubsetIconsPart11.kt`, `WesalSubsetIconsPart12.kt`: Removed unused generated vector properties `AddIcCall`, `Splitscreen`, and `ExpandLess`.
- `CallNotificationActionReceiver.kt`: Removed the background `startActivity(MainActivity)` notification trampoline from `ACTION_ACCEPT_CALL` (now handled directly via `PendingIntent.getActivity`).
- Unused imports removed across 14 source files (`MainActivity.kt`, `WesalMessagingService.kt`, `ChatOutboxCoordinator.kt`, `CloudBackupWorker.kt`, `MessageOutboxWorker.kt`, `ScheduledMessageWorker.kt`, `ChatMessageMediaAndAudio.kt`, `MessageContextOverlay.kt`, `WesalComponents.kt`, `WesalInteractiveEffects.kt`, `CallsTabScreen.kt`, `ChatRoomScreen.kt`, `ChatsTabScreen.kt`, `HomeViewModel.kt`).

### Pre-Existing Defect Resolved
- `app/src/main/res/values/colors.xml`: Corrected `wesal_brand_blue` from `#FF2B6CE6` to `#FF3B56BD` to align with `WesalPrimary` and pass `WesalOptimizationAndBrandRegressionTest`.

---

## 2. Structural Refactoring & Large File Splits

### Extracted Layers
1. **`core/storage/WesalStoragePaths.kt`:** Centralizes transient cache directory constants/paths (`voice_recordings`, `voice_cache`, `staged_media`, `media_cache`, `video_cache`, `avatar_uploads`, `story_uploads`, `shared_files`, `wesal_image_cache`, `voice_preview_temp.m4a`), startup pruning (`pruneTransientMediaCaches`), bounded LRU-by-mtime file count capping (`capDirectoryFileCount`), and sign-out/account-deletion cleanup (`clearTransientMediaCaches`).
2. **`core/media/WesalAudioFocusController.kt`:** Unified API 24–36 audio focus manager using `AudioFocusRequest.Builder` on API 26+ and legacy `AudioManager.requestAudioFocus` on API 24–25 for voice recording and playback.
3. **`domain/usecase/DeepLinkUsernameUseCase.kt`:** Encapsulates `wesal://u/<username>` lookup resolution (`OpenSavedMessages`, `OpenPeerProfile`, `NotFound`, `Error`) outside Compose UI.
4. **`domain/usecase/SessionSyncCoordinator.kt`:** Coordinates background presence and incoming-call monitoring hooks cleanly outside `MainShellScreen`.
5. **`ui/navigation/WesalNavigation.kt`:** Extracted `Routes`, `MainAppNavHost`, `MainShellBackgroundSideEffects`, and `IncomingCallOverlayHost` out of `MainShellScreen.kt`, leaving `MainShellScreen.kt` focused on `HomeTabsShell`, `SharedVoicePlayerSlot`, and `IncomingCallGlassBanner`.

### Oversized Screen Files Split
- Deleted `ProfileAndGroupInfoScreens.kt` (1,976 lines) -> split into:
  - `ContactProfileScreen.kt`
  - `GroupInfoScreen.kt`
  - `SharedProfileMediaSection.kt`
- Deleted `StoryStudioAndArchiveScreens.kt` (1,820 lines) -> split into:
  - `StoryStudioDialog.kt`
  - `StoryArchiveScreen.kt`
- Deleted `AccountBackupPrivacyScreens.kt` (1,345 lines) -> split into:
  - `AccountBackupScreens.kt`
  - `PrivacyStorageAboutScreens.kt`

### Preserved Active Surfaces
- `Routes.REALTIME_CHAT`, `ChatScreen.kt`, `ChatViewModel.kt`, and `WesalScene3D.kt` were audited, confirmed actively routed and covered by regression tests, and preserved intact.

---

## 3. Remaining Known Technical Debt & Findings

1. **Remaining Large Source Files (> 1,000 lines):** 15 files remain above 1,000 lines (`ChatRoomScreen.kt` 1,798; `ChatsTabScreen.kt` 1,654; `SettingsTabScreen.kt` 1,550; `ContactsScreen.kt` 1,490; `ChatRoomViewModel.kt` 1,484; `ChatRepository.kt` 1,370; `MediaCompressor.kt` 1,311; `StoryStudioDialog.kt` 1,305; `WesalComponents.kt` 1,291; `ChatBubbleAndComposer.kt` 1,225; `MediaViewerComponents.kt` 1,218; `ChatRoomDialogsAndSheets.kt` 1,212; `AuthenticationManager.kt` 1,189; `GuestShellScreen.kt` 1,162; `StatusTabScreen.kt` 1,152) and can be further decomposed in future feature work.
2. **Android Lint (`:app:lintDebug`) Known Constraints:**
   - **6 `[FullBackupContent]` errors** on `app/src/main/res/xml/backup_rules.xml` and `data_extraction_rules.xml`: Lint flags `<exclude>` lines for `datastore/wesal_session_prefs.preferences_pb` and `sharedpref` as redundant when `<include>` only lists `datastore/wesal_prefs.preferences_pb`. Both `<include>` and `<exclude>` entries were intentionally retained without edits because `SecurityHardeningRegressionTest` strictly parses and asserts all of them.
   - **Non-blocking warnings (95):** Primarily library version suggestions (`GradleDependency`/`NewerVersionAvailable`), `ExifInterface` platform-vs-androidx notices, Compose `ModifierParameter` signature order warnings, and `UseKtx` style hints.
3. **Debug Keystore SHA-1 Registration (`validateBackendConfig` — Resolved):** Active `debug.keystore` SHA-1 (`f48bf137eec135ef73809373935051d7fc132771`) and SHA-256 (`04:28:36:A4:DD:A1:38:80:C3:B7:B8:B3:83:F8:B2:ED:78:AE:BC:D9:5A:39:71:64:CF:CF:7F:5A:5C:D5:B1:FC`) are verified against `debug.keystore.base64` and registered in `app/google-services.json` (`oauth_client[client_type=1]` for `com.wesal.messaging.wesalff549`, client ID `88281940418-b4lcdk1vbb3c3293gcndtrac0ditg3um.apps.googleusercontent.com`). Any future active SHA-1 mismatch now fails `validateBackendConfig` as a build error rather than a warning.
4. **Offline Firestore Emulator Execution:** `firestore.test.js` syntax was not modified, and full local Firebase Emulator execution remains unavailable inside the offline container without emulator binaries cached.
