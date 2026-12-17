package com.example.ui.components

import android.net.Uri
import android.view.ViewGroup
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BrokenImage
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import coil.compose.SubcomposeAsyncImage
import coil.request.ImageRequest
import com.example.data.media.ChatMediaManager
import com.example.data.media.MediaAttachmentKind
import com.example.data.media.MediaCompressor
import com.example.data.media.StagedChatMedia
import com.example.data.model.Message
import com.example.ui.theme.WesalDimens
import com.example.ui.theme.WesalThemeTokens
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import me.saket.telephoto.zoomable.OverzoomEffect
import me.saket.telephoto.zoomable.ZoomSpec
import me.saket.telephoto.zoomable.coil.ZoomableAsyncImage
import me.saket.telephoto.zoomable.rememberZoomableImageState
import me.saket.telephoto.zoomable.rememberZoomableState
import java.io.File

@Composable
fun MediaAttachmentPreviewBar(
    attachments: List<StagedChatMedia>,
    isPreparingMedia: Boolean,
    ephemeralEnabled: Boolean,
    onRemoveItem: (String) -> Unit,
    onClearAll: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val tokens = WesalThemeTokens.colors
    if (attachments.isEmpty() && !isPreparingMedia) return

    WesalPanel(
        shape = RoundedCornerShape(WesalDimens.RadiusLg),
        containerColor = tokens.surfaceElevated,
        elevation = WesalDimens.ElevationMedium,
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 4.dp)
            .testTag("staged_media_preview_bar"),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = if (isPreparingMedia && attachments.isEmpty()) {
                            "جارٍ فحص وتجهيز الوسائط…"
                        } else {
                            "المرفقات المحددة (${attachments.size})"
                        },
                        style = MaterialTheme.typography.labelLarge,
                        color = tokens.accentInk,
                        fontWeight = FontWeight.SemiBold,
                    )
                    if (ephemeralEnabled) {
                        WesalBadgePill(text = "عرض لمرة واحدة")
                    }
                    if (isPreparingMedia && attachments.isNotEmpty()) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(14.dp),
                            strokeWidth = 2.dp,
                        )
                    }
                }

                if (attachments.isNotEmpty()) {
                    TextButton(
                        onClick = onClearAll,
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                        modifier = Modifier.testTag("clear_all_staged_media_button"),
                    ) {
                        Text(
                            text = "إلغاء الكل",
                            style = MaterialTheme.typography.labelMedium,
                            color = tokens.statusError,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                }
            }

            if (attachments.isNotEmpty()) {
                val context = LocalContext.current
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    itemsIndexed(attachments, key = { _, item -> item.localId }) { index, item ->
                        val previewPath = item.thumbnailFilePath ?: item.stagedFilePath
                        Box(
                            modifier = Modifier
                                .width(92.dp)
                                .height(106.dp)
                                .clip(RoundedCornerShape(WesalDimens.RadiusMd))
                                .background(tokens.canvasVoid)
                                .border(WesalDimens.HairlineWidth, tokens.borderHairline, RoundedCornerShape(WesalDimens.RadiusMd))
                                .testTag("staged_media_card_$index"),
                        ) {
                            SubcomposeAsyncImage(
                                model = ImageRequest.Builder(context)
                                    .data(File(previewPath))
                                    .size(320)
                                    .crossfade(true)
                                    .build(),
                                contentDescription = item.fileName,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize(),
                            )

                            if (item.kind == MediaAttachmentKind.VIDEO) {
                                Box(
                                    modifier = Modifier
                                        .align(Alignment.Center)
                                        .size(30.dp)
                                        .clip(CircleShape)
                                        .background(tokens.mediaScrim.copy(alpha = 0.72f)),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.PlayArrow,
                                        contentDescription = "فيديو",
                                        tint = tokens.onAccentSolid,
                                        modifier = Modifier.size(19.dp),
                                    )
                                }
                            }

                            IconButton(
                                onClick = { onRemoveItem(item.localId) },
                                modifier = Modifier
                                    .align(Alignment.TopEnd)
                                    .size(WesalDimens.TouchMin)
                                    .testTag("remove_staged_media_$index"),
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(24.dp)
                                        .clip(CircleShape)
                                        .background(tokens.mediaScrim.copy(alpha = 0.76f)),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Close,
                                        contentDescription = "إزالة المرفق",
                                        tint = tokens.onAccentSolid,
                                        modifier = Modifier.size(15.dp),
                                    )
                                }
                            }

                            Surface(
                                color = tokens.mediaScrim.copy(alpha = 0.76f),
                                shape = RoundedCornerShape(WesalDimens.RadiusXs),
                                modifier = Modifier
                                    .align(Alignment.BottomStart)
                                    .padding(6.dp),
                            ) {
                                val badge = when {
                                    item.kind == MediaAttachmentKind.VIDEO && item.durationMs > 0L ->
                                        "${ChatMediaManager.formatDurationLabel(item.durationMs)} • ${ChatMediaManager.formatReadableSize(item.fileSizeBytes)}"
                                    item.wasCompressed ->
                                        "مضغوطة • ${ChatMediaManager.formatReadableSize(item.fileSizeBytes)}"
                                    else ->
                                        ChatMediaManager.formatReadableSize(item.fileSizeBytes)
                                }
                                Text(
                                    text = badge,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = tokens.onAccentSolid,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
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
fun ZoomableFullscreenImageDialog(
    message: Message,
    onDismiss: () -> Unit,
    onShowSnackbar: (String) -> Unit = {},
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var scale by remember(message.id) { mutableFloatStateOf(1f) }
    var offset by remember(message.id) { mutableStateOf(Offset.Zero) }
    var chromeVisible by remember { mutableStateOf(true) }
    var isSaving by remember { mutableStateOf(false) }
    var isSharing by remember { mutableStateOf(false) }
    var retryToken by remember { mutableIntStateOf(0) }
    var resolvedModel by remember(message.id) { mutableStateOf<Any?>(null) }
    var resolveFailed by remember(message.id) { mutableStateOf(false) }

    val legacyBitmap by androidx.compose.runtime.produceState(
        initialValue = if (message.mediaUrl.isNullOrBlank()) MediaCompressor.getCachedBitmap(message.mediaBase64) else null,
        key1 = message.id,
        key2 = message.mediaBase64,
        key3 = message.mediaUrl,
    ) {
        value = if (message.mediaUrl.isNullOrBlank() && !message.mediaBase64.isNullOrBlank()) {
            MediaCompressor.decodeBase64ToBitmapAsync(message.mediaBase64)
        } else {
            null
        }
    }

    LaunchedEffect(message.id, message.localFilePath, message.mediaUrl, message.storagePath, retryToken) {
        resolveFailed = false
        val localFile = message.localFilePath?.takeIf { it.isNotBlank() }?.let { java.io.File(it) }
            ?.takeIf { it.exists() && it.length() > 0L }
        if (localFile != null) {
            resolvedModel = localFile
            return@LaunchedEffect
        }
        val cacheKey = "msg_${message.effectiveMessageId()}"
        val ext = ChatMediaManager.extensionForMime(message.mimeType, MediaAttachmentKind.IMAGE)
        val cached = ChatMediaManager.cachedMediaFileIfExists(context, cacheKey, ext)
        if (cached != null) {
            resolvedModel = cached
            return@LaunchedEffect
        }
        val directUrl = message.mediaUrl?.takeIf { it.isNotBlank() }
        if (directUrl != null) {
            resolvedModel = directUrl
            // Warm local file cache in background for instant offline/save/share reuse
            ChatMediaManager.resolvePlayableOrViewableFile(
                context = context,
                cacheKey = cacheKey,
                mediaUrl = directUrl,
                storagePath = message.storagePath,
                fallbackBase64 = message.mediaBase64,
                mimeType = message.mimeType,
                fallbackKind = MediaAttachmentKind.IMAGE,
                chatId = message.chatId,
                messageId = message.effectiveMessageId(),
            ).onSuccess { file ->
                resolvedModel = file
            }
        } else {
            ChatMediaManager.resolvePlayableOrViewableFile(
                context = context,
                cacheKey = cacheKey,
                mediaUrl = message.mediaUrl,
                storagePath = message.storagePath,
                fallbackBase64 = message.mediaBase64,
                mimeType = message.mimeType,
                fallbackKind = MediaAttachmentKind.IMAGE,
                chatId = message.chatId,
                messageId = message.effectiveMessageId(),
            ).onSuccess { file ->
                resolvedModel = file
            }.onFailure {
                resolveFailed = legacyBitmap == null
            }
        }
    }

    val tokens = WesalThemeTokens.colors
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        androidx.compose.runtime.CompositionLocalProvider(
            LocalWesalSky provides null,
            LocalWesalInsideSkySource provides false,
        ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(tokens.mediaScrim)
                .systemBarsPadding(),
        ) {
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center,
            ) {
                val transformModifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        scaleX = scale
                        scaleY = scale
                        translationX = offset.x
                        translationY = offset.y
                    }

                when {
                    resolvedModel != null -> {
                        var autoRefreshedInViewer by remember(message.id, retryToken) { mutableStateOf(false) }
                        var loadFailed by remember(message.id, retryToken, resolvedModel) { mutableStateOf(false) }
                        val zoomableState = rememberZoomableState(
                            zoomSpec = ZoomSpec(
                                maxZoomFactor = 5f,
                                overzoomEffect = OverzoomEffect.RubberBanding,
                            ),
                        )
                        val zoomImageState = rememberZoomableImageState(zoomableState)

                        if (loadFailed) {
                            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.BrokenImage,
                                        contentDescription = null,
                                        tint = Color.White.copy(alpha = 0.72f),
                                        modifier = Modifier.size(44.dp),
                                    )
                                    Text(
                                        text = "تعذر تحميل الصورة",
                                        color = Color.White,
                                        style = MaterialTheme.typography.bodyMedium,
                                    )
                                    Button(
                                        onClick = {
                                            loadFailed = false
                                            scope.launch {
                                                val fresh = ChatMediaManager.resolveFreshDownloadUrl(
                                                    mediaUrl = null,
                                                    storagePath = message.storagePath,
                                                    forceRefresh = true,
                                                    chatId = message.chatId,
                                                    messageId = message.effectiveMessageId(),
                                                )
                                                if (!fresh.isNullOrBlank()) {
                                                    resolvedModel = fresh
                                                } else {
                                                    retryToken++
                                                }
                                            }
                                        },
                                    ) {
                                        Icon(Icons.Rounded.Refresh, contentDescription = null)
                                        Spacer(Modifier.width(6.dp))
                                        Text("إعادة المحاولة")
                                    }
                                }
                            }
                        } else {
                            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                ZoomableAsyncImage(
                                    model = ImageRequest.Builder(context)
                                        .data(resolvedModel)
                                        .setParameter("retry", retryToken, memoryCacheKey = null)
                                        .crossfade(true)
                                        .listener(
                                            onError = { _, _ ->
                                                if (!autoRefreshedInViewer && !message.storagePath.isNullOrBlank()) {
                                                    autoRefreshedInViewer = true
                                                    scope.launch {
                                                        val fresh = ChatMediaManager.resolveFreshDownloadUrl(
                                                            mediaUrl = null,
                                                            storagePath = message.storagePath,
                                                            forceRefresh = true,
                                                            chatId = message.chatId,
                                                            messageId = message.effectiveMessageId(),
                                                        )
                                                        if (!fresh.isNullOrBlank()) {
                                                            resolvedModel = fresh
                                                        } else {
                                                            loadFailed = true
                                                        }
                                                    }
                                                } else {
                                                    loadFailed = true
                                                }
                                            },
                                        )
                                        .build(),
                                    contentDescription = "عرض الصورة بالحجم الكامل",
                                    state = zoomImageState,
                                    contentScale = ContentScale.Fit,
                                    onClick = { chromeVisible = !chromeVisible },
                                    modifier = Modifier.fillMaxSize(),
                                )
                                if (!zoomImageState.isImageDisplayed) {
                                    CircularProgressIndicator(color = Color.White)
                                }
                            }
                        }
                    }
                    legacyBitmap != null -> {
                        val readyLegacyBitmap = legacyBitmap
                        if (readyLegacyBitmap != null) {
                            Image(
                                bitmap = readyLegacyBitmap.asImageBitmap(),
                                contentDescription = "عرض الصورة",
                                contentScale = ContentScale.Fit,
                                modifier = transformModifier
                                    .pointerInput(message.id) {
                                        detectTransformGestures { _, pan, zoom, _ ->
                                            val newScale = (scale * zoom).coerceIn(1f, 5f)
                                            scale = newScale
                                            if (newScale > 1.02f) {
                                                val maxX = (size.width * (newScale - 1f)) / 2f
                                                val maxY = (size.height * (newScale - 1f)) / 2f
                                                offset = Offset(
                                                    x = (offset.x + pan.x).coerceIn(-maxX, maxX),
                                                    y = (offset.y + pan.y).coerceIn(-maxY, maxY),
                                                )
                                            } else {
                                                offset = Offset.Zero
                                            }
                                        }
                                    }
                                    .pointerInput(message.id) {
                                        detectTapGestures(
                                            onDoubleTap = {
                                                if (scale > 1.2f) {
                                                    scale = 1f
                                                    offset = Offset.Zero
                                                } else {
                                                    scale = 2.5f
                                                }
                                            },
                                            onTap = { chromeVisible = !chromeVisible },
                                        )
                                    },
                            )
                        }
                    }
                    resolveFailed -> {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.BrokenImage,
                                contentDescription = null,
                                tint = Color.White.copy(alpha = 0.72f),
                                modifier = Modifier.size(44.dp),
                            )
                            Text("تعذر تحميل الصورة من السحابة", color = Color.White)
                            Button(onClick = { retryToken++ }) {
                                Text("إعادة المحاولة")
                            }
                        }
                    }
                    else -> {
                        CircularProgressIndicator(color = Color.White)
                    }
                }
            }

            AnimatedVisibility(
                visible = chromeVisible,
                enter = fadeIn(),
                exit = fadeOut(),
                modifier = Modifier.align(Alignment.TopCenter),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(
                            Brush.verticalGradient(
                                listOf(Color.Black.copy(alpha = 0.78f), Color.Transparent)
                            )
                        )
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("fullscreen_image_close"),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = "إغلاق",
                            tint = Color.White,
                            modifier = Modifier.size(24.dp),
                        )
                    }

                    Column(modifier = Modifier.weight(1f).padding(horizontal = 6.dp)) {
                        Text(
                            text = message.senderName.ifBlank { "صورة" },
                            style = MaterialTheme.typography.titleMedium,
                            color = Color.White,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        val meta = buildList {
                            message.fileSizeBytes?.takeIf { it > 0L }?.let {
                                add(ChatMediaManager.formatReadableSize(it))
                            }
                            if ((message.width ?: 0L) > 0L && (message.height ?: 0L) > 0L) {
                                add("${message.width}×${message.height}")
                            }
                        }.joinToString(" • ")
                        if (meta.isNotBlank()) {
                            Text(
                                text = meta,
                                style = MaterialTheme.typography.labelSmall,
                                color = Color.White.copy(alpha = 0.78f),
                            )
                        }
                    }

                    IconButton(
                        enabled = !isSaving,
                        onClick = {
                            scope.launch {
                                isSaving = true
                                ChatMediaManager.saveChatMediaToGallery(context, message)
                                    .onSuccess { name -> onShowSnackbar("تم حفظ الصورة في المعرض ($name)") }
                                    .onFailure { err -> onShowSnackbar(err.localizedMessage ?: "تعذر حفظ الصورة") }
                                isSaving = false
                            }
                        },
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("fullscreen_image_save"),
                    ) {
                        if (isSaving) {
                            CircularProgressIndicator(color = Color.White, strokeWidth = 2.dp, modifier = Modifier.size(20.dp))
                        } else {
                            Icon(
                                imageVector = Icons.Rounded.Download,
                                contentDescription = "حفظ في المعرض",
                                tint = Color.White,
                            )
                        }
                    }

                    IconButton(
                        enabled = !isSharing,
                        onClick = {
                            scope.launch {
                                isSharing = true
                                ChatMediaManager.buildShareIntentForChatMedia(context, message)
                                    .onSuccess { intent ->
                                        if (context !is android.app.Activity) {
                                            intent.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
                                        }
                                        runCatching { context.startActivity(intent) }
                                            .onFailure { onShowSnackbar("لا يوجد تطبيق متاح لمشاركة الصورة") }
                                    }
                                    .onFailure { err -> onShowSnackbar(err.localizedMessage ?: "تعذر مشاركة الصورة") }
                                isSharing = false
                            }
                        },
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("fullscreen_image_share"),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Share,
                            contentDescription = "مشاركة الصورة",
                            tint = Color.White,
                        )
                    }
                }
            }

            if (chromeVisible && message.text.isNotBlank()) {
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = Color.Black.copy(alpha = 0.68f),
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 20.dp),
                ) {
                    Text(
                        text = message.text,
                        style = MaterialTheme.typography.bodyMedium,
                        color = Color.White,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                    )
                }
            }
        }
        }
    }
}

@androidx.annotation.OptIn(UnstableApi::class)
@Composable
fun Media3VideoPlayerDialog(
    videoBase64: String,
    cacheKey: String,
    caption: String = "",
    videoUrl: String? = null,
    storagePath: String? = null,
    localFilePath: String? = null,
    fileName: String? = null,
    mimeType: String? = null,
    fileSizeBytes: Long? = null,
    chatId: String? = null,
    messageId: String? = null,
    onDismiss: () -> Unit,
    onShowSnackbar: (String) -> Unit = {},
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val effectiveMsgId = messageId?.takeIf { it.isNotBlank() } ?: cacheKey.removePrefix("msg_")

    var playbackUri by remember(cacheKey) { mutableStateOf<Uri?>(null) }
    var sourceError by remember(cacheKey) { mutableStateOf<String?>(null) }
    var isBuffering by remember { mutableStateOf(true) }
    var isPlaying by remember { mutableStateOf(true) }
    var currentPosMs by remember { mutableLongStateOf(0L) }
    var totalDurationMs by remember { mutableLongStateOf(0L) }
    var isSeeking by remember { mutableStateOf(false) }
    var sliderDragPosMs by remember { mutableFloatStateOf(0f) }
    var reloadNonce by remember { mutableIntStateOf(0) }
    var isSaving by remember { mutableStateOf(false) }
    var isSharing by remember { mutableStateOf(false) }

    val syntheticMessage = remember(cacheKey, localFilePath, videoUrl, storagePath, videoBase64, fileName, mimeType, fileSizeBytes, caption, chatId, effectiveMsgId) {
        Message(
            id = effectiveMsgId,
            messageId = effectiveMsgId,
            chatId = chatId.orEmpty(),
            type = "VIDEO",
            text = caption,
            mediaUrl = videoUrl,
            storagePath = storagePath,
            localFilePath = localFilePath,
            mediaBase64 = videoBase64.takeIf { it.isNotBlank() },
            fileName = fileName,
            mimeType = mimeType ?: "video/mp4",
            fileSizeBytes = fileSizeBytes,
        )
    }

    val exoPlayer = remember(cacheKey) {
        ExoPlayer.Builder(context.applicationContext).build().apply {
            repeatMode = Player.REPEAT_MODE_ONE
            playWhenReady = true
        }
    }

    LaunchedEffect(localFilePath, videoUrl, storagePath, videoBase64, cacheKey, reloadNonce) {
        sourceError = null
        isBuffering = true
        val localFile = localFilePath?.takeIf { it.isNotBlank() }?.let { java.io.File(it) }
            ?.takeIf { it.exists() && it.length() > 0L }
        if (localFile != null) {
            playbackUri = Uri.fromFile(localFile)
            return@LaunchedEffect
        }
        val ext = ChatMediaManager.extensionForMime(mimeType, MediaAttachmentKind.VIDEO)
        val cached = ChatMediaManager.cachedMediaFileIfExists(context, cacheKey, ext)
        if (cached != null) {
            playbackUri = Uri.fromFile(cached)
            return@LaunchedEffect
        }

        if (!videoUrl.isNullOrBlank()) {
            // Stream immediately while caching in parallel
            playbackUri = Uri.parse(videoUrl)
            ChatMediaManager.resolvePlayableOrViewableFile(
                context = context,
                cacheKey = cacheKey,
                mediaUrl = videoUrl,
                storagePath = storagePath,
                fallbackBase64 = videoBase64.takeIf { it.isNotBlank() },
                mimeType = mimeType ?: "video/mp4",
                fallbackKind = MediaAttachmentKind.VIDEO,
                chatId = chatId,
                messageId = effectiveMsgId,
            )
            return@LaunchedEffect
        }

        ChatMediaManager.resolvePlayableOrViewableFile(
            context = context,
            cacheKey = cacheKey,
            mediaUrl = videoUrl,
            storagePath = storagePath,
            fallbackBase64 = videoBase64.takeIf { it.isNotBlank() },
            mimeType = mimeType ?: "video/mp4",
            fallbackKind = MediaAttachmentKind.VIDEO,
            chatId = chatId,
            messageId = effectiveMsgId,
        ).onSuccess { file ->
            playbackUri = Uri.fromFile(file)
        }.onFailure { err ->
            isBuffering = false
            sourceError = err.localizedMessage ?: "تعذر تحميل الفيديو للتشغيل"
        }
    }

    LaunchedEffect(playbackUri) {
        val uri = playbackUri ?: return@LaunchedEffect
        exoPlayer.setMediaItem(MediaItem.fromUri(uri))
        exoPlayer.prepare()
        exoPlayer.playWhenReady = true
    }

    DisposableEffect(exoPlayer) {
        val listener = object : Player.Listener {
            override fun onPlaybackStateChanged(playbackState: Int) {
                isBuffering = playbackState == Player.STATE_BUFFERING
                if (playbackState == Player.STATE_READY) {
                    val dur = exoPlayer.duration
                    if (dur > 0L) totalDurationMs = dur
                }
            }

            override fun onIsPlayingChanged(playing: Boolean) {
                isPlaying = playing
            }

            override fun onPlayerError(error: PlaybackException) {
                isBuffering = false
                // Try recovering fresh download URL / local cache once if streaming failed
                scope.launch {
                    val recovered = ChatMediaManager.resolvePlayableOrViewableFile(
                        context = context,
                        cacheKey = cacheKey,
                        mediaUrl = null,
                        storagePath = storagePath,
                        fallbackBase64 = videoBase64.takeIf { it.isNotBlank() },
                        mimeType = mimeType ?: "video/mp4",
                        fallbackKind = MediaAttachmentKind.VIDEO,
                        chatId = chatId,
                        messageId = effectiveMsgId,
                    )
                    recovered.onSuccess { file ->
                        sourceError = null
                        playbackUri = Uri.fromFile(file)
                    }.onFailure {
                        sourceError = "تعذر تشغيل الفيديو (${error.errorCodeName})"
                    }
                }
            }
        }
        exoPlayer.addListener(listener)
        onDispose {
            exoPlayer.removeListener(listener)
            exoPlayer.release()
        }
    }

    LaunchedEffect(exoPlayer) {
        while (isActive) {
            if (!isSeeking) {
                currentPosMs = exoPlayer.currentPosition.coerceAtLeast(0L)
                val dur = exoPlayer.duration
                if (dur > 0L) totalDurationMs = dur
            }
            delay(250L)
        }
    }

    val tokens = WesalThemeTokens.colors
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(tokens.mediaScrim)
                .systemBarsPadding(),
        ) {
            AndroidView(
                factory = { ctx ->
                    PlayerView(ctx).apply {
                        layoutParams = ViewGroup.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT,
                            ViewGroup.LayoutParams.MATCH_PARENT,
                        )
                        player = exoPlayer
                        useController = false
                        keepScreenOn = true
                        resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
                    }
                },
                update = { view ->
                    if (view.player !== exoPlayer) {
                        view.player = exoPlayer
                    }
                },
                modifier = Modifier.fillMaxSize(),
            )

            if (isBuffering && sourceError == null) {
                CircularProgressIndicator(
                    color = Color.White,
                    modifier = Modifier.align(Alignment.Center),
                )
            }

            sourceError?.let { errText ->
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = Color.Black.copy(alpha = 0.82f),
                    modifier = Modifier
                        .align(Alignment.Center)
                        .padding(24.dp),
                ) {
                    Column(
                        modifier = Modifier.padding(20.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Videocam,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(38.dp),
                        )
                        Text(
                            text = errText,
                            style = MaterialTheme.typography.bodyMedium,
                            color = Color.White,
                        )
                        Button(
                            onClick = { reloadNonce++ },
                            colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary),
                        ) {
                            Icon(Icons.Rounded.Refresh, contentDescription = null)
                            Spacer(Modifier.width(6.dp))
                            Text("إعادة المحاولة")
                        }
                    }
                }
            }

            // Top bar with Close, size/name, Save & Share
            Row(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth()
                    .background(
                        Brush.verticalGradient(
                            listOf(Color.Black.copy(alpha = 0.78f), Color.Transparent)
                        )
                    )
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("video_close_button"),
                ) {
                    Icon(Icons.Rounded.Close, contentDescription = "إغلاق", tint = Color.White, modifier = Modifier.size(24.dp))
                }

                Column(modifier = Modifier.weight(1f).padding(horizontal = 6.dp)) {
                    Text(
                        text = fileName?.takeIf { it.isNotBlank() } ?: "فيديو",
                        style = MaterialTheme.typography.titleMedium,
                        color = Color.White,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if ((fileSizeBytes ?: 0L) > 0L) {
                        Text(
                            text = ChatMediaManager.formatReadableSize(fileSizeBytes ?: 0L),
                            style = MaterialTheme.typography.labelSmall,
                            color = Color.White.copy(alpha = 0.78f),
                        )
                    }
                }

                IconButton(
                    enabled = !isSaving,
                    onClick = {
                        scope.launch {
                            isSaving = true
                            ChatMediaManager.saveChatMediaToGallery(context, syntheticMessage)
                                .onSuccess { name -> onShowSnackbar("تم حفظ الفيديو في المعرض ($name)") }
                                .onFailure { err -> onShowSnackbar(err.localizedMessage ?: "تعذر حفظ الفيديو") }
                            isSaving = false
                        }
                    },
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("video_save_button"),
                ) {
                    if (isSaving) {
                        CircularProgressIndicator(color = Color.White, strokeWidth = 2.dp, modifier = Modifier.size(20.dp))
                    } else {
                        Icon(Icons.Rounded.Download, contentDescription = "حفظ الفيديو", tint = Color.White)
                    }
                }

                IconButton(
                    enabled = !isSharing,
                    onClick = {
                        scope.launch {
                            isSharing = true
                            ChatMediaManager.buildShareIntentForChatMedia(context, syntheticMessage)
                                .onSuccess { intent ->
                                    if (context !is android.app.Activity) {
                                        intent.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
                                    }
                                    runCatching { context.startActivity(intent) }
                                        .onFailure { onShowSnackbar("لا يوجد تطبيق متاح لمشاركة الفيديو") }
                                }
                                .onFailure { err -> onShowSnackbar(err.localizedMessage ?: "تعذر مشاركة الفيديو") }
                            isSharing = false
                        }
                    },
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("video_share_button"),
                ) {
                    Icon(Icons.Rounded.Share, contentDescription = "مشاركة الفيديو", tint = Color.White)
                }
            }

            // Bottom playback controls + seekbar + caption
            Column(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .background(
                        Brush.verticalGradient(
                            listOf(Color.Transparent, Color.Black.copy(alpha = 0.84f))
                        )
                    )
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (caption.isNotBlank()) {
                    Text(
                        text = caption,
                        style = MaterialTheme.typography.bodyMedium,
                        color = Color.White,
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                val effectiveMax = totalDurationMs.coerceAtLeast(1L).toFloat()
                val displayedPosMs = if (isSeeking) sliderDragPosMs.toLong() else currentPosMs.coerceAtMost(totalDurationMs.coerceAtLeast(0L))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    IconButton(
                        onClick = {
                            if (exoPlayer.isPlaying) {
                                exoPlayer.pause()
                            } else {
                                exoPlayer.play()
                            }
                        },
                        modifier = Modifier
                            .size(48.dp)
                            .clip(CircleShape)
                            .background(Color.White.copy(alpha = 0.22f))
                            .testTag("video_play_pause_button"),
                    ) {
                        Icon(
                            imageVector = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                            contentDescription = if (isPlaying) "إيقاف مؤقت" else "تشغيل",
                            tint = Color.White,
                            modifier = Modifier.size(26.dp),
                        )
                    }

                    Slider(
                        value = displayedPosMs.toFloat().coerceIn(0f, effectiveMax),
                        onValueChange = {
                            isSeeking = true
                            sliderDragPosMs = it
                        },
                        onValueChangeFinished = {
                            exoPlayer.seekTo(sliderDragPosMs.toLong().coerceAtLeast(0L))
                            isSeeking = false
                        },
                        valueRange = 0f..effectiveMax,
                        colors = SliderDefaults.colors(
                            thumbColor = tokens.accentInk,
                            activeTrackColor = tokens.accentSolid,
                            inactiveTrackColor = Color.White.copy(alpha = 0.35f),
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("video_seek_slider"),
                    )

                    Text(
                        text = "${ChatMediaManager.formatDurationLabel(displayedPosMs)} / ${ChatMediaManager.formatDurationLabel(totalDurationMs)}",
                        style = MaterialTheme.typography.labelSmall,
                        color = Color.White,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }
        }
    }
}

@Composable
fun SupabaseStorageAsyncImage(
    mediaUrl: String?,
    storagePath: String?,
    contentDescription: String?,
    contentScale: ContentScale = ContentScale.Crop,
    sizePx: Int? = null,
    modifier: Modifier = Modifier,
    chatId: String? = null,
    messageId: String? = null,
    loading: @Composable (() -> Unit)? = null,
    error: @Composable ((onRetry: () -> Unit) -> Unit)? = null,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var activeUrl by remember(mediaUrl, storagePath) { mutableStateOf(mediaUrl?.takeIf { it.isNotBlank() }) }
    var attemptedRefresh by remember(mediaUrl, storagePath) { mutableStateOf(false) }
    var refreshBusy by remember(mediaUrl, storagePath) { mutableStateOf(false) }
    var retryCounter by remember(mediaUrl, storagePath) { mutableIntStateOf(0) }

    LaunchedEffect(mediaUrl, storagePath, chatId, messageId) {
        if (activeUrl.isNullOrBlank() && !storagePath.isNullOrBlank()) {
            refreshBusy = true
            activeUrl = ChatMediaManager.resolveFreshDownloadUrl(
                mediaUrl = null,
                storagePath = storagePath,
                forceRefresh = true,
                chatId = chatId,
                messageId = messageId,
            )
            attemptedRefresh = true
            refreshBusy = false
        }
    }

    val modelData = activeUrl
    if (modelData.isNullOrBlank()) {
        if (refreshBusy && loading != null) {
            loading()
        } else if (error != null) {
            error {
                scope.launch {
                    refreshBusy = true
                    activeUrl = ChatMediaManager.resolveFreshDownloadUrl(
                        mediaUrl = null,
                        storagePath = storagePath,
                        forceRefresh = true,
                        chatId = chatId,
                        messageId = messageId,
                    )
                    refreshBusy = false
                    retryCounter++
                }
            }
        }
        return
    }

    val requestBuilder = ImageRequest.Builder(context)
        .data(modelData)
        .setParameter("retry", retryCounter, memoryCacheKey = null)
        .crossfade(true)
    if (sizePx != null && sizePx > 0) {
        requestBuilder.size(sizePx)
    }

    SubcomposeAsyncImage(
        model = requestBuilder.build(),
        contentDescription = contentDescription,
        contentScale = contentScale,
        modifier = modifier,
        onError = {
            if (!attemptedRefresh && !storagePath.isNullOrBlank()) {
                attemptedRefresh = true
                scope.launch {
                    val fresh = ChatMediaManager.resolveFreshDownloadUrl(
                        mediaUrl = null,
                        storagePath = storagePath,
                        forceRefresh = true,
                        chatId = chatId,
                        messageId = messageId,
                    )
                    if (!fresh.isNullOrBlank()) {
                        activeUrl = fresh
                        retryCounter++
                    }
                }
            }
        },
        loading = {
            loading?.invoke()
        },
        error = {
            if (attemptedRefresh || storagePath.isNullOrBlank()) {
                error?.invoke {
                    scope.launch {
                        val fresh = ChatMediaManager.resolveFreshDownloadUrl(
                            mediaUrl = null,
                            storagePath = storagePath,
                            forceRefresh = true,
                            chatId = chatId,
                            messageId = messageId,
                        )
                        if (!fresh.isNullOrBlank()) activeUrl = fresh
                        retryCounter++
                    }
                }
            } else {
                loading?.invoke()
            }
        },
    )
}

