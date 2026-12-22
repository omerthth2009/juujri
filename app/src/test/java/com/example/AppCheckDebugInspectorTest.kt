package com.example

import android.content.Context
import android.content.Intent
import androidx.test.core.app.ApplicationProvider
import com.example.data.ai.AppCheckDebugInspector
import com.example.data.ai.AppCheckDebugSnapshot
import com.example.data.ai.configureAppCheck
import com.example.data.ai.resetAppCheckForTest
import com.google.android.gms.tasks.Tasks
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseOptions
import com.google.firebase.appcheck.AppCheckProvider
import com.google.firebase.appcheck.AppCheckProviderFactory
import com.google.firebase.appcheck.AppCheckToken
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
    fun `t1 verify DebugAppCheckProviderFactory, intent debug secret storage, and offline getToken(false)`() {
        val firebaseApp = FirebaseApp.getInstance()
        val persistenceKey = firebaseApp.persistenceKey
        val testDebugToken = "test-debug-token-offline-0001"
        val intent = Intent().apply {
            putExtra("FIREBASE_APPCHECK_DEBUG_TOKEN", testDebugToken)
        }

        configureAppCheck(appContext, intent)

        val storedSecret = AppCheckDebugInspector.readSdkStoredDebugSecret(appContext)
        val sdkStorageSecret = StorageHelper(appContext, persistenceKey).retrieveDebugSecret()
        assertEquals(testDebugToken, storedSecret)
        assertEquals(testDebugToken, sdkStorageSecret)

        val debugProvider = DebugAppCheckProviderFactory.getInstance().create(firebaseApp)
        assertTrue(debugProvider is DebugAppCheckProvider)

        // Install an offline mock AppCheckProvider so getToken(false) verifies cleanly without network I/O.
        val fakeToken = object : AppCheckToken() {
            override fun getToken(): String = "mock-offline-appcheck-token"
            override fun getExpireTimeMillis(): Long = System.currentTimeMillis() + 3_600_000L
        }
        FirebaseAppCheck.getInstance().installAppCheckProviderFactory(
            AppCheckProviderFactory {
                AppCheckProvider { Tasks.forResult(fakeToken) }
            }
        )

        val latch = CountDownLatch(1)
        var tokenValue: String? = null
        var tokenErrorMessage: String? = null
        var taskErrorMessage: String? = null

        val directExecutor = Executor { runnable -> runnable.run() }
        FirebaseAppCheck.getInstance()
            .getToken(false)
            .addOnCompleteListener(directExecutor) { task ->
                if (task.isSuccessful) {
                    tokenValue = task.result?.token
                    tokenErrorMessage = task.result?.error?.message
                } else {
                    taskErrorMessage = task.exception?.message
                }
                latch.countDown()
            }

        val deadlineNanos = System.nanoTime() + TimeUnit.SECONDS.toNanos(10)
        while (latch.count > 0 && System.nanoTime() < deadlineNanos) {
            Shadows.shadowOf(appContext.mainLooper).idle()
            Thread.sleep(20)
        }

        assertTrue("getToken(false) timed out", latch.count == 0L)
        assertNull("Unexpected AppCheckTokenResult error: $tokenErrorMessage", tokenErrorMessage)
        assertNull("Unexpected task error: $taskErrorMessage", taskErrorMessage)
        assertEquals("mock-offline-appcheck-token", tokenValue)
    }

    @Test
    fun `t2 fetchTokenAsync executes FirebaseAppCheck getToken(false) and handles async completion`() {
        val testDebugToken = "test-debug-token-offline-0002"
        val intent = Intent().apply {
            putExtra("FIREBASE_APPCHECK_DEBUG_TOKEN", testDebugToken)
        }
        configureAppCheck(appContext, intent)
        val fakeToken = object : AppCheckToken() {
            override fun getToken(): String = "mock-offline-appcheck-token-2"
            override fun getExpireTimeMillis(): Long = System.currentTimeMillis() + 3_600_000L
        }
        FirebaseAppCheck.getInstance().installAppCheckProviderFactory(
            AppCheckProviderFactory {
                AppCheckProvider { Tasks.forResult(fakeToken) }
            }
        )

        val latch = CountDownLatch(1)
        var captured: AppCheckDebugSnapshot? = null

        AppCheckDebugInspector.fetchTokenAsync(appContext, forceRefresh = false) { snapshot ->
            captured = snapshot
            latch.countDown()
        }

        val deadlineNanos = System.nanoTime() + TimeUnit.SECONDS.toNanos(10)
        while (latch.count > 0 && System.nanoTime() < deadlineNanos) {
            Shadows.shadowOf(appContext.mainLooper).idle()
            Thread.sleep(20)
        }

        val result = captured
        assertNotNull("Expected fetchTokenAsync callback to complete", result)
        assertFalse(result!!.isLoading)
        assertTrue(result.firebaseInitialized)
        assertEquals(testDebugToken, result.sdkStoredDebugSecret)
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
