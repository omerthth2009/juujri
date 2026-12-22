# Wesal (وصال) — Performance & Runtime Hygiene Report

## 1. Phase 1 Startup, Cache & UI Performance Improvements

### A. Startup Native Library Overhead Removed
- Removed the unused `app.rive.android:rive-android` native dependency and eliminated eager `Rive.init(this)` initialization inside `WesalApplication.onCreate()`.
- Removed the unused KSP Gradle plugin from root/module build scripts and removed unused subset vector icons and unused resource `R.color.white`.

### B. Bounded Transient Media Cache Pruning (`core/storage/WesalStoragePaths.kt`, `WesalApplication.kt`)
- **Issue:** Temporary voice preview recordings (`voice_preview_temp.m4a`), incomplete downloads (`media_cache/*.tmp`), orphaned `staged_media`/`shared_files`, and cached voice files had separate ad-hoc paths and lacked unified startup TTL cleanup.
- **Fix Implemented:**
  - Consolidated cache directory definitions and cleanup policies into `WesalStoragePaths`.
  - Wired `WesalApplication` startup maintenance (`Dispatchers.IO`) to invoke `WesalStoragePaths.pruneTransientMediaCaches(...)`:
    - Removes stale voice preview temp files older than `1 hour`.
    - Removes abandoned staged upload/share temp files and `*.tmp` partial media downloads older than `24 hours`.
    - Enforces a deterministic ceiling (`maxFiles = 40`, keeping `30` newest) on `voice_cache`.
  - Verified by `Phase1EngineeringHardeningTest`.

### C. Compose Screen Modularity, Scrolling & List Stability
- Split three monolithic screen files (`ProfileAndGroupInfoScreens.kt`, `StoryStudioAndArchiveScreens.kt`, `AccountBackupPrivacyScreens.kt`) and extracted `WesalNavigation.kt` from `MainShellScreen.kt` to improve incremental compilation, code locality, and recomposition isolation.
- Verified `key` and `contentType` parameters on primary `LazyColumn`/`LazyRow` lists (`ChatRoomScreen`, `ChatsTabScreen`, `ChatScreen`, `StatusTabScreen`, `GuestShellScreen`, `GuestChatRoomScreen`) and added explicit `key` + `48.dp` minimum touch targets on `SharedProfileMediaSection` category tabs and `StoryStudioDialog` aspect chips.
- Replaced boxed `mutableStateOf(0)` with `mutableIntStateOf(0)` for scrolled unread badge counters in `ChatRoomScreen`.

---

## 2. Preserved Concurrency, Listener & Memory Safeguards

| Subsystem | Mechanism Verified |
|---|---|
| `ChatRoomViewModel` | Directory observation scoped to `roomMemberAndContactUidsFlow`; forward targets use cached one-shot `getDirectoryUsersByIds` |
| `SettingsViewModel` | Secondary streams (`backups`, `sessions`, `storyArchive`, `restoredMessagesCount`) gated behind explicit `ensure*Loaded()` requests |
| `StatusViewModel` | Active-story audience sync gated on owning `>= 1` active status, settled profile, and changed audience signature |
| `FirestoreSnapshotFlows` | Bounded fixed thread pool (`Executors`) keeps Firestore document deserialization off the Main thread |
| `MediaCompressor` | API 28+ `ImageDecoder` and API 24–27 two-pass `inJustDecodeBounds` + `inSampleSize` decoding + `LruCache` |
| Session Isolation | `WesalStoragePaths.clearTransientMediaCaches`, `ThemePreferencesRepository.clearUserSessionDataOnAccountSwitch`, `SupabaseStorageRepository.clearSessionCaches`, and `FirestoreProvider.resetAndClearPersistence` |
