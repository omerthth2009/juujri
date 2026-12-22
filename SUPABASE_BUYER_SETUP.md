# Supabase & TURN Buyer Setup Guide — Wesal (وصال)

## Developer Test Backend vs Buyer Backend
| Setting | Current Test Backend | Buyer Production Backend |
| :--- | :--- | :--- |
| Project Ref | `fdljfaohfwlqdcroxpen` | `YOUR_SUPABASE_PROJECT_REF` |
| Project URL | `https://fdljfaohfwlqdcroxpen.supabase.co` | `https://YOUR_SUPABASE_PROJECT_REF.supabase.co` |
| Client Key | Publishable key in `backend-config.properties` | Your project's **publishable/anon** key only |

---

## 1. Create Supabase Project & Apply Storage Migration
1. Create a project at [Supabase Dashboard](https://supabase.com/dashboard).
2. Link the CLI to your project:
   ```bash
   supabase link --project-ref YOUR_SUPABASE_PROJECT_REF
   ```
3. Run the storage bucket & zero-trust RLS migration (`supabase/migrations/20260101000000_storage_setup.sql`) via SQL Editor or `supabase db push`. This creates:
   - `wesal-voice` (private, 10 MB limit)
   - `wesal-chat-media` (private, 30 MB limit)
   - `wesal-statuses` (private, 30 MB limit)
   - `wesal-avatars` (public read, 5 MB limit; writes/deletes gated by `media-gate`)

## 2. Configure Private Server-Side Edge Function Secrets
Never commit these values or place them in Android `.env` / `backend-config.properties`. Set them exclusively via Supabase Secrets:

```bash
supabase secrets set \
  FIREBASE_PROJECT_ID=YOUR_FIREBASE_PROJECT_ID \
  FIRESTORE_DATABASE_ID="(default)" \
  SUPABASE_URL="https://YOUR_SUPABASE_PROJECT_REF.supabase.co" \
  SUPABASE_SERVICE_ROLE_KEY="YOUR_SUPABASE_SERVICE_ROLE_KEY"
```

### TURN Relay Credentials (`turn-ice`)
Configure **either** dynamic Metered API credentials (recommended) **or** static TURN credentials server-side:

```bash
# Option A: Dynamic Metered API
supabase secrets set \
  METERED_API_KEY="YOUR_METERED_API_KEY" \
  METERED_APP_DOMAIN="YOUR_APP.metered.live"

# Option B: Static TURN credentials
supabase secrets set \
  METERED_TURN_USERNAME="YOUR_TURN_USERNAME" \
  METERED_TURN_CREDENTIAL="YOUR_TURN_CREDENTIAL"
```

## 3. Update `supabase/config.toml` & Deploy Edge Functions
1. Update `project_id = "YOUR_SUPABASE_PROJECT_REF"` in `supabase/config.toml`.
2. Ensure both functions retain `verify_jwt = false` (they verify **Firebase Auth RS256 ID tokens** via `X-Firebase-Auth` directly against Google's JWKS).
3. Update the expected Firebase project ID check in `supabase/functions/media-gate/index.ts` and `supabase/functions/turn-ice/index.ts` if changing away from `wesal-ff549`.
4. Deploy:
   ```bash
   supabase functions deploy media-gate --no-verify-jwt
   supabase functions deploy turn-ice --no-verify-jwt
   ```

## 4. Configure Android Client (`backend-config.properties`)
Copy `backend-config.example.properties` to `backend-config.properties` and set only public values:

```properties
SUPABASE_URL=https://YOUR_SUPABASE_PROJECT_REF.supabase.co
SUPABASE_ANON_KEY=YOUR_SUPABASE_PUBLISHABLE_OR_ANON_KEY
```

Update `expectedSupabaseRef`, `expectedSupabaseUrl`, and `expectedSupabasePublishableKey` in `app/build.gradle.kts` (`validateBackendConfig`) to match your project, then verify:

```bash
./gradlew :app:validateBackendConfig --console=plain
node --test supabase/functions/media-gate/media_gate_authz.test.mjs supabase/functions/turn-ice/turn_ice_authz.test.mjs
```
