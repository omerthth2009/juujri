package com.example.data.backup

import com.example.data.model.BackupAppearancePrefs
import com.example.data.model.Chat
import com.example.data.model.ContactRecord
import com.example.data.model.CustomFolder
import com.example.data.model.Message
import com.example.data.model.PrivateUser
import com.example.data.model.StatusItem
import com.google.firebase.Timestamp
import org.json.JSONArray
import org.json.JSONObject
import java.util.Date

data class BackedUpChat(
    val id: String,
    val type: String,
    val title: String,
    val description: String = "",
    val participantIds: List<String>,
    val participantNames: Map<String, String>,
    val adminIds: List<String>,
    val publicChannel: Boolean = false,
    val channelHandle: String? = null,
    val inviteCode: String? = null,
    val lastMessageText: String = "",
    val lastMessageType: String = "TEXT",
    val lastMessageSenderId: String = "",
    val lastMessageAtMillis: Long = 0L,
    val pinnedMessageId: String? = null,
    val pinnedMessagePreview: String? = null,
    val disappearAfterSeconds: Long = 0L,
    val themePreset: String? = null,
    val createdAtMillis: Long = 0L,
)

data class BackedUpMessage(
    val id: String,
    val chatId: String,
    val senderId: String,
    val senderName: String,
    val participantIds: List<String>,
    val type: String,
    val text: String,
    val mediaUrl: String? = null,
    val storagePath: String? = null,
    val mediaBase64: String? = null,
    val thumbnailUrl: String? = null,
    val fileName: String? = null,
    val mimeType: String? = null,
    val fileSizeBytes: Long? = null,
    val durationMs: Long? = null,
    val waveform: List<Long>? = null,
    val replyToId: String? = null,
    val replyPreview: String? = null,
    val forwardedFrom: String? = null,
    val locationLat: Double? = null,
    val locationLng: Double? = null,
    val locationLabel: String? = null,
    val important: Boolean = false,
    val edited: Boolean = false,
    val deleted: Boolean = false,
    val createdAtMillis: Long = 0L,
)

data class BackedUpContact(
    val uid: String,
    val displayName: String,
    val username: String? = null,
    val normalizedUsername: String? = null,
)

data class EncodedBackupChunk(
    val chunkIndex: Int,
    val itemCount: Int,
    val payloadJson: String,
)

data class DecodedBackupBundle(
    val contacts: List<BackedUpContact> = emptyList(),
    val chats: List<BackedUpChat> = emptyList(),
    val messages: List<BackedUpMessage> = emptyList(),
)

data class GuestLocalSnapshot(
    val chats: List<Chat> = emptyList(),
    val messages: List<Message> = emptyList(),
    val statuses: List<StatusItem> = emptyList(),
)

object BackupPayloadCodec {
    const val DEFAULT_MAX_CHUNK_CHARS = 160_000
    private const val MAX_INLINE_BASE64_FOR_CHUNK = 48_000

    fun mergeUniqueOrdered(
        current: List<String>,
        restored: List<String>,
        maxItems: Int,
    ): List<String> {
        if (maxItems <= 0) return emptyList()
        val seen = LinkedHashSet<String>()
        current.asSequence()
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .forEach { seen.add(it) }
        restored.asSequence()
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .forEach { seen.add(it) }
        return seen.take(maxItems)
    }

    fun mergeFolders(
        currentRaw: List<String>,
        restoredRaw: List<String>,
        maxFolders: Int = 20,
    ): List<String> {
        val currentFolders = currentRaw.mapNotNull { CustomFolder.decode(it) }
        val restoredFolders = restoredRaw.mapNotNull { CustomFolder.decode(it) }
        val byId = LinkedHashMap<String, CustomFolder>()

        currentFolders.forEach { folder ->
            byId[folder.id] = folder
        }
        restoredFolders.forEach { folder ->
            val existingById = byId[folder.id]
            if (existingById != null) {
                byId[folder.id] = existingById.copy(
                    chatIds = mergeUniqueOrdered(existingById.chatIds, folder.chatIds, 200)
                )
            } else {
                val matchingNameEntry = byId.entries.firstOrNull {
                    it.value.name.equals(folder.name, ignoreCase = true)
                }
                if (matchingNameEntry != null) {
                    byId[matchingNameEntry.key] = matchingNameEntry.value.copy(
                        chatIds = mergeUniqueOrdered(matchingNameEntry.value.chatIds, folder.chatIds, 200)
                    )
                } else {
                    byId[folder.id] = folder
                }
            }
        }
        return byId.values.take(maxFolders).map { it.encode() }
    }

    fun buildManifestSummaryJson(
        profile: PrivateUser?,
        displayName: String,
        appearancePrefs: BackupAppearancePrefs?,
    ): String {
        val root = JSONObject().apply {
            put("version", 2)
            put("displayName", displayName)
            put("username", profile?.username ?: "")
            put("about", profile?.about ?: "")
            put("wallpaperPreset", appearancePrefs?.wallpaperPreset ?: profile?.wallpaperPreset ?: "OBSIDIAN_EMERALD")
            put("accentPalette", appearancePrefs?.accentPalette ?: "SOFT_DARK_GLASS")
            put("bubbleStyle", appearancePrefs?.bubbleStyle ?: "GLASS_PILL")
            put("fontScale", (appearancePrefs?.fontScale ?: 1f).toDouble())
            put("notificationTone", appearancePrefs?.notificationTone ?: "SYSTEM_DEFAULT")
            put("profileBadge", profile?.profileBadge ?: "NONE")
            put("avatarFrame", profile?.avatarFrame ?: "CLASSIC")
            put("profileTheme", profile?.profileTheme ?: "DEFAULT")
            put("profileLinks", JSONArray(profile?.profileLinks ?: emptyList<String>()))
            put("lastSeenPrivacy", profile?.lastSeenPrivacy ?: "EVERYONE")
            put("profilePhotoPrivacy", profile?.profilePhotoPrivacy ?: "EVERYONE")
            put("storyPrivacyDefault", profile?.storyPrivacyDefault ?: "CONTACTS")
            put("readReceiptsEnabled", profile?.readReceiptsEnabled ?: true)
            put("pinnedChatIds", JSONArray(profile?.pinnedChatIds ?: emptyList<String>()))
            put("archivedChatIds", JSONArray(profile?.archivedChatIds ?: emptyList<String>()))
            put("mutedChatIds", JSONArray(profile?.mutedChatIds ?: emptyList<String>()))
            put("savedContactIds", JSONArray(profile?.savedContactIds ?: emptyList<String>()))
            put("customFolders", JSONArray(profile?.customFolders ?: emptyList<String>()))
        }
        return root.toString().take(180_000)
    }

    fun buildChunks(
        contacts: List<ContactRecord>,
        chats: List<Chat>,
        messagesByChat: Map<String, List<Message>>,
        maxChunkChars: Int = DEFAULT_MAX_CHUNK_CHARS,
    ): List<EncodedBackupChunk> {
        val chunks = mutableListOf<EncodedBackupChunk>()
        forEachChunk(
            contacts = contacts,
            chats = chats,
            messagesByChat = messagesByChat,
            maxChunkChars = maxChunkChars,
        ) { chunk -> chunks.add(chunk) }
        return chunks
    }

    inline fun forEachChunk(
        contacts: List<ContactRecord>,
        chats: List<Chat>,
        messagesByChat: Map<String, List<Message>>,
        maxChunkChars: Int = DEFAULT_MAX_CHUNK_CHARS,
        onChunk: (EncodedBackupChunk) -> Unit,
    ): Int {
        val accumulator = ChunkAccumulator(maxChunkChars)
        var emittedCount = 0

        for (c in contacts) {
            if (c.uid.isNotBlank()) {
                accumulator.addContact(c)?.let { flushed ->
                    onChunk(flushed)
                    emittedCount++
                }
            }
        }

        for (chat in chats) {
            if (chat.id.isNotBlank()) {
                accumulator.addChat(chat)?.let { flushed ->
                    onChunk(flushed)
                    emittedCount++
                }
            }
        }

        for (chat in chats) {
            val chatMessages = messagesByChat[chat.id].orEmpty()
            for (msg in chatMessages) {
                if (msg.id.isNotBlank()) {
                    accumulator.addMessage(msg)?.let { flushed ->
                        onChunk(flushed)
                        emittedCount++
                    }
                }
            }
        }

        accumulator.finish(emittedCount)?.let { flushed ->
            onChunk(flushed)
            emittedCount++
        }
        return emittedCount
    }

    @PublishedApi
    internal class ChunkAccumulator(maxChunkChars: Int) {
        private val safeMax = maxChunkChars.coerceIn(2_000, 185_000)
        private var emittedCount = 0
        private var contactsArr = JSONArray()
        private var chatsArr = JSONArray()
        private var messagesArr = JSONArray()
        private var currentItemCount = 0
        private var estimatedBytes = 64

        fun addContact(c: ContactRecord): EncodedBackupChunk? = add(
            kind = "contact",
            jsonObj = JSONObject().apply {
                put("uid", c.uid.take(128))
                put("displayName", c.displayName.ifBlank { "مستخدم وصال" }.take(60))
                c.username?.takeIf { it.isNotBlank() }?.let { put("username", it.take(30)) }
                c.normalizedUsername?.takeIf { it.isNotBlank() }?.let { put("normalizedUsername", it.take(30)) }
            },
        )

        fun addChat(chat: Chat): EncodedBackupChunk? = add("chat", encodeChat(chat))

        fun addMessage(msg: Message): EncodedBackupChunk? = add("message", encodeMessage(msg))

        private fun add(kind: String, jsonObj: JSONObject): EncodedBackupChunk? {
            var serialized = jsonObj.toString()
            if (serialized.length + 128 > safeMax && kind == "message") {
                jsonObj.remove("mediaBase64")
                serialized = jsonObj.toString()
            }
            if (serialized.length + 128 > safeMax) {
                val shrunkText = jsonObj.optString("text").take(1000)
                jsonObj.put("text", shrunkText)
                serialized = jsonObj.toString()
            }
            val itemCost = serialized.length + 2
            val flushed = if (currentItemCount > 0 && estimatedBytes + itemCost > safeMax) {
                flush()
            } else {
                null
            }
            when (kind) {
                "contact" -> contactsArr.put(jsonObj)
                "chat" -> chatsArr.put(jsonObj)
                else -> messagesArr.put(jsonObj)
            }
            currentItemCount++
            estimatedBytes += itemCost
            return flushed
        }

        fun finish(alreadyEmitted: Int): EncodedBackupChunk? {
            return if (currentItemCount > 0 || alreadyEmitted == 0) flush() else null
        }

        private fun flush(): EncodedBackupChunk {
            val payload = JSONObject().apply {
                put("contacts", contactsArr)
                put("chats", chatsArr)
                put("messages", messagesArr)
            }.toString()
            val chunk = EncodedBackupChunk(
                chunkIndex = emittedCount,
                itemCount = currentItemCount,
                payloadJson = payload,
            )
            emittedCount++
            contactsArr = JSONArray()
            chatsArr = JSONArray()
            messagesArr = JSONArray()
            currentItemCount = 0
            estimatedBytes = 64
            return chunk
        }
    }

    fun decodeChunks(payloadJsons: List<String>): DecodedBackupBundle {
        val contacts = LinkedHashMap<String, BackedUpContact>()
        val chats = LinkedHashMap<String, BackedUpChat>()
        val messages = LinkedHashMap<String, BackedUpMessage>()

        payloadJsons.forEach { raw ->
            if (raw.isBlank()) return@forEach
            val root = runCatching { JSONObject(raw) }.getOrNull() ?: return@forEach

            val contactsArr = root.optJSONArray("contacts")
            if (contactsArr != null) {
                for (i in 0 until contactsArr.length()) {
                    val obj = contactsArr.optJSONObject(i) ?: continue
                    val uid = obj.optString("uid").takeIf { it.isNotBlank() } ?: continue
                    contacts[uid] = BackedUpContact(
                        uid = uid,
                        displayName = obj.optString("displayName").ifBlank { "مستخدم وصال" },
                        username = obj.optString("username").takeIf { it.isNotBlank() },
                        normalizedUsername = obj.optString("normalizedUsername").takeIf { it.isNotBlank() },
                    )
                }
            }

            val chatsArr = root.optJSONArray("chats")
            if (chatsArr != null) {
                for (i in 0 until chatsArr.length()) {
                    val obj = chatsArr.optJSONObject(i) ?: continue
                    val parsed = decodeChat(obj) ?: continue
                    chats[parsed.id] = parsed
                }
            }

            val msgsArr = root.optJSONArray("messages")
            if (msgsArr != null) {
                for (i in 0 until msgsArr.length()) {
                    val obj = msgsArr.optJSONObject(i) ?: continue
                    val parsed = decodeMessage(obj) ?: continue
                    messages["${parsed.chatId}::${parsed.id}"] = parsed
                }
            }
        }

        return DecodedBackupBundle(
            contacts = contacts.values.toList(),
            chats = chats.values.toList(),
            messages = messages.values.sortedBy { it.createdAtMillis },
        )
    }

    fun encodeGuestState(
        chats: List<Chat>,
        messages: List<Message>,
        statuses: List<StatusItem>,
    ): String {
        val safeChats = chats.take(40)
        val safeMessages = messages.takeLast(300)
        val safeStatuses = statuses.takeLast(20)
        return JSONObject().apply {
            put("chats", JSONArray().apply { safeChats.forEach { put(encodeChat(it)) } })
            put("messages", JSONArray().apply { safeMessages.forEach { put(encodeMessage(it, includeBase64Limit = 80_000)) } })
            put("statuses", JSONArray().apply {
                safeStatuses.forEach { status ->
                    put(
                        JSONObject().apply {
                            put("id", status.id)
                            put("authorId", status.authorId)
                            put("authorName", status.authorName)
                            put("type", status.type)
                            status.caption?.let { put("caption", it) }
                            status.mediaBase64?.takeIf { it.length <= 100_000 }?.let { put("mediaBase64", it) }
                            status.thumbnailBase64?.takeIf { it.length <= 40_000 }?.let { put("thumbnailBase64", it) }
                            put("createdAtMillis", status.createdAt?.toDate()?.time ?: System.currentTimeMillis())
                        }
                    )
                }
            })
        }.toString()
    }

    fun decodeGuestState(raw: String): GuestLocalSnapshot {
        if (raw.isBlank()) return GuestLocalSnapshot()
        val root = runCatching { JSONObject(raw) }.getOrNull() ?: return GuestLocalSnapshot()

        val chats = buildList {
            val arr = root.optJSONArray("chats") ?: return@buildList
            for (i in 0 until arr.length()) {
                val decoded = decodeChat(arr.optJSONObject(i) ?: continue) ?: continue
                add(
                    Chat(
                        id = decoded.id,
                        type = decoded.type,
                        title = decoded.title,
                        description = decoded.description.takeIf { it.isNotBlank() },
                        participantIds = decoded.participantIds,
                        participantNames = decoded.participantNames,
                        adminIds = decoded.adminIds,
                        lastMessageText = decoded.lastMessageText,
                        lastMessageType = decoded.lastMessageType,
                        lastMessageSenderId = decoded.lastMessageSenderId,
                        lastMessageAt = decoded.lastMessageAtMillis.takeIf { it > 0L }?.let { Timestamp(Date(it)) },
                        pinnedMessageId = decoded.pinnedMessageId,
                        pinnedMessagePreview = decoded.pinnedMessagePreview,
                        createdAt = decoded.createdAtMillis.takeIf { it > 0L }?.let { Timestamp(Date(it)) },
                        updatedAt = decoded.lastMessageAtMillis.takeIf { it > 0L }?.let { Timestamp(Date(it)) },
                    )
                )
            }
        }

        val messages = buildList {
            val arr = root.optJSONArray("messages") ?: return@buildList
            for (i in 0 until arr.length()) {
                val d = decodeMessage(arr.optJSONObject(i) ?: continue) ?: continue
                add(
                    Message(
                        id = d.id,
                        chatId = d.chatId,
                        senderId = d.senderId,
                        senderName = d.senderName,
                        participantIds = d.participantIds,
                        type = d.type,
                        text = d.text,
                        mediaBase64 = d.mediaBase64,
                        fileName = d.fileName,
                        mimeType = d.mimeType,
                        fileSizeBytes = d.fileSizeBytes,
                        durationMs = d.durationMs,
                        waveform = d.waveform,
                        replyToId = d.replyToId,
                        replyPreview = d.replyPreview,
                        edited = d.edited,
                        deleted = d.deleted,
                        readBy = d.participantIds,
                        createdAt = d.createdAtMillis.takeIf { it > 0L }?.let { Timestamp(Date(it)) },
                    )
                )
            }
        }

        val statuses = buildList {
            val arr = root.optJSONArray("statuses") ?: return@buildList
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val id = obj.optString("id").takeIf { it.isNotBlank() } ?: continue
                val createdMs = obj.optLong("createdAtMillis", System.currentTimeMillis())
                add(
                    StatusItem(
                        id = id,
                        authorId = obj.optString("authorId", "local_guest"),
                        authorName = obj.optString("authorName", "ضيف وصال"),
                        type = obj.optString("type", "IMAGE"),
                        caption = obj.optString("caption").takeIf { it.isNotBlank() },
                        mediaBase64 = obj.optString("mediaBase64").takeIf { it.isNotBlank() },
                        thumbnailBase64 = obj.optString("thumbnailBase64").takeIf { it.isNotBlank() },
                        createdAt = Timestamp(Date(createdMs)),
                    )
                )
            }
        }

        return GuestLocalSnapshot(chats = chats, messages = messages, statuses = statuses)
    }

    private fun encodeChat(chat: Chat): JSONObject = JSONObject().apply {
        put("id", chat.id)
        put("type", chat.type)
        put("title", chat.title.take(80))
        chat.description?.takeIf { it.isNotBlank() }?.let { put("description", it.take(240)) }
        put("participantIds", JSONArray(chat.participantIds.take(200)))
        put("participantNames", JSONObject().apply {
            chat.participantNames.forEach { (k, v) -> put(k, v.take(60)) }
        })
        put("adminIds", JSONArray(chat.adminIds.take(30)))
        put("publicChannel", chat.publicChannel)
        chat.channelHandle?.takeIf { it.isNotBlank() }?.let { put("channelHandle", it.take(40)) }
        chat.inviteCode?.takeIf { it.isNotBlank() }?.let { put("inviteCode", it.take(32)) }
        put("lastMessageText", chat.lastMessageText.take(300))
        put("lastMessageType", chat.lastMessageType)
        put("lastMessageSenderId", chat.lastMessageSenderId.take(128))
        put("lastMessageAtMillis", chat.lastMessageAt?.toDate()?.time ?: chat.updatedAt?.toDate()?.time ?: 0L)
        chat.pinnedMessageId?.takeIf { it.isNotBlank() }?.let { put("pinnedMessageId", it.take(128)) }
        chat.pinnedMessagePreview?.takeIf { it.isNotBlank() }?.let { put("pinnedMessagePreview", it.take(160)) }
        put("disappearAfterSeconds", chat.disappearAfterSeconds)
        chat.themePreset?.takeIf { it.isNotBlank() }?.let { put("themePreset", it.take(40)) }
        put("createdAtMillis", chat.createdAt?.toDate()?.time ?: 0L)
    }

    private fun decodeChat(obj: JSONObject): BackedUpChat? {
        val id = obj.optString("id").takeIf { it.isNotBlank() } ?: return null
        val pIds = jsonArrayToStringList(obj.optJSONArray("participantIds"))
        val pNamesObj = obj.optJSONObject("participantNames")
        val pNames = buildMap {
            if (pNamesObj != null) {
                val keys = pNamesObj.keys()
                while (keys.hasNext()) {
                    val key = keys.next()
                    put(key, pNamesObj.optString(key))
                }
            }
        }
        val adminIds = jsonArrayToStringList(obj.optJSONArray("adminIds"))
        return BackedUpChat(
            id = id,
            type = obj.optString("type", "DIRECT"),
            title = obj.optString("title"),
            description = obj.optString("description"),
            participantIds = pIds,
            participantNames = pNames,
            adminIds = adminIds,
            publicChannel = obj.optBoolean("publicChannel", false),
            channelHandle = obj.optString("channelHandle").takeIf { it.isNotBlank() },
            inviteCode = obj.optString("inviteCode").takeIf { it.isNotBlank() },
            lastMessageText = obj.optString("lastMessageText"),
            lastMessageType = obj.optString("lastMessageType", "TEXT"),
            lastMessageSenderId = obj.optString("lastMessageSenderId"),
            lastMessageAtMillis = obj.optLong("lastMessageAtMillis", 0L),
            pinnedMessageId = obj.optString("pinnedMessageId").takeIf { it.isNotBlank() },
            pinnedMessagePreview = obj.optString("pinnedMessagePreview").takeIf { it.isNotBlank() },
            disappearAfterSeconds = obj.optLong("disappearAfterSeconds", 0L),
            themePreset = obj.optString("themePreset").takeIf { it.isNotBlank() },
            createdAtMillis = obj.optLong("createdAtMillis", 0L),
        )
    }

    private fun encodeMessage(
        msg: Message,
        includeBase64Limit: Int = MAX_INLINE_BASE64_FOR_CHUNK,
    ): JSONObject = JSONObject().apply {
        put("id", msg.id)
        put("chatId", msg.chatId)
        put("senderId", msg.senderId.take(128))
        put("senderName", msg.senderName.ifBlank { "مستخدم وصال" }.take(60))
        put("participantIds", JSONArray(msg.participantIds.take(200)))
        put("type", msg.type)
        put("text", msg.text.take(4000))
        msg.mediaUrl?.takeIf { it.isNotBlank() }?.let { put("mediaUrl", it.take(1000)) }
        msg.storagePath?.takeIf { it.isNotBlank() }?.let { put("storagePath", it.take(300)) }
        msg.mediaBase64?.takeIf { it.isNotBlank() && it.length <= includeBase64Limit }?.let { put("mediaBase64", it) }
        msg.thumbnailUrl?.takeIf { it.isNotBlank() }?.let { put("thumbnailUrl", it.take(1000)) }
        msg.fileName?.takeIf { it.isNotBlank() }?.let { put("fileName", it.take(160)) }
        msg.mimeType?.takeIf { it.isNotBlank() }?.let { put("mimeType", it.take(100)) }
        msg.fileSizeBytes?.let { put("fileSizeBytes", it) }
        msg.durationMs?.let { put("durationMs", it) }
        msg.waveform?.takeIf { it.isNotEmpty() }?.let { wf -> put("waveform", JSONArray(wf.take(64))) }
        msg.replyToId?.takeIf { it.isNotBlank() }?.let { put("replyToId", it.take(128)) }
        msg.replyPreview?.takeIf { it.isNotBlank() }?.let { put("replyPreview", it.take(160)) }
        msg.forwardedFrom?.takeIf { it.isNotBlank() }?.let { put("forwardedFrom", it.take(60)) }
        msg.locationLat?.let { put("locationLat", it) }
        msg.locationLng?.let { put("locationLng", it) }
        msg.locationLabel?.takeIf { it.isNotBlank() }?.let { put("locationLabel", it.take(160)) }
        put("important", msg.important)
        put("edited", msg.edited)
        put("deleted", msg.deleted)
        put("createdAtMillis", msg.createdAt?.toDate()?.time ?: 0L)
    }

    private fun decodeMessage(obj: JSONObject): BackedUpMessage? {
        val id = obj.optString("id").takeIf { it.isNotBlank() } ?: return null
        val chatId = obj.optString("chatId").takeIf { it.isNotBlank() } ?: return null
        val wfArr = obj.optJSONArray("waveform")
        val waveform = if (wfArr != null && wfArr.length() > 0) {
            List(wfArr.length()) { idx -> wfArr.optLong(idx, 0L) }
        } else null

        return BackedUpMessage(
            id = id,
            chatId = chatId,
            senderId = obj.optString("senderId"),
            senderName = obj.optString("senderName").ifBlank { "مستخدم وصال" },
            participantIds = jsonArrayToStringList(obj.optJSONArray("participantIds")),
            type = obj.optString("type", "TEXT"),
            text = obj.optString("text"),
            mediaUrl = obj.optString("mediaUrl").takeIf { it.isNotBlank() },
            storagePath = obj.optString("storagePath").takeIf { it.isNotBlank() },
            mediaBase64 = obj.optString("mediaBase64").takeIf { it.isNotBlank() },
            thumbnailUrl = obj.optString("thumbnailUrl").takeIf { it.isNotBlank() },
            fileName = obj.optString("fileName").takeIf { it.isNotBlank() },
            mimeType = obj.optString("mimeType").takeIf { it.isNotBlank() },
            fileSizeBytes = obj.optLong("fileSizeBytes", -1L).takeIf { it >= 0L },
            durationMs = obj.optLong("durationMs", -1L).takeIf { it >= 0L },
            waveform = waveform,
            replyToId = obj.optString("replyToId").takeIf { it.isNotBlank() },
            replyPreview = obj.optString("replyPreview").takeIf { it.isNotBlank() },
            forwardedFrom = obj.optString("forwardedFrom").takeIf { it.isNotBlank() },
            locationLat = if (obj.has("locationLat")) obj.optDouble("locationLat") else null,
            locationLng = if (obj.has("locationLng")) obj.optDouble("locationLng") else null,
            locationLabel = obj.optString("locationLabel").takeIf { it.isNotBlank() },
            important = obj.optBoolean("important", false),
            edited = obj.optBoolean("edited", false),
            deleted = obj.optBoolean("deleted", false),
            createdAtMillis = obj.optLong("createdAtMillis", 0L),
        )
    }

    private fun jsonArrayToStringList(arr: JSONArray?): List<String> {
        if (arr == null) return emptyList()
        return List(arr.length()) { idx -> arr.optString(idx) }.filter { it.isNotBlank() }
    }
}
