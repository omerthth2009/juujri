package com.example.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BluetoothAudio
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.CallEnd
import androidx.compose.material.icons.rounded.Cameraswitch
import androidx.compose.material.icons.rounded.Hearing
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.MicOff
import androidx.compose.material.icons.rounded.PictureInPictureAlt
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material.icons.rounded.VideocamOff
import androidx.compose.material.icons.rounded.VolumeUp
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.compose.currentStateAsState
import com.example.data.model.CallStatus
import com.example.data.model.CallType
import com.example.data.model.UiState
import com.example.data.webrtc.AudioRoute
import com.example.data.webrtc.CallNetworkStats
import com.example.data.webrtc.NetworkQuality
import com.example.data.webrtc.WebRtcConnectionState
import com.example.ui.components.AuroraGlassBackground
import com.example.ui.components.FrostedGlassSurface
import com.example.ui.components.WesalAvatar
import com.example.ui.components.formatDurationSeconds
import com.example.ui.components.wesalPressScale
import com.example.ui.theme.LocalWesalColors
import com.example.ui.theme.LocalWesalReducedMotion
import com.example.ui.theme.WesalDimens
import com.example.ui.theme.WesalMotion
import com.example.ui.viewmodel.ActiveCallViewModel
import kotlinx.coroutines.delay
import org.webrtc.EglBase
import org.webrtc.RendererCommon
import org.webrtc.SurfaceViewRenderer
import org.webrtc.VideoTrack

@Composable
fun ActiveCallScreen(
    viewModel: ActiveCallViewModel,
    autoAccept: Boolean = false,
    isInPipMode: Boolean = false,
    onSetVideoCallPipEligible: (Boolean) -> Unit = {},
    onRequestEnterPip: () -> Unit = {},
    onCallFinished: () -> Unit,
) {
    val context = LocalContext.current
    val glass = LocalWesalColors.current

    val callState by viewModel.callState.collectAsStateWithLifecycle()
    val directoryMap by viewModel.directoryMap.collectAsStateWithLifecycle()
    val connectionState by viewModel.connectionState.collectAsStateWithLifecycle()
    val connectionFailed by viewModel.connectionFailed.collectAsStateWithLifecycle()
    val iceRelayNotice by viewModel.iceRelayNotice.collectAsStateWithLifecycle()
    val audioRoute by viewModel.audioRoute.collectAsStateWithLifecycle()
    val bluetoothAvailable by viewModel.bluetoothAvailable.collectAsStateWithLifecycle()
    val isMuted by viewModel.isMicMuted.collectAsStateWithLifecycle()
    val isLocalVideoEnabled by viewModel.isLocalVideoEnabled.collectAsStateWithLifecycle()
    val localVideoTrack by viewModel.localVideoTrack.collectAsStateWithLifecycle()
    val remoteVideoTrack by viewModel.remoteVideoTrack.collectAsStateWithLifecycle()
    val networkStats by viewModel.networkStats.collectAsStateWithLifecycle()

    val call = (callState as? UiState.Success)?.data
    val status = call?.resolvedStatus() ?: CallStatus.RINGING
    val isVideoCall = call?.resolvedCallType() == CallType.VIDEO
    val isCaller = call?.callerId == viewModel.currentUserId
    val peerId = if (isCaller) call?.calleeId.orEmpty() else call?.callerId.orEmpty()
    val peerDirectory = directoryMap[peerId]
    val peerName = when {
        call?.groupCall == true -> call.chatTitle.ifBlank { call.calleeName.ifBlank { "مكالمة جماعية" } }
        !peerDirectory?.displayName.isNullOrBlank() -> peerDirectory?.displayName.orEmpty()
        isCaller -> call?.calleeName.orEmpty().ifBlank { "مستخدم وصال" }
        else -> call?.callerName.orEmpty().ifBlank { if (isVideoCall) "مكالمة فيديو" else "مكالمة صوتية" }
    }

    var elapsedSeconds by remember { mutableLongStateOf(0L) }
    var showAudioRouteMenu by remember { mutableStateOf(false) }
    var didTriggerAutoAccept by remember { mutableStateOf(false) }
    var didFinishCall by remember { mutableStateOf(false) }
    var requestedCallPermissions by remember { mutableStateOf(false) }
    var requestedBluetoothPermission by remember { mutableStateOf(false) }
    var micPermissionDenied by remember { mutableStateOf(false) }

    val finishCallOnce: () -> Unit = {
        if (!didFinishCall) {
            didFinishCall = true
            onCallFinished()
        }
    }

    fun checkMicGranted(): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
            PackageManager.PERMISSION_GRANTED

    fun checkCameraGranted(): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
            PackageManager.PERMISSION_GRANTED

    fun checkBluetoothConnectGranted(): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.S ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH_CONNECT) ==
            PackageManager.PERMISSION_GRANTED

    var hasAudioPermission by remember { mutableStateOf(checkMicGranted()) }
    var hasCameraPermission by remember { mutableStateOf(checkCameraGranted()) }

    val permissionsLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions(),
        onResult = { result ->
            hasAudioPermission = result[Manifest.permission.RECORD_AUDIO] == true || checkMicGranted()
            hasCameraPermission = result[Manifest.permission.CAMERA] == true || checkCameraGranted()
            micPermissionDenied = !hasAudioPermission
            viewModel.refreshBluetooth()
            if (hasAudioPermission && call != null) {
                val enableVideo = isVideoCall && hasCameraPermission
                if (isCaller) {
                    viewModel.ensureMediaEngineReady(enableVideo)
                } else {
                    didTriggerAutoAccept = true
                    viewModel.acceptCall(withVideo = enableVideo)
                }
            }
        }
    )

    val bluetoothPermLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
        onResult = { granted ->
            viewModel.refreshBluetooth()
            if (granted && bluetoothAvailable) {
                showAudioRouteMenu = true
            }
        }
    )

    val isTerminal = status.isTerminal()
    val wasAnswered = status == CallStatus.ACTIVE ||
        status == CallStatus.ACCEPTED ||
        status == CallStatus.CONNECTING ||
        elapsedSeconds > 0L

    LaunchedEffect(isVideoCall, status, isTerminal) {
        onSetVideoCallPipEligible(isVideoCall && status == CallStatus.ACTIVE && !isTerminal)
    }

    LaunchedEffect(call?.id, isCaller, isVideoCall, autoAccept, hasAudioPermission, status) {
        if (call == null || isTerminal) return@LaunchedEffect
        val micNow = checkMicGranted()
        val camNow = checkCameraGranted()
        hasAudioPermission = micNow
        hasCameraPermission = camNow

        val needsCamera = isVideoCall && !camNow
        val shouldPromptCalleeAutoAccept = !isCaller && autoAccept && (!micNow || needsCamera)
        val shouldPromptCaller = isCaller && (!micNow || needsCamera)
        if (!micNow || shouldPromptCaller || shouldPromptCalleeAutoAccept) {
            if ((shouldPromptCaller || shouldPromptCalleeAutoAccept) && !requestedCallPermissions) {
                requestedCallPermissions = true
                val perms = if (isVideoCall) {
                    arrayOf(Manifest.permission.RECORD_AUDIO, Manifest.permission.CAMERA)
                } else {
                    arrayOf(Manifest.permission.RECORD_AUDIO)
                }
                permissionsLauncher.launch(perms)
                return@LaunchedEffect
            } else if (!micNow) {
                micPermissionDenied = true
                return@LaunchedEffect
            }
        }

        val enableVideo = isVideoCall && camNow
        if (isCaller) {
            viewModel.ensureMediaEngineReady(enableVideo)
        } else if (autoAccept && !didTriggerAutoAccept) {
            didTriggerAutoAccept = true
            viewModel.acceptCall(withVideo = enableVideo)
        }
    }

    LaunchedEffect(status, connectionState) {
        if ((status == CallStatus.ACTIVE || status == CallStatus.CONNECTING) &&
            connectionState == WebRtcConnectionState.CONNECTED
        ) {
            while (true) {
                delay(1000L)
                elapsedSeconds++
                viewModel.updateElapsedSeconds(elapsedSeconds)
            }
        } else if (status.isTerminal()) {
            delay(1000L)
            finishCallOnce()
        }
    }

    BackHandler {
        if (isVideoCall && status == CallStatus.ACTIVE && !isTerminal) {
            onRequestEnterPip()
        } else {
            viewModel.endCall(
                durationSeconds = elapsedSeconds,
                wasAnswered = wasAnswered,
                isCaller = isCaller,
            )
            finishCallOnce()
        }
    }

    val eglCtx = viewModel.eglContext
    val showRemoteVideo = isVideoCall && remoteVideoTrack != null && eglCtx != null && !isTerminal
    val lifecycleState by LocalLifecycleOwner.current.lifecycle.currentStateAsState()
    val reducedMotion = LocalWesalReducedMotion.current
    val shouldAnimateRingPulse = !isTerminal &&
        !showRemoteVideo &&
        !isInPipMode &&
        !reducedMotion &&
        lifecycleState.isAtLeast(Lifecycle.State.STARTED) &&
        (status == CallStatus.RINGING || status == CallStatus.INITIATING || status == CallStatus.CONNECTING)

    val ringScaleState: androidx.compose.runtime.State<Float>
    val ringAlphaState: androidx.compose.runtime.State<Float>
    if (shouldAnimateRingPulse) {
        val pulseTransition = rememberInfiniteTransition(label = "voiceCallRingPulse")
        ringScaleState = pulseTransition.animateFloat(
            initialValue = 1.0f,
            targetValue = 1.32f,
            animationSpec = infiniteRepeatable(
                animation = tween(1500, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Restart,
            ),
            label = "ringScale",
        )
        ringAlphaState = pulseTransition.animateFloat(
            initialValue = 0.45f,
            targetValue = 0f,
            animationSpec = infiniteRepeatable(
                animation = tween(1500, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Restart,
            ),
            label = "ringAlpha",
        )
    } else {
        ringScaleState = remember { androidx.compose.runtime.mutableStateOf(1f) }
        ringAlphaState = remember { androidx.compose.runtime.mutableStateOf(0f) }
    }

    val statusText = when {
        callState is UiState.Error -> "تعذر تحميل المكالمة"
        connectionFailed || status == CallStatus.FAILED -> "تعذر الاتصال — انتهت المكالمة"
        status == CallStatus.ENDED -> "انتهت المكالمة"
        status == CallStatus.DECLINED || status == CallStatus.REJECTED -> "تم رفض المكالمة"
        status == CallStatus.CANCELLED -> "تم إلغاء المكالمة"
        status == CallStatus.MISSED -> "مكالمة فائتة"
        connectionState == WebRtcConnectionState.CONNECTED -> "متصل"
        connectionState == WebRtcConnectionState.RECONNECTING -> "جارٍ إعادة الاتصال…"
        status == CallStatus.ACCEPTED -> "تم الرد — جارٍ التجهيز…"
        status == CallStatus.CONNECTING -> "جارٍ الاتصال…"
        (status == CallStatus.RINGING || status == CallStatus.INITIATING) && isCaller ->
            if (call?.offerSdp.isNullOrBlank()) "جارٍ الاتصال…" else "جارٍ الرنين…"
        (status == CallStatus.RINGING || status == CallStatus.INITIATING) && !isCaller ->
            if (isVideoCall) "مكالمة فيديو واردة…" else "مكالمة صوتية واردة…"
        else -> status.labelAr
    }

    AuroraGlassBackground {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .then(if (!isInPipMode) Modifier.systemBarsPadding() else Modifier),
        ) {
            if (showRemoteVideo && remoteVideoTrack != null && eglCtx != null) {
                WebRtcVideoSurface(
                    videoTrack = remoteVideoTrack,
                    eglContext = eglCtx,
                    mirror = false,
                    modifier = Modifier.fillMaxSize(),
                )
            }

            if (callState is UiState.Error) {
                FrostedGlassSurface(
                    shape = RoundedCornerShape(WesalDimens.RadiusXl),
                    containerColor = glass.glassHigh,
                    elevation = 8.dp,
                    modifier = Modifier
                        .align(Alignment.Center)
                        .padding(24.dp)
                        .widthIn(max = 360.dp),
                ) {
                    Column(
                        modifier = Modifier.padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        Text(
                            text = (callState as UiState.Error).message,
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                            textAlign = TextAlign.Center,
                        )
                        Button(
                            onClick = finishCallOnce,
                            modifier = Modifier.testTag("call_error_close_button"),
                        ) {
                            Text("العودة")
                        }
                    }
                }
                return@Box
            }

            AnimatedVisibility(
                visible = isVideoCall && isLocalVideoEnabled && localVideoTrack != null && eglCtx != null && !isTerminal && !isInPipMode,
                enter = WesalMotion.modalEnter,
                exit = WesalMotion.modalExit,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(top = 18.dp, end = 16.dp),
            ) {
                if (localVideoTrack != null && eglCtx != null) {
                    Box(
                        modifier = Modifier
                            .size(width = 104.dp, height = 148.dp)
                            .clip(RoundedCornerShape(18.dp))
                            .border(1.5.dp, Color.White.copy(alpha = 0.55f), RoundedCornerShape(18.dp)),
                    ) {
                        WebRtcVideoSurface(
                            videoTrack = localVideoTrack,
                            eglContext = eglCtx,
                            mirror = true,
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                }
            }

            if (isVideoCall && !isInPipMode && status == CallStatus.ACTIVE && !isTerminal) {
                IconButton(
                    onClick = onRequestEnterPip,
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(top = 16.dp, start = 16.dp)
                        .size(48.dp)
                        .clip(CircleShape)
                        .background(glass.glassHigh),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.PictureInPictureAlt,
                        contentDescription = "صورة داخل صورة",
                        tint = MaterialTheme.colorScheme.onSurface,
                    )
                }
            }

            if (!isInPipMode && !showRemoteVideo) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .align(Alignment.TopCenter)
                        .padding(top = 64.dp, start = 24.dp, end = 24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Box(
                        modifier = Modifier.size(180.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (shouldAnimateRingPulse) {
                            Box(
                                modifier = Modifier
                                    .size(134.dp)
                                    .graphicsLayer {
                                        val s = ringScaleState.value
                                        val a = ringAlphaState.value
                                        scaleX = s
                                        scaleY = s
                                        alpha = if (status == CallStatus.RINGING) a else a * 0.45f
                                    }
                                    .clip(CircleShape)
                                    .border(2.dp, MaterialTheme.colorScheme.primary, CircleShape)
                                    .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.14f))
                            )
                            Box(
                                modifier = Modifier
                                    .size(152.dp)
                                    .graphicsLayer {
                                        val s = ringScaleState.value
                                        val a = ringAlphaState.value
                                        val outerScale = 0.96f + (s - 1f) * 0.65f
                                        scaleX = outerScale
                                        scaleY = outerScale
                                        alpha = if (status == CallStatus.RINGING) a * 0.55f else 0.14f
                                    }
                                    .clip(CircleShape)
                                    .border(1.5.dp, MaterialTheme.colorScheme.secondary.copy(alpha = 0.5f), CircleShape)
                            )
                        }
                        FrostedGlassSurface(
                            shape = CircleShape,
                            containerColor = glass.glassHigh,
                            elevation = 0.dp,
                            modifier = Modifier.size(128.dp),
                        ) {
                            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                WesalAvatar(
                                    name = peerName,
                                    colorIndex = peerDirectory?.avatarColorIndex?.toInt() ?: 0,
                                    photoBase64 = peerDirectory?.visiblePhotoBase64(),
                                    photoUrl = peerDirectory?.visiblePhotoUrl(),
                                    size = 110.dp,
                                    isGroup = call?.groupCall == true,
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(18.dp))

                    FrostedGlassSurface(
                        shape = RoundedCornerShape(WesalDimens.RadiusXl),
                        containerColor = glass.glassHigh,
                        elevation = 0.dp,
                        modifier = Modifier.widthIn(max = 360.dp),
                    ) {
                        Column(
                            modifier = Modifier.padding(horizontal = 28.dp, vertical = 18.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Text(
                                text = peerName,
                                style = MaterialTheme.typography.headlineSmall,
                                color = MaterialTheme.colorScheme.onSurface,
                                fontWeight = FontWeight.Bold,
                            )
                            Spacer(modifier = Modifier.height(8.dp))
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                modifier = Modifier
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(
                                        if (isTerminal) glass.missedCallRed.copy(alpha = 0.12f)
                                        else MaterialTheme.colorScheme.primary.copy(alpha = 0.12f)
                                    )
                                    .padding(horizontal = 14.dp, vertical = 6.dp)
                                    .testTag("call_status_badge"),
                            ) {
                                Icon(
                                    imageVector = if (isVideoCall) Icons.Rounded.Videocam else Icons.Rounded.Call,
                                    contentDescription = null,
                                    tint = if (isTerminal) glass.missedCallRed else MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(16.dp),
                                )
                                AnimatedContent(
                                    targetState = statusText,
                                    transitionSpec = {
                                        (fadeIn(tween(WesalMotion.DurationFast, easing = WesalMotion.StandardEasing)) +
                                            scaleIn(initialScale = 0.96f, animationSpec = tween(WesalMotion.DurationFast))) togetherWith
                                            (fadeOut(tween(WesalMotion.DurationInstant, easing = WesalMotion.ExitEasing)) +
                                                scaleOut(targetScale = 0.98f, animationSpec = tween(WesalMotion.DurationInstant)))
                                    },
                                    label = "callStatusText",
                                ) { label ->
                                    Text(
                                        text = label,
                                        style = MaterialTheme.typography.labelLarge,
                                        color = if (isTerminal) glass.missedCallRed else MaterialTheme.colorScheme.primary,
                                        fontWeight = FontWeight.SemiBold,
                                    )
                                }
                            }
                            if ((status == CallStatus.ACTIVE || status == CallStatus.CONNECTING) &&
                                (connectionState == WebRtcConnectionState.CONNECTED || connectionState == WebRtcConnectionState.RECONNECTING || elapsedSeconds > 0L)
                            ) {
                                Spacer(modifier = Modifier.height(10.dp))
                                Text(
                                    text = formatDurationSeconds(elapsedSeconds),
                                    style = MaterialTheme.typography.titleLarge,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.testTag("call_duration_text"),
                                )
                                Spacer(modifier = Modifier.height(6.dp))
                                NetworkQualityBadge(stats = networkStats)
                            }
                            AnimatedVisibility(
                                visible = !iceRelayNotice.isNullOrBlank(),
                                enter = WesalMotion.bannerEnter,
                                exit = WesalMotion.bannerExit,
                            ) {
                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    Spacer(modifier = Modifier.height(10.dp))
                                    Text(
                                        text = iceRelayNotice.orEmpty(),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = if (connectionFailed) glass.missedCallRed else Color(0xFFFFB300),
                                        textAlign = TextAlign.Center,
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(10.dp))
                                            .background(
                                                if (connectionFailed) glass.missedCallRed.copy(alpha = 0.12f)
                                                else Color(0xFFFFB300).copy(alpha = 0.12f)
                                            )
                                            .padding(horizontal = 12.dp, vertical = 6.dp)
                                            .testTag("call_turn_warning_banner"),
                                    )
                                }
                            }
                            AnimatedVisibility(
                                visible = micPermissionDenied && !hasAudioPermission && !isTerminal,
                                enter = WesalMotion.bannerEnter,
                                exit = WesalMotion.bannerExit,
                            ) {
                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    Spacer(modifier = Modifier.height(10.dp))
                                    Text(
                                        text = "يلزم منح صلاحية الميكروفون للاستمرار في المكالمة",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = glass.missedCallRed,
                                        textAlign = TextAlign.Center,
                                    )
                                    Spacer(modifier = Modifier.height(6.dp))
                                    OutlinedButton(
                                        onClick = {
                                            val perms = if (isVideoCall) {
                                                arrayOf(Manifest.permission.RECORD_AUDIO, Manifest.permission.CAMERA)
                                            } else {
                                                arrayOf(Manifest.permission.RECORD_AUDIO)
                                            }
                                            permissionsLauncher.launch(perms)
                                        },
                                        modifier = Modifier.testTag("call_retry_mic_permission_button"),
                                    ) {
                                        Text("منح صلاحية الميكروفون")
                                    }
                                }
                            }
                        }
                    }
                }
            } else if (!isInPipMode && showRemoteVideo) {
                FrostedGlassSurface(
                    shape = RoundedCornerShape(16.dp),
                    containerColor = glass.glassHigh.copy(alpha = 0.78f),
                    elevation = 0.dp,
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .padding(top = 18.dp)
                        .testTag("call_status_badge"),
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Text(
                            text = peerName,
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                            fontWeight = FontWeight.Bold,
                        )
                        Text(
                            text = if (elapsedSeconds > 0L) "${formatDurationSeconds(elapsedSeconds)} • $statusText" else statusText,
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.testTag("call_duration_text"),
                        )
                    }
                }
            }

            if (!isInPipMode) {
                Column(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    val showAnswerButton = !isTerminal &&
                        !isCaller &&
                        (status == CallStatus.RINGING || status == CallStatus.INITIATING) &&
                        !didTriggerAutoAccept

                    FrostedGlassSurface(
                        shape = RoundedCornerShape(32.dp),
                        containerColor = glass.glassHigh,
                        elevation = 16.dp,
                        modifier = Modifier
                            .widthIn(max = 520.dp)
                            .fillMaxWidth(),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 16.dp, horizontal = 10.dp),
                            horizontalArrangement = Arrangement.SpaceEvenly,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            if (showAnswerButton) {
                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    val acceptInteraction = remember { MutableInteractionSource() }
                                    IconButton(
                                        onClick = {
                                            val micGranted = checkMicGranted()
                                            val camGranted = checkCameraGranted()
                                            if (micGranted && (!isVideoCall || camGranted)) {
                                                hasAudioPermission = true
                                                hasCameraPermission = camGranted
                                                micPermissionDenied = false
                                                didTriggerAutoAccept = true
                                                viewModel.acceptCall(withVideo = isVideoCall && camGranted)
                                            } else {
                                                val perms = if (isVideoCall) {
                                                    arrayOf(Manifest.permission.RECORD_AUDIO, Manifest.permission.CAMERA)
                                                } else {
                                                    arrayOf(Manifest.permission.RECORD_AUDIO)
                                                }
                                                permissionsLauncher.launch(perms)
                                            }
                                        },
                                        interactionSource = acceptInteraction,
                                        modifier = Modifier
                                            .size(64.dp)
                                            .wesalPressScale(acceptInteraction, pressedScale = WesalMotion.PressScaleCompact)
                                            .shadow(8.dp, CircleShape, ambientColor = glass.onlinePulse.copy(alpha = 0.45f))
                                            .clip(CircleShape)
                                            .background(glass.onlinePulse)
                                            .testTag("accept_call_button"),
                                    ) {
                                        Icon(
                                            imageVector = if (isVideoCall) Icons.Rounded.Videocam else Icons.Rounded.Call,
                                            contentDescription = "رد",
                                            tint = Color.White,
                                            modifier = Modifier.size(30.dp),
                                        )
                                    }
                                    Spacer(modifier = Modifier.height(5.dp))
                                    Text(
                                        text = "رد",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = glass.onlinePulse,
                                        fontWeight = FontWeight.Bold,
                                    )
                                }
                            } else {
                                CallActionCircle(
                                    icon = if (isMuted) Icons.Rounded.MicOff else Icons.Rounded.Mic,
                                    label = if (isMuted) "كتم" else "الميكروفون",
                                    active = isMuted,
                                    enabled = !isTerminal,
                                    onClick = { viewModel.toggleMute() },
                                    modifier = Modifier.testTag("call_mute_button"),
                                )

                                if (isVideoCall) {
                                    CallActionCircle(
                                        icon = if (isLocalVideoEnabled) Icons.Rounded.Videocam else Icons.Rounded.VideocamOff,
                                        label = if (isLocalVideoEnabled) "الكاميرا" else "إيقاف الفيديو",
                                        active = !isLocalVideoEnabled,
                                        enabled = !isTerminal,
                                        onClick = { viewModel.toggleLocalVideo() },
                                        modifier = Modifier.testTag("call_toggle_video_button"),
                                    )
                                    CallActionCircle(
                                        icon = Icons.Rounded.Cameraswitch,
                                        label = "تبديل",
                                        active = false,
                                        enabled = !isTerminal && isLocalVideoEnabled,
                                        onClick = { viewModel.switchCamera() },
                                        modifier = Modifier.testTag("call_switch_camera_button"),
                                    )
                                }

                                Box {
                                    val audioIcon = when (audioRoute) {
                                        AudioRoute.SPEAKER -> Icons.Rounded.VolumeUp
                                        AudioRoute.BLUETOOTH -> Icons.Rounded.BluetoothAudio
                                        AudioRoute.EARPIECE -> Icons.Rounded.Hearing
                                    }
                                    CallActionCircle(
                                        icon = audioIcon,
                                        label = audioRoute.labelAr,
                                        active = audioRoute != AudioRoute.EARPIECE,
                                        enabled = !isTerminal,
                                        onClick = {
                                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                                                !checkBluetoothConnectGranted() &&
                                                !requestedBluetoothPermission
                                            ) {
                                                requestedBluetoothPermission = true
                                                bluetoothPermLauncher.launch(Manifest.permission.BLUETOOTH_CONNECT)
                                                return@CallActionCircle
                                            }
                                            viewModel.refreshBluetooth()
                                            if (bluetoothAvailable) {
                                                showAudioRouteMenu = true
                                            } else {
                                                val next = if (audioRoute == AudioRoute.SPEAKER) AudioRoute.EARPIECE else AudioRoute.SPEAKER
                                                viewModel.selectAudioRoute(next)
                                            }
                                        },
                                        modifier = Modifier.testTag("call_audio_route_button"),
                                    )
                                    DropdownMenu(
                                        expanded = showAudioRouteMenu,
                                        onDismissRequest = { showAudioRouteMenu = false },
                                        containerColor = glass.glassHigh,
                                    ) {
                                        AudioRoute.entries.forEach { route ->
                                            if (route == AudioRoute.BLUETOOTH && !bluetoothAvailable) return@forEach
                                            DropdownMenuItem(
                                                text = { Text(route.labelAr, fontWeight = if (audioRoute == route) FontWeight.Bold else FontWeight.Normal) },
                                                leadingIcon = {
                                                    Icon(
                                                        when (route) {
                                                            AudioRoute.SPEAKER -> Icons.Rounded.VolumeUp
                                                            AudioRoute.BLUETOOTH -> Icons.Rounded.BluetoothAudio
                                                            AudioRoute.EARPIECE -> Icons.Rounded.Hearing
                                                        },
                                                        contentDescription = null,
                                                        tint = if (audioRoute == route) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                                    )
                                                },
                                                onClick = {
                                                    showAudioRouteMenu = false
                                                    viewModel.selectAudioRoute(route)
                                                },
                                            )
                                        }
                                    }
                                }
                            }

                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                val endInteraction = remember { MutableInteractionSource() }
                                IconButton(
                                    onClick = {
                                        viewModel.endCall(
                                            durationSeconds = elapsedSeconds,
                                            wasAnswered = wasAnswered,
                                            isCaller = isCaller,
                                        )
                                        finishCallOnce()
                                    },
                                    interactionSource = endInteraction,
                                    modifier = Modifier
                                        .size(64.dp)
                                        .wesalPressScale(endInteraction, pressedScale = WesalMotion.PressScaleCompact)
                                        .shadow(10.dp, CircleShape, ambientColor = glass.missedCallRed.copy(alpha = 0.45f))
                                        .clip(CircleShape)
                                        .background(glass.missedCallRed)
                                        .testTag("end_call_button"),
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.CallEnd,
                                        contentDescription = "إنهاء المكالمة",
                                        tint = Color.White,
                                        modifier = Modifier.size(30.dp),
                                    )
                                }
                                Spacer(modifier = Modifier.height(5.dp))
                                Text(
                                    text = if ((status == CallStatus.RINGING || status == CallStatus.INITIATING) && !isCaller) "رفض" else "إنهاء",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = glass.missedCallRed,
                                    fontWeight = FontWeight.Bold,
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
private fun WebRtcVideoSurface(
    videoTrack: VideoTrack?,
    eglContext: EglBase.Context,
    mirror: Boolean,
    modifier: Modifier = Modifier,
) {
    var rendererRef by remember { mutableStateOf<SurfaceViewRenderer?>(null) }
    var attachedTrack by remember { mutableStateOf<VideoTrack?>(null) }

    DisposableEffect(rendererRef, videoTrack) {
        val view = rendererRef
        if (view != null && videoTrack != null) {
            if (attachedTrack !== videoTrack) {
                runCatching { attachedTrack?.removeSink(view) }
                runCatching { videoTrack.addSink(view) }
                attachedTrack = videoTrack
            }
        }
        onDispose {
            if (view != null && videoTrack != null && attachedTrack === videoTrack) {
                runCatching { videoTrack.removeSink(view) }
                attachedTrack = null
            }
        }
    }
    DisposableEffect(rendererRef) {
        val view = rendererRef
        onDispose {
            if (view != null) {
                runCatching { attachedTrack?.removeSink(view) }
                attachedTrack = null
                runCatching { view.release() }
            }
        }
    }
    AndroidView(
        modifier = modifier,
        factory = { ctx ->
            SurfaceViewRenderer(ctx).apply {
                init(eglContext, null)
                setScalingType(RendererCommon.ScalingType.SCALE_ASPECT_FILL)
                setMirror(mirror)
                setEnableHardwareScaler(true)
                rendererRef = this
            }
        },
        update = { view ->
            view.setMirror(mirror)
        },
    )
}

@Composable
private fun NetworkQualityBadge(
    stats: CallNetworkStats,
) {
    val glass = LocalWesalColors.current
    val activeColor = when (stats.quality) {
        NetworkQuality.EXCELLENT -> glass.onlinePulse
        NetworkQuality.FAIR -> Color(0xFFFFB300)
        NetworkQuality.POOR -> glass.missedCallRed
        NetworkQuality.UNKNOWN -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    val inactiveBarColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.22f)
    val summary = buildString {
        append(stats.quality.labelAr)
        stats.rttMs?.let { append(" • $it ms") }
    }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        modifier = Modifier.testTag("call_network_quality_badge"),
    ) {
        Row(
            verticalAlignment = Alignment.Bottom,
            horizontalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            listOf(6.dp, 10.dp, 14.dp).forEachIndexed { index, barHeight ->
                Box(
                    modifier = Modifier
                        .width(3.dp)
                        .height(barHeight)
                        .clip(RoundedCornerShape(1.5.dp))
                        .background(if (index < stats.quality.bars) activeColor else inactiveBarColor),
                )
            }
        }
        Text(
            text = summary,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            fontWeight = FontWeight.Medium,
        )
    }
}

@Composable
private fun CallActionCircle(
    icon: ImageVector,
    label: String,
    active: Boolean,
    enabled: Boolean = true,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val glass = LocalWesalColors.current
    val interactionSource = remember { MutableInteractionSource() }
    val bgColor by animateColorAsState(
        targetValue = if (active) MaterialTheme.colorScheme.primary else glass.surfaceTierInner,
        animationSpec = WesalMotion.fastTween(),
        label = "callActionBg",
    )
    val borderColor by animateColorAsState(
        targetValue = if (active) Color.White.copy(alpha = 0.24f) else glass.glassBorderSubtle,
        animationSpec = WesalMotion.fastTween(),
        label = "callActionBorder",
    )
    val iconTint by animateColorAsState(
        targetValue = if (active) Color.White else MaterialTheme.colorScheme.primary,
        animationSpec = WesalMotion.fastTween(),
        label = "callActionTint",
    )
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = modifier,
    ) {
        IconButton(
            onClick = onClick,
            enabled = enabled,
            interactionSource = interactionSource,
            modifier = Modifier
                .size(54.dp)
                .wesalPressScale(interactionSource, pressedScale = WesalMotion.PressScaleCompact)
                .clip(CircleShape)
                .background(bgColor)
                .border(
                    width = 0.8.dp,
                    color = borderColor,
                    shape = CircleShape,
                ),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = iconTint,
                modifier = Modifier.size(25.dp),
            )
        }
        Spacer(modifier = Modifier.height(5.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            fontWeight = FontWeight.Medium,
        )
    }
}
