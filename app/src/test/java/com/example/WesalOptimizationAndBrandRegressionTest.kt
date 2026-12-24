package com.example

import android.content.Context
import android.content.res.XmlResourceParser
import androidx.core.content.ContextCompat
import androidx.test.core.app.ApplicationProvider
import com.example.data.firestore.FirestoreProvider
import com.example.data.model.CallRecord
import com.example.data.model.Chat
import com.example.data.model.PrivateUser
import com.example.data.preferences.ThemePreferencesRepository
import com.example.data.repository.AuthRepository
import com.example.data.repository.CallRepository
import com.example.data.repository.ChatRepository
import com.example.ui.components.formatChatListTime
import com.example.ui.components.formatDateSeparator
import com.example.ui.components.formatTimeShort
import com.example.ui.theme.AppAccentPalette
import com.example.ui.theme.BubbleStylePreset
import com.example.ui.theme.WallpaperPreset
import com.example.ui.viewmodel.ChatRoomViewModel
import com.example.ui.viewmodel.HomeViewModel
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseOptions
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.Calendar
import java.util.Date

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class WesalOptimizationAndBrandRegressionTest {

    private lateinit var appContext: Context

    @Before
    fun setUpFirebase() {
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
    fun dateFormatters_formatTodayYesterdayOlderAndAreThreadSafeAcrossCoroutines() = runBlocking {
        val nowCal = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, 14)
            set(Calendar.MINUTE, 30)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val todayTs = Timestamp(nowCal.time)
        val yesterdayCal = (nowCal.clone() as Calendar).apply { add(Calendar.DAY_OF_YEAR, -1) }
        val yesterdayTs = Timestamp(yesterdayCal.time)
        val olderCal = Calendar.getInstance().apply {
            set(2024, Calendar.JANUARY, 15, 9, 5, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val olderTs = Timestamp(olderCal.time)

        val prevLocale = java.util.Locale.getDefault()
        try {
            val arabicLocale = java.util.Locale.forLanguageTag("ar")
            java.util.Locale.setDefault(arabicLocale)
            val expectedOlderSep = java.text.SimpleDateFormat("d MMMM yyyy", arabicLocale).format(olderTs.toDate())
            val expectedOlderList = java.text.SimpleDateFormat("dd/MM", arabicLocale).format(olderTs.toDate())
            val expectedYesterdayList = java.text.SimpleDateFormat("dd/MM", arabicLocale).format(yesterdayTs.toDate())

            assertEquals("اليوم", formatDateSeparator(todayTs))
            assertEquals("أمس", formatDateSeparator(yesterdayTs))
            assertEquals(expectedOlderSep, formatDateSeparator(olderTs))

            val expectedTodayTime = formatTimeShort(todayTs)
            assertEquals(expectedTodayTime, formatChatListTime(todayTs))
            assertEquals(expectedYesterdayList, formatChatListTime(yesterdayTs))
            assertEquals(expectedOlderList, formatChatListTime(olderTs))

            // Verify dynamic switch to English locale without stale ThreadLocal cache
            java.util.Locale.setDefault(java.util.Locale.ENGLISH)
            assertEquals("Today", formatDateSeparator(todayTs))
            assertEquals("Yesterday", formatDateSeparator(yesterdayTs))
        } finally {
            java.util.Locale.setDefault(prevLocale)
        }

        val timestamps = listOf(todayTs, yesterdayTs, olderTs, Timestamp(Date(1_700_000_000_000L)))
        val results = (0 until 8).map { worker ->
            async(Dispatchers.Default) {
                buildList {
                    repeat(50) { i ->
                        val ts = timestamps[(worker + i) % timestamps.size]
                        add(formatTimeShort(ts))
                    }
                }
            }
        }.awaitAll()

        assertTrue(results.all { it.size == 50 && it.none { s -> s.isBlank() } })
    }

    @Test
    fun themeAppearanceFlow_emitsAtomicUpdatesWhenPreferencesChange() = runBlocking {
        val prefs = ThemePreferencesRepository(appContext)
        prefs.setWallpaperPreset(WallpaperPreset.MIDNIGHT_SAPPHIRE)
        prefs.setAccentPalette(AppAccentPalette.EMERALD_PEARL)
        prefs.setBubbleStyle(BubbleStylePreset.CRISP_MODERN)
        prefs.setFontScale(1.15f)

        val snapshot = withTimeout(5_000L) {
            prefs.themeAppearanceFlow.first {
                it.wallpaperPreset == WallpaperPreset.MIDNIGHT_SAPPHIRE &&
                    it.accentPalette == AppAccentPalette.EMERALD_PEARL &&
                    it.bubbleStyle == BubbleStylePreset.CRISP_MODERN &&
                    it.fontScale == 1.15f
            }
        }
        assertEquals(WallpaperPreset.MIDNIGHT_SAPPHIRE, snapshot.wallpaperPreset)
        assertEquals(AppAccentPalette.EMERALD_PEARL, snapshot.accentPalette)
        assertEquals(BubbleStylePreset.CRISP_MODERN, snapshot.bubbleStyle)
        assertEquals(1.15f, snapshot.fontScale, 0.001f)
    }

    @Test
    fun homeViewModel_opensOnlyOneObserveCallsListenerForRingAndAutoDecline() = runBlocking {
        val db = FirestoreProvider.getInstance(appContext)
        val auth = FirebaseAuth.getInstance()
        var observeCallsCount = 0

        val countingCallRepo = object : CallRepository(db = db, auth = auth) {
            override fun observeCalls(uid: String): Flow<List<CallRecord>> {
                observeCallsCount++
                return MutableStateFlow(emptyList())
            }
        }
        val authRepo = object : AuthRepository(db = db, auth = auth) {
            override fun observePrivateProfile(uid: String): Flow<PrivateUser?> =
                MutableStateFlow(PrivateUser(uid = uid, displayName = "مستخدم"))
        }

        val homeVm = HomeViewModel(
            chatRepository = ChatRepository(db = db, auth = auth),
            authRepository = authRepo,
            callRepository = countingCallRepo,
            currentUserId = "uid_calls_dedupe",
            themePreferencesRepository = null,
            appContext = null,
        )

        val collectorJob = launch {
            homeVm.incomingRingingCall.take(1).toList()
        }
        delay(250L)
        collectorJob.cancel()

        assertEquals(
            "HomeViewModel must share a single CallRepository.observeCalls listener",
            1,
            observeCallsCount,
        )
    }

    @Test
    fun chatRoomViewModel_defersForwardTargetsListenerUntilExplicitlyRequested() = runBlocking {
        val db = FirestoreProvider.getInstance(appContext)
        val auth = FirebaseAuth.getInstance()
        var observeUserChatsCalls = 0
        val expectedChat = Chat(id = "chat_target_1", title = "مجموعة")

        val spyChatRepo = object : ChatRepository(db = db, auth = auth) {
            override fun observeUserChats(uid: String): Flow<List<Chat>> {
                observeUserChatsCalls++
                return flowOf(listOf(expectedChat))
            }
        }

        val vm = ChatRoomViewModel(
            chatRepository = spyChatRepo,
            authRepository = AuthRepository(db = db, auth = auth),
            callRepository = CallRepository(db = db, auth = auth),
            chatId = "chat_room_1",
            currentUserId = "uid_forward_lazy",
            themePreferencesRepository = null,
            appContext = null,
        )

        val collectorJob = launch {
            vm.allUserChats.collect { }
        }
        delay(200L)
        assertEquals("allUserChats listener must remain dormant before requestForwardTargets()", 0, observeUserChatsCalls)
        assertTrue(vm.allUserChats.value.isEmpty())

        vm.requestForwardTargets()
        withTimeout(5_000L) {
            vm.allUserChats.first { it.isNotEmpty() }
        }
        assertEquals("requestForwardTargets() should activate observeUserChats once", 1, observeUserChatsCalls)
        collectorJob.cancel()
    }

    @Test
    fun brandColorsAndCanonicalBubbleVectors_matchSplashAndAdaptiveResources() {
        val brandBlue = ContextCompat.getColor(appContext, R.color.wesal_brand_blue)
        assertEquals(0xFF1A3779.toInt(), brandBlue)

        assertNotNull(ContextCompat.getDrawable(appContext, R.drawable.img_launcher_aurora))
        assertNotNull(ContextCompat.getDrawable(appContext, R.drawable.ic_launcher_foreground))
        assertNotNull(ContextCompat.getDrawable(appContext, R.drawable.ic_launcher_background))

        // Verify monochrome (Android 12+ splash & themed icons) and notification icons share the unified Aurora Link silhouette.
        val monochromePaths = extractVectorPathData(R.drawable.ic_launcher_monochrome)
        val notificationPaths = extractVectorPathData(R.drawable.ic_notification_wesal)
        assertEquals(4, monochromePaths.size)
        assertEquals(monochromePaths, notificationPaths)
        assertTrue(
            "Unified Aurora Link paths must include crest and central pulse orb",
            monochromePaths.any { it.contains("M2.0,5.8") } &&
                monochromePaths.any { it.contains("A1.95,1.95") },
        )
    }

    private fun extractVectorPathData(resId: Int): List<String> {
        val parser = appContext.resources.getXml(resId)
        val result = mutableListOf<String>()
        var eventType = parser.eventType
        while (eventType != XmlResourceParser.END_DOCUMENT) {
            if (eventType == XmlResourceParser.START_TAG && parser.name == "path") {
                for (i in 0 until parser.attributeCount) {
                    if (parser.getAttributeName(i) == "pathData") {
                        result += parser.getAttributeValue(i)
                    }
                }
            }
            eventType = parser.next()
        }
        parser.close()
        return result
    }
}
