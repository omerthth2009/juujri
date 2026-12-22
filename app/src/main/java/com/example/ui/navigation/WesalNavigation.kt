package com.example.ui.navigation

import android.Manifest
import android.app.Application
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.statusBarsPadding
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.credentials.CredentialManager
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.example.data.WesalAppContainer
import com.example.data.firestore.FirestoreProvider
import com.example.data.media.VoiceNoteManager
import com.example.data.model.CallType
import com.example.data.model.NotificationTonePreset
import com.example.data.network.NetworkConnectivityObserver
import com.example.data.notifications.WesalNotificationHelper
import com.example.data.preferences.ThemePreferencesRepository
import com.example.data.repository.AuthRepository
import com.example.domain.usecase.DeepLinkUsernameResolution
import com.example.domain.usecase.DeepLinkUsernameUseCase
import com.example.domain.usecase.SessionSyncCoordinator
import com.example.lifecycle.WesalCrashlytics
import com.example.ui.components.LocalWesalAnimatedVisibilityScope
import com.example.ui.components.LocalWesalSharedTransitionScope
import com.example.ui.screens.AboutAndLanguageScreen
import com.example.ui.screens.AccountAndBackupScreen
import com.example.ui.screens.ActiveCallScreen
import com.example.ui.screens.ChatRoomScreen
import com.example.ui.screens.ChatScreen
import com.example.ui.screens.ContactProfileScreen
import com.example.ui.screens.ContactsScreen
import com.example.ui.screens.GlobalSearchScreen
import com.example.ui.screens.GroupInfoScreen
import com.example.ui.screens.HomeTabsShell
import com.example.ui.screens.IncomingCallGlassBanner
import com.example.ui.screens.NotificationsCenterScreen
import com.example.ui.screens.PrivacySecurityScreen
import com.example.ui.screens.QrIdentityScreen
import com.example.ui.screens.QrScannerScreen
import com.example.ui.screens.StarredMessagesScreen
import com.example.ui.screens.StorageAndDataScreen
import com.example.ui.screens.StoryArchiveScreen
import com.example.ui.screens.UserProfileScreen
import com.example.ui.theme.LocalWesalReducedMotion
import com.example.ui.theme.WesalMotion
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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Navigation destination registry and session-scoped [NavHost] graph for authenticated users.
 *
 * Package `com.example.ui.navigation` separates route definitions, ViewModel graph scoping,
 * and deep-link/session coordination hooks from tab screen rendering (`com.example.ui.screens`).
 */
/**
 * Ensures finishing a call screen only pops the back stack when that specific call
 * is still on top, preventing accidental dismissal of a newly opened call.
 */
internal fun shouldPopCallRoute(
    currentRoute: String?,
    currentCallId: String?,
    finishedCallId: String,
): Boolean = currentRoute == Routes.CALL &&
    finishedCallId.isNotBlank() &&
    currentCallId == finishedCallId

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
    val deepLinkUseCase = remember(chatRepository) { DeepLinkUsernameUseCase(chatRepository) }
    val sessionSyncCoordinator = remember(app, currentUserId, authRepository, chatRepository) {
        SessionSyncCoordinator(
            app = app,
            currentUserId = currentUserId,
            authRepository = authRepository,
            chatRepository = chatRepository,
        )
    }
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

        val deepLinkScope = rememberCoroutineScope()
        val resolveAndOpenQrUsername: (String) -> Unit = remember(currentUserId, deepLinkUseCase, homeVm, navController) {
            { rawUsername: String ->
                deepLinkScope.launch {
                    when (val resolution = deepLinkUseCase.resolve(rawUsername, currentUserId)) {
                        is DeepLinkUsernameResolution.OpenSavedMessages -> {
                            homeVm.openSavedMessages { chatId ->
                                if (chatId.isNotBlank()) {
                                    navController.navigate(Routes.chatRoute(chatId)) {
                                        popUpTo(Routes.HOME)
                                    }
                                }
                            }
                        }
                        is DeepLinkUsernameResolution.OpenPeerProfile -> {
                            navController.navigate(Routes.contactInfoRoute(resolution.peer.uid)) {
                                launchSingleTop = true
                            }
                        }
                        is DeepLinkUsernameResolution.NotFound -> {
                            Toast.makeText(context, "لم يتم العثور على @${resolution.username}", Toast.LENGTH_SHORT).show()
                        }
                        is DeepLinkUsernameResolution.Error -> {
                            Toast.makeText(context, resolution.message, Toast.LENGTH_SHORT).show()
                        }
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
            sessionSyncCoordinator = sessionSyncCoordinator,
            notificationCoordinator = sessionRepos.notificationCoordinator,
            homeVm = homeVm,
            settingsVm = settingsVm,
            navController = navController,
        )

        Box(modifier = Modifier.fillMaxSize()) {
            @OptIn(ExperimentalSharedTransitionApi::class)
            SharedTransitionLayout {
                val reducedMotion = LocalWesalReducedMotion.current
                CompositionLocalProvider(LocalWesalSharedTransitionScope provides this@SharedTransitionLayout) {
                    NavHost(
                        navController = navController,
                        startDestination = Routes.HOME,
                        enterTransition = if (reducedMotion) WesalMotion.reducedScreenEnter else WesalMotion.screenEnter,
                        exitTransition = if (reducedMotion) WesalMotion.reducedScreenExit else WesalMotion.screenExit,
                        popEnterTransition = if (reducedMotion) WesalMotion.reducedScreenEnter else WesalMotion.screenPopEnter,
                        popExitTransition = if (reducedMotion) WesalMotion.reducedScreenExit else WesalMotion.screenPopExit,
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
                                        ActiveCallViewModel(
                                            appContext = app,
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
                                    val entry = navController.currentBackStackEntry
                                    if (
                                        shouldPopCallRoute(
                                            currentRoute = entry?.destination?.route,
                                            currentCallId = entry?.arguments?.getString("callId"),
                                            finishedCallId = callId,
                                        )
                                    ) {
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
                                viewModel = settingsVm,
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
    sessionSyncCoordinator: SessionSyncCoordinator,
    notificationCoordinator: com.example.data.notifications.WesalNotificationCoordinator,
    homeVm: HomeViewModel,
    settingsVm: SettingsViewModel,
    navController: NavHostController,
) {
    val context = LocalContext.current
    val currentBackStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = currentBackStackEntry?.destination?.route
    val isAppResumed by com.example.lifecycle.WesalActivityLifecycleLogger.isAppResumedFlow
        .collectAsStateWithLifecycle()
    LaunchedEffect(currentRoute, currentBackStackEntry) {
        val routeLabel = currentRoute ?: return@LaunchedEffect
        notificationCoordinator.isOnCallRoute = routeLabel == Routes.CALL
        notificationCoordinator.currentActiveChatId =
            currentBackStackEntry?.arguments?.getString("chatId").orEmpty()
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
    DisposableEffect(lifecycleOwner, currentUserId, sessionSyncCoordinator) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START -> {
                    presenceScope.launch { sessionSyncCoordinator.updatePresence(true) }
                }
                Lifecycle.Event.ON_STOP -> {
                    presenceScope.launch { sessionSyncCoordinator.updatePresence(false) }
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
    LaunchedEffect(app, currentUserId, autoBackupEnabled, sessionSyncCoordinator) {
        sessionSyncCoordinator.syncAutoBackupSchedule(autoBackupEnabled, themePreferencesRepository)
    }

    val currentSessionId by settingsVm.currentSessionId.collectAsStateWithLifecycle()
    val signOutCredentialManagerLazy = remember(context) { lazy { CredentialManager.create(context) } }
    LaunchedEffect(currentUserId, currentSessionId, sessionSyncCoordinator) {
        if (currentSessionId.isNotBlank()) {
            sessionSyncCoordinator.observeSessionRevoked(currentSessionId).collect { revoked ->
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
    val latestChatsState by rememberUpdatedState(allChats)
    val latestDisplayName by rememberUpdatedState(currentUserProfile?.displayName)

    LaunchedEffect(isOnline, currentUserId, sessionSyncCoordinator) {
        if (!isOnline) {
            wasOffline = true
        } else if (wasOffline) {
            wasOffline = false
            sessionSyncCoordinator.flushOnNetworkRestored(
                chatsSnapshot = latestChatsState,
                senderName = latestDisplayName.orEmpty(),
            )
        }
    }

    LaunchedEffect(currentUserId, sessionSyncCoordinator) {
        sessionSyncCoordinator.observeAndSyncScheduledMessages(
            latestChats = { latestChatsState },
            latestSenderName = { latestDisplayName.orEmpty() },
        )
    }

    LaunchedEffect(currentUserId, sessionSyncCoordinator) {
        sessionSyncCoordinator.observeAndSyncPendingOutbox()
    }

    LaunchedEffect(
        currentUserId,
        incomingCall?.id,
        notificationsEnabled,
        callAlertsEnabled,
        currentRoute,
        isAppResumed,
    ) {
        notificationCoordinator.onIncomingCallStateChanged(
            context = app,
            currentUserId = currentUserId,
            incomingCall = incomingCall,
            notificationsEnabled = notificationsEnabled,
            callAlertsEnabled = callAlertsEnabled,
            isAppResumed = isAppResumed,
            directoryMap = directoryMap,
        )
    }

    LaunchedEffect(
        currentUserId,
        allChats,
        notificationsEnabled,
        notificationTone,
        currentBackStackEntry,
    ) {
        notificationCoordinator.onChatsUpdated(
            context = app,
            currentUserId = currentUserId,
            chats = allChats,
            notificationsEnabled = notificationsEnabled,
            notificationTone = notificationTone,
            currentUserProfile = currentUserProfile,
            directoryMap = directoryMap,
        )
    }
}

@Composable
private fun IncomingCallOverlayHost(
    homeVm: HomeViewModel,
    navController: NavHostController,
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
        enter = WesalMotion.incomingBannerEnter,
        exit = WesalMotion.incomingBannerExit,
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
