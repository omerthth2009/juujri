# Wesal (وصال) — Project Structure

```
.
├── app/
│   ├── build.gradle.kts                  # App Gradle config, BuildConfig wiring, validateBackendConfig, verifyCleanImport, R8 config
│   ├── google-services.json              # Authoritative Firebase config (wesal-ff549)
│   ├── proguard-rules.pro                # R8 keep rules (Firestore POJOs, WebRTC, WorkManager, Credential Manager)
│   └── src/
│       ├── debug/java/com/example/       # Debug-only App Check provider installer & inspector UI
│       ├── main/
│       │   ├── AndroidManifest.xml       # Permissions, FileProvider, FCM service, CallNotificationActionReceiver, PiP, cleartext=false
│       │   ├── res/xml/                  # backup_rules.xml, data_extraction_rules.xml, file_paths.xml, network_security_config.xml
│       │   └── java/com/example/
│       │       ├── MainActivity.kt               # Edge-to-edge host, deep-link sanitization, API 31+ auto-PiP, WesalRootApp auth gate
│       │       ├── WesalApplication.kt           # App Check bootstrap, startup cache pruning, lifecycle & WorkManager scheduling
│       │       ├── core/
│       │       │   ├── media/WesalAudioFocusController.kt
│       │       │   └── storage/WesalStoragePaths.kt
│       │       ├── domain/
│       │       │   └── usecase/
│       │       │       ├── DeepLinkUsernameUseCase.kt
│       │       │       └── SessionSyncCoordinator.kt
│       │       ├── lifecycle/                    # WesalActivityLifecycleLogger, WesalCrashlytics
│       │       ├── data/
│       │       │   ├── WesalAppContainer.kt      # Shared repository graph scoped to Firestore + Auth
│       │       │   ├── ai/                       # AppCheckInit, SmartAiRepository
│       │       │   ├── auth/                     # AuthenticationManager, BiometricLockHelper
│       │       │   ├── backup/                   # BackupPayloadCodec
│       │       │   ├── config/                   # BackendConfigValidator
│       │       │   ├── firestore/                # FirestoreProvider, Bounded snapshot flows, FirestoreErrorHandler
│       │       │   ├── media/                    # MediaCompressor, VoiceNoteManager, ChatMediaManager, SupabaseStorageRepository, WesalSoundPlayer, ApkShareHelper
│       │       │   ├── model/                    # Modularized models (UiStateAndPolicy, UserAndContact, ChatAndGroup, MessageAndOutbox, StatusAndCall, Backup)
│       │       │   ├── network/                  # NetworkConnectivityObserver
│       │       │   ├── notifications/            # WesalMessagingService, WesalNotificationHelper, CallNotificationActionReceiver
│       │       │   ├── preferences/              # DataStore ThemePreferencesRepository
│       │       │   ├── repository/               # AuthRepository (+auth/*), ChatRepository (+chat/*), StatusRepository, CallRepository, AiAssistantRepository
│       │       │   ├── webrtc/                   # WebRtcCallManager, IceServerRepository
│       │       │   └── work/                     # MessageOutboxWorker, CloudBackupWorker, ScheduledMessageWorker
│       │       └── ui/
│       │           ├── auth/                     # AuthScreen, UsernameSetupScreen
│       │           ├── components/               # WesalComponents, ChatBubbleAndComposer, ChatMessageMediaAndAudio, MessageContextOverlay, FloatingGlassComposer, MediaViewerComponents, WesalMaterialSystem, etc.
│       │           ├── navigation/               # WesalNavigation (Routes, MainAppNavHost, MainShellBackgroundSideEffects, IncomingCallOverlayHost)
│       │           ├── screens/                  # MainShellScreen, ChatsTabScreen, ChatRoomScreen, ChatScreen, StatusTabScreen (+sheets/viewer), StoryStudioDialog, StoryArchiveScreen, ContactProfileScreen, GroupInfoScreen, SharedProfileMediaSection, AccountBackupScreens, PrivacyStorageAboutScreens, CallsTabScreen, ActiveCallScreen, GuestShellScreen (+GuestChatRoomScreen/+GuestSettingsTab), ContactsScreen, SettingsTabScreen, etc.
│       │           ├── theme/                    # Color, Theme, Type, Motion, Dimens, Shapes
│       │           └── viewmodel/                # HomeViewModel, ChatRoomViewModel (+chatroom/*), ChatViewModel, SettingsViewModel, StatusViewModel, CallsViewModel, ContactsViewModel, ActiveCallViewModel, UserProfileViewModel, ContactProfileViewModel, GroupInfoViewModel
│       └── test/java/com/example/                # 33 JVM + Robolectric test suites (including Phase1EngineeringHardeningTest)
├── supabase/
│   ├── config.toml                               # Supabase Edge Function config (verify_jwt = false)
│   ├── functions/
│   │   ├── media-gate/                           # Firebase-JWT + Firestore-ACL media URL signer & Node unit tests
│   │   └── turn-ice/                             # Firebase-JWT + active-call-verified TURN ICE broker & Node unit tests
│   └── migrations/                               # Bucket creation & RLS policies
├── firestore.rules & firestore.indexes.json      # Firestore rules & indexes
├── storage.rules                                 # Firebase Storage rules
├── firebase.json & firebase-blueprint.json       # Firebase CLI config & schemas
├── backend-config.properties & .example          # Authoritative client Supabase URL & publishable key
└── Documentation (*.md)                          # README, ARCHITECTURE, ENGINEERING_AUDIT, PERFORMANCE_REPORT, ANDROID_COMPATIBILITY, SECURITY_AUDIT, PROJECT_STRUCTURE
```
