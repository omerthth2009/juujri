package com.example.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.media.VoiceNoteManager
import com.example.ui.components.FloatingGlassComposer
import com.example.ui.components.FrostedGlassSurface
import com.example.ui.components.GlassRecordingBar
import com.example.ui.components.GlassVoicePreviewBar
import com.example.ui.components.MediaAttachmentPreviewBar
import com.example.ui.theme.LocalWesalColors
import com.example.ui.viewmodel.ChatRoomViewModel

/**
 * Isolated composer/recording/preview subtree so per-keystroke text updates and high-frequency
 * audio amplitude ticks recompose only this bottom bar instead of the full message timeline.
 */
@Composable
internal fun ChatRoomComposerArea(
    viewModel: ChatRoomViewModel,
    voiceManager: VoiceNoteManager,
    inputTextState: MutableState<String>,
    showEmojiDrawerState: MutableState<Boolean>,
    ephemeralNextMediaState: MutableState<Boolean>,
    canPost: Boolean,
    isChannel: Boolean,
    isCurrentChatMuted: Boolean,
    isPeerBlocked: Boolean,
    peerId: String?,
    onBack: () -> Unit,
    onOpenAttachSheet: () -> Unit,
    onOpenScheduleDialog: () -> Unit,
    onRequestMicPermission: () -> Unit,
    onShowSnackbar: (String) -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val haptics = LocalHapticFeedback.current
    val glass = LocalWesalColors.current

    val isSendingMedia by viewModel.isSendingMedia.collectAsStateWithLifecycle()
    val isPreparingMedia by viewModel.isPreparingMedia.collectAsStateWithLifecycle()
    val stagedAttachments by viewModel.stagedAttachments.collectAsStateWithLifecycle()
    val replyingTo by viewModel.replyingTo.collectAsStateWithLifecycle()
    val editingMessage by viewModel.editingMessage.collectAsStateWithLifecycle()

    val isRecording by voiceManager.isRecording.collectAsStateWithLifecycle()
    val isRecordingPaused by voiceManager.isPausedRecording.collectAsStateWithLifecycle()
    val recordingDurationMs by voiceManager.recordingDurationMs.collectAsStateWithLifecycle()
    val liveAmplitudes by voiceManager.liveAmplitudes.collectAsStateWithLifecycle()
    val previewRecording by voiceManager.previewRecording.collectAsStateWithLifecycle()
    val isPreviewPlaying by voiceManager.isPreviewPlaying.collectAsStateWithLifecycle()
    val previewProgress by voiceManager.previewProgress.collectAsStateWithLifecycle()
    val isDictating by voiceManager.isTranscribing.collectAsStateWithLifecycle()
    val isSpeechSupported = remember(voiceManager) { voiceManager.isSpeechRecognitionSupported() }

    var sentFeedbackNonce by remember { mutableIntStateOf(0) }

    LaunchedEffect(editingMessage?.id) {
        editingMessage?.let {
            inputTextState.value = it.text
        }
    }

    if (!canPost) {
        FrostedGlassSurface(
            shape = RoundedCornerShape(22.dp),
            containerColor = glass.glassHigh,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
        ) {
            if (isChannel) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier
                            .clip(RoundedCornerShape(14.dp))
                            .clickable { viewModel.toggleMuteCurrentChat() }
                            .padding(horizontal = 10.dp, vertical = 6.dp),
                    ) {
                        Icon(
                            imageVector = if (isCurrentChatMuted) Icons.Rounded.NotificationsActive else Icons.AutoMirrored.Rounded.VolumeOff,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(20.dp),
                        )
                        Text(
                            text = if (isCurrentChatMuted) "تفعيل الإشعارات" else "كتم القناة",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier
                            .clip(RoundedCornerShape(14.dp))
                            .clickable { viewModel.leaveChatOrChannel(onBack) }
                            .padding(horizontal = 10.dp, vertical = 6.dp),
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.Logout,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.error,
                            modifier = Modifier.size(19.dp),
                        )
                        Text(
                            text = "مغادرة القناة",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                }
            } else {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = "الإرسال مقيد من قبل مشرفي المجموعة",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    } else if (isPeerBlocked && peerId != null) {
        FrostedGlassSurface(
            shape = RoundedCornerShape(22.dp),
            containerColor = glass.glassHigh,
            onClick = { viewModel.toggleBlockPeer(peerId) },
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(14.dp),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Rounded.Block, contentDescription = null, tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(22.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = "تم حظر جهة الاتصال هذه • انقر لإلغاء الحظر",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.error,
                )
            }
        }
    } else if (isRecording) {
        GlassRecordingBar(
            durationMs = recordingDurationMs,
            amplitudes = liveAmplitudes,
            isPaused = isRecordingPaused,
            maxDurationMs = VoiceNoteManager.MAX_RECORDING_DURATION_MS,
            onTogglePauseResume = {
                if (isRecordingPaused) {
                    voiceManager.resumeRecording(scope)
                } else {
                    voiceManager.pauseRecording()
                }
            },
            onCancel = { voiceManager.cancelRecording() },
            onPreview = {
                voiceManager.finishRecordingForPreview().onFailure { err ->
                    onShowSnackbar(err.localizedMessage ?: "تعذر حفظ المعاينة")
                }
            },
            onSend = {
                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                val useEphemeral = ephemeralNextMediaState.value
                ephemeralNextMediaState.value = false
                voiceManager.stopAndBuildRecording()
                    .onSuccess { rec ->
                        val localPath = rec.localFilePath
                        if (!localPath.isNullOrBlank()) {
                            viewModel.sendVoiceFile(
                                localFilePath = localPath,
                                durationMs = rec.durationMs,
                                waveform = rec.waveform,
                                fileSizeBytes = rec.fileSizeBytes,
                                ephemeral = useEphemeral,
                            )
                        } else {
                            onShowSnackbar("تعذر العثور على ملف التسجيل الصوتي؛ يرجى إعادة التسجيل")
                        }
                    }
                    .onFailure { err ->
                        onShowSnackbar(err.localizedMessage ?: "تعذر حفظ التسجيل")
                    }
            },
        )
    } else if (previewRecording != null) {
        val rec = previewRecording ?: return
        GlassVoicePreviewBar(
            recording = rec,
            isPlaying = isPreviewPlaying,
            progress = previewProgress,
            onTogglePlay = { voiceManager.togglePreviewPlayback(scope) },
            onSeek = { frac -> voiceManager.seekPreview(frac) },
            onDiscard = { voiceManager.discardPreview() },
            onSend = {
                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                val useEphemeral = ephemeralNextMediaState.value
                ephemeralNextMediaState.value = false
                voiceManager.consumePreviewForSend()?.let { ready ->
                    val localPath = ready.localFilePath
                    if (!localPath.isNullOrBlank()) {
                        viewModel.sendVoiceFile(
                            localFilePath = localPath,
                            durationMs = ready.durationMs,
                            waveform = ready.waveform,
                            fileSizeBytes = ready.fileSizeBytes,
                            ephemeral = useEphemeral,
                        )
                    } else {
                        onShowSnackbar("تعذر العثور على ملف التسجيل الصوتي؛ يرجى إعادة التسجيل")
                    }
                }
            },
        )
    } else {
        Column(modifier = Modifier.fillMaxWidth()) {
            AnimatedVisibility(visible = stagedAttachments.isNotEmpty() || isPreparingMedia) {
                MediaAttachmentPreviewBar(
                    attachments = stagedAttachments,
                    isPreparingMedia = isPreparingMedia,
                    ephemeralEnabled = ephemeralNextMediaState.value,
                    onRemoveItem = viewModel::removeStagedAttachment,
                    onClearAll = {
                        viewModel.clearStagedAttachments(deleteFiles = true)
                        ephemeralNextMediaState.value = false
                    },
                )
            }
            FloatingGlassComposer(
                text = inputTextState.value,
                onTextChange = { next ->
                    inputTextState.value = next
                    if (editingMessage == null) {
                        viewModel.onComposerTextChanged(next)
                        viewModel.saveDraft(next)
                    }
                },
                replyingTo = replyingTo,
                editingMessage = editingMessage,
                onCancelReplyOrEdit = {
                    if (editingMessage != null) {
                        inputTextState.value = ""
                        viewModel.cancelEditing()
                    } else {
                        viewModel.setReplyTarget(null)
                    }
                },
                showEmojiDrawer = showEmojiDrawerState.value,
                onToggleEmojiDrawer = { showEmojiDrawerState.value = !showEmojiDrawerState.value },
                onEmojiSelected = { emoji -> inputTextState.value += emoji },
                onAttachClick = onOpenAttachSheet,
                onSendOrSaveClick = {
                    val toSend = inputTextState.value
                    showEmojiDrawerState.value = false
                    when {
                        editingMessage != null -> {
                            viewModel.commitEdit(toSend) { success ->
                                if (success) inputTextState.value = ""
                            }
                        }
                        stagedAttachments.isNotEmpty() -> {
                            val useEphemeral = ephemeralNextMediaState.value
                            ephemeralNextMediaState.value = false
                            inputTextState.value = ""
                            viewModel.sendStagedMediaAttachments(
                                caption = toSend,
                                ephemeral = useEphemeral,
                            ) { }
                        }
                        else -> {
                            if (toSend.isNotBlank()) {
                                inputTextState.value = ""
                                viewModel.sendText(toSend) { success ->
                                    if (success) {
                                        sentFeedbackNonce++
                                    } else if (inputTextState.value.isEmpty()) {
                                        inputTextState.value = toSend
                                    }
                                }
                            }
                        }
                    }
                },
                onMicClick = {
                    val granted = ContextCompat.checkSelfPermission(
                        context,
                        Manifest.permission.RECORD_AUDIO
                    ) == PackageManager.PERMISSION_GRANTED
                    if (granted) {
                        voiceManager.startRecording(scope).onFailure { err ->
                            onShowSnackbar(err.localizedMessage ?: "تعذر بدء التسجيل")
                        }
                    } else {
                        onRequestMicPermission()
                    }
                },
                onScheduleClick = onOpenScheduleDialog,
                isSpeechSupported = isSpeechSupported,
                isDictating = isDictating,
                hasAttachments = stagedAttachments.isNotEmpty(),
                isSending = isSendingMedia,
                sentSuccessNonce = sentFeedbackNonce,
                onToggleDictation = {
                    val granted = ContextCompat.checkSelfPermission(
                        context,
                        Manifest.permission.RECORD_AUDIO
                    ) == PackageManager.PERMISSION_GRANTED
                    if (!granted) {
                        onRequestMicPermission()
                    } else if (isDictating) {
                        voiceManager.stopVoiceDictation()
                    } else {
                        val baseText = inputTextState.value.trimEnd()
                        voiceManager.startVoiceDictation(
                            onPartialOrFinal = { spoken ->
                                inputTextState.value = if (baseText.isEmpty()) spoken else "$baseText $spoken"
                                viewModel.saveDraft(inputTextState.value)
                            },
                            onError = onShowSnackbar,
                        )
                    }
                },
            )
        }
    }
}
