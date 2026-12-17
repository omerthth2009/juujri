# Wesal (وصال) — Performance & Listener Hardening Report

## 1. Key Performance Optimizations Implemented

### A. Scoped Directory Listeners in `ChatRoomViewModel`
- **Issue:** Previously, entering a chat room triggered `roomAllKnownUidsFlow` widening directory lookups to include every chat in the user's account, activating `allUserChats` early and multiplying snapshot listeners.
- **Fix:**
  - `directoryMap` now subscribes strictly to `roomMemberAndContactUidsFlow` (active room participants + sender UIDs + accepted contacts).
  - Forward-target selection lazily resolves missing participant `DirectoryUser` records via one-shot `chatRepository.getDirectoryUsersByIds(missingIds)` cached in `_forwardDirectoryCache` inside `requestForwardTargets()`, leaving `allUserChats` completely dormant until forwarding is explicitly requested.

### B. Lazy Observer Gates in `SettingsViewModel`
- **Issue:** Collecting or accessing secondary account-level streams (`backupsState`, `sessionsState`, `userStories`, `restoredMessagesCount`) could spin up Firestore queries before the user ever visits Backup or Privacy & Security sub-screens.
- **Fix:**
  - Added opt-in gate flows (`_backupsRequested`, `_sessionsRequested`, `_storyArchiveRequested`, `_restoredCountRequested`) via `flatMapLatest` and explicit `ensureBackupsLoaded()`, `ensureSessionsLoaded()`, `ensureStoryArchiveLoaded()`, and `ensureRestoredMessagesCountLoaded()` activation calls triggered in `AccountAndBackupScreen` and `PrivacySecurityScreen`.

### C. Eliminated Unconditional Startup Firestore Writes in `StatusViewModel`
- **Issue:** `StatusViewModel.init` previously combined `acceptedContacts` and `currentUserProfile` and unconditionally invoked `statusRepository.syncActiveStoriesAudience(contacts, blocked)` even during cold-start transient emissions (`emptyList()`, `null` profile) or when the user owned zero active non-archived stories.
- **Fix:**
  - Combined `activeStatusesFlow`, `acceptedContacts`, and `currentUserProfile`, gating `syncActiveStoriesAudience` strictly on:
    1. User owns `>= 1` active, non-archived status (`authorId == currentUserId && active && !archived`).
    2. `currentUserProfile` has settled (`!= null`).
    3. Canonical sorted `(contacts, blocked)` audience signature changed since the last sync.

### D. Compose List Stability & Recomposition Hygiene
- **Fixes Applied:**
  - `StatusTabScreen.kt` — Memoized derived `myGroup`, `otherGroups`, `recentGroups`, `mutedGroups`, `recentUnviewed`, `viewed` lists with `remember(...)` and attached explicit `key` + `contentType` across all `LazyColumn` and `LazyRow` blocks.
  - `GuestShellScreen.kt` & `GuestSettingsTab.kt` — Extracted `GuestChatRoom` and `GuestSettingsTab` into standalone files, removed dead UI state/pickers, added `remember` on filtered group lists, and ensured `key` + `contentType` across all lazy lists.
  - `ChatsTabScreen.kt` — Verified stable `key` + `contentType` across both the main conversation `LazyColumn` and contact picker `LazyColumn`.

---

## 2. Concurrency & Memory Safeguards Verified

| Subsystem | Safeguard |
|---|---|
| Firestore Snapshot Decoding | Bounded `FirestoreSnapshotExecutor` offloads JSON/model mapping off the Main thread |
| Outbox Durability | Firestore `outboxMessages` + `MessageOutboxWorker` guarantees process-death & offline recovery with idempotent message IDs |
| Bitmap & Media Decoding | LruCache-backed `MediaCompressor` with two-pass `inJustDecodeBounds` + `inSampleSize` downsampling |
| Account Switching | Cleans DataStore session keys, Supabase media cache, local media directories, notifications, and `FirestoreProvider` persistence |
