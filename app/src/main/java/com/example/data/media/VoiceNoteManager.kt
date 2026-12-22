package com.example.data.media

import android.content.BroadcastReceiver
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.MediaPlayer
import android.media.MediaRecorder
import android.media.PlaybackParams
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.os.SystemClock
import android.provider.MediaStore
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.util.Base64
import android.util.Base64InputStream
import androidx.compose.runtime.Immutable
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import com.example.core.media.WesalAudioFocusController
import com.example.core.storage.WesalStoragePaths
import com.example.data.notifications.WesalNotificationHelper
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayInputStream
import java.io.File
import java.io.FileInputStream
import java.io.InputStream
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.min

data class RecordedVoiceNote(
    val base64: String = "",
    val durationMs: Long,
    val waveform: List<Long>,
    val localFilePath: String? = null,
    val fileSizeBytes: Long = 0L,
)

@Immutable
data class PlaybackState(
    val playingMessageId: String? = null,
    val isPlaying: Boolean = false,
    val progress: Float = 0f,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val speed: Float = 1.0f,
    val title: String = "",
    val chatId: String? = null,
    val mediaUrl: String? = null,
    val storagePath: String? = null,
    val localFilePath: String? = null,
    val isLoading: Boolean = false,
    val errorMessage: String? = null,
) {
    fun speedLabel(): String = when {
        speed >= 1.9f -> "2x"
        speed >= 1.4f -> "1.5x"
        else -> "1x"
    }
}

sealed interface VoiceExportResult {
    data class SavedToMusic(val fileName: String) : VoiceExportResult
    data class ShareReady(val uri: Uri, val fileName: String) : VoiceExportResult
}

/**
 * Manages voice-note recording, previewing, playback, scrubbing, audio focus, caching, and export.
 *
 * Package `com.example.data.media` encapsulates local media compression, audio recording/playback,
 * sound cues, and remote Supabase Storage object transfers.
 */
class VoiceNoteManager(
    private val context: Context,
    private val storageRepository: SupabaseStorageRepository = SupabaseStorageRepository.getInstance(),
) {
    companion object {
        const val MAX_RECORDING_DURATION_MS = 120_000L
        const val MAX_VOICE_BYTES = 10L * 1024L * 1024L

        fun downsampleWaveform(raw: List<Long>, targetBars: Int = 28): List<Long> {
            val count = targetBars.coerceAtLeast(1)
            if (raw.isEmpty()) {
                return List(count) { 8L }
            }
            if (raw.size == 1 || count == 1) {
                val single = raw.first().coerceIn(8L, 100L)
                return List(count) { single }
            }
            return List(count) { idx ->
                val scaled = idx.toFloat() * raw.lastIndex.toFloat() / (count - 1).toFloat()
                val pos = kotlin.math.round(scaled).toInt().coerceIn(0, raw.lastIndex)
                raw[pos].coerceIn(8L, 100L)
            }
        }
    }

    private val audioFocus = WesalAudioFocusController(context.applicationContext)
    private val cleanupScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val recordingFinalizing = AtomicBoolean(false)
    @Volatile
    private var maxDurationReachedFlag: Boolean = false
    private var recorder: MediaRecorder? = null
    private var outputFile: File? = null
    private var activeSegmentStartMs: Long = 0L
    private var accumulatedDurationMs: Long = 0L
    private var amplitudeJob: Job? = null
    private val collectedAmplitudes = mutableListOf<Long>()

    private val _isRecording = MutableStateFlow(false)
    val isRecording: StateFlow<Boolean> = _isRecording.asStateFlow()

    private val _isPausedRecording = MutableStateFlow(false)
    val isPausedRecording: StateFlow<Boolean> = _isPausedRecording.asStateFlow()

    private val _recordingDurationMs = MutableStateFlow(0L)
    val recordingDurationMs: StateFlow<Long> = _recordingDurationMs.asStateFlow()

    private val _liveAmplitudes = MutableStateFlow<List<Long>>(emptyList())
    val liveAmplitudes: StateFlow<List<Long>> = _liveAmplitudes.asStateFlow()

    private val _previewRecording = MutableStateFlow<RecordedVoiceNote?>(null)
    val previewRecording: StateFlow<RecordedVoiceNote?> = _previewRecording.asStateFlow()

    private val _isPreviewPlaying = MutableStateFlow(false)
    val isPreviewPlaying: StateFlow<Boolean> = _isPreviewPlaying.asStateFlow()

    private val _previewProgress = MutableStateFlow(0f)
    val previewProgress: StateFlow<Float> = _previewProgress.asStateFlow()

    private var player: MediaPlayer? = null
    private var playbackJob: Job? = null
    private var downloadJob: Job? = null
    private var previewPlayer: MediaPlayer? = null
    private var previewJob: Job? = null
    private var currentPreviewTempFile: File? = null
    private var pendingPreviewSeekFraction: Float = 0f
    private val pendingSeekFractions = java.util.concurrent.ConcurrentHashMap<String, Float>()
    @Volatile
    private var activeScrubMessageId: String? = null
    @Volatile
    private var lastSeekDispatchElapsedMs: Long = 0L
    @Volatile
    private var seekSettlingUntilElapsedMs: Long = 0L
    private val _playbackState = MutableStateFlow(PlaybackState())
    val playbackState: StateFlow<PlaybackState> = _playbackState.asStateFlow()

    private var speechRecognizer: SpeechRecognizer? = null
    private val _isTranscribing = MutableStateFlow(false)
    val isTranscribing: StateFlow<Boolean> = _isTranscribing.asStateFlow()

    private var receiverRegistered = false
    private val playbackActionReceiver = object : BroadcastReceiver() {
        override fun onReceive(ctx: Context?, intent: Intent?) {
            when (intent?.action) {
                WesalNotificationHelper.ACTION_VOICE_TOGGLE -> toggleActivePauseResume()
                WesalNotificationHelper.ACTION_VOICE_STOP -> stopPlayback()
            }
        }
    }

    private fun registerActionReceiver() {
        if (receiverRegistered) return
        val filter = IntentFilter().apply {
            addAction(WesalNotificationHelper.ACTION_VOICE_TOGGLE)
            addAction(WesalNotificationHelper.ACTION_VOICE_STOP)
        }
        runCatching {
            ContextCompat.registerReceiver(
                context.applicationContext,
                playbackActionReceiver,
                filter,
                ContextCompat.RECEIVER_NOT_EXPORTED,
            )
            receiverRegistered = true
        }
    }

    fun startRecording(scope: CoroutineScope): Result<Unit> {
        return try {
            stopPlayback()
            discardPreview()
            cancelRecording(synchronous = true)
            recordingFinalizing.set(false)
            maxDurationReachedFlag = false

            val dir = WesalStoragePaths.voiceRecordingsDir(context)
            val file = File(dir, "voice_${System.currentTimeMillis()}.m4a")
            val mediaRecorder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                MediaRecorder(context)
            } else {
                @Suppress("DEPRECATION")
                MediaRecorder()
            }

            audioFocus.requestFocus(WesalAudioFocusController.Usage.VOICE_RECORDING) {
                pauseRecording()
            }

            mediaRecorder.apply {
                setAudioSource(MediaRecorder.AudioSource.MIC)
                setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
                setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
                setAudioEncodingBitRate(32000)
                setAudioSamplingRate(22050)
                setMaxDuration(MAX_RECORDING_DURATION_MS.toInt())
                setOnInfoListener { mr, what, _ ->
                    if (mr === recorder &&
                        (what == MediaRecorder.MEDIA_RECORDER_INFO_MAX_DURATION_REACHED ||
                            what == MediaRecorder.MEDIA_RECORDER_INFO_MAX_FILESIZE_REACHED)
                    ) {
                        maxDurationReachedFlag = true
                        scope.launch(Dispatchers.Main.immediate) {
                            finishRecordingForPreview()
                        }
                    }
                }
                setOnErrorListener { mr, _, _ ->
                    if (mr === recorder) {
                        scope.launch(Dispatchers.Main.immediate) {
                            cancelRecording()
                        }
                    }
                }
                setOutputFile(file.absolutePath)
                prepare()
                start()
            }

            recorder = mediaRecorder
            outputFile = file
            accumulatedDurationMs = 0L
            activeSegmentStartMs = System.currentTimeMillis()
            collectedAmplitudes.clear()
            _isRecording.value = true
            _isPausedRecording.value = false
            _recordingDurationMs.value = 0L
            _liveAmplitudes.value = emptyList()

            launchAmplitudePolling(scope)
            Result.success(Unit)
        } catch (e: Exception) {
            cancelRecording(synchronous = true)
            Result.failure(e)
        }
    }

    fun pauseRecording(): Boolean {
        if (!_isRecording.value || _isPausedRecording.value) return false
        val activeRecorder = recorder ?: return false
        return try {
            activeRecorder.pause()
            accumulatedDurationMs = currentElapsedMs()
            _recordingDurationMs.value = accumulatedDurationMs
            _isPausedRecording.value = true
            amplitudeJob?.cancel()
            amplitudeJob = null
            audioFocus.abandonFocus()
            true
        } catch (_: Exception) {
            false
        }
    }

    fun resumeRecording(scope: CoroutineScope): Boolean {
        if (!_isRecording.value || !_isPausedRecording.value) return false
        val activeRecorder = recorder ?: return false
        if (accumulatedDurationMs >= MAX_RECORDING_DURATION_MS) {
            finishRecordingForPreview()
            return false
        }
        return try {
            audioFocus.requestFocus(WesalAudioFocusController.Usage.VOICE_RECORDING) {
                pauseRecording()
            }
            activeRecorder.resume()
            activeSegmentStartMs = System.currentTimeMillis()
            _isPausedRecording.value = false
            launchAmplitudePolling(scope)
            true
        } catch (_: Exception) {
            false
        }
    }

    private fun currentElapsedMs(): Long {
        if (!_isRecording.value) return accumulatedDurationMs
        if (_isPausedRecording.value) return accumulatedDurationMs.coerceAtMost(MAX_RECORDING_DURATION_MS)
        val seg = (System.currentTimeMillis() - activeSegmentStartMs).coerceAtLeast(0L)
        return (accumulatedDurationMs + seg).coerceAtMost(MAX_RECORDING_DURATION_MS)
    }

    private fun launchAmplitudePolling(scope: CoroutineScope) {
        amplitudeJob?.cancel()
        amplitudeJob = scope.launch(Dispatchers.Main) {
            while (_isRecording.value && !_isPausedRecording.value) {
                val elapsed = currentElapsedMs()
                _recordingDurationMs.value = elapsed
                val amp = try {
                    val raw = recorder?.maxAmplitude ?: 0
                    min(100L, (raw / 327L).coerceIn(8L, 100L))
                } catch (_: Exception) {
                    8L
                }
                collectedAmplitudes.add(amp)
                _liveAmplitudes.value = collectedAmplitudes.takeLast(32)
                if (elapsed >= MAX_RECORDING_DURATION_MS - 150L) {
                    finishRecordingForPreview()
                    break
                }
                delay(120L)
            }
        }
    }

    fun stopAndBuildRecording(): Result<RecordedVoiceNote> {
        if (!recordingFinalizing.compareAndSet(false, true)) {
            val preview = _previewRecording.value
            return if (preview != null) {
                Result.success(preview)
            } else {
                Result.failure(IllegalStateException("لا يوجد تسجيل نشط"))
            }
        }
        val file = outputFile
        if (file == null) {
            recordingFinalizing.set(false)
            return Result.failure(IllegalStateException("لا يوجد تسجيل نشط"))
        }
        val duration = if (maxDurationReachedFlag) {
            MAX_RECORDING_DURATION_MS
        } else {
            currentElapsedMs().coerceAtLeast(500L)
        }
        return try {
            amplitudeJob?.cancel()
            amplitudeJob = null
            val activeRecorder = recorder
            recorder = null
            activeRecorder?.setOnInfoListener(null)
            activeRecorder?.setOnErrorListener(null)
            try {
                // Stop synchronously so the MP4/AAC header is flushed before inspecting file size,
                // then release native recorder handles off the Main thread.
                activeRecorder?.stop()
            } catch (_: Exception) {
            }
            if (activeRecorder != null) {
                cleanupScope.launch {
                    runCatching { activeRecorder.release() }
                }
            }
            _isRecording.value = false
            _isPausedRecording.value = false
            _recordingDurationMs.value = 0L
            accumulatedDurationMs = 0L
            maxDurationReachedFlag = false
            outputFile = null
            audioFocus.abandonFocus()

            val sizeBytes = if (file.exists()) file.length() else 0L
            if (sizeBytes < 256L) {
                deleteFileOffMain(file)
                return Result.failure(IllegalStateException("التسجيل الصوتي قصير جداً أو فارغ"))
            }
            if (sizeBytes > MAX_VOICE_BYTES) {
                deleteFileOffMain(file)
                return Result.failure(IllegalArgumentException("حجم التسجيل الصوتي يتجاوز الحد المسموح"))
            }

            val normalizedWave = downsampleWaveform(collectedAmplitudes, 28)
            Result.success(
                RecordedVoiceNote(
                    base64 = "",
                    durationMs = duration.coerceAtMost(MAX_RECORDING_DURATION_MS),
                    waveform = normalizedWave,
                    localFilePath = file.absolutePath,
                    fileSizeBytes = sizeBytes,
                )
            )
        } catch (e: Exception) {
            deleteFileOffMain(file)
            cancelRecording()
            Result.failure(e)
        } finally {
            recordingFinalizing.set(false)
        }
    }

    fun finishRecordingForPreview(): Result<RecordedVoiceNote> {
        return stopAndBuildRecording().onSuccess { rec ->
            _previewRecording.value = rec
            _previewProgress.value = 0f
            _isPreviewPlaying.value = false
        }
    }

    fun seekPreview(fraction: Float) {
        val clamped = fraction.coerceIn(0f, 1f)
        val active = previewPlayer
        if (active == null) {
            pendingPreviewSeekFraction = clamped
            _previewProgress.value = clamped
            return
        }
        val total = active.duration.coerceAtLeast(1)
        val targetMs = (total * clamped).toInt().coerceIn(0, (total - 150).coerceAtLeast(0))
        runCatching {
            seekPlayerPrecisely(active, targetMs)
            _previewProgress.value = clamped
        }
    }

    fun togglePreviewPlayback(scope: CoroutineScope) {
        val rec = _previewRecording.value ?: return
        val active = previewPlayer
        if (active != null) {
            if (_isPreviewPlaying.value) {
                runCatching { active.pause() }
                _isPreviewPlaying.value = false
                audioFocus.abandonFocus()
            } else {
                audioFocus.requestFocus(WesalAudioFocusController.Usage.VOICE_PLAYBACK) {
                    pausePreviewForAudioFocus()
                }
                runCatching { active.start() }
                _isPreviewPlaying.value = true
            }
            return
        }

        val initialFraction = pendingPreviewSeekFraction.coerceIn(0f, 1f)
        pendingPreviewSeekFraction = 0f
        stopPreviewPlayer()
        previewJob = scope.launch(Dispatchers.IO) {
            runCatching {
                val fileToPlay = rec.localFilePath?.let { File(it) }?.takeIf { it.exists() && it.length() > 0L }
                    ?: rec.base64.takeIf { it.isNotBlank() }?.let { b64 ->
                        val target = WesalStoragePaths.voicePreviewTempFile(context)
                        streamDecodeBase64ToFile(b64, target).getOrNull()?.also {
                            currentPreviewTempFile = it
                        }
                    }
                    ?: return@launch
                val mp = MediaPlayer().apply {
                    setDataSource(fileToPlay.absolutePath)
                    prepare()
                    if (initialFraction > 0f) {
                        val total = duration.coerceAtLeast(0)
                        if (total > 0) {
                            seekPlayerPrecisely(this, (total * initialFraction).toInt().coerceIn(0, (total - 150).coerceAtLeast(0)))
                        }
                    }
                    setOnCompletionListener {
                        stopPreviewPlayer()
                        _previewProgress.value = 0f
                    }
                    audioFocus.requestFocus(WesalAudioFocusController.Usage.VOICE_PLAYBACK) {
                        pausePreviewForAudioFocus()
                    }
                    start()
                }
                withContext(Dispatchers.Main) {
                    previewPlayer = mp
                    _isPreviewPlaying.value = true
                    _previewProgress.value = initialFraction
                    while (previewPlayer === mp) {
                        val snapshot = withContext(Dispatchers.Default) {
                            if (previewPlayer !== mp) null else runCatching {
                                Triple(mp.isPlaying, mp.currentPosition.coerceAtLeast(0), mp.duration.coerceAtLeast(1))
                            }.getOrNull()
                        } ?: break
                        val (playing, pos, total) = snapshot
                        if (playing) {
                            _isPreviewPlaying.value = true
                            _previewProgress.value = (pos.toFloat() / total.toFloat()).coerceIn(0f, 1f)
                            delay(150L)
                        } else {
                            if (_isPreviewPlaying.value) _isPreviewPlaying.value = false
                            delay(250L)
                        }
                    }
                }
            }.onFailure {
                withContext(Dispatchers.Main) {
                    stopPreviewPlayer()
                }
            }
        }
    }

    private fun pausePreviewForAudioFocus() {
        runCatching { previewPlayer?.pause() }
        _isPreviewPlaying.value = false
        audioFocus.abandonFocus()
    }

    fun discardPreview() {
        stopPreviewPlayer()
        val prev = _previewRecording.value
        prev?.localFilePath?.let { path ->
            deleteFileOffMain(File(path))
        }
        pendingPreviewSeekFraction = 0f
        _previewRecording.value = null
        _previewProgress.value = 0f
    }

    fun consumePreviewForSend(): RecordedVoiceNote? {
        val rec = _previewRecording.value ?: return null
        stopPreviewPlayer()
        pendingPreviewSeekFraction = 0f
        _previewRecording.value = null
        _previewProgress.value = 0f
        return rec
    }

    private fun stopPreviewPlayer() {
        previewJob?.cancel()
        previewJob = null
        val oldPreviewPlayer = previewPlayer
        previewPlayer = null
        val tempToDelete = currentPreviewTempFile
        currentPreviewTempFile = null
        _isPreviewPlaying.value = false
        if (!_isRecording.value) {
            audioFocus.abandonFocus()
        }
        releasePlayerOffMain(oldPreviewPlayer, tempToDelete)
    }

    fun cancelRecording(synchronous: Boolean = false) {
        amplitudeJob?.cancel()
        amplitudeJob = null
        val oldRecorder = recorder
        recorder = null
        val oldFile = outputFile
        outputFile = null
        accumulatedDurationMs = 0L
        maxDurationReachedFlag = false
        recordingFinalizing.set(false)
        _isRecording.value = false
        _isPausedRecording.value = false
        _recordingDurationMs.value = 0L
        _liveAmplitudes.value = emptyList()
        if (player == null && previewPlayer == null) {
            audioFocus.abandonFocus()
        }
        oldRecorder?.setOnInfoListener(null)
        oldRecorder?.setOnErrorListener(null)
        if (synchronous) {
            runCatching { oldRecorder?.stop() }
            runCatching { oldRecorder?.release() }
            runCatching { oldFile?.delete() }
        } else if (oldRecorder != null || oldFile != null) {
            cleanupScope.launch {
                runCatching { oldRecorder?.stop() }
                runCatching { oldRecorder?.release() }
                runCatching { oldFile?.delete() }
            }
        }
    }

    fun togglePlayback(
        messageId: String,
        base64: String? = null,
        scope: CoroutineScope,
        title: String = "رسالة صوتية",
        chatId: String? = null,
        mediaUrl: String? = null,
        storagePath: String? = null,
        localFilePath: String? = null,
    ) {
        val current = _playbackState.value
        if (current.playingMessageId == messageId && player != null) {
            toggleActivePauseResume()
            return
        }

        val preservedSpeed = current.speed.takeIf { it in listOf(1.0f, 1.5f, 2.0f) } ?: 1.0f
        val isRetryOrReplay = current.playingMessageId == messageId
        val effectiveChatId = chatId?.takeIf { it.isNotBlank() } ?: if (isRetryOrReplay) current.chatId else null
        val effectiveMediaUrl = mediaUrl?.takeIf { it.isNotBlank() } ?: if (isRetryOrReplay) current.mediaUrl else null
        val effectiveStoragePath = storagePath?.takeIf { it.isNotBlank() } ?: if (isRetryOrReplay) current.storagePath else null
        val effectiveLocalFilePath = localFilePath?.takeIf { it.isNotBlank() } ?: if (isRetryOrReplay) current.localFilePath else null
        val initialPendingFraction = pendingSeekFractions[messageId]?.coerceIn(0f, 1f) ?: 0f
        registerActionReceiver()
        stopPlayback()
        _playbackState.value = PlaybackState(
            playingMessageId = messageId,
            isPlaying = false,
            progress = initialPendingFraction,
            isLoading = true,
            speed = preservedSpeed,
            title = title,
            chatId = effectiveChatId,
            mediaUrl = effectiveMediaUrl,
            storagePath = effectiveStoragePath,
            localFilePath = effectiveLocalFilePath,
            errorMessage = null,
        )

        downloadJob = scope.launch(Dispatchers.Main) {
            try {
                val (audioFile, resolveError) = resolveAudioFileWithError(
                    messageId = messageId,
                    mediaUrl = effectiveMediaUrl,
                    base64 = base64,
                    storagePath = effectiveStoragePath,
                    localFilePath = effectiveLocalFilePath,
                    chatId = effectiveChatId,
                )
                if (audioFile == null || !audioFile.exists() || audioFile.length() <= 0L) {
                    _playbackState.value = PlaybackState(
                        playingMessageId = messageId,
                        progress = initialPendingFraction,
                        speed = preservedSpeed,
                        title = title,
                        chatId = effectiveChatId,
                        mediaUrl = effectiveMediaUrl,
                        storagePath = effectiveStoragePath,
                        localFilePath = effectiveLocalFilePath,
                        isLoading = false,
                        errorMessage = resolveError ?: "تعذر تنزيل المقطع الصوتي • انقر للمحاولة مجدداً",
                    )
                    return@launch
                }

                val pendingFraction = (pendingSeekFractions.remove(messageId) ?: initialPendingFraction)
                    .coerceIn(0f, 1f)
                val mp = withContext(Dispatchers.IO) {
                    MediaPlayer().apply {
                        setDataSource(audioFile.absolutePath)
                        prepare()
                        if (pendingFraction > 0f) {
                            val totalMs = duration.coerceAtLeast(0)
                            if (totalMs > 0) {
                                val targetMs = (totalMs * pendingFraction).toInt()
                                    .coerceIn(0, (totalMs - 200).coerceAtLeast(0))
                                seekPlayerPrecisely(this, targetMs)
                            }
                        }
                        if (preservedSpeed != 1.0f) {
                            runCatching {
                                playbackParams = PlaybackParams().setSpeed(preservedSpeed)
                            }
                        }
                    }
                }.apply {
                    setOnSeekCompleteListener {
                        seekSettlingUntilElapsedMs = 0L
                    }
                    setOnErrorListener { _, _, _ ->
                        stopPlayback()
                        _playbackState.value = PlaybackState(
                            playingMessageId = messageId,
                            speed = preservedSpeed,
                            title = title,
                            chatId = effectiveChatId,
                            mediaUrl = effectiveMediaUrl,
                            storagePath = effectiveStoragePath,
                            localFilePath = effectiveLocalFilePath,
                            isLoading = false,
                            errorMessage = "تعذر تشغيل المقطع الصوتي",
                        )
                        true
                    }
                    setOnCompletionListener {
                        stopPlayback()
                    }
                    audioFocus.requestFocus(WesalAudioFocusController.Usage.VOICE_PLAYBACK) {
                        pausePlaybackForAudioFocus()
                    }
                    start()
                }
                player = mp
                val initialDuration = mp.duration.coerceAtLeast(0).toLong()
                val initialPosition = if (pendingFraction > 0f && initialDuration > 0L) {
                    (initialDuration * pendingFraction).toLong().coerceIn(0L, initialDuration)
                } else {
                    0L
                }
                if (pendingFraction > 0f) {
                    seekSettlingUntilElapsedMs = SystemClock.elapsedRealtime() + 280L
                }
                val nextState = PlaybackState(
                    playingMessageId = messageId,
                    isPlaying = true,
                    progress = pendingFraction,
                    positionMs = initialPosition,
                    durationMs = initialDuration,
                    speed = preservedSpeed,
                    title = title,
                    chatId = effectiveChatId,
                    mediaUrl = effectiveMediaUrl,
                    storagePath = effectiveStoragePath,
                    localFilePath = effectiveLocalFilePath,
                    isLoading = false,
                    errorMessage = null,
                )
                _playbackState.value = nextState
                updatePlaybackNotification(nextState)

                playbackJob = scope.launch(Dispatchers.Main) {
                    while (player === mp) {
                        val nowElapsed = SystemClock.elapsedRealtime()
                        val scrubbingThis = activeScrubMessageId == messageId
                        val settlingSeek = nowElapsed < seekSettlingUntilElapsedMs
                        var isPlayingNow = false
                        if (!scrubbingThis && !settlingSeek) {
                            val snapshot = withContext(Dispatchers.Default) {
                                if (player !== mp) null else runCatching {
                                    Triple(mp.isPlaying, mp.currentPosition.coerceAtLeast(0), mp.duration.coerceAtLeast(1))
                                }.getOrNull()
                            } ?: break
                            val (playing, pos, total) = snapshot
                            isPlayingNow = playing
                            if (playing) {
                                val frac = (pos.toFloat() / total.toFloat()).coerceIn(0f, 1f)
                                val current = _playbackState.value
                                if (!current.isPlaying ||
                                    current.isLoading ||
                                    kotlin.math.abs(frac - current.progress) >= 0.004f ||
                                    pos.toLong() != current.positionMs
                                ) {
                                    _playbackState.value = current.copy(
                                        isPlaying = true,
                                        progress = frac,
                                        positionMs = pos.toLong(),
                                        durationMs = total.toLong(),
                                        isLoading = false,
                                    )
                                }
                            } else if (_playbackState.value.isPlaying || _playbackState.value.isLoading) {
                                _playbackState.value = _playbackState.value.copy(
                                    isPlaying = false,
                                    isLoading = false,
                                )
                            }
                        } else {
                            isPlayingNow = _playbackState.value.isPlaying
                        }
                        delay(if (isPlayingNow) 150L else 250L)
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                stopPlayback()
                _playbackState.value = PlaybackState(
                    playingMessageId = messageId,
                    speed = preservedSpeed,
                    title = title,
                    chatId = effectiveChatId,
                    mediaUrl = effectiveMediaUrl,
                    storagePath = effectiveStoragePath,
                    localFilePath = effectiveLocalFilePath,
                    isLoading = false,
                    errorMessage = e.localizedMessage ?: "تعذر تحميل الرسالة الصوتية",
                )
            }
        }
    }

    suspend fun resolveAudioBytes(
        messageId: String,
        mediaUrl: String?,
        base64: String?,
        storagePath: String? = null,
        localFilePath: String? = null,
        chatId: String? = null,
    ): ByteArray? {
        val file = resolveAudioFile(
            messageId = messageId,
            mediaUrl = mediaUrl,
            base64 = base64,
            storagePath = storagePath,
            localFilePath = localFilePath,
            chatId = chatId,
        ) ?: return null
        return withContext(Dispatchers.IO) {
            runCatching { file.readBytes() }.getOrNull()
        }
    }

    private suspend fun resolveAudioFile(
        messageId: String,
        mediaUrl: String?,
        base64: String?,
        storagePath: String? = null,
        localFilePath: String? = null,
        chatId: String? = null,
    ): File? = resolveAudioFileWithError(
        messageId = messageId,
        mediaUrl = mediaUrl,
        base64 = base64,
        storagePath = storagePath,
        localFilePath = localFilePath,
        chatId = chatId,
    ).first

    private suspend fun resolveAudioFileWithError(
        messageId: String,
        mediaUrl: String?,
        base64: String?,
        storagePath: String? = null,
        localFilePath: String? = null,
        chatId: String? = null,
    ): Pair<File?, String?> = withContext(Dispatchers.IO) {
        if (!localFilePath.isNullOrBlank()) {
            val local = File(localFilePath)
            if (local.exists() && local.length() > 0L) {
                return@withContext local to null
            }
        }

        val cacheDir = WesalStoragePaths.voiceCacheDir(context)
        WesalStoragePaths.capDirectoryFileCount(cacheDir)
        val safeKey = messageId.replace(Regex("[^a-zA-Z0-9_\\-]"), "_").ifBlank {
            "${(mediaUrl ?: storagePath ?: base64).hashCode()}"
        }
        val cached = File(cacheDir, "$safeKey.m4a")
        if (cached.exists() && cached.length() > 0L) {
            return@withContext cached to null
        }

        var lastError: String? = null

        if (!mediaUrl.isNullOrBlank() || !storagePath.isNullOrBlank()) {
            val downloadResult = storageRepository.downloadToFile(
                storagePath = storagePath,
                mediaUrl = mediaUrl,
                destFile = cached,
                chatId = chatId,
                messageId = messageId,
            )
            val resolvedFile = downloadResult.getOrNull()
            if (resolvedFile != null && resolvedFile.exists() && resolvedFile.length() > 0L) {
                return@withContext resolvedFile to null
            }
            lastError = downloadResult.exceptionOrNull()?.localizedMessage
        }

        if (!base64.isNullOrBlank()) {
            streamDecodeBase64ToFile(base64, cached).getOrNull()?.let { file ->
                return@withContext file to null
            }
        }
        null to (lastError ?: "تعذر العثور على الملف الصوتي")
    }

    internal fun streamDecodeBase64ToFile(base64: String, destFile: File): Result<File> {
        val clean = base64.trim()
        if (clean.isEmpty()) {
            return Result.failure(IllegalArgumentException("بيانات الصوت فارغة"))
        }
        return runCatching {
            val bytesResult = MediaCompressor.writeStreamAtomicallyToFile(destFile) { out ->
                val rawStream = ByteArrayInputStream(clean.toByteArray(Charsets.US_ASCII))
                Base64InputStream(rawStream, Base64.DEFAULT).use { decodedStream ->
                    val written = streamCopyBounded(decodedStream, out, MAX_VOICE_BYTES)
                    if (written <= 0L) {
                        throw IllegalArgumentException("تعذر فك تشفير المقطع الصوتي")
                    }
                }
            }.getOrThrow()
            bytesResult
        }
    }

    private fun streamCopyBounded(input: InputStream, output: java.io.OutputStream, maxBytes: Long): Long {
        val buffer = ByteArray(16 * 1024)
        var total = 0L
        var zeroReadCount = 0
        while (true) {
            val read = input.read(buffer)
            if (read == -1) break
            if (read == 0) {
                zeroReadCount++
                if (zeroReadCount > 32) {
                    throw java.io.IOException("Voice decode stream stalled returning 0 bytes")
                }
                continue
            }
            zeroReadCount = 0
            total += read
            if (total > maxBytes) {
                throw IllegalArgumentException("حجم التسجيل الصوتي يتجاوز الحد المسموح")
            }
            output.write(buffer, 0, read)
        }
        output.flush()
        return total
    }

    private fun pausePlaybackForAudioFocus() {
        val activePlayer = player ?: return
        val current = _playbackState.value
        if (current.isPlaying) {
            runCatching { activePlayer.pause() }
            val paused = current.copy(isPlaying = false)
            _playbackState.value = paused
            updatePlaybackNotification(paused)
        }
        audioFocus.abandonFocus()
    }

    private fun toggleActivePauseResume() {
        val activePlayer = player ?: return
        val current = _playbackState.value
        if (current.isPlaying) {
            runCatching { activePlayer.pause() }
            audioFocus.abandonFocus()
            val paused = current.copy(isPlaying = false)
            _playbackState.value = paused
            updatePlaybackNotification(paused)
        } else {
            audioFocus.requestFocus(WesalAudioFocusController.Usage.VOICE_PLAYBACK) {
                pausePlaybackForAudioFocus()
            }
            runCatching {
                if (current.speed != 1.0f) {
                    activePlayer.playbackParams = PlaybackParams().setSpeed(current.speed)
                }
                activePlayer.start()
            }
            val playing = current.copy(isPlaying = true)
            _playbackState.value = playing
            updatePlaybackNotification(playing)
        }
    }

    fun cyclePlaybackSpeed() {
        val current = _playbackState.value
        val nextSpeed = when {
            current.speed < 1.3f -> 1.5f
            current.speed < 1.8f -> 2.0f
            else -> 1.0f
        }
        val activePlayer = player
        if (activePlayer != null) {
            val wasPlaying = activePlayer.isPlaying
            runCatching {
                activePlayer.playbackParams = PlaybackParams().setSpeed(nextSpeed)
                if (!wasPlaying && activePlayer.isPlaying) {
                    activePlayer.pause()
                }
            }
        }
        val updated = current.copy(speed = nextSpeed)
        _playbackState.value = updated
        if (updated.playingMessageId != null) {
            updatePlaybackNotification(updated)
        }
    }

    fun beginScrubbing(messageId: String) {
        activeScrubMessageId = messageId
    }

    fun endScrubbing(messageId: String, finalFraction: Float) {
        if (activeScrubMessageId == messageId) {
            activeScrubMessageId = null
        }
        seekToFraction(messageId = messageId, fraction = finalFraction, commit = true)
    }

    fun seekToFraction(messageId: String, fraction: Float, commit: Boolean = true) {
        val clamped = fraction.coerceIn(0f, 1f)
        val activePlayer = player
        val current = _playbackState.value
        if (activePlayer == null || current.playingMessageId != messageId) {
            pendingSeekFractions[messageId] = clamped
            if (current.playingMessageId == messageId && current.isLoading) {
                _playbackState.value = current.copy(progress = clamped)
            }
            return
        }
        val total = activePlayer.duration.coerceAtLeast(1)
        val maxSeekMs = (total - 180).coerceAtLeast(0)
        val targetMs = (total * clamped).toInt().coerceIn(0, maxSeekMs)
        _playbackState.value = current.copy(
            progress = clamped,
            positionMs = (total * clamped).toLong().coerceIn(0L, total.toLong()),
            durationMs = total.toLong(),
        )
        val nowElapsed = SystemClock.elapsedRealtime()
        if (commit || (nowElapsed - lastSeekDispatchElapsedMs >= 65L)) {
            lastSeekDispatchElapsedMs = nowElapsed
            seekSettlingUntilElapsedMs = nowElapsed + 300L
            runCatching {
                seekPlayerPrecisely(activePlayer, targetMs)
            }
        }
    }

    private fun seekPlayerPrecisely(mp: MediaPlayer, targetMs: Int) {
        val clampedMs = targetMs.coerceAtLeast(0)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            runCatching {
                mp.seekTo(clampedMs.toLong(), MediaPlayer.SEEK_CLOSEST)
            }.onFailure {
                mp.seekTo(clampedMs)
            }
        } else {
            mp.seekTo(clampedMs)
        }
    }

    private fun updatePlaybackNotification(state: PlaybackState) {
        if (state.playingMessageId == null) return
        WesalNotificationHelper.showVoicePlaybackNotification(
            context = context.applicationContext,
            title = state.title,
            isPlaying = state.isPlaying,
            speedLabel = state.speedLabel(),
            chatId = state.chatId,
            messageId = state.playingMessageId,
        )
    }

    suspend fun exportVoiceNoteToDeviceAsync(
        messageId: String,
        mediaUrl: String?,
        base64: String?,
        fileNameHint: String,
        storagePath: String? = null,
        chatId: String? = null,
    ): Result<VoiceExportResult> {
        val audioFile = resolveAudioFile(
            messageId = messageId,
            mediaUrl = mediaUrl,
            base64 = base64,
            storagePath = storagePath,
            chatId = chatId,
        ) ?: return Result.failure(IllegalStateException("تعذر تنزيل المقطع الصوتي للحفظ"))
        return withContext(Dispatchers.IO) {
            writeAudioStreamToDevice(fileNameHint) { out ->
                FileInputStream(audioFile).use { input ->
                    MediaCompressor.streamCopyWithCancellation(input, out, bufferSize = 16 * 1024)
                }
            }
        }
    }

    fun exportVoiceNoteToDevice(base64: String, fileNameHint: String): Result<VoiceExportResult> {
        val clean = base64.trim()
        if (clean.isEmpty()) {
            return Result.failure(IllegalArgumentException("بيانات الصوت فارغة"))
        }
        return writeAudioStreamToDevice(fileNameHint) { out ->
            val rawStream = ByteArrayInputStream(clean.toByteArray(Charsets.US_ASCII))
            Base64InputStream(rawStream, Base64.DEFAULT).use { decodedStream ->
                val written = streamCopyBounded(decodedStream, out, MAX_VOICE_BYTES)
                if (written <= 0L) {
                    throw IllegalArgumentException("تعذر فك تشفير المقطع الصوتي")
                }
            }
        }
    }

    private fun writeAudioStreamToDevice(
        fileNameHint: String,
        writeTo: (java.io.OutputStream) -> Unit,
    ): Result<VoiceExportResult> {
        return runCatching {
            val safeName = fileNameHint
                .replace(Regex("[^a-zA-Z0-9_-]"), "_")
                .ifBlank { "wesal_voice_${System.currentTimeMillis()}" }
                .let { if (it.endsWith(".m4a")) it else "$it.m4a" }

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val values = ContentValues().apply {
                    put(MediaStore.Audio.Media.DISPLAY_NAME, safeName)
                    put(MediaStore.Audio.Media.MIME_TYPE, "audio/mp4")
                    put(MediaStore.Audio.Media.RELATIVE_PATH, "${Environment.DIRECTORY_MUSIC}/Wesal")
                    put(MediaStore.Audio.Media.IS_PENDING, 1)
                }
                val resolver = context.contentResolver
                val itemUri = resolver.insert(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, values)
                    ?: throw IllegalStateException("تعذر إنشاء ملف الصوت")
                try {
                    resolver.openOutputStream(itemUri)?.use { out ->
                        writeTo(out)
                        out.flush()
                    } ?: throw IllegalStateException("تعذر الكتابة إلى وحدة التخزين")
                    values.clear()
                    values.put(MediaStore.Audio.Media.IS_PENDING, 0)
                    resolver.update(itemUri, values, null, null)
                    VoiceExportResult.SavedToMusic(safeName)
                } catch (e: Exception) {
                    resolver.delete(itemUri, null, null)
                    throw e
                }
            } else {
                val dir = WesalStoragePaths.sharedFilesDir(context)
                val out = File(dir, safeName)
                MediaCompressor.writeStreamAtomicallyToFile(out, writeTo).getOrThrow()
                val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", out)
                VoiceExportResult.ShareReady(uri, safeName)
            }
        }
    }

    fun isSpeechRecognitionSupported(): Boolean =
        SpeechRecognizer.isRecognitionAvailable(context)

    fun startVoiceDictation(
        onPartialOrFinal: (String) -> Unit,
        onError: (String) -> Unit,
    ) {
        if (!isSpeechRecognitionSupported()) {
            onError("التفريغ الصوتي الفوري غير مدعوم على هذا الجهاز")
            return
        }
        stopVoiceDictation()
        runCatching {
            val recognizer = SpeechRecognizer.createSpeechRecognizer(context)
            speechRecognizer = recognizer
            recognizer.setRecognitionListener(object : RecognitionListener {
                override fun onReadyForSpeech(params: Bundle?) {
                    _isTranscribing.value = true
                }
                override fun onBeginningOfSpeech() {}
                override fun onRmsChanged(rmsdB: Float) {}
                override fun onBufferReceived(buffer: ByteArray?) {}
                override fun onEndOfSpeech() {
                    _isTranscribing.value = false
                }
                override fun onError(error: Int) {
                    _isTranscribing.value = false
                    onError("تعذر التعرف على الصوت، حاول مجدداً بوضوح")
                }
                override fun onResults(results: Bundle?) {
                    _isTranscribing.value = false
                    val matches = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    val best = matches?.firstOrNull()?.trim().orEmpty()
                    if (best.isNotEmpty()) {
                        onPartialOrFinal(best)
                    } else {
                        onError("لم يتم التقاط نص واضح")
                    }
                }
                override fun onPartialResults(partialResults: Bundle?) {
                    val partial = partialResults
                        ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                        ?.firstOrNull()
                        ?.trim()
                        .orEmpty()
                    if (partial.isNotEmpty()) {
                        onPartialOrFinal(partial)
                    }
                }
                override fun onEvent(eventType: Int, params: Bundle?) {}
            })
            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, "ar")
                putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
            }
            _isTranscribing.value = true
            recognizer.startListening(intent)
        }.onFailure {
            _isTranscribing.value = false
            onError("تعذر تشغيل خدمة التعرف على الكلام")
        }
    }

    fun stopVoiceDictation() {
        _isTranscribing.value = false
        runCatching { speechRecognizer?.stopListening() }
        runCatching { speechRecognizer?.destroy() }
        speechRecognizer = null
    }

    fun stopPlayback() {
        activeScrubMessageId = null
        seekSettlingUntilElapsedMs = 0L
        downloadJob?.cancel()
        downloadJob = null
        playbackJob?.cancel()
        playbackJob = null
        val oldPlayer = player
        player = null
        val keepSpeed = _playbackState.value.speed
        _playbackState.value = PlaybackState(speed = keepSpeed)
        WesalNotificationHelper.dismissVoicePlaybackNotification(context.applicationContext)
        if (!_isRecording.value) {
            audioFocus.abandonFocus()
        }
        releasePlayerOffMain(oldPlayer, null)
    }

    private fun releasePlayerOffMain(oldPlayer: MediaPlayer?, fileToDelete: File?) {
        oldPlayer?.setOnCompletionListener(null)
        oldPlayer?.setOnErrorListener(null)
        oldPlayer?.setOnSeekCompleteListener(null)
        if (oldPlayer != null || fileToDelete != null) {
            cleanupScope.launch {
                runCatching { oldPlayer?.stop() }
                runCatching { oldPlayer?.release() }
                runCatching { fileToDelete?.delete() }
            }
        }
    }

    private fun deleteFileOffMain(file: File?) {
        if (file == null) return
        cleanupScope.launch {
            runCatching { file.delete() }
        }
    }

    fun release() {
        cancelRecording()
        discardPreview()
        stopPlayback()
        stopVoiceDictation()
        if (receiverRegistered) {
            runCatching {
                context.applicationContext.unregisterReceiver(playbackActionReceiver)
            }
            receiverRegistered = false
        }
    }

    private fun downsampleWaveform(raw: List<Long>, targetBars: Int): List<Long> =
        VoiceNoteManager.downsampleWaveform(raw, targetBars)
}
