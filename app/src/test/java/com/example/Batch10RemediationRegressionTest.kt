package com.example

import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.dp
import com.example.data.backup.BackupPayloadCodec
import com.example.data.model.Chat
import com.example.data.model.ContactRecord
import com.example.data.model.Message
import com.example.data.model.ProfileBadgePreset
import com.example.ui.components.LiquidGlassUploadProgressBar
import com.example.ui.components.WesalBrandLogoBadge
import com.example.ui.components.WesalProfileBadgeIcon
import com.example.ui.theme.LocalWesalReducedMotion
import com.example.ui.theme.WesalTheme
import com.google.firebase.Timestamp
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.util.Date

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class Batch10RemediationRegressionTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun c16_firestoreIndexesCoverAllCompoundQueries() {
        val raw = resolveWorkspaceFile("firestore.indexes.json").readText()
        val root = JSONObject(raw)
        val indexes = root.getJSONArray("indexes")

        fun hasIndex(collection: String, vararg fields: String): Boolean {
            for (i in 0 until indexes.length()) {
                val entry = indexes.getJSONObject(i)
                if (entry.getString("collectionGroup") != collection) continue
                val fArr = entry.getJSONArray("fields")
                if (fArr.length() != fields.size) continue
                val match = (0 until fArr.length()).all { idx ->
                    fArr.getJSONObject(idx).getString("fieldPath") == fields[idx]
                }
                if (match) return true
            }
            return false
        }

        assertTrue(hasIndex("chats", "participantIds", "lastMessageAt"))
        assertTrue(hasIndex("chats", "type", "publicChannel"))
        assertTrue(hasIndex("messages", "participantIds", "createdAt"))
        assertTrue(hasIndex("statuses", "active", "expiresAt"))
        assertTrue(hasIndex("statuses", "active", "authorId"))
        assertTrue(hasIndex("statuses", "active", "audienceUids", "expiresAt"))
        assertTrue(hasIndex("contact_requests", "participantIds", "updatedAt"))
        assertTrue(hasIndex("calls", "participantIds", "createdAt"))
        assertTrue(hasIndex("directory", "discoverable", "searchUsername"))
        assertTrue(hasIndex("directory", "discoverable", "searchName"))
    }

    @Test
    fun b03_streamingBackupCodecMatchesBuildChunksAndDelegateUsesBatchedWrites() {
        val contacts = (1..3).map { i ->
            ContactRecord(uid = "peer_$i", displayName = "جهة اتصال $i", username = "user_$i", normalizedUsername = "user_$i")
        }
        val chats = listOf(
            Chat(
                id = "chat_stream_1",
                participantIds = listOf("u1", "peer_1"),
                title = "محادثة اختبار",
                lastMessageAt = Timestamp(Date(1_700_000_000_000L)),
            )
        )
        val messages = mapOf(
            "chat_stream_1" to (1..40).map { idx ->
                Message(
                    id = "m_$idx",
                    chatId = "chat_stream_1",
                    senderId = "u1",
                    senderName = "أحمد",
                    participantIds = listOf("u1", "peer_1"),
                    text = "رسالة اختبار رقم $idx ".repeat(12),
                    createdAt = Timestamp(Date(1_700_000_000_000L + idx * 1000L)),
                )
            }
        )

        val chunksFromBuild = BackupPayloadCodec.buildChunks(
            contacts = contacts,
            chats = chats,
            messagesByChat = messages,
            maxChunkChars = 3_000,
        )
        val streamed = mutableListOf<com.example.data.backup.EncodedBackupChunk>()
        val emitted = BackupPayloadCodec.forEachChunk(
            contacts = contacts,
            chats = chats,
            messagesByChat = messages,
            maxChunkChars = 3_000,
        ) { streamed.add(it) }

        assertEquals(chunksFromBuild.size, emitted)
        assertTrue(chunksFromBuild.size >= 2)
        assertEquals(chunksFromBuild, streamed)

        val decoded = BackupPayloadCodec.decodeChunks(streamed.map { it.payloadJson })
        assertEquals(3, decoded.contacts.size)
        assertEquals(1, decoded.chats.size)
        assertEquals(40, decoded.messages.size)

        val delegateSrc = resolveWorkspaceFile("app/src/main/java/com/example/data/repository/auth/AuthCloudBackupDelegate.kt").readText()
        assertTrue(delegateSrc.contains("BackupPayloadCodec.forEachChunk"))
        assertTrue(delegateSrc.contains("messagesByChat.clear()"))
        assertTrue(delegateSrc.contains("db.batch()"))
        assertTrue(delegateSrc.contains("pendingOwnMsgWrites.chunked(150)"))
        assertTrue(delegateSrc.contains("pendingArchiveWrites.chunked(150)"))
        assertTrue(delegateSrc.contains(".limit(500L)"))
    }

    @Test
    fun b04_and_b09_directoryThrottleAndBoundedRepoFlowCachesConfigured() {
        val dirSrc = resolveWorkspaceFile("app/src/main/java/com/example/data/repository/chat/ChatDirectoryDelegate.kt").readText()
        assertTrue(dirSrc.contains("usernameLookupCache"))
        assertTrue(dirSrc.contains("inFlightUsernameLookups"))
        assertTrue(dirSrc.contains("LOOKUP_CACHE_TTL_MS"))
        assertTrue(dirSrc.contains("bypassCache: Boolean = false"))

        val homeVmSrc = resolveWorkspaceFile("app/src/main/java/com/example/ui/viewmodel/HomeViewModel.kt").readText()
        assertTrue(homeVmSrc.contains("if (!forceRetry)"))
        assertTrue(homeVmSrc.contains("delay(280L)"))

        val repoPaths = listOf(
            "app/src/main/java/com/example/data/repository/ChatRepository.kt",
            "app/src/main/java/com/example/data/repository/AuthRepository.kt",
            "app/src/main/java/com/example/data/repository/CallRepository.kt",
            "app/src/main/java/com/example/data/repository/StatusRepository.kt",
            "app/src/main/java/com/example/data/repository/auth/AuthContactsDelegate.kt",
            "app/src/main/java/com/example/data/repository/chat/ChatScheduledAndActivitiesDelegate.kt",
            "app/src/main/java/com/example/data/repository/chat/ChatOutboxCoordinator.kt",
        )
        repoPaths.forEach { path ->
            val src = resolveWorkspaceFile(path).readText()
            assertTrue("$path should use BoundedLruCache for shared flows", src.contains("BoundedLruCache"))
            assertFalse(
                "$path should not retain shared*Flows ConcurrentHashMap",
                Regex("private val shared\\w+Flows = ConcurrentHashMap").containsMatchIn(src),
            )
        }
    }

    @Test
    fun b08_and_b12_composeStabilityAndCachedDrawingCompileAndRenderCleanly() {
        val stabilityConf = resolveWorkspaceFile("app/compose_stability.conf").readText()
        assertTrue(stabilityConf.contains("com.example.ui.theme.WallpaperPreset"))
        assertTrue(stabilityConf.contains("com.example.ui.components.DockTabItem"))
        assertTrue(stabilityConf.contains("com.example.data.repository.MessagePage"))

        val sceneSrc = resolveWorkspaceFile("app/src/main/java/com/example/ui/components/WesalScene3D.kt").readText()
        val onDrawSection = sceneSrc.substringAfter("onDrawBehind {")
        assertFalse("WesalScene3D onDrawBehind must not allocate Brush.radialGradient per draw", onDrawSection.contains("Brush."))

        val visualsSrc = resolveWorkspaceFile("app/src/main/java/com/example/ui/components/ProfileVisuals.kt").readText()
        assertTrue("ProfileVisuals should cache gradient Brush via drawWithCache", visualsSrc.contains("drawWithCache"))

        val locationSrc = resolveWorkspaceFile("app/src/main/java/com/example/ui/components/LocationPreviewComponents.kt").readText()
        assertTrue("LocationPreviewComponents should cache grid Brush via drawWithCache", locationSrc.contains("drawWithCache"))

        composeRule.setContent {
            WesalTheme {
                CompositionLocalProvider(LocalWesalReducedMotion provides true) {
                    WesalBrandLogoBadge(modifier = Modifier.size(64.dp))
                    WesalProfileBadgeIcon(badge = ProfileBadgePreset.VERIFIED_CHECK)
                    LiquidGlassUploadProgressBar(
                        progress = 0.5f,
                        isIndeterminate = false,
                    )
                }
            }
        }
        composeRule.waitForIdle()
    }

    private fun resolveWorkspaceFile(relativePath: String): File {
        val direct = File(relativePath)
        if (direct.exists()) return direct
        val parent = File("..", relativePath)
        if (parent.exists()) return parent
        error("Could not locate $relativePath from ${File(".").absolutePath}")
    }
}
