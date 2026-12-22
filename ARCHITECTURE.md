# Wesal (وصال) — Application Architecture

**Application ID:** `com.wesal.messaging.wesalff549`  
**Firebase Project:** `wesal-ff549` (Firestore `(default)`)  
**Supabase Project:** `fdljfaohfwlqdcroxpen`  
**UI Paradigm:** Arabic-first RTL Jetpack Compose + Material 3 (`124` Kotlin source files in `app/src/main/java/com/example`)

---

## 1. Layered Package Architecture

```
┌─────────────────────────────────────────────────────────────────────────┐
│ UI Layer (`com.example.ui.*`)                                           │
│  navigation: WesalNavigation (Routes, MainAppNavHost, CallOverlayHost)  │
│  screens: MainShellScreen, ChatsTabScreen, ChatRoomScreen, Contact/Group│
│           StoryStudioDialog, StoryArchiveScreen, AccountBackup, Privacy │
│  components: ChatBubbleAndComposer, WesalComponents, MediaViewer, etc.  │
│  theme: Theme (Aurora Glass dark/light palettes, Typography, Shapes)    │
└───────────────────────────────┬─────────────────────────────────────────┘
                                │ StateFlow<UiState<T>> / SharedFlow events
┌───────────────────────────────▼─────────────────────────────────────────┐
│ ViewModel & Domain Layer (`ui/viewmodel` + `domain/usecase`)            │
│  domain/usecase: DeepLinkUsernameUseCase, SessionSyncCoordinator        │
│  ui/viewmodel: HomeViewModel, ChatRoomViewModel (+chatroom/*),          │
│                StatusViewModel, CallsViewModel, SettingsViewModel,      │
│                ContactsViewModel, ActiveCallViewModel, AuthViewModel    │
└───────────────────────────────┬─────────────────────────────────────────┘
                                │ Suspend / Flow APIs
┌───────────────────────────────▼─────────────────────────────────────────┐
│ Repository & Data Sources (`com.example.data.*`)                        │
│  repository: AuthRepository (+auth/*), ChatRepository (+chat/*),        │
│              StatusRepository, CallRepository, AiAssistantRepository    │
│  firestore / media / auth / network / notifications / webrtc / work     │
└───────────────────────────────┬─────────────────────────────────────────┘
                                │ Shared utilities
┌───────────────────────────────▼─────────────────────────────────────────┐
│ Core & Lifecycle (`com.example.core.*`, `com.example.lifecycle`)        │
│  core/storage: WesalStoragePaths (canonical cache paths & pruning)      │
│  core/media: WesalAudioFocusController (API 24-36 audio focus)          │
│  lifecycle: WesalActivityLifecycleLogger, WesalCrashlytics              │
└─────────────────────────────────────────────────────────────────────────┘
```

---

## 2. Package Responsibilities (`com.example`)

| Package | Responsibility |
|---|---|
| `core/storage` | Canonical transient cache directory registry (`WesalStoragePaths`), bounded LRU-by-mtime file capping, startup stale-upload pruning, and logout/deletion cleanup. |
| `core/media` | Centralized Android `AudioManager` focus acquisition and abandonment across API 24–36 (`WesalAudioFocusController`). |
| `domain/usecase` | Cross-feature orchestration decoupled from Compose and Android UI (`DeepLinkUsernameUseCase`, `SessionSyncCoordinator`). |
| `lifecycle` | Process lifecycle telemetry (`WesalActivityLifecycleLogger`) and redacted Crashlytics/breadcrumb recording (`WesalCrashlytics`). |
| `data/WesalAppContainer` | Process-lifetime dependency container scoped per `(FirebaseFirestore, FirebaseAuth)` instance. |
| `data/auth` | Google Sign-In via `CredentialManager`, Firebase Auth session isolation, and biometric lock helpers. |
| `data/ai` | Firebase App Check configuration (`AppCheckInit`) and `SmartAiRepository` / `AiAssistantRepository` integration (`Firebase.ai`). |
| `data/backup` | `BackupPayloadCodec` serialization/validation for encrypted-structure cloud/local restore payloads. |
| `data/firestore` | `FirestoreProvider`, bounded snapshot executor (`FirestoreSnapshotFlows`), `BoundedLruCache`, and redacted error handling. |
| `data/media` | `MediaCompressor`, `VoiceNoteManager`, `ChatMediaManager`, `SupabaseStorageRepository`, `WesalSoundPlayer`, and `ApkShareHelper`. |
| `data/model` | Bounded-context DTOs and domain policies (`UiStateAndPolicyModels`, `UserAndContactModels`, `ChatAndGroupModels`, `MessageAndOutboxModels`, `StatusAndCallModels`, `BackupModels`). |
| `data/notifications` | FCM payload handling (`WesalMessagingService`), channel management and trampoline-free notification builders (`WesalNotificationHelper`), and `CallNotificationActionReceiver`. |
| `data/preferences` | Dual-DataStore `ThemePreferencesRepository` isolating non-sensitive UI preferences (`wesal_prefs`) from sensitive session state (`wesal_session_prefs`). |
| `data/repository` | Feature repositories (`AuthRepository`, `ChatRepository`, `StatusRepository`, `CallRepository`, `AiAssistantRepository`) and focused `internal` delegates (`auth/*`, `chat/*`). |
| `data/webrtc` | `WebRtcCallManager` and `IceServerRepository` (ephemeral TURN credentials via `turn-ice`). |
| `data/work` | WorkManager workers (`MessageOutboxWorker`, `ScheduledMessageWorker`, `CloudBackupWorker`) and `OutboxRetryClassifier`. |
| `ui/navigation` | `Routes`, `MainAppNavHost`, background shell side effects, and incoming call banner overlay (`WesalNavigation.kt`). |
| `ui/screens` | Split feature Compose screens (`ContactProfileScreen`, `GroupInfoScreen`, `SharedProfileMediaSection`, `StoryStudioDialog`, `StoryArchiveScreen`, `AccountBackupScreens`, `PrivacyStorageAboutScreens`, `MainShellScreen`, `ChatsTabScreen`, `ChatRoomScreen`, `ChatScreen`, `StatusTabScreen`, `CallsTabScreen`, `ActiveCallScreen`, `GuestShellScreen`, etc.). |
| `ui/components` | Aurora Glass reusable UI primitives (`WesalComponents`, `ChatBubbleAndComposer`, `MediaViewerComponents`, `WesalMaterialSystem`, etc.). |
| `ui/viewmodel` | Feature ViewModels (`HomeViewModel`, `ChatRoomViewModel` + `chatroom/*`, `SettingsViewModel`, `StatusViewModel`, `CallsViewModel`, `ContactsViewModel`, etc.). |
| `ui/theme` | Material 3 light & obsidian dark palettes, typography, shapes, wallpapers, and motion specs. |

---

## 3. Navigation, Session Isolation & Concurrency Rules

1. **Navigation (`WesalNavigation.kt`):** Manages `MainAppNavHost` routes (including legacy compatibility `Routes.REALTIME_CHAT`), deep-link resolution via `DeepLinkUsernameUseCase`, notification chat/call routing, and active-call Picture-in-Picture state reporting to `MainActivity`.
2. **Backend Isolation from Compose:** Composables emit intents to ViewModels and domain use cases; repositories handle Firestore/Supabase SDK operations on coroutine/IO dispatchers and bounded snapshot threads (`FirestoreSnapshotFlows`).
3. **Cache & Account-Switch Hygiene:** `AuthenticationManager`, `SettingsViewModel`, and `WesalApplication` coordinate through `WesalStoragePaths`, `ThemePreferencesRepository`, `SupabaseStorageRepository`, and `FirestoreProvider.resetAndClearPersistence` so stale media never leaks across sessions or grows unbounded.
