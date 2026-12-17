# Wesal (وصال) — Comprehensive Codebase Forensic Audit

> **Audit Scope:** Full forensic inspection of the Wesal native Android application (`com.wesal.messaging.wesalff549`), its Firebase backend (`wesal-ff549`), and its Supabase storage/TURN Edge Functions (`fdljfaohfwlqdcroxpen`).  
> **Non-Destructive Guarantee:** Zero live Firebase/Supabase resources, user records, buckets, secrets, keystores, or signing configs were altered during this audit.

---

## 1. Executive Summary

Wesal is a feature-rich Arabic-first (RTL) Jetpack Compose + Material 3 messaging, story/status, cloud-backup, AI-assisted thread utility, and WebRTC voice/video calling application backed by **Firebase (Auth, Firestore `(default)`, FCM, Crashlytics, App Check, Firebase AI Logic)** and **Supabase (Storage buckets + Deno Edge Functions `media-gate` & `turn-ice`)**.

The previous emergency stabilization passes fixed major crashes, Firestore listener threading (bounded snapshot executor), offline message outbox persistence, and session-scoped datastore isolation. However, a deep commercial engineering audit reveals **five high-priority engineering gaps** that must be systematically resolved before commercial handover:

1. **Monolithic God Classes & UI Files (Maintainability Blocker):** Seven files exceed 1,700 lines (`ChatRepository.kt` 3,217 lines, `AuthRepository.kt` 2,621 lines, `StatusTabScreen.kt` 2,427 lines, `ChatBubbleAndComposer.kt` 2,394 lines, `ChatRoomViewModel.kt` 2,239 lines, `GuestShellScreen.kt` 2,065 lines, `ProfileAndGroupInfoScreens.kt` 1,975 lines), with 44 files exceeding 550 lines across ~65,981 lines of Kotlin.
2. **Startup / Tab-Entry Overhead & Listener Fan-out:**
   - `MainShellScreen.kt` eagerly instantiates `HomeViewModel`, `StatusViewModel`, `CallsViewModel`, and `SettingsViewModel` when entering `HomeTabsShell`.
   - `SettingsViewModel` eagerly activates four Firestore/storage listeners (`backups`, `sessions`, `restoredMessages`, `myStoryArchive`) on initialization before the user opens Settings, Archive, or Backup screens.
   - `StatusViewModel.init` invokes `syncActiveStoriesAudience(...)` eagerly on tab instantiation.
   - `ChatRoomViewModel` widens live `observeDirectoryUsersByIds` observation via `roomAllKnownUidsFlow` when `forwardTargets` opens instead of using one-shot directory lookups for non-active forward targets.
3. **Android 7.0–7.1 (API 24–27) Compatibility & OOM Risks:**
   - `AndroidManifest.xml` lacks `android:usesCleartextTraffic="false"` and `android:networkSecurityConfig`. API 24–27 defaults to permitting cleartext HTTP traffic unless explicitly disabled.
   - `MediaCompressor.decodeScaledBitmap` uses `ImageDecoder` on API 28+, but on API 24–27 falls back to un-subsampled `BitmapFactory.decodeStream(stream)` without `inJustDecodeBounds` + `inSampleSize` or EXIF orientation handling — risking `OutOfMemoryError` on 12MP+ camera captures.
4. **Security & Lifecycle Hardening Gaps:**
   - `FirestoreErrorHandler.handleFirestoreError(...)` populates `currentUser?.email` and provider `email` verbatim in JSON error payloads and writes `Log.e("FirestoreError", ...)` in Release builds as well as Debug builds.
   - `CallNotificationActionReceiver.ACTION_DECLINE_CALL` launches a `goAsync()` coroutine (`Dispatchers.IO`) calling `rejectCall(callId)` without a timeout guard (`withTimeoutOrNull`), risking BroadcastReceiver ANR if Firestore stalls offline.
   - Deep-link username parsing (`wesal://u/...`) in `MainActivity.kt` normalizes keys without strictly rejecting malformed/oversized inputs before setting UI state.
   - Unused legacy artifact duplicates exist in `/public/assets/aistudio/` (`google-services__8__*.json`, `google-services__9__*.json`).
5. **Commercial Handover Readiness:**
   - Live configuration consistency is strongly enforced by `BackendConfigValidator` and Gradle `validateBackendConfig` against `wesal-ff549` / `fdljfaohfwlqdcroxpen`, which is good for live verification, **but** the repository lacks buyer templates (`backend-config.example.properties`) and structured buyer setup/re-signing/deployment handover guides.
   - Note also an active **debug keystore SHA-1 mismatch** detected by `validateBackendConfig`: active `debug.keystore` SHA-1 (`4C:A9:AB:...`) differs from the legacy debug SHA-1 (`555fdbbfbaa7a9947f042a9273da4aebf8c62dc4`) currently inside `app/google-services.json`, affecting debug Google Sign-In on physical/emulator devices if unaligned.

---

## 2. Current Architecture Map & File Inventory

### 2.1 Pattern & Layering
- **Pattern:** Pragmatic **MVVM + Container-managed Repository Layer + Jetpack Compose Navigation (`NavHost`)**.
- **DI Mechanism:** `WesalAppContainer` singleton holder keyed per `(FirebaseFirestore, FirebaseAuth)` instance (plus `FirebaseAuth` UID session isolation in `AuthenticationManager` & `ThemePreferencesRepository`).
- **Concurrency:** Kotlin Coroutines + `StateFlow` + `callbackFlow` listeners backed by a bounded `Executors.newFixedThreadPool(...)` snapshot executor (`FirestoreSnapshotFlows.kt`) and WorkManager workers (`MessageOutboxWorker`, `CloudBackupWorker`, `ScheduledMessageWorker`).

### 2.2 Oversized Files (> 1,000 lines) Identified for Refactoring
| File | Lines | Layer | Issue / Split Plan |
|---|---:|---|---|
| `ChatRepository.kt` | 3,217 | Data / Repo | God repository combining directory, messaging, outbox, groups/admins, scheduled messages, and activities -> split into cohesive `internal` delegates behind `open class ChatRepository`. |
| `AuthRepository.kt` | 2,621 | Data / Repo | Combines profile/username CRUD, contacts, cloud backup snapshot/restore, bookmarks, notifications -> split into `internal` delegates behind `open class AuthRepository`. |
| `StatusTabScreen.kt` | 2,427 | UI Screen | Bundles status feed, story creation dialog, and full-screen interactive story viewer -> split viewer and creation dialog cleanly. |
| `ChatBubbleAndComposer.kt` | 2,394 | UI Component | Bundles 1,500-line `GlassMessageBubble`, media/rich/poll content, context overlay, composer, banners -> split into focused composable files in `ui/components/chat/`. |
| `ChatRoomViewModel.kt` | 2,239 | ViewModel | Bundles chat observation, outbox/media/voice sending, AI tools, polls/locations, group management -> extract `ChatRoomOutboxCoordinator`, `ChatRoomAiCoordinator`, and `ChatRoomAdminHelper`. |
| `GuestShellScreen.kt` | 2,065 | UI Screen | Bundles sample dataset, guest home shell, and interactive guest chat room -> split sample data and guest chat room. |
| `ProfileAndGroupInfoScreens.kt` | 1,975 | UI Screen | Combines self-profile & group management screens. |
| `StoryStudioAndArchiveScreens.kt` | 1,819 | UI Screen | Combines status studio editor & story archive grid. |
| `ChatRoomScreen.kt` | 1,710 | UI Screen | Main conversation UI; benefits from modular bubble/composer extraction. |
| `MainShellScreen.kt` | 1,709 | UI / Nav | Navigation graph + `HomeTabsShell` (`Home`, `Status`, `Communities`, `Calls`, `Settings`). |
| `ChatsTabScreen.kt` | 1,550 | UI Screen | Chat list, folders, search, pinned conversations. |
| `SettingsTabScreen.kt` | 1,539 | UI Screen | Preferences, appearance, account & privacy shortcuts. |
| `ContactsScreen.kt` | 1,490 | UI Screen | Contacts list, directory discovery, invitations. |
| `Models.kt` | 1,395 | Domain / DTO | Single file containing all Firestore/UI models -> split by bounded context in `com.example.data.model`. |
| `AccountBackupPrivacyScreens.kt` | 1,293 | UI Screen | Linked sessions, cloud backup/restore, blocked users, privacy. |
| `MediaCompressor.kt` | 1,248 | Media | Image/video/document processing + pre-API-28 bitmap decode defect. |
| `ChatRoomDialogsAndSheets.kt` | 1,210 | UI Screen | Chat sheets (attachments, polls, AI thread tools, forward). |
| `AuthenticationManager.kt` | 1,201 | Data / Auth | Google Credential Manager, Firebase Auth, username claim, session isolation. |
| `MediaViewerComponents.kt` | 1,195 | UI Component | Media zoom viewer + video playback viewer. |
| `WesalComponents.kt` | 1,146 | UI Component | Shared design primitives. |
| `ChatScreen.kt` | 1,094 | UI Screen | Lightweight `REALTIME_CHAT` compatibility screen (`ChatViewModel`, 624 lines) — **must retain** because tested by `WesalReleaseAuditRegressionTest` and serves explicit realtime chat route. |
| `ChatMediaManager.kt` | 1,055 | Media | Camera/gallery/video trim/file attachment management. |
| `UserProfileScreen.kt` | 1,047 | UI Screen | Peer user profile view & actions. |

### 2.3 Active vs Legacy UI Routes Audit
- **`ChatScreen.kt` (`Routes.REALTIME_CHAT`):** Uses `ChatViewModel` which already routes through the durable outbox (`enqueueAndDispatchOutboxMessage`). Verified in active tests (`WesalReleaseAuditRegressionTest`) and navigation (`MainShellScreen.kt`) — **keep intact** (no dead code removal).
- **`WesalScene3D.kt`:** Contains `WesalBrandLogoBadge` Compose Canvas brand crest used widely in auth/splash/top bars — **keep intact**.
- **`firebase.appcheck.recaptcha` dependency:** Actively used by `AppCheckInit.kt` (`RecaptchaAppCheckProviderFactory`) as a fallback when Play Integrity provider installation fails — **keep intact**.

---

## 3. Baseline Test & Verification Status (Pre-Refactor)

| Check | Outcome | Notes |
|---|---|---|
| `./gradlew :app:validateBackendConfig :app:verifyCleanImport --console=plain` | **PASS** | Warns active `debug.keystore` SHA-1 (`4C:A9:AB:...`) differs from `app/google-services.json` (`555fdbbf...`). |
| `./gradlew :app:testDebugUnitTest --console=plain` | **PASS** | Existing JVM + Robolectric suites pass (~201 tests across 30 suites). |
| `node --test supabase/functions/media-gate/media_gate_authz.test.mjs supabase/functions/turn-ice/turn_ice_authz.test.mjs` | **PASS** | 11/11 Edge Function auth/validation tests pass. |
| `NODE_PATH=/usr/local/lib/node_modules node --check firestore.test.js` | **PASS** | Syntax valid. Note: local Firebase emulator JAR cache (`~/.cache/firebase/emulators`) is absent in offline container (`NO_EMULATOR_CACHE`), so emulator execution is blocked offline. |

---

## 4. Controlled Refactoring Roadmap

1. **Phase 2 — Modular Architecture Refactor:** Split `Models.kt`, `ChatRepository.kt`, `AuthRepository.kt`, `ChatRoomViewModel.kt`, `ChatBubbleAndComposer.kt`, `StatusTabScreen.kt`, `GuestShellScreen.kt` while **100% preserving** `open class` / `open fun` test hooks, package exports, RTL Arabic copy, and `Routes.REALTIME_CHAT`. Produce `/ARCHITECTURE.md`.
2. **Phase 3 — Performance & Memory Hardening:** Lazy-scope `SettingsViewModel` listeners, defer/throttle `StatusViewModel` startup sync write, avoid widening live directory listeners in `ChatRoomViewModel` forward targets, subsample pre-API-28 bitmaps + handle EXIF safely in `MediaCompressor.decodeScaledBitmap`, and improve `LazyColumn` recomposition boundaries. Produce `/PERFORMANCE_REPORT.md`.
3. **Phase 4 & 5 — Android API 24–36 Compatibility & Security Hardening:** Add `network_security_config.xml` + `usesCleartextTraffic="false"`, redact PII in `FirestoreErrorHandler` outside debug builds, add timeout + `runCatching` in `CallNotificationActionReceiver`, strictly validate `wesal://u/` deep links, audit `WesalNotificationHelper`/`ApkShareHelper`/ProGuard rules. Produce `/ANDROID_COMPATIBILITY.md` & `/SECURITY_AUDIT.md`.
4. **Phases 6–10 — Backend & Handover Verification:** Audit Firestore/Storage rules, Edge Functions (`media-gate`, `turn-ice`), reconfigurability env vars, and document SHA-1 OAuth conflict remediation cleanly.
5. **Phases 11–16 — Commercial Handover Suite, Regression Tests & Final Verification:** Author buyer guides, `/backend-config.example.properties`, `/PROJECT_STRUCTURE.md`, `/README.md`; clean stale `/public/assets/aistudio/` artifacts; expand unit/Robolectric tests; run full build/lint/test suite and report exact outcomes.
