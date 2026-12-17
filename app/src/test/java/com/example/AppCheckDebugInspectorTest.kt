package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.data.ai.AppCheckDebugInspector
import com.example.data.ai.AppCheckDebugSnapshot
import com.example.data.ai.configureAppCheck
import com.example.data.ai.resetAppCheckForTest
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseOptions
import com.google.firebase.appcheck.FirebaseAppCheck
import com.google.firebase.appcheck.debug.DebugAppCheckProviderFactory
import com.google.firebase.appcheck.debug.internal.DebugAppCheckProvider
import com.google.firebase.appcheck.debug.internal.StorageHelper
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.FixMethodOrder
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.MethodSorters
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLog
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executor
import java.util.concurrent.TimeUnit

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
class AppCheckDebugInspectorTest {

    private lateinit var appContext: Context

    @Before
    fun setUp() {
        appContext = ApplicationProvider.getApplicationContext()
        ShadowLog.clear()
        resetAppCheckForTest()
        if (FirebaseApp.getApps(appContext).isEmpty()) {
            val resourceOptions = FirebaseOptions.fromResource(appContext)
                ?: FirebaseOptions.Builder()
                    .setApplicationId("1:88281940418:android:09cc7d6eff5f30b85f965b")
                    .setApiKey("AIzaSyTestKeyForRobolectricUnitTests0000")
                    .setProjectId("wesal-ff549")
                    .build()
            FirebaseApp.initializeApp(appContext, resourceOptions)
        }
    }

    @Test
    fun `t1 verify DebugAppCheckProviderFactory, registered debug secret, and live getToken(false)`() {
        val firebaseApp = FirebaseApp.getInstance()
        val persistenceKey = firebaseApp.persistenceKey

        // 1 & 2. Ensure App Check is configured (WesalApplication.onCreate also calls this with null Intent).
        configureAppCheck(appContext, null)

        val storedSecret = AppCheckDebugInspector.readSdkStoredDebugSecret(appContext)
        val sdkStorageSecret = StorageHelper(appContext, persistenceKey).retrieveDebugSecret()
        assertEquals("172254ff-b851-49ae-a0bc-0b48680d696f", storedSecret)
        assertEquals("172254ff-b851-49ae-a0bc-0b48680d696f", sdkStorageSecret)

        val provider = DebugAppCheckProviderFactory.getInstance().create(firebaseApp)
        assertTrue(provider is DebugAppCheckProvider)

        println("APPCHECK_VERIFY_PROJECT_ID=${firebaseApp.options.projectId}")
        println("APPCHECK_VERIFY_APP_ID=${firebaseApp.options.applicationId}")
        println("APPCHECK_VERIFY_API_KEY_PREFIX=${firebaseApp.options.apiKey.take(12)}")
        println("APPCHECK_VERIFY_PERSISTENCE_KEY=$persistenceKey")
        println("APPCHECK_VERIFY_STORED_SECRET=$sdkStorageSecret")
        println("APPCHECK_VERIFY_PROVIDER_CLASS=${provider::class.java.name}")

        // 3. Call FirebaseAppCheck.getInstance().getToken(false) and pump main looper while awaiting completion.
        val latch = CountDownLatch(1)
        var tokenValue: String? = null
        var tokenErrorClass: String? = null
        var tokenErrorMessage: String? = null
        var taskErrorClass: String? = null
        var taskErrorMessage: String? = null

        val directExecutor = Executor { runnable -> runnable.run() }
        FirebaseAppCheck.getInstance()
            .getToken(false)
            .addOnCompleteListener(directExecutor) { task ->
                if (task.isSuccessful) {
                    val res = task.result
                    tokenValue = res?.token
                    val tokenErr = res?.error
                    tokenErrorClass = tokenErr?.javaClass?.name
                    tokenErrorMessage = tokenErr?.message
                } else {
                    val ex = task.exception
                    taskErrorClass = ex?.javaClass?.name
                    taskErrorMessage = ex?.message
                }
                latch.countDown()
            }

        val deadlineNanos = System.nanoTime() + TimeUnit.SECONDS.toNanos(15)
        while (latch.count > 0 && System.nanoTime() < deadlineNanos) {
            Shadows.shadowOf(appContext.mainLooper).idle()
            Thread.sleep(25)
        }
        val completed = latch.count == 0L

        val appCheckLogs = ShadowLog.getLogs().filter {
            it.tag.contains("AppCheck", ignoreCase = true) ||
                it.msg.contains("AppCheck", ignoreCase = true) ||
                it.msg.contains("debug", ignoreCase = true) ||
                it.tag.contains("NetworkClient", ignoreCase = true)
        }
        println("APPCHECK_VERIFY_LOGS_COUNT=${appCheckLogs.size}")
        appCheckLogs.forEach { log ->
            println("LOG [${log.tag}] ${log.msg}")
        }
        println("APPCHECK_VERIFY_COMPLETED=$completed")
        println("APPCHECK_VERIFY_TOKEN=$tokenValue")
        println("APPCHECK_VERIFY_TOKEN_ERROR_CLASS=$tokenErrorClass")
        println("APPCHECK_VERIFY_TOKEN_ERROR_MESSAGE=$tokenErrorMessage")
        println("APPCHECK_VERIFY_TASK_ERROR_CLASS=$taskErrorClass")
        println("APPCHECK_VERIFY_TASK_ERROR_MESSAGE=$taskErrorMessage")

        assertTrue("getToken(false) timed out after 15s", completed)
        assertNull(
            "getToken(false) returned AppCheckTokenResult.error: $tokenErrorClass: $tokenErrorMessage",
            tokenErrorMessage,
        )
        assertNotNull(
            "FirebaseAppCheck.getInstance().getToken(false) failed: $taskErrorClass: $taskErrorMessage",
            tokenValue,
        )
    }

    @Test
    fun `t2 fetchTokenAsync executes FirebaseAppCheck getToken(false) and handles async completion`() {
        val latch = CountDownLatch(1)
        var captured: AppCheckDebugSnapshot? = null

        AppCheckDebugInspector.fetchTokenAsync(appContext, forceRefresh = false) { snapshot ->
            captured = snapshot
            latch.countDown()
        }

        val deadlineNanos = System.nanoTime() + TimeUnit.SECONDS.toNanos(15)
        while (latch.count > 0 && System.nanoTime() < deadlineNanos) {
            Shadows.shadowOf(appContext.mainLooper).idle()
            Thread.sleep(25)
        }

        val result = captured
        assertNotNull("Expected fetchTokenAsync callback to complete", result)
        assertFalse(result!!.isLoading)
        assertTrue(result.firebaseInitialized)
        assertEquals("172254ff-b851-49ae-a0bc-0b48680d696f", result.sdkStoredDebugSecret)
    }

    @Test
    fun `t3 readSdkStoredDebugSecret returns null when store is empty without fabricating a UUID`() {
        val persistenceKey = FirebaseApp.getInstance().persistenceKey
        appContext.getSharedPreferences(
            "com.google.firebase.appcheck.debug.store.$persistenceKey",
            Context.MODE_PRIVATE,
        ).edit().clear().commit()

        assertNull(AppCheckDebugInspector.readSdkStoredDebugSecret(appContext))
    }
}
