package com.example

import android.app.Application
import android.content.Context
import android.content.pm.ProviderInfo
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.lifecycle.Lifecycle
import androidx.startup.InitializationProvider
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.work.WorkManager
import com.example.data.ai.configureAppCheck
import com.example.data.auth.AuthSessionState
import com.example.data.auth.AuthenticationManager
import com.example.data.config.BackendConfigValidator
import com.example.data.firestore.FirestoreProvider
import com.example.data.preferences.ThemePreferencesRepository
import com.example.lifecycle.WesalActivityLifecycleLogger
import com.example.lifecycle.WesalCrashlytics
import com.example.ui.navigation.MainAppNavHost
import com.example.ui.theme.WesalTheme
import com.google.firebase.Firebase
import com.google.firebase.FirebaseApp
import com.google.firebase.appcheck.FirebaseAppCheck
import com.google.firebase.appcheck.debug.DebugAppCheckProviderFactory
import com.google.firebase.auth.auth
import com.google.firebase.crashlytics.FirebaseCrashlytics
import com.google.firebase.provider.FirebaseInitProvider
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLog

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class StartupDiagnosticsTest {

    class RawBootApplication : Application()

    @get:Rule
    val composeRule = createEmptyComposeRule()

    private fun unexpectedAppErrorLogs(): List<ShadowLog.LogItem> =
        ShadowLog.getLogs().filter { item ->
            item.type >= Log.ERROR &&
                item.tag != "GooglePlayServicesUtil" &&
                !(item.tag == "com.google.firebase.appcheck.internal.NetworkClient" &&
                    item.msg.contains("Could not get fingerprint hash for package"))
        }

    @Test
    fun `real google-services startup initializes FirebaseInitProvider, InitializationProvider, WesalApplication, and MainActivity cleanly`() {
        ShadowLog.clear()
        WesalActivityLifecycleLogger.clearHistoryForTest()
        WesalCrashlytics.clearEventsForTest()
        val appContext = ApplicationProvider.getApplicationContext<Context>()

        // 1. Verify generated google-services string resources exist in APK
        val googleAppIdRes = appContext.resources.getIdentifier("google_app_id", "string", appContext.packageName)
        val projectIdRes = appContext.resources.getIdentifier("project_id", "string", appContext.packageName)
        val webClientRes = appContext.resources.getIdentifier("default_web_client_id", "string", appContext.packageName)
        assertTrue("google_app_id missing", googleAppIdRes != 0)
        assertTrue("project_id missing", projectIdRes != 0)
        assertTrue("default_web_client_id missing", webClientRes != 0)
        assertEquals("wesal-ff549", appContext.getString(projectIdRes))

        // 2. Run FirebaseInitProvider using real resources (if not already initialized)
        if (FirebaseApp.getApps(appContext).isEmpty()) {
            val info = ProviderInfo().apply {
                authority = "${appContext.packageName}.firebaseinitprovider"
            }
            Robolectric.buildContentProvider(FirebaseInitProvider::class.java)
                .create(info)
        }
        assertTrue("FirebaseApp should initialize from real google-services resources", FirebaseApp.getApps(appContext).isNotEmpty())

        // 3. Ensure AndroidX Startup InitializationProvider / WorkManager initializes cleanly once per process
        if (runCatching { WorkManager.getInstance(appContext) }.isFailure) {
            val initInfo = ProviderInfo().apply {
                authority = "${appContext.packageName}.androidx-startup"
            }
            Robolectric.buildContentProvider(InitializationProvider::class.java)
                .create(initInfo)
        }
        assertNotNull(WorkManager.getInstance(appContext))

        // 4. Validate backend config against real initialized FirebaseApp
        val validation = BackendConfigValidator.validate(
            context = appContext,
            requireFirebaseInitialized = true,
            requireWebOAuthClientId = true,
        )
        assertTrue("BackendConfigValidator errors: ${validation.errors}", validation.isValid)

        // 5. Exercise AppCheck, Crashlytics, Auth, Firestore("(default)")
        configureAppCheck(appContext, null)
        assertNotNull(FirebaseAppCheck.getInstance())
        assertNotNull(DebugAppCheckProviderFactory.getInstance())
        assertNotNull(FirebaseCrashlytics.getInstance())
        assertNotNull(Firebase.auth)
        val firestore = runBlocking { FirestoreProvider.getReadyInstance(appContext) }
        assertNotNull(firestore)

        // 6. Launch MainActivity to RESUMED and verify AuthScreen renders cleanly
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.moveToState(Lifecycle.State.RESUMED)
            composeRule.waitForIdle()
            composeRule.onRoot().assertExists()
        }

        // 7. Verify AuthenticationManager reaches SignedOut cleanly without errors
        val authMgr = AuthenticationManager.getInstance(appContext)
        val state = runBlocking {
            withTimeout(5_000L) {
                authMgr.authState.first { it !is AuthSessionState.Initializing }
            }
        }
        assertTrue("Expected SignedOut or Authenticated, got $state", state is AuthSessionState.SignedOut || state is AuthSessionState.Authenticated)

        // 8. Check for any recorded Crashlytics non-fatal/fatal errors or lifecycle ERROR_ states
        val errorTransitions = WesalActivityLifecycleLogger.recentTransitions()
            .filter { it.state.startsWith("ERROR_") }
        assertTrue("Unexpected lifecycle composition errors: $errorTransitions", errorTransitions.isEmpty())

        val nonFatals = WesalCrashlytics.recentEvents()
            .filter { it.type == "NON_FATAL" || it.type == "FATAL_CONTEXT" }
        assertTrue("Unexpected Crashlytics errors: $nonFatals", nonFatals.isEmpty())
    }

    @Test
    @Config(sdk = [36], application = RawBootApplication::class)
    fun `true Android OS boot order runs providers before WesalApplication, MainActivity AuthScreen, and Guest mode`() {
        ShadowLog.clear()
        WesalActivityLifecycleLogger.clearHistoryForTest()
        WesalCrashlytics.clearEventsForTest()

        val app = ApplicationProvider.getApplicationContext<Application>()

        // Exact OS order Step 1: FirebaseInitProvider runs BEFORE Application.onCreate()
        if (FirebaseApp.getApps(app).isEmpty()) {
            val firebaseProviderInfo = ProviderInfo().apply {
                authority = "${app.packageName}.firebaseinitprovider"
            }
            Robolectric.buildContentProvider(FirebaseInitProvider::class.java)
                .create(firebaseProviderInfo)
        }
        assertTrue("FirebaseApp must initialize via FirebaseInitProvider", FirebaseApp.getApps(app).isNotEmpty())

        // Exact OS order Step 2: AndroidX Startup InitializationProvider runs BEFORE Application.onCreate()
        if (runCatching { WorkManager.getInstance(app) }.isFailure) {
            val startupInfo = ProviderInfo().apply {
                authority = "${app.packageName}.androidx-startup"
            }
            Robolectric.buildContentProvider(InitializationProvider::class.java)
                .create(startupInfo)
        }
        assertNotNull(WorkManager.getInstance(app))

        // Exact OS order Step 3: WesalApplication.onCreate() work (with FirebaseApp already live!)
        WesalCrashlytics.initialize(app)
        val startupValidation = BackendConfigValidator.validateStartup(app)
        assertTrue("BackendConfigValidator startup errors: ${startupValidation.errors}", startupValidation.isValid)
        app.registerActivityLifecycleCallbacks(WesalActivityLifecycleLogger)
        WesalActivityLifecycleLogger.installUncaughtExceptionLogger()

        // Exact OS order Step 4: MainActivity launch -> AuthScreen -> Guest shell
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.moveToState(Lifecycle.State.RESUMED)
            composeRule.waitUntil(timeoutMillis = 10_000L) {
                composeRule.onAllNodesWithTag("guest_sign_in_button").fetchSemanticsNodes().isNotEmpty()
            }
            composeRule.onNodeWithTag("google_sign_in_button").performScrollTo().assertExists()
            composeRule.onNodeWithTag("guest_sign_in_button").performScrollTo().performClick()
            composeRule.waitUntil(timeoutMillis = 10_000L) {
                composeRule.onAllNodesWithTag("guest_local_mode_banner").fetchSemanticsNodes().isNotEmpty()
            }
            composeRule.onNodeWithTag("guest_local_mode_banner").assertExists()
        }

        val errorLogs = unexpectedAppErrorLogs()
        assertTrue(
            "Unexpected Log.e entries during true OS boot order:\n" +
                errorLogs.joinToString("\n") { "${it.tag}: ${it.msg} ${it.throwable?.stackTraceToString().orEmpty()}" },
            errorLogs.isEmpty(),
        )
    }

    @Test
    fun `authenticated MainAppNavHost composes cleanly with real FirestoreProvider`() {
        ShadowLog.clear()
        WesalActivityLifecycleLogger.clearHistoryForTest()
        WesalCrashlytics.clearEventsForTest()

        val app = ApplicationProvider.getApplicationContext<Application>()
        if (FirebaseApp.getApps(app).isEmpty()) {
            Robolectric.buildContentProvider(FirebaseInitProvider::class.java)
                .create(ProviderInfo().apply { authority = "${app.packageName}.firebaseinitprovider" })
        }
        configureAppCheck(app, null)
        val firestore = runBlocking { FirestoreProvider.getReadyInstance(app) }
        val prefs = ThemePreferencesRepository(app)

        ActivityScenario.launch(ComponentActivity::class.java).use { scenario ->
            scenario.moveToState(Lifecycle.State.RESUMED)
            scenario.onActivity { activity ->
                activity.setContent {
                    WesalTheme {
                        MainAppNavHost(
                            currentUserId = "diag_user_1",
                            themePreferencesRepository = prefs,
                            preloadedDb = firestore,
                        )
                    }
                }
            }
            composeRule.waitUntil(timeoutMillis = 5_000L) {
                composeRule.onAllNodesWithTag("topbar_search_button").fetchSemanticsNodes().isNotEmpty()
            }
            composeRule.onNodeWithTag("topbar_search_button").assertExists()
            composeRule.onNodeWithTag("tab_chats").assertExists()

            // Exercise top-level tab switching & global search navigation
            composeRule.onNodeWithTag("tab_status").performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("tab_communities").performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("tab_settings").performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("tab_chats").performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("topbar_search_button").performClick()
            composeRule.waitUntil(timeoutMillis = 5_000L) {
                composeRule.onAllNodesWithTag("open_global_search_button").fetchSemanticsNodes().isNotEmpty()
            }
            composeRule.onNodeWithTag("open_global_search_button").performClick()
            composeRule.waitForIdle()
        }

        val errorTransitions = WesalActivityLifecycleLogger.recentTransitions()
            .filter { it.state.startsWith("ERROR_") }
        assertTrue("Unexpected lifecycle errors in MainAppNavHost: $errorTransitions", errorTransitions.isEmpty())

        val errorLogs = unexpectedAppErrorLogs()
        assertTrue(
            "Unexpected Log.e entries in MainAppNavHost:\n" +
                errorLogs.joinToString("\n") { "${it.tag}: ${it.msg} ${it.throwable?.stackTraceToString().orEmpty()}" },
            errorLogs.isEmpty(),
        )
    }
}
