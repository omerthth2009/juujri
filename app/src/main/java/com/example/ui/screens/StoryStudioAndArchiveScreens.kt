package com.example.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.net.Uri
import android.widget.VideoView
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.video.FileOutputOptions
import androidx.camera.video.Quality
import androidx.camera.video.QualitySelector
import androidx.camera.video.Recorder
import androidx.camera.video.Recording
import androidx.camera.video.VideoCapture
import androidx.camera.video.VideoRecordEvent
import androidx.camera.view.PreviewView
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.Archive
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCut
import androidx.compose.material.icons.rounded.Crop
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.FiberManualRecord
import androidx.compose.material.icons.rounded.FlashOff
import androidx.compose.material.icons.rounded.FlashOn
import androidx.compose.material.icons.rounded.FlipCameraAndroid
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.TextFields
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.RangeSlider
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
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
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.media.MediaCompressor
import com.example.data.media.StoryCropAspect
import com.example.data.model.DirectoryUser
import com.example.data.model.StatusBackgroundPreset
import com.example.data.model.StatusItem
import com.example.data.model.StatusType
import com.example.data.model.StoryPrivacy
import com.example.data.model.UiState
import com.example.ui.components.AuroraGlassBackground
import com.example.ui.components.EmptyStatePanel
import com.example.ui.components.FrostedGlassSurface
import com.example.ui.components.FullscreenVideoPlayerDialog
import com.example.ui.components.ManagedVideoPlayer
import com.example.ui.components.GlassGradientButton
import com.example.ui.components.SupabaseStorageAsyncImage
import com.example.ui.components.WesalSubScreenTopBar
import com.example.ui.components.formatChatListTime
import com.example.ui.components.formatDurationMillis
import com.example.ui.theme.ObsidianCanvasBase
import com.example.ui.theme.ObsidianSurfaceElevated
import com.example.ui.theme.LocalWesalColors
import com.example.ui.theme.WesalDimens
import com.example.ui.viewmodel.StatusViewModel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.File

enum class StoryStudioEntry {
    CAMERA_PHOTO,
    CAMERA_VIDEO,
    GALLERY,
}

@Composable
fun StoryStudioDialog(
    viewModel: StatusViewModel,
    initialEntry: StoryStudioEntry = StoryStudioEntry.CAMERA_PHOTO,
    onDismiss: () -> Unit,
    onShowMessage: (String) -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val glass = LocalWesalColors.current
    val directoryUsers by viewModel.directoryUsers.collectAsStateWithLifecycle()
    val profile by viewModel.currentUserProfile.collectAsStateWithLifecycle()
    val isUploadingStory by viewModel.isUploadingStory.collectAsStateWithLifecycle()
    val storyUploadProgress by viewModel.storyUploadProgress.collectAsStateWithLifecycle()
    val storyUploadError by viewModel.storyUploadError.collectAsStateWithLifecycle()

    var videoMode by remember(initialEntry) {
        mutableStateOf(initialEntry == StoryStudioEntry.CAMERA_VIDEO)
    }
    var selectedBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var selectedVideoUri by remember { mutableStateOf<Uri?>(null) }
    var videoDurationMs by remember { mutableLongStateOf(0L) }
    var isProcessing by remember { mutableStateOf(false) }
    val busy = isProcessing || isUploadingStory

    // Crop controls for photo
    var cropAspect by remember { mutableStateOf(StoryCropAspect.ORIGINAL) }
    var panX by remember { mutableFloatStateOf(0.5f) }
    var panY by remember { mutableFloatStateOf(0.5f) }

    // Trim controls for video (milliseconds)
    var trimStartMs by remember { mutableLongStateOf(0L) }
    var trimEndMs by remember { mutableLongStateOf(12_000L) }
    var isPreviewPlaying by remember { mutableStateOf(true) }
    var videoPreviewError by remember(selectedVideoUri) { mutableStateOf<String?>(null) }
    var videoPreviewRetryNonce by remember(selectedVideoUri) { mutableIntStateOf(0) }

    var mediaCaption by remember { mutableStateOf("") }
    var privacyMode by remember(profile?.storyPrivacyDefault) {
        mutableStateOf(profile?.resolvedStoryPrivacy() ?: StoryPrivacy.CONTACTS)
    }
    var selectedExpiryHours by remember { mutableIntStateOf(24) }
    val selectedAudienceIds = remember { mutableStateListOf<String>() }
    var showPrivacyPickerSheet by remember { mutableStateOf(false) }

    val loadPickedMedia: (Uri) -> Unit = { uri ->
        viewModel.clearStoryUploadError()
        scope.launch {
            isProcessing = true
            val mime = context.contentResolver.getType(uri).orEmpty()
            if (mime.startsWith("video/")) {
                val dur = MediaCompressor.readVideoDurationMs(context, uri).coerceAtLeast(1000L)
                videoPreviewError = null
                isPreviewPlaying = true
                selectedVideoUri = uri
                selectedBitmap = null
                videoDurationMs = dur
                trimStartMs = 0L
                trimEndMs = dur.coerceAtMost(12_000L)
            } else {
                MediaCompressor.decodeUriToBitmap(context, uri)
                    .onSuccess { bmp ->
                        selectedBitmap = bmp
                        selectedVideoUri = null
                        cropAspect = StoryCropAspect.ORIGINAL
                        panX = 0.5f
                        panY = 0.5f
                    }
                    .onFailure { err ->
                        onShowMessage(err.localizedMessage ?: "تعذر تحميل الصورة")
                    }
            }
            isProcessing = false
        }
    }

    val mediaPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia(),
        onResult = { uri ->
            if (uri != null) {
                loadPickedMedia(uri)
            } else if (initialEntry == StoryStudioEntry.GALLERY && selectedBitmap == null && selectedVideoUri == null) {
                onDismiss()
            }
        }
    )

    LaunchedEffect(initialEntry) {
        if (initialEntry == StoryStudioEntry.GALLERY) {
            mediaPicker.launch(
                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo)
            )
        }
    }

    Dialog(
        onDismissRequest = {
            if (isUploadingStory) viewModel.cancelStoryUpload()
            viewModel.clearStoryUploadError()
            onDismiss()
        },
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(ObsidianCanvasBase)
                .systemBarsPadding()
                .imePadding(),
        ) {
            when {
                // PHOTO PREVIEW & CROP STAGE
                selectedBitmap != null -> {
                    val bmp = selectedBitmap!!
                    val croppedPreview = remember(bmp, cropAspect, panX, panY) {
                        MediaCompressor.cropBitmapForPreview(bmp, cropAspect, panX, panY)
                    }

                    Column(modifier = Modifier.fillMaxSize()) {
                        // Top bar
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            IconButton(
                                onClick = { selectedBitmap = null },
                                modifier = Modifier
                                    .size(48.dp)
                                    .clip(CircleShape)
                                    .background(Color.White.copy(alpha = 0.14f)),
                            ) {
                                Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "رجوع", tint = Color.White)
                            }

                            TextButton(
                                onClick = { showPrivacyPickerSheet = true },
                                modifier = Modifier
                                    .clip(RoundedCornerShape(18.dp))
                                    .background(Color.White.copy(alpha = 0.14f)),
                            ) {
                                Icon(Icons.Rounded.Lock, contentDescription = null, tint = Color.White, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("${selectedExpiryHours}س • ${privacyMode.labelAr}", color = Color.White)
                            }
                        }

                        // Preview stage
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Image(
                                bitmap = croppedPreview.asImageBitmap(),
                                contentDescription = "معاينة الصورة",
                                contentScale = ContentScale.Fit,
                                modifier = Modifier
                                    .fillMaxSize()
                                    .clip(RoundedCornerShape(24.dp)),
                            )
                        }

                        // Crop Aspect Bar & Pan Sliders
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(Color.Black.copy(alpha = 0.45f))
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Icon(Icons.Rounded.Crop, contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp))
                                Text("قص الصورة", style = MaterialTheme.typography.labelLarge, color = Color.White)
                            }

                            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                items(StoryCropAspect.entries) { aspect ->
                                    val selected = cropAspect == aspect
                                    Surface(
                                        color = if (selected) MaterialTheme.colorScheme.primary else Color.White.copy(alpha = 0.14f),
                                        shape = RoundedCornerShape(16.dp),
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(16.dp))
                                            .clickable {
                                                cropAspect = aspect
                                                if (aspect == StoryCropAspect.ORIGINAL) {
                                                    panX = 0.5f
                                                    panY = 0.5f
                                                }
                                            },
                                    ) {
                                        Text(
                                            text = aspect.labelAr,
                                            style = MaterialTheme.typography.labelMedium,
                                            color = Color.White,
                                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                                        )
                                    }
                                }
                            }

                            if (cropAspect != StoryCropAspect.ORIGINAL) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    Text("موضع القص", style = MaterialTheme.typography.labelSmall, color = Color.White.copy(alpha = 0.8f))
                                    Slider(
                                        value = panX,
                                        onValueChange = { panX = it },
                                        valueRange = 0f..1f,
                                        colors = SliderDefaults.colors(
                                            thumbColor = MaterialTheme.colorScheme.primary,
                                            activeTrackColor = MaterialTheme.colorScheme.primary,
                                        ),
                                        modifier = Modifier.weight(1f),
                                    )
                                    Slider(
                                        value = panY,
                                        onValueChange = { panY = it },
                                        valueRange = 0f..1f,
                                        colors = SliderDefaults.colors(
                                            thumbColor = MaterialTheme.colorScheme.secondary,
                                            activeTrackColor = MaterialTheme.colorScheme.secondary,
                                        ),
                                        modifier = Modifier.weight(1f),
                                    )
                                }
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                OutlinedTextField(
                                    value = mediaCaption,
                                    onValueChange = { mediaCaption = it.take(240) },
                                    placeholder = { Text("أضف تعليقاً اختيارياً…", color = Color.White.copy(alpha = 0.65f)) },
                                    singleLine = true,
                                    shape = RoundedCornerShape(24.dp),
                                    colors = OutlinedTextFieldDefaults.colors(
                                        focusedTextColor = Color.White,
                                        unfocusedTextColor = Color.White,
                                        focusedContainerColor = Color.White.copy(alpha = 0.12f),
                                        unfocusedContainerColor = Color.White.copy(alpha = 0.10f),
                                        focusedBorderColor = MaterialTheme.colorScheme.primary,
                                        unfocusedBorderColor = Color.White.copy(alpha = 0.25f),
                                    ),
                                    modifier = Modifier.weight(1f),
                                )
                                GlassGradientButton(
                                    text = if (busy) "جاري النشر…" else "نشر",
                                    icon = Icons.AutoMirrored.Rounded.Send,
                                    enabled = !busy,
                                    onClick = {
                                        scope.launch {
                                            isProcessing = true
                                            MediaCompressor.cropBitmapToFile(
                                                context = context,
                                                sourceBitmap = bmp,
                                                aspect = cropAspect,
                                                panXFraction = panX,
                                                panYFraction = panY,
                                            ).onSuccess { imageFile ->
                                                val (allowed, excluded) = resolveAudienceLists(privacyMode, selectedAudienceIds)
                                                isProcessing = false
                                                viewModel.postImageStatusFile(
                                                    imageFile = imageFile,
                                                    caption = mediaCaption.trim(),
                                                    privacyMode = privacyMode,
                                                    allowedViewerIds = allowed,
                                                    excludedViewerIds = excluded,
                                                    durationHours = selectedExpiryHours,
                                                ) {
                                                    onDismiss()
                                                }
                                            }.onFailure { err ->
                                                isProcessing = false
                                                onShowMessage(err.localizedMessage ?: "تعذر معالجة الصورة")
                                            }
                                        }
                                    },
                                    modifier = Modifier.testTag("publish_status_button"),
                                )
                            }
                        }
                    }
                }

                // VIDEO PREVIEW & TRIM STAGE
                selectedVideoUri != null -> {
                    val vUri = selectedVideoUri!!
                    val maxDurFloat = videoDurationMs.coerceAtLeast(1000L).toFloat()

                    Column(modifier = Modifier.fillMaxSize()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            IconButton(
                                onClick = { selectedVideoUri = null },
                                modifier = Modifier
                                    .size(48.dp)
                                    .clip(CircleShape)
                                    .background(Color.White.copy(alpha = 0.14f)),
                            ) {
                                Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "رجوع", tint = Color.White)
                            }

                            TextButton(
                                onClick = { showPrivacyPickerSheet = true },
                                modifier = Modifier
                                    .clip(RoundedCornerShape(18.dp))
                                    .background(Color.White.copy(alpha = 0.14f)),
                            ) {
                                Icon(Icons.Rounded.Lock, contentDescription = null, tint = Color.White, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("${selectedExpiryHours}س • ${privacyMode.labelAr}", color = Color.White)
                            }
                        }

                        StoryVideoTrimPreviewBox(
                            videoUri = vUri,
                            trimStartMs = trimStartMs,
                            trimEndMs = trimEndMs,
                            isPreviewPlaying = isPreviewPlaying,
                            previewErrorMessage = videoPreviewError,
                            retryNonce = videoPreviewRetryNonce,
                            onTogglePlayPause = { isPreviewPlaying = !isPreviewPlaying },
                            onPrepared = { videoPreviewError = null },
                            onPlaybackError = { message ->
                                isPreviewPlaying = false
                                videoPreviewError = message
                            },
                            onRetry = {
                                videoPreviewError = null
                                isPreviewPlaying = true
                                videoPreviewRetryNonce += 1
                            },
                            onPickAnotherVideo = {
                                mediaPicker.launch(
                                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo)
                                )
                            },
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp),
                        )

                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(Color.Black.copy(alpha = 0.55f))
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    Icon(Icons.Rounded.ContentCut, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                                    Text("قص الفيديو", style = MaterialTheme.typography.labelLarge, color = Color.White)
                                }
                                Text(
                                    text = "${formatDurationMillis(trimStartMs)} — ${formatDurationMillis(trimEndMs)}",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = Color.White.copy(alpha = 0.85f),
                                )
                            }

                            if (videoDurationMs > 1200L) {
                                RangeSlider(
                                    value = trimStartMs.toFloat().coerceIn(0f, maxDurFloat)..trimEndMs.toFloat().coerceIn(0f, maxDurFloat),
                                    onValueChange = { range ->
                                        val s = range.start.toLong()
                                        var e = range.endInclusive.toLong()
                                        if (e - s < 800L) e = (s + 800L).coerceAtMost(videoDurationMs)
                                        if (e - s > 12_000L) e = s + 12_000L
                                        trimStartMs = s
                                        trimEndMs = e
                                    },
                                    valueRange = 0f..maxDurFloat,
                                    colors = SliderDefaults.colors(
                                        thumbColor = MaterialTheme.colorScheme.primary,
                                        activeTrackColor = MaterialTheme.colorScheme.primary,
                                    ),
                                )
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                OutlinedTextField(
                                    value = mediaCaption,
                                    onValueChange = { mediaCaption = it.take(240) },
                                    placeholder = { Text("أضف تعليقاً اختيارياً…", color = Color.White.copy(alpha = 0.65f)) },
                                    singleLine = true,
                                    shape = RoundedCornerShape(24.dp),
                                    colors = OutlinedTextFieldDefaults.colors(
                                        focusedTextColor = Color.White,
                                        unfocusedTextColor = Color.White,
                                        focusedContainerColor = Color.White.copy(alpha = 0.12f),
                                        unfocusedContainerColor = Color.White.copy(alpha = 0.10f),
                                        focusedBorderColor = MaterialTheme.colorScheme.primary,
                                        unfocusedBorderColor = Color.White.copy(alpha = 0.25f),
                                    ),
                                    modifier = Modifier.weight(1f),
                                )
                                GlassGradientButton(
                                    text = if (busy) "جاري النشر…" else "نشر",
                                    icon = Icons.AutoMirrored.Rounded.Send,
                                    enabled = !busy && videoPreviewError == null,
                                    onClick = {
                                        scope.launch {
                                            isProcessing = true
                                            MediaCompressor.trimVideoToFileWithThumb(
                                                context = context,
                                                uri = vUri,
                                                startMs = trimStartMs,
                                                endMs = trimEndMs,
                                            ).onSuccess { vid ->
                                                val (allowed, excluded) = resolveAudienceLists(privacyMode, selectedAudienceIds)
                                                isProcessing = false
                                                viewModel.postVideoStatusFile(
                                                    videoFile = vid.file,
                                                    thumbnailBase64 = vid.thumbnailBase64,
                                                    caption = mediaCaption.trim(),
                                                    privacyMode = privacyMode,
                                                    allowedViewerIds = allowed,
                                                    excludedViewerIds = excluded,
                                                    durationHours = selectedExpiryHours,
                                                ) {
                                                    onDismiss()
                                                }
                                            }.onFailure { err ->
                                                isProcessing = false
                                                onShowMessage(err.localizedMessage ?: "تعذر معالجة الفيديو")
                                            }
                                        }
                                    },
                                    modifier = Modifier.testTag("publish_status_button"),
                                )
                            }
                        }
                    }
                }

                // FULL-SCREEN CAMERA CAPTURE STAGE
                else -> {
                    CameraXStoryCapturePane(
                        videoMode = videoMode,
                        onVideoModeChange = { videoMode = it },
                        privacyBadge = "${selectedExpiryHours}س • ${privacyMode.labelAr}",
                        onOpenPrivacy = { showPrivacyPickerSheet = true },
                        onOpenGallery = {
                            mediaPicker.launch(
                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo)
                            )
                        },
                        onClose = onDismiss,
                        onPhotoCaptured = { bmp ->
                            selectedBitmap = bmp
                            cropAspect = StoryCropAspect.ORIGINAL
                            panX = 0.5f
                            panY = 0.5f
                        },
                        onVideoCaptured = { uri, durMs ->
                            selectedVideoUri = uri
                            videoDurationMs = durMs
                            trimStartMs = 0L
                            trimEndMs = durMs.coerceAtMost(12_000L)
                        },
                        onError = onShowMessage,
                    )
                }
            }

            if (busy) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color.Black.copy(alpha = 0.52f)),
                    contentAlignment = Alignment.Center,
                ) {
                    FrostedGlassSurface(
                        shape = RoundedCornerShape(WesalDimens.RadiusLg),
                        containerColor = ObsidianSurfaceElevated,
                    ) {
                        Column(
                            modifier = Modifier
                                .padding(horizontal = 24.dp, vertical = 20.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
                            if (isUploadingStory) {
                                val pct = (storyUploadProgress * 100f).toInt().coerceIn(1, 100)
                                Text(
                                    text = "جاري رفع القصة… $pct%",
                                    color = Color.White,
                                    style = MaterialTheme.typography.labelLarge,
                                )
                                LinearProgressIndicator(
                                    progress = { storyUploadProgress.coerceIn(0f, 1f) },
                                    modifier = Modifier.width(180.dp),
                                )
                                OutlinedButton(
                                    onClick = { viewModel.cancelStoryUpload() },
                                    modifier = Modifier.testTag("cancel_story_upload_button"),
                                ) {
                                    Text("إلغاء الرفع", color = Color.White)
                                }
                            } else {
                                Text(
                                    text = "جاري تجهيز الوسائط…",
                                    color = Color.White,
                                    style = MaterialTheme.typography.labelLarge,
                                )
                            }
                        }
                    }
                }
            } else if (!storyUploadError.isNullOrBlank()) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .padding(horizontal = 16.dp, vertical = 68.dp),
                ) {
                    FrostedGlassSurface(
                        shape = RoundedCornerShape(18.dp),
                        containerColor = Color(0xFF3A1318).copy(alpha = 0.94f),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("story_upload_error_banner"),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Text(
                                text = storyUploadError.orEmpty(),
                                color = Color.White,
                                style = MaterialTheme.typography.bodySmall,
                                modifier = Modifier.weight(1f),
                            )
                            TextButton(onClick = { viewModel.clearStoryUploadError() }) {
                                Text("إغلاق", color = Color.White)
                            }
                        }
                    }
                }
            }
        }
    }

    if (showPrivacyPickerSheet) {
        StoryPrivacyAndExpiryDialog(
            privacyMode = privacyMode,
            expiryHours = selectedExpiryHours,
            selectedIds = selectedAudienceIds,
            directoryUsers = directoryUsers,
            onChangePrivacy = { privacyMode = it },
            onChangeExpiry = { selectedExpiryHours = it },
            onToggleAudience = { uid ->
                if (uid in selectedAudienceIds) selectedAudienceIds.remove(uid) else selectedAudienceIds.add(uid)
            },
            onDismiss = { showPrivacyPickerSheet = false },
        )
    }
}

private fun resolveAudienceLists(privacyMode: StoryPrivacy, ids: List<String>): Pair<List<String>, List<String>> {
    return when (privacyMode) {
        StoryPrivacy.CUSTOM -> ids.toList() to emptyList()
        StoryPrivacy.EXCLUDE -> emptyList<String>() to ids.toList()
        else -> emptyList<String>() to emptyList()
    }
}

@Composable
private fun CameraXStoryCapturePane(
    videoMode: Boolean,
    onVideoModeChange: (Boolean) -> Unit,
    privacyBadge: String,
    onOpenPrivacy: () -> Unit,
    onOpenGallery: () -> Unit,
    onClose: () -> Unit,
    onPhotoCaptured: (Bitmap) -> Unit,
    onVideoCaptured: (Uri, Long) -> Unit,
    onError: (String) -> Unit,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()

    var hasCameraPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
        )
    }
    var hasAudioPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        )
    }
    var requestedAudioForVideo by remember { mutableStateOf(false) }
    val permLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions(),
        onResult = { result ->
            hasCameraPermission = result[Manifest.permission.CAMERA] == true ||
                ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
            hasAudioPermission = result[Manifest.permission.RECORD_AUDIO] == true ||
                ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        }
    )

    LaunchedEffect(hasCameraPermission, videoMode) {
        if (hasCameraPermission && videoMode && !hasAudioPermission && !requestedAudioForVideo) {
            requestedAudioForVideo = true
            permLauncher.launch(arrayOf(Manifest.permission.RECORD_AUDIO))
        }
    }

    var useFrontCamera by remember { mutableStateOf(false) }
    var torchEnabled by remember { mutableStateOf(false) }
    var hasFlashUnit by remember { mutableStateOf(false) }
    var boundCamera by remember { mutableStateOf<Camera?>(null) }

    var isRecording by remember { mutableStateOf(false) }
    var recordingSeconds by remember { mutableIntStateOf(0) }
    var activeRecording by remember { mutableStateOf<Recording?>(null) }
    var imageCaptureRef by remember { mutableStateOf<ImageCapture?>(null) }
    var videoCaptureRef by remember { mutableStateOf<VideoCapture<Recorder>?>(null) }
    val previewView = remember { PreviewView(context) }

    LaunchedEffect(isRecording) {
        if (isRecording) {
            recordingSeconds = 0
            while (isRecording) {
                delay(1000L)
                recordingSeconds++
            }
        }
    }

    LaunchedEffect(hasCameraPermission, useFrontCamera, videoMode) {
        if (!hasCameraPermission) return@LaunchedEffect
        val providerFuture = ProcessCameraProvider.getInstance(context)
        providerFuture.addListener({
            runCatching {
                val provider = providerFuture.get()
                provider.unbindAll()
                val selector = if (useFrontCamera) CameraSelector.DEFAULT_FRONT_CAMERA else CameraSelector.DEFAULT_BACK_CAMERA
                val preview = Preview.Builder().build().also {
                    it.setSurfaceProvider(previewView.surfaceProvider)
                }
                val cam = if (videoMode) {
                    val recorder = Recorder.Builder()
                        .setQualitySelector(QualitySelector.from(Quality.LOWEST))
                        .build()
                    val vCap = VideoCapture.withOutput(recorder)
                    videoCaptureRef = vCap
                    imageCaptureRef = null
                    provider.bindToLifecycle(lifecycleOwner, selector, preview, vCap)
                } else {
                    val iCap = ImageCapture.Builder().build()
                    imageCaptureRef = iCap
                    videoCaptureRef = null
                    provider.bindToLifecycle(lifecycleOwner, selector, preview, iCap)
                }
                boundCamera = cam
                hasFlashUnit = cam.cameraInfo.hasFlashUnit() && !useFrontCamera
                torchEnabled = false
                cam.cameraControl.enableTorch(false)
            }.onFailure { err ->
                onError(err.localizedMessage ?: "تعذر تشغيل الكاميرا")
            }
        }, ContextCompat.getMainExecutor(context))
    }

    DisposableEffect(Unit) {
        onDispose {
            runCatching { activeRecording?.stop() }
        }
    }

    if (!hasCameraPermission) {
        Box(modifier = Modifier.fillMaxSize()) {
            IconButton(
                onClick = onClose,
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(14.dp)
                    .size(48.dp)
                    .clip(CircleShape)
                    .background(Color.White.copy(alpha = 0.14f)),
            ) {
                Icon(Icons.Rounded.Close, contentDescription = "إغلاق", tint = Color.White)
            }
            Box(modifier = Modifier.align(Alignment.Center)) {
                EmptyStatePanel(
                    icon = Icons.Rounded.CameraAlt,
                    title = "صلاحية الكاميرا مطلوبة",
                    subtitle = "امنح تطبيق وصال إذن الكاميرا لالتقاط صور أو مقاطع فيديو للقصص.",
                    actionLabel = "منح صلاحية الكاميرا",
                    actionIcon = Icons.Rounded.CameraAlt,
                    onActionClick = {
                        permLauncher.launch(arrayOf(Manifest.permission.CAMERA, Manifest.permission.RECORD_AUDIO))
                    },
                )
            }
        }
        return
    }

    Box(modifier = Modifier.fillMaxSize()) {
        AndroidView(
            factory = { previewView },
            modifier = Modifier.fillMaxSize(),
        )

        // Top Camera Controls Row
        Row(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            IconButton(
                onClick = onClose,
                modifier = Modifier
                    .size(48.dp)
                    .clip(CircleShape)
                    .background(Color.Black.copy(alpha = 0.45f)),
            ) {
                Icon(Icons.Rounded.Close, contentDescription = "إغلاق", tint = Color.White)
            }

            if (isRecording) {
                Surface(
                    color = MaterialTheme.colorScheme.error,
                    shape = RoundedCornerShape(18.dp),
                ) {
                    Text(
                        text = "● 00:${recordingSeconds.toString().padStart(2, '0')}",
                        color = Color.White,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
                    )
                }
            } else {
                TextButton(
                    onClick = onOpenPrivacy,
                    modifier = Modifier
                        .clip(RoundedCornerShape(18.dp))
                        .background(Color.Black.copy(alpha = 0.45f)),
                ) {
                    Icon(Icons.Rounded.Lock, contentDescription = null, tint = Color.White, modifier = Modifier.size(15.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(privacyBadge, color = Color.White, style = MaterialTheme.typography.labelMedium)
                }
            }

            if (hasFlashUnit) {
                IconButton(
                    onClick = {
                        val next = !torchEnabled
                        torchEnabled = next
                        runCatching { boundCamera?.cameraControl?.enableTorch(next) }
                    },
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .background(if (torchEnabled) MaterialTheme.colorScheme.primary else Color.Black.copy(alpha = 0.45f)),
                ) {
                    Icon(
                        imageVector = if (torchEnabled) Icons.Rounded.FlashOn else Icons.Rounded.FlashOff,
                        contentDescription = if (torchEnabled) "إيقاف الفلاش" else "تشغيل الفلاش",
                        tint = Color.White,
                    )
                }
            } else {
                Spacer(modifier = Modifier.size(48.dp))
            }
        }

        // Bottom Capture Bar (Mode Switcher + Gallery + Shutter + Flip Camera)
        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .background(Color.Black.copy(alpha = 0.42f))
                .padding(horizontal = 20.dp, vertical = 18.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier
                    .clip(RoundedCornerShape(22.dp))
                    .background(Color.Black.copy(alpha = 0.45f))
                    .padding(4.dp),
            ) {
                listOf(false to "صورة", true to "فيديو").forEach { (isVid, label) ->
                    val sel = videoMode == isVid
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(18.dp))
                            .background(if (sel) MaterialTheme.colorScheme.primary else Color.Transparent)
                            .clickable(enabled = !isRecording) { onVideoModeChange(isVid) }
                            .padding(horizontal = 20.dp, vertical = 8.dp),
                    ) {
                        Text(label, color = Color.White, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(
                    onClick = { if (!isRecording) onOpenGallery() },
                    modifier = Modifier
                        .size(52.dp)
                        .clip(CircleShape)
                        .background(Color.White.copy(alpha = 0.16f)),
                ) {
                    Icon(Icons.Rounded.PhotoLibrary, contentDescription = "اختيار من المعرض", tint = Color.White, modifier = Modifier.size(26.dp))
                }

                Box(
                    modifier = Modifier
                        .size(76.dp)
                        .clip(CircleShape)
                        .background(if (isRecording) MaterialTheme.colorScheme.error else Color.White)
                        .border(4.dp, Color.White.copy(alpha = 0.55f), CircleShape)
                        .clickable {
                            if (!videoMode) {
                                val ic = imageCaptureRef ?: return@clickable
                                val file = File(context.cacheDir, "story_cam_${System.currentTimeMillis()}.jpg")
                                val opts = ImageCapture.OutputFileOptions.Builder(file).build()
                                ic.takePicture(
                                    opts,
                                    ContextCompat.getMainExecutor(context),
                                    object : ImageCapture.OnImageSavedCallback {
                                        override fun onImageSaved(outputFileResults: ImageCapture.OutputFileResults) {
                                            scope.launch {
                                                MediaCompressor.decodeUriToBitmap(context, Uri.fromFile(file))
                                                    .onSuccess(onPhotoCaptured)
                                                    .onFailure { onError(it.localizedMessage ?: "تعذر التقاط الصورة") }
                                            }
                                        }

                                        override fun onError(exception: ImageCaptureException) {
                                            onError(exception.localizedMessage ?: "تعذر التقاط الصورة")
                                        }
                                    },
                                )
                            } else {
                                if (isRecording) {
                                    activeRecording?.stop()
                                    isRecording = false
                                } else {
                                    val vc = videoCaptureRef ?: return@clickable
                                    val file = File(context.cacheDir, "story_vid_${System.currentTimeMillis()}.mp4")
                                    val outOpts = FileOutputOptions.Builder(file)
                                        .setFileSizeLimit(12_000_000L)
                                        .setDurationLimitMillis(12_000L)
                                        .build()
                                    val pending = vc.output.prepareRecording(context, outOpts)
                                    if (hasAudioPermission) {
                                        pending.withAudioEnabled()
                                    }
                                    isRecording = true
                                    activeRecording = pending.start(ContextCompat.getMainExecutor(context)) { event ->
                                        if (event is VideoRecordEvent.Finalize) {
                                            isRecording = false
                                            if (!event.hasError() || file.length() > 1024L) {
                                                scope.launch {
                                                    val uri = Uri.fromFile(file)
                                                    val dur = MediaCompressor.readVideoDurationMs(context, uri).coerceAtLeast(1000L)
                                                    onVideoCaptured(uri, dur)
                                                }
                                            } else {
                                                onError("تعذر تسجيل مقطع الفيديو")
                                            }
                                        }
                                    }
                                }
                            }
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = when {
                            isRecording -> Icons.Rounded.Stop
                            videoMode -> Icons.Rounded.FiberManualRecord
                            else -> Icons.Rounded.CameraAlt
                        },
                        contentDescription = if (videoMode) "تسجيل فيديو" else "التقاط صورة",
                        tint = if (isRecording) Color.White else MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(32.dp),
                    )
                }

                IconButton(
                    onClick = { if (!isRecording) useFrontCamera = !useFrontCamera },
                    modifier = Modifier
                        .size(52.dp)
                        .clip(CircleShape)
                        .background(Color.White.copy(alpha = 0.16f)),
                ) {
                    Icon(Icons.Rounded.FlipCameraAndroid, contentDescription = "تبديل الكاميرا", tint = Color.White, modifier = Modifier.size(26.dp))
                }
            }
        }
    }
}

@Composable
fun StoryPrivacyAndExpiryDialog(
    privacyMode: StoryPrivacy,
    expiryHours: Int,
    selectedIds: List<String>,
    directoryUsers: List<DirectoryUser>,
    onChangePrivacy: (StoryPrivacy) -> Unit,
    onChangeExpiry: (Int) -> Unit,
    onToggleAudience: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val glass = LocalWesalColors.current
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = glass.glassHigh,
        title = { Text("خصوصية القصة ومدة البقاء") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text("مدة بقاء القصة", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    listOf(12, 24, 48).forEach { hrs ->
                        val sel = expiryHours == hrs
                        FrostedGlassSurface(
                            shape = RoundedCornerShape(14.dp),
                            containerColor = if (sel) MaterialTheme.colorScheme.primary else glass.glassMedium,
                            onClick = { onChangeExpiry(hrs) },
                            modifier = Modifier.weight(1f),
                        ) {
                            Text(
                                text = "$hrs ساعة",
                                style = MaterialTheme.typography.labelLarge,
                                color = if (sel) Color.White else MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 8.dp),
                            )
                        }
                    }
                }

                HorizontalDivider(color = glass.glassBorderSubtle.copy(alpha = 0.2f))
                Text("من يمكنه المشاهدة؟", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)

                StoryPrivacy.entries.forEach { mode ->
                    val sel = privacyMode == mode
                    FrostedGlassSurface(
                        shape = RoundedCornerShape(14.dp),
                        containerColor = if (sel) MaterialTheme.colorScheme.primary.copy(alpha = 0.14f) else glass.glassLow,
                        onClick = { onChangePrivacy(mode) },
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(10.dp),
                        ) {
                            Text(
                                text = mode.labelAr,
                                style = MaterialTheme.typography.titleSmall,
                                color = if (sel) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                                fontWeight = FontWeight.Bold,
                            )
                            Text(mode.descriptionAr, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }

                if (privacyMode == StoryPrivacy.CUSTOM || privacyMode == StoryPrivacy.EXCLUDE) {
                    Text(
                        text = if (privacyMode == StoryPrivacy.CUSTOM) "حدد المسموح لهم:" else "حدد المستثنين:",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary,
                    )
                    directoryUsers.take(25).forEach { user ->
                        val checked = user.uid in selectedIds
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .clickable { onToggleAudience(user.uid) }
                                .padding(vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Checkbox(checked = checked, onCheckedChange = { onToggleAudience(user.uid) })
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(user.displayName, style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("تم") }
        },
    )
}

@Composable
fun StoryArchiveScreen(
    viewModel: StatusViewModel,
    onBack: () -> Unit,
    onShowMessage: (String) -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val glass = LocalWesalColors.current
    val snackbarHostState = remember { SnackbarHostState() }
    val archiveState by viewModel.myArchiveState.collectAsStateWithLifecycle()

    var editingStory by remember { mutableStateOf<StatusItem?>(null) }
    var playingVideoStory by remember { mutableStateOf<StatusItem?>(null) }
    var viewingImageStory by remember { mutableStateOf<StatusItem?>(null) }
    var deleteConfirmStory by remember { mutableStateOf<StatusItem?>(null) }

    LaunchedEffect(Unit) {
        viewModel.events.collect { msg ->
            onShowMessage(msg)
            snackbarHostState.showSnackbar(msg)
        }
    }

    BackHandler(onBack = onBack)

    AuroraGlassBackground {
        Scaffold(
            snackbarHost = { SnackbarHost(snackbarHostState) },
            contentWindowInsets = WindowInsets(0, 0, 0, 0),
            containerColor = Color.Transparent,
            contentColor = MaterialTheme.colorScheme.onBackground,
            topBar = {
                WesalSubScreenTopBar(
                    title = "أرشيف قصصي",
                    onBack = onBack,
                )
            },
        ) { innerPadding ->
            when (val state = archiveState) {
                is UiState.Loading -> {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator()
                    }
                }
                is UiState.Error -> {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        EmptyStatePanel(
                            icon = Icons.Rounded.Archive,
                            title = "تعذر تحميل الأرشيف",
                            subtitle = state.message,
                            isError = true,
                        )
                    }
                }
                is UiState.Success -> {
                    val archivedStories = remember(state.data) {
                        state.data.filter {
                            it.resolvedType() in setOf(StatusType.TEXT, StatusType.IMAGE, StatusType.VIDEO)
                        }
                    }
                    if (archivedStories.isEmpty()) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(top = innerPadding.calculateTopPadding()),
                            contentAlignment = Alignment.Center,
                        ) {
                            EmptyStatePanel(
                                icon = Icons.Rounded.Archive,
                                title = "الأرشيف فارغ",
                                subtitle = "ستظهر هنا حالاتك النصية والقصص النشطة والمؤرشفة لإعادة نشرها أو إدارتها.",
                            )
                        }
                    } else {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(top = innerPadding.calculateTopPadding())
                                .navigationBarsPadding(),
                            contentAlignment = Alignment.TopCenter,
                        ) {
                            LazyColumn(
                                modifier = Modifier
                                    .fillMaxHeight()
                                    .widthIn(max = 720.dp)
                                    .fillMaxWidth(),
                                contentPadding = PaddingValues(16.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                items(archivedStories, key = { it.id }) { story ->
                                    var menuExpanded by remember(story.id) { mutableStateOf(false) }

                                    FrostedGlassSurface(
                                        shape = RoundedCornerShape(WesalDimens.RadiusLg),
                                        containerColor = glass.glassHigh,
                                        elevation = 0.dp,
                                    onClick = {
                                        val hasMedia = !story.mediaUrl.isNullOrBlank() ||
                                            !story.storagePath.isNullOrBlank() ||
                                            !story.mediaBase64.isNullOrBlank()
                                        when {
                                            story.resolvedType() == StatusType.TEXT -> viewingImageStory = story
                                            story.resolvedType() == StatusType.VIDEO && hasMedia -> playingVideoStory = story
                                            hasMedia -> viewingImageStory = story
                                        }
                                    },
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(14.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(60.dp)
                                                .clip(RoundedCornerShape(16.dp))
                                                .background(
                                                    if (story.resolvedType() == StatusType.TEXT) {
                                                        Brush.linearGradient(statusPresetGradientColors(StatusBackgroundPreset.fromId(story.backgroundPreset)))
                                                    } else {
                                                        Brush.linearGradient(
                                                            listOf(
                                                                MaterialTheme.colorScheme.primary.copy(alpha = 0.14f),
                                                                MaterialTheme.colorScheme.primary.copy(alpha = 0.14f),
                                                            )
                                                        )
                                                    }
                                                ),
                                            contentAlignment = Alignment.Center,
                                        ) {
                                            when (story.resolvedType()) {
                                                StatusType.TEXT -> {
                                                    Icon(Icons.Rounded.TextFields, contentDescription = "حالة نصية", tint = Color.White, modifier = Modifier.size(26.dp))
                                                }
                                                StatusType.IMAGE -> {
                                                    if (!story.mediaUrl.isNullOrBlank() || !story.storagePath.isNullOrBlank()) {
                                                        SupabaseStorageAsyncImage(
                                                            mediaUrl = story.mediaUrl,
                                                            storagePath = story.storagePath,
                                                            contentDescription = "صورة القصة",
                                                            contentScale = ContentScale.Crop,
                                                            modifier = Modifier.fillMaxSize(),
                                                        )
                                                    } else {
                                                        val bmp by produceState(
                                                            initialValue = MediaCompressor.getCachedBitmap(story.mediaBase64),
                                                            story.mediaBase64,
                                                        ) {
                                                            value = MediaCompressor.decodeBase64ToBitmapAsync(story.mediaBase64)
                                                        }
                                                        val readyBmp = bmp
                                                        if (readyBmp != null) {
                                                            Image(readyBmp.asImageBitmap(), contentDescription = "صورة القصة", contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                                                        }
                                                    }
                                                }
                                                StatusType.VIDEO -> {
                                                    val thumb by produceState(
                                                        initialValue = MediaCompressor.getCachedBitmap(story.thumbnailBase64),
                                                        story.thumbnailBase64,
                                                    ) {
                                                        value = MediaCompressor.decodeBase64ToBitmapAsync(story.thumbnailBase64)
                                                    }
                                                    val readyThumb = thumb
                                                    if (readyThumb != null) {
                                                        Image(readyThumb.asImageBitmap(), contentDescription = "فيديو القصة", contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                                                    }
                                                    Icon(Icons.Rounded.PlayArrow, contentDescription = null, tint = Color.White, modifier = Modifier.size(28.dp))
                                                }
                                            }
                                        }

                                        Spacer(modifier = Modifier.width(12.dp))

                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = story.caption?.ifBlank { null } ?: when (story.resolvedType()) {
                                                    StatusType.TEXT -> "حالة نصية"
                                                    StatusType.VIDEO -> "قصة فيديو"
                                                    StatusType.IMAGE -> "قصة صورة"
                                                },
                                                style = MaterialTheme.typography.titleSmall,
                                                fontWeight = FontWeight.Bold,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                            Text(
                                                text = "${formatChatListTime(story.createdAt)} • ${story.resolvedPrivacy().labelAr}",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            )
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                            ) {
                                                Icon(Icons.Rounded.Visibility, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(14.dp))
                                                Text(
                                                    text = "${(story.viewerIds.size - 1).coerceAtLeast(0)} مشاهدة",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.primary,
                                                )
                                                Text(
                                                    text = if (story.archived) "• مؤرشفة" else "• نشطة",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = if (story.archived) MaterialTheme.colorScheme.onSurfaceVariant else glass.onlinePulse,
                                                )
                                            }
                                        }

                                        // Clean 3-dot overflow menu (NO exposed red trash icon)
                                        Box {
                                            IconButton(
                                                onClick = { menuExpanded = true },
                                                modifier = Modifier
                                                    .size(48.dp)
                                                    .testTag("archive_story_menu_${story.id}"),
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Rounded.MoreVert,
                                                    contentDescription = "خيارات القصة",
                                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                                )
                                            }
                                            DropdownMenu(
                                                expanded = menuExpanded,
                                                onDismissRequest = { menuExpanded = false },
                                                containerColor = glass.glassHigh,
                                            ) {
                                                DropdownMenuItem(
                                                    text = { Text("عرض القصة") },
                                                    leadingIcon = { Icon(Icons.Rounded.Visibility, contentDescription = null) },
                                                    onClick = {
                                                        menuExpanded = false
                                                        if (story.resolvedType() == StatusType.VIDEO) playingVideoStory = story
                                                        else viewingImageStory = story
                                                    },
                                                )
                                                DropdownMenuItem(
                                                    text = { Text("مشاركة") },
                                                    leadingIcon = { Icon(Icons.Rounded.Share, contentDescription = null) },
                                                    onClick = {
                                                        menuExpanded = false
                                                        if (story.resolvedType() == StatusType.TEXT) {
                                                            shareTextStatus(context, story.caption.orEmpty())
                                                        } else {
                                                            scope.launch {
                                                                MediaCompressor.shareStatusMediaAsync(context, story).onFailure {
                                                                    snackbarHostState.showSnackbar("تعذرت مشاركة القصة")
                                                                }
                                                            }
                                                        }
                                                    },
                                                )
                                                if (story.resolvedType() != StatusType.TEXT) {
                                                    DropdownMenuItem(
                                                        text = { Text("حفظ في الجهاز") },
                                                        leadingIcon = { Icon(Icons.Rounded.Download, contentDescription = null) },
                                                        onClick = {
                                                            menuExpanded = false
                                                            scope.launch {
                                                                MediaCompressor.saveStatusMediaToDevice(context, story)
                                                                    .onSuccess { msg -> snackbarHostState.showSnackbar(msg) }
                                                                    .onFailure { snackbarHostState.showSnackbar("تعذر الحفظ في الجهاز") }
                                                            }
                                                        },
                                                    )
                                                }
                                                DropdownMenuItem(
                                                    text = { Text("تعديل الوصف والخصوصية") },
                                                    leadingIcon = { Icon(Icons.Rounded.Edit, contentDescription = null) },
                                                    onClick = {
                                                        menuExpanded = false
                                                        editingStory = story
                                                    },
                                                )
                                                DropdownMenuItem(
                                                    text = { Text("إعادة نشر 24 ساعة") },
                                                    leadingIcon = { Icon(Icons.Rounded.Restore, contentDescription = null, tint = MaterialTheme.colorScheme.primary) },
                                                    onClick = {
                                                        menuExpanded = false
                                                        viewModel.updateStoryMetadata(
                                                            statusId = story.id,
                                                            caption = story.caption.orEmpty(),
                                                            privacyMode = story.resolvedPrivacy(),
                                                            allowedViewerIds = story.allowedViewerIds,
                                                            excludedViewerIds = story.excludedViewerIds,
                                                            archived = false,
                                                        )
                                                    },
                                                )
                                                DropdownMenuItem(
                                                    text = { Text("حذف", color = MaterialTheme.colorScheme.error) },
                                                    leadingIcon = { Icon(Icons.Rounded.Delete, contentDescription = null, tint = MaterialTheme.colorScheme.error) },
                                                    onClick = {
                                                        menuExpanded = false
                                                        deleteConfirmStory = story
                                                    },
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
    }

    val confirmDel = deleteConfirmStory
    if (confirmDel != null) {
        AlertDialog(
            onDismissRequest = { deleteConfirmStory = null },
            containerColor = glass.glassHigh,
            title = { Text("حذف القصة نهائياً؟") },
            text = { Text("لا يمكن التراجع عن حذف هذه القصة من أرشيفك.") },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.deleteStatus(confirmDel.id)
                        deleteConfirmStory = null
                    },
                ) { Text("حذف", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = {
                TextButton(onClick = { deleteConfirmStory = null }) { Text("إلغاء") }
            },
        )
    }

    val editTarget = editingStory
    if (editTarget != null) {
        var captionInput by remember(editTarget.id) { mutableStateOf(editTarget.caption.orEmpty()) }
        var priv by remember(editTarget.id) { mutableStateOf(editTarget.resolvedPrivacy()) }

        AlertDialog(
            onDismissRequest = { editingStory = null },
            containerColor = glass.glassHigh,
            title = { Text("تعديل القصة") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = captionInput,
                        onValueChange = { captionInput = it.take(240) },
                        label = { Text("التعليق") },
                        maxLines = 3,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Text("الخصوصية", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                    StoryPrivacy.entries.forEach { mode ->
                        val sel = priv == mode
                        FrostedGlassSurface(
                            shape = RoundedCornerShape(12.dp),
                            containerColor = if (sel) MaterialTheme.colorScheme.primary.copy(alpha = 0.14f) else glass.glassLow,
                            onClick = { priv = mode },
                        ) {
                            Text(
                                text = mode.labelAr,
                                style = MaterialTheme.typography.labelLarge,
                                color = if (sel) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(10.dp),
                            )
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.updateStoryMetadata(
                            statusId = editTarget.id,
                            caption = captionInput.trim(),
                            privacyMode = priv,
                            allowedViewerIds = editTarget.allowedViewerIds,
                            excludedViewerIds = editTarget.excludedViewerIds,
                            archived = editTarget.archived,
                        ) {
                            editingStory = null
                        }
                    },
                ) { Text("حفظ") }
            },
            dismissButton = {
                TextButton(onClick = { editingStory = null }) { Text("إلغاء") }
            },
        )
    }

    val imgStory = viewingImageStory
    if (imgStory != null) {
        val bmp by produceState(
            initialValue = MediaCompressor.getCachedBitmap(imgStory.mediaBase64),
            imgStory.mediaBase64,
        ) {
            value = MediaCompressor.decodeBase64ToBitmapAsync(imgStory.mediaBase64)
        }
        Dialog(onDismissRequest = { viewingImageStory = null }, properties = DialogProperties(usePlatformDefaultWidth = false)) {
            androidx.compose.runtime.CompositionLocalProvider(
                com.example.ui.components.LocalWesalSky provides null,
                com.example.ui.components.LocalWesalInsideSkySource provides false,
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .systemBarsPadding()
                        .then(
                            if (imgStory.resolvedType() == StatusType.TEXT) {
                                Modifier
                                    .background(Brush.linearGradient(statusPresetGradientColors(StatusBackgroundPreset.fromId(imgStory.backgroundPreset))))
                                    .padding(32.dp)
                            } else {
                                Modifier.background(Color.Black)
                            }
                        )
                        .clickable { viewingImageStory = null },
                    contentAlignment = Alignment.Center,
                ) {
                    val readyBmp = bmp
                    if (imgStory.resolvedType() == StatusType.TEXT) {
                        Text(
                            text = imgStory.caption.orEmpty(),
                            style = MaterialTheme.typography.headlineMedium,
                            fontWeight = FontWeight.ExtraBold,
                            color = Color.White,
                            textAlign = TextAlign.Center,
                            lineHeight = 36.sp,
                        )
                    } else if (!imgStory.mediaUrl.isNullOrBlank() || !imgStory.storagePath.isNullOrBlank()) {
                        SupabaseStorageAsyncImage(
                            mediaUrl = imgStory.mediaUrl,
                            storagePath = imgStory.storagePath,
                            contentDescription = "صورة القصة",
                            contentScale = ContentScale.Fit,
                            modifier = Modifier.fillMaxSize(),
                        )
                    } else if (readyBmp != null) {
                        Image(readyBmp.asImageBitmap(), contentDescription = "صورة القصة", contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize())
                    }
                    IconButton(
                        onClick = { viewingImageStory = null },
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(16.dp)
                            .size(com.example.ui.theme.WesalDimens.TouchMin),
                    ) {
                        Icon(Icons.Rounded.Close, contentDescription = "إغلاق", tint = Color.White)
                    }
                }
            }
        }
    }

    val videoStory = playingVideoStory
    if (videoStory != null && (!videoStory.mediaUrl.isNullOrBlank() || !videoStory.storagePath.isNullOrBlank() || !videoStory.mediaBase64.isNullOrBlank())) {
        FullscreenVideoPlayerDialog(
            videoBase64 = videoStory.mediaBase64.orEmpty(),
            videoUrl = videoStory.mediaUrl,
            storagePath = videoStory.storagePath,
            cacheKey = "story_${videoStory.id}",
            caption = videoStory.caption.orEmpty(),
            onDismiss = { playingVideoStory = null },
        )
    }
}

@Composable
internal fun StoryVideoTrimPreviewBox(
    videoUri: Uri,
    trimStartMs: Long,
    trimEndMs: Long,
    isPreviewPlaying: Boolean,
    previewErrorMessage: String?,
    retryNonce: Int,
    onTogglePlayPause: () -> Unit,
    onPrepared: () -> Unit,
    onPlaybackError: (String) -> Unit,
    onRetry: () -> Unit,
    onPickAnotherVideo: (() -> Unit)?,
    modifier: Modifier = Modifier,
    onVideoViewReady: ((VideoView?) -> Unit)? = null,
) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(24.dp))
            .background(Color.Black),
        contentAlignment = Alignment.Center,
    ) {
        var videoViewRef by remember(videoUri, retryNonce) { mutableStateOf<VideoView?>(null) }
        LaunchedEffect(videoUri, retryNonce, trimStartMs, trimEndMs, isPreviewPlaying, previewErrorMessage) {
            if (previewErrorMessage != null) return@LaunchedEffect
            val vv = videoViewRef ?: return@LaunchedEffect
            runCatching {
                val pos = vv.currentPosition.toLong()
                if (pos < trimStartMs || pos >= trimEndMs) {
                    vv.seekTo(trimStartMs.toInt())
                }
            }
            while (isPreviewPlaying) {
                delay(140L)
                val activeVv = videoViewRef ?: break
                val pos = runCatching { activeVv.currentPosition.toLong() }.getOrDefault(0L)
                if (pos >= trimEndMs || pos < trimStartMs - 250L) {
                    runCatching { activeVv.seekTo(trimStartMs.toInt()) }
                }
            }
        }
        ManagedVideoPlayer(
            videoKey = "$videoUri#$retryNonce",
            paused = !isPreviewPlaying || previewErrorMessage != null,
            seekToMs = trimStartMs,
            looping = true,
            onPreparedPlayer = { onPrepared() },
            onVideoViewReady = { vv ->
                videoViewRef = vv
                onVideoViewReady?.invoke(vv)
            },
            onError = { _, _ ->
                onPlaybackError("تعذر تشغيل معاينة الفيديو")
            },
            configureSource = { vv -> vv.setVideoURI(videoUri) },
            modifier = Modifier.fillMaxSize(),
        )

        if (previewErrorMessage != null) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.82f))
                    .padding(24.dp)
                    .testTag("story_trim_video_error"),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically),
            ) {
                Icon(
                    imageVector = Icons.Rounded.ErrorOutline,
                    contentDescription = "خطأ في معاينة الفيديو",
                    tint = MaterialTheme.colorScheme.error,
                    modifier = Modifier.size(44.dp),
                )
                Text(
                    text = previewErrorMessage,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = Color.White,
                    textAlign = TextAlign.Center,
                )
                Text(
                    text = "تأكد من سلامة ملف الفيديو أو اختر مقطعاً آخر.",
                    style = MaterialTheme.typography.bodySmall,
                    color = Color.White.copy(alpha = 0.78f),
                    textAlign = TextAlign.Center,
                )
                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    GlassGradientButton(
                        text = "إعادة المحاولة",
                        icon = Icons.Rounded.Refresh,
                        onClick = onRetry,
                        modifier = Modifier.testTag("story_trim_video_retry_button"),
                    )
                    if (onPickAnotherVideo != null) {
                        OutlinedButton(
                            onClick = onPickAnotherVideo,
                            border = androidx.compose.foundation.BorderStroke(1.dp, Color.White.copy(alpha = 0.35f)),
                            modifier = Modifier.testTag("story_trim_video_pick_another_button"),
                        ) {
                            Text("اختيار فيديو آخر", color = Color.White)
                        }
                    }
                }
            }
        } else {
            IconButton(
                onClick = onTogglePlayPause,
                modifier = Modifier
                    .align(Alignment.Center)
                    .size(58.dp)
                    .clip(CircleShape)
                    .background(Color.Black.copy(alpha = 0.45f))
                    .testTag("story_trim_video_play_pause_button"),
            ) {
                Icon(
                    imageVector = if (isPreviewPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                    contentDescription = if (isPreviewPlaying) "إيقاف مؤقت" else "تشغيل",
                    tint = Color.White,
                    modifier = Modifier.size(32.dp),
                )
            }
        }
    }
}

