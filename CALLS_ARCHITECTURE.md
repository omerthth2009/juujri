# Wesal Calls Architecture (Phase 2)

## Separation From Messaging
- Call signaling lives exclusively under `/calls/{callId}` with `/iceCandidates` and `/peerSignals` subcollections, completely separate from `/chats/{chatId}/messages`.
- Live media flows over WebRTC peer connections; Firestore is used strictly for signaling and state transitions.

## Backend Identity & TURN Provisioning
- **Edge Function:** `https://fdljfaohfwlqdcroxpen.supabase.co/functions/v1/turn-ice`
- **Auth:** Requires `X-Firebase-Auth: Bearer <Firebase ID Token>` verified server-side via RS256 JWKS against project `wesal-ff549`. Server verifies the caller is a participant in the `(default)` Firestore call document before returning TURN credentials.
- **No Client Secrets:** No TURN passwords or service-role keys are embedded in Android code. Responses carry `Cache-Control: no-store`.
- **Networking:** `IceServerRepository` uses the shared pooled `WesalHttpClients.edgeControlClient` (`MODERN_TLS`, 8 s connect / 12 s read / 25 s call timeout, `X-Idempotency-Key: turn-ice:<callId>`, bounded retry with exponential backoff on transient failures, single forced Firebase token refresh on HTTP `401`).
- **Group Calls Policy:** Group calls fall back to STUN-only with an explicit Arabic notice (`GROUP_CALL_STUN_ONLY_NOTICE_AR`) rather than exposing TURN relays to multi-party meshes.

## Call Authorization & State Machine
Enforced server-side by `firestore.rules` and client-side by `CallRepository`:
- Only `participantIds` may read/write `/calls/{callId}`, `/iceCandidates`, and `/peerSignals`.
- `callerId == request.auth.uid` on create; initial status must be `INITIATING` or `RINGING`.
- Direct-call `offerSdp` / `callerVideoEnabled` can only be updated by `callerId`; `answerSdp` / `calleeVideoEnabled` only by `calleeId`.
- Terminal statuses (`ENDED`, `REJECTED`, `MISSED`, `FAILED`) are immutable once reached (`!isTerminalCallStatus(existing().status)`).
- Teardown runs inside a `NonCancellable` termination scope in `CallRepository` to reduce stuck-call states.

## Audio Routing, Bluetooth & Reconnection
Implemented in `WebRtcCallManager`:
- Requests `AUDIOFOCUS_GAIN_TRANSIENT` with `USAGE_VOICE_COMMUNICATION` / `CONTENT_TYPE_SPEECH` and sets `AudioManager.MODE_IN_COMMUNICATION`.
- Tracks Bluetooth availability via `AudioDeviceCallback` and checks `BLUETOOTH_CONNECT` runtime permission on Android 12+ (`API 31+`) before routing to `TYPE_BLUETOOTH_SCO` / `TYPE_BLE_HEADSET`.
- Automatically falls back to speaker (video) or earpiece (audio) if Bluetooth disconnects mid-call.
- Uses `ContinualGatheringPolicy.GATHER_CONTINUALLY`, reports ICE `DISCONNECTED` as `RECONNECTING`, and exposes live RTT/packet-loss telemetry via `pollNetworkStats()`.

## Resource Cleanup
`WebRtcCallManager.dispose()` uses an atomic `compareAndSet(false, true)` guard and synchronized teardown:
1. Disables outgoing tracks and clears Compose `VideoTrack` state references (`prepareForDisposal()`).
2. Unregisters `AudioDeviceCallback`.
3. Stops/disposes `Camera2` capturer, local tracks, sources, and `SurfaceTextureHelper`.
4. Closes/disposes all group and 1:1 `PeerConnection` instances, `PeerConnectionFactory`, and owned `EglBase`.
5. Abandons audio focus, clears communication device / stops SCO, and restores prior `AudioManager.mode`.

## Live Call Verification Status
- **Edge Function authz tests (`turn_ice_authz.test.mjs`):** Executed locally (`PASS`).
- **Live two-device WebRTC audio/video call:** **`NOT RUN`** (no physical devices or Android emulator in this build container).
