package com.example

import com.example.data.model.DirectoryUser
import com.example.data.repository.AuthRepository
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class Batch8RemediationRegressionTest {

    @Test
    fun c06_directoryUser_hidesPhotoUrlAndPhotoBase64WhenShowPhotoIsFalse() {
        val visibleUser = DirectoryUser(
            uid = "u1",
            displayName = "User 1",
            photoUrl = "https://fdljfaohfwlqdcroxpen.supabase.co/storage/v1/object/public/wesal-avatars/avatars/u1/a.jpg",
            photoBase64 = "data:image/jpeg;base64,/9j/4AAQ",
            showPhoto = true,
        )
        assertEquals(
            "https://fdljfaohfwlqdcroxpen.supabase.co/storage/v1/object/public/wesal-avatars/avatars/u1/a.jpg",
            visibleUser.visiblePhotoUrl(),
        )
        assertEquals("data:image/jpeg;base64,/9j/4AAQ", visibleUser.visiblePhotoBase64())

        val hiddenUser = visibleUser.copy(showPhoto = false)
        assertNull(hiddenUser.visiblePhotoUrl())
        assertNull(hiddenUser.visiblePhotoBase64())
    }

    @Test
    fun c06_extractAvatarStoragePath_handlesPublicSignedAndRelativePathsWithoutTraversal() {
        val publicUrl = "https://fdljfaohfwlqdcroxpen.supabase.co/storage/v1/object/public/wesal-avatars/avatars/u1/avatar_1.jpg?t=1"
        val signedUrl = "https://fdljfaohfwlqdcroxpen.supabase.co/storage/v1/object/sign/wesal-avatars/avatars/u2/avatar_2.jpg?token=abc"
        val relative = "avatars/u3/avatar_3.jpg"

        assertEquals("avatars/u1/avatar_1.jpg", AuthRepository.extractAvatarStoragePath(publicUrl))
        assertEquals("avatars/u2/avatar_2.jpg", AuthRepository.extractAvatarStoragePath(signedUrl))
        assertEquals("avatars/u3/avatar_3.jpg", AuthRepository.extractAvatarStoragePath(relative))
        assertEquals("avatars/u1/avatar_1.jpg", AuthRepository.extractOwnedAvatarStoragePath(publicUrl, "u1"))
        assertNull(AuthRepository.extractOwnedAvatarStoragePath(publicUrl, "u2"))
        assertNull(AuthRepository.extractAvatarStoragePath("avatars/u1/../secret.jpg"))
    }

    @Test
    fun c06_mediaGateAndOptionalMigrationSql_preserveBackwardCompatibilityAndEnforceShowPhoto() {
        val mediaGate = resolveWorkspaceFile("supabase/functions/media-gate/index.ts").readText()
        assertTrue(mediaGate.contains("MEDIA_GATE_PRIVATE_AVATARS"))
        assertTrue(mediaGate.contains("directory/\${target.ownerUid}"))
        assertTrue(mediaGate.contains("showPhoto"))

        val migrationSql = resolveWorkspaceFile("supabase/avatar_private_migration_optional.sql").readText()
        assertTrue(migrationSql.contains("SET public = false"))
        assertTrue(migrationSql.contains("SET public = true"))
    }

    private fun resolveWorkspaceFile(relativePath: String): File {
        val direct = File(relativePath)
        if (direct.exists()) return direct
        val parent = File("..", relativePath)
        if (parent.exists()) return parent
        error("Could not locate $relativePath from ${File(".").absolutePath}")
    }
}
