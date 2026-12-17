# Wesal (وصال) — Application Architecture

**Application ID:** `com.wesal.messaging.wesalff549`  
**Firebase Project:** `wesal-ff549` (Firestore `(default)`)  
**Supabase Project:** `fdljfaohfwlqdcroxpen`  
**UI Paradigm:** Arabic-first RTL Jetpack Compose + Material 3  

---

## 1. Architectural Pattern & Layering

Wesal implements a **layered MVVM + Repository + Coordinator/Delegate** architecture:

```
┌─────────────────────────────────────────────────────────────────────────┐
│ UI Layer (Jetpack Compose + Material 3)                                 │
│  MainActivity → WesalNavHost / GuestAppShell / AuthScreen               │
│  Screens: ChatsTabScreen, ChatRoomScreen, StatusTabScreen,              │
│           CallsTabScreen, ContactsScreen, SettingsTabScreen, etc.       │
│  Components: ChatBubbleAndComposer, WesalComponents,                    │
│              MediaViewerComponents, FloatingGlassComposer               │
└───────────────────────────────┬─────────────────────────────────────────┘
                                │ StateFlow / UiState<T> / Events
┌───────────────────────────────▼─────────────────────────────────────────┐
│ ViewModel Layer (AndroidX ViewModel + StateFlow / SharedFlow)           │
│  MainViewModel, AuthViewModel, ContactsViewModel, StatusViewModel,      │
│  CallsViewModel, SettingsViewModel, ChatRoomViewModel                   │
│  └── Coordinators/Delegates (ui/viewmodel/chatroom/*)                   │
└───────────────────────────────┬─────────────────────────────────────────┘
                                │ Coroutines & Flow + Bound Executors
┌───────────────────────────────▼─────────────────────────────────────────┐
│ Repository & Domain Layer (data/repository/*)                           │
│  AuthRepository (+ auth delegates), ChatRepository (+ chat delegates),   │
│  StatusRepository, CallRepository, AiAssistantRepository                │
└───────────────────────────────┬─────────────────────────────────────────┘
                                │
┌───────────────────────────────▼─────────────────────────────────────────┐
│ Data Sources, Media, Outbox, & WorkManager                              │
│  Firestore (offline persistence & outboxMessages), DataStore (prefs),   │
│  Supabase Storage + Edge Functions (media-gate, turn-ice), WebRTC, FCM  │
└─────────────────────────────────────────────────────────────────────────┘
```

---

## 2. Application Initialization & Session Isolation

1. **`WesalApplication` (`app/src/main/java/com/example/WesalApplication.kt`):**
   - Registers lifecycle observer (`WesalLifecycleObserver`) for foreground/background presence (`setPresence`), active chat tracking, and incoming call listener binding.
   - Defers heavy initialization (Firebase App Check provider installation, notification channel registration, offline outbox WorkManager scheduling, scheduled-message worker scheduling) off blocking paths and handles graceful fallback cleanly.
2. **Account Switching Isolation:**
   - Every authenticated user's session state is isolated across `ThemePreferencesRepository` (DataStore scoped/cleared on switch), `SupabaseStorageRepository.clearSessionCaches()`, `MediaCompressor` caches, `WesalNotificationHelper.cancelAllNotifications()`, and `FirestoreProvider.resetAndClearPersistence(context)` upon account deletion/switch.
   - Auth-sensitive flows use `SharingStarted.WhileSubscribed(5000L)` or explicit `viewModelScope` scoped to the logged-in UID.

---

## 3. Modular Package Structure (`com.example`)

### `data/model` (Modularized Domain Models & Validation Policies)
- `UiStateAndPolicyModels.kt` — `UiState<T>`, `UsernamePolicy`, `EmailPolicy`, `ScheduleTimeValidator`, `CustomFolder`, `BookmarkedMessage`, `AppNotification`, `NotificationTonePreset`, UI translation/transcript states.
- `UserAndContactModels.kt` — `PrivateUser`, `CachedAuthSession`, `SessionRecord`, `DirectoryUser`, `ContactRequest`, `ContactRecord`, `PresenceStatus`, `VisibilityLevel`, profile customization presets.
- `ChatAndGroupModels.kt` — `Chat`, `ChatType`, `GroupActivity`, `GroupActivityType`, `RsvpResponse`.
- `MessageAndOutboxModels.kt` — `Message`, `MessageType`, `ScheduledMessage`, `OutboxMessage`, `OutboxStatus`.
- `StatusAndCallModels.kt` — `StatusItem`, `AuthorStatusGroup`, `StatusType`, `StatusBackgroundPreset`, `StoryPrivacy`, `CallRecord`, `CallPeerSignal`, `IceCandidateSignal`, `CallType`, `CallStatus`.
- `BackupModels.kt` — `LastBackupMeta`, `BackupAppearancePrefs`, `BackupProgressState`, `RestoreMergeSummary`, `BackupRecord`, `BackupChunkRecord`, `RestoredArchiveMessage`.

### `data/repository` (Domain Repositories & Delegates)
- `AuthRepository.kt` — Sign-in state, profile stream, contacts stream, cloud backup/restore orchestration; delegates cleanly to:
  - `data/repository/auth/AuthProfileUsernameDelegate.kt`
  - `data/repository/auth/AuthContactsDelegate.kt`
  - `data/repository/auth/AuthCloudBackupDelegate.kt`
- `ChatRepository.kt` — Real-time chat/message streams, outbox send/retry, read receipts, search; delegates cleanly to:
  - `data/repository/chat/ChatDirectoryDelegate.kt` (chunked `whereIn` directory lookup & batch fetches)
  - `data/repository/chat/ChatGroupAdminDelegate.kt` (member add/remove, admin promotion, invite links)
  - `data/repository/chat/ChatScheduledAndActivitiesDelegate.kt` (scheduled messages, group activities, polls)
  - `data/repository/chat/ChatOutboxCoordinator.kt` (durable Room-backed Outbox dispatch + media upload state)
- `StatusRepository.kt` — Active 24h stories feed, story audience sync, viewer receipts, archive stream.
- `CallRepository.kt` — Call signaling documents, ICE candidate exchange, call state transitions (`RINGING`, `ACTIVE`, `ENDED`, `DECLINED`, `MISSED`).
- `AiAssistantRepository.kt` — Firebase AI Logic integration (`Firebase.ai`) for chat summaries, smart reply suggestions, and message translation (strictly opt-in via `aiFeaturesOptIn`).

### `data/work`, `data/media`, `data/firestore`, `data/notifications`, `data/webrtc`
- **Durable Outbox (`users/{uid}/outboxMessages`, `data/work/MessageOutboxWorker.kt`):** Every message write (including Realtime Chat, Location, Polls, Text, Image, Video, Audio, Documents) persists to the user's `outboxMessages` collection + WorkManager (`MessageOutboxScheduler`) first, survives process death/offline states, preserves the original `messageId`, and updates Firestore atomically via server-confirmed transactions (`Source.SERVER` verification, never misclassifying cache writes as `SENT`).
- **Firestore Snapshot Dispatcher (`data/firestore/FirestoreSnapshotExecutor.kt`):** Bounded `Executors.newFixedThreadPool(...)` executor used across Firestore snapshot listeners so JSON/model deserialization never blocks the Main UI thread.
- **Media & Supabase (`data/media/MediaCompressor.kt`, `SupabaseStorageRepository.kt`):** Pre-upload image downsampling (`inSampleSize` + EXIF orientation handling), adaptive video compression, and private storage gated through Supabase Edge Function `media-gate` verifying Firebase Auth JWT & chat/story membership.
- **Calls & WebRTC (`data/webrtc/WebRtcCallManager.kt`, `data/notifications/WesalNotificationHelper.kt`, `CallNotificationActionReceiver.kt`):** Ephemeral ICE/TURN credentials provisioned dynamically via Supabase Edge Function `turn-ice`, signaling over Firestore, incoming call notification with `Answer`/`Decline` broadcast actions.

### `ui/viewmodel` & `ui/screens` & `ui/components`
- `ChatRoomViewModel.kt` delegates non-core sub-features to `ui/viewmodel/chatroom/`:
  - `ChatRoomAiCoordinator.kt`
  - `ChatRoomOutboxCoordinator.kt`
  - `ChatRoomModerationAndActivitiesDelegate.kt`
- `ui/components/ChatBubbleAndComposer.kt` modularized alongside:
  - `ChatMessageMediaAndAudio.kt`
  - `MessageContextOverlay.kt`
  - `FloatingGlassComposer.kt`
- `ui/screens/StatusTabScreen.kt` modularized alongside `StatusStoryViewerDialog.kt` & `StatusTabSheets.kt`.
- `ui/screens/GuestShellScreen.kt` modularized alongside `GuestChatRoomScreen.kt` & `GuestSettingsTab.kt`.

---

## 4. Navigation & Responsive Layout

- Root navigation (`MainActivity.kt` -> `WesalNavHost`) supports type-safe route transitions, deep links (`wesal://u/<username>`), and notification launch intents (`chatId`, `messageId`, `callId`).
- `BoxWithConstraints` adapts `MainShellScreen` and `GuestAppShell` cleanly across compact handheld viewports (`FloatingGlassBottomDock`) and `>= 600.dp` tablets/foldables (`NavigationRail` + centered max-width panes).
- Guest mode (`GuestAppShell`) runs locally using DataStore persistence (`BackupPayloadCodec`) with zero unauthenticated Firestore/Supabase calls.
