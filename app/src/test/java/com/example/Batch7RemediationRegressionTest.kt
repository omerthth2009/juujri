package com.example

import com.example.data.media.ChatMediaManager
import com.example.data.media.MediaAttachmentKind
import com.example.data.media.SupabaseAccessDeniedException
import com.example.data.media.SupabaseStorageConfig
import com.example.data.media.SupabaseStorageRepository
import com.example.data.network.WesalHttpClients
import kotlinx.coroutines.runBlocking
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.nio.file.Files
import java.util.concurrent.atomic.AtomicInteger

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class Batch7RemediationRegressionTest {

    @Test
    fun a08_urlAllowlist_acceptsConfiguredSupabaseAndTrustedHosts_andBlocksUntrustedOrCleartext() {
        val base = "https://fdljfaohfwlqdcroxpen.supabase.co"

        assertTrue(
            WesalHttpClients.isAllowedSupabaseMediaUrl(
                rawUrl = "https://fdljfaohfwlqdcroxpen.supabase.co/storage/v1/object/sign/wesal-voice/chat/m1.m4a?token=abc",
                configuredBaseUrl = base,
            )
        )
        // Cross-tenant or evil domain must be rejected
        assertFalse(
            WesalHttpClients.isAllowedSupabaseMediaUrl(
                rawUrl = "https://evil-tenant.supabase.co/storage/v1/object/sign/wesal-voice/chat/m1.m4a",
                configuredBaseUrl = base,
            )
        )
        assertFalse(
            WesalHttpClients.isAllowedSupabaseMediaUrl(
                rawUrl = "https://attacker.example/malware.mp4",
                configuredBaseUrl = base,
            )
        )
        // Cleartext HTTP & embedded credentials must be rejected
        assertFalse(
            WesalHttpClients.isAllowedSupabaseMediaUrl(
                rawUrl = "http://fdljfaohfwlqdcroxpen.supabase.co/storage/v1/object/sign/x",
                configuredBaseUrl = base,
            )
        )
        assertFalse(
            WesalHttpClients.isAllowedSupabaseMediaUrl(
                rawUrl = "https://user:pass@fdljfaohfwlqdcroxpen.supabase.co/storage/v1/object/sign/x",
                configuredBaseUrl = base,
            )
        )

        // Trusted remote images
        assertTrue(WesalHttpClients.isAllowedTrustedRemoteImageUrl("https://lh3.googleusercontent.com/a/photo", base))
        assertTrue(WesalHttpClients.isAllowedTrustedRemoteImageUrl("https://tile.openstreetmap.org/15/100/200.png", base))
        assertTrue(WesalHttpClients.isAllowedTrustedRemoteImageUrl("https://firebasestorage.googleapis.com/v0/b/app/o/x", base))
        assertFalse(WesalHttpClients.isAllowedTrustedRemoteImageUrl("https://evil.example/avatar.png", base))
        assertFalse(WesalHttpClients.isAllowedTrustedRemoteImageUrl("http://tile.openstreetmap.org/15/100/200.png", base))

        val guardClient = WesalHttpClients.imageLoaderClient(base)
        val blockedResp = guardClient.newCall(
            Request.Builder().url("https://untrusted.example/img.png").build()
        ).execute()
        assertEquals(403, blockedResp.code)
        blockedResp.close()
    }

    @Test
    fun a08_downloadToFile_skipsUntrustedDirectMediaUrlWithoutMakingExternalRequest(): Unit = runBlocking {
        val hitHosts = mutableListOf<String>()
        val client = OkHttpClient.Builder()
            .addInterceptor(Interceptor { chain ->
                val req = chain.request()
                hitHosts.add(req.url.host)
                Response.Builder()
                    .request(req)
                    .protocol(Protocol.HTTP_1_1)
                    .code(404)
                    .message("Not found")
                    .body("{}".toResponseBody("application/json".toMediaType()))
                    .build()
            })
            .build()

        val repo = SupabaseStorageRepository(
            configProvider = {
                SupabaseStorageConfig(
                    baseUrl = "https://demo-project.supabase.co",
                    anonKey = "sb_publishable_test_key",
                )
            },
            okHttpClient = client,
            firebaseTokenProvider = { "firebase-jwt-uid" },
            currentUidProvider = { "uid" },
        )

        val tempDir = Files.createTempDirectory("a08_dl_test").toFile()
        val destFile = File(tempDir, "out.bin")
        val res = repo.downloadToFile(
            storagePath = null,
            mediaUrl = "https://evil-tracker.example/payload.mp4",
            destFile = destFile,
        )
        assertTrue(res.isFailure)
        assertTrue("Untrusted external host must never be contacted: $hitHosts", hitHosts.isEmpty())
        tempDir.deleteRecursively()
        Unit
    }

    @Test
    fun a08_mediaGateReturnedUntrustedHost_failsClosedWithAccessDenied(): Unit = runBlocking {
        val callCount = AtomicInteger(0)
        val client = OkHttpClient.Builder()
            .addInterceptor(Interceptor { chain ->
                val req = chain.request()
                callCount.incrementAndGet()
                val body = """{"signedUrl":"https://evil.example/steal-token","expiresInSeconds":3600}"""
                Response.Builder()
                    .request(req)
                    .protocol(Protocol.HTTP_1_1)
                    .code(200)
                    .message("OK")
                    .body(body.toResponseBody("application/json".toMediaType()))
                    .build()
            })
            .build()

        val repo = SupabaseStorageRepository(
            configProvider = {
                SupabaseStorageConfig(
                    baseUrl = "https://demo-project.supabase.co",
                    anonKey = "sb_publishable_test_key",
                )
            },
            okHttpClient = client,
            firebaseTokenProvider = { "firebase-jwt-uid" },
            currentUidProvider = { "uid" },
        )

        val res = repo.createSignedDownloadUrl("avatars/uid/avatar.jpg")
        assertTrue(res.isFailure)
        assertTrue(res.exceptionOrNull() is SupabaseAccessDeniedException)
        assertEquals(1, callCount.get())
    }

    @Test
    fun c09_clientMediaManager_rejectsSvgMimeTypeForImageAttachments() {
        assertNull(ChatMediaManager.resolveMimeAndKind("image/svg+xml", "vector.svg", MediaAttachmentKind.IMAGE))
        assertNotNull(ChatMediaManager.resolveMimeAndKind("image/jpeg", "photo.jpg", MediaAttachmentKind.IMAGE))
    }

    @Test
    fun firestoreRules_containBatch7HardeningClauses_forC05_C12_and_C13() {
        val rulesFile = resolveWorkspaceFile("firestore.rules")
        val rules = rulesFile.readText()
        assertTrue(rules.contains("function canPostMessageToChat(chatData, msgType)"))
        assertTrue(rules.contains("function isOwnUidToggleList(newList, oldList, maxLen)"))
        assertTrue(rules.contains("canPostMessageToChat(get(/databases/$(database)/documents/chats/$(chatId)).data, incoming().type)"))
        assertTrue(rules.contains("isOwnUidMapMutation(incoming().get('rsvps', {}), existing().get('rsvps', {}))"))
        assertTrue(rules.contains("isOwnUidToggleList(incoming().get('completedBy', []), existing().get('completedBy', []), 200)"))
        assertTrue(rules.contains("incoming().lastMessageSenderId == request.auth.uid"))
    }

    private fun resolveWorkspaceFile(relativePath: String): File {
        val direct = File(relativePath)
        if (direct.exists()) return direct
        val parent = File("..", relativePath)
        if (parent.exists()) return parent
        error("Could not locate $relativePath from ${File(".").absolutePath}")
    }
}
