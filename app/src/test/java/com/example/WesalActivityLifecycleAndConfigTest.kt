package com.example

import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.net.Uri
import android.os.Bundle
import android.view.ViewGroup
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onRoot
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import com.example.data.firestore.OperationType
import com.example.data.firestore.handleFirestoreError
import com.example.lifecycle.WesalActivityLifecycleLogger
import com.example.lifecycle.WesalCrashlytics
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseOptions
import com.google.firebase.firestore.FirebaseFirestoreException
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLog

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class WesalActivityLifecycleAndConfigTest {

    @get:Rule
    val composeRule = createEmptyComposeRule()

    private lateinit var appContext: Context

    @Before
    fun setUp() {
        ShadowLog.clear()
        WesalActivityLifecycleLogger.clearHistoryForTest()
        appContext = ApplicationProvider.getApplicationContext()
        if (FirebaseApp.getApps(appContext).isEmpty()) {
            FirebaseApp.initializeApp(
                appContext,
                FirebaseOptions.Builder()
                    .setApplicationId("1:88281940418:android:09cc7d6eff5f30b85f965b")
                    .setApiKey("AIzaSyTestKeyForRobolectricUnitTests0000")
                    .setProjectId("wesal-ff549")
                    .build(),
            )
        }
    }

    @Test
    fun `WesalApplication logs full MainActivity lifecycle transitions to Logcat`() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            composeRule.waitForIdle()
            scenario.moveToState(Lifecycle.State.STARTED)
            composeRule.waitForIdle()
            scenario.moveToState(Lifecycle.State.CREATED)
            composeRule.waitForIdle()
            scenario.moveToState(Lifecycle.State.RESUMED)
            composeRule.waitForIdle()
        }

        val recordedStates = WesalActivityLifecycleLogger.recentTransitions()
            .filter { it.activityName.startsWith("MainActivity@") }
            .map { it.state }
        assertTrue("Expected CREATED in $recordedStates", "CREATED" in recordedStates)
        assertTrue("Expected STARTED in $recordedStates", "STARTED" in recordedStates)
        assertTrue("Expected RESUMED in $recordedStates", "RESUMED" in recordedStates)
        assertTrue("Expected PAUSED in $recordedStates", "PAUSED" in recordedStates)
        assertTrue("Expected STOPPED in $recordedStates", "STOPPED" in recordedStates)
        assertTrue("Expected DESTROYED in $recordedStates", "DESTROYED" in recordedStates)

        val logcatLines = ShadowLog.getLogsForTag(WesalActivityLifecycleLogger.TAG).map { it.msg }
        assertTrue(
            "Expected Logcat entries under ${WesalActivityLifecycleLogger.TAG}, got $logcatLines",
            logcatLines.any { it.contains("MainActivity@") && it.contains("-> CREATED") } &&
                logcatLines.any { it.contains("MainActivity@") && it.contains("-> RESUMED") } &&
                logcatLines.any { it.contains("MainActivity@") && it.contains("-> DESTROYED") },
        )
    }

    @Test
    fun `MainActivity handles configuration changes in place without blanking Compose UI`() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            composeRule.waitForIdle()
            var beforeActivity: MainActivity? = null
            scenario.onActivity { activity ->
                beforeActivity = activity
                val updatedConfig = Configuration(activity.resources.configuration).apply {
                    orientation = Configuration.ORIENTATION_LANDSCAPE
                    screenWidthDp = 720
                    screenHeightDp = 412
                    fontScale = 1.3f
                    uiMode = (uiMode and Configuration.UI_MODE_NIGHT_MASK.inv()) or Configuration.UI_MODE_NIGHT_YES
                }
                activity.onConfigurationChanged(updatedConfig)
            }
            composeRule.waitForIdle()

            scenario.onActivity { afterActivity ->
                assertSame("MainActivity must update in-place without recreation", beforeActivity, afterActivity)
                val childCount = (afterActivity.window.decorView as? ViewGroup)?.childCount ?: 0
                assertTrue("MainActivity decorView should remain attached", childCount > 0)
            }
            composeRule.onRoot().assertExists()

            val configLogs = ShadowLog.getLogsForTag(WesalActivityLifecycleLogger.TAG)
                .map { it.msg }
                .filter { it.contains("CONFIG_CHANGED") }
            assertTrue(
                "Expected CONFIG_CHANGED log with updated config dimensions, got $configLogs",
                configLogs.any { it.contains("720x412dp") && it.contains("fontScale=1.3") },
            )
        }
    }

    @Test
    fun `MainActivity survives malformed deep-link intent without crashing composition`() {
        val trickyIntent = Intent(appContext, MainActivity::class.java).apply {
            data = Uri.parse("wesal://u/%ZZ%%%invalid?bad=1")
            putExtras(Bundle().apply { putString("unexpected_key", "value") })
        }
        ActivityScenario.launch<MainActivity>(trickyIntent).use { scenario ->
            composeRule.waitForIdle()
            scenario.onActivity { activity ->
                assertTrue("Activity should remain non-finishing", !activity.isFinishing)
            }
            composeRule.onRoot().assertExists()
        }
    }

    @Test
    fun `WesalCrashlytics records lifecycle breadcrumbs and non-fatal exceptions with stack traces`() {
        WesalCrashlytics.clearEventsForTest()
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            composeRule.waitForIdle()
            scenario.moveToState(Lifecycle.State.RESUMED)
            composeRule.waitForIdle()
        }

        val testError = IllegalStateException("UI blank simulation for Crashlytics")
        WesalActivityLifecycleLogger.logCompositionError("test_ui_stage", testError)

        val events = WesalCrashlytics.recentEvents()
        assertTrue(
            "Expected lifecycle breadcrumbs in Crashlytics events, got $events",
            events.any { it.type == "BREADCRUMB" && it.message.contains("MainActivity@") },
        )
        val nonFatal = events.lastOrNull { it.type == "NON_FATAL" && it.stage == "test_ui_stage" }
        assertTrue("Expected NON_FATAL event for test_ui_stage, got $events", nonFatal != null)
        assertTrue(
            "Expected exception class and message, got ${nonFatal?.message}",
            nonFatal!!.message.contains("IllegalStateException") &&
                nonFatal.message.contains("UI blank simulation for Crashlytics"),
        )
        assertTrue(
            "Expected full stack trace frame in Crashlytics preview, got ${nonFatal.stackTracePreview}",
            nonFatal.stackTracePreview.contains("WesalActivityLifecycleAndConfigTest"),
        )
    }

    @Test
    fun `FirestoreErrorHandler forwards non-fatal exceptions to Crashlytics without PII`() {
        WesalCrashlytics.clearEventsForTest()
        val firestoreException = FirebaseFirestoreException(
            "Simulated Firestore error",
            FirebaseFirestoreException.Code.PERMISSION_DENIED,
        )
        handleFirestoreError(
            exception = firestoreException,
            operationType = OperationType.GET,
            path = "chats/room_1?token=sensitive_query",
        )

        val nonFatal = WesalCrashlytics.recentEvents()
            .lastOrNull { it.type == "NON_FATAL" && it.stage == "firestore_get" }
        assertTrue("Expected firestore_get NON_FATAL Crashlytics event", nonFatal != null)
        assertTrue(
            "Expected FirebaseFirestoreException details in message, got ${nonFatal?.message}",
            nonFatal!!.message.contains("FirebaseFirestoreException"),
        )
        assertTrue(
            "Expected stack trace in preview, got ${nonFatal.stackTracePreview}",
            nonFatal.stackTracePreview.contains("WesalActivityLifecycleAndConfigTest"),
        )
        assertFalse(
            "Crashlytics event must not contain query tokens",
            nonFatal.message.contains("sensitive_query"),
        )
    }
}
