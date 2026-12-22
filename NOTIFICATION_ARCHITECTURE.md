# Wesal Notification Architecture (Phase 2)

## FCM Token Lifecycle & Ownership
- **Registration & Refresh:** `WesalMessagingService.onNewToken(token)` checks `FirebaseApp` initialization and captures the current `Firebase.auth.currentUser?.uid`, verifying the UID has not changed before calling `authRepository.syncFcmToken(tokenOverride = token)`.
- **Server Ownership:** Tokens are stored solely on the owner's private `/users/{uid}` document (`fcmToken`), which is owner-only under `firestore.rules`.
- **Logout Cleanup:** `AuthRepository.prepareRemoteSignOut()` clears `fcmToken` and cancels pending WorkManager jobs and local notifications (`WesalNotificationHelper.cancelAllNotifications`) so signed-out or switched devices stop receiving notifications for the previous account.

## Notification Channels
| Channel ID | Name (AR) | Importance | Purpose |
| :--- | :--- | :--- | :--- |
| `wesal_messages` | الرسائل والتحديثات | `IMPORTANCE_HIGH` | Direct and group message alerts |
| `wesal_calls` | المكالمات الواردة | `IMPORTANCE_HIGH` | Incoming and missed audio/video calls |
| `wesal_voice_playback` | تشغيل الرسائل الصوتية | `IMPORTANCE_LOW` | Background voice-note playback controls (silent) |

## Payload Routing & Deduplication
`WesalMessagingService.onMessageReceived`:
1. Verifies `activeUid = Firebase.auth.currentUser?.uid` is present.
2. Enforces `targetUid == activeUid` when `recipientUid` is supplied — silently drops cross-account payloads.
3. Routes `MISSED_CALL` -> cancels ringing notification and calls `showMissedCallNotification(..., expectedUid = activeUid)`.
4. Routes `CALL` (non-group) -> `showIncomingCallNotification(..., expectedUid = activeUid)`.
5. Suppresses message alerts if `chatId == WesalNotificationHelper.activeChatId`.
6. Supports `GROUP_MESSAGE` / `isGroup=true` with group key `"wesal_group_$chatId"`.
7. Deduplicates repeated message deliveries via a bounded LRU `seenMessageIds` cache (max 200 entries), cleared on `cancelAllNotifications`.

## PendingIntent Security & Cross-Account Protection
- All `PendingIntent` instances use `PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE`.
- Accept-call launches `MainActivity` directly (`PendingIntent.getActivity`), avoiding Android 12+ notification trampoline blocks.
- Explicit internal package scoping (`setPackage(context.packageName)`) is set on call action intents.
- `EXTRA_EXPECTED_UID` is embedded in message, incoming-call, and missed-call intents.
- `CallNotificationActionReceiver.isExpectedAccountMatch(expectedUid, activeUid)` blocks a stale decline action from rejecting a call belonging to a different signed-in account.

## Lock-Screen Privacy
- Message notifications use `NotificationCompat.VISIBILITY_PRIVATE` with a generic public version (`"رسالة جديدة"` / `"رسالة جديدة في مجموعة"`) so private message content is hidden on locked screens.
- Missed-call notifications use `NotificationCompat.VISIBILITY_PRIVATE` with a generic public version (`"مكالمة فائتة"`).
- Incoming call notifications use `NotificationCompat.CATEGORY_CALL` / `CallStyle.forIncomingCall` with `VISIBILITY_PUBLIC` for urgent call answering UX.
