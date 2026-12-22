# Wesal Messaging Lifecycle (Phase 2)

## Explicit Delivery State Machine
Implemented via `com.example.data.model.MessageDeliveryState` (backward-compatible with legacy Firestore `deliveryStatus` strings):

1. `DRAFT` (rank 0, legacy `DRAFT`) — locally authored, not yet enqueued.
2. `QUEUED` (rank 1, legacy `PENDING`) — persisted in `/users/{uid}/outboxMessages/{outboxId}` waiting for network/retry window.
3. `SENDING` (rank 2, legacy `PENDING`) — active upload/transmission in progress.
4. `FAILED` (rank 2, legacy `FAILED`) — non-retryable error or retries exhausted; user can retry manually.
5. `SENT_TO_SERVER` (rank 3, legacy `SENT`) — confirmed by Firestore server transaction acknowledgment (`commitIdempotentMessageTransaction`).
6. `DELIVERED_TO_RECIPIENT` (rank 4, legacy `DELIVERED`) — recipient appended their UID to `deliveredTo`.
7. `READ` (rank 5, legacy `READ`) — recipient appended their UID to `readBy`.

## Monotonic Conflict Handling & Deduplication
- `MessageDeliveryState.mergeMonotonic(local, remote)` guarantees older remote snapshots never downgrade already acknowledged states (e.g., `READ` or `DELIVERED_TO_RECIPIENT` never revert to `PENDING` or `SENT`).
- `ChatRepository.mergeMessagePreservingMonotonicState(...)` unions `deliveredTo`/`readBy` lists and clears `pendingSync` once server rank is reached.
- `ChatRepository.deduplicateAndOrderMessages(...)` deduplicates by stable `effectiveMessageId()` and orders deterministically by `(createdAt.seconds, createdAt.nanoseconds, effectiveMessageId)`.

## Send & Idempotency Flow
1. Message is saved in the per-user durable outbox before network transmission with a stable `messageId` (= `outboxId`).
2. UI renders it immediately in `QUEUED`/`SENDING` state (never as `DELIVERED`).
3. If media is attached, `ChatOutboxCoordinator` uploads via `SupabaseStorageRepository` (`media-gate` signed URL) with `X-Idempotency-Key` and tracks progress using `ProgressFileRequestBody` and `MediaTransferTask` ownership metadata.
4. Message write uses `commitIdempotentMessageTransaction` (15 s timeout): checks `transaction.get(messageRef).exists()` first to prevent duplicate messages on retry.
5. Delivery (`deliveredTo`) and read (`readBy`) receipts are updated independently by recipients via append-only Firestore rule checks.

## Offline Queue & Background Retries
- `MessageOutboxWorker` (WorkManager, `NetworkType.CONNECTED`) flushes pending items with explicit `expectedUid` binding across `enqueueFlush`, `scheduleDelayedFlush`, and `syncPending`.
- If the active Firebase user changes during execution, the worker stops immediately without touching the new account's data.
- Transient failures use bounded exponential backoff (`OutboxMessage.computeBackoffDelayMillis`, 10 s base up to 15 min max, max 6 retries).
- HTTP control calls use `WesalHttpClients.executeWithBackoff` (max 2 retries with jitter, never retrying `SSLException`, `401`, `403`, or `404`).

## Actual Encryption Model (Important)
- **Transport Encryption:** All network connections to Firebase, Firestore, Supabase Storage, and Edge Functions enforce **TLS** (`ConnectionSpec.MODERN_TLS`, HTTPS only, certificate validation never disabled).
- **At-Rest Protection:** Data is stored in Google Cloud Firestore and private Supabase Storage buckets protected by server-side access rules (`firestore.rules` + `media-gate`).
- **Not End-to-End Encrypted (E2EE):** Messages and media are **not** currently end-to-end encrypted with client-only keys. TLS encrypts data in transit; it must not be described as E2EE.
