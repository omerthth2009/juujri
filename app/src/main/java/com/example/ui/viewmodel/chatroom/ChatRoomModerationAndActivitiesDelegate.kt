package com.example.ui.viewmodel.chatroom

import android.content.Context
import com.example.data.model.Chat
import com.example.data.model.DirectoryUser
import com.example.data.model.GroupActivity
import com.example.data.model.GroupActivityType
import com.example.data.model.Message
import com.example.data.model.MessageType
import com.example.data.model.PrivateUser
import com.example.data.model.RsvpResponse
import com.example.data.model.ScheduledMessage
import com.example.data.model.UiState
import com.example.data.preferences.ThemePreferencesRepository
import com.example.data.repository.AuthRepository
import com.example.data.repository.ChatRepository
import com.example.data.work.ScheduledMessageScheduler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

internal class ChatRoomModerationAndActivitiesDelegate(
    private val scope: CoroutineScope,
    private val chatId: String,
    private val currentUserId: String,
    private val appContext: Context?,
    private val chatRepository: ChatRepository,
    private val authRepository: AuthRepository,
    private val themePreferencesRepository: ThemePreferencesRepository?,
    private val isOnline: StateFlow<Boolean>,
    private val chatState: StateFlow<UiState<Chat?>>,
    private val currentUserProfile: StateFlow<PrivateUser?>,
    private val directoryMapProvider: () -> Map<String, DirectoryUser>,
    private val resolveActiveChat: suspend () -> Chat?,
    private val buildReplyPreview: (Message) -> String,
    private val getReplyTarget: () -> Message?,
    private val clearReplyTarget: () -> Unit,
    private val emitEvent: suspend (String) -> Unit,
) {
    fun scheduleTextMessage(text: String, triggerAtMillis: Long, onResult: (Boolean) -> Unit = {}) {
        val reply = getReplyTarget()
        scope.launch {
            val chat = resolveActiveChat()
            if (chat == null) {
                emitEvent("تعذر تحميل بيانات المحادثة لجدولة الرسالة. حاول مجدداً.")
                onResult(false)
                return@launch
            }
            val title = chat.displayTitle(currentUserId, directoryMapProvider())
            chatRepository.scheduleMessage(
                chat = chat,
                chatTitle = title,
                text = text,
                scheduledForMillis = triggerAtMillis,
                replyToId = reply?.id?.takeIf { it.isNotBlank() },
                replyPreview = reply?.let { buildReplyPreview(it) },
            ).onSuccess { scheduledId ->
                appContext?.let { ctx ->
                    ScheduledMessageScheduler.schedule(ctx, scheduledId, triggerAtMillis)
                }
                clearReplyTarget()
                themePreferencesRepository?.clearChatDraft(chatId)
                emitEvent("تمت جدولة الرسالة بنجاح")
                onResult(true)
            }.onFailure { err ->
                emitEvent(err.localizedMessage ?: "تعذر جدولة الرسالة")
                onResult(false)
            }
        }
    }

    fun cancelScheduledMessage(scheduledId: String) {
        scope.launch {
            chatRepository.deleteScheduledMessage(scheduledId)
                .onSuccess {
                    appContext?.let { ctx -> ScheduledMessageScheduler.cancel(ctx, scheduledId) }
                    emitEvent("تم إلغاء الرسالة المجدولة")
                }
                .onFailure { err -> emitEvent(err.localizedMessage ?: "تعذر إلغاء الرسالة") }
        }
    }

    fun sendScheduledNow(item: ScheduledMessage) {
        val senderName = currentUserProfile.value?.displayName ?: "مستخدم وصال"
        scope.launch {
            val chat = resolveActiveChat()
            if (chat == null) {
                emitEvent("تعذر تحميل المحادثة لإرسال الرسالة المجدولة")
                return@launch
            }
            chatRepository.sendMessage(
                chat = chat,
                senderName = senderName,
                type = MessageType.TEXT,
                text = item.text,
                replyToId = item.replyToId,
                replyPreview = item.replyPreview,
                isOnline = isOnline.value,
            ).onSuccess {
                chatRepository.updateScheduledStatus(item.id, "SENT")
                appContext?.let { ctx -> ScheduledMessageScheduler.cancel(ctx, item.id) }
                emitEvent("تم إرسال الرسالة المجدولة الآن")
            }.onFailure { err ->
                emitEvent(err.localizedMessage ?: "تعذر إرسال الرسالة")
            }
        }
    }

    fun toggleMuteCurrentChat() {
        scope.launch {
            val current = currentUserProfile.value?.mutedChatIds ?: emptyList()
            authRepository.updateChatPreferenceList("mutedChatIds", chatId, current)
                .onSuccess { muted ->
                    emitEvent(if (muted) "تم كتم إشعارات المحادثة" else "تم تفعيل الإشعارات")
                }
        }
    }

    fun toggleBlockPeer(peerId: String) {
        scope.launch {
            val current = currentUserProfile.value?.blockedUserIds ?: emptyList()
            authRepository.updateChatPreferenceList("blockedUserIds", peerId, current)
                .onSuccess { blocked ->
                    emitEvent(if (blocked) "تم حظر جهة الاتصال" else "تم إلغاء الحظر")
                }
        }
    }

    fun submitReport(targetId: String, targetType: String, reason: String, onDone: () -> Unit = {}) {
        scope.launch {
            authRepository.submitReport(targetId, targetType, reason)
                .onSuccess {
                    emitEvent("تم إرسال البلاغ للمراجعة")
                    onDone()
                }
                .onFailure { err -> emitEvent(err.localizedMessage ?: "تعذر إرسال البلاغ") }
        }
    }

    fun updateGroupDetails(title: String, description: String, onSaved: () -> Unit) {
        scope.launch {
            chatRepository.updateGroupDetails(chatId, title, description)
                .onSuccess {
                    emitEvent("تم تحديث البيانات")
                    onSaved()
                }
                .onFailure { err -> emitEvent(err.localizedMessage ?: "تعذر التحديث") }
        }
    }

    fun updateGroupPermissions(sendMessages: Boolean, createPolls: Boolean, addMembers: Boolean) {
        scope.launch {
            chatRepository.updateGroupPermissions(chatId, sendMessages, createPolls, addMembers)
                .onSuccess { emitEvent("تم تحديث صلاحيات الأعضاء") }
                .onFailure { err -> emitEvent(err.localizedMessage ?: "تعذر تحديث الصلاحيات") }
        }
    }

    fun toggleMemberAdmin(memberId: String) {
        val chat = (chatState.value as? UiState.Success)?.data ?: return
        scope.launch {
            chatRepository.toggleMemberAdmin(chat, memberId)
                .onSuccess { promoted ->
                    emitEvent(if (promoted) "تمت ترقية العضو لمشرف" else "تمت إزالة صلاحية الإشراف")
                }
                .onFailure { err -> emitEvent(err.localizedMessage ?: "تعذر تغيير الصلاحية") }
        }
    }

    fun regenerateInviteCode() {
        val chat = (chatState.value as? UiState.Success)?.data ?: return
        scope.launch {
            chatRepository.regenerateInviteCode(chat)
                .onSuccess { emitEvent("تم تحديث رابط الدعوة بنجاح") }
                .onFailure { err -> emitEvent(err.localizedMessage ?: "تعذر تحديث رمز الدعوة") }
        }
    }

    fun leaveChatOrChannel(onLeft: () -> Unit) {
        val chat = (chatState.value as? UiState.Success)?.data ?: return
        scope.launch {
            chatRepository.leaveChatOrChannel(chat)
                .onSuccess {
                    emitEvent("تمت المغادرة")
                    onLeft()
                }
                .onFailure { err -> emitEvent(err.localizedMessage ?: "تعذر المغادرة") }
        }
    }

    fun addGroupMember(peer: DirectoryUser) {
        val chat = (chatState.value as? UiState.Success)?.data ?: return
        scope.launch {
            chatRepository.addGroupMember(chat, peer)
                .onSuccess { emitEvent("تمت إضافة ${peer.displayName}") }
                .onFailure { err -> emitEvent(err.localizedMessage ?: "تعذر إضافة العضو") }
        }
    }

    fun removeGroupMember(memberId: String) {
        scope.launch {
            val chat = resolveActiveChat()
            if (chat == null) {
                emitEvent("تعذر تحميل بيانات المجموعة")
                return@launch
            }
            chatRepository.removeGroupMember(chat, memberId)
                .onSuccess { emitEvent("تمت إزالة العضو") }
                .onFailure { err -> emitEvent(err.localizedMessage ?: "تعذر إزالة العضو") }
        }
    }

    fun createGroupActivity(
        type: GroupActivityType,
        title: String,
        description: String,
        scheduledAtMillis: Long?,
    ) {
        val creatorName = currentUserProfile.value?.displayName ?: "عضو"
        scope.launch {
            val chat = resolveActiveChat()
            if (chat == null) {
                emitEvent("تعذر تحميل بيانات المجموعة لنشر النشاط")
                return@launch
            }
            chatRepository.createGroupActivity(
                chat = chat,
                creatorName = creatorName,
                type = type,
                title = title,
                description = description,
                scheduledAtMillis = scheduledAtMillis ?: 0L,
            ).onSuccess {
                emitEvent("تم نشر ${type.labelAr} للمجموعة")
            }.onFailure { err ->
                emitEvent(err.localizedMessage ?: "تعذر نشر النشاط")
            }
        }
    }

    fun rsvpGroupActivity(activity: GroupActivity, response: RsvpResponse) {
        scope.launch {
            chatRepository.rsvpGroupActivity(chatId, activity, response)
                .onFailure { err -> emitEvent(err.localizedMessage ?: "تعذر تحديث الاستجابة") }
        }
    }

    fun toggleGroupActivityTask(activity: GroupActivity) {
        scope.launch {
            chatRepository.toggleGroupActivityTask(chatId, activity)
                .onFailure { err -> emitEvent(err.localizedMessage ?: "تعذر تحديث حالة المهمة") }
        }
    }

    fun deleteGroupActivity(activityId: String) {
        scope.launch {
            chatRepository.deleteGroupActivity(chatId, activityId)
                .onSuccess { emitEvent("تم حذف النشاط") }
                .onFailure { err -> emitEvent(err.localizedMessage ?: "تعذر حذف النشاط") }
        }
    }
}
