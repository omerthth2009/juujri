# Wesal Database Architecture (Phase 2)

## Authoritative Backend Identities
- **Firebase Project ID:** `wesal-ff549` (Project Number `88281940418`)
- **Android Application ID:** `com.wesal.messaging.wesalff549`
- **Firebase Android App ID:** `1:88281940418:android:09cc7d6eff5f30b85f965b`
- **Firestore Database:** `(default)`
- **Supabase Project Ref:** `fdljfaohfwlqdcroxpen` (`https://fdljfaohfwlqdcroxpen.supabase.co`)

## Firebase vs Supabase Responsibility Split
| Layer | Service | Responsibilities |
| :--- | :--- | :--- |
| Identity & Auth | Firebase Auth (Google Sign-In via Credential Manager) | Authoritative UID, ID tokens (`RS256`), session validation |
| Messaging & Signaling | Cloud Firestore `(default)` | Users, public directory, unique `/usernames`, chats, messages, outbox queue, scheduled messages, statuses metadata, contact requests, calls & ICE signaling |
| Binary Media | Supabase Storage (private buckets) | `wesal-voice`, `wesal-chat-media`, `wesal-statuses`, `wesal-avatars` |
| Media Gatekeeping | Supabase Edge Function `media-gate` | Verifies Firebase RS256 JWKS token + Firestore membership/ownership before minting short-lived signed upload/download URLs |
| TURN Relay Provisioning | Supabase Edge Function `turn-ice` | Verifies Firebase RS256 JWKS token + call participation before returning short-lived TURN credentials (`Cache-Control: no-store`) |

## Durable Local Persistence Evaluation (Room vs Firestore Persistent Cache)
**Decision:** Retain **Firestore persistent disk cache** (`persistentCacheSettings`, up to 100 MB, bounded snapshot executor) paired with the Firestore-backed per-user `outboxMessages` subcollection and DataStore preferences — do **not** introduce Room in Phase 2.

**Engineering Rationale:**
- Firestore's native persistent cache already supports offline reading, incremental snapshot deltas, deterministic ordering, and atomic local cache writes without schema-drift or dual-source-of-truth bugs between SQLite and Firestore.
- `FirestoreProvider.resetAndClearPersistence()` cleanly isolates accounts by wiping cached local documents on logout and account switching.
- Introducing Room alongside Firestore persistence would require adding KSP/Room Gradle dependencies and dual-writing every chat/message mutation, creating conflict risk with existing `MessageOutboxCoordinator` and regression tests.
- Pagination is already bounded via `observeMessages(limitToLast(pageSize))` and `fetchOlderMessages(beforeTimestamp, pageSize)`.

## Core Firestore Collections & Isolation
- `/usernames/{normalizedUsername}` — exact-get unique username registry; `list: false`. **New creates require 4–30 chars** (`isValidNewUsernameKey`); existing 3-char handles remain readable/deletable via legacy validators (`isValidUsernameKey`) with zero silent modification.
- `/users/{userId}` — strictly owner-only private profile plus subcollections:
  - `/users/{userId}/outboxMessages/{outboxId}` — persistent pending queue for reliable retries
  - `/users/{userId}/scheduledMessages/{scheduledId}`
  - `/users/{userId}/bookmarks/{bookmarkId}`
  - `/users/{userId}/notifications/{notificationId}`
  - `/users/{userId}/contacts/{contactUid}`
  - `/users/{userId}/sessions/{sessionId}`
- `/directory/{userId}` — exact-get non-PII discovery card; `list: false` to prevent scraping.
- `/chats/{chatId}` and `/chats/{chatId}/messages/{messageId}` — participant-only access (plus public channels for reads/reactions/views).
- `/statuses/{statusId}` — author and `audienceUids`-scoped stories.
- `/calls/{callId}` with `/iceCandidates` and `/peerSignals` — participant-only WebRTC signaling.
- `/invites/{inviteCode}`, `/contact_requests/{pairId}`, `/reports/{reportId}` — least-privilege access with strict key allowlists.

## Username Uniqueness Policy
- **New claims:** 4–30 chars, `[a-zA-Z0-9_]`, must contain at least one English letter, trimmed and stripped of leading `@`, lowercased to `normalizedUsername`, reserved words blocked, claimed atomically via Firestore batch/transaction alongside `users` and `directory`.
- **Existing legacy handles (3 chars):** Preserved without silent mutation in `UsernamePolicy.validateExisting(...)` and `firestore.rules` legacy helpers.
- **Uniqueness & Search:** Exact lookup via `GET /usernames/{normalizedUsername}` -> `GET /directory/{uid}`. Enumeration (`list`) is denied on both collections.
