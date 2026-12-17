package com.example.data.repository.chat

import com.example.data.firestore.OperationType
import com.example.data.firestore.handleFirestoreError
import com.example.data.firestore.observeSnapshotsOnBackground
import com.example.data.firestore.shareWhileSubscribedResult
import com.example.data.firestore.unwrapResultFlow
import com.example.data.model.Chat
import com.example.data.model.GroupActivity
import com.example.data.model.GroupActivityType
import com.example.data.model.MessageType
import com.example.data.model.RsvpResponse
import com.example.data.model.ScheduledMessage
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.tasks.await
import java.util.concurrent.ConcurrentHashMap

internal class ChatScheduledAndActivitiesDelegate(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth,
    private val repoCacheScope: CoroutineScope,
    private val requireUserId: () -> String,
    private val ensureCacheScopeForUid: (String) -> Unit,
    private val getChatById: suspend (String) -> Chat?,
    private val sendScheduledText: suspend (
        chat: Chat,
        senderName: String,
        text: String,
        replyToId: String?,
        replyPreview: String?,
    ) -> Result<Unit>,
) {
    private val sharedScheduledMessagesFlows = ConcurrentHashMap<String, SharedFlow<Result<List<ScheduledMessage>>>>()

    fun clearCaches() {
        sharedScheduledMessagesFlows.clear()
    }

    fun observeScheduledMessages(uid: String): Flow<List<ScheduledMessage>> = flow {
        val activeUid = auth.currentUser?.uid ?: uid
        if (activeUid.isBlank()) {
            emit(emptyList())
            return@flow
        }
        ensureCacheScopeForUid(activeUid)
        val path = "users/$activeUid/scheduledMessages"
        val shared = sharedScheduledMessagesFlows.computeIfAbsent(activeUid) {
            db.collection("users").document(activeUid).collection("scheduledMessages")
                .observeSnapshotsOnBackground { snapshot ->
                    snapshot.toObjects(
                        ScheduledMessage::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    ).sortedBy { it.scheduledForMillis }
                }
                .catch { error ->
                    if (auth.currentUser?.uid == activeUid) {
                        handleFirestoreError(error, OperationType.LIST, path)
                    }
                    throw error
                }
                .shareWhileSubscribedResult(
                    scope = repoCacheScope,
                    onErrorEvict = { sharedScheduledMessagesFlows.remove(activeUid) },
                )
        }
        emitAll(shared.unwrapResultFlow())
    }

    suspend fun scheduleMessage(
        chat: Chat,
        chatTitle: String,
        text: String,
        scheduledForMillis: Long,
        replyToId: String? = null,
        replyPreview: String? = null,
    ): Result<String> {
        val cleanText = text.trim().take(4000)
        if (cleanText.isEmpty()) {
            return Result.failure(IllegalArgumentException("لا يمكن جدولة رسالة فارغة"))
        }
        return try {
            val uid = requireUserId()
            val docRef = db.collection("users").document(uid).collection("scheduledMessages").document()
            val payload = mapOf(
                "chatId" to chat.id,
                "chatTitle" to chatTitle.ifBlank { "محادثة" }.take(80),
                "text" to cleanText,
                "type" to MessageType.TEXT.name,
                "scheduledForMillis" to scheduledForMillis,
                "status" to "PENDING",
                "replyToId" to replyToId?.take(128),
                "replyPreview" to replyPreview?.take(160),
                "createdAt" to FieldValue.serverTimestamp(),
            ).filterValues { it != null }
            docRef.set(payload).await()
            Result.success(docRef.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, "users/scheduledMessages")
            Result.failure(e)
        }
    }

    suspend fun updateScheduledStatus(scheduledId: String, status: String): Result<Unit> {
        return try {
            val uid = requireUserId()
            db.collection("users").document(uid)
                .collection("scheduledMessages").document(scheduledId)
                .update("status", status)
                .await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "users/$scheduledId")
            Result.failure(e)
        }
    }

    suspend fun deleteScheduledMessage(scheduledId: String): Result<Unit> {
        return try {
            val uid = requireUserId()
            db.collection("users").document(uid)
                .collection("scheduledMessages").document(scheduledId)
                .delete()
                .await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, "users/scheduledMessages/$scheduledId")
            Result.failure(e)
        }
    }

    suspend fun dispatchDueScheduledMessages(chats: List<Chat>, senderName: String): Int {
        val uid = auth.currentUser?.uid ?: return 0
        val now = System.currentTimeMillis()
        val pending = runCatching {
            db.collection("users").document(uid).collection("scheduledMessages")
                .whereEqualTo("status", "PENDING")
                .get()
                .await()
                .toObjects(ScheduledMessage::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
        }.getOrNull() ?: return 0

        val chatMap = chats.associateBy { it.id }.toMutableMap()
        var dispatched = 0
        pending.filter { it.scheduledForMillis <= now }.forEach { item ->
            val targetChat = chatMap[item.chatId] ?: getChatById(item.chatId)?.also {
                chatMap[it.id] = it
            } ?: return@forEach
            sendScheduledText(
                targetChat,
                senderName,
                item.text,
                item.replyToId,
                item.replyPreview,
            ).onSuccess {
                updateScheduledStatus(item.id, "SENT")
                dispatched++
            }
        }
        return dispatched
    }

    fun observeGroupActivities(chatId: String, uid: String): Flow<List<GroupActivity>> = flow {
        val activeUid = auth.currentUser?.uid ?: uid
        if (chatId.isBlank() || activeUid.isBlank()) {
            emit(emptyList())
            return@flow
        }
        val path = "chats/$chatId/activities"
        emitAll(
            db.collection("chats").document(chatId).collection("activities")
                .whereArrayContains("participantIds", activeUid)
                .observeSnapshotsOnBackground { snapshot ->
                    snapshot.toObjects(
                        GroupActivity::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    ).sortedByDescending { it.createdAt ?: Timestamp(0, 0) }
                }
                .catch { error ->
                    if (auth.currentUser?.uid == activeUid) {
                        handleFirestoreError(error, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    suspend fun createGroupActivity(
        chat: Chat,
        creatorName: String,
        type: GroupActivityType,
        title: String,
        description: String,
        scheduledAtMillis: Long = 0L,
    ): Result<String> {
        val cleanTitle = title.trim().take(100)
        if (cleanTitle.isEmpty()) {
            return Result.failure(IllegalArgumentException("يرجى إدخال عنوان للنشاط"))
        }
        return try {
            val uid = requireUserId()
            val docRef = db.collection("chats").document(chat.id).collection("activities").document()
            val payload = mapOf(
                "chatId" to chat.id,
                "creatorId" to uid,
                "creatorName" to creatorName.ifBlank { "عضو" }.take(60),
                "participantIds" to chat.participantIds.take(200),
                "type" to type.name,
                "title" to cleanTitle,
                "description" to description.trim().take(400),
                "scheduledAtMillis" to scheduledAtMillis.coerceAtLeast(0L),
                "rsvps" to if (type == GroupActivityType.EVENT) mapOf(uid to RsvpResponse.GOING.name) else emptyMap(),
                "completedBy" to emptyList<String>(),
                "completed" to false,
                "createdAt" to FieldValue.serverTimestamp(),
            )
            docRef.set(payload).await()
            Result.success(docRef.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, "chats/${chat.id}/activities")
            Result.failure(e)
        }
    }

    suspend fun rsvpGroupActivity(
        chatId: String,
        activity: GroupActivity,
        response: RsvpResponse,
    ): Result<Unit> {
        return try {
            val uid = requireUserId()
            val nextRsvps = activity.rsvps.toMutableMap()
            nextRsvps[uid] = response.name
            db.collection("chats").document(chatId)
                .collection("activities").document(activity.id)
                .update("rsvps", nextRsvps)
                .await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "chats/$chatId/activities/${activity.id}")
            Result.failure(e)
        }
    }

    suspend fun toggleGroupActivityTask(
        chatId: String,
        activity: GroupActivity,
    ): Result<Unit> {
        return try {
            val uid = requireUserId()
            val nextCompleted = !activity.completed
            val nextCompletedBy = if (nextCompleted) {
                (activity.completedBy + uid).distinct().take(200)
            } else {
                activity.completedBy.filterNot { it == uid }
            }
            db.collection("chats").document(chatId)
                .collection("activities").document(activity.id)
                .update(
                    mapOf(
                        "completed" to nextCompleted,
                        "completedBy" to nextCompletedBy,
                    )
                )
                .await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "chats/$chatId/activities/${activity.id}")
            Result.failure(e)
        }
    }

    suspend fun deleteGroupActivity(chatId: String, activityId: String): Result<Unit> {
        return try {
            requireUserId()
            db.collection("chats").document(chatId)
                .collection("activities").document(activityId)
                .delete()
                .await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, "chats/$chatId/activities/$activityId")
            Result.failure(e)
        }
    }
}
