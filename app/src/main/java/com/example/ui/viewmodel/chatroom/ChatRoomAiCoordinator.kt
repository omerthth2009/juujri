package com.example.ui.viewmodel.chatroom

import com.example.data.ai.SmartAiRepository
import com.example.data.ai.SmartThreadToolsResult
import com.example.data.media.VoiceNoteManager
import com.example.data.model.Message
import com.example.data.model.MessageTranslationUiState
import com.example.data.model.UiState
import com.example.data.model.VoiceTranscriptUiState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

internal class ChatRoomAiCoordinator(
    private val scope: CoroutineScope,
    private val chatId: String,
    private val currentUserId: String,
    private val smartAiRepository: SmartAiRepository,
    private val aiFeaturesOptIn: StateFlow<Boolean>,
    private val emitEvent: suspend (String) -> Unit,
) {
    private val _messageTranslations = MutableStateFlow<Map<String, MessageTranslationUiState>>(emptyMap())
    val messageTranslations: StateFlow<Map<String, MessageTranslationUiState>> = _messageTranslations.asStateFlow()

    private val _voiceTranscripts = MutableStateFlow<Map<String, VoiceTranscriptUiState>>(emptyMap())
    val voiceTranscripts: StateFlow<Map<String, VoiceTranscriptUiState>> = _voiceTranscripts.asStateFlow()

    private val _smartToolsState = MutableStateFlow<UiState<SmartThreadToolsResult>?>(null)
    val smartToolsState: StateFlow<UiState<SmartThreadToolsResult>?> = _smartToolsState.asStateFlow()

    fun translateMessageForBubble(
        messageId: String,
        originalText: String,
        targetLanguageAr: String,
    ) {
        if (!aiFeaturesOptIn.value) {
            scope.launch {
                emitEvent("يرجى تفعيل الأدوات الذكية من الإعدادات أولاً")
            }
            return
        }
        scope.launch {
            _messageTranslations.update { current ->
                current + (messageId to MessageTranslationUiState(
                    targetLang = targetLanguageAr,
                    translatedText = current[messageId]?.translatedText.orEmpty(),
                    isLoading = true,
                    error = null,
                ))
            }
            runCatching {
                smartAiRepository.translateMessage(originalText, targetLanguageAr)
            }.onSuccess { translated ->
                _messageTranslations.update { current ->
                    current + (messageId to MessageTranslationUiState(
                        targetLang = targetLanguageAr,
                        translatedText = translated,
                        isLoading = false,
                        error = null,
                    ))
                }
            }.onFailure { err ->
                if (err is CancellationException) throw err
                val errMsg = err.localizedMessage ?: "تعذر إتمام الترجمة الذكية."
                _messageTranslations.update { current ->
                    current + (messageId to MessageTranslationUiState(
                        targetLang = targetLanguageAr,
                        translatedText = current[messageId]?.translatedText.orEmpty(),
                        isLoading = false,
                        error = errMsg,
                    ))
                }
            }
        }
    }

    fun dismissMessageTranslation(messageId: String) {
        _messageTranslations.update { it - messageId }
    }

    fun transcribeVoiceMessage(messageId: String, base64Audio: String) {
        if (!aiFeaturesOptIn.value) {
            scope.launch {
                emitEvent("يرجى تفعيل الأدوات الذكية من الإعدادات أولاً لتفريغ الصوت")
            }
            return
        }
        scope.launch {
            _voiceTranscripts.update { current ->
                current + (messageId to VoiceTranscriptUiState(isLoading = true))
            }
            runCatching {
                smartAiRepository.transcribeAudioNote(base64Audio)
            }.onSuccess { text ->
                _voiceTranscripts.update { current ->
                    current + (messageId to VoiceTranscriptUiState(transcript = text, isLoading = false))
                }
            }.onFailure { err ->
                if (err is CancellationException) throw err
                _voiceTranscripts.update { current ->
                    current + (messageId to VoiceTranscriptUiState(
                        isLoading = false,
                        error = err.localizedMessage ?: "تعذر تفريغ الرسالة الصوتية.",
                    ))
                }
            }
        }
    }

    fun transcribeVoiceNote(message: Message, voiceManager: VoiceNoteManager) {
        if (!aiFeaturesOptIn.value) {
            scope.launch {
                emitEvent("يرجى تفعيل الأدوات الذكية من الإعدادات أولاً لتفريغ الصوت")
            }
            return
        }
        scope.launch {
            _voiceTranscripts.update { current ->
                current + (message.id to VoiceTranscriptUiState(isLoading = true))
            }
            runCatching {
                val bytes = voiceManager.resolveAudioBytes(
                    messageId = message.effectiveMessageId(),
                    mediaUrl = message.mediaUrl,
                    storagePath = message.storagePath,
                    base64 = message.mediaBase64,
                    chatId = message.chatId.takeIf { it.isNotBlank() } ?: chatId,
                ) ?: throw IllegalStateException("تعذر تنزيل المقطع الصوتي لتفريغه")
                smartAiRepository.transcribeAudioBytes(bytes, message.mimeType ?: "audio/mp4")
            }.onSuccess { text ->
                _voiceTranscripts.update { current ->
                    current + (message.id to VoiceTranscriptUiState(transcript = text, isLoading = false))
                }
            }.onFailure { err ->
                if (err is CancellationException) throw err
                _voiceTranscripts.update { current ->
                    current + (message.id to VoiceTranscriptUiState(
                        isLoading = false,
                        error = err.localizedMessage ?: "تعذر تفريغ الرسالة الصوتية.",
                    ))
                }
            }
        }
    }

    fun runSmartThreadTools(messages: List<Message>) {
        if (!aiFeaturesOptIn.value) {
            scope.launch {
                emitEvent("يرجى تفعيل الأدوات الذكية من الإعدادات أولاً")
            }
            return
        }
        scope.launch {
            _smartToolsState.value = UiState.Loading
            runCatching {
                smartAiRepository.analyzeThread(messages, currentUserId)
            }.onSuccess { result ->
                _smartToolsState.value = UiState.Success(result)
            }.onFailure { err ->
                if (err is CancellationException) throw err
                _smartToolsState.value = UiState.Error(err.localizedMessage ?: "تعذر تحليل المحادثة.")
            }
        }
    }

    fun summarizeSingleMessage(text: String) {
        if (!aiFeaturesOptIn.value) {
            scope.launch {
                emitEvent("يرجى تفعيل الأدوات الذكية من الإعدادات أولاً")
            }
            return
        }
        scope.launch {
            _smartToolsState.value = UiState.Loading
            runCatching {
                smartAiRepository.summarizeSingleMessage(text)
            }.onSuccess { result ->
                _smartToolsState.value = UiState.Success(result)
            }.onFailure { err ->
                if (err is CancellationException) throw err
                _smartToolsState.value = UiState.Error(err.localizedMessage ?: "تعذر تلخيص الرسالة.")
            }
        }
    }

    fun clearSmartToolsState() {
        _smartToolsState.value = null
    }
}
