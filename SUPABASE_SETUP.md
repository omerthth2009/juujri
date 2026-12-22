# Supabase Storage Setup Guide for Wesal (وصال) — Free Plan

> **Permanent Supabase Configuration (GitHub Single Source of Truth):**
> - **Project Reference:** `fdljfaohfwlqdcroxpen` (tracked in `supabase/config.toml`)
> - **Project URL:** `https://fdljfaohfwlqdcroxpen.supabase.co` (tracked in `backend-config.properties`)
> - **Required Server-Side Edge Function Secrets (`media-gate` & `turn-ice`):** `FIREBASE_PROJECT_ID=wesal-ff549`, `FIRESTORE_DATABASE_ID=(default)`
> - **Required Server-Side TURN Secrets (`turn-ice`):** `METERED_TURN_USERNAME` + `METERED_TURN_CREDENTIAL` (or dynamic `METERED_API_KEY` + `METERED_APP_DOMAIN`)
> - Never create another Supabase project, replace `fdljfaohfwlqdcroxpen`, overwrite production secrets with guesses, or commit `SUPABASE_SERVICE_ROLE_KEY`.

Wesal uses **Firebase Authentication** and **Cloud Firestore** for user identity, contacts, chat metadata, and security rules, and **Supabase** (`fdljfaohfwlqdcroxpen`) for:
- **Storage** (`wesal-voice`, `wesal-chat-media`, `wesal-statuses`, `wesal-avatars`), gated by Edge Function `media-gate`.
- **WebRTC TURN/STUN Issuance**, gated by Edge Function `turn-ice` for active 1-to-1 voice calls.

Both Edge Functions:
1. Verify the caller's **Firebase Auth ID Token** (`X-Firebase-Auth`) using Google's public JWKS (`wesal-ff549`).
2. Verify **Cloud Firestore permissions** (`(default)` database) using the caller's Firebase ID token.
3. Keep `SUPABASE_SERVICE_ROLE_KEY` and Metered TURN credentials strictly server-side in Supabase Secrets.

---

## 1. Existing Supabase Project (Do Not Replace)
- **Project Ref:** `fdljfaohfwlqdcroxpen`
- **Project URL:** `https://fdljfaohfwlqdcroxpen.supabase.co`
- **Publishable Key:** configured in `/backend-config.properties` (`sb_publishable_...`)
> ⚠️ Never copy `service_role`, `sb_secret_`, or TURN passwords into Android `.env`, `BuildConfig`, or client source code.

---

## 2. Storage Buckets & Zero-Trust RLS Policies
Tracked migration: `/supabase/migrations/20260101000000_storage_setup.sql`

Provisioned buckets:
- `wesal-voice` (Private, 10 MB limit)
- `wesal-chat-media` (Private, 30 MB limit)
- `wesal-statuses` (Private, 30 MB limit)
- `wesal-avatars` (Public read-only, 5 MB limit; writes/deletes gated by `media-gate`)

---

## 3. Deploy the `media-gate` & `turn-ice` Edge Functions
Both functions disable Supabase's built-in JWT check (`verify_jwt = false` in `/supabase/config.toml`) because callers authenticate with Firebase Auth ID tokens (`X-Firebase-Auth`).

```bash
supabase link --project-ref fdljfaohfwlqdcroxpen

supabase functions deploy media-gate --no-verify-jwt
supabase functions deploy turn-ice --no-verify-jwt
```

---

## 4. Authoritative Android Client Config
Tracked non-secret client configuration lives strictly in `/backend-config.properties`:
- `SUPABASE_URL` = `https://fdljfaohfwlqdcroxpen.supabase.co`
- `SUPABASE_ANON_KEY` = `sb_publishable_HtPkF9lBmXfhqV1LhQH4cw_JLu61cFq`

Do **NOT** duplicate or override `SUPABASE_URL` or `SUPABASE_ANON_KEY` in `.env`, `local.properties`, or AI Studio Secrets—Gradle `validateBackendConfig` rejects conflicting client overrides so clean GitHub imports stay pinned to `fdljfaohfwlqdcroxpen`.

Verify consistency at any time:
```bash
./gradlew :app:validateBackendConfig
```

---

## 5. Phase 2 Client Networking & Verification Status
- Both `SupabaseStorageRepository` (`media-gate` + signed URL transfers) and `IceServerRepository` (`turn-ice`) now share `WesalHttpClients` connection pooling, `ConnectionSpec.MODERN_TLS`, explicit call timeouts, `X-Idempotency-Key` headers, single forced Firebase token refresh on HTTP `401`, and bounded exponential backoff on transient failures (`408`/`429`/`5xx`/DNS/timeout — never retrying TLS or `401`/`403`/`404`).
- Edge Function authorization tests (`node --test supabase/functions/media-gate/media_gate_authz.test.mjs supabase/functions/turn-ice/turn_ice_authz.test.mjs`) pass locally.
- Live Supabase uploads/downloads and live TURN relay calls are **`NOT RUN`** in this offline build container.

