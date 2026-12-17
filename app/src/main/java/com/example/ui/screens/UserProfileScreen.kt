package com.example.ui.screens

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Badge
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CloudDone
import androidx.compose.material.icons.rounded.CloudUpload
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Mood
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PhotoCamera
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.SubcomposeAsyncImage
import coil.request.ImageRequest
import com.example.data.media.MediaCompressor
import com.example.data.model.AvatarFramePreset
import com.example.data.model.PresenceStatus
import com.example.data.model.PrivateUser
import com.example.data.model.ProfileBadgePreset
import com.example.data.model.ProfileThemePreset
import com.example.data.model.UiState
import com.example.ui.components.AuroraGlassBackground
import com.example.ui.components.EmptyStatePanel
import com.example.ui.components.FrostedGlassSurface
import com.example.ui.components.FullscreenAvatarViewerDialog
import com.example.ui.components.WesalAvatar
import com.example.ui.components.WesalBrandLogoBadge
import com.example.ui.components.WesalProfileBadgeIcon
import com.example.ui.components.WesalRiveConnectivityIndicator
import com.example.ui.components.WesalSkyProvider
import com.example.ui.components.WesalSkySourceContainer
import com.example.ui.components.WesalSubScreenTopBar
import com.example.ui.components.wesalInteractiveTilt
import com.example.ui.theme.LocalWesalColors
import com.example.ui.theme.WesalDimens
import com.example.ui.viewmodel.UserProfileSaveState
import com.example.ui.viewmodel.UserProfileViewModel
import kotlin.math.roundToInt

private val QUICK_STATUS_SUGGESTIONS = listOf(
    "متاح على وصال",
    "في اجتماع حالياً",
    "أعمل على مشروع جديد",
    "متاح للمحادثة",
)

@Composable
fun UserProfileScreen(
    viewModel: UserProfileViewModel,
    onBack: () -> Unit,
    onShowMessage: (String) -> Unit = {},
) {
    val profileState by viewModel.profileState.collectAsStateWithLifecycle()
    val saveState by viewModel.saveState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(Unit) {
        viewModel.events.collect { msg ->
            onShowMessage(msg)
            snackbarHostState.showSnackbar(msg)
        }
    }

    BackHandler(onBack = onBack)

    UserProfileContent(
        profileState = profileState,
        saveState = saveState,
        snackbarHostState = snackbarHostState,
        onBack = onBack,
        onSaveProfile = { displayName, statusBio, presenceStatus, customStatusText, pendingAvatarUri, clearAvatar, resetLocalMedia ->
            viewModel.saveProfile(
                displayName = displayName,
                statusBio = statusBio,
                presenceStatus = presenceStatus,
                customStatusText = customStatusText,
                pendingAvatarUri = pendingAvatarUri,
                clearAvatar = clearAvatar,
                onSaved = resetLocalMedia,
            )
        },
        onDismissStatusFeedback = viewModel::resetSaveState,
        onRetryLoad = viewModel::retryProfileLoad,
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun UserProfileContent(
    profileState: UiState<PrivateUser?>,
    saveState: UserProfileSaveState,
    onBack: () -> Unit,
    onSaveProfile: (
        displayName: String,
        statusBio: String,
        presenceStatus: PresenceStatus,
        customStatusText: String,
        pendingAvatarUri: Uri?,
        clearAvatar: Boolean,
        onSaved: () -> Unit,
    ) -> Unit,
    snackbarHostState: SnackbarHostState = remember { SnackbarHostState() },
    onDismissStatusFeedback: () -> Unit = {},
    onRetryLoad: () -> Unit = {},
) {
    val glass = LocalWesalColors.current
    val context = LocalContext.current

    WesalSkyProvider(modifier = Modifier.fillMaxSize()) {
        WesalSkySourceContainer(modifier = Modifier.fillMaxSize()) {
            AuroraGlassBackground {}
        }
        Scaffold(
            snackbarHost = { SnackbarHost(snackbarHostState) },
            contentWindowInsets = WindowInsets(0, 0, 0, 0),
            containerColor = Color.Transparent,
            contentColor = MaterialTheme.colorScheme.onBackground,
            topBar = {
                WesalSubScreenTopBar(
                    title = "الملف الشخصي",
                    onBack = onBack,
                )
            },
        ) { innerPadding ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(top = innerPadding.calculateTopPadding())
                    .navigationBarsPadding()
                    .imePadding(),
                contentAlignment = Alignment.TopCenter,
            ) {
                when (profileState) {
                    is UiState.Loading -> {
                        Box(
                            modifier = Modifier.fillMaxSize(),
                            contentAlignment = Alignment.Center,
                        ) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                CircularProgressIndicator(modifier = Modifier.size(36.dp))
                                Text(
                                    text = "جارٍ تحميل الملف الشخصي…",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }

                    is UiState.Error -> {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(24.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(14.dp),
                            ) {
                                EmptyStatePanel(
                                    icon = Icons.Rounded.ErrorOutline,
                                    title = "تعذر تحميل الملف الشخصي",
                                    subtitle = profileState.message,
                                    isError = true,
                                )
                                Button(
                                    onClick = onRetryLoad,
                                    shape = RoundedCornerShape(16.dp),
                                    modifier = Modifier
                                        .defaultMinSize(minHeight = 48.dp)
                                        .testTag("user_profile_retry_button"),
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Refresh,
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp),
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text("إعادة المزامنة والمحاولة")
                                }
                            }
                        }
                    }

                    is UiState.Success -> {
                        val user = profileState.data
                        if (user == null) {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(24.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(14.dp),
                                ) {
                                    EmptyStatePanel(
                                        icon = Icons.Rounded.Person,
                                        title = "لا توجد بيانات للملف الشخصي",
                                        subtitle = "يرجى المحاولة مرة أخرى بعد المزامنة",
                                    )
                                    Button(
                                        onClick = onRetryLoad,
                                        shape = RoundedCornerShape(16.dp),
                                        modifier = Modifier
                                            .defaultMinSize(minHeight = 48.dp)
                                            .testTag("user_profile_retry_button"),
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Refresh,
                                            contentDescription = null,
                                            modifier = Modifier.size(18.dp),
                                        )
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Text("إعادة المزامنة والمحاولة")
                                    }
                                }
                            }
                        } else {
                            var displayNameInput by remember(user.uid, user.displayName) {
                                mutableStateOf(user.displayName)
                            }
                            var statusBioInput by remember(user.uid, user.about) {
                                mutableStateOf(user.about.ifBlank { "متاح على وصال" })
                            }
                            var presenceStatusInput by remember(user.uid, user.presenceStatus) {
                                mutableStateOf(user.resolvedPresenceStatus())
                            }
                            var customStatusInput by remember(user.uid, user.customStatusText) {
                                mutableStateOf(user.customStatusText)
                            }
                            var pendingAvatarUri by remember(user.uid) { mutableStateOf<Uri?>(null) }
                            var clearAvatarRequested by remember(user.uid) { mutableStateOf(false) }
                            var showFullscreenAvatar by remember { mutableStateOf(false) }

                            val avatarPickerLauncher = rememberLauncherForActivityResult(
                                contract = ActivityResultContracts.PickVisualMedia(),
                                onResult = { uri ->
                                    if (uri != null) {
                                        pendingAvatarUri = uri
                                        clearAvatarRequested = false
                                        onDismissStatusFeedback()
                                    }
                                },
                            )

                            val isBusy = saveState is UserProfileSaveState.UploadingAvatar ||
                                saveState is UserProfileSaveState.SavingProfile

                            val hasExistingAvatar = !clearAvatarRequested && (
                                pendingAvatarUri != null ||
                                    !user.photoUrl.isNullOrBlank() ||
                                    !user.photoBase64.isNullOrBlank()
                                )

                            val hasUnsavedChanges = pendingAvatarUri != null ||
                                clearAvatarRequested ||
                                displayNameInput.trim() != user.displayName.trim() ||
                                statusBioInput.trim() != user.about.ifBlank { "متاح على وصال" }.trim() ||
                                presenceStatusInput != user.resolvedPresenceStatus() ||
                                customStatusInput.trim() != user.customStatusText.trim()

                            val isNameValid = displayNameInput.trim().isNotEmpty()
                            val heroTheme = remember(user.profileTheme) { ProfileThemePreset.fromRaw(user.profileTheme) }
                            val heroBadge = remember(user.profileBadge) { ProfileBadgePreset.fromRaw(user.profileBadge) }
                            val heroFrame = remember(user.avatarFrame) { AvatarFramePreset.fromRaw(user.avatarFrame) }
                            val heroCoverBmp by produceState(
                                initialValue = MediaCompressor.getCachedBitmap(user.profileCoverBase64),
                                user.profileCoverBase64,
                            ) {
                                value = MediaCompressor.decodeBase64ToBitmapAsync(user.profileCoverBase64)
                            }

                            Column(
                                modifier = Modifier
                                    .widthIn(max = 600.dp)
                                    .fillMaxSize()
                                    .verticalScroll(rememberScrollState())
                                    .padding(horizontal = 16.dp, vertical = 14.dp),
                                verticalArrangement = Arrangement.spacedBy(14.dp),
                            ) {
                                // Compact Editorial Profile Identity Card with SceneView 3D crest & Mirage specular edge
                                FrostedGlassSurface(
                                    shape = RoundedCornerShape(WesalDimens.RadiusLg),
                                    containerColor = glass.glassHigh,
                                    elevation = 6.dp,
                                    enableBackdropBlur = true,
                                    blurRadius = 16,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .wesalInteractiveTilt(maxTiltDegrees = 4f, pressScale = 0.992f)
                                        .testTag("user_profile_hero_card"),
                                ) {
                                    val avatarSize = WesalDimens.AvatarProfile
                                    Column(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                    ) {
                                            val readyHeroCoverBmp = heroCoverBmp
                                            if (readyHeroCoverBmp != null) {
                                                Image(
                                                    bitmap = readyHeroCoverBmp.asImageBitmap(),
                                                    contentDescription = "غلاف الملف الشخصي",
                                                    contentScale = ContentScale.Crop,
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .height(84.dp),
                                                )
                                            }

                                            Column(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .padding(horizontal = 16.dp, vertical = 16.dp),
                                                horizontalAlignment = Alignment.CenterHorizontally,
                                            ) {
                                                Box(
                                                    modifier = Modifier.size(avatarSize + 10.dp),
                                                    contentAlignment = Alignment.Center,
                                                ) {
                                                Box(
                                                    modifier = Modifier
                                                        .size(avatarSize)
                                                        .clip(CircleShape)
                                                        .clickable(enabled = !isBusy) {
                                                            if (pendingAvatarUri != null) {
                                                                avatarPickerLauncher.launch(
                                                                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                                                )
                                                            } else {
                                                                showFullscreenAvatar = true
                                                            }
                                                        }
                                                        .testTag("user_profile_avatar_preview"),
                                                    contentAlignment = Alignment.Center,
                                                ) {
                                                    val previewUri = pendingAvatarUri
                                                    if (previewUri != null) {
                                                        SubcomposeAsyncImage(
                                                            model = remember(previewUri) {
                                                                ImageRequest.Builder(context)
                                                                    .data(previewUri)
                                                                    .crossfade(true)
                                                                    .build()
                                                            },
                                                            contentDescription = "معاينة الصورة المختارة",
                                                            contentScale = ContentScale.Crop,
                                                            modifier = Modifier.fillMaxSize(),
                                                        )
                                                    } else {
                                                        WesalAvatar(
                                                            name = displayNameInput.ifBlank { user.displayName.ifBlank { "مستخدم وصال" } },
                                                            size = avatarSize,
                                                            online = presenceStatusInput.showsOnlineDot,
                                                            photoBase64 = if (clearAvatarRequested) null else user.photoBase64,
                                                            photoUrl = if (clearAvatarRequested) null else user.photoUrl,
                                                            framePreset = heroFrame,
                                                            frameGapColor = glass.glassHigh,
                                                        )
                                                    }
                                                }

                                                Surface(
                                                    onClick = {
                                                        if (!isBusy) {
                                                            avatarPickerLauncher.launch(
                                                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                                            )
                                                        }
                                                    },
                                                    shape = CircleShape,
                                                    color = MaterialTheme.colorScheme.primary,
                                                    contentColor = MaterialTheme.colorScheme.onPrimary,
                                                    border = BorderStroke(1.5.dp, glass.glassHigh),
                                                    modifier = Modifier
                                                        .align(Alignment.BottomStart)
                                                        .size(WesalDimens.TouchMin)
                                                        .testTag("user_profile_pick_avatar_button"),
                                                ) {
                                                    Box(contentAlignment = Alignment.Center) {
                                                        Icon(
                                                            imageVector = Icons.Rounded.CameraAlt,
                                                            contentDescription = "تغيير الصورة الشخصية",
                                                            modifier = Modifier.size(18.dp),
                                                        )
                                                    }
                                                }
                                            }

                                            Spacer(modifier = Modifier.height(10.dp))

                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                            ) {
                                                WesalRiveConnectivityIndicator(
                                                    isOnline = presenceStatusInput.showsOnlineDot,
                                                    isSyncing = isBusy,
                                                    size = 20.dp,
                                                )
                                                Text(
                                                    text = displayNameInput.ifBlank { "مستخدم وصال" },
                                                    style = MaterialTheme.typography.titleLarge,
                                                    fontWeight = FontWeight.Bold,
                                                    textAlign = TextAlign.Center,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                    modifier = Modifier
                                                        .weight(1f, fill = false)
                                                        .testTag("user_profile_display_name_text"),
                                                )
                                                WesalProfileBadgeIcon(badge = heroBadge, size = 20.dp)
                                            }

                                            if (!user.username.isNullOrBlank()) {
                                                Spacer(modifier = Modifier.height(2.dp))
                                                Text(
                                                    text = "@${user.username}",
                                                    style = MaterialTheme.typography.labelLarge,
                                                    color = MaterialTheme.colorScheme.primary,
                                                    fontWeight = FontWeight.SemiBold,
                                                )
                                            }

                                            Spacer(modifier = Modifier.height(6.dp))

                                            Surface(
                                                shape = RoundedCornerShape(WesalDimens.RadiusSm),
                                                color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.72f),
                                            ) {
                                                Text(
                                                    text = buildString {
                                                        append("${presenceStatusInput.badgeEmoji} ${presenceStatusInput.labelAr}")
                                                        if (customStatusInput.isNotBlank()) {
                                                            append(" • ${customStatusInput.trim()}")
                                                        }
                                                    },
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                                                    fontWeight = FontWeight.SemiBold,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                    modifier = Modifier
                                                        .padding(horizontal = 10.dp, vertical = 4.dp)
                                                        .testTag("user_profile_presence_pill"),
                                                )
                                            }

                                            Spacer(modifier = Modifier.height(8.dp))

                                            Text(
                                                text = statusBioInput.ifBlank { "متاح على وصال" },
                                                style = MaterialTheme.typography.bodyMedium,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                textAlign = TextAlign.Center,
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .padding(horizontal = 8.dp)
                                                    .testTag("user_profile_status_bio_text"),
                                            )

                                            Spacer(modifier = Modifier.height(12.dp))

                                            FlowRow(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally),
                                                verticalArrangement = Arrangement.spacedBy(8.dp),
                                            ) {
                                                OutlinedButton(
                                                    onClick = {
                                                        avatarPickerLauncher.launch(
                                                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                                        )
                                                    },
                                                    enabled = !isBusy,
                                                    shape = RoundedCornerShape(WesalDimens.RadiusMd),
                                                    modifier = Modifier
                                                        .defaultMinSize(minHeight = WesalDimens.TouchMin)
                                                        .testTag("user_profile_change_photo_button"),
                                                ) {
                                                    Icon(
                                                        imageVector = Icons.Rounded.PhotoCamera,
                                                        contentDescription = null,
                                                        modifier = Modifier.size(18.dp),
                                                    )
                                                    Spacer(modifier = Modifier.width(6.dp))
                                                    Text(if (pendingAvatarUri != null) "تغيير المختارة" else "تحديث الصورة")
                                                }

                                                if (hasExistingAvatar) {
                                                    TextButton(
                                                        onClick = {
                                                            pendingAvatarUri = null
                                                            clearAvatarRequested = true
                                                            onDismissStatusFeedback()
                                                        },
                                                        enabled = !isBusy,
                                                        modifier = Modifier
                                                            .defaultMinSize(minHeight = WesalDimens.TouchMin)
                                                            .testTag("user_profile_remove_avatar_button"),
                                                    ) {
                                                        Icon(
                                                            imageVector = Icons.Rounded.DeleteOutline,
                                                            contentDescription = null,
                                                            tint = MaterialTheme.colorScheme.error,
                                                            modifier = Modifier.size(18.dp),
                                                        )
                                                        Spacer(modifier = Modifier.width(4.dp))
                                                        Text("إزالة الصورة", color = MaterialTheme.colorScheme.error)
                                                    }
                                                }
                                            }

                                            if (pendingAvatarUri != null) {
                                                Spacer(modifier = Modifier.height(6.dp))
                                                Text(
                                                    text = "سيتم رفع الصورة الجديدة إلى السحابة عند الحفظ",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.primary,
                                                    textAlign = TextAlign.Center,
                                                )
                                            } else if (clearAvatarRequested) {
                                                Spacer(modifier = Modifier.height(6.dp))
                                                Text(
                                                    text = "سيتم إزالة الصورة الشخصية عند الحفظ",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.error,
                                                    textAlign = TextAlign.Center,
                                                )
                                            }
                                        }
                                    }
                                    WesalBrandLogoBadge(
                                        modifier = Modifier
                                            .align(Alignment.TopEnd)
                                            .padding(12.dp)
                                            .size(44.dp),
                                    )
                                }

                                // Live Cloud Storage Upload & Firestore Save Feedback
                                AnimatedVisibility(visible = saveState !is UserProfileSaveState.Idle) {
                                    when (saveState) {
                                        is UserProfileSaveState.UploadingAvatar -> {
                                            FrostedGlassSurface(
                                                shape = RoundedCornerShape(WesalDimens.RadiusLg),
                                                containerColor = glass.glassHigh,
                                                elevation = 0.dp,
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .testTag("user_profile_upload_progress_card"),
                                            ) {
                                                Column(
                                                    modifier = Modifier.padding(16.dp),
                                                    verticalArrangement = Arrangement.spacedBy(8.dp),
                                                ) {
                                                    Row(
                                                        verticalAlignment = Alignment.CenterVertically,
                                                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                                                    ) {
                                                        Icon(
                                                            imageVector = Icons.Rounded.CloudUpload,
                                                            contentDescription = null,
                                                            tint = MaterialTheme.colorScheme.primary,
                                                        )
                                                        Text(
                                                            text = "جارٍ رفع الصورة إلى التخزين السحابي (${(saveState.progress * 100).roundToInt()}%)…",
                                                            style = MaterialTheme.typography.labelLarge,
                                                            fontWeight = FontWeight.Bold,
                                                        )
                                                    }
                                                    LinearProgressIndicator(
                                                        progress = { saveState.progress.coerceIn(0f, 1f) },
                                                        modifier = Modifier
                                                            .fillMaxWidth()
                                                            .height(6.dp)
                                                            .clip(RoundedCornerShape(4.dp)),
                                                    )
                                                }
                                            }
                                        }

                                        is UserProfileSaveState.SavingProfile -> {
                                            FrostedGlassSurface(
                                                shape = RoundedCornerShape(WesalDimens.RadiusLg),
                                                containerColor = glass.glassHigh,
                                                elevation = 0.dp,
                                                modifier = Modifier.fillMaxWidth(),
                                            ) {
                                                Column(
                                                    modifier = Modifier.padding(16.dp),
                                                    verticalArrangement = Arrangement.spacedBy(8.dp),
                                                ) {
                                                    Text(
                                                        text = "جارٍ حفظ البيانات…",
                                                        style = MaterialTheme.typography.labelLarge,
                                                        fontWeight = FontWeight.Bold,
                                                    )
                                                    LinearProgressIndicator(
                                                        modifier = Modifier
                                                            .fillMaxWidth()
                                                            .height(6.dp)
                                                            .clip(RoundedCornerShape(4.dp)),
                                                    )
                                                }
                                            }
                                        }

                                        is UserProfileSaveState.Error -> {
                                            FrostedGlassSurface(
                                                shape = RoundedCornerShape(WesalDimens.RadiusLg),
                                                containerColor = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.85f),
                                                elevation = 0.dp,
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .testTag("user_profile_error_banner"),
                                            ) {
                                                Row(
                                                    modifier = Modifier.padding(14.dp),
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                                ) {
                                                    Icon(
                                                        imageVector = Icons.Rounded.ErrorOutline,
                                                        contentDescription = null,
                                                        tint = MaterialTheme.colorScheme.onErrorContainer,
                                                    )
                                                    Text(
                                                        text = saveState.message,
                                                        style = MaterialTheme.typography.bodySmall,
                                                        color = MaterialTheme.colorScheme.onErrorContainer,
                                                        modifier = Modifier.weight(1f),
                                                    )
                                                }
                                            }
                                        }

                                        is UserProfileSaveState.Success -> {
                                            FrostedGlassSurface(
                                                shape = RoundedCornerShape(WesalDimens.RadiusLg),
                                                containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.72f),
                                                elevation = 0.dp,
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .testTag("user_profile_success_banner"),
                                            ) {
                                                Row(
                                                    modifier = Modifier.padding(14.dp),
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                                ) {
                                                    Icon(
                                                        imageVector = Icons.Rounded.CloudDone,
                                                        contentDescription = null,
                                                        tint = MaterialTheme.colorScheme.primary,
                                                    )
                                                    Text(
                                                        text = saveState.message,
                                                        style = MaterialTheme.typography.bodySmall,
                                                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                                                        fontWeight = FontWeight.SemiBold,
                                                        modifier = Modifier.weight(1f),
                                                    )
                                                }
                                            }
                                        }

                                        UserProfileSaveState.Idle -> Unit
                                    }
                                }

                                // Edit Display Name & Status Card
                                FrostedGlassSurface(
                                    shape = RoundedCornerShape(WesalDimens.RadiusLg),
                                    containerColor = glass.glassHigh,
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    Column(
                                        modifier = Modifier.padding(16.dp),
                                        verticalArrangement = Arrangement.spacedBy(12.dp),
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.Badge,
                                                contentDescription = null,
                                                tint = MaterialTheme.colorScheme.primary,
                                                modifier = Modifier.size(20.dp),
                                            )
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(
                                                    text = "معلومات الملف الشخصي",
                                                    style = MaterialTheme.typography.titleMedium,
                                                    fontWeight = FontWeight.SemiBold,
                                                )
                                                Text(
                                                    text = "تُحفظ التغييرات فوراً وتظهر لجهات اتصالك",
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                )
                                            }
                                        }

                                        OutlinedTextField(
                                            value = displayNameInput,
                                            onValueChange = {
                                                displayNameInput = it.take(60)
                                                onDismissStatusFeedback()
                                            },
                                            label = { Text("الاسم الظاهر") },
                                            placeholder = { Text("أدخل اسمك الظاهر") },
                                            singleLine = true,
                                            enabled = !isBusy,
                                            isError = !isNameValid,
                                            supportingText = {
                                                Row(
                                                    modifier = Modifier.fillMaxWidth(),
                                                    horizontalArrangement = Arrangement.SpaceBetween,
                                                ) {
                                                    Text(
                                                        text = if (!isNameValid) "الاسم الظاهر مطلوب" else "يظهر في الدردشات والبحث",
                                                        color = if (!isNameValid) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                                                    )
                                                    Text("${displayNameInput.length}/60")
                                                }
                                            },
                                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                                            shape = RoundedCornerShape(WesalDimens.RadiusMd),
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .testTag("user_profile_display_name_input"),
                                        )

                                        OutlinedTextField(
                                            value = statusBioInput,
                                            onValueChange = {
                                                statusBioInput = it.take(140)
                                                onDismissStatusFeedback()
                                            },
                                            label = { Text("الحالة / النبذة التعريفية") },
                                            placeholder = { Text("اكتب حالتك الحالية…") },
                                            minLines = 2,
                                            maxLines = 3,
                                            enabled = !isBusy,
                                            supportingText = {
                                                Row(
                                                    modifier = Modifier.fillMaxWidth(),
                                                    horizontalArrangement = Arrangement.End,
                                                ) {
                                                    Text("${statusBioInput.length}/140")
                                                }
                                            },
                                            shape = RoundedCornerShape(WesalDimens.RadiusMd),
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .testTag("user_profile_status_input"),
                                        )

                                        Text(
                                            text = "اقتراحات سريعة للحالة",
                                            style = MaterialTheme.typography.labelMedium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            fontWeight = FontWeight.SemiBold,
                                        )

                                        FlowRow(
                                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                                            verticalArrangement = Arrangement.spacedBy(6.dp),
                                        ) {
                                            QUICK_STATUS_SUGGESTIONS.forEach { preset ->
                                                val selected = statusBioInput.trim() == preset
                                                FilterChip(
                                                    selected = selected,
                                                    enabled = !isBusy,
                                                    onClick = {
                                                        statusBioInput = preset
                                                        onDismissStatusFeedback()
                                                    },
                                                    label = {
                                                        Text(
                                                            text = preset,
                                                            style = MaterialTheme.typography.labelMedium,
                                                        )
                                                    },
                                                    shape = RoundedCornerShape(WesalDimens.RadiusSm),
                                                )
                                            }
                                        }

                                        HorizontalDivider(
                                            thickness = WesalDimens.DividerThickness,
                                            color = MaterialTheme.colorScheme.outlineVariant,
                                        )

                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.Mood,
                                                contentDescription = null,
                                                tint = MaterialTheme.colorScheme.primary,
                                                modifier = Modifier.size(20.dp),
                                            )
                                            Text(
                                                text = "حالة التواجد الاجتماعية",
                                                style = MaterialTheme.typography.titleSmall,
                                                fontWeight = FontWeight.SemiBold,
                                            )
                                        }

                                        FlowRow(
                                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                                            verticalArrangement = Arrangement.spacedBy(6.dp),
                                        ) {
                                            PresenceStatus.entries.forEach { st ->
                                                val sel = presenceStatusInput == st
                                                FilterChip(
                                                    selected = sel,
                                                    enabled = !isBusy,
                                                    onClick = {
                                                        presenceStatusInput = st
                                                        onDismissStatusFeedback()
                                                    },
                                                    label = {
                                                        Text(
                                                            text = "${st.badgeEmoji} ${st.labelAr}",
                                                            style = MaterialTheme.typography.labelMedium,
                                                            fontWeight = if (sel) FontWeight.Bold else FontWeight.Medium,
                                                        )
                                                    },
                                                    shape = RoundedCornerShape(12.dp),
                                                    colors = FilterChipDefaults.filterChipColors(
                                                        selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                                        selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer,
                                                    ),
                                                    modifier = Modifier.testTag("user_profile_presence_${st.name}"),
                                                )
                                            }
                                        }

                                        OutlinedTextField(
                                            value = customStatusInput,
                                            onValueChange = {
                                                customStatusInput = it.take(60)
                                                onDismissStatusFeedback()
                                            },
                                            label = { Text("ملاحظة تواجد قصيرة (اختياري)") },
                                            placeholder = { Text("مثال: متفرغ بعد الساعة 5") },
                                            singleLine = true,
                                            enabled = !isBusy,
                                            shape = RoundedCornerShape(16.dp),
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .testTag("user_profile_custom_status_input"),
                                        )
                                    }
                                }

                                // Primary Save & Discard Buttons
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    if (hasUnsavedChanges && !isBusy) {
                                        OutlinedButton(
                                            onClick = {
                                                displayNameInput = user.displayName
                                                statusBioInput = user.about.ifBlank { "متاح على وصال" }
                                                presenceStatusInput = user.resolvedPresenceStatus()
                                                customStatusInput = user.customStatusText
                                                pendingAvatarUri = null
                                                clearAvatarRequested = false
                                                onDismissStatusFeedback()
                                            },
                                            shape = RoundedCornerShape(16.dp),
                                            modifier = Modifier
                                                .defaultMinSize(minHeight = WesalDimens.ButtonHeightLg)
                                                .testTag("user_profile_reset_button"),
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.Refresh,
                                                contentDescription = null,
                                                modifier = Modifier.size(18.dp),
                                            )
                                            Spacer(modifier = Modifier.width(6.dp))
                                            Text("تراجع")
                                        }
                                    }

                                    Button(
                                        onClick = {
                                            onSaveProfile(
                                                displayNameInput,
                                                statusBioInput,
                                                presenceStatusInput,
                                                customStatusInput,
                                                pendingAvatarUri,
                                                clearAvatarRequested,
                                            ) {
                                                pendingAvatarUri = null
                                                clearAvatarRequested = false
                                            }
                                        },
                                        enabled = isNameValid && !isBusy,
                                        shape = RoundedCornerShape(16.dp),
                                        colors = ButtonDefaults.buttonColors(
                                            containerColor = MaterialTheme.colorScheme.primary,
                                            contentColor = MaterialTheme.colorScheme.onPrimary,
                                        ),
                                        modifier = Modifier
                                            .weight(1f)
                                            .defaultMinSize(minHeight = WesalDimens.ButtonHeightLg)
                                            .testTag("user_profile_save_button"),
                                    ) {
                                        if (isBusy) {
                                            CircularProgressIndicator(
                                                modifier = Modifier.size(20.dp),
                                                strokeWidth = 2.2.dp,
                                                color = MaterialTheme.colorScheme.onPrimary,
                                            )
                                            Spacer(modifier = Modifier.width(8.dp))
                                            Text(
                                                text = if (saveState is UserProfileSaveState.UploadingAvatar) {
                                                    "جارٍ رفع الصورة…"
                                                } else {
                                                    "جارٍ الحفظ…"
                                                },
                                                fontWeight = FontWeight.Bold,
                                            )
                                        } else {
                                            Icon(
                                                imageVector = Icons.Rounded.Check,
                                                contentDescription = null,
                                                modifier = Modifier.size(20.dp),
                                            )
                                            Spacer(modifier = Modifier.width(8.dp))
                                            Text(
                                                text = "حفظ التغييرات",
                                                style = MaterialTheme.typography.titleSmall,
                                                fontWeight = FontWeight.Bold,
                                            )
                                        }
                                    }
                                }

                                Spacer(modifier = Modifier.height(16.dp))
                            }

                            if (showFullscreenAvatar) {
                                FullscreenAvatarViewerDialog(
                                    displayName = displayNameInput.ifBlank { user.displayName.ifBlank { "مستخدم وصال" } },
                                    username = user.username,
                                    photoBase64 = if (clearAvatarRequested) null else user.photoBase64,
                                    photoUrl = if (clearAvatarRequested) null else user.photoUrl,
                                    badge = heroBadge,
                                    frame = heroFrame,
                                    onDismiss = { showFullscreenAvatar = false },
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
