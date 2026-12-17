package com.example.ui.screens

import android.Manifest
import android.app.Application
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Call
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.outlined.DonutLarge
import androidx.compose.material.icons.outlined.Groups
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.rounded.AddComment
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.CallEnd
import androidx.compose.material.icons.rounded.ChatBubble
import androidx.compose.material.icons.rounded.DonutLarge
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.GroupAdd
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.FloatingActionButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.credentials.CredentialManager
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.example.R
import com.example.data.WesalAppContainer
import com.example.data.firestore.FirestoreProvider
import com.example.data.network.NetworkConnectivityObserver
import com.example.data.media.VoiceNoteManager
import com.example.data.model.CallRecord
import com.example.data.model.CallType
import com.example.data.model.ChatType
import com.example.data.model.NotificationTonePreset
import com.example.data.model.UsernameLookupState
import com.example.data.notifications.WesalNotificationHelper
import com.example.data.preferences.ThemePreferencesRepository
import com.example.data.repository.AuthRepository
import com.example.data.repository.CallRepository
import com.example.data.repository.ChatRepository
import com.example.data.repository.StatusRepository
import com.example.data.work.CloudBackupScheduler
import com.example.data.work.MessageOutboxScheduler
import com.example.data.work.ScheduledMessageScheduler
import com.example.lifecycle.ErrorDomain
import com.example.lifecycle.WesalCrashlytics
import com.example.ui.components.AuroraGlassBackground
import com.example.ui.components.DockTabItem
import com.example.ui.components.FloatingGlassBottomDock
import com.example.ui.components.FrostedGlassSurface
import com.example.ui.components.LocalWesalAnimatedVisibilityScope
import com.example.ui.components.LocalWesalSharedTransitionScope
import com.example.ui.components.MiniVoicePlayerBanner
import com.example.ui.components.WesalSkyProvider
import com.example.ui.components.WesalSkySourceContainer
import com.example.ui.components.wesalPressScale
import com.example.ui.icons.WesalModernIcons
import com.example.ui.theme.WesalDimens
import com.example.ui.theme.WesalMotion
import com.example.ui.theme.WesalThemeTokens
import com.example.ui.theme.computeWesalAdaptiveSpec
import com.example.ui.viewmodel.ActiveCallViewModel
import com.example.ui.viewmodel.BookmarksAndNotificationsViewModel
import com.example.ui.viewmodel.CallsViewModel
import com.example.ui.viewmodel.ChatRoomViewModel
import com.example.ui.viewmodel.ChatViewModel
import com.example.ui.viewmodel.ContactProfileViewModel
import com.example.ui.viewmodel.GlobalSearchViewModel
import com.example.ui.viewmodel.HomeViewModel
import com.example.ui.viewmodel.SettingsViewModel
import com.example.ui.viewmodel.StatusViewModel
import com.example.ui.viewmodel.UserProfileViewModel
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

object Routes {
    const val HOME = "home"
    const val CONTACTS = "contacts"
    const val CHAT = "chat/{chatId}?focusMessageId={focusMessageId}"
    const val REALTIME_CHAT = "realtime_chat/{chatId}"
    const val CALL = "call/{callId}?autoAccept={autoAccept}"
    const val CONTACT_INFO = "contact/{peerId}?chatId={chatId}"
    const val GROUP_INFO = "group/{chatId}"
    const val GLOBAL_SEARCH = "global_search"
    const val STORY_ARCHIVE = "story_archive"
    const val ACCOUNT_BACKUP = "account_backup"
    const val PRIVACY_SECURITY = "privacy_security"
    const val STORAGE_DATA = "storage_data"
    const val ABOUT_LANGUAGE = "about_language"
    const val BOOKMARKS = "bookmarks"
    const val NOTIFICATIONS = "notifications"
    const val QR_IDENTITY = "qr_identity"
    const val QR_SCANNER = "qr_scanner"
    const val USER_PROFILE = "user_profile"

    fun chatRoute(chatId: String, focusMessageId: String = ""): String {
        val encodedChatId = Uri.encode(chatId)
        return if (focusMessageId.isBlank()) {
            "chat/$encodedChatId"
        } else {
            "chat/$encodedChatId?focusMessageId=${Uri.encode(focusMessageId)}"
        }
    }

    fun realtimeChatRoute(chatId: String): String = "realtime_chat/${Uri.encode(chatId)}"

    fun callRoute(callId: String, autoAccept: Boolean = false): String =
        "call/${Uri.encode(callId)}?autoAccept=$autoAccept"

    fun contactInfoRoute(peerId: String, chatId: String = ""): String {
        val encodedPeerId = Uri.encode(peerId)
        return if (chatId.isBlank()) {
            "contact/$encodedPeerId"
        } else {
            "contact/$encodedPeerId?chatId=${Uri.encode(chatId)}"
        }
    }

    fun groupInfoRoute(chatId: String): String = "group/${Uri.encode(chatId)}"
}

private data class BottomTab(
    val titleRes: Int,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val testTag: String,
)

@Composable
fun MainAppNavHost(
    currentUserId: String,
    themePreferencesRepository: ThemePreferencesRepository,
    preloadedDb: FirebaseFirestore? = null,
    preloadedAuthRepo: AuthRepository? = null,
    launchChatId: String = "",
    launchMessageId: String = "",
    launchCallId: String = "",
    launchAutoAccept: Boolean = false,
    launchQrUsername: String = "",
    launchRequestNonce: Int = 0,
    isInPipMode: Boolean = false,
    onSetVideoCallPipEligible: (Boolean) -> Unit = {},
    onRequestEnterPip: () -> Unit = {},
    onConsumeLaunchTarget: () -> Unit = {},
) {
    val context = LocalContext.current
    val app = context.applicationContext as Application
    val db = remember(app, currentUserId, preloadedDb) { preloadedDb ?: FirestoreProvider.getInstance(app) }
    val sessionRepos = remember(currentUserId, db) { WesalAppContainer.getOrCreate(db) }
    val authRepository = remember(currentUserId, sessionRepos, preloadedAuthRepo) {
        preloadedAuthRepo ?: sessionRepos.authRepository
    }
    val chatRepository = sessionRepos.chatRepository
    val statusRepository = sessionRepos.statusRepository
    val callRepository = sessionRepos.callRepository
    val sharedVoiceManager = remember(app) { VoiceNoteManager(app) }
    DisposableEffect(sharedVoiceManager) {
        onDispose { sharedVoiceManager.release() }
    }

    val navController = rememberNavController()
    val sessionViewModelStoreOwner = remember(currentUserId, db) {
        object : ViewModelStoreOwner {
            override val viewModelStore: ViewModelStore = ViewModelStore()
        }
    }
    DisposableEffect(sessionViewModelStoreOwner) {
        onDispose { sessionViewModelStoreOwner.viewModelStore.clear() }
    }

    CompositionLocalProvider(LocalViewModelStoreOwner provides sessionViewModelStoreOwner) {
        val homeVm: HomeViewModel = viewModel(
            key = "home_$currentUserId",
        factory = viewModelFactory {
            initializer {
                HomeViewModel(
                    chatRepository = chatRepository,
                    authRepository = authRepository,
                    callRepository = callRepository,
                    currentUserId = currentUserId,
                    themePreferencesRepository = themePreferencesRepository,
                    appContext = app,
                )
            }
        },
    )
    val statusVm: StatusViewModel = viewModel(
        key = "status_$currentUserId",
        factory = viewModelFactory {
            initializer {
                StatusViewModel(statusRepository, authRepository, chatRepository, currentUserId)
            }
        },
    )
    val settingsVm: SettingsViewModel = viewModel(
        key = "settings_$currentUserId",
        factory = viewModelFactory {
            initializer {
                SettingsViewModel(
                    authRepository = authRepository,
                    chatRepository = chatRepository,
                    statusRepository = statusRepository,
                    themePreferencesRepository = themePreferencesRepository,
                    currentUserId = currentUserId,
                    appContext = app,
                )
            }
        },
    )
    val callsVm: CallsViewModel = viewModel(
        key = "calls_$currentUserId",
        factory = viewModelFactory {
            initializer {
                CallsViewModel(
                    callRepository = callRepository,
                    chatRepository = chatRepository,
                    authRepository = authRepository,
                    currentUserId = currentUserId,
                    themePreferencesRepository = themePreferencesRepository,
                )
            }
        },
    )

    var requestedHomeTab by rememberSaveable(currentUserId) { mutableIntStateOf(0) }
    var homeCreateGroupTrigger by remember { mutableIntStateOf(0) }
    var homeOpenChannelsTrigger by remember { mutableIntStateOf(0) }

    val presenceScope = rememberCoroutineScope()
    val resolveAndOpenQrUsername: (String) -> Unit = remember(currentUserId, chatRepository, homeVm, navController) {
        { rawUsername: String ->
            presenceScope.launch {
                when (val res = chatRepository.findUserByUsername(rawUsername)) {
                    is UsernameLookupState.Found -> {
                        val peer = res.user
                        if (peer.uid == currentUserId) {
                            homeVm.openSavedMessages { chatId ->
                                if (chatId.isNotBlank()) {
                                    navController.navigate(Routes.chatRoute(chatId)) {
                                        popUpTo(Routes.HOME)
                                    }
                                }
                            }
                        } else if (peer.uid.isNotBlank()) {
                            navController.navigate(Routes.contactInfoRoute(peer.uid)) {
                                launchSingleTop = true
                            }
                        }
                    }
                    is UsernameLookupState.NotFound -> {
                        Toast.makeText(context, "لم يتم العثور على @$rawUsername", Toast.LENGTH_SHORT).show()
                    }
                    is UsernameLookupState.Error -> {
                        Toast.makeText(context, res.message, Toast.LENGTH_SHORT).show()
                    }
                    else -> Unit
                }
            }
        }
    }

    LaunchedEffect(launchRequestNonce, launchChatId, launchMessageId, launchCallId, launchAutoAccept, launchQrUsername) {
        when {
            launchCallId.isNotBlank() -> {
                WesalNotificationHelper.cancelCallNotification(context, launchCallId)
                navController.navigate(Routes.callRoute(launchCallId, autoAccept = launchAutoAccept)) {
                    launchSingleTop = true
                }
                onConsumeLaunchTarget()
            }
            launchChatId.isNotBlank() -> {
                navController.navigate(Routes.chatRoute(launchChatId, launchMessageId)) {
                    launchSingleTop = true
                }
                onConsumeLaunchTarget()
            }
            launchQrUsername.isNotBlank() -> {
                resolveAndOpenQrUsername(launchQrUsername)
                onConsumeLaunchTarget()
            }
        }
    }

    MainShellBackgroundSideEffects(
        app = app,
        currentUserId = currentUserId,
        themePreferencesRepository = themePreferencesRepository,
        authRepository = authRepository,
        chatRepository = chatRepository,
        homeVm = homeVm,
        settingsVm = settingsVm,
        navController = navController,
    )

    Box(modifier = Modifier.fillMaxSize()) {
        @OptIn(ExperimentalSharedTransitionApi::class)
        SharedTransitionLayout {
            CompositionLocalProvider(LocalWesalSharedTransitionScope provides this@SharedTransitionLayout) {
                NavHost(
                    navController = navController,
                    startDestination = Routes.HOME,
                    enterTransition = WesalMotion.screenEnter,
                    exitTransition = WesalMotion.screenExit,
                    popEnterTransition = WesalMotion.screenPopEnter,
                    popExitTransition = WesalMotion.screenPopExit,
                ) {
        composable(Routes.HOME) {
            CompositionLocalProvider(LocalWesalAnimatedVisibilityScope provides this) {
            HomeTabsShell(
                homeViewModel = homeVm,
                statusViewModel = statusVm,
                callsViewModel = callsVm,
                settingsViewModel = settingsVm,
                authRepository = authRepository,
                onOpenChat = { chatId ->
                    if (chatId.isNotBlank()) navController.navigate(Routes.chatRoute(chatId))
                },
                onOpenRealtimeChat = { chatId ->
                    if (chatId.isNotBlank()) navController.navigate(Routes.realtimeChatRoute(chatId))
                },
                onOpenContacts = {
                    navController.navigate(Routes.CONTACTS)
                },
                onOpenCall = { callId ->
                    if (callId.isNotBlank()) navController.navigate(Routes.callRoute(callId, autoAccept = false))
                },
                onAcceptCall = { callId ->
                    if (callId.isNotBlank()) navController.navigate(Routes.callRoute(callId, autoAccept = true))
                },
                onOpenContactInfo = { peerId ->
                    if (peerId.isNotBlank()) navController.navigate(Routes.contactInfoRoute(peerId))
                },
                onOpenGlobalSearch = {
                    navController.navigate(Routes.GLOBAL_SEARCH)
                },
                onOpenBookmarks = {
                    navController.navigate(Routes.BOOKMARKS)
                },
                onOpenNotifications = {
                    navController.navigate(Routes.NOTIFICATIONS)
                },
                onOpenStoryArchive = {
                    navController.navigate(Routes.STORY_ARCHIVE)
                },
                onOpenAccountBackup = {
                    navController.navigate(Routes.ACCOUNT_BACKUP)
                },
                onOpenPrivacySecurity = {
                    navController.navigate(Routes.PRIVACY_SECURITY)
                },
                onOpenStorageData = {
                    navController.navigate(Routes.STORAGE_DATA)
                },
                onOpenAboutLanguage = {
                    navController.navigate(Routes.ABOUT_LANGUAGE)
                },
                onOpenQrIdentity = {
                    navController.navigate(Routes.QR_IDENTITY)
                },
                onOpenQrScanner = {
                    navController.navigate(Routes.QR_SCANNER)
                },
                onOpenUserProfile = {
                    navController.navigate(Routes.USER_PROFILE)
                },
                sharedVoiceManager = sharedVoiceManager,
                externalSelectedTab = requestedHomeTab,
                onExternalTabConsumed = { requestedHomeTab = it },
                externalCreateGroupTrigger = homeCreateGroupTrigger,
                onCreateGroupTriggerConsumed = { homeCreateGroupTrigger = 0 },
                externalOpenChannelsTrigger = homeOpenChannelsTrigger,
                onOpenChannelsTriggerConsumed = { homeOpenChannelsTrigger = 0 },
            )
            }
        }

        composable(Routes.CONTACTS) {
            ContactsScreen(
                viewModel = homeVm,
                onBack = { navController.popBackStack() },
                onOpenChat = { chatId ->
                    if (chatId.isNotBlank()) {
                        navController.navigate(Routes.chatRoute(chatId)) {
                            popUpTo(Routes.HOME)
                        }
                    }
                },
                onOpenContactInfo = { peerId ->
                    if (peerId.isNotBlank()) navController.navigate(Routes.contactInfoRoute(peerId))
                },
                onOpenNewGroup = {
                    requestedHomeTab = 3
                    homeCreateGroupTrigger++
                    navController.popBackStack()
                },
                onOpenChannels = {
                    requestedHomeTab = 0
                    homeOpenChannelsTrigger++
                    navController.popBackStack()
                },
                onOpenQrIdentity = {
                    navController.navigate(Routes.QR_IDENTITY)
                },
                onOpenQrScanner = {
                    navController.navigate(Routes.QR_SCANNER)
                },
            )
        }

        composable(
            route = Routes.CHAT,
            arguments = listOf(
                navArgument("chatId") { type = NavType.StringType },
                navArgument("focusMessageId") {
                    type = NavType.StringType
                    defaultValue = ""
                },
            ),
        ) { backStackEntry ->
            val chatId = backStackEntry.arguments?.getString("chatId").orEmpty()
            val focusMessageId = backStackEntry.arguments?.getString("focusMessageId").orEmpty()
            val chatRoomVm: ChatRoomViewModel = viewModel(
                key = "chat_${currentUserId}_$chatId",
                factory = viewModelFactory {
                    initializer {
                        ChatRoomViewModel(
                            chatRepository = chatRepository,
                            authRepository = authRepository,
                            callRepository = callRepository,
                            chatId = chatId,
                            currentUserId = currentUserId,
                            themePreferencesRepository = themePreferencesRepository,
                            appContext = app,
                        )
                    }
                },
            )
            CompositionLocalProvider(LocalWesalAnimatedVisibilityScope provides this) {
                ChatRoomScreen(
                    viewModel = chatRoomVm,
                    focusMessageId = focusMessageId,
                    onBack = { navController.popBackStack() },
                    onStartCall = { callId -> if (callId.isNotBlank()) navController.navigate(Routes.callRoute(callId)) },
                    onOpenContactInfo = { peerId -> if (peerId.isNotBlank()) navController.navigate(Routes.contactInfoRoute(peerId, chatId)) },
                    onOpenGroupInfo = { id -> if (id.isNotBlank()) navController.navigate(Routes.groupInfoRoute(id)) },
                    sharedVoiceManager = sharedVoiceManager,
                )
            }
        }

        composable(
            route = Routes.REALTIME_CHAT,
            arguments = listOf(
                navArgument("chatId") { type = NavType.StringType },
            ),
        ) { backStackEntry ->
            val chatId = backStackEntry.arguments?.getString("chatId").orEmpty()
            val chatVm: ChatViewModel = viewModel(
                key = "realtime_chat_${currentUserId}_$chatId",
                factory = viewModelFactory {
                    initializer {
                        ChatViewModel(
                            chatRepository = chatRepository,
                            authRepository = authRepository,
                            chatId = chatId,
                            currentUserId = currentUserId,
                            appContext = app,
                        )
                    }
                },
            )
            ChatScreen(
                viewModel = chatVm,
                onBack = { navController.popBackStack() },
                onOpenContactInfo = { peerId -> if (peerId.isNotBlank()) navController.navigate(Routes.contactInfoRoute(peerId, chatId)) },
                onOpenGroupInfo = { id -> if (id.isNotBlank()) navController.navigate(Routes.groupInfoRoute(id)) },
            )
        }

        composable(
            route = Routes.CONTACT_INFO,
            arguments = listOf(
                navArgument("peerId") { type = NavType.StringType },
                navArgument("chatId") {
                    type = NavType.StringType
                    defaultValue = ""
                },
            ),
        ) { backStackEntry ->
            val peerId = backStackEntry.arguments?.getString("peerId").orEmpty()
            val chatId = backStackEntry.arguments?.getString("chatId").orEmpty()
            val contactProfileVm: ContactProfileViewModel = viewModel(
                key = "contact_${currentUserId}_${peerId}_$chatId",
                factory = viewModelFactory {
                    initializer {
                        ContactProfileViewModel(
                            chatRepository = chatRepository,
                            authRepository = authRepository,
                            statusRepository = statusRepository,
                            callRepository = callRepository,
                            peerId = peerId,
                            initialChatId = chatId,
                            currentUserId = currentUserId,
                        )
                    }
                },
            )
            CompositionLocalProvider(LocalWesalAnimatedVisibilityScope provides this) {
                ContactProfileScreen(
                    viewModel = contactProfileVm,
                    onBack = { navController.popBackStack() },
                    onStartCall = { callId -> if (callId.isNotBlank()) navController.navigate(Routes.callRoute(callId)) },
                    onOpenChat = { nextChatId -> if (nextChatId.isNotBlank()) navController.navigate(Routes.chatRoute(nextChatId)) },
                    sharedVoiceManager = sharedVoiceManager,
                )
            }
        }

        composable(
            route = Routes.GROUP_INFO,
            arguments = listOf(navArgument("chatId") { type = NavType.StringType }),
        ) { backStackEntry ->
            val chatId = backStackEntry.arguments?.getString("chatId").orEmpty()
            val chatRoomVm: ChatRoomViewModel = viewModel(
                key = "chat_${currentUserId}_$chatId",
                factory = viewModelFactory {
                    initializer {
                        ChatRoomViewModel(
                            chatRepository = chatRepository,
                            authRepository = authRepository,
                            callRepository = callRepository,
                            chatId = chatId,
                            currentUserId = currentUserId,
                            themePreferencesRepository = themePreferencesRepository,
                            appContext = app,
                        )
                    }
                },
            )
            GroupInfoScreen(
                viewModel = chatRoomVm,
                onBack = { navController.popBackStack() },
                onOpenChat = { nextChatId -> if (nextChatId.isNotBlank()) navController.navigate(Routes.chatRoute(nextChatId)) },
                onOpenContactInfo = { peerId -> if (peerId.isNotBlank()) navController.navigate(Routes.contactInfoRoute(peerId, chatId)) },
                sharedVoiceManager = sharedVoiceManager,
            )
        }

        composable(
            route = Routes.CALL,
            arguments = listOf(
                navArgument("callId") { type = NavType.StringType },
                navArgument("autoAccept") {
                    type = NavType.BoolType
                    defaultValue = false
                },
            ),
        ) { backStackEntry ->
            val callId = backStackEntry.arguments?.getString("callId").orEmpty()
            val autoAccept = backStackEntry.arguments?.getBoolean("autoAccept") ?: false
            val callVm: ActiveCallViewModel = viewModel(
                key = "call_${currentUserId}_$callId",
                factory = viewModelFactory {
                    initializer {
                        val appCtx = checkNotNull(this[APPLICATION_KEY])
                        ActiveCallViewModel(
                            appContext = appCtx,
                            callRepository = callRepository,
                            callId = callId,
                            currentUserId = currentUserId,
                            chatRepository = chatRepository,
                        )
                    }
                },
            )
            DisposableEffect(Unit) {
                onDispose { onSetVideoCallPipEligible(false) }
            }
            ActiveCallScreen(
                viewModel = callVm,
                autoAccept = autoAccept,
                isInPipMode = isInPipMode,
                onSetVideoCallPipEligible = onSetVideoCallPipEligible,
                onRequestEnterPip = onRequestEnterPip,
                onCallFinished = {
                    onSetVideoCallPipEligible(false)
                    WesalNotificationHelper.cancelCallNotification(context, callId)
                    if (navController.currentBackStackEntry?.destination?.route == Routes.CALL) {
                        navController.popBackStack()
                    }
                },
            )
        }

        composable(Routes.GLOBAL_SEARCH) {
            val searchVm: GlobalSearchViewModel = viewModel(
                key = "search_$currentUserId",
                factory = viewModelFactory {
                    initializer {
                        GlobalSearchViewModel(
                            chatRepository = chatRepository,
                            currentUserId = currentUserId,
                            authRepository = authRepository,
                        )
                    }
                },
            )
            val directoryMap by homeVm.directoryMap.collectAsStateWithLifecycle()
            val currentUserProfile by homeVm.currentUserProfile.collectAsStateWithLifecycle()
            val acceptedContacts by homeVm.acceptedContacts.collectAsStateWithLifecycle()
            val incomingRequests by homeVm.incomingContactRequests.collectAsStateWithLifecycle()
            val outgoingRequests by homeVm.outgoingContactRequests.collectAsStateWithLifecycle()
            val combinedSavedIds = remember(acceptedContacts, currentUserProfile?.savedContactIds) {
                (acceptedContacts.map { it.uid } + (currentUserProfile?.savedContactIds ?: emptyList())).toSet()
            }
            GlobalSearchScreen(
                viewModel = searchVm,
                directoryMap = directoryMap,
                savedContactIds = combinedSavedIds,
                onBack = { navController.popBackStack() },
                onOpenChat = { chatId, focusMsgId ->
                    if (chatId.isNotBlank()) navController.navigate(Routes.chatRoute(chatId, focusMsgId))
                },
                onOpenContactInfo = { peerId ->
                    if (peerId.isNotBlank()) navController.navigate(Routes.contactInfoRoute(peerId))
                },
                onStartDirectChat = { peer ->
                    homeVm.startDirectChat(peer) { chatId ->
                        if (chatId.isNotBlank()) navController.navigate(Routes.chatRoute(chatId))
                    }
                },
                onToggleSaveContact = { peer ->
                    val incoming = incomingRequests.firstOrNull { it.fromUid == peer.uid }
                    val outgoing = outgoingRequests.firstOrNull { it.toUid == peer.uid }
                    when {
                        peer.uid in combinedSavedIds -> {
                            if (acceptedContacts.any { it.uid == peer.uid }) {
                                homeVm.removeContact(peer.uid)
                            } else {
                                homeVm.toggleSavedContact(peer.uid)
                            }
                        }
                        incoming != null -> homeVm.acceptContactRequest(incoming)
                        outgoing != null -> homeVm.cancelContactRequest(outgoing.id)
                        else -> homeVm.sendContactRequest(peer)
                    }
                },
                onSubscribeChannel = { channel ->
                    homeVm.subscribeToChannel(channel) { chatId ->
                        if (chatId.isNotBlank()) navController.navigate(Routes.chatRoute(chatId))
                    }
                },
            )
        }

        composable(Routes.BOOKMARKS) {
            val bookmarksAndNotificationsVm: BookmarksAndNotificationsViewModel = viewModel(
                viewModelStoreOwner = sessionViewModelStoreOwner,
                key = "bookmarks_notifs_$currentUserId",
                factory = viewModelFactory {
                    initializer {
                        BookmarksAndNotificationsViewModel(
                            authRepository = authRepository,
                            chatRepository = chatRepository,
                            callRepository = callRepository,
                            statusRepository = statusRepository,
                            themePreferencesRepository = themePreferencesRepository,
                            currentUserId = currentUserId,
                        )
                    }
                },
            )
            StarredMessagesScreen(
                viewModel = bookmarksAndNotificationsVm,
                onBack = { navController.popBackStack() },
                onOpenMessage = { chatId, messageId ->
                    if (chatId.isNotBlank()) navController.navigate(Routes.chatRoute(chatId, messageId))
                },
            )
        }

        composable(Routes.NOTIFICATIONS) {
            val bookmarksAndNotificationsVm: BookmarksAndNotificationsViewModel = viewModel(
                viewModelStoreOwner = sessionViewModelStoreOwner,
                key = "bookmarks_notifs_$currentUserId",
                factory = viewModelFactory {
                    initializer {
                        BookmarksAndNotificationsViewModel(
                            authRepository = authRepository,
                            chatRepository = chatRepository,
                            callRepository = callRepository,
                            statusRepository = statusRepository,
                            themePreferencesRepository = themePreferencesRepository,
                            currentUserId = currentUserId,
                        )
                    }
                },
            )
            val directoryMap by homeVm.directoryMap.collectAsStateWithLifecycle()
            NotificationsCenterScreen(
                viewModel = bookmarksAndNotificationsVm,
                directoryMap = directoryMap,
                onBack = { navController.popBackStack() },
                onOpenChat = { chatId, messageId ->
                    if (chatId.isNotBlank()) navController.navigate(Routes.chatRoute(chatId, messageId))
                },
                onOpenContact = { peerId ->
                    if (peerId.isNotBlank()) navController.navigate(Routes.contactInfoRoute(peerId))
                },
            )
        }

        composable(Routes.STORY_ARCHIVE) {
            StoryArchiveScreen(
                viewModel = statusVm,
                onBack = { navController.popBackStack() },
                onShowMessage = { msg ->
                    Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                },
            )
        }

        composable(Routes.ACCOUNT_BACKUP) {
            AccountAndBackupScreen(
                viewModel = settingsVm,
                authRepository = authRepository,
                onBack = { navController.popBackStack() },
                onShowMessage = { msg ->
                    Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                },
            )
        }

        composable(Routes.PRIVACY_SECURITY) {
            PrivacySecurityScreen(
                viewModel = settingsVm,
                onBack = { navController.popBackStack() },
                onShowMessage = { msg ->
                    Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                },
            )
        }

        composable(Routes.STORAGE_DATA) {
            StorageAndDataScreen(
                viewModel = settingsVm,
                onBack = { navController.popBackStack() },
                onShowMessage = { msg ->
                    Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                },
            )
        }

        composable(Routes.ABOUT_LANGUAGE) {
            AboutAndLanguageScreen(
                onBack = { navController.popBackStack() },
            )
        }

        composable(Routes.QR_IDENTITY) {
            val currentUserProfile by homeVm.currentUserProfile.collectAsStateWithLifecycle()
            QrIdentityScreen(
                currentUser = currentUserProfile,
                onBack = { navController.popBackStack() },
                onOpenScanner = { navController.navigate(Routes.QR_SCANNER) },
                onDecodedUsername = { username ->
                    navController.popBackStack()
                    resolveAndOpenQrUsername(username)
                },
            )
        }

        composable(Routes.QR_SCANNER) {
            QrScannerScreen(
                onBack = { navController.popBackStack() },
                onScannedUsername = { username ->
                    navController.popBackStack()
                    resolveAndOpenQrUsername(username)
                },
            )
        }

        composable(Routes.USER_PROFILE) {
            val userProfileVm: UserProfileViewModel = viewModel(
                key = "user_profile_$currentUserId",
                factory = viewModelFactory {
                    initializer {
                        UserProfileViewModel(
                            authRepository = authRepository,
                            currentUserId = currentUserId,
                            appContext = app,
                        )
                    }
                },
            )
            UserProfileScreen(
                viewModel = userProfileVm,
                onBack = { navController.popBackStack() },
                onShowMessage = { msg ->
                    Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                },
            )
        }
            }
            }
        }

        IncomingCallOverlayHost(
            homeVm = homeVm,
            navController = navController,
            modifier = Modifier
                .align(Alignment.TopCenter)
                .statusBarsPadding(),
        )
    }
    }
}

@Composable
private fun MainShellBackgroundSideEffects(
    app: Application,
    currentUserId: String,
    themePreferencesRepository: ThemePreferencesRepository,
    authRepository: AuthRepository,
    chatRepository: ChatRepository,
    homeVm: HomeViewModel,
    settingsVm: SettingsViewModel,
    navController: androidx.navigation.NavHostController,
) {
    val context = LocalContext.current
    val currentBackStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = currentBackStackEntry?.destination?.route
    LaunchedEffect(currentRoute) {
        val routeLabel = currentRoute ?: return@LaunchedEffect
        WesalCrashlytics.setCustomKey("current_route", routeLabel)
        WesalCrashlytics.logBreadcrumb("nav -> $routeLabel")
    }

    val notificationsEnabled by themePreferencesRepository.notificationsEnabledFlow.collectAsStateWithLifecycle(initialValue = true)
    val callAlertsEnabled by themePreferencesRepository.callAlertsEnabledFlow.collectAsStateWithLifecycle(initialValue = true)
    val notificationTone by themePreferencesRepository.notificationToneFlow.collectAsStateWithLifecycle(initialValue = NotificationTonePreset.SYSTEM_DEFAULT)
    val directoryMap by homeVm.directoryMap.collectAsStateWithLifecycle()
    val allChats by homeVm.allChats.collectAsStateWithLifecycle()
    val incomingCall by homeVm.incomingRingingCall.collectAsStateWithLifecycle()
    val currentUserProfile by homeVm.currentUserProfile.collectAsStateWithLifecycle()

    var requestedNotificationPermission by rememberSaveable(currentUserId) { mutableStateOf(false) }
    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) {}

    val lifecycleOwner = LocalLifecycleOwner.current
    val presenceScope = rememberCoroutineScope()
    DisposableEffect(lifecycleOwner, currentUserId, authRepository) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START -> {
                    presenceScope.launch { authRepository.updateOnlinePresence(true) }
                }
                Lifecycle.Event.ON_STOP -> {
                    presenceScope.launch { authRepository.updateOnlinePresence(false) }
                }
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    LaunchedEffect(Unit) {
        withContext(Dispatchers.IO) {
            WesalNotificationHelper.ensureChannels(app)
        }
    }

    val autoBackupEnabled by themePreferencesRepository.autoBackupEnabledFlow.collectAsStateWithLifecycle(initialValue = true)
    LaunchedEffect(app, currentUserId, autoBackupEnabled) {
        withContext(Dispatchers.IO) {
            CloudBackupScheduler.syncAutoBackupSchedule(app, autoBackupEnabled, currentUserId)
            if (autoBackupEnabled) {
                CloudBackupScheduler.triggerAutoBackupIfDue(app, themePreferencesRepository)
            }
        }
    }

    val currentSessionId by settingsVm.currentSessionId.collectAsStateWithLifecycle()
    val signOutCredentialManagerLazy = remember(context) { lazy { CredentialManager.create(context) } }
    LaunchedEffect(currentUserId, currentSessionId, authRepository) {
        if (currentSessionId.isNotBlank()) {
            authRepository.observeSessionRevoked(currentUserId, currentSessionId).collect { revoked ->
                if (revoked) {
                    settingsVm.signOut(signOutCredentialManagerLazy.value)
                }
            }
        }
    }

    LaunchedEffect(notificationsEnabled) {
        if (
            notificationsEnabled &&
            !requestedNotificationPermission &&
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            !WesalNotificationHelper.hasNotificationPermission(context)
        ) {
            delay(1400L)
            if (lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) {
                requestedNotificationPermission = true
                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    }

    val isOnline by remember(app) {
        NetworkConnectivityObserver.observeOnlineStatus(app)
    }.collectAsStateWithLifecycle()
    var wasOffline by remember(currentUserId) { mutableStateOf(false) }

    LaunchedEffect(isOnline, currentUserId, chatRepository, authRepository, app) {
        if (!isOnline) {
            wasOffline = true
        } else if (wasOffline) {
            wasOffline = false
            val senderName = currentUserProfile?.displayName?.ifBlank { "مستخدم وصال" } ?: "مستخدم وصال"
            launch(Dispatchers.IO) {
                MessageOutboxScheduler.enqueueFlush(app)
                runCatching { chatRepository.processPendingOutbox(senderName) }
            }
            launch(Dispatchers.IO) {
                runCatching { authRepository.updateOnlinePresence(true) }
            }
            launch(Dispatchers.IO) {
                runCatching { chatRepository.dispatchDueScheduledMessages(allChats, senderName) }
            }
        }
    }

    val latestChatsState by rememberUpdatedState(allChats)
    val latestDisplayName by rememberUpdatedState(currentUserProfile?.displayName)
    LaunchedEffect(currentUserId, chatRepository, app) {
        chatRepository.observeScheduledMessages(currentUserId)
            .catch { err ->
                if (err is CancellationException) throw err
                WesalCrashlytics.logWarning(
                    domain = ErrorDomain.SYSTEM,
                    stage = "main_shell_scheduled_observer",
                    message = "Scheduled messages listener failed",
                    throwable = err,
                )
                emit(emptyList())
            }
            .collectLatest { scheduledList ->
                withContext(Dispatchers.IO) {
                    ScheduledMessageScheduler.syncPending(app, scheduledList)
                }
                val pending = scheduledList.filter { it.status == "PENDING" }
                if (pending.isEmpty()) return@collectLatest
                val earliestAt = pending.minOf { it.scheduledForMillis }
                val waitMs = (earliestAt - System.currentTimeMillis()).coerceAtLeast(0L)
                if (waitMs > 0L) {
                    delay(waitMs)
                }
                val senderName = latestDisplayName?.ifBlank { "مستخدم وصال" } ?: "مستخدم وصال"
                val chatsSnapshot = latestChatsState
                withContext(Dispatchers.IO) {
                    runCatching {
                        chatRepository.dispatchDueScheduledMessages(chatsSnapshot, senderName)
                    }
                }
            }
    }

    LaunchedEffect(currentUserId, chatRepository, app) {
        chatRepository.observePendingOutboxMessages(currentUserId)
            .catch { err ->
                if (err is CancellationException) throw err
                WesalCrashlytics.logWarning(
                    domain = ErrorDomain.SYSTEM,
                    stage = "main_shell_outbox_observer",
                    message = "Pending outbox listener failed",
                    throwable = err,
                )
                emit(emptyList())
            }
            .collect { pendingOutbox ->
                withContext(Dispatchers.IO) {
                    MessageOutboxScheduler.syncPending(app, pendingOutbox)
                }
            }
    }

    var lastNotifiedCallId by remember(currentUserId) { mutableStateOf("") }
    LaunchedEffect(currentUserId, incomingCall?.id, notificationsEnabled, callAlertsEnabled, currentRoute) {
        val ringing = incomingCall
        if (ringing == null || currentRoute == Routes.CALL) {
            if (lastNotifiedCallId.isNotBlank()) {
                WesalNotificationHelper.cancelCallNotification(context, lastNotifiedCallId)
                if (ringing == null) lastNotifiedCallId = ""
            }
            return@LaunchedEffect
        }
        val isOneToOneCall = !ringing.groupCall
        val isBackgrounded = !lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)
        if (isOneToOneCall && isBackgrounded && ringing.id != lastNotifiedCallId && notificationsEnabled && callAlertsEnabled) {
            lastNotifiedCallId = ringing.id
            val callerName = directoryMap[ringing.callerId]?.displayName?.takeIf { it.isNotBlank() }
                ?: ringing.callerName
            WesalNotificationHelper.showIncomingCallNotification(
                context = context,
                callerName = callerName,
                isVideo = ringing.resolvedCallType() == CallType.VIDEO,
                callId = ringing.id,
            )
        }
    }

    var unreadSeeded by remember(currentUserId) { mutableStateOf(false) }
    val lastNotifiedChatMillis = remember(currentUserId) { mutableStateMapOf<String, Long>() }
    LaunchedEffect(allChats, notificationsEnabled, currentBackStackEntry) {
        if (!unreadSeeded) {
            if (allChats.isNotEmpty()) {
                allChats.forEach { chat ->
                    val ts = (chat.lastMessageAt ?: chat.updatedAt)?.toDate()?.time ?: 0L
                    lastNotifiedChatMillis[chat.id] = ts
                }
                unreadSeeded = true
            }
            return@LaunchedEffect
        }
        if (!notificationsEnabled) return@LaunchedEffect

        val activeChatId = currentBackStackEntry?.arguments?.getString("chatId").orEmpty()
        val mutedIds = currentUserProfile?.mutedChatIds?.toSet() ?: emptySet()
        val blockedIds = currentUserProfile?.blockedUserIds?.toSet() ?: emptySet()

        allChats.forEach { chat ->
            val ts = (chat.lastMessageAt ?: chat.updatedAt)?.toDate()?.time ?: 0L
            val prevTs = lastNotifiedChatMillis[chat.id] ?: 0L
            val unread = chat.unreadCountFor(currentUserId)
            val peerId = chat.peerId(currentUserId)
            if (
                ts > prevTs &&
                unread > 0 &&
                chat.lastMessageSenderId.isNotBlank() &&
                chat.lastMessageSenderId != currentUserId &&
                chat.id != activeChatId &&
                chat.id !in mutedIds &&
                (peerId == null || peerId !in blockedIds)
            ) {
                lastNotifiedChatMillis[chat.id] = ts
                WesalNotificationHelper.showMessageNotification(
                    context = context,
                    title = chat.displayTitle(currentUserId, directoryMap),
                    body = chat.lastMessageText.ifBlank { "رسالة جديدة" },
                    chatId = chat.id,
                    tonePreset = notificationTone,
                )
            } else if (ts > prevTs) {
                lastNotifiedChatMillis[chat.id] = ts
            }
        }
    }
}

@Composable
private fun IncomingCallOverlayHost(
    homeVm: HomeViewModel,
    navController: androidx.navigation.NavHostController,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val incomingCall by homeVm.incomingRingingCall.collectAsStateWithLifecycle()
    val currentBackStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = currentBackStackEntry?.destination?.route

    var pendingAcceptCallId by remember { mutableStateOf<String?>(null) }
    val incomingCallMicLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { granted ->
        val pendingId = pendingAcceptCallId
        pendingAcceptCallId = null
        if (granted && !pendingId.isNullOrBlank()) {
            homeVm.acceptIncomingCall(pendingId) { acceptedId ->
                if (acceptedId.isNotBlank()) {
                    navController.navigate(Routes.callRoute(acceptedId, autoAccept = true))
                }
            }
        } else if (!granted) {
            Toast.makeText(
                context,
                "يرجى منح صلاحية الميكروفون للرد على المكالمة الصوتية",
                Toast.LENGTH_SHORT,
            ).show()
        }
    }

    val activeIncomingCall = incomingCall?.takeIf { !it.groupCall }
    AnimatedVisibility(
        visible = activeIncomingCall != null && currentRoute != Routes.CALL,
        modifier = modifier,
    ) {
        val ringing = activeIncomingCall
        if (ringing != null) {
            IncomingCallGlassBanner(
                call = ringing,
                onAccept = {
                    WesalNotificationHelper.cancelCallNotification(context, ringing.id)
                    val hasMic = ContextCompat.checkSelfPermission(
                        context,
                        Manifest.permission.RECORD_AUDIO,
                    ) == PackageManager.PERMISSION_GRANTED
                    if (hasMic) {
                        homeVm.acceptIncomingCall(ringing.id) { callId ->
                            if (callId.isNotBlank()) {
                                navController.navigate(Routes.callRoute(callId, autoAccept = true))
                            }
                        }
                    } else {
                        pendingAcceptCallId = ringing.id
                        incomingCallMicLauncher.launch(Manifest.permission.RECORD_AUDIO)
                    }
                },
                onDecline = {
                    WesalNotificationHelper.cancelCallNotification(context, ringing.id)
                    homeVm.declineIncomingCall(ringing.id)
                },
            )
        }
    }
}

@Composable
internal fun HomeTabsShell(
    homeViewModel: HomeViewModel,
    statusViewModel: StatusViewModel,
    callsViewModel: CallsViewModel? = null,
    settingsViewModel: SettingsViewModel,
    authRepository: AuthRepository,
    onOpenChat: (String) -> Unit,
    onOpenRealtimeChat: (String) -> Unit = {},
    onOpenContacts: () -> Unit,
    onOpenCall: (String) -> Unit = {},
    @Suppress("UNUSED_PARAMETER") onAcceptCall: (String) -> Unit = {},
    onOpenContactInfo: (String) -> Unit,
    onOpenGlobalSearch: () -> Unit,
    onOpenBookmarks: () -> Unit,
    onOpenNotifications: () -> Unit,
    onOpenStoryArchive: () -> Unit,
    onOpenAccountBackup: () -> Unit,
    onOpenPrivacySecurity: () -> Unit,
    onOpenStorageData: () -> Unit,
    onOpenAboutLanguage: () -> Unit,
    onOpenQrIdentity: () -> Unit = {},
    onOpenQrScanner: () -> Unit = {},
    onOpenUserProfile: () -> Unit = {},
    sharedVoiceManager: VoiceNoteManager? = null,
    externalSelectedTab: Int = 0,
    onExternalTabConsumed: (Int) -> Unit = {},
    externalCreateGroupTrigger: Int = 0,
    onCreateGroupTriggerConsumed: () -> Unit = {},
    externalOpenChannelsTrigger: Int = 0,
    onOpenChannelsTriggerConsumed: () -> Unit = {},
) {
    val tabs = remember {
        listOf(
            BottomTab(R.string.tab_chats, WesalModernIcons.ChatsFilled, WesalModernIcons.ChatsOutline, "tab_chats"),
            BottomTab(R.string.tab_status, WesalModernIcons.StoriesFilled, WesalModernIcons.StoriesOutline, "tab_status"),
            BottomTab(R.string.tab_calls, WesalModernIcons.CallsFilled, WesalModernIcons.CallsOutline, "tab_calls"),
            BottomTab(R.string.tab_communities, WesalModernIcons.CommunitiesFilled, WesalModernIcons.CommunitiesOutline, "tab_communities"),
            BottomTab(R.string.tab_settings, WesalModernIcons.SettingsFilled, WesalModernIcons.SettingsOutline, "tab_settings"),
        )
    }
    var selectedTabIndex by rememberSaveable(homeViewModel.currentUserId) { mutableIntStateOf(0) }
    val pagerState = rememberPagerState(initialPage = selectedTabIndex.coerceIn(0, tabs.lastIndex)) { tabs.size }
    var newChatTrigger by remember { mutableIntStateOf(0) }
    var openFoldersTrigger by remember { mutableIntStateOf(0) }
    var openChannelsTrigger by remember { mutableIntStateOf(0) }
    var photoStatusTrigger by remember { mutableIntStateOf(0) }
    var newCallTrigger by remember { mutableIntStateOf(0) }
    var createCommunityTrigger by remember { mutableIntStateOf(0) }
    var joinInviteTrigger by remember { mutableIntStateOf(0) }
    var communitiesSearchTrigger by remember { mutableIntStateOf(0) }

    LaunchedEffect(externalSelectedTab, externalCreateGroupTrigger, externalOpenChannelsTrigger) {
        if (externalCreateGroupTrigger > 0) {
            selectedTabIndex = 3
            createCommunityTrigger++
            onExternalTabConsumed(3)
            onCreateGroupTriggerConsumed()
        } else if (externalOpenChannelsTrigger > 0) {
            selectedTabIndex = 0
            openChannelsTrigger++
            onExternalTabConsumed(0)
            onOpenChannelsTriggerConsumed()
        } else if (externalSelectedTab.coerceIn(0, tabs.lastIndex) != selectedTabIndex) {
            selectedTabIndex = externalSelectedTab.coerceIn(0, tabs.lastIndex)
        }
    }

    LaunchedEffect(selectedTabIndex) {
        val target = selectedTabIndex.coerceIn(0, tabs.lastIndex)
        if (pagerState.currentPage != target && !pagerState.isScrollInProgress) {
            pagerState.animateScrollToPage(target, animationSpec = WesalMotion.snappySpring())
        }
    }
    LaunchedEffect(pagerState.settledPage) {
        if (selectedTabIndex != pagerState.settledPage) {
            selectedTabIndex = pagerState.settledPage
            onExternalTabConsumed(pagerState.settledPage)
        }
    }

    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val allChats by homeViewModel.allChats.collectAsStateWithLifecycle()
    val missedCallsCount by (callsViewModel?.missedCallsCount ?: remember { kotlinx.coroutines.flow.MutableStateFlow(0) }).collectAsStateWithLifecycle()
    val tokens = WesalThemeTokens.colors

    val totalUnread = remember(allChats) {
        allChats.sumOf { it.unreadCountFor(homeViewModel.currentUserId) }
    }
    val followedChannels = remember(allChats) {
        allChats.filter { it.resolvedType() == ChatType.CHANNEL }
    }

    val showMessage: (String) -> Unit = remember {
        { msg ->
            scope.launch { snackbarHostState.showSnackbar(msg) }
        }
    }

    LaunchedEffect(Unit) {
        homeViewModel.events.collect { msg ->
            snackbarHostState.showSnackbar(msg)
        }
    }

    WesalSkyProvider(modifier = Modifier.fillMaxSize()) {
        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val adaptiveSpec = remember(maxWidth, maxHeight) {
                computeWesalAdaptiveSpec(maxWidth, maxHeight)
            }
            val useRail = adaptiveSpec.useNavigationRail

            val chatsTabLabel = stringResource(tabs[0].titleRes)
            val statusTabLabel = stringResource(tabs[1].titleRes)
            val callsTabLabel = stringResource(tabs[2].titleRes)
            val communitiesTabLabel = stringResource(tabs[3].titleRes)
            val settingsTabLabel = stringResource(tabs[4].titleRes)
            val dockItems = remember(totalUnread, missedCallsCount, chatsTabLabel, statusTabLabel, callsTabLabel, communitiesTabLabel, settingsTabLabel) {
                val labels = listOf(chatsTabLabel, statusTabLabel, callsTabLabel, communitiesTabLabel, settingsTabLabel)
                tabs.mapIndexed { index, tab ->
                    DockTabItem(
                        title = labels[index],
                        selectedIcon = tab.selectedIcon,
                        unselectedIcon = tab.unselectedIcon,
                        badgeCount = when (index) {
                            0 -> totalUnread
                            2 -> missedCallsCount
                            else -> 0
                        },
                        testTag = tab.testTag,
                    )
                }
            }

            WesalSkySourceContainer(modifier = Modifier.fillMaxSize()) {
                AuroraGlassBackground {}
            }

            Row(modifier = Modifier.fillMaxSize()) {
                if (useRail) {
                    Row(modifier = Modifier.fillMaxHeight()) {
                        NavigationRail(
                            containerColor = tokens.surfaceBase,
                            modifier = Modifier
                                .fillMaxHeight()
                                .windowInsetsPadding(
                                    WindowInsets.safeDrawing.only(
                                        WindowInsetsSides.Start + WindowInsetsSides.Vertical
                                    )
                                ),
                        ) {
                            Spacer(modifier = Modifier.weight(0.1f))
                            tabs.forEachIndexed { index, tab ->
                                val selected = selectedTabIndex == index
                                val railIconScale by animateFloatAsState(
                                    targetValue = if (selected) 1.08f else 1f,
                                    animationSpec = WesalMotion.tactileSpring(),
                                    label = "railIconScale",
                                )
                                NavigationRailItem(
                                    selected = selected,
                                    onClick = {
                                        selectedTabIndex = index
                                        onExternalTabConsumed(index)
                                    },
                                    icon = {
                                        Icon(
                                            imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                            contentDescription = stringResource(id = tab.titleRes),
                                            modifier = Modifier
                                                .size(22.dp)
                                                .graphicsLayer {
                                                    scaleX = railIconScale
                                                    scaleY = railIconScale
                                                },
                                        )
                                    },
                                    label = { Text(stringResource(id = tab.titleRes)) },
                                    colors = NavigationRailItemDefaults.colors(
                                        selectedIconColor = tokens.accentInk,
                                        selectedTextColor = tokens.accentInk,
                                        unselectedIconColor = tokens.inkSecondary,
                                        unselectedTextColor = tokens.inkSecondary,
                                        indicatorColor = tokens.accentSoft,
                                    ),
                                    modifier = Modifier.testTag(tab.testTag),
                                )
                            }
                            Spacer(modifier = Modifier.weight(1f))
                        }
                        Box(
                            modifier = Modifier
                                .fillMaxHeight()
                                .width(WesalDimens.HairlineWidth)
                                .background(tokens.borderSubtle),
                        )
                    }
                }

                Scaffold(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxSize()
                        .then(
                            if (useRail) {
                                Modifier.windowInsetsPadding(
                                    WindowInsets.safeDrawing.only(WindowInsetsSides.End)
                                )
                            } else {
                                Modifier
                            }
                        ),
                    snackbarHost = { SnackbarHost(snackbarHostState) },
                    containerColor = Color.Transparent,
                    contentColor = tokens.inkPrimary,
                    contentWindowInsets = WindowInsets(0, 0, 0, 0),
                    bottomBar = {
                        if (!useRail) {
                            Box(
                                modifier = Modifier.fillMaxWidth(),
                                contentAlignment = Alignment.Center,
                            ) {
                                FloatingGlassBottomDock(
                                    items = dockItems,
                                    selectedIndex = selectedTabIndex,
                                    onSelect = {
                                        selectedTabIndex = it
                                        onExternalTabConsumed(it)
                                    },
                                )
                            }
                        }
                    },
                    floatingActionButton = {
                        AnimatedContent(
                            targetState = selectedTabIndex,
                            transitionSpec = { WesalMotion.fabSwapTransition },
                            label = "shellFab",
                        ) { tab ->
                            val fabShape = RoundedCornerShape(WesalDimens.RadiusLg)
                            val fabInteraction = remember(tab) { MutableInteractionSource() }
                            val fabElevation = FloatingActionButtonDefaults.elevation(
                                defaultElevation = WesalDimens.ElevationMedium,
                                pressedElevation = WesalDimens.ElevationLow,
                            )
                            when (tab) {
                                0 -> FloatingActionButton(
                                    onClick = onOpenContacts,
                                    interactionSource = fabInteraction,
                                    elevation = fabElevation,
                                    containerColor = tokens.accentSolid,
                                    contentColor = tokens.onAccentSolid,
                                    shape = fabShape,
                                    modifier = Modifier
                                        .wesalPressScale(fabInteraction, pressedScale = WesalMotion.PressScaleCompact)
                                        .testTag("new_chat_fab"),
                                ) {
                                    Icon(
                                        imageVector = WesalModernIcons.NewCompose,
                                        contentDescription = stringResource(id = R.string.new_chat),
                                        modifier = Modifier.size(22.dp),
                                    )
                                }

                                1 -> FloatingActionButton(
                                    onClick = { photoStatusTrigger++ },
                                    interactionSource = fabInteraction,
                                    elevation = fabElevation,
                                    containerColor = tokens.accentSolid,
                                    contentColor = tokens.onAccentSolid,
                                    shape = fabShape,
                                    modifier = Modifier
                                        .wesalPressScale(fabInteraction, pressedScale = WesalMotion.PressScaleCompact)
                                        .testTag("add_photo_status_fab"),
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Edit,
                                        contentDescription = "إضافة حالة نصية",
                                        modifier = Modifier.size(22.dp),
                                    )
                                }

                                2 -> FloatingActionButton(
                                    onClick = { newCallTrigger++ },
                                    interactionSource = fabInteraction,
                                    elevation = fabElevation,
                                    containerColor = tokens.accentSolid,
                                    contentColor = tokens.onAccentSolid,
                                    shape = fabShape,
                                    modifier = Modifier
                                        .wesalPressScale(fabInteraction, pressedScale = WesalMotion.PressScaleCompact)
                                        .testTag("new_call_fab"),
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Call,
                                        contentDescription = "مكالمة جديدة",
                                        modifier = Modifier.size(22.dp),
                                    )
                                }

                                3 -> FloatingActionButton(
                                    onClick = { createCommunityTrigger++ },
                                    interactionSource = fabInteraction,
                                    elevation = fabElevation,
                                    containerColor = tokens.accentSolid,
                                    contentColor = tokens.onAccentSolid,
                                    shape = fabShape,
                                    modifier = Modifier
                                        .wesalPressScale(fabInteraction, pressedScale = WesalMotion.PressScaleCompact)
                                        .testTag("new_community_fab"),
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.GroupAdd,
                                        contentDescription = "مجموعة جديدة",
                                        modifier = Modifier.size(22.dp),
                                    )
                                }

                                else -> Spacer(modifier = Modifier.size(0.dp))
                            }
                        }
                    },
                ) { innerPadding ->
            val bottomPad = innerPadding.calculateBottomPadding()

                    val tabStateHolder = rememberSaveableStateHolder()

                    WesalSkySourceContainer(
                        modifier = Modifier.fillMaxSize(),
                    ) {
                        Box(modifier = Modifier.fillMaxSize()) {
                            HorizontalPager(
                                state = pagerState,
                                beyondViewportPageCount = 1,
                                modifier = Modifier.fillMaxSize(),
                            ) { activeTab ->
                                tabStateHolder.SaveableStateProvider(key = activeTab) {
                                    when (activeTab) {
                                    0 -> ChatsTabScreen(
                                        viewModel = homeViewModel,
                                        onOpenChat = onOpenChat,
                                        bottomPadding = bottomPad,
                                        newChatTrigger = newChatTrigger,
                                        onOpenGlobalSearch = onOpenGlobalSearch,
                                        openFoldersTrigger = openFoldersTrigger,
                                        openChannelsTrigger = openChannelsTrigger,
                                        onOpenContactInfo = onOpenContactInfo,
                                        onOpenContacts = onOpenContacts,
                                        onOpenBookmarks = onOpenBookmarks,
                                        onCreateGroupClick = {
                                            selectedTabIndex = 3
                                            createCommunityTrigger++
                                        },
                                        onOpenRealtimeChat = onOpenRealtimeChat,
                                    )
                                    1 -> StatusTabScreen(
                                        viewModel = statusViewModel,
                                        bottomPadding = bottomPad,
                                        addPhotoTrigger = photoStatusTrigger,
                                        onShowMessage = showMessage,
                                        onOpenArchive = onOpenStoryArchive,
                                        onOpenPrivacySecurity = onOpenPrivacySecurity,
                                        onOpenChat = onOpenChat,
                                        onOpenContactInfo = onOpenContactInfo,
                                        followedChannels = followedChannels,
                                        onOpenCommunities = { selectedTabIndex = 3 },
                                    )
                                    2 -> if (callsViewModel != null) {
                                        CallsTabScreen(
                                            viewModel = callsViewModel,
                                            onOpenCall = onOpenCall,
                                            onOpenContactInfo = onOpenContactInfo,
                                            onOpenContacts = onOpenContacts,
                                            bottomPadding = bottomPad,
                                            newCallTrigger = newCallTrigger,
                                        )
                                    }
                                    3 -> CommunitiesTabScreen(
                                        viewModel = homeViewModel,
                                        onOpenChat = onOpenChat,
                                        bottomPadding = bottomPad,
                                        createCommunityTrigger = createCommunityTrigger,
                                        joinInviteTrigger = joinInviteTrigger,
                                        toggleSearchTrigger = communitiesSearchTrigger,
                                    )
                                    4 -> SettingsTabScreen(
                                        viewModel = settingsViewModel,
                                        authRepository = authRepository,
                                        onOpenChat = onOpenChat,
                                        bottomPadding = bottomPad,
                                        onShowMessage = showMessage,
                                        onOpenAccountBackup = onOpenAccountBackup,
                                        onOpenPrivacySecurity = onOpenPrivacySecurity,
                                        onOpenStorageData = onOpenStorageData,
                                        onOpenAboutLanguage = onOpenAboutLanguage,
                                        onOpenBookmarks = onOpenBookmarks,
                                        onOpenNotifications = onOpenNotifications,
                                        onOpenQrIdentity = onOpenQrIdentity,
                                        onOpenQrScanner = onOpenQrScanner,
                                        onOpenUserProfile = onOpenUserProfile,
                                        onBack = null,
                                    )
                                }
                            }
                        }

                            if (sharedVoiceManager != null) {
                                SharedVoicePlayerSlot(
                                    sharedVoiceManager = sharedVoiceManager,
                                    onOpenChat = onOpenChat,
                                    modifier = Modifier
                                        .align(Alignment.TopCenter)
                                        .statusBarsPadding()
                                        .padding(top = 4.dp),
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SharedVoicePlayerSlot(
    sharedVoiceManager: VoiceNoteManager,
    onOpenChat: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val scope = rememberCoroutineScope()
    val sharedPlayback by sharedVoiceManager.playbackState.collectAsStateWithLifecycle()
    val msgId = sharedPlayback.playingMessageId
    if (msgId != null) {
        Box(modifier = modifier) {
            MiniVoicePlayerBanner(
                playbackState = sharedPlayback,
                onTogglePlay = {
                    sharedVoiceManager.togglePlayback(
                        messageId = msgId,
                        base64 = "",
                        scope = scope,
                        title = sharedPlayback.title,
                        chatId = sharedPlayback.chatId,
                        mediaUrl = sharedPlayback.mediaUrl,
                        storagePath = sharedPlayback.storagePath,
                        localFilePath = sharedPlayback.localFilePath,
                    )
                },
                onCycleSpeed = { sharedVoiceManager.cyclePlaybackSpeed() },
                onStop = { sharedVoiceManager.stopPlayback() },
                onOpenChat = sharedPlayback.chatId?.let { cid ->
                    { onOpenChat(cid) }
                },
            )
        }
    }
}

@Composable
private fun IncomingCallGlassBanner(
    call: CallRecord,
    onAccept: () -> Unit,
    onDecline: () -> Unit,
) {
    val tokens = WesalThemeTokens.colors
    FrostedGlassSurface(
        shape = RoundedCornerShape(WesalDimens.RadiusXl),
        containerColor = tokens.surfaceElevated,
        elevation = WesalDimens.ElevationHigh,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 8.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = call.callerName.ifBlank { "مستخدم وصال" },
                    style = MaterialTheme.typography.titleMedium,
                    color = tokens.inkPrimary,
                    fontWeight = FontWeight.Bold,
                )
                Text(
                    text = if (call.resolvedCallType() == CallType.VIDEO) "مكالمة فيديو واردة…" else "مكالمة صوتية واردة…",
                    style = MaterialTheme.typography.bodySmall,
                    color = tokens.accentInk,
                )
            }
            IconButton(
                onClick = onDecline,
                modifier = Modifier
                    .size(48.dp)
                    .clip(CircleShape)
                    .background(tokens.statusError)
                    .testTag("incoming_call_decline_button"),
            ) {
                Icon(Icons.Rounded.CallEnd, contentDescription = "رفض", tint = tokens.onAccentSolid, modifier = Modifier.size(22.dp))
            }
            Spacer(modifier = Modifier.width(10.dp))
            IconButton(
                onClick = onAccept,
                modifier = Modifier
                    .size(48.dp)
                    .clip(CircleShape)
                    .background(tokens.statusSuccess)
                    .testTag("incoming_call_accept_button"),
            ) {
                Icon(Icons.Rounded.Call, contentDescription = "رد", tint = tokens.onAccentSolid, modifier = Modifier.size(22.dp))
            }
        }
    }
}
