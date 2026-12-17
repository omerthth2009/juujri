# Wesal (وصال) — Firebase Architecture, Messaging & Deployment Guide

## 0. Permanent Backend Configuration & Agent Switching Rules (Single Source of Truth)
GitHub is the single source of truth for Wesal's client and backend source configuration:
- **Firebase Project ID:** `wesal-ff549` (Project Number: `88281940418`)
- **Firebase Android App ID:** `1:88281940418:android:09cc7d6eff5f30b85f965b`
- **Google Sign-In Web OAuth Client ID:** `88281940418-s96d4im4tfvbt0am8tgjr333ohu6q3eu.apps.googleusercontent.com`
- **Firestore Database ID:** `(default)` (configured in `app/src/main/res/values/firebase_applet_config.xml` and `firebase.json`)
- **Android Application ID:** `com.wesal.messaging.wesalff549` (Kotlin `namespace` remains `com.example`)
- **Supabase Project Reference:** `fdljfaohfwlqdcroxpen` (`https://fdljfaohfwlqdcroxpen.supabase.co` in `backend-config.properties` and `supabase/config.toml`)
- **Supabase Server-Side Edge Function Secrets (`media-gate` & `turn-ice`):** `FIREBASE_PROJECT_ID=wesal-ff549`, `FIRESTORE_DATABASE_ID=(default)` (plus `METERED_TURN_USERNAME` / `METERED_TURN_CREDENTIAL` for `turn-ice`, kept strictly on Supabase and never committed to GitHub)

**Mandatory Rules for AI Agents & Development Environments:**
1. Inspect the committed GitHub configuration first (`app/google-services.json`, `app/src/main/res/values/firebase_applet_config.xml`, `firebase.json`, `backend-config.properties`, `supabase/config.toml`) and run `gradle verifyCleanImport`.
2. Never run `ProvisionFirebase`, never create a new Firebase project, and never create another Firestore database.
3. Never replace `app/google-services.json` with an applet-generated file and never change `applicationId` without explicit authorization.
4. Never replace Supabase project `fdljfaohfwlqdcroxpen` or overwrite production Edge Function secrets with guessed values.
5. Never rebuild the backend architecture from scratch; preserve all existing authentication, data, security rules, and account isolation.
6. If any configuration appears missing, report the exact missing item instead of generating a replacement (`gradle validateBackendConfig` fails builds automatically on drift).
7. Never commit Service Role Keys, Supabase Secret Keys, Firebase Admin credentials, private signing keys (`.jks`/`.keystore`), or debug App Check tokens. (For local debug builds from a fresh GitHub clone, decode `debug.keystore` from tracked `debug.keystore.base64` via `base64 -d debug.keystore.base64 > debug.keystore` — see `CLEAN_IMPORT_VERIFICATION.md`.)

## 1. Provisioned Runtime Backend
This project (`wesal-ff549`) connects to Firebase Authentication (Google Sign-In via Jetpack Credential Manager), Cloud Firestore using database ID `(default)` (configured in `app/src/main/res/values/firebase_applet_config.xml`), Firebase AI Logic + App Check, Firebase Cloud Messaging (`WesalMessagingService`), and Supabase (`fdljfaohfwlqdcroxpen`) for Storage (`wesal-voice`, `wesal-chat-media`, `wesal-statuses`, `wesal-avatars` via `media-gate`) and 1-to-1 WebRTC TURN issuance (`turn-ice`).

> **Environment & Storage Notes:**
> - Authoritative tracked client backend configuration lives strictly in `app/google-services.json`, `app/src/main/res/values/firebase_applet_config.xml`, and `backend-config.properties` (Gradle `validateBackendConfig` rejects conflicting overrides). Server-only secrets such as `SUPABASE_SERVICE_ROLE_KEY` and Metered TURN credentials remain exclusively in Supabase Edge Function secrets.
> - Voice messages up to 120 seconds record to `.m4a` and upload to Supabase Storage (`wesal-voice` at `voice_messages/{conversationId}/{messageId}.m4a` via `media-gate` signed URLs) through durable WorkManager retries (`MessageOutboxWorker`), storing metadata and `storagePath`/`mediaUrl` in Firestore.
> - 1-to-1 voice calling (`ActiveCallScreen`) exchanges SDP/ICE signaling in Firestore (`/calls/{callId}`) and fetches TURN/STUN credentials from `turn-ice`; text, image, and video stories operate via Firestore + `wesal-statuses`.
> - FCM push notifications suppress foreground banners when the user is already viewing the target conversation (`WesalNotificationHelper.activeChatId`).
> - Production `/storage.rules`, `/functions/index.js`, `/firestore.indexes.json`, `/supabase/migrations/20260101000000_storage_setup.sql`, `/supabase/functions/media-gate/index.ts`, and `/supabase/functions/turn-ice/index.ts` are included at the repository root for deployment.

## 2. Firestore Data Model
- `/users/{userId}` (`PrivateUser`): Private account metadata, email, `photoBase64`, pinned/archived/muted chat lists, `blockedUserIds`, `customFolders`, privacy settings (`lastSeenPrivacy`, `profilePhotoPrivacy`, `storyPrivacyDefault`, `readReceiptsEnabled`), `fcmToken`, and `wallpaperPreset`.
  - `/users/{userId}/contacts/{contactUid}` (`ContactRecord`): Accepted mutual contacts unlocked without phone numbers.
  - `/users/{userId}/outboxMessages/{outboxId}` (`OutboxMessage`): Durable queued messages & pending voice uploads for WorkManager retries.
  - `/users/{userId}/backups/{backupId}`: Cloud backup snapshots.
  - `/users/{userId}/sessions/{sessionId}`: Active device sessions.
  - `/users/{userId}/bookmarks/{bookmarkId}`: Starred/bookmarked messages (owner-only read/create/delete).
  - `/users/{userId}/notifications/{notificationId}`: Owner-scoped notification log & read markers (owner-only read/create/update `read`/delete).
- `/contact_requests/{pairId}` (`ContactRequest`): Username/directory contact requests (`PENDING`, `ACCEPTED`, `REJECTED`, `CANCELLED`).
- `/directory/{userId}` (`DirectoryUser`): Public searchable non-PII directory with privacy-filtered `showOnlineStatus`, `showPhoto`, and `photoBase64`.
- `/chats/{chatId}` (`Chat`) & `/chats/{chatId}/messages/{messageId}` (`Message`): Direct 1:1, Group, and Channel conversations with delivery/read ticks (`deliveredTo`, `readBy`), unread counters, pinning, typing indicators, polls, reactions, replies, editing, and soft deletion.
- `/invites/{inviteCode}` (`ChatInvite`): Direct invite-code lookup (get-only, list disabled).
- `/statuses/{statusId}` (`StatusItem`): Text, image, and video stories with privacy modes (`CONTACTS`, `EVERYONE`, `EXCLUDE`, `CUSTOM`), `audienceUids`, viewer lists, reactions, archival, and 24-hour `expiresAt`.
- `/calls/{callId}` (`CallRecord`) & `/calls/{callId}/iceCandidates/{candidateId}`: WebRTC SDP Offer/Answer and ICE signaling for active 1-to-1 voice calls.
- `/reports/{reportId}` (`UserReport`): Authenticated abuse/safety reports.

## 3. Deploying Rules, Indexes, Storage & Functions via Firebase CLI
```bash
# 1. Deploy Firestore rules & composite indexes
firebase deploy --only firestore:rules,firestore:indexes

# 2. Deploy Storage rules (when Firebase Storage bucket is enabled)
firebase deploy --only storage

# 3. Deploy Cloud Functions (Blaze plan required)
cd functions && npm install && cd ..
firebase deploy --only functions
```

## 4. Running Local Security Rules Tests
```bash
firebase emulators:exec --only firestore "node --test firestore.test.js"
```
