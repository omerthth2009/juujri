package com.example

import android.content.Context
import android.content.Intent
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import com.example.data.ai.configureAppCheck
import com.example.data.ai.isTransientFirebaseAiFailure
import com.example.data.ai.isTransientFirebaseAiServerMessage
import com.example.data.config.BackendConfigSnapshot
import com.example.data.config.BackendConfigValidator
import com.example.data.media.SupabaseStorageConfig
import com.example.data.media.SupabaseStorageRepository
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseOptions
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class BackendDiagnosticRegressionTest {

    @get:Rule
    val composeRule = createEmptyComposeRule()

    private lateinit var appContext: Context

    @Before
    fun setUp() {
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
    fun `configureAppCheck synchronously commits debug token from launch intent`() {
        val token = "debug-token-regression-1234"
        val intent = Intent(appContext, MainActivity::class.java).apply {
            putExtra("FIREBASE_APPCHECK_DEBUG_TOKEN", token)
        }

        configureAppCheck(appContext, intent)

        val persistenceKey = FirebaseApp.getInstance().persistenceKey
        val prefs = appContext.getSharedPreferences(
            "com.google.firebase.appcheck.debug.store.$persistenceKey",
            Context.MODE_PRIVATE,
        )
        assertEquals(token, prefs.getString("com.google.firebase.appcheck.debug.DEBUG_SECRET", null))
    }

    @Test
    fun `configureAppCheck uses BuildConfig debug token in debug builds when intent extra is absent`() {
        com.example.data.ai.resetAppCheckForTest()
        val persistenceKey = FirebaseApp.getInstance().persistenceKey
        appContext.getSharedPreferences(
            "com.google.firebase.appcheck.debug.store.$persistenceKey",
            Context.MODE_PRIVATE,
        ).edit().clear().commit()

        configureAppCheck(appContext, null)

        val storageHelper = com.google.firebase.appcheck.debug.internal.StorageHelper(
            appContext,
            persistenceKey,
        )
        val expected = BuildConfig.FIREBASE_APPCHECK_DEBUG_TOKEN.trim().takeIf { it.isNotEmpty() }
        assertEquals(expected, storageHelper.retrieveDebugSecret())
        val provider = com.google.firebase.appcheck.debug.DebugAppCheckProviderFactory
            .getInstance()
            .create(FirebaseApp.getInstance())
        assertTrue(provider is com.google.firebase.appcheck.debug.internal.DebugAppCheckProvider)
    }

    @Test
    fun `MainActivity onCreate configures App Check debug token synchronously before UI runs`() {
        val token = "main-activity-sync-token-5678"
        val launchIntent = Intent(appContext, MainActivity::class.java).apply {
            putExtra("FIREBASE_APPCHECK_DEBUG_TOKEN", token)
        }

        ActivityScenario.launch<MainActivity>(launchIntent).use { scenario ->
            composeRule.waitForIdle()
            scenario.onActivity { activity ->
                val persistenceKey = FirebaseApp.getInstance().persistenceKey
                val prefs = activity.applicationContext.getSharedPreferences(
                    "com.google.firebase.appcheck.debug.store.$persistenceKey",
                    Context.MODE_PRIVATE,
                )
                assertEquals(token, prefs.getString("com.google.firebase.appcheck.debug.DEBUG_SECRET", null))
            }
        }
    }

    @Test
    fun `isTransientFirebaseAiFailure allows failover only on transient errors and blocks 400 and 403 App Check`() {
        assertTrue(isTransientFirebaseAiServerMessage("HTTP 503 service unavailable"))
        assertTrue(isTransientFirebaseAiServerMessage("HTTP 504 deadline exceeded"))
        assertTrue(isTransientFirebaseAiServerMessage("HTTP 429 too many requests"))
        assertTrue(isTransientFirebaseAiServerMessage("Model overloaded due to high demand"))

        assertFalse(isTransientFirebaseAiServerMessage("HTTP 403 App Check token invalid"))
        assertFalse(isTransientFirebaseAiServerMessage("App Check attestation rejected"))
        assertFalse(isTransientFirebaseAiServerMessage("HTTP 400 invalid ThinkingLevel MINIMAL"))
        assertFalse(isTransientFirebaseAiServerMessage("HTTP 401 unauthorized"))
        assertFalse(isTransientFirebaseAiFailure(IllegalStateException("Generic error")))
    }

    @Test
    fun `SupabaseStorageRepository sends apikey and X-Firebase-Auth without Authorization header`() {
        var capturedApiKey: String? = null
        var capturedFirebaseAuth: String? = null
        var capturedAuthorization: String? = null

        val client = OkHttpClient.Builder()
            .addInterceptor(
                Interceptor { chain ->
                    val req = chain.request()
                    capturedApiKey = req.header("apikey")
                    capturedFirebaseAuth = req.header("X-Firebase-Auth")
                    capturedAuthorization = req.header("Authorization")
                    val body = JSONObject()
                        .put("signedUrl", "/object/sign/wesal-chat-media/chat_media/c1/m1/pic.jpg?token=t1")
                        .put("expiresInSeconds", 3600)
                        .toString()
                        .toResponseBody("application/json".toMediaType())
                    Response.Builder()
                        .request(req)
                        .protocol(Protocol.HTTP_1_1)
                        .code(200)
                        .message("OK")
                        .body(body)
                        .build()
                }
            )
            .build()

        val repo = SupabaseStorageRepository(
            configProvider = {
                SupabaseStorageConfig(
                    baseUrl = BuildConfig.SUPABASE_URL,
                    anonKey = BuildConfig.SUPABASE_ANON_KEY,
                )
            },
            okHttpClient = client,
            firebaseTokenProvider = { "mock-firebase-id-token" },
            currentUidProvider = { "uid_test_1" },
        )

        val result = kotlinx.coroutines.runBlocking {
            repo.createSignedDownloadUrl("chat_media/c1/m1/pic.jpg")
        }

        assertTrue(result.isSuccess)
        assertEquals(BuildConfig.SUPABASE_ANON_KEY, capturedApiKey)
        assertEquals("Bearer mock-firebase-id-token", capturedFirebaseAuth)
        assertEquals(null, capturedAuthorization)
    }

    @Test
    fun `BackendConfigValidator passes on active project resources and BuildConfig`() {
        val snapshot = BackendConfigValidator.captureSnapshot(appContext)
        val result = BackendConfigValidator.validateSnapshot(snapshot)

        assertTrue(
            "Expected active project backend config to be valid, got errors: ${result.errors}",
            result.isValid,
        )
        assertEquals(BackendConfigValidator.EXPECTED_PACKAGE_NAME, snapshot.applicationId)
        assertEquals(BackendConfigValidator.EXPECTED_FIREBASE_PROJECT_ID, snapshot.firebaseProjectId)
        assertEquals(BackendConfigValidator.EXPECTED_FIREBASE_ANDROID_APP_ID, snapshot.firebaseApplicationId)
        assertEquals(BackendConfigValidator.EXPECTED_FIRESTORE_DATABASE_ID, snapshot.firestoreDatabaseId)
        assertEquals(BackendConfigValidator.EXPECTED_WEB_OAUTH_CLIENT_ID, snapshot.webOAuthClientId)
        assertEquals(BackendConfigValidator.EXPECTED_SUPABASE_URL, snapshot.supabaseUrl)
    }

    @Test
    fun `BackendConfigValidator rejects drifted Firebase project, App ID, package, database, OAuth client, or Supabase URL`() {
        val valid = BackendConfigSnapshot(
            applicationId = BackendConfigValidator.EXPECTED_PACKAGE_NAME,
            firebaseProjectId = BackendConfigValidator.EXPECTED_FIREBASE_PROJECT_ID,
            firebaseApplicationId = BackendConfigValidator.EXPECTED_FIREBASE_ANDROID_APP_ID,
            firestoreDatabaseId = BackendConfigValidator.EXPECTED_FIRESTORE_DATABASE_ID,
            webOAuthClientId = BackendConfigValidator.EXPECTED_WEB_OAUTH_CLIENT_ID,
            supabaseUrl = BackendConfigValidator.EXPECTED_SUPABASE_URL,
            supabaseAnonKey = BackendConfigValidator.EXPECTED_SUPABASE_PUBLISHABLE_KEY,
        )

        assertFalse(BackendConfigValidator.validateSnapshot(valid.copy(firebaseProjectId = "other-proj")).isValid)
        assertFalse(BackendConfigValidator.validateSnapshot(valid.copy(firebaseApplicationId = "1:88281940418:android:ca69a2dbd770ee9b5f965b")).isValid)
        assertFalse(BackendConfigValidator.validateSnapshot(valid.copy(applicationId = "com.example.other")).isValid)
        assertFalse(BackendConfigValidator.validateSnapshot(valid.copy(firestoreDatabaseId = "custom-db")).isValid)
        assertFalse(BackendConfigValidator.validateSnapshot(valid.copy(webOAuthClientId = "wrong-client.apps.googleusercontent.com")).isValid)
        assertFalse(BackendConfigValidator.validateSnapshot(valid.copy(supabaseUrl = "https://other.supabase.co")).isValid)
        assertFalse(BackendConfigValidator.validateSnapshot(valid.copy(supabaseAnonKey = "sb_secret_forbidden")).isValid)
    }

    @Test
    fun `firestore indexes and cloud functions include pagination indexes, recipientUid isolation, and Supabase story cleanup`() {
        val repoRoot = listOf(java.io.File("."), java.io.File(".."))
            .firstOrNull { java.io.File(it, "firestore.indexes.json").exists() }
            ?: error("Could not locate repository root for firestore.indexes.json")

        val indexesJson = JSONObject(java.io.File(repoRoot, "firestore.indexes.json").readText())
        val indexes = indexesJson.getJSONArray("indexes")
        var hasMessagesDesc = false
        var hasStatusesAuthor = false
        for (i in 0 until indexes.length()) {
            val idx = indexes.getJSONObject(i)
            val group = idx.getString("collectionGroup")
            val fields = idx.getJSONArray("fields")
            if (group == "messages" && fields.length() == 2) {
                val f0 = fields.getJSONObject(0)
                val f1 = fields.getJSONObject(1)
                if (f0.optString("fieldPath") == "participantIds" &&
                    f0.optString("arrayConfig") == "CONTAINS" &&
                    f1.optString("fieldPath") == "createdAt" &&
                    f1.optString("order") == "DESCENDING"
                ) {
                    hasMessagesDesc = true
                }
            }
            if (group == "statuses" && fields.length() == 2) {
                val f0 = fields.getJSONObject(0)
                val f1 = fields.getJSONObject(1)
                if (f0.optString("fieldPath") == "active" &&
                    f1.optString("fieldPath") == "authorId"
                ) {
                    hasStatusesAuthor = true
                }
            }
        }
        assertTrue("Missing composite index on messages (participantIds CONTAINS, createdAt DESCENDING)", hasMessagesDesc)
        assertTrue("Missing composite index on statuses (active ASCENDING, authorId ASCENDING)", hasStatusesAuthor)

        val functionsSrc = java.io.File(repoRoot, "functions/index.js").readText()
        val recipientUidMatches = Regex("recipientUid:\\s*String\\(").findAll(functionsSrc).count()
        assertTrue("Expected recipientUid in notifyOnNewMessage, notifyOnIncomingCall, notifyOnContactRequest", recipientUidMatches >= 3)
        assertTrue(functionsSrc.contains("wesal-statuses"))
        assertTrue(functionsSrc.contains("deleteExpiredStatusObject"))
    }
}
