package com.example

import com.example.data.media.SupabaseStorageConfig
import com.example.data.model.CallRecord
import com.example.data.model.CallStatus
import com.example.data.model.CallType
import com.example.data.webrtc.AudioRoute
import com.example.data.webrtc.IceServerConfigBuilder
import com.example.data.webrtc.IceServerRepository
import com.example.data.webrtc.WebRtcConnectionState
import kotlinx.coroutines.runBlocking
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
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

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class VoiceCallingSupportTest {

    @Test
    fun `iceServerConfigBuilder defaultStunSpecs includes Metered STUN and Google STUN servers without credentials`() {
        val defaults = IceServerConfigBuilder.defaultStunSpecs()
        assertEquals(3, defaults.size)
        assertEquals(listOf("stun:stun.relay.metered.ca:80"), defaults[0].urls)
        assertEquals(listOf("stun:stun.l.google.com:19302"), defaults[1].urls)
        assertEquals(listOf("stun:stun1.l.google.com:19302"), defaults[2].urls)
        defaults.forEach { spec ->
            assertNull(spec.username)
            assertNull(spec.credential)
        }
    }

    @Test
    fun `iceServerConfigBuilder ignores empty or placeholder TURN inputs and keeps STUN defaults`() {
        val specs = IceServerConfigBuilder.parseSpecs(
            turnUrlRaw = "",
            turnUsername = "",
            turnCredential = "",
        )
        assertEquals(3, specs.size)

        val defaultPlaceholderSpecs = IceServerConfigBuilder.parseSpecs(
            turnUrlRaw = "TURN_URL_DEFAULT_VALUE",
            turnUsername = "TURN_USERNAME_DEFAULT_VALUE",
            turnCredential = "TURN_CREDENTIAL_DEFAULT_VALUE",
        )
        assertEquals(3, defaultPlaceholderSpecs.size)
    }

    @Test
    fun `iceServerConfigBuilder parses comma separated TURN and TURNS URLs with credentials`() {
        val specs = IceServerConfigBuilder.parseSpecs(
            turnUrlRaw = "turn:global.relay.metered.ca:80, turns:global.relay.metered.ca:443?transport=tcp, invalid-url",
            turnUsername = "rotated_user",
            turnCredential = "rotated_secret",
        )
        assertEquals(5, specs.size)
        assertNull(specs[0].username)
        assertNull(specs[1].username)
        assertNull(specs[2].username)
        assertEquals(listOf("turn:global.relay.metered.ca:80"), specs[3].urls)
        assertEquals("rotated_user", specs[3].username)
        assertEquals("rotated_secret", specs[3].credential)
        assertEquals(listOf("turns:global.relay.metered.ca:443?transport=tcp"), specs[4].urls)
        assertEquals("rotated_user", specs[4].username)
        assertEquals("rotated_secret", specs[4].credential)
    }

    @Test
    fun `callRecord defaults to 1-to-1 audio ringing metadata and resolves lifecycle states`() {
        val call = CallRecord(
            id = "call_1",
            callerId = "uid_a",
            callerName = "علي",
            calleeId = "uid_b",
            calleeName = "سارة",
            participantIds = listOf("uid_a", "uid_b"),
            groupCall = false,
            callType = CallType.AUDIO.name,
            status = CallStatus.RINGING.name,
        )
        assertEquals(CallType.AUDIO, call.resolvedCallType())
        assertEquals(CallStatus.RINGING, call.resolvedStatus())
        assertEquals(CallStatus.ACTIVE, call.copy(status = "ACTIVE").resolvedStatus())
        assertEquals(CallStatus.ENDED, call.copy(status = "ENDED").resolvedStatus())
        assertEquals(CallStatus.DECLINED, call.copy(status = "DECLINED").resolvedStatus())
        assertEquals(CallStatus.MISSED, call.copy(status = "MISSED").resolvedStatus())
        assertTrue(WebRtcConnectionState.CONNECTED.labelAr.isNotBlank())
        assertTrue(AudioRoute.entries.all { it.labelAr.isNotBlank() })
    }

    @Test
    fun `iceServerRepository falls back to STUN-only when callId is blank, config missing, or auth token blank`() = runBlocking {
        val blankCallRepo = IceServerRepository(
            configProvider = {
                SupabaseStorageConfig(
                    baseUrl = "https://fdljfaohfwlqdcroxpen.supabase.co",
                    anonKey = "sb_publishable_test_key",
                )
            },
            firebaseTokenProvider = { "valid-token" },
        )
        val blankCallResult = blankCallRepo.fetchIceServersForCall("   ")
        assertFalse(blankCallResult.fromServer)
        assertFalse(blankCallResult.hasTurnRelay)
        assertEquals(3, blankCallResult.specs.size)

        val unconfiguredRepo = IceServerRepository(
            configProvider = { SupabaseStorageConfig(baseUrl = "", anonKey = "") },
            firebaseTokenProvider = { "valid-token" },
        )
        val unconfiguredResult = unconfiguredRepo.fetchIceServersForCall("call_1")
        assertFalse(unconfiguredResult.fromServer)
        assertFalse(unconfiguredResult.hasTurnRelay)
        assertEquals(3, unconfiguredResult.specs.size)

        val noTokenRepo = IceServerRepository(
            configProvider = {
                SupabaseStorageConfig(
                    baseUrl = "https://fdljfaohfwlqdcroxpen.supabase.co",
                    anonKey = "sb_publishable_test_key",
                )
            },
            firebaseTokenProvider = { "" },
        )
        val noTokenResult = noTokenRepo.fetchIceServersForCall("call_2")
        assertFalse(noTokenResult.fromServer)
        assertFalse(noTokenResult.hasTurnRelay)
        assertEquals(3, noTokenResult.specs.size)
        assertNotNull(noTokenResult.failureReason)
    }

    @Test
    fun `iceServerRepository surfaces failureReason on HTTP 503 and reports TTL on valid TURN response`() = runBlocking {
        var responseCode = 503
        var responseJson = """{"error":"TURN relay secrets are not configured","configured":false,"ttlSeconds":0,"iceServers":[{"urls":["stun:stun.relay.metered.ca:80"]}]}"""
        val client = OkHttpClient.Builder()
            .addInterceptor(Interceptor { chain ->
                Response.Builder()
                    .request(chain.request())
                    .protocol(Protocol.HTTP_1_1)
                    .code(responseCode)
                    .message("Response")
                    .body(responseJson.toResponseBody("application/json; charset=utf-8".toMediaType()))
                    .build()
            })
            .build()

        val repo = IceServerRepository(
            configProvider = {
                SupabaseStorageConfig(
                    baseUrl = "https://fdljfaohfwlqdcroxpen.supabase.co",
                    anonKey = "sb_publishable_test_key",
                )
            },
            okHttpClient = client,
            firebaseTokenProvider = { "valid-token" },
        )

        val res503 = repo.fetchIceServersForCall("call_503")
        assertFalse(res503.fromServer)
        assertFalse(res503.hasTurnRelay)
        assertEquals(0L, res503.ttlSeconds)
        assertEquals(503, res503.httpStatusCode)
        assertEquals("TURN relay secrets are not configured", res503.failureReason)

        responseCode = 200
        responseJson = """{"configured":true,"ttlSeconds":3600,"iceServers":[{"urls":["stun:stun.relay.metered.ca:80"]},{"urls":["turn:global.relay.metered.ca:80","turns:global.relay.metered.ca:443?transport=tcp"],"username":"u1","credential":"c1"}]}"""
        val res200 = repo.fetchIceServersForCall("call_200")
        assertTrue(res200.fromServer)
        assertTrue(res200.hasTurnRelay)
        assertEquals(3600L, res200.ttlSeconds)
        assertEquals(200, res200.httpStatusCode)
        assertNull(res200.failureReason)

        val expired = IceServerRepository.parseEdgeIceServersJson(
            rawJson = """{"configured":true,"ttlSeconds":0,"iceServers":[{"urls":["turn:global.relay.metered.ca:80"],"username":"u1","credential":"c1"}]}""",
            fromServer = true,
            httpStatusCode = 200,
        )
        assertFalse(expired.hasTurnRelay)
        assertFalse(expired.fromServer)
        assertEquals(0L, expired.ttlSeconds)
        assertNotNull(expired.failureReason)
    }
}
