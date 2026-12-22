-- Wesal (وصال) C-06 Optional Phased Cutover: Private Avatar Bucket Migration
-- IMPORTANT:
-- Do NOT execute this migration until all active mobile builds support signed avatar downloads
-- AND Supabase Edge Function secret `MEDIA_GATE_PRIVATE_AVATARS=true` has been deployed.
-- Existing clients reading `photoUrl` public URLs will fail once `public = false` is applied.

-- Phase 2 Cutover (make `wesal-avatars` private):
UPDATE storage.buckets
SET public = false
WHERE id = 'wesal-avatars';

-- Rollback (restore public read compatibility if older clients break):
-- UPDATE storage.buckets
-- SET public = true
-- WHERE id = 'wesal-avatars';
