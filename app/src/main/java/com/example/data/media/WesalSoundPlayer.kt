package com.example.data.media

import android.content.Context
import android.view.HapticFeedbackConstants
import android.view.View
import com.example.data.model.NotificationTonePreset

/**
 * Robolectric-safe in-app interaction cue helper.
 * Synthesized [android.media.ToneGenerator] audio beeps have been completely removed
 * in favor of subtle haptic feedback on send, reactions, and toggles.
 */
object WesalSoundPlayer {
    fun playSendCue(enabled: Boolean, @Suppress("UNUSED_PARAMETER") tone: NotificationTonePreset, view: View? = null) {
        if (!enabled) return
        performHaptic(view = view, enabled = true)
    }

    fun playReceiveCue(
        @Suppress("UNUSED_PARAMETER") enabled: Boolean,
        @Suppress("UNUSED_PARAMETER") tone: NotificationTonePreset,
        @Suppress("UNUSED_PARAMETER") context: Context? = null,
    ) {
        // Silent in-app: system push notifications handle background audio per OS channel settings.
    }

    fun playReactionCue(enabled: Boolean, @Suppress("UNUSED_PARAMETER") tone: NotificationTonePreset, view: View? = null) {
        if (!enabled) return
        performHaptic(view = view, enabled = true)
    }

    fun previewTone(
        @Suppress("UNUSED_PARAMETER") context: Context?,
        tone: NotificationTonePreset,
        view: View? = null,
    ) {
        if (tone == NotificationTonePreset.SILENT) return
        performHaptic(view = view, enabled = true)
    }

    fun performHaptic(view: View?, enabled: Boolean = true) {
        if (!enabled || view == null) return
        runCatching {
            view.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
        }
    }
}
