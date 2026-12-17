-- Wesal (وصال) Supabase Storage Setup (Free Plan Compatible)
-- Run this script once in your Supabase Dashboard -> SQL Editor.
-- All chat, voice, and status buckets are PRIVATE (public = false).
-- Access is gated exclusively through signed URLs minted by the `media-gate` Edge Function
-- after verifying the caller's Firebase Auth ID token and Cloud Firestore permissions.

-- 1. Create Private & Controlled Storage Buckets
INSERT INTO storage.buckets (id, name, public, file_size_limit, allowed_mime_types)
VALUES
  (
    'wesal-voice',
    'wesal-voice',
    false,
    10485760, -- 10 MB max for voice messages (<= 2 minutes)
    ARRAY['audio/mp4', 'audio/m4a', 'audio/aac', 'audio/x-m4a', 'audio/mpeg', 'audio/3gpp', 'audio/ogg']
  ),
  (
    'wesal-chat-media',
    'wesal-chat-media',
    false,
    31457280, -- 30 MB max for chat images, videos, thumbnails, and documents
    NULL
  ),
  (
    'wesal-statuses',
    'wesal-statuses',
    false,
    31457280, -- 30 MB max for image and video stories
    ARRAY[
      'image/jpeg', 'image/jpg', 'image/png', 'image/webp', 'image/heic', 'image/heif', 'image/gif',
      'video/mp4', 'video/quicktime', 'video/webm', 'video/3gpp', 'video/x-m4v', 'video/x-matroska', 'video/mpeg'
    ]
  ),
  (
    'wesal-avatars',
    'wesal-avatars',
    true, -- Read-only public delivery by unguessable path; writes/deletes locked behind media-gate
    5242880, -- 5 MB max for profile avatars
    ARRAY['image/jpeg', 'image/jpg', 'image/png', 'image/webp']
  )
ON CONFLICT (id) DO UPDATE
SET
  public = EXCLUDED.public,
  file_size_limit = EXCLUDED.file_size_limit,
  allowed_mime_types = EXCLUDED.allowed_mime_types;

-- 2. Enforce Zero-Trust RLS Policies on storage.objects
-- Note: Direct client reads/writes using only SUPABASE_ANON_KEY are denied.
-- Signed upload/download URLs generated with SUPABASE_SERVICE_ROLE_KEY inside `media-gate`
-- continue to work securely with per-user & per-conversation Firestore authorization.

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
