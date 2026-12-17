# Wesal (وصال) — Project Structure

```
.
├── app/
│   ├── build.gradle.kts                  # App Gradle build, BuildConfig wiring, validateBackendConfig, R8 config
│   ├── google-services.json              # Authoritative Firebase config (wesal-ff549)
│   ├── proguard-rules.pro                # R8 keep rules (Firestore POJOs, WebRTC, WorkManager, Credential Manager)
│   └── src/
│       ├── main/
│       │   ├── AndroidManifest.xml       # Permissions, FileProvider, FCM service, Call action receiver, PiP, cleartext=false
│       │   ├── res/xml/
│       │   │   ├── backup_rules.xml
│       │   │   ├── data_extraction_rules.xml
│       │   │   ├── file_paths.xml
│       │   │   └── network_security_config.xml
│       │   └── java/com/example/
│       │       ├── MainActivity.kt               # Edge-to-edge host, deep-link validation, PiP, WesalRootApp auth gate
│       │       ├── WesalApplication.kt           # App Check bootstrap, lifecycle observer, WorkManager scheduling
│       │       ├── lifecycle/                    # WesalActivityLifecycleLogger, WesalCrashlytics
│       │       ├── data/
│       │       │   ├── WesalAppContainer.kt      # Shared repository graph scoped to Firestore + Auth
│       │       │   ├── ai/                       # App Check configuration & debug helper
│       │       │   ├── auth/                     # Google Credential Manager & auth session isolation
│       │       │   ├── backup/                   # Backup payload codec & cloud snapshot helpers
│       │       │   ├── config/                   # Backend config reader
│       │       │   ├── firestore/                # FirestoreProvider, Bounded snapshot executor, PII-safe error handler
│       │       │   ├── media/                    # MediaCompressor, VoiceNoteManager, SupabaseStorageRepository, ApkShareHelper
│       │       │   ├── model/                    # Modularized models (UiStateAndPolicy, UserAndContact, ChatAndGroup, MessageAndOutbox, StatusAndCall, Backup)
│       │       │   ├── network/                  # Connectivity observer
│       │       │   ├── notifications/            # FCM messaging, notification builder, CallNotificationActionReceiver
│       │       │   ├── preferences/              # DataStore ThemePreferencesRepository & guest local state
│       │       │   ├── repository/               # AuthRepository (+auth/*), ChatRepository (+chat/*), StatusRepository, CallRepository, AiAssistantRepository
│       │       │   ├── webrtc/                   # WebRtcCallManager & TURN ICE integration
│       │       │   └── work/                     # MessageOutboxWorker, CloudBackupWorker, ScheduledMessageWorker
│       │       └── ui/
│       │           ├── auth/                     # AuthScreen & UsernameSetupScreen
│       │           ├── components/               # ChatBubbleAndComposer, ChatMessageMediaAndAudio, MessageContextOverlay, FloatingGlassComposer, MediaViewerComponents, WesalComponents
│       │           ├── screens/                  # MainShellScreen, ChatsTabScreen, ChatRoomScreen, StatusTabScreen (+sheets/viewer), CallsTabScreen, ActiveCallScreen, GuestShellScreen (+GuestChatRoomScreen/+GuestSettingsTab), Settings & Privacy screens
│       │           ├── theme/                    # Material 3 Dark/Light ColorSchemes, Typography, Shapes, WallpaperPresets
│       │           └── viewmodel/                # ChatRoomViewModel (+chatroom/*), SettingsViewModel, StatusViewModel, HomeViewModel, CallsViewModel, ContactsViewModel
│       └── test/java/com/example/                # Robolectric & JVM regression tests
├── supabase/
│   ├── config.toml                               # Supabase Edge Function config (verify_jwt = false)
│   ├── functions/
│   │   ├── media-gate/                           # Firebase-JWT + Firestore-ACL media URL signer & unit tests
│   │   └── turn-ice/                             # Firebase-JWT + active-call-verified TURN ICE broker & unit tests
│   └── migrations/                               # Bucket creation & RLS lock-down SQL
├── firestore.rules & firestore.indexes.json      # Firestore zero-trust rules & indexes
├── storage.rules                                 # Firebase Storage rules
├── firebase.json & firebase-blueprint.json       # Firebase CLI config & entity schemas
├── backend-config.properties & .example          # Authoritative client Supabase URL & publishable key
└── Documentation (*.md)                          # README, ARCHITECTURE, ENGINEERING_AUDIT, PERFORMANCE_REPORT, ANDROID_COMPATIBILITY, SECURITY_AUDIT, PROJECT_STRUCTURE
```
