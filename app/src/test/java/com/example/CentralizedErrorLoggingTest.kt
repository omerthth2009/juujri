package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.lifecycle.CrashlyticsBackend
import com.example.lifecycle.ErrorDomain
import com.example.lifecycle.ErrorSeverity
import com.example.lifecycle.WesalCrashlytics
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class CentralizedErrorLoggingTest {

    private class RecordingCrashlyticsBackend(
        var configureResult: Boolean = true,
    ) : CrashlyticsBackend {
        var configuredCount = 0
        var userIds = mutableListOf<String>()
        val stringKeys = mutableMapOf<String, String>()
        val boolKeys = mutableMapOf<String, Boolean>()
        val intKeys = mutableMapOf<String, Int>()
        val longKeys = mutableMapOf<String, Long>()
        val logs = mutableListOf<String>()
        val recordedExceptions = mutableListOf<Throwable>()
        var sentUnsentReportsCount = 0

        override fun configure(
            appVersionName: String,
            appVersionCode: Int,
            buildType: String,
            sdkInt: Int,
        ): Boolean {
            if (!configureResult) return false
            configuredCount++
            stringKeys["app_version_name"] = appVersionName
            intKeys["app_version_code"] = appVersionCode
            stringKeys["build_type"] = buildType
            intKeys["device_sdk_int"] = sdkInt
            return true
        }

        override fun setUserId(userId: String) {
            userIds += userId
        }

        override fun setCustomKey(key: String, value: String) {
            stringKeys[key] = value
        }

        override fun setCustomKey(key: String, value: Boolean) {
            boolKeys[key] = value
        }

        override fun setCustomKey(key: String, value: Int) {
            intKeys[key] = value
        }

        override fun setCustomKey(key: String, value: Long) {
            longKeys[key] = value
        }

        override fun log(message: String) {
            logs += message
        }

        override fun recordException(throwable: Throwable) {
            recordedExceptions += throwable
        }

        override fun sendUnsentReports() {
            sentUnsentReportsCount++
        }
    }

    private lateinit var backend: RecordingCrashlyticsBackend
    private var nowMs: Long = 1_000_000L

    @Before
    fun setUp() {
        backend = RecordingCrashlyticsBackend()
        nowMs = 1_000_000L
        WesalCrashlytics.installTestHooks(
            testBackend = backend,
            testClock = { nowMs },
        )
    }

    @After
    fun tearDown() {
        WesalCrashlytics.resetDefaultHooksForTest()
    }

    @Test
    fun `initialize configures backend and flushes pre-init userId and custom keys`() {
        backend.configureResult = false
        val context = ApplicationProvider.getApplicationContext<Context>()

        WesalCrashlytics.setUserId("uid_123", authStateLabel = "authenticated")
        WesalCrashlytics.setCustomKey("current_route", "chats")
        WesalCrashlytics.initialize(context)
        assertEquals(0, backend.configuredCount)

        backend.configureResult = true
        backend.userIds.clear()
        backend.stringKeys.clear()

        WesalCrashlytics.initialize(context)
        assertEquals(1, backend.configuredCount)
        assertTrue("Expected uid_123 flushed on init", "uid_123" in backend.userIds)
        assertEquals("chats", backend.stringKeys["current_route"])
        assertEquals("authenticated", backend.stringKeys["auth_state"])
    }

    @Test
    fun `reportError sanitizes tokens bearer secrets and emails before forwarding`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        WesalCrashlytics.initialize(context)

        val sensitiveError = IllegalStateException(
            "Failed for alice.smith@example.com at https://storage.example/file.jpg?token=SECRET123 with Bearer eyJhbGciOiJIUzI1NiJ9"
        )
        WesalCrashlytics.reportError(
            domain = ErrorDomain.STORAGE,
            stage = "storage_download",
            throwable = sensitiveError,
            extras = mapOf(
                "storage_path" to "chats/c1/img.jpg?token=SECRET123",
                "user_hint" to "bob@example.org",
            ),
        )

        assertEquals(1, backend.recordedExceptions.size)
        assertEquals("storage", backend.stringKeys["error_domain"])
        assertEquals("error", backend.stringKeys["error_severity"])
        assertEquals("storage_download", backend.stringKeys["error_stage"])
        assertEquals("chats/c1/img.jpg?<redacted>", backend.stringKeys["storage_path"])
        assertEquals("<redacted_email>", backend.stringKeys["user_hint"])

        val logLine = backend.logs.last()
        assertFalse("Signed query token leaked: $logLine", logLine.contains("SECRET123"))
        assertFalse("Bearer token leaked: $logLine", logLine.contains("eyJhbGciOiJIUzI1NiJ9"))
        assertFalse("Email leaked: $logLine", logLine.contains("alice.smith@example.com"))
    }

    @Test
    fun `reportError ignores CancellationException and deduplicates bursty identical errors`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        WesalCrashlytics.initialize(context)

        WesalCrashlytics.reportError(
            domain = ErrorDomain.AI,
            stage = "ai_translate",
            throwable = CancellationException("Job cancelled"),
        )
        assertTrue("CancellationException must not be recorded", backend.recordedExceptions.isEmpty())

        val err = IllegalStateException("Transient upstream timeout")
        WesalCrashlytics.reportError(ErrorDomain.AI, "ai_translate", err)
        nowMs += 2_000L
        WesalCrashlytics.reportError(ErrorDomain.AI, "ai_translate", err)

        assertEquals("Duplicate error within window should be suppressed", 1, backend.recordedExceptions.size)
        val events = WesalCrashlytics.recentEvents().filter { it.stage == "ai_translate" }
        assertEquals(2, events.size)
        assertFalse(events[0].suppressedAsDuplicate)
        assertTrue(events[1].suppressedAsDuplicate)

        nowMs += WesalCrashlytics.DEFAULT_DEDUP_WINDOW_MS + 1L
        WesalCrashlytics.reportError(ErrorDomain.AI, "ai_translate", err)
        assertEquals("Error after dedup window should be forwarded again", 2, backend.recordedExceptions.size)
    }

    @Test
    fun `recordFatalContext marks fatal keys and triggers sendUnsentReports`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        WesalCrashlytics.initialize(context)

        WesalCrashlytics.recordFatalContext("main", RuntimeException("Fatal render failure"))

        assertEquals("fatal", backend.stringKeys["error_severity"])
        assertEquals("main", backend.stringKeys["fatal_thread"])
        assertEquals(1, backend.sentUnsentReportsCount)

        val fatalEvent = WesalCrashlytics.recentEvents().last { it.type == "FATAL_CONTEXT" }
        assertEquals(ErrorSeverity.FATAL, fatalEvent.severity)
        assertEquals(ErrorDomain.LIFECYCLE, fatalEvent.domain)
    }

    @Test
    fun `coroutineExceptionHandler reports unhandled async failures centrally`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        WesalCrashlytics.initialize(context)

        val handler = WesalCrashlytics.coroutineExceptionHandler(
            domain = ErrorDomain.NOTIFICATION,
            stage = "fcm_service_scope",
        )
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined + handler)
        val job = scope.launch {
            throw IllegalStateException("Unhandled notification failure")
        }
        job.join()

        assertEquals(1, backend.recordedExceptions.size)
        assertEquals("notification", backend.stringKeys["error_domain"])
        assertEquals("fcm_service_scope", backend.stringKeys["error_stage"])
    }
}
