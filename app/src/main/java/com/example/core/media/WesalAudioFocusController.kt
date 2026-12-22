package com.example.core.media

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.Build

/**
 * Core audio-focus coordinator supporting Android API 24–36.
 *
 * Package `com.example.core.media` provides platform media lifecycle primitives reusable across
 * voice recording, voice playback, and call/audio managers.
 */
class WesalAudioFocusController(
    context: Context,
) {
    enum class Usage {
        VOICE_PLAYBACK,
        VOICE_RECORDING,
    }

    private val audioManager: AudioManager? = runCatching {
        context.applicationContext.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
    }.getOrNull()

    private var activeFocusRequest: AudioFocusRequest? = null
    private var legacyListener: AudioManager.OnAudioFocusChangeListener? = null
    private var currentOnFocusLost: (() -> Unit)? = null

    fun requestFocus(
        usage: Usage,
        onAudioFocusLost: () -> Unit,
    ): Boolean {
        val manager = audioManager ?: return true
        abandonFocus()
        currentOnFocusLost = onAudioFocusLost

        val listener = AudioManager.OnAudioFocusChangeListener { focusChange ->
            when (focusChange) {
                AudioManager.AUDIOFOCUS_LOSS,
                AudioManager.AUDIOFOCUS_LOSS_TRANSIENT,
                -> {
                    currentOnFocusLost?.invoke()
                }
            }
        }
        legacyListener = listener

        return runCatching {
            val focusGain = when (usage) {
                Usage.VOICE_RECORDING -> AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_EXCLUSIVE
                Usage.VOICE_PLAYBACK -> AudioManager.AUDIOFOCUS_GAIN_TRANSIENT
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val attrs = when (usage) {
                    Usage.VOICE_RECORDING -> AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_VOICE_COMMUNICATION)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                        .build()
                    Usage.VOICE_PLAYBACK -> AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                        .build()
                }
                val request = AudioFocusRequest.Builder(focusGain)
                    .setAudioAttributes(attrs)
                    .setOnAudioFocusChangeListener(listener)
                    .build()
                activeFocusRequest = request
                manager.requestAudioFocus(request) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
            } else {
                @Suppress("DEPRECATION")
                val streamType = when (usage) {
                    Usage.VOICE_RECORDING -> AudioManager.STREAM_VOICE_CALL
                    Usage.VOICE_PLAYBACK -> AudioManager.STREAM_MUSIC
                }
                @Suppress("DEPRECATION")
                manager.requestAudioFocus(listener, streamType, focusGain) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
            }
        }.getOrDefault(true)
    }

    fun abandonFocus() {
        val manager = audioManager
        currentOnFocusLost = null
        val req = activeFocusRequest
        val listener = legacyListener
        activeFocusRequest = null
        legacyListener = null
        if (manager == null) return

        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && req != null) {
                manager.abandonAudioFocusRequest(req)
            } else if (listener != null) {
                @Suppress("DEPRECATION")
                manager.abandonAudioFocus(listener)
            }
        }
    }
}
