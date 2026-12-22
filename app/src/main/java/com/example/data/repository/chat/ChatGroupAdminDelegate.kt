package com.example.data.repository.chat

import android.util.Log
import com.example.data.firestore.FirestoreProvider
import com.example.data.firestore.OperationType
import com.example.data.firestore.handleFirestoreError
import com.example.data.model.Chat
import com.example.data.model.ChatType
import com.example.data.model.DirectoryUser
import com.example.data.model.UsernamePolicy
import com.google.android.gms.tasks.Task
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeoutOrNull
import java.util.UUID

internal class ChatGroupAdminDelegate(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth,
    private val requireUserId: () -> String,
    private val awaitTaskOfflineAware: suspend (task: Task<*>, isOnline: Boolean) -> Unit,
) {
    suspend fun getOrCreateDirectChat(
        currentUserName: String,
        peer: DirectoryUser,
        isOnline: Boolean = true,
    ): Result<String> {
        val uid = try {
            requireUserId()
        } catch (e: Exception) {
            return Result.failure(e)
        }
        val participantIds = listOf(uid, peer.uid).distinct().sorted()
        val chatId = UsernamePolicy.directChatId(uid, peer.uid)
        val path = "chats/$chatId"

        return try {
            val docRef = db.collection("chats").document(chatId)
            val names = mutableMapOf(
                uid to currentUserName.ifBlank { "أنا" }.take(60),
                peer.uid to peer.displayName.ifBlank { "مستخدم وصال" }.take(60),
            )
            val unread = participantIds.associateWith { 0L }
            val payload = mapOf(
                "type" to "DIRECT",
                "title" to "",
                "description" to "",
                "participantIds" to participantIds,
                "participantNames" to names,
                "adminIds" to participantIds,
                "lastMessageText" to "",
                "lastMessageType" to "TEXT",
                "lastMessageSenderId" to uid,
                "lastMessageAt" to FieldValue.serverTimestamp(),
                "unreadCounts" to unread,
                "pinnedMessageId" to "",
                "pinnedMessagePreview" to "",
                "typingUsers" to emptyMap<String, Any>(),
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp(),
            )
            if (isOnline) {
                db.runTransaction { transaction ->
                    val existing = transaction.get(docRef)
                    if (!existing.exists()) {
                        transaction.set(docRef, payload)
                    }
                    null
                }.await()
            } else {
                val existing = FirestoreProvider.getDocumentWithCacheFallback(docRef, timeoutMs = 1_500L)
                if (existing == null || !existing.exists()) {
                    awaitTaskOfflineAware(docRef.set(payload), false)
                }
            }
            Result.success(chatId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun ensureDirectChatCommittedIfNeeded(chat: Chat) {
        if (chat.resolvedType() != ChatType.DIRECT || chat.id.isBlank()) return
        val docRef = db.collection("chats").document(chat.id)
        val uid = auth.currentUser?.uid ?: return
        val participants = chat.participantIds.ifEmpty { listOf(uid) }.distinct().sorted()
        val unread = participants.associateWith { chat.unreadCounts[it] ?: 0L }
        val payload = mapOf(
            "type" to "DIRECT",
            "title" to "",
            "description" to "",
            "participantIds" to participants,
            "participantNames" to chat.participantNames,
            "adminIds" to (chat.adminIds.ifEmpty { participants }),
            "lastMessageText" to "",
            "lastMessageType" to "TEXT",
            "lastMessageSenderId" to uid,
            "lastMessageAt" to FieldValue.serverTimestamp(),
            "unreadCounts" to unread,
            "pinnedMessageId" to "",
            "pinnedMessagePreview" to "",
            "typingUsers" to emptyMap<String, Any>(),
            "createdAt" to FieldValue.serverTimestamp(),
            "updatedAt" to FieldValue.serverTimestamp(),
        )
        try {
            db.runTransaction { transaction ->
                val snap = transaction.get(docRef)
                if (!snap.exists()) {
                    transaction.set(docRef, payload)
                }
                null
            }.await()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w("ChatRepository", "ensureDirectChatCommittedIfNeeded failed for ${chat.id}: ${e.localizedMessage}")
        }
    }

    suspend fun createGroupChat(
        currentUserName: String,
        groupTitle: String,
        selectedPeers: List<DirectoryUser>,
        description: String = "",
    ): Result<String> {
        val cleanTitle = groupTitle.trim().take(80)
        if (cleanTitle.isEmpty()) {
            return Result.failure(IllegalArgumentException("يرجى إدخال اسم للمجموعة"))
        }
        if (selectedPeers.isEmpty()) {
            return Result.failure(IllegalArgumentException("يرجى اختيار عضو واحد على الأقل"))
        }
        return try {
            val uid = requireUserId()
            val participantIds = (listOf(uid) + selectedPeers.map { it.uid }).distinct().take(200)
            val names = mutableMapOf(uid to currentUserName.ifBlank { "أنا" }.take(60))
            selectedPeers.forEach { peer ->
                names[peer.uid] = peer.displayName.ifBlank { "مستخدم وصال" }.take(60)
            }
            val unread = participantIds.associateWith { 0L }
            val inviteCode = "GRP_${UUID.randomUUID().toString().replace("-", "").take(10).uppercase()}"
            val docRef = db.collection("chats").document()
            val payload = mapOf(
                "type" to "GROUP",
                "title" to cleanTitle,
                "description" to description.trim().take(240),
                "participantIds" to participantIds,
                "participantNames" to names,
                "adminIds" to listOf(uid),
                "publicChannel" to false,
                "inviteCode" to inviteCode,
                "memberPermissions" to mapOf(
                    "sendMessages" to true,
                    "createPolls" to true,
                    "addMembers" to false,
                ),
                "subscriberCount" to participantIds.size.toLong(),
                "lastMessageText" to "تم إنشاء المجموعة",
                "lastMessageType" to "SYSTEM",
                "lastMessageSenderId" to uid,
                "lastMessageAt" to FieldValue.serverTimestamp(),
                "unreadCounts" to unread,
                "pinnedMessageId" to "",
                "pinnedMessagePreview" to "",
                "typingUsers" to emptyMap<String, Any>(),
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp(),
            )
            val batch = db.batch()
            batch.set(docRef, payload)
            batch.set(
                db.collection("invites").document(inviteCode),
                buildInviteIndexPayload(docRef.id, cleanTitle, "GROUP", uid)
            )
            batch.commit().await()
            Result.success(docRef.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, "chats")
            Result.failure(e)
        }
    }

    suspend fun createChannel(
        currentUserName: String,
        title: String,
        description: String,
        handle: String,
        publicChannel: Boolean,
    ): Result<String> {
        val cleanTitle = title.trim().take(80)
        if (cleanTitle.isEmpty()) {
            return Result.failure(IllegalArgumentException("يرجى إدخال اسم للقناة"))
        }
        return try {
            val uid = requireUserId()
            val cleanHandle = handle.trim().lowercase().replace(Regex("[^a-z0-9_]"), "").take(38)
                .ifBlank { "chan_${UUID.randomUUID().toString().take(6)}" }
            val inviteCode = "CHN_${UUID.randomUUID().toString().replace("-", "").take(10).uppercase()}"
            val docRef = db.collection("chats").document()
            val payload = mapOf(
                "type" to "CHANNEL",
                "title" to cleanTitle,
                "description" to description.trim().take(240),
                "participantIds" to listOf(uid),
                "participantNames" to mapOf(uid to currentUserName.ifBlank { "مشرف القناة" }.take(60)),
                "adminIds" to listOf(uid),
                "publicChannel" to publicChannel,
                "channelHandle" to cleanHandle,
                "inviteCode" to inviteCode,
                "subscriberCount" to 1L,
                "lastMessageText" to if (publicChannel) "قناة عامة جديدة على وصال" else "قناة خاصة جديدة على وصال",
                "lastMessageType" to "SYSTEM",
                "lastMessageSenderId" to uid,
                "lastMessageAt" to FieldValue.serverTimestamp(),
                "unreadCounts" to mapOf(uid to 0L),
                "pinnedMessageId" to "",
                "pinnedMessagePreview" to "",
                "typingUsers" to emptyMap<String, Any>(),
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp(),
            )
            val batch = db.batch()
            batch.set(docRef, payload)
            batch.set(
                db.collection("invites").document(inviteCode),
                buildInviteIndexPayload(docRef.id, cleanTitle, "CHANNEL", uid)
            )
            batch.commit().await()
            Result.success(docRef.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, "chats")
            Result.failure(e)
        }
    }

    private fun buildInviteIndexPayload(
        chatId: String,
        title: String,
        chatType: String,
        uid: String,
    ): Map<String, Any> = mapOf(
        "chatId" to chatId,
        "chatTitle" to title.take(80),
        "chatType" to chatType,
        "createdBy" to uid,
        "revoked" to false,
        "createdAt" to FieldValue.serverTimestamp(),
    )

    suspend fun subscribeToChannel(chat: Chat, userName: String): Result<String> {
        return try {
            val uid = requireUserId()
            if (uid in chat.participantIds) return Result.success(chat.id)
            if (chat.resolvedType() != ChatType.CHANNEL || !chat.publicChannel) {
                return Result.failure(IllegalStateException("الاشتراك المباشر متاح للقنوات العامة فقط"))
            }
            val safeName = userName.ifBlank { "مشترك" }.take(60)
            val chatRef = db.collection("chats").document(chat.id)
            db.runTransaction { transaction ->
                val snap = transaction.get(chatRef)
                if (!snap.exists()) {
                    throw IllegalStateException("القناة غير موجودة")
                }
                val type = snap.getString("type").orEmpty()
                val isPublic = snap.getBoolean("publicChannel") == true
                if (type != "CHANNEL" || !isPublic) {
                    throw IllegalStateException("الاشتراك المباشر متاح للقنوات العامة فقط")
                }
                val liveParticipants = (snap.get("participantIds") as? List<*>)
                    ?.mapNotNull { it as? String }
                    .orEmpty()
                if (uid in liveParticipants) {
                    return@runTransaction null
                }
                if (liveParticipants.size >= 200) {
                    throw IllegalStateException("وصلت القناة للحد الأقصى للمشتركين")
                }
                val nextIds = (liveParticipants + uid).distinct()
                transaction.update(
                    chatRef,
                    mapOf(
                        "participantIds" to nextIds,
                        "participantNames.$uid" to safeName,
                        "unreadCounts.$uid" to 0L,
                        "subscriberCount" to nextIds.size.toLong(),
                        "updatedAt" to FieldValue.serverTimestamp(),
                    )
                )
                null
            }.await()
            Result.success(chat.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "chats/${chat.id}")
            Result.failure(e)
        }
    }

    suspend fun joinByInviteCode(rawCode: String, userName: String): Result<String> {
        val code = rawCode.trim().substringAfterLast("/").uppercase()
        if (!code.matches(Regex("^[a-zA-Z0-9_\\-]+$"))) {
            return Result.failure(IllegalArgumentException("رمز الدعوة غير صالح"))
        }
        return try {
            val uid = requireUserId()
            val safeName = userName.ifBlank { "عضو جديد" }.take(60)
            val inviteRef = db.collection("invites").document(code)
            // Peek invite doc first to resolve chatId, then enforce all invariants atomically inside the transaction.
            val initialInviteSnap = inviteRef.get().await()
            if (!initialInviteSnap.exists()) {
                return Result.failure(IllegalArgumentException("لم يتم العثور على رابط الدعوة أو انتهت صلاحيته"))
            }
            val initialChatId = initialInviteSnap.getString("chatId")
                ?: return Result.failure(IllegalStateException("دعوة غير صالحة"))
            val chatRef = db.collection("chats").document(initialChatId)

            val joinedChatId = db.runTransaction { transaction ->
                val inviteSnap = transaction.get(inviteRef)
                if (!inviteSnap.exists()) {
                    throw IllegalArgumentException("لم يتم العثور على رابط الدعوة أو انتهت صلاحيته")
                }
                if (inviteSnap.getBoolean("revoked") == true) {
                    throw IllegalArgumentException("تم إلغاء رابط الدعوة هذا")
                }
                val expiresAt = inviteSnap.getTimestamp("expiresAt")
                if (expiresAt != null && expiresAt.toDate().time <= System.currentTimeMillis()) {
                    throw IllegalArgumentException("انتهت صلاحية رابط الدعوة")
                }
                val maxUses = inviteSnap.getLong("maxUses")
                val chatId = inviteSnap.getString("chatId")
                    ?: throw IllegalStateException("دعوة غير صالحة")
                if (chatId != initialChatId) {
                    throw IllegalStateException("تغيرت بيانات الدعوة")
                }

                val chatSnap = transaction.get(chatRef)
                val chat = chatSnap.toObject(Chat::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    ?: throw IllegalStateException("المحادثة غير موجودة")
                if (uid in chat.participantIds) {
                    return@runTransaction chatId
                }
                if (chat.inviteCode != code) {
                    throw IllegalArgumentException("رمز الدعوة لم يعد سارياً لهذه المحادثة")
                }
                if (chat.participantIds.size >= 200) {
                    throw IllegalStateException("وصلت المحادثة للحد الأقصى للأعضاء")
                }
                if (maxUses != null && chat.participantIds.size >= maxUses) {
                    throw IllegalStateException("بلغ رابط الدعوة الحد الأقصى للاستخدام")
                }

                val nextIds = (chat.participantIds + uid).distinct()
                val redemptionRef = chatRef.collection("inviteRedemptions").document(uid)
                transaction.set(
                    redemptionRef,
                    mapOf(
                        "uid" to uid,
                        "inviteCode" to code,
                        "redeemedAt" to FieldValue.serverTimestamp(),
                    )
                )
                transaction.update(
                    chatRef,
                    mapOf(
                        "participantIds" to nextIds,
                        "participantNames.$uid" to safeName,
                        "unreadCounts.$uid" to 0L,
                        "subscriberCount" to nextIds.size.toLong(),
                        "updatedAt" to FieldValue.serverTimestamp(),
                    )
                )
                chatId
            }.await()
            Result.success(joinedChatId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "invites/$code")
            Result.failure(e)
        }
    }

    suspend fun leaveChatOrChannel(chat: Chat): Result<Unit> {
        return try {
            val uid = requireUserId()
            val chatRef = db.collection("chats").document(chat.id)
            db.runTransaction { transaction ->
                val snap = transaction.get(chatRef)
                if (!snap.exists()) {
                    throw IllegalStateException("المحادثة غير موجودة")
                }
                val liveParticipants = (snap.get("participantIds") as? List<*>)
                    ?.mapNotNull { it as? String }
                    .orEmpty()
                if (uid !in liveParticipants) {
                    return@runTransaction null
                }
                if (liveParticipants.size <= 1) {
                    throw IllegalArgumentException("أنت العضو الوحيد في هذه المحادثة")
                }
                val liveAdmins = (snap.get("adminIds") as? List<*>)
                    ?.mapNotNull { it as? String }
                    .orEmpty()
                val nextIds = liveParticipants.filterNot { it == uid }
                val nextAdmins = liveAdmins.filterNot { it == uid }.ifEmpty { listOf(nextIds.first()) }
                transaction.update(
                    chatRef,
                    mapOf(
                        "participantIds" to nextIds,
                        "participantNames.$uid" to FieldValue.delete(),
                        "adminIds" to nextAdmins,
                        "unreadCounts.$uid" to FieldValue.delete(),
                        "subscriberCount" to nextIds.size.toLong(),
                        "updatedAt" to FieldValue.serverTimestamp(),
                    )
                )
                null
            }.await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "chats/${chat.id}")
            Result.failure(e)
        }
    }

    suspend fun regenerateInviteCode(chat: Chat): Result<String> {
        return try {
            val uid = requireUserId()
            val newCode = "${if (chat.resolvedType() == ChatType.CHANNEL) "CHN" else "GRP"}_${UUID.randomUUID().toString().replace("-", "").take(10).uppercase()}"
            val chatRef = db.collection("chats").document(chat.id)
            val newInviteRef = db.collection("invites").document(newCode)
            // Pre-read snapshot to determine whether an old invite doc exists so all reads precede writes in the transaction.
            val currentChatSnap = chatRef.get().await()
            val oldCode = currentChatSnap.getString("inviteCode")?.takeIf { it.isNotBlank() }
                ?: chat.inviteCode?.takeIf { it.isNotBlank() }
            val oldInviteRef = oldCode?.let { db.collection("invites").document(it) }

            db.runTransaction { transaction ->
                val liveChatSnap = transaction.get(chatRef)
                if (!liveChatSnap.exists()) {
                    throw IllegalStateException("المحادثة غير موجودة")
                }
                val liveOldCode = liveChatSnap.getString("inviteCode")?.takeIf { it.isNotBlank() }
                val liveOldRef = when {
                    liveOldCode == null -> null
                    liveOldCode == oldCode -> oldInviteRef
                    else -> db.collection("invites").document(liveOldCode)
                }
                val liveOldInviteSnap = liveOldRef?.let { transaction.get(it) }

                val liveTitle = liveChatSnap.getString("title").orEmpty().ifBlank { chat.title }
                val liveType = liveChatSnap.getString("type").orEmpty().ifBlank { chat.type }

                transaction.update(
                    chatRef,
                    mapOf(
                        "inviteCode" to newCode,
                        "updatedAt" to FieldValue.serverTimestamp(),
                    )
                )
                if (liveOldRef != null && liveOldInviteSnap?.exists() == true) {
                    transaction.update(liveOldRef, mapOf("revoked" to true))
                }
                transaction.set(
                    newInviteRef,
                    buildInviteIndexPayload(chat.id, liveTitle, liveType, uid)
                )
                null
            }.await()
            Result.success(newCode)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "chats/${chat.id}")
            Result.failure(e)
        }
    }

    suspend fun updateChatCustomization(
        chatId: String,
        disappearAfterSeconds: Long? = null,
        themePreset: String? = null,
    ): Result<Unit> {
        return try {
            requireUserId()
            val updates = mutableMapOf<String, Any>(
                "updatedAt" to FieldValue.serverTimestamp()
            )
            if (disappearAfterSeconds != null) {
                updates["disappearAfterSeconds"] = disappearAfterSeconds.coerceIn(0L, 2_592_000L)
            }
            if (themePreset != null) {
                updates["themePreset"] = themePreset.take(40)
            }
            db.collection("chats").document(chatId).update(updates).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "chats/$chatId")
            Result.failure(e)
        }
    }

    suspend fun pinMessage(
        chatId: String,
        messageId: String,
        preview: String,
        isOnline: Boolean = true,
    ): Result<Unit> {
        return try {
            requireUserId()
            awaitTaskOfflineAware(
                db.collection("chats").document(chatId)
                    .update(
                        mapOf(
                            "pinnedMessageId" to messageId.take(128),
                            "pinnedMessagePreview" to preview.take(160),
                            "updatedAt" to FieldValue.serverTimestamp(),
                        )
                    ),
                isOnline,
            )
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "chats/$chatId")
            Result.failure(e)
        }
    }

    suspend fun unpinMessage(
        chatId: String,
        isOnline: Boolean = true,
    ): Result<Unit> {
        return try {
            requireUserId()
            awaitTaskOfflineAware(
                db.collection("chats").document(chatId)
                    .update(
                        mapOf(
                            "pinnedMessageId" to "",
                            "pinnedMessagePreview" to "",
                            "updatedAt" to FieldValue.serverTimestamp(),
                        )
                    ),
                isOnline,
            )
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "chats/$chatId")
            Result.failure(e)
        }
    }

    suspend fun setTypingStatus(chatId: String, isTyping: Boolean): Result<Unit> {
        val uid = auth.currentUser?.uid ?: return Result.success(Unit)
        if (chatId.isBlank()) return Result.success(Unit)
        return try {
            val value: Any = if (isTyping) FieldValue.serverTimestamp() else FieldValue.delete()
            withTimeoutOrNull(1_200L) {
                db.collection("chats").document(chatId)
                    .update("typingUsers.$uid", value)
                    .await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            Result.success(Unit)
        }
    }

    suspend fun updateGroupDetails(
        chatId: String,
        title: String,
        description: String,
    ): Result<Unit> {
        val cleanTitle = title.trim().take(80)
        if (cleanTitle.isEmpty()) {
            return Result.failure(IllegalArgumentException("الاسم لا يمكن أن يكون فارغاً"))
        }
        return try {
            requireUserId()
            db.collection("chats").document(chatId).update(
                mapOf(
                    "title" to cleanTitle,
                    "description" to description.trim().take(240),
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "chats/$chatId")
            Result.failure(e)
        }
    }

    suspend fun updateGroupPermissions(
        chatId: String,
        sendMessages: Boolean,
        createPolls: Boolean,
        addMembers: Boolean,
    ): Result<Unit> {
        return try {
            requireUserId()
            db.collection("chats").document(chatId).update(
                mapOf(
                    "memberPermissions" to mapOf(
                        "sendMessages" to sendMessages,
                        "createPolls" to createPolls,
                        "addMembers" to addMembers,
                    ),
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "chats/$chatId")
            Result.failure(e)
        }
    }

    suspend fun toggleMemberAdmin(chat: Chat, memberId: String): Result<Boolean> {
        return try {
            val uid = requireUserId()
            val chatRef = db.collection("chats").document(chat.id)
            val becameAdmin = db.runTransaction { transaction ->
                val snap = transaction.get(chatRef)
                if (!snap.exists()) {
                    throw IllegalStateException("المحادثة غير موجودة")
                }
                val liveParticipants = (snap.get("participantIds") as? List<*>)
                    ?.mapNotNull { it as? String }
                    .orEmpty()
                if (memberId !in liveParticipants) {
                    throw IllegalArgumentException("المستخدم ليس عضواً في هذه المحادثة")
                }
                val liveAdmins = (snap.get("adminIds") as? List<*>)
                    ?.mapNotNull { it as? String }
                    .orEmpty()
                val isCurrentlyAdmin = memberId in liveAdmins
                val nextAdmins = if (isCurrentlyAdmin) {
                    liveAdmins.filterNot { it == memberId }.ifEmpty { listOf(uid) }
                } else {
                    (liveAdmins + memberId).distinct().take(30)
                }
                transaction.update(
                    chatRef,
                    mapOf(
                        "adminIds" to nextAdmins,
                        "updatedAt" to FieldValue.serverTimestamp(),
                    )
                )
                !isCurrentlyAdmin
            }.await()
            Result.success(becameAdmin)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "chats/${chat.id}")
            Result.failure(e)
        }
    }

    suspend fun addGroupMember(chat: Chat, peer: DirectoryUser): Result<Unit> {
        if (peer.uid in chat.participantIds) return Result.success(Unit)
        if (chat.participantIds.size >= 200) {
            return Result.failure(IllegalArgumentException("وصلت للحد الأقصى للأعضاء"))
        }
        return try {
            requireUserId()
            val safeName = peer.displayName.ifBlank { "مستخدم وصال" }.take(60)
            val chatRef = db.collection("chats").document(chat.id)
            db.runTransaction { transaction ->
                val snap = transaction.get(chatRef)
                if (!snap.exists()) {
                    throw IllegalStateException("المحادثة غير موجودة")
                }
                val liveParticipants = (snap.get("participantIds") as? List<*>)
                    ?.mapNotNull { it as? String }
                    .orEmpty()
                if (peer.uid in liveParticipants) {
                    return@runTransaction null
                }
                if (liveParticipants.size >= 200) {
                    throw IllegalArgumentException("وصلت للحد الأقصى للأعضاء")
                }
                val nextIds = (liveParticipants + peer.uid).distinct().take(200)
                transaction.update(
                    chatRef,
                    mapOf(
                        "participantIds" to nextIds,
                        "participantNames.${peer.uid}" to safeName,
                        "subscriberCount" to nextIds.size.toLong(),
                        "updatedAt" to FieldValue.serverTimestamp(),
                    )
                )
                null
            }.await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "chats/${chat.id}")
            Result.failure(e)
        }
    }

    suspend fun removeGroupMember(chat: Chat, memberId: String): Result<Unit> {
        if (chat.participantIds.size <= 1) return Result.success(Unit)
        return try {
            val uid = requireUserId()
            if (memberId == uid) {
                return Result.failure(IllegalArgumentException("لا يمكن إزالة نفسك هنا"))
            }
            val chatRef = db.collection("chats").document(chat.id)
            db.runTransaction { transaction ->
                val snap = transaction.get(chatRef)
                if (!snap.exists()) {
                    throw IllegalStateException("المحادثة غير موجودة")
                }
                val liveParticipants = (snap.get("participantIds") as? List<*>)
                    ?.mapNotNull { it as? String }
                    .orEmpty()
                if (liveParticipants.size <= 1 || memberId !in liveParticipants) {
                    return@runTransaction null
                }
                val liveAdmins = (snap.get("adminIds") as? List<*>)
                    ?.mapNotNull { it as? String }
                    .orEmpty()
                val nextIds = liveParticipants.filterNot { it == memberId }
                val nextAdmins = liveAdmins.filterNot { it == memberId }.ifEmpty { listOf(uid) }
                transaction.update(
                    chatRef,
                    mapOf(
                        "participantIds" to nextIds,
                        "participantNames.$memberId" to FieldValue.delete(),
                        "adminIds" to nextAdmins,
                        "subscriberCount" to nextIds.size.toLong(),
                        "updatedAt" to FieldValue.serverTimestamp(),
                    )
                )
                null
            }.await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "chats/${chat.id}")
            Result.failure(e)
        }
    }
}
