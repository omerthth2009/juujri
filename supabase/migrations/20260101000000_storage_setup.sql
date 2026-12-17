-- Wesal (وصال) Supabase Storage Migration (Free Plan Compatible)
-- Reproducible migration corresponding to /supabase/storage_setup.sql.
-- All chat, voice, and status buckets are PRIVATE (public = false).
-- Access is gated exclusively through signed URLs minted by the `media-gate` Edge Function
-- after verifying the caller's Firebase Auth ID token and Cloud Firestore permissions.

INSERT INTO storage.buckets (id, name, public, file_size_limit, allowed_mime_types)
VALUES
  (
    'wesal-voice',
    'wesal-voice',
    false,
    10485760,
    ARRAY['audio/mp4', 'audio/m4a', 'audio/aac', 'audio/x-m4a', 'audio/mpeg', 'audio/3gpp', 'audio/ogg']
  ),
  (
    'wesal-chat-media',
    'wesal-chat-media',
    false,
    31457280,
    NULL
  ),
  (
    'wesal-statuses',
    'wesal-statuses',
    false,
    31457280,
    ARRAY[
      'image/jpeg', 'image/jpg', 'image/png', 'image/webp', 'image/heic', 'image/heif', 'image/gif',
      'video/mp4', 'video/quicktime', 'video/webm', 'video/3gpp', 'video/x-m4v', 'video/x-matroska', 'video/mpeg'
    ]
  ),
  (
    'wesal-avatars',
    'wesal-avatars',
    true,
    5242880,
    ARRAY['image/jpeg', 'image/jpg', 'image/png', 'image/webp']
  )
ON CONFLICT (id) DO UPDATE
SET
  public = EXCLUDED.public,
  file_size_limit = EXCLUDED.file_size_limit,
  allowed_mime_types = EXCLUDED.allowed_mime_types;

DROP POLICY IF EXISTS "wesal_deny_direct_private_select" ON storage.objects;
DROP POLICY IF EXISTS "wesal_deny_direct_insert" ON storage.objects;
DROP POLICY IF EXISTS "wesal_deny_direct_update" ON storage.objects;
DROP POLICY IF EXISTS "wesal_deny_direct_delete" ON storage.objects;

CREATE POLICY "wesal_deny_direct_private_select"
ON storage.objects
FOR SELECT
TO anon, authenticated
USING (
  bucket_id NOT IN ('wesal-voice', 'wesal-chat-media', 'wesal-statuses', 'wesal-avatars')
);

CREATE POLICY "wesal_deny_direct_insert"
ON storage.objects
FOR INSERT
TO anon, authenticated
WITH CHECK (
  bucket_id NOT IN ('wesal-voice', 'wesal-chat-media', 'wesal-statuses', 'wesal-avatars')
);

CREATE POLICY "wesal_deny_direct_update"
ON storage.objects
FOR UPDATE
TO anon, authenticated
USING (
  bucket_id NOT IN ('wesal-voice', 'wesal-chat-media', 'wesal-statuses', 'wesal-avatars')
)
WITH CHECK (
  bucket_id NOT IN ('wesal-voice', 'wesal-chat-media', 'wesal-statuses', 'wesal-avatars')
);

CREATE POLICY "wesal_deny_direct_delete"
ON storage.objects
FOR DELETE
TO anon, authenticated
USING (
  bucket_id NOT IN ('wesal-voice', 'wesal-chat-media', 'wesal-statuses', 'wesal-avatars')
);
