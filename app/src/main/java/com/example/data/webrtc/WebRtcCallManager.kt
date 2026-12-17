package com.example.data.webrtc

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.Log
import androidx.core.content.ContextCompat
import com.example.lifecycle.ErrorDomain
import com.example.lifecycle.WesalCrashlytics
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.suspendCancellableCoroutine
import org.webrtc.AudioSource
import org.webrtc.AudioTrack
import org.webrtc.Camera2Enumerator
import org.webrtc.CameraVideoCapturer
import org.webrtc.DataChannel
import org.webrtc.DefaultVideoDecoderFactory
import org.webrtc.DefaultVideoEncoderFactory
import org.webrtc.EglBase
import org.webrtc.IceCandidate
import org.webrtc.MediaConstraints
import org.webrtc.MediaStream
import org.webrtc.PeerConnection
import org.webrtc.PeerConnectionFactory
import org.webrtc.RtpReceiver
import org.webrtc.RtpTransceiver
import org.webrtc.SdpObserver
import org.webrtc.SessionDescription
import org.webrtc.SurfaceTextureHelper
import org.webrtc.VideoSource
import org.webrtc.VideoTrack
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.coroutines.resume
import kotlin.math.roundToInt

enum class AudioRoute(val labelAr: String) {
    EARPIECE("سماعة الأذن"),
    SPEAKER("مكبر الصوت"),
    BLUETOOTH("بلوتوث"),
}

enum class WebRtcConnectionState(val labelAr: String) {
    IDLE("في الانتظار"),
    CONNECTING("جارٍ الاتصال…"),
    CONNECTED("متصل"),
    RECONNECTING("جارٍ إعادة الاتصال…"),
    ENDED("انتهت المكالمة"),
}

enum class NetworkQuality(val labelAr: String, val bars: Int) {
    UNKNOWN("جارٍ القياس…", 0),
    EXCELLENT("اتصال ممتاز", 3),
    FAIR("اتصال متوسط", 2),
    POOR("اتصال ضعيف", 1),
}

data class CallNetworkStats(
    val quality: NetworkQuality = NetworkQuality.UNKNOWN,
    val rttMs: Int? = null,
    val packetLossPercent: Double? = null,
)

data class IceServerSpec(
    val urls: List<String>,
    val username: String? = null,
    val credential: String? = null,
)

object IceServerConfigBuilder {
    val DEFAULT_STUN_URLS: List<String> = listOf(
        "stun:stun.relay.metered.ca:80",
        "stun:stun.l.google.com:19302",
        "stun:stun1.l.google.com:19302",
    )

    private val ALLOWED_SCHEMES = listOf("stun:", "stuns:", "turn:", "turns:")

    fun defaultStunSpecs(): List<IceServerSpec> =
        DEFAULT_STUN_URLS.map { IceServerSpec(urls = listOf(it)) }

    fun parseSpecs(
        turnUrlRaw: String = "",
        turnUsername: String = "",
        turnCredential: String = "",
    ): List<IceServerSpec> {
        val specs = defaultStunSpecs().toMutableList()

        val cleanUser = turnUsername.trim().takeIf {
            it.isNotEmpty() && !it.endsWith("_DEFAULT_VALUE")
        }
        val cleanPass = turnCredential.trim().takeIf {
            it.isNotEmpty() && !it.endsWith("_DEFAULT_VALUE")
        }

        turnUrlRaw
            .split(',', ';', '\n', ' ')
            .map { it.trim() }
            .filter { token ->
                token.isNotEmpty() &&
                    !token.endsWith("_DEFAULT_VALUE") &&
                    ALLOWED_SCHEMES.any { scheme -> token.startsWith(scheme, ignoreCase = true) }
            }
            .distinct()
            .forEach { url ->
                val isTurn = url.startsWith("turn:", ignoreCase = true) ||
                    url.startsWith("turns:", ignoreCase = true)
                specs.add(
                    IceServerSpec(
                        urls = listOf(url),
                        username = if (isTurn) cleanUser else null,
                        credential = if (isTurn) cleanPass else null,
                    )
                )
            }
        return specs
    }

    fun buildIceServers(
        specs: List<IceServerSpec> = defaultStunSpecs(),
    ): List<PeerConnection.IceServer> {
        val effective = if (specs.isEmpty()) defaultStunSpecs() else specs
        return effective.map { spec ->
            val builder = PeerConnection.IceServer.builder(spec.urls)
            if (!spec.username.isNullOrBlank()) builder.setUsername(spec.username)
            if (!spec.credential.isNullOrBlank()) builder.setPassword(spec.credential)
            builder.createIceServer()
        }
    }
}

class WebRtcCallManager(
    private val context: Context,
    private val isVideoCall: Boolean,
    private val sharedEglBase: EglBase? = null,
    iceServerSpecs: List<IceServerSpec> = IceServerConfigBuilder.defaultStunSpecs(),
    private val onLocalIceCandidate: (IceCandidate) -> Unit,
) {
    @Volatile
    private var currentIceServerSpecs: List<IceServerSpec> = iceServerSpecs
    private val ownsEglBase = isVideoCall && sharedEglBase == null
    val eglBase: EglBase? = if (isVideoCall) (sharedEglBase ?: EglBase.create()) else null

    private val _connectionState = MutableStateFlow(WebRtcConnectionState.IDLE)
    val connectionState: StateFlow<WebRtcConnectionState> = _connectionState.asStateFlow()

    private val _iceFailed = MutableStateFlow(false)
    val iceFailed: StateFlow<Boolean> = _iceFailed.asStateFlow()

    private val _networkStats = MutableStateFlow(CallNetworkStats())
    val networkStats: StateFlow<CallNetworkStats> = _networkStats.asStateFlow()

    private val _localVideoTrack = MutableStateFlow<VideoTrack?>(null)
    val localVideoTrack: StateFlow<VideoTrack?> = _localVideoTrack.asStateFlow()

    private val _remoteVideoTrack = MutableStateFlow<VideoTrack?>(null)
    val remoteVideoTrack: StateFlow<VideoTrack?> = _remoteVideoTrack.asStateFlow()

    private val _groupRemoteVideoTracks = MutableStateFlow<Map<String, VideoTrack>>(emptyMap())
    val groupRemoteVideoTracks: StateFlow<Map<String, VideoTrack>> = _groupRemoteVideoTracks.asStateFlow()

    private val _groupPeerStates = MutableStateFlow<Map<String, WebRtcConnectionState>>(emptyMap())
    val groupPeerStates: StateFlow<Map<String, WebRtcConnectionState>> = _groupPeerStates.asStateFlow()

    private val _audioRoute = MutableStateFlow(
        if (isVideoCall) AudioRoute.SPEAKER else AudioRoute.EARPIECE
    )
    val audioRoute: StateFlow<AudioRoute> = _audioRoute.asStateFlow()

    private val _bluetoothAvailable = MutableStateFlow(false)
    val bluetoothAvailable: StateFlow<Boolean> = _bluetoothAvailable.asStateFlow()

    private val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private var previousAudioMode: Int = audioManager.mode
    private var previousSpeakerState: Boolean = false
    private var audioFocusRequest: AudioFocusRequest? = null
    @Suppress("DEPRECATION")
    private val legacyAudioFocusListener = AudioManager.OnAudioFocusChangeListener { }
    private var prevPacketsLost: Long = 0L
    private var prevPacketsReceived: Long = 0L

    private var audioDeviceCallback: AudioDeviceCallback? = null

    @Volatile
    private var factory: PeerConnectionFactory? = null
    @Volatile
    private var peerConnection: PeerConnection? = null
    private var audioSource: AudioSource? = null
    private var localAudioTrack: AudioTrack? = null
    private var videoSource: VideoSource? = null
    private var videoCapturer: CameraVideoCapturer? = null
    private var surfaceTextureHelper: SurfaceTextureHelper? = null
    private var localVideoTrackRef: VideoTrack? = null
    private val disposed = AtomicBoolean(false)
    private val disposeLock = Any()

    private val pendingRemoteCandidates = mutableListOf<IceCandidate>()
    private var remoteDescriptionSet = false

    // Multi-peer group mesh state sharing a single PeerConnectionFactory & local tracks
    private val groupPeers = ConcurrentHashMap<String, PeerConnection>()
    private val groupRemoteDescSet = ConcurrentHashMap<String, Boolean>()
    private val groupPendingIce = ConcurrentHashMap<String, MutableList<IceCandidate>>()

    private fun buildIceConfig(): PeerConnection.RTCConfiguration {
        val iceServers = IceServerConfigBuilder.buildIceServers(currentIceServerSpecs)
        return PeerConnection.RTCConfiguration(iceServers).apply {
            iceTransportsType = PeerConnection.IceTransportsType.ALL
            sdpSemantics = PeerConnection.SdpSemantics.UNIFIED_PLAN
            continualGatheringPolicy = PeerConnection.ContinualGatheringPolicy.GATHER_CONTINUALLY
        }
    }

    fun updateIceConfiguration(newSpecs: List<IceServerSpec>): Boolean {
        if (disposed.get() || newSpecs.isEmpty()) return false
        currentIceServerSpecs = newSpecs
        val config = buildIceConfig()
        var updated = true
        peerConnection?.let { pc ->
            if (!runCatching { pc.setConfiguration(config) }.getOrDefault(false)) {
                updated = false
            }
        }
        groupPeers.values.forEach { pc ->
            if (!runCatching { pc.setConfiguration(config) }.getOrDefault(false)) {
                updated = false
            }
        }
        return updated
    }

    private fun ensureFactoryAndLocalTracks(): PeerConnectionFactory? {
        if (disposed.get()) return null
        factory?.let { return it }

        configureCommunicationAudio()
        refreshBluetoothAvailability()

        return try {
            PeerConnectionFactory.initialize(
                PeerConnectionFactory.InitializationOptions.builder(context.applicationContext)
                    .setEnableInternalTracer(false)
                    .createInitializationOptions()
            )
            val factoryBuilder = PeerConnectionFactory.builder()
            val activeEgl = eglBase
            if (isVideoCall && activeEgl != null) {
                val encoderFactory = DefaultVideoEncoderFactory(activeEgl.eglBaseContext, true, true)
                val decoderFactory = DefaultVideoDecoderFactory(activeEgl.eglBaseContext)
                factoryBuilder
                    .setVideoEncoderFactory(encoderFactory)
                    .setVideoDecoderFactory(decoderFactory)
            }
            val pcFactory = factoryBuilder.createPeerConnectionFactory()
            factory = pcFactory

            if (hasPermission(Manifest.permission.RECORD_AUDIO)) {
                val audioConstraints = MediaConstraints().apply {
                    mandatory.add(MediaConstraints.KeyValuePair("googEchoCancellation", "true"))
                    mandatory.add(MediaConstraints.KeyValuePair("googNoiseSuppression", "true"))
                    mandatory.add(MediaConstraints.KeyValuePair("googAutoGainControl", "true"))
                }
                val aSrc = pcFactory.createAudioSource(audioConstraints)
                audioSource = aSrc
                val aTrack = pcFactory.createAudioTrack("WESAL_AUDIO_0", aSrc)
                aTrack.setEnabled(true)
                localAudioTrack = aTrack
            }

            if (isVideoCall && activeEgl != null && hasPermission(Manifest.permission.CAMERA)) {
                val enumerator = Camera2Enumerator(context)
                val deviceName = enumerator.deviceNames.firstOrNull { enumerator.isFrontFacing(it) }
                    ?: enumerator.deviceNames.firstOrNull()
                if (deviceName != null) {
                    val capturer = enumerator.createCapturer(deviceName, null)
                    if (capturer != null) {
                        videoCapturer = capturer
                        val texHelper = SurfaceTextureHelper.create("WesalCaptureThread", activeEgl.eglBaseContext)
                        surfaceTextureHelper = texHelper
                        val vSrc = pcFactory.createVideoSource(capturer.isScreencast)
                        videoSource = vSrc
                        capturer.initialize(texHelper, context.applicationContext, vSrc.capturerObserver)
                        capturer.startCapture(640, 480, 24)
                        val vTrack = pcFactory.createVideoTrack("WESAL_VIDEO_0", vSrc)
                        vTrack.setEnabled(true)
                        localVideoTrackRef = vTrack
                        _localVideoTrack.value = vTrack
                    }
                }
            }
            pcFactory
        } catch (t: Throwable) {
            Log.e("WebRtcCallManager", "Initialization warning: ${t.message}")
            WesalCrashlytics.reportError(
                domain = ErrorDomain.WEBRTC,
                stage = "webrtc_factory_init",
                throwable = t,
                extras = mapOf("is_video" to isVideoCall.toString()),
            )
            null
        }
    }

    fun initializeGroupMesh() {
        ensureFactoryAndLocalTracks()
    }

    fun initialize() {
        if (disposed.get() || peerConnection != null) return
        val pcFactory = ensureFactoryAndLocalTracks() ?: return
        try {
            val pc = pcFactory.createPeerConnection(buildIceConfig(), object : PeerConnection.Observer {
                override fun onSignalingChange(state: PeerConnection.SignalingState?) {}

                override fun onIceConnectionChange(state: PeerConnection.IceConnectionState?) {
                    when (state) {
                        PeerConnection.IceConnectionState.CHECKING ->
                            _connectionState.value = WebRtcConnectionState.CONNECTING
                        PeerConnection.IceConnectionState.CONNECTED,
                        PeerConnection.IceConnectionState.COMPLETED ->
                            _connectionState.value = WebRtcConnectionState.CONNECTED
                        PeerConnection.IceConnectionState.DISCONNECTED ->
                            _connectionState.value = WebRtcConnectionState.RECONNECTING
                        PeerConnection.IceConnectionState.FAILED -> {
                            WesalCrashlytics.logWarning(
                                domain = ErrorDomain.WEBRTC,
                                stage = "webrtc_ice_failed",
                                message = "ICE connection transitioned to FAILED",
                            )
                            if (!disposed.get()) {
                                _iceFailed.value = true
                                _connectionState.value = WebRtcConnectionState.ENDED
                            }
                        }
                        PeerConnection.IceConnectionState.CLOSED ->
                            if (!disposed.get()) _connectionState.value = WebRtcConnectionState.ENDED
                        else -> {}
                    }
                }

                override fun onIceConnectionReceivingChange(receiving: Boolean) {}
                override fun onIceGatheringChange(state: PeerConnection.IceGatheringState?) {}

                override fun onIceCandidate(candidate: IceCandidate?) {
                    if (candidate != null && !disposed.get()) {
                        onLocalIceCandidate(candidate)
                    }
                }

                override fun onIceCandidatesRemoved(candidates: Array<out IceCandidate>?) {}
                override fun onAddStream(stream: MediaStream?) {
                    val vTrack = stream?.videoTracks?.firstOrNull()
                    if (vTrack != null) _remoteVideoTrack.value = vTrack
                }

                override fun onRemoveStream(stream: MediaStream?) {}
                override fun onDataChannel(channel: DataChannel?) {}
                override fun onRenegotiationNeeded() {}

                override fun onAddTrack(receiver: RtpReceiver?, streams: Array<out MediaStream>?) {
                    val track = receiver?.track()
                    if (track is VideoTrack) {
                        _remoteVideoTrack.value = track
                    }
                }

                override fun onTrack(transceiver: RtpTransceiver?) {
                    val track = transceiver?.receiver?.track()
                    if (track is VideoTrack) {
                        _remoteVideoTrack.value = track
                    }
                }
            }) ?: return

            peerConnection = pc
            localAudioTrack?.let { pc.addTrack(it, listOf("WESAL_STREAM")) }
            _localVideoTrack.value?.let { pc.addTrack(it, listOf("WESAL_STREAM")) }
        } catch (t: Throwable) {
            Log.e("WebRtcCallManager", "PeerConnection creation warning: ${t.message}")
            WesalCrashlytics.reportError(
                domain = ErrorDomain.WEBRTC,
                stage = "webrtc_peer_connection",
                throwable = t,
            )
        }
    }

    private fun updateOverallGroupConnectionState() {
        val states = _groupPeerStates.value.values
        _connectionState.value = when {
            states.any { it == WebRtcConnectionState.CONNECTED } -> WebRtcConnectionState.CONNECTED
            states.any { it == WebRtcConnectionState.CONNECTING } -> WebRtcConnectionState.CONNECTING
            states.any { it == WebRtcConnectionState.RECONNECTING } -> WebRtcConnectionState.RECONNECTING
            groupPeers.isNotEmpty() -> WebRtcConnectionState.CONNECTING
            else -> WebRtcConnectionState.IDLE
        }
    }

    private fun getOrCreateGroupPeer(
        peerUid: String,
        onPeerIceCandidate: (String, IceCandidate) -> Unit,
    ): PeerConnection? {
        if (disposed.get()) return null
        groupPeers[peerUid]?.let { return it }
        val pcFactory = ensureFactoryAndLocalTracks() ?: return null
        val pc = pcFactory.createPeerConnection(buildIceConfig(), object : PeerConnection.Observer {
            override fun onSignalingChange(state: PeerConnection.SignalingState?) {}

            override fun onIceConnectionChange(state: PeerConnection.IceConnectionState?) {
                val mapped = when (state) {
                    PeerConnection.IceConnectionState.CHECKING -> WebRtcConnectionState.CONNECTING
                    PeerConnection.IceConnectionState.CONNECTED,
                    PeerConnection.IceConnectionState.COMPLETED -> WebRtcConnectionState.CONNECTED
                    PeerConnection.IceConnectionState.DISCONNECTED -> WebRtcConnectionState.RECONNECTING
                    PeerConnection.IceConnectionState.FAILED,
                    PeerConnection.IceConnectionState.CLOSED -> WebRtcConnectionState.ENDED
                    else -> null
                }
                if (mapped != null && !disposed.get()) {
                    _groupPeerStates.update { it + (peerUid to mapped) }
                    updateOverallGroupConnectionState()
                }
            }

            override fun onIceConnectionReceivingChange(receiving: Boolean) {}
            override fun onIceGatheringChange(state: PeerConnection.IceGatheringState?) {}

            override fun onIceCandidate(candidate: IceCandidate?) {
                if (candidate != null && !disposed.get()) {
                    onPeerIceCandidate(peerUid, candidate)
                }
            }

            override fun onIceCandidatesRemoved(candidates: Array<out IceCandidate>?) {}
            override fun onAddStream(stream: MediaStream?) {
                val vTrack = stream?.videoTracks?.firstOrNull()
                if (vTrack != null) {
                    _groupRemoteVideoTracks.update { it + (peerUid to vTrack) }
                }
            }

            override fun onRemoveStream(stream: MediaStream?) {}
            override fun onDataChannel(channel: DataChannel?) {}
            override fun onRenegotiationNeeded() {}

            override fun onAddTrack(receiver: RtpReceiver?, streams: Array<out MediaStream>?) {
                val track = receiver?.track()
                if (track is VideoTrack) {
                    _groupRemoteVideoTracks.update { it + (peerUid to track) }
                }
            }

            override fun onTrack(transceiver: RtpTransceiver?) {
                val track = transceiver?.receiver?.track()
                if (track is VideoTrack) {
                    _groupRemoteVideoTracks.update { it + (peerUid to track) }
                }
            }
        }) ?: return null

        localAudioTrack?.let { pc.addTrack(it, listOf("WESAL_STREAM")) }
        _localVideoTrack.value?.let { pc.addTrack(it, listOf("WESAL_STREAM")) }
        groupPeers[peerUid] = pc
        groupRemoteDescSet.putIfAbsent(peerUid, false)
        _groupPeerStates.update { it + (peerUid to WebRtcConnectionState.CONNECTING) }
        updateOverallGroupConnectionState()
        return pc
    }

    suspend fun createGroupPeerOffer(
        peerUid: String,
        onPeerIceCandidate: (String, IceCandidate) -> Unit,
    ): String? {
        val pc = getOrCreateGroupPeer(peerUid, onPeerIceCandidate) ?: return null
        return createOfferForPc(pc)
    }

    suspend fun acceptGroupPeerOfferAndCreateAnswer(
        peerUid: String,
        offerSdp: String,
        onPeerIceCandidate: (String, IceCandidate) -> Unit,
    ): String? {
        val pc = getOrCreateGroupPeer(peerUid, onPeerIceCandidate) ?: return null
        val remoteOk = applyRemoteDescForGroupPeer(peerUid, pc, SessionDescription(SessionDescription.Type.OFFER, offerSdp))
        if (!remoteOk) return null
        return createAnswerForPc(pc)
    }

    suspend fun applyGroupPeerAnswer(peerUid: String, answerSdp: String) {
        if (groupRemoteDescSet[peerUid] == true) return
        val pc = groupPeers[peerUid] ?: return
        applyRemoteDescForGroupPeer(peerUid, pc, SessionDescription(SessionDescription.Type.ANSWER, answerSdp))
    }

    fun addGroupPeerIceCandidate(peerUid: String, candidate: IceCandidate) {
        val pc = groupPeers[peerUid]
        if (pc != null && groupRemoteDescSet[peerUid] == true) {
            pc.addIceCandidate(candidate)
        } else {
            val list = groupPendingIce.getOrPut(peerUid) { mutableListOf() }
            synchronized(list) { list.add(candidate) }
        }
    }

    fun removeGroupPeer(peerUid: String) {
        val pc = groupPeers.remove(peerUid)
        runCatching { pc?.close() }
        runCatching { pc?.dispose() }
        groupRemoteDescSet.remove(peerUid)
        groupPendingIce.remove(peerUid)
        _groupRemoteVideoTracks.update { it - peerUid }
        _groupPeerStates.update { it - peerUid }
        updateOverallGroupConnectionState()
    }

    private suspend fun applyRemoteDescForGroupPeer(
        peerUid: String,
        pc: PeerConnection,
        sdp: SessionDescription,
    ): Boolean {
        val ok = setRemoteDescForPc(pc, sdp)
        if (ok) {
            groupRemoteDescSet[peerUid] = true
            groupPendingIce[peerUid]?.let { pending ->
                synchronized(pending) {
                    pending.forEach { pc.addIceCandidate(it) }
                    pending.clear()
                }
            }
        }
        return ok
    }

    private suspend fun createOfferForPc(pc: PeerConnection): String? {
        val constraints = MediaConstraints().apply {
            mandatory.add(MediaConstraints.KeyValuePair("OfferToReceiveAudio", "true"))
            mandatory.add(MediaConstraints.KeyValuePair("OfferToReceiveVideo", if (isVideoCall) "true" else "false"))
        }
        val offer = suspendCancellableCoroutine<SessionDescription?> { cont ->
            pc.createOffer(object : SimpleSdpObserver() {
                override fun onCreateSuccess(sdp: SessionDescription?) {
                    if (cont.isActive) cont.resume(sdp)
                }

                override fun onCreateFailure(error: String?) {
                    WesalCrashlytics.logWarning(
                        domain = ErrorDomain.WEBRTC,
                        stage = "webrtc_create_offer_failed",
                        message = error ?: "Offer creation failed",
                    )
                    if (cont.isActive) cont.resume(null)
                }
            }, constraints)
        } ?: return null

        val setOk = suspendCancellableCoroutine<Boolean> { cont ->
            pc.setLocalDescription(object : SimpleSdpObserver() {
                override fun onSetSuccess() {
                    if (cont.isActive) cont.resume(true)
                }

                override fun onSetFailure(error: String?) {
                    WesalCrashlytics.logWarning(
                        domain = ErrorDomain.WEBRTC,
                        stage = "webrtc_set_local_offer_failed",
                        message = error ?: "setLocalDescription(offer) failed",
                    )
                    if (cont.isActive) cont.resume(false)
                }
            }, offer)
        }
        return if (setOk) offer.description else null
    }

    private suspend fun createAnswerForPc(pc: PeerConnection): String? {
        val constraints = MediaConstraints().apply {
            mandatory.add(MediaConstraints.KeyValuePair("OfferToReceiveAudio", "true"))
            mandatory.add(MediaConstraints.KeyValuePair("OfferToReceiveVideo", if (isVideoCall) "true" else "false"))
        }
        val answer = suspendCancellableCoroutine<SessionDescription?> { cont ->
            pc.createAnswer(object : SimpleSdpObserver() {
                override fun onCreateSuccess(sdp: SessionDescription?) {
                    if (cont.isActive) cont.resume(sdp)
                }

                override fun onCreateFailure(error: String?) {
                    WesalCrashlytics.logWarning(
                        domain = ErrorDomain.WEBRTC,
                        stage = "webrtc_create_answer_failed",
                        message = error ?: "Answer creation failed",
                    )
                    if (cont.isActive) cont.resume(null)
                }
            }, constraints)
        } ?: return null

        val localSet = suspendCancellableCoroutine<Boolean> { cont ->
            pc.setLocalDescription(object : SimpleSdpObserver() {
                override fun onSetSuccess() {
                    if (cont.isActive) cont.resume(true)
                }

                override fun onSetFailure(error: String?) {
                    WesalCrashlytics.logWarning(
                        domain = ErrorDomain.WEBRTC,
                        stage = "webrtc_set_local_answer_failed",
                        message = error ?: "setLocalDescription(answer) failed",
                    )
                    if (cont.isActive) cont.resume(false)
                }
            }, answer)
        }
        return if (localSet) answer.description else null
    }

    private suspend fun setRemoteDescForPc(pc: PeerConnection, sdp: SessionDescription): Boolean =
        suspendCancellableCoroutine { cont ->
            pc.setRemoteDescription(object : SimpleSdpObserver() {
                override fun onSetSuccess() {
                    if (cont.isActive) cont.resume(true)
                }

                override fun onSetFailure(error: String?) {
                    WesalCrashlytics.logWarning(
                        domain = ErrorDomain.WEBRTC,
                        stage = "webrtc_set_remote_desc_failed",
                        message = error ?: "setRemoteDescription failed",
                    )
                    if (cont.isActive) cont.resume(false)
                }
            }, sdp)
        }

    suspend fun createOfferSdp(): String? {
        if (disposed.get()) return null
        val pc = peerConnection ?: return null
        _connectionState.value = WebRtcConnectionState.CONNECTING
        return createOfferForPc(pc)
    }

    suspend fun acceptOfferAndCreateAnswer(offerSdp: String): String? {
        if (disposed.get()) return null
        val pc = peerConnection ?: return null
        _connectionState.value = WebRtcConnectionState.CONNECTING
        val remoteSet = applyRemoteDescriptionInternal(SessionDescription(SessionDescription.Type.OFFER, offerSdp))
        if (!remoteSet || disposed.get()) return null
        return createAnswerForPc(pc)
    }

    suspend fun applyRemoteAnswer(answerSdp: String) {
        if (disposed.get() || remoteDescriptionSet) return
        applyRemoteDescriptionInternal(SessionDescription(SessionDescription.Type.ANSWER, answerSdp))
    }

    private suspend fun applyRemoteDescriptionInternal(sdp: SessionDescription): Boolean {
        if (disposed.get()) return false
        val pc = peerConnection ?: return false
        val ok = setRemoteDescForPc(pc, sdp)
        if (ok && !disposed.get()) {
            remoteDescriptionSet = true
            pendingRemoteCandidates.forEach { pc.addIceCandidate(it) }
            pendingRemoteCandidates.clear()
        }
        return ok
    }

    fun addRemoteIceCandidate(candidate: IceCandidate) {
        if (disposed.get()) return
        val pc = peerConnection
        if (pc != null && remoteDescriptionSet) {
            runCatching { pc.addIceCandidate(candidate) }
        } else {
            pendingRemoteCandidates.add(candidate)
        }
    }

    suspend fun pollNetworkStats() {
        if (disposed.get()) return
        val pc = peerConnection ?: groupPeers.values.firstOrNull() ?: return
        val statsSnapshot = suspendCancellableCoroutine<CallNetworkStats?> { cont ->
            if (disposed.get()) {
                if (cont.isActive) cont.resume(null)
                return@suspendCancellableCoroutine
            }
            pc.getStats { report ->
                if (disposed.get()) {
                    if (cont.isActive) cont.resume(null)
                    return@getStats
                }
                var rttMs: Int? = null
                var totalLost = 0L
                var totalReceived = 0L
                var hasInbound = false

                report.statsMap.values.forEach { stats ->
                    when (stats.type) {
                        "candidate-pair" -> {
                            val pairState = stats.members["state"] as? String
                            val nominated = stats.members["nominated"] as? Boolean ?: false
                            if (pairState == "succeeded" || nominated) {
                                val rttSec = (stats.members["currentRoundTripTime"] as? Number)?.toDouble()
                                if (rttSec != null && rttSec >= 0.0) {
                                    rttMs = (rttSec * 1000.0).roundToInt().coerceAtLeast(1)
                                }
                            }
                        }
                        "inbound-rtp" -> {
                            val lost = (stats.members["packetsLost"] as? Number)?.toLong() ?: 0L
                            val received = (stats.members["packetsReceived"] as? Number)?.toLong() ?: 0L
                            totalLost += lost.coerceAtLeast(0L)
                            totalReceived += received.coerceAtLeast(0L)
                            hasInbound = true
                        }
                    }
                }

                val lossPct: Double? = if (hasInbound) {
                    val deltaLost = (totalLost - prevPacketsLost).coerceAtLeast(0L)
                    val deltaRx = (totalReceived - prevPacketsReceived).coerceAtLeast(0L)
                    prevPacketsLost = totalLost
                    prevPacketsReceived = totalReceived
                    val total = deltaLost + deltaRx
                    if (total > 0L) ((deltaLost.toDouble() / total.toDouble()) * 100.0) else null
                } else {
                    null
                }

                val quality = when {
                    rttMs == null && lossPct == null -> NetworkQuality.UNKNOWN
                    (rttMs ?: 0) <= 150 && (lossPct ?: 0.0) < 1.5 -> NetworkQuality.EXCELLENT
                    (rttMs ?: 0) <= 320 && (lossPct ?: 0.0) < 5.0 -> NetworkQuality.FAIR
                    else -> NetworkQuality.POOR
                }

                if (cont.isActive) {
                    cont.resume(CallNetworkStats(quality = quality, rttMs = rttMs, packetLossPercent = lossPct))
                }
            }
        }
        if (statsSnapshot != null) {
            _networkStats.value = statsSnapshot
        }
    }

    fun setMicMuted(muted: Boolean) {
        runCatching { localAudioTrack?.setEnabled(!muted) }
    }

    fun setLocalVideoEnabled(enabled: Boolean) {
        runCatching { _localVideoTrack.value?.setEnabled(enabled) }
    }

    fun switchCamera() {
        runCatching { videoCapturer?.switchCamera(null) }
    }

    fun hasBluetoothConnectPermission(): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.S || hasPermission(Manifest.permission.BLUETOOTH_CONNECT)

    fun refreshBluetoothAvailability() {
        val btConnected = runCatching {
            if (!hasBluetoothConnectPermission()) return@runCatching false
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                audioManager.availableCommunicationDevices.any {
                    it.type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO ||
                        it.type == AudioDeviceInfo.TYPE_BLE_HEADSET
                }
            } else {
                audioManager.getDevices(AudioManager.GET_DEVICES_OUTPUTS).any {
                    it.type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO ||
                        it.type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP
                } || @Suppress("DEPRECATION") audioManager.isBluetoothScoAvailableOffCall
            }
        }.getOrDefault(false)
        _bluetoothAvailable.value = btConnected
        if (!btConnected && _audioRoute.value == AudioRoute.BLUETOOTH && !disposed.get()) {
            selectAudioRoute(if (isVideoCall) AudioRoute.SPEAKER else AudioRoute.EARPIECE)
        }
    }

    fun selectAudioRoute(route: AudioRoute) {
        if (disposed.get()) return
        if (route == AudioRoute.BLUETOOTH && !hasBluetoothConnectPermission()) {
            return
        }
        _audioRoute.value = route
        runCatching {
            audioManager.mode = AudioManager.MODE_IN_COMMUNICATION
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val targetType = when (route) {
                    AudioRoute.SPEAKER -> AudioDeviceInfo.TYPE_BUILTIN_SPEAKER
                    AudioRoute.BLUETOOTH -> AudioDeviceInfo.TYPE_BLUETOOTH_SCO
                    AudioRoute.EARPIECE -> AudioDeviceInfo.TYPE_BUILTIN_EARPIECE
                }
                val match = audioManager.availableCommunicationDevices.firstOrNull {
                    it.type == targetType ||
                        (route == AudioRoute.BLUETOOTH && it.type == AudioDeviceInfo.TYPE_BLE_HEADSET)
                }
                if (match != null) {
                    audioManager.setCommunicationDevice(match)
                } else {
                    audioManager.clearCommunicationDevice()
                    @Suppress("DEPRECATION")
                    audioManager.isSpeakerphoneOn = (route == AudioRoute.SPEAKER)
                }
            } else {
                @Suppress("DEPRECATION")
                when (route) {
                    AudioRoute.SPEAKER -> {
                        audioManager.stopBluetoothSco()
                        audioManager.isBluetoothScoOn = false
                        audioManager.isSpeakerphoneOn = true
                    }
                    AudioRoute.BLUETOOTH -> {
                        audioManager.isSpeakerphoneOn = false
                        audioManager.startBluetoothSco()
                        audioManager.isBluetoothScoOn = true
                    }
                    AudioRoute.EARPIECE -> {
                        audioManager.stopBluetoothSco()
                        audioManager.isBluetoothScoOn = false
                        audioManager.isSpeakerphoneOn = false
                    }
                }
            }
        }
    }

    private fun configureCommunicationAudio() {
        runCatching {
            previousAudioMode = audioManager.mode
            @Suppress("DEPRECATION")
            previousSpeakerState = audioManager.isSpeakerphoneOn
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val focusReq = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
                    .setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_VOICE_COMMUNICATION)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                            .build()
                    )
                    .setAcceptsDelayedFocusGain(false)
                    .build()
                audioFocusRequest = focusReq
                audioManager.requestAudioFocus(focusReq)
            } else {
                @Suppress("DEPRECATION")
                audioManager.requestAudioFocus(
                    legacyAudioFocusListener,
                    AudioManager.STREAM_VOICE_CALL,
                    AudioManager.AUDIOFOCUS_GAIN_TRANSIENT,
                )
            }
            audioManager.mode = AudioManager.MODE_IN_COMMUNICATION
            if (audioDeviceCallback == null) {
                val cb = object : AudioDeviceCallback() {
                    override fun onAudioDevicesAdded(addedDevices: Array<out AudioDeviceInfo>?) {
                        refreshBluetoothAvailability()
                    }

                    override fun onAudioDevicesRemoved(removedDevices: Array<out AudioDeviceInfo>?) {
                        refreshBluetoothAvailability()
                    }
                }
                audioDeviceCallback = cb
                audioManager.registerAudioDeviceCallback(cb, Handler(Looper.getMainLooper()))
            }
            selectAudioRoute(if (isVideoCall) AudioRoute.SPEAKER else AudioRoute.EARPIECE)
        }
    }

    private fun hasPermission(permission: String): Boolean =
        ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED

    /**
     * Immediately mutes/disables outgoing tracks and clears UI video track references so Compose
     * [org.webrtc.SurfaceViewRenderer] instances can detach sinks and release before native
     * [EglBase] and [PeerConnectionFactory] resources are torn down off the main thread.
     */
    fun prepareForDisposal() {
        _connectionState.value = WebRtcConnectionState.ENDED
        runCatching { localAudioTrack?.setEnabled(false) }
        runCatching { localVideoTrackRef?.setEnabled(false) }
        _localVideoTrack.value = null
        _remoteVideoTrack.value = null
        _groupRemoteVideoTracks.value = emptyMap()
        _groupPeerStates.value = emptyMap()
    }

    fun dispose() {
        if (!disposed.compareAndSet(false, true)) return
        synchronized(disposeLock) {
            prepareForDisposal()
            runCatching {
                audioDeviceCallback?.let { audioManager.unregisterAudioDeviceCallback(it) }
                audioDeviceCallback = null
            }
            runCatching { videoCapturer?.stopCapture() }
            runCatching { videoCapturer?.dispose() }
            videoCapturer = null
            runCatching { localVideoTrackRef?.dispose() }
            localVideoTrackRef = null
            runCatching { localAudioTrack?.dispose() }
            localAudioTrack = null
            runCatching { videoSource?.dispose() }
            videoSource = null
            runCatching { audioSource?.dispose() }
            audioSource = null
            runCatching { surfaceTextureHelper?.dispose() }
            surfaceTextureHelper = null

            groupPeers.values.forEach { pc ->
                runCatching { pc.close() }
                runCatching { pc.dispose() }
            }
            groupPeers.clear()
            groupRemoteDescSet.clear()
            groupPendingIce.clear()

            runCatching { peerConnection?.close() }
            runCatching { peerConnection?.dispose() }
            peerConnection = null
            runCatching { factory?.dispose() }
            factory = null
            if (ownsEglBase) {
                runCatching { eglBase?.release() }
            }
            runCatching {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    audioFocusRequest?.let { audioManager.abandonAudioFocusRequest(it) }
                    audioFocusRequest = null
                } else {
                    @Suppress("DEPRECATION")
                    audioManager.abandonAudioFocus(legacyAudioFocusListener)
                }
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    audioManager.clearCommunicationDevice()
                } else {
                    @Suppress("DEPRECATION")
                    audioManager.stopBluetoothSco()
                    @Suppress("DEPRECATION")
                    audioManager.isSpeakerphoneOn = previousSpeakerState
                }
                audioManager.mode = previousAudioMode
            }
        }
    }

    private open class SimpleSdpObserver : SdpObserver {
        override fun onCreateSuccess(sdp: SessionDescription?) {}
        override fun onSetSuccess() {}
        override fun onCreateFailure(error: String?) {}
        override fun onSetFailure(error: String?) {}
    }
}
