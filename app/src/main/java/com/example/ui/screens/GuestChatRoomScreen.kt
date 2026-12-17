package com.example.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.media.MediaCompressor
import com.example.data.media.VoiceNoteManager
import com.example.data.model.Chat
import com.example.data.model.Message
import com.example.data.model.MessageType
import com.example.ui.components.ChatAuroraWallpaper
import com.example.ui.components.FloatingGlassComposer
import com.example.ui.components.GlassDateSeparator
import com.example.ui.components.GlassMessageBubble
import com.example.ui.components.GlassRecordingBar
import com.example.ui.components.LocalWesalInsideSkySource
import com.example.ui.components.LocalWesalSky
import com.example.ui.components.MessageContextOverlay
import com.example.ui.components.PinnedMessageGlassBar
import com.example.ui.components.TopBarOverflowAction
import com.example.ui.components.WesalAvatar
import com.example.ui.components.WesalConversationHeader
import com.example.ui.components.WesalOverflowMenuButton
import com.example.ui.theme.WesalDimens
import com.google.firebase.Timestamp
import kotlinx.coroutines.launch
import java.util.UUID

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun GuestChatRoom(
    chat: Chat,
    messages: List<Message>,
    guestName: String,
    onBack: () -> Unit,
    onSendMessage: (Message) -> Unit,
    onReact: (Message, String) -> Unit,
    onEdit: (String, String) -> Unit,
    onPinToggle: (Message) -> Unit,
    onUnpin: () -> Unit,
    onDeleteMessage: (String) -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val clipboard = LocalClipboardManager.current
    val snackbarHostState = remember { SnackbarHostState() }
    val voiceManager = remember(context) { VoiceNoteManager(context.applicationContext) }
    val isRecording by voiceManager.isRecording.collectAsStateWithLifecycle()
    val recordingDurationMs by voiceManager.recordingDurationMs.collectAsStateWithLifecycle()
    val liveAmplitudes by voiceManager.liveAmplitudes.collectAsStateWithLifecycle()
    val playbackState by voiceManager.playbackState.collectAsStateWithLifecycle()

    DisposableEffect(Unit) {
        onDispose { voiceManager.release() }
    }

    var inputText by remember { mutableStateOf("") }
    var showEmojiDrawer by remember { mutableStateOf(false) }
    var showSearchBar by remember { mutableStateOf(false) }
    var inChatQuery by remember { mutableStateOf("") }
    var replyingTo by remember { mutableStateOf<Message?>(null) }
    var editingMessage by remember { mutableStateOf<Message?>(null) }
    var overlayMessage by remember { mutableStateOf<Message?>(null) }
    var fullscreenImageBase64 by remember { mutableStateOf<String?>(null) }
    val listState = rememberLazyListState()

    val displayMessages = remember(messages, inChatQuery, showSearchBar) {
        val q = inChatQuery.trim()
        if (!showSearchBar || q.isEmpty()) messages
        else messages.filter { it.text.contains(q, ignoreCase = true) || (it.fileName?.contains(q, ignoreCase = true) == true) }
    }

    LaunchedEffect(displayMessages.size) {
        if (displayMessages.isNotEmpty() && !showSearchBar) {
            listState.animateScrollToItem(displayMessages.lastIndex)
        }
    }

    val micPermLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) voiceManager.startRecording(scope)
    }

    BackHandler(onBack = onBack)

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        containerColor = Color.Transparent,
        contentColor = MaterialTheme.colorScheme.onBackground,
        topBar = {
            WesalConversationHeader(
                isSelectionMode = false,
                isSearchExpanded = showSearchBar,
                searchQuery = inChatQuery,
                onSearchQueryChange = { inChatQuery = it },
                onCollapseSearch = { showSearchBar = false },
                selectionContent = {},
                normalContent = {
                    IconButton(onClick = onBack, modifier = Modifier.size(48.dp)) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "رجوع", modifier = Modifier.size(23.dp))
                    }
                    WesalAvatar(
                        name = chat.title,
                        size = 42.dp,
                        isSavedMessages = chat.id == "guest_saved",
                    )
                    Spacer(modifier = Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(chat.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text("مساحة محلية تفاعلية", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                    }
                    WesalOverflowMenuButton(
                        actions = listOf(
                            TopBarOverflowAction(
                                label = if (showSearchBar) "إغلاق البحث" else "بحث في المحادثة",
                                icon = Icons.Rounded.Search,
                            ) {
                                showSearchBar = !showSearchBar
                                if (!showSearchBar) inChatQuery = ""
                            },
                        ),
                    )
                },
                extraBannerContent = {
                    AnimatedVisibility(visible = !chat.pinnedMessagePreview.isNullOrBlank()) {
                        PinnedMessageGlassBar(
                            preview = chat.pinnedMessagePreview.orEmpty(),
                            onClick = {
                                val targetIdx = displayMessages.indexOfFirst { it.id == chat.pinnedMessageId }
                                if (targetIdx >= 0) {
                                    scope.launch { listState.animateScrollToItem(targetIdx) }
                                }
                            },
                            onUnpin = onUnpin,
                        )
                    }
                },
            )
        },
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .imePadding()
                .navigationBarsPadding(),
        ) {
            ChatAuroraWallpaper()

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(top = innerPadding.calculateTopPadding()),
            ) {
                LazyColumn(
                    state = listState,
                    modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    item(key = "guest_date_today", contentType = "date_header") { GlassDateSeparator(label = "اليوم") }
                    items(
                        items = displayMessages,
                        key = { it.id },
                        contentType = { it.resolvedType() },
                    ) { msg ->
                        GlassMessageBubble(
                            message = msg,
                            isMine = true,
                            isGroupChat = false,
                            currentUserId = GUEST_UID,
                            selectionMode = false,
                            isSelected = false,
                            isHighlighted = false,
                            playbackState = playbackState,
                            onToggleAudio = {
                                msg.mediaBase64?.let { voiceManager.togglePlayback(msg.id, it, scope) }
                            },
                            onSeekAudio = { frac -> voiceManager.seekToFraction(msg.id, frac, commit = false) },
                            onScrubAudioStart = { voiceManager.beginScrubbing(msg.id) },
                            onScrubAudioEnd = { frac -> voiceManager.endScrubbing(msg.id, frac) },
                            onCycleAudioSpeed = { voiceManager.cyclePlaybackSpeed() },
                            onOpenImage = { fullscreenImageBase64 = it },
                            onOpenFile = {
                                msg.mediaBase64?.let {
                                    scope.launch {
                                        MediaCompressor.openBase64FileAsync(context, it, msg.fileName ?: "file", msg.mimeType ?: "*/*")
                                    }
                                }
                            },
                            onReplySwipe = {
                                editingMessage = null
                                replyingTo = msg
                            },
                            onReplyPreviewClick = {},
                            onReactionClick = { emoji -> onReact(msg, emoji) },
                            onLongClick = { overlayMessage = msg },
                            onSelectToggle = {},
                        )
                    }
                }

                if (isRecording) {
                    GlassRecordingBar(
                        durationMs = recordingDurationMs,
                        amplitudes = liveAmplitudes,
                        onCancel = { voiceManager.cancelRecording() },
                        onSend = {
                            voiceManager.stopAndBuildRecording().onSuccess { rec ->
                                onSendMessage(
                                    Message(
                                        id = UUID.randomUUID().toString(),
                                        chatId = chat.id,
                                        senderId = GUEST_UID,
                                        senderName = guestName,
                                        type = MessageType.AUDIO.name,
                                        mediaBase64 = rec.base64,
                                        durationMs = rec.durationMs,
                                        waveform = rec.waveform,
                                        readBy = listOf(GUEST_UID),
                                        createdAt = Timestamp.now(),
                                    )
                                )
                            }
                        },
                    )
                } else {
                    FloatingGlassComposer(
                        text = inputText,
                        onTextChange = { inputText = it },
                        replyingTo = replyingTo,
                        editingMessage = editingMessage,
                        onCancelReplyOrEdit = {
                            if (editingMessage != null) {
                                inputText = ""
                                editingMessage = null
                            } else {
                                replyingTo = null
                            }
                        },
                        showEmojiDrawer = showEmojiDrawer,
                        onToggleEmojiDrawer = { showEmojiDrawer = !showEmojiDrawer },
                        onEmojiSelected = { inputText += it },
                        onAttachClick = {},
                        onSendOrSaveClick = {
                            val clean = inputText.trim()
                            if (clean.isNotEmpty()) {
                                val ed = editingMessage
                                if (ed != null) {
                                    onEdit(ed.id, clean)
                                    editingMessage = null
                                } else {
                                    onSendMessage(
                                        Message(
                                            id = UUID.randomUUID().toString(),
                                            chatId = chat.id,
                                            senderId = GUEST_UID,
                                            senderName = guestName,
                                            type = MessageType.TEXT.name,
                                            text = clean,
                                            replyToId = replyingTo?.id,
                                            replyPreview = replyingTo?.text?.take(100),
                                            readBy = listOf(GUEST_UID),
                                            createdAt = Timestamp.now(),
                                        )
                                    )
                                    replyingTo = null
                                }
                                inputText = ""
                                showEmojiDrawer = false
                            }
                        },
                        onMicClick = {
                            val granted = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
                            if (granted) voiceManager.startRecording(scope) else micPermLauncher.launch(Manifest.permission.RECORD_AUDIO)
                        },
                        showAttachButton = false,
                    )
                }
            }
        }
    }

    val ctxMsg = overlayMessage
    if (ctxMsg != null) {
        MessageContextOverlay(
            message = ctxMsg,
            currentUserId = GUEST_UID,
            isPinned = chat.pinnedMessageId == ctxMsg.id,
            onReact = { emoji ->
                onReact(ctxMsg, emoji)
                overlayMessage = null
            },
            onReply = {
                editingMessage = null
                replyingTo = ctxMsg
                overlayMessage = null
            },
            onCopy = {
                clipboard.setText(AnnotatedString(ctxMsg.text))
                overlayMessage = null
                scope.launch { snackbarHostState.showSnackbar("تم نسخ النص") }
            },
            onForward = {
                overlayMessage = null
                scope.launch { snackbarHostState.showSnackbar("سجّل بحساب Google لإعادة التوجيه لمحادثات أخرى") }
            },
            onEdit = {
                replyingTo = null
                editingMessage = ctxMsg
                inputText = ctxMsg.text
                overlayMessage = null
            },
            onPinToggle = {
                onPinToggle(ctxMsg)
                overlayMessage = null
            },
            onSelect = { overlayMessage = null },
            onDelete = {
                onDeleteMessage(ctxMsg.id)
                overlayMessage = null
            },
            onDismiss = { overlayMessage = null },
        )
    }

    val fullImg = fullscreenImageBase64
    if (fullImg != null) {
        val bmp by produceState(
            initialValue = MediaCompressor.getCachedBitmap(fullImg),
            fullImg,
        ) {
            value = MediaCompressor.decodeBase64ToBitmapAsync(fullImg)
        }
        Dialog(onDismissRequest = { fullscreenImageBase64 = null }, properties = DialogProperties(usePlatformDefaultWidth = false)) {
            CompositionLocalProvider(
                LocalWesalSky provides null,
                LocalWesalInsideSkySource provides false,
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color(0xFF0F172A))
                        .clickable { fullscreenImageBase64 = null },
                    contentAlignment = Alignment.Center,
                ) {
                    val readyBmp = bmp
                    if (readyBmp != null) {
                        Image(bitmap = readyBmp.asImageBitmap(), contentDescription = "عرض الصورة", contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize())
                    }
                    IconButton(
                        onClick = { fullscreenImageBase64 = null },
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(16.dp)
                            .size(WesalDimens.TouchMin),
                    ) {
                        Icon(Icons.Rounded.Close, contentDescription = "إغلاق", tint = Color.White)
                    }
                }
            }
        }
    }
}
