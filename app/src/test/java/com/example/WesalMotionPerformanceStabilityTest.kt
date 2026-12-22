package com.example

import android.content.Context
import android.provider.Settings
import androidx.compose.animation.core.SnapSpec
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.core.app.ApplicationProvider
import com.example.data.auth.AuthBackendGateway
import com.example.data.auth.AuthSessionState
import com.example.data.auth.AuthenticatedAccount
import com.example.data.auth.AuthenticationManager
import com.example.data.auth.FirestoreProfileGateway
import com.example.data.auth.GoogleCredentialResult
import com.example.data.auth.GoogleCredentialSource
import com.example.data.auth.SessionPreferencesStore
import com.example.data.auth.SignInMode
import com.example.data.model.AvatarFramePreset
import com.example.data.model.CachedAuthSession
import com.example.data.model.PrivateUser
import com.example.data.model.UsernameAvailability
import com.example.performance.WesalMemoryProfile
import com.example.ui.components.AnimatedTypingDots
import com.example.ui.components.AuroraGlassBackground
import com.example.ui.components.FloatingReactionBurstHost
import com.example.ui.components.GlassSkeletonList
import com.example.ui.components.LocalWesalSky
import com.example.ui.components.ReactionBurstEvent
import com.example.ui.components.WesalAvatar
import com.example.ui.components.WesalMirageAuroraLayer
import com.example.ui.components.WesalRiveInteractiveEmptyOrb
import com.example.ui.components.WesalSkyProvider
import com.example.ui.components.isWesalBackdropBlurSafe
import com.example.ui.navigation.Routes
import com.example.ui.navigation.shouldPopCallRoute
import com.example.ui.theme.LocalWesalReducedMotion
import com.example.ui.theme.WesalMotion
import com.example.ui.theme.WesalTheme
import java.io.IOException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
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
class WesalMotionPerformanceStabilityTest {

    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var context: Context
    private var previousAnimatorScale: Float = 1f

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        previousAnimatorScale = Settings.Global.getFloat(
            context.contentResolver,
            Settings.Global.ANIMATOR_DURATION_SCALE,
            1f,
        )
    }

    @After
    fun tearDown() {
        Settings.Global.putFloat(
            context.contentResolver,
            Settings.Global.ANIMATOR_DURATION_SCALE,
            previousAnimatorScale,
        )
    }

    @Test
    fun systemAnimatorScaleZero_enablesReducedMotionDetection() {
        Settings.Global.putFloat(
            context.contentResolver,
            Settings.Global.ANIMATOR_DURATION_SCALE,
            0f,
        )
        assertTrue(WesalMemoryProfile.isSystemAnimatorDisabled(context))
        assertTrue(WesalMemoryProfile.shouldReduceContinuousAnimations(context))
    }

    @Test
    fun systemAnimatorScaleOne_doesNotFlagAnimatorDisabled() {
        Settings.Global.putFloat(
            context.contentResolver,
            Settings.Global.ANIMATOR_DURATION_SCALE,
            1f,
        )
        assertFalse(WesalMemoryProfile.isSystemAnimatorDisabled(context))
    }

    @Test
    fun wesalMotionItemSpecs_useSnapWhenReducedMotionActive() {
        assertTrue(WesalMotion.itemFadeInSpec(reducedMotion = true) is SnapSpec<*>)
        assertTrue(WesalMotion.itemPlacementSpec(reducedMotion = true) is SnapSpec<*>)
        assertTrue(WesalMotion.itemFadeOutSpec(reducedMotion = true) is SnapSpec<*>)
        assertFalse(WesalMotion.itemFadeInSpec(reducedMotion = false) is SnapSpec<*>)
        assertFalse(WesalMotion.itemPlacementSpec(reducedMotion = false) is SnapSpec<*>)
        assertFalse(WesalMotion.itemFadeOutSpec(reducedMotion = false) is SnapSpec<*>)
    }

    @Test
    fun shouldPopCallRoute_onlyPopsMatchingActiveCallId() {
        assertTrue(shouldPopCallRoute(Routes.CALL, "call_123", "call_123"))
        assertFalse(shouldPopCallRoute(Routes.CALL, "call_new_456", "call_123"))
        assertFalse(shouldPopCallRoute(Routes.HOME, "call_123", "call_123"))
        assertFalse(shouldPopCallRoute(Routes.CALL, null, "call_123"))
        assertFalse(shouldPopCallRoute(Routes.CALL, "", ""))
    }

    @Test
    fun wesalTheme_providesReducedMotionFromSystemSetting() {
        Settings.Global.putFloat(
            context.contentResolver,
            Settings.Global.ANIMATOR_DURATION_SCALE,
            0f,
        )
        var capturedReduced: Boolean? = null
        composeRule.setContent {
            WesalTheme {
                capturedReduced = LocalWesalReducedMotion.current
            }
        }
        composeRule.waitForIdle()
        assertEquals(true, capturedReduced)
    }

    @Test
    fun motionAndMediaComponents_composeCleanlyUnderReducedMotion() {
        var burstCompleted = false
        composeRule.setContent {
            WesalTheme {
                CompositionLocalProvider(LocalWesalReducedMotion provides true) {
                    AuroraGlassBackground {
                        WesalMirageAuroraLayer(
                            primaryGlow = Color.Blue,
                            secondaryGlow = Color.Cyan,
                            tertiaryGlow = Color.White,
                        )
                        WesalAvatar(
                            name = "أحمد",
                            framePreset = AvatarFramePreset.CLASSIC,
                        )
                        AnimatedTypingDots()
                        GlassSkeletonList(count = 2)
                        WesalRiveInteractiveEmptyOrb()
                        FloatingReactionBurstHost(
                            bursts = listOf(ReactionBurstEvent(id = 42L, emoji = "👍", fromMine = true)),
                            onBurstFinished = { id -> if (id == 42L) burstCompleted = true },
                        )
                    }
                }
            }
        }
        composeRule.waitForIdle()
        assertTrue("Reduced motion should immediately finish reaction burst without stalling", burstCompleted)
    }

    @Test
    fun wesalSkyProvider_disablesUnsafeHazeLiveBlurAndRendersAuroraSafely() {
        var blurSafeObserved: Boolean? = null
        var skyProvided: Any? = Unit
        composeRule.setContent {
            WesalTheme {
                blurSafeObserved = isWesalBackdropBlurSafe()
                WesalSkyProvider { hazeState ->
                    skyProvided = hazeState ?: LocalWesalSky.current
                    WesalMirageAuroraLayer(
                        primaryGlow = Color.Blue,
                        secondaryGlow = Color.Cyan,
                        tertiaryGlow = Color.White,
                        intensity = Float.NaN,
                    )
                }
            }
        }
        composeRule.waitForIdle()
        assertEquals(false, blurSafeObserved)
        assertEquals(null, skyProvided)
    }

    @Test
    fun authenticationManager_survivesThrowingSessionStoreFlowsOnColdStart() = runBlocking {
        val throwingStore = object : SessionPreferencesStore {
            override val cachedSessionFlow: Flow<CachedAuthSession?> = flow {
                throw IOException("Simulated DataStore read failure")
            }
            override val guestModeActiveFlow: Flow<Boolean> = flow {
                throw IOException("Simulated DataStore guest flag failure")
            }
            override val autoSignInSuppressedFlow: Flow<Boolean> = flow {
                throw IOException("Simulated DataStore suppress flag failure")
            }
            override suspend fun saveCachedAuthSession(user: PrivateUser, signedInAtMillis: Long?, providerId: String) = Unit
            override suspend fun clearCachedAuthSession() = Unit
            override suspend fun setGuestModeActive(active: Boolean) = Unit
            override suspend fun setAutoSignInSuppressed(suppressed: Boolean) = Unit
            override suspend fun getOrCreateDeviceSessionId(): String = "dev_test"
        }
        val fakeAuth = object : AuthBackendGateway {
            override val currentAccount: AuthenticatedAccount? = null
            override fun observeAuthAccount(): Flow<AuthenticatedAccount?> = flowOf(null)
            override suspend fun signInWithGoogleIdToken(idToken: String): Result<AuthenticatedAccount> =
                Result.failure(UnsupportedOperationException())
            override suspend fun signOutFirebase() = Unit
        }
        val fakeCreds = object : GoogleCredentialSource {
            override suspend fun requestGoogleIdToken(activityContext: Context?, mode: SignInMode, webClientId: String): GoogleCredentialResult =
                GoogleCredentialResult.NoCredential
            override suspend fun clearCredentialState(context: Context?) = Unit
        }
        val fakeProfile = object : FirestoreProfileGateway {
            override fun observePrivateProfile(uid: String): Flow<PrivateUser?> = flowOf(null)
            override suspend fun linkGoogleAccountToProfile(account: AuthenticatedAccount): Result<Unit> = Result.success(Unit)
            override suspend fun checkUsernameAvailability(rawUsername: String): UsernameAvailability =
                UsernameAvailability.Error("unused")
            override suspend fun reserveOrUpdateUsername(rawUsername: String, displayName: String?, about: String?): Result<String> =
                Result.failure(UnsupportedOperationException())
            override suspend fun registerDeviceSession(sessionId: String): Result<Unit> = Result.success(Unit)
            override suspend fun syncFcmToken(expectedUid: String?) = Unit
            override suspend fun prepareForSignOut(uid: String) = Unit
        }

        val manager = AuthenticationManager(
            authGateway = fakeAuth,
            credentialSource = fakeCreds,
            profileGateway = fakeProfile,
            sessionStore = throwingStore,
        )

        val state = withTimeout(5_000L) {
            manager.authState.first { it !is AuthSessionState.Initializing }
        }
        assertTrue("Expected safe SignedOut fallback, got $state", state is AuthSessionState.SignedOut)
        val signedOut = state as AuthSessionState.SignedOut
        assertEquals(null, signedOut.cachedSessionHint)
        assertFalse(signedOut.isGuestMode)
        assertFalse(signedOut.autoSignInSuppressed)
    }
}
