package com.example.data.notifications

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.Person
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R
import com.example.core.i18n.AppLocaleHelper
import com.example.data.model.NotificationTonePreset

/**
 * Notification channel provisioning and notification builders for messages, incoming calls,
 * and background voice-note playback controls.
 *
 * Package `com.example.data.notifications` owns FCM payload routing, notification actions,
 * and Android 12+ trampoline-free PendingIntent construction.
 */
object WesalNotificationHelper {
    const val CHANNEL_MESSAGES = "wesal_messages"
    const val CHANNEL_CALLS = "wesal_calls"
    const val CHANNEL_VOICE_PLAYBACK = "wesal_voice_playback"
    const val VOICE_PLAYBACK_NOTIFICATION_ID = 4091
    const val ACTION_VOICE_TOGGLE = "com.wesal.messaging.action.VOICE_TOGGLE"
    const val ACTION_VOICE_STOP = "com.wesal.messaging.action.VOICE_STOP"
    const val ACTION_ACCEPT_CALL = "com.wesal.messaging.action.ACCEPT_CALL"
    const val ACTION_DECLINE_CALL = "com.wesal.messaging.action.DECLINE_CALL"

    const val EXTRA_CHAT_ID = "extra_chat_id"
    const val EXTRA_MESSAGE_ID = "extra_message_id"
    const val EXTRA_CALL_ID = "extra_call_id"
    const val EXTRA_AUTO_ACCEPT = "extra_auto_accept"
    const val EXTRA_EXPECTED_UID = "extra_expected_uid"
    private const val MAX_SEEN_MESSAGE_IDS = 200
    private const val MESSAGE_ID_BASE = 100_000
    private const val MESSAGE_ID_SPAN = 1_000_000
    private const val CALL_ID_BASE = 2_000_000
    private const val CALL_ID_BUCKET_COUNT = 250_000
    private const val MISSED_CALL_ID_BASE = 3_000_000
    private const val MISSED_CALL_ID_SPAN = 1_000_000
    private const val SYSTEM_ID_BASE = 4_000_000
    private const val SYSTEM_ID_SPAN = 1_000_000
    private const val INCOMING_CALL_TIMEOUT_MS = 65_000L

    private val seenLock = Any()
    private val seenMessageIds = object : LinkedHashMap<String, Boolean>(MAX_SEEN_MESSAGE_IDS, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Boolean>?): Boolean =
            size > MAX_SEEN_MESSAGE_IDS
    }
    private val recentFcmChatAtMs = object : LinkedHashMap<String, Long>(MAX_SEEN_MESSAGE_IDS, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Long>?): Boolean =
            size > MAX_SEEN_MESSAGE_IDS
    }

    internal fun markMessageSeenIfNew(messageId: String): Boolean {
        val clean = messageId.trim()
        if (clean.isEmpty()) return true
        synchronized(seenLock) {
            if (seenMessageIds.containsKey(clean)) return false
            seenMessageIds[clean] = true
            return true
        }
    }

    internal fun recordFcmChatAlert(chatId: String, nowMs: Long = System.currentTimeMillis()) {
        val clean = chatId.trim()
        if (clean.isEmpty()) return
        synchronized(seenLock) {
            recentFcmChatAtMs[clean] = nowMs
        }
    }

    internal fun wasFcmChatAlertRecentlyShown(
        chatId: String,
        windowMs: Long = 10_000L,
        nowMs: Long = System.currentTimeMillis(),
    ): Boolean {
        val clean = chatId.trim()
        if (clean.isEmpty()) return false
        synchronized(seenLock) {
            val prev = recentFcmChatAtMs[clean] ?: return false
            return (nowMs - prev) in 0L..windowMs
        }
    }

    internal fun clearSeenMessageIds() {
        synchronized(seenLock) {
            seenMessageIds.clear()
            recentFcmChatAtMs.clear()
        }
    }

    fun messageNotificationId(chatId: String, fallbackKey: String = ""): Int {
        val seed = chatId.trim().ifEmpty { fallbackKey.trim().ifEmpty { "wesal_msg_default" } }
        return MESSAGE_ID_BASE + ((seed.hashCode() and 0x7FFF_FFFF) % MESSAGE_ID_SPAN)
    }

    fun callNotificationId(callId: String): Int =
        CALL_ID_BASE + (((callId.hashCode() and 0x7FFF_FFFF) % CALL_ID_BUCKET_COUNT) * 4)

    fun missedCallNotificationId(callId: String): Int =
        MISSED_CALL_ID_BASE + ((callId.hashCode() and 0x7FFF_FFFF) % MISSED_CALL_ID_SPAN)

    fun systemNotificationId(seed: String): Int {
        val clean = seed.trim().ifEmpty { "wesal_system_default" }
        return SYSTEM_ID_BASE + ((clean.hashCode() and 0x7FFF_FFFF) % SYSTEM_ID_SPAN)
    }

    fun canUseFullScreenIntentSafely(context: Context): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            val mgr = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
                ?: return false
            return runCatching { mgr.canUseFullScreenIntent() }.getOrDefault(false)
        }
        return false
    }

    @Volatile
    var activeChatId: String? = null

    fun isVideoCallPayload(data: Map<String, String>): Boolean {
        if (data["isVideo"]?.equals("true", ignoreCase = true) == true) return true
        return data["callType"]?.equals("VIDEO", ignoreCase = true) == true
    }

    fun formatStructuredMessageBody(
        context: Context,
        messageType: String,
        rawBody: String,
        fileName: String? = null,
        pollQuestion: String? = null,
        locationLabel: String? = null,
    ): String {
        val localized = AppLocaleHelper.localizedContext(context)
        val trimmed = rawBody.trim()
        if (trimmed.isNotEmpty()) return trimmed
        return when (messageType.trim().uppercase()) {
            "AUDIO" -> localized.getString(R.string.notif_attachment_audio)
            "IMAGE" -> localized.getString(R.string.notif_attachment_image)
            "VIDEO" -> localized.getString(R.string.notif_attachment_video)
            "FILE" -> {
                val name = fileName?.trim().orEmpty()
                if (name.isNotEmpty()) localized.getString(R.string.notif_attachment_file, name)
                else localized.getString(R.string.notif_attachment_file_generic)
            }
            "POLL" -> {
                val q = pollQuestion?.trim().orEmpty()
                if (q.isNotEmpty()) localized.getString(R.string.notif_attachment_poll, q)
                else localized.getString(R.string.notif_attachment_poll_generic)
            }
            "LOCATION" -> {
                val label = locationLabel?.trim().orEmpty()
                if (label.isNotEmpty()) localized.getString(R.string.notif_attachment_location, label)
                else localized.getString(R.string.notif_attachment_location_generic)
            }
            "CONTACT_REQUEST" -> localized.getString(R.string.notif_contact_request)
            else -> localized.getString(R.string.notif_new_message_body)
        }
    }

    fun ensureChannels(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        val localized = AppLocaleHelper.localizedContext(context)

        val messagesChannel = NotificationChannel(
            CHANNEL_MESSAGES,
            localized.getString(R.string.notif_channel_messages_name),
            NotificationManager.IMPORTANCE_HIGH,
        ).apply {
            description = localized.getString(R.string.notif_channel_messages_desc)
            enableVibration(true)
        }

        val callsChannel = NotificationChannel(
            CHANNEL_CALLS,
            localized.getString(R.string.notif_channel_calls_name),
            NotificationManager.IMPORTANCE_HIGH,
        ).apply {
            description = localized.getString(R.string.notif_channel_calls_desc)
            enableVibration(true)
        }

        val voiceChannel = NotificationChannel(
            CHANNEL_VOICE_PLAYBACK,
            localized.getString(R.string.notif_channel_voice_name),
            NotificationManager.IMPORTANCE_LOW,
        ).apply {
            description = localized.getString(R.string.notif_channel_voice_desc)
            setSound(null, null)
            enableVibration(false)
        }

        manager.createNotificationChannels(listOf(messagesChannel, callsChannel, voiceChannel))
    }

    fun hasNotificationPermission(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return true
        return ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.POST_NOTIFICATIONS
        ) == PackageManager.PERMISSION_GRANTED
    }

    fun showMessageNotification(
        context: Context,
        title: String,
        body: String,
        chatId: String,
        messageId: String = "",
        tonePreset: NotificationTonePreset = NotificationTonePreset.SYSTEM_DEFAULT,
        expectedUid: String? = null,
        isGroup: Boolean = false,
    ) {
        if (!hasNotificationPermission(context)) return
        if (messageId.isNotBlank() && !markMessageSeenIfNew(messageId)) return
        ensureChannels(context)
        val notifId = if (chatId.isNotBlank()) {
            messageNotificationId(chatId)
        } else {
            systemNotificationId("${messageId}_${title}_${body}")
        }
        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(EXTRA_CHAT_ID, chatId)
            putExtra(EXTRA_MESSAGE_ID, messageId)
            if (!expectedUid.isNullOrBlank()) putExtra(EXTRA_EXPECTED_UID, expectedUid)
        }
        val pendingIntent = PendingIntent.getActivity(
            context,
            notifId,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val localized = AppLocaleHelper.localizedContext(context)
        val publicNotification = NotificationCompat.Builder(context, CHANNEL_MESSAGES)
            .setSmallIcon(R.drawable.ic_notification_wesal)
            .setContentTitle(localized.getString(R.string.app_name))
            .setContentText(
                if (isGroup) localized.getString(R.string.notif_new_group_message)
                else localized.getString(R.string.notif_new_message)
            )
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .build()
        val builder = NotificationCompat.Builder(context, CHANNEL_MESSAGES)
            .setSmallIcon(R.drawable.ic_notification_wesal)
            .setContentTitle(title)
            .setContentText(body)
            .setCategory(NotificationCompat.CATEGORY_MESSAGE)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setPublicVersion(publicNotification)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setContentIntent(pendingIntent)

        if (isGroup && chatId.isNotBlank()) {
            builder.setGroup("wesal_group_$chatId")
        }

        if (tonePreset == NotificationTonePreset.SILENT) {
            builder.setSilent(true)
        }

        val notification = builder.build()

        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
        ) {
            try {
                NotificationManagerCompat.from(context).notify(notifId, notification)
            } catch (_: SecurityException) {
                // Ignored if notification permission was revoked between check and notify
            }
        }
    }

    fun showIncomingCallNotification(
        context: Context,
        callerName: String,
        isVideo: Boolean,
        callId: String,
        expectedUid: String? = null,
    ) {
        if (callId.isBlank() || !hasNotificationPermission(context)) return
        ensureChannels(context)
        val notifId = callNotificationId(callId)
        val localized = AppLocaleHelper.localizedContext(context)
        val displayCaller = callerName.ifBlank { localized.getString(R.string.notif_default_user) }

        val contentIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(EXTRA_CALL_ID, callId)
            putExtra(EXTRA_AUTO_ACCEPT, false)
            if (!expectedUid.isNullOrBlank()) putExtra(EXTRA_EXPECTED_UID, expectedUid)
        }
        val contentPending = PendingIntent.getActivity(
            context,
            notifId,
            contentIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        // Android 12+ (API 31+) blocks launching activities from a BroadcastReceiver notification trampoline.
        val acceptIntent = Intent(context, MainActivity::class.java).apply {
            action = ACTION_ACCEPT_CALL
            setPackage(context.packageName)
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(EXTRA_CALL_ID, callId)
            putExtra(EXTRA_AUTO_ACCEPT, true)
            if (!expectedUid.isNullOrBlank()) putExtra(EXTRA_EXPECTED_UID, expectedUid)
        }
        val acceptPending = PendingIntent.getActivity(
            context,
            notifId + 1,
            acceptIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val declineIntent = Intent(context, CallNotificationActionReceiver::class.java).apply {
            action = ACTION_DECLINE_CALL
            setPackage(context.packageName)
            putExtra(EXTRA_CALL_ID, callId)
            if (!expectedUid.isNullOrBlank()) putExtra(EXTRA_EXPECTED_UID, expectedUid)
        }
        val declinePending = PendingIntent.getBroadcast(
            context,
            notifId + 2,
            declineIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val callerPerson = Person.Builder()
            .setName(displayCaller)
            .setImportant(true)
            .build()

        val subtitle = if (isVideo) {
            localized.getString(R.string.notif_incoming_video_call)
        } else {
            localized.getString(R.string.notif_incoming_voice_call)
        }
        val builder = NotificationCompat.Builder(context, CHANNEL_CALLS)
            .setSmallIcon(R.drawable.ic_notification_wesal)
            .setContentTitle(displayCaller)
            .setContentText(subtitle)
            .setCategory(NotificationCompat.CATEGORY_CALL)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setOngoing(true)
            .setAutoCancel(false)
            .setOnlyAlertOnce(true)
            .setTimeoutAfter(INCOMING_CALL_TIMEOUT_MS)
            .setContentIntent(contentPending)
            .setStyle(
                NotificationCompat.CallStyle.forIncomingCall(
                    callerPerson,
                    declinePending,
                    acceptPending,
                ).setIsVideo(isVideo)
            )
            .addPerson(callerPerson)

        val notification = builder.build()

        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
        ) {
            try {
                NotificationManagerCompat.from(context).notify(notifId, notification)
            } catch (_: SecurityException) {
                // Ignored if notification permission was revoked between check and notify
            }
        }
    }

    fun showVoicePlaybackNotification(
        context: Context,
        title: String,
        isPlaying: Boolean,
        speedLabel: String,
        chatId: String?,
        messageId: String?,
    ) {
        if (!hasNotificationPermission(context)) return
        ensureChannels(context)

        val openIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            if (!chatId.isNullOrBlank()) putExtra(EXTRA_CHAT_ID, chatId)
            if (!messageId.isNullOrBlank()) putExtra(EXTRA_MESSAGE_ID, messageId)
        }
        val openPending = PendingIntent.getActivity(
            context,
            VOICE_PLAYBACK_NOTIFICATION_ID,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val toggleIntent = Intent(ACTION_VOICE_TOGGLE).setPackage(context.packageName)
        val togglePending = PendingIntent.getBroadcast(
            context,
            VOICE_PLAYBACK_NOTIFICATION_ID + 1,
            toggleIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val stopIntent = Intent(ACTION_VOICE_STOP).setPackage(context.packageName)
        val stopPending = PendingIntent.getBroadcast(
            context,
            VOICE_PLAYBACK_NOTIFICATION_ID + 2,
            stopIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val localized = AppLocaleHelper.localizedContext(context)
        val statusText = localized.getString(
            R.string.notif_voice_speed,
            if (isPlaying) localized.getString(R.string.notif_voice_playing)
            else localized.getString(R.string.notif_voice_paused),
            speedLabel,
        )

        val notification = NotificationCompat.Builder(context, CHANNEL_VOICE_PLAYBACK)
            .setSmallIcon(R.drawable.ic_notification_wesal)
            .setContentTitle(title.ifBlank { localized.getString(R.string.notif_voice_title_default) })
            .setContentText(statusText)
            .setOngoing(isPlaying)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setContentIntent(openPending)
            .addAction(
                if (isPlaying) android.R.drawable.ic_media_pause else android.R.drawable.ic_media_play,
                if (isPlaying) localized.getString(R.string.notif_action_pause)
                else localized.getString(R.string.notif_action_resume),
                togglePending,
            )
            .addAction(
                android.R.drawable.ic_menu_close_clear_cancel,
                localized.getString(R.string.notif_action_close),
                stopPending,
            )
            .build()

        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
        ) {
            try {
                NotificationManagerCompat.from(context).notify(VOICE_PLAYBACK_NOTIFICATION_ID, notification)
            } catch (_: SecurityException) {
                // Ignored if notification permission was revoked between check and notify
            }
        }
    }

    fun cancelCallNotification(context: Context, callId: String) {
        if (callId.isBlank()) return
        runCatching {
            val mgr = NotificationManagerCompat.from(context)
            mgr.cancel(callNotificationId(callId))
            mgr.cancel(callId.hashCode())
        }
    }

    fun dismissVoicePlaybackNotification(context: Context) {
        runCatching {
            NotificationManagerCompat.from(context).cancel(VOICE_PLAYBACK_NOTIFICATION_ID)
        }
    }

    fun showMissedCallNotification(
        context: Context,
        callerName: String,
        isVideo: Boolean,
        callId: String,
        expectedUid: String? = null,
    ) {
        if (callId.isBlank() || !hasNotificationPermission(context)) return
        ensureChannels(context)
        val notifId = missedCallNotificationId(callId)
        val localized = AppLocaleHelper.localizedContext(context)
        val displayCaller = callerName.ifBlank { localized.getString(R.string.notif_default_user) }
        val openIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(EXTRA_CALL_ID, callId)
            putExtra(EXTRA_AUTO_ACCEPT, false)
            if (!expectedUid.isNullOrBlank()) putExtra(EXTRA_EXPECTED_UID, expectedUid)
        }
        val openPending = PendingIntent.getActivity(
            context,
            notifId,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val publicNotification = NotificationCompat.Builder(context, CHANNEL_CALLS)
            .setSmallIcon(R.drawable.ic_notification_wesal)
            .setContentTitle(localized.getString(R.string.app_name))
            .setContentText(localized.getString(R.string.notif_missed_call_public))
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .build()
        val subtitle = if (isVideo) {
            localized.getString(R.string.notif_missed_video_call)
        } else {
            localized.getString(R.string.notif_missed_voice_call)
        }
        val notification = NotificationCompat.Builder(context, CHANNEL_CALLS)
            .setSmallIcon(R.drawable.ic_notification_wesal)
            .setContentTitle(displayCaller)
            .setContentText(subtitle)
            .setCategory(NotificationCompat.CATEGORY_MISSED_CALL)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setPublicVersion(publicNotification)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setAutoCancel(true)
            .setContentIntent(openPending)
            .build()

        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
        ) {
            try {
                NotificationManagerCompat.from(context).notify(notifId, notification)
            } catch (_: SecurityException) {
                // Ignored if notification permission was revoked between check and notify
            }
        }
    }

    fun cancelAllNotifications(context: Context) {
        activeChatId = null
        clearSeenMessageIds()
        runCatching {
            NotificationManagerCompat.from(context).cancelAll()
        }
    }
}
