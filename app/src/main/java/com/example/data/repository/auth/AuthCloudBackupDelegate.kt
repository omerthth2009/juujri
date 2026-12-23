package com.example.data.repository.auth

import com.example.data.backup.BackupPayloadCodec
import com.example.data.firestore.FirestoreProvider
import com.example.data.firestore.OperationType
import com.example.data.firestore.handleFirestoreError
import com.example.data.firestore.observeSnapshotsOnBackground
import com.example.data.model.AvatarFramePreset
import com.example.data.model.BackupAppearancePrefs
import com.example.data.model.BackupChunkRecord
import com.example.data.model.BackupRecord
import com.example.data.model.Chat
import com.example.data.model.ContactRecord
import com.example.data.model.Message
import com.example.data.model.PrivateUser
import com.example.data.model.ProfileBadgePreset
import com.example.data.model.RestoreMergeSummary
import com.example.data.model.RestoredArchiveMessage
import com.example.data.model.StoryPrivacy
import com.example.data.model.UsernamePolicy
import com.example.data.model.UsernameValidationResult
import com.example.data.model.VisibilityLevel
import com.example.data.preferences.ThemePreferencesRepository
import com.example.lifecycle.ErrorDomain
import com.example.lifecycle.WesalCrashlytics
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Query
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.util.Date

internal class AuthCloudBackupDelegate(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth,
    private val requireUserId: () -> String,
) {
    fun observeBackups(uid: String): Flow<List<BackupRecord>> {
        if (uid.isBlank()) return flowOf(emptyList())
        return db.collection("users").document(uid).collection("backups")
            .observeSnapshotsOnBackground { snapshot ->
                snapshot.toObjects(
                    BackupRecord::class.java,
                    DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                ).sortedByDescending { it.createdAt?.toDate()?.time ?: 0L }
            }
            .catch { error ->
                if (auth.currentUser?.uid == uid) {
                    handleFirestoreError(error, OperationType.LIST, "users/$uid/backups")
                }
                throw error
            }
    }

    fun observeRestoredMessages(uid: String): Flow<List<RestoredArchiveMessage>> {
        if (uid.isBlank()) return flowOf(emptyList())
        return db.collection("users").document(uid).collection("restoredMessages")
            .observeSnapshotsOnBackground { snapshot ->
                snapshot.toObjects(
                    RestoredArchiveMessage::class.java,
                    DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                )
            }
            .catch { error ->
                if (auth.currentUser?.uid == uid) {
                    handleFirestoreError(error, OperationType.LIST, "users/$uid/restoredMessages")
                }
                throw error
            }
    }

    fun observeRestoredMessagesForChat(uid: String, chatId: String): Flow<List<Message>> {
        if (uid.isBlank() || chatId.isBlank()) return flowOf(emptyList())
        return db.collection("users").document(uid).collection("restoredMessages")
            .whereEqualTo("chatId", chatId)
            .observeSnapshotsOnBackground { snapshot ->
                snapshot.toObjects(
                    RestoredArchiveMessage::class.java,
                    DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                ).map { doc ->
                    val tsMillis = doc.sentAtMillis.takeIf { it > 0L }
                        ?: doc.createdAt?.toDate()?.time
                        ?: 0L
                    Message(
                        id = "restored_${doc.id}",
                        messageId = doc.originalMessageId.ifBlank { doc.id },
                        chatId = doc.chatId,
                        senderId = doc.senderId,
                        senderName = doc.senderName.ifBlank { "مستخدم وصال" },
                        participantIds = listOf(uid, doc.senderId).filter { it.isNotBlank() }.distinct(),
                        type = doc.type,
                        text = doc.text,
                        mediaUrl = doc.mediaUrl,
                        fileName = doc.fileName,
                        deliveredTo = listOf(uid),
                        readBy = listOf(uid),
                        createdAt = Timestamp(Date(tsMillis)),
                    )
                }
            }
            .catch { error ->
                if (auth.currentUser?.uid == uid) {
                    handleFirestoreError(error, OperationType.LIST, "users/$uid/restoredMessages")
                }
                emit(emptyList())
            }
    }

    suspend fun createCloudBackup(
        profile: PrivateUser?,
        backupType: String = "MANUAL",
        appearancePrefs: BackupAppearancePrefs? = null,
        chatCountHint: Int = 0,
        storyCountHint: Int = 0,
        onProgress: (stepLabel: String, current: Int, total: Int) -> Unit = { _, _, _ -> },
    ): Result<BackupRecord> = withContext(Dispatchers.IO) {
        try {
            val uid = requireUserId()
            val user = auth.currentUser
            val normalizedType = if (backupType == "AUTO") "AUTO" else "MANUAL"
            onProgress("جمع الملف الشخصي والمجلدات وجهات الاتصال…", 1, 5)

            val freshProfile = runCatching {
                FirestoreProvider.getDocumentWithCacheFallback(
                    db.collection("users").document(uid),
                    timeoutMs = 3_000L,
                )?.toObject(PrivateUser::class.java)
            }.getOrNull() ?: profile

            val safeDisplayName = freshProfile?.displayName?.ifBlank { user?.displayName ?: "مستخدم وصال" }
                ?: user?.displayName?.ifBlank { "مستخدم وصال" }
                ?: "مستخدم وصال"
            val email = freshProfile?.email?.takeIf { it.isNotBlank() } ?: user?.email ?: ""
            val folders = freshProfile?.customFolders ?: emptyList()

            val backupWarnings = mutableListOf<String>()
            val contacts = try {
                val snap = FirestoreProvider.getQueryWithCacheFallback(
                    db.collection("users").document(uid).collection("contacts"),
                    timeoutMs = 3_000L,
                )
                snap?.toObjects(ContactRecord::class.java).orEmpty()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                backupWarnings.add("contacts_read_failed")
                WesalCrashlytics.logWarning(ErrorDomain.STORAGE, "backup_contacts_read", "Failed reading contacts during backup", e)
                emptyList()
            }

            val chats = try {
                val snap = FirestoreProvider.getQueryWithCacheFallback(
                    db.collection("chats").whereArrayContains("participantIds", uid),
                    timeoutMs = 3_500L,
                ) ?: return@withContext Result.failure(IllegalStateException("تعذر قراءة المحادثات لإنشاء النسخة الاحتياطية"))
                snap.toObjects(Chat::class.java).take(250)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                handleFirestoreError(e, OperationType.LIST, "chats")
                return@withContext Result.failure(e)
            }

            val realStoryCount = try {
                val snap = FirestoreProvider.getQueryWithCacheFallback(
                    db.collection("statuses").whereEqualTo("authorId", uid),
                    timeoutMs = 2_000L,
                )
                snap?.size() ?: storyCountHint
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                backupWarnings.add("stories_count_failed")
                WesalCrashlytics.logWarning(ErrorDomain.STORAGE, "backup_story_count", "Failed reading story count during backup", e)
                storyCountHint
            }

            onProgress("قراءة الرسائل الفعلية من المحادثات…", 2, 5)
            val messagesByChat = LinkedHashMap<String, List<Message>>()
            var totalMessages = 0
            var failedMessageChats = 0
            chats.filter { it.id.isNotBlank() }.chunked(8).forEach { batch ->
                val batchResults = coroutineScope {
                    batch.map { chat ->
                        async {
                            val msgs = try {
                                val msgSnap = FirestoreProvider.getQueryWithCacheFallback(
                                    db.collection("chats").document(chat.id)
                                        .collection("messages")
                                        .orderBy("createdAt", Query.Direction.DESCENDING)
                                        .limit(500L),
                                    timeoutMs = 2_500L,
                                )
                                if (msgSnap == null) {
                                    failedMessageChats++
                                    emptyList()
                                } else {
                                    msgSnap.toObjects(
                                        Message::class.java,
                                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                                    ).sortedWith(
                                        compareBy<Message> { it.createdAt?.toDate()?.time ?: 0L }.thenBy { it.id }
                                    )
                                }
                            } catch (e: CancellationException) {
                                throw e
                            } catch (e: Exception) {
                                failedMessageChats++
                                WesalCrashlytics.logWarning(
                                    domain = ErrorDomain.STORAGE,
                                    stage = "backup_messages_read",
                                    message = "Failed reading messages for chat ${chat.id} during backup",
                                    throwable = e,
                                )
                                emptyList()
                            }
                            chat.id to msgs
                        }
                    }.awaitAll()
                }
                batchResults.forEach { (chatId, msgs) ->
                    if (msgs.isNotEmpty()) {
                        messagesByChat[chatId] = msgs
                        totalMessages += msgs.size
                    }
                }
            }
            if (failedMessageChats > 0) {
                backupWarnings.add("messages_read_failed:$failedMessageChats")
            }

            onProgress("تجهيز حزم البيانات والمظهر…", 3, 5)
            val snapshotJson = withContext(Dispatchers.Default) {
                BackupPayloadCodec.buildManifestSummaryJson(
                    profile = freshProfile,
                    displayName = safeDisplayName,
                    appearancePrefs = appearancePrefs,
                )
            }

            val resolvedWallpaper = (appearancePrefs?.wallpaperPreset
                ?: freshProfile?.wallpaperPreset
                ?: "OBSIDIAN_EMERALD").take(32)
            val resolvedBadge = (freshProfile?.profileBadge ?: "NONE").take(40)
            val resolvedFrame = (freshProfile?.avatarFrame ?: "CLASSIC").take(40)
            val resolvedTheme = (freshProfile?.profileTheme ?: "DEFAULT").take(40)

            onProgress("رفع النسخة الاحتياطية إلى السحابة…", 4, 5)
            val docRef = db.collection("users").document(uid).collection("backups").document()
            val pendingUploads = mutableListOf<com.example.data.backup.EncodedBackupChunk>()
            val chunkCount = BackupPayloadCodec.forEachChunk(
                contacts = contacts,
                chats = chats,
                messagesByChat = messagesByChat,
            ) { chunk ->
                pendingUploads.add(chunk)
                if (pendingUploads.size >= 6) {
                    val toUpload = pendingUploads.toList()
                    pendingUploads.clear()
                    coroutineScope {
                        toUpload.map { item ->
                            async {
                                docRef.collection("chunks").document("chunk_${item.chunkIndex}").set(
                                    mapOf(
                                        "chunkIndex" to item.chunkIndex.toLong(),
                                        "itemCount" to item.itemCount.toLong(),
                                        "payloadJson" to item.payloadJson,
                                        "createdAt" to FieldValue.serverTimestamp(),
                                    )
                                ).await()
                            }
                        }.awaitAll()
                    }
                }
            }
            if (pendingUploads.isNotEmpty()) {
                val toUpload = pendingUploads.toList()
                pendingUploads.clear()
                coroutineScope {
                    toUpload.map { item ->
                        async {
                            docRef.collection("chunks").document("chunk_${item.chunkIndex}").set(
                                mapOf(
                                    "chunkIndex" to item.chunkIndex.toLong(),
                                    "itemCount" to item.itemCount.toLong(),
                                    "payloadJson" to item.payloadJson,
                                    "createdAt" to FieldValue.serverTimestamp(),
                                )
                            ).await()
                        }
                    }.awaitAll()
                }
            }
            messagesByChat.clear()

            val backupStatus = if (backupWarnings.isEmpty()) "COMPLETED" else "PARTIAL"
            val effectiveChatCount = maxOf(chats.size, if (chats.isEmpty()) chatCountHint else chats.size)
            val manifestPayload = mapOf(
                "accountEmail" to email.take(254),
                "displayName" to safeDisplayName.take(60),
                "backupType" to normalizedType,
                "chatCount" to effectiveChatCount.toLong().coerceAtLeast(0L),
                "messageCount" to totalMessages.toLong().coerceAtLeast(0L),
                "contactCount" to contacts.size.toLong().coerceAtLeast(0L),
                "storyCount" to realStoryCount.toLong().coerceAtLeast(0L),
                "folderCount" to folders.size.toLong().coerceAtLeast(0L),
                "chunkCount" to chunkCount.toLong().coerceAtLeast(0L),
                "wallpaperPreset" to resolvedWallpaper,
                "profileBadge" to resolvedBadge,
                "avatarFrame" to resolvedFrame,
                "profileTheme" to resolvedTheme,
                "snapshotSummary" to snapshotJson,
                "status" to backupStatus,
                "createdAt" to FieldValue.serverTimestamp(),
            )
            docRef.set(manifestPayload).await()

            if (normalizedType == "AUTO") {
                try {
                    val allAuto = db.collection("users").document(uid).collection("backups")
                        .get().await()
                        .toObjects(BackupRecord::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .filter { it.backupType == "AUTO" && it.id != docRef.id }
                        .sortedByDescending { it.createdAt?.toDate()?.time ?: 0L }
                    allAuto.drop(4).forEach { stale ->
                        deleteCloudBackup(stale.id)
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    WesalCrashlytics.logWarning(ErrorDomain.STORAGE, "backup_auto_prune", "Failed pruning older auto backups", e)
                }
            }

            onProgress(
                if (backupStatus == "COMPLETED") "اكتمل النسخ الاحتياطي" else "اكتمل النسخ الاحتياطي جزئياً",
                5,
                5,
            )
            val saved = docRef.get().await().toObject(
                BackupRecord::class.java,
                DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
            ) ?: BackupRecord(
                id = docRef.id,
                accountEmail = email,
                displayName = safeDisplayName,
                backupType = normalizedType,
                chatCount = effectiveChatCount.toLong(),
                messageCount = totalMessages.toLong(),
                contactCount = contacts.size.toLong(),
                storyCount = realStoryCount.toLong(),
                folderCount = folders.size.toLong(),
                chunkCount = chunkCount.toLong(),
                wallpaperPreset = resolvedWallpaper,
                profileBadge = resolvedBadge,
                avatarFrame = resolvedFrame,
                profileTheme = resolvedTheme,
                snapshotSummary = snapshotJson,
                status = backupStatus,
            )
            Result.success(saved)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, "users/${auth.currentUser?.uid}/backups")
            Result.failure(e)
        }
    }

    suspend fun restoreCloudBackup(
        backup: BackupRecord,
        themePreferencesRepository: ThemePreferencesRepository? = null,
        onProgress: (stepLabel: String, current: Int, total: Int) -> Unit = { _, _, _ -> },
    ): Result<RestoreMergeSummary> = withContext(Dispatchers.IO) {
        try {
            val uid = requireUserId()
            val validIdRegex = Regex("^[a-zA-Z0-9_\\-]+$")
            val obj = withContext(Dispatchers.Default) {
                runCatching { JSONObject(backup.snapshotSummary.ifBlank { "{}" }) }
                    .getOrElse { JSONObject() }
            }
            fun jsonToList(key: String): List<String> {
                val arr = obj.optJSONArray(key) ?: return emptyList()
                return List(arr.length()) { idx -> arr.optString(idx) }.filter { it.isNotBlank() }
            }

            onProgress("قراءة حزم النسخة من السحابة…", 1, 5)
            var chunkReadFailed = false
            val restoreWarnings = mutableListOf<String>()
            val chunkDocs = try {
                db.collection("users").document(uid).collection("backups")
                    .document(backup.id).collection("chunks")
                    .orderBy("chunkIndex", Query.Direction.ASCENDING)
                    .get().await()
                    .toObjects(BackupChunkRecord::class.java)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                chunkReadFailed = true
                WesalCrashlytics.logWarning(
                    domain = ErrorDomain.STORAGE,
                    stage = "restore_chunks_read",
                    message = "Failed reading backup chunks for ${backup.id}",
                    throwable = e,
                )
                if (backup.chunkCount > 0L) {
                    return@withContext Result.failure(
                        IllegalStateException("تعذر قراءة حزم النسخة الاحتياطية من السحابة", e)
                    )
                }
                restoreWarnings.add("تعذر قراءة حزم النسخة الإضافية")
                emptyList()
            }
            if (backup.chunkCount > 0L && chunkDocs.isEmpty()) {
                return@withContext Result.failure(
                    IllegalStateException("النسخة الاحتياطية غير مكتملة؛ تعذر العثور على حزم البيانات")
                )
            }
            val bundle = withContext(Dispatchers.Default) {
                BackupPayloadCodec.decodeChunks(chunkDocs.map { it.payloadJson })
            }

            onProgress("دمج الإعدادات والملف الشخصي والمجلدات…", 2, 5)
            val userRef = db.collection("users").document(uid)
            val currentProfile = runCatching {
                FirestoreProvider.getDocumentWithCacheFallback(userRef, timeoutMs = 2_500L)
                    ?.toObject(PrivateUser::class.java)
            }.getOrNull()

            val mergedPinned = BackupPayloadCodec.mergeUniqueOrdered(
                currentProfile?.pinnedChatIds.orEmpty(),
                jsonToList("pinnedChatIds"),
                100,
            )
            val mergedArchived = BackupPayloadCodec.mergeUniqueOrdered(
                currentProfile?.archivedChatIds.orEmpty(),
                jsonToList("archivedChatIds"),
                100,
            )
            val mergedMuted = BackupPayloadCodec.mergeUniqueOrdered(
                currentProfile?.mutedChatIds.orEmpty(),
                jsonToList("mutedChatIds"),
                100,
            )
            val mergedSavedContacts = BackupPayloadCodec.mergeUniqueOrdered(
                currentProfile?.savedContactIds.orEmpty(),
                jsonToList("savedContactIds") + bundle.contacts.map { it.uid },
                500,
            )
            val mergedFolders = BackupPayloadCodec.mergeFolders(
                currentProfile?.customFolders.orEmpty(),
                jsonToList("customFolders"),
                20,
            )
            val mergedLinks = BackupPayloadCodec.mergeUniqueOrdered(
                currentProfile?.profileLinks.orEmpty(),
                jsonToList("profileLinks"),
                3,
            )

            val restoredWallpaper = obj.optString("wallpaperPreset", backup.wallpaperPreset)
                .ifBlank { "OBSIDIAN_EMERALD" }.take(32)
            val restoredBadge = ProfileBadgePreset.fromRaw(
                obj.optString("profileBadge", backup.profileBadge)
            ).name
            val restoredFrame = AvatarFramePreset.fromRaw(
                obj.optString("avatarFrame", backup.avatarFrame)
            ).name
            val restoredProfileTheme = obj.optString("profileTheme", backup.profileTheme)
                .ifBlank { "DEFAULT" }.take(40)
            val restoredLastSeen = VisibilityLevel.fromRaw(obj.optString("lastSeenPrivacy", "EVERYONE")).name
            val restoredPhotoPrivacy = VisibilityLevel.fromRaw(obj.optString("profilePhotoPrivacy", "EVERYONE")).name
            val restoredStoryPrivacy = StoryPrivacy.fromRaw(obj.optString("storyPrivacyDefault", "CONTACTS")).name
            val restoredReadReceipts = obj.optBoolean("readReceiptsEnabled", currentProfile?.readReceiptsEnabled ?: true)
            val restoredAbout = obj.optString("about", "").trim().take(140)

            val userUpdates = mutableMapOf<String, Any>(
                "wallpaperPreset" to restoredWallpaper,
                "profileBadge" to restoredBadge,
                "avatarFrame" to restoredFrame,
                "profileTheme" to restoredProfileTheme,
                "profileLinks" to mergedLinks,
                "lastSeenPrivacy" to restoredLastSeen,
                "profilePhotoPrivacy" to restoredPhotoPrivacy,
                "storyPrivacyDefault" to restoredStoryPrivacy,
                "readReceiptsEnabled" to restoredReadReceipts,
                "pinnedChatIds" to mergedPinned,
                "archivedChatIds" to mergedArchived,
                "mutedChatIds" to mergedMuted,
                "savedContactIds" to mergedSavedContacts,
                "customFolders" to mergedFolders,
                "updatedAt" to FieldValue.serverTimestamp(),
            )
            if (restoredAbout.isNotBlank() && currentProfile?.about.isNullOrBlank()) {
                userUpdates["about"] = restoredAbout
            }
            userRef.update(userUpdates).await()

            val showOnline = restoredLastSeen != VisibilityLevel.NOBODY.name
            val showPhoto = restoredPhotoPrivacy != VisibilityLevel.NOBODY.name
            var directorySyncFailed = false
            try {
                val restoredDirUpdates = mutableMapOf<String, Any>(
                    "profileBadge" to restoredBadge,
                    "avatarFrame" to restoredFrame,
                    "profileTheme" to restoredProfileTheme,
                    "profileLinks" to mergedLinks,
                    "online" to showOnline,
                    "showOnlineStatus" to showOnline,
                    "showPhoto" to showPhoto,
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
                if (!showPhoto) {
                    restoredDirUpdates["photoUrl"] = ""
                    restoredDirUpdates["photoBase64"] = ""
                } else if (currentProfile != null) {
                    currentProfile.photoUrl?.takeIf { it.isNotBlank() }?.let {
                        restoredDirUpdates["photoUrl"] = it.take(500)
                    }
                    currentProfile.photoBase64?.takeIf { it.isNotBlank() }?.let {
                        restoredDirUpdates["photoBase64"] = it.take(180_000)
                    }
                }
                db.collection("directory").document(uid).update(restoredDirUpdates).await()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                directorySyncFailed = true
                restoreWarnings.add("تعذر مزامنة مظهر الدليل العام")
                WesalCrashlytics.logWarning(ErrorDomain.STORAGE, "restore_directory_sync", "Failed updating directory during restore", e)
            }

            themePreferencesRepository?.applyAppearanceFromBackup(
                wallpaperPreset = restoredWallpaper,
                accentPalette = obj.optString("accentPalette").takeIf { it.isNotBlank() },
                bubbleStyle = obj.optString("bubbleStyle").takeIf { it.isNotBlank() },
                fontScale = if (obj.has("fontScale")) obj.optDouble("fontScale", 1.0).toFloat() else null,
                notificationTone = obj.optString("notificationTone").takeIf { it.isNotBlank() },
            )

            onProgress("دمج جهات الاتصال…", 3, 5)
            var mergedContacts = 0
            var failedContacts = 0
            val existingContactUids = try {
                db.collection("users").document(uid).collection("contacts").get().await()
                    .documents.map { it.id }.toSet()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                restoreWarnings.add("تعذر قراءة جهات الاتصال الحالية قبل الدمج")
                WesalCrashlytics.logWarning(ErrorDomain.STORAGE, "restore_existing_contacts_read", "Failed reading existing contacts during restore", e)
                emptySet()
            }

            bundle.contacts.forEach { c ->
                val safePeerUid = c.uid.trim()
                if (safePeerUid.isBlank() || safePeerUid == uid || !safePeerUid.matches(validIdRegex)) return@forEach
                if (safePeerUid in existingContactUids) return@forEach
                val contactPayload = mutableMapOf<String, Any?>(
                    "uid" to safePeerUid,
                    "displayName" to c.displayName.ifBlank { "مستخدم وصال" }.take(60),
                    "username" to c.username?.takeIf { UsernamePolicy.validate(it) is UsernameValidationResult.Valid },
                    "normalizedUsername" to c.normalizedUsername?.takeIf { UsernamePolicy.validate(it) is UsernameValidationResult.Valid },
                    "addedAt" to FieldValue.serverTimestamp(),
                ).filterValues { it != null }
                try {
                    db.collection("users").document(uid).collection("contacts").document(safePeerUid)
                        .set(contactPayload).await()
                    mergedContacts++
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    failedContacts++
                    WesalCrashlytics.logWarning(ErrorDomain.STORAGE, "restore_contact_write", "Failed restoring contact $safePeerUid", e)
                }
            }

            onProgress("دمج المحادثات المفقودة…", 4, 5)
            var mergedChats = 0
            var failedChats = 0
            val chatTitleMap = LinkedHashMap<String, String>()
            val chatParticipantsMap = LinkedHashMap<String, List<String>>()
            val existingChatIds = try {
                val snaps = db.collection("chats").whereArrayContains("participantIds", uid).get().await()
                snaps.documents.forEach { doc ->
                    val pList = (doc.get("participantIds") as? List<*>)?.mapNotNull { it as? String }?.filter { it.isNotBlank() }
                    if (!pList.isNullOrEmpty()) chatParticipantsMap[doc.id] = pList
                }
                snaps.documents.map { it.id }.toMutableSet()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                restoreWarnings.add("تعذر قراءة المحادثات الحالية قبل الدمج")
                WesalCrashlytics.logWarning(ErrorDomain.STORAGE, "restore_existing_chats_read", "Failed reading existing chats during restore", e)
                mutableSetOf()
            }

            bundle.chats.forEach { backedChat ->
                val chatId = backedChat.id.trim()
                if (chatId.isBlank() || !chatId.matches(validIdRegex)) return@forEach
                chatTitleMap[chatId] = backedChat.title.ifBlank { "محادثة وصال" }
                if (chatId in existingChatIds) return@forEach
                val chatRef = db.collection("chats").document(chatId)
                val remoteSnap = try {
                    chatRef.get().await()
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    WesalCrashlytics.logWarning(ErrorDomain.STORAGE, "restore_chat_exists_check", "Failed checking chat $chatId during restore", e)
                    null
                }
                if (remoteSnap != null && remoteSnap.exists()) {
                    existingChatIds.add(chatId)
                    val remoteParts = (remoteSnap.get("participantIds") as? List<*>)?.mapNotNull { it as? String }?.filter { it.isNotBlank() }
                    if (!remoteParts.isNullOrEmpty()) chatParticipantsMap[chatId] = remoteParts
                    return@forEach
                }
                val participants = (backedChat.participantIds + uid).filter { it.isNotBlank() }.distinct().take(200)
                val admins = (backedChat.adminIds + uid).filter { it.isNotBlank() }.distinct().take(30)
                val pNames = backedChat.participantNames.toMutableMap()
                if (!pNames.containsKey(uid)) {
                    pNames[uid] = currentProfile?.displayName?.ifBlank { "مستخدم وصال" } ?: "مستخدم وصال"
                }
                val safeCutoffMs = (System.currentTimeMillis() - 15_000L).coerceAtLeast(1_000_000_000_000L)
                val safeLastAt: Any = backedChat.lastMessageAtMillis
                    .takeIf { it in 1L..safeCutoffMs }
                    ?.let { Timestamp(Date(it)) } ?: FieldValue.serverTimestamp()
                val safeCreatedAt: Any = backedChat.createdAtMillis
                    .takeIf { it in 1L..safeCutoffMs }
                    ?.let { Timestamp(Date(it)) } ?: safeLastAt

                val chatPayload = mutableMapOf<String, Any?>(
                    "type" to backedChat.type.takeIf { it in listOf("DIRECT", "GROUP", "CHANNEL") }.orEmpty().ifBlank { "DIRECT" },
                    "title" to backedChat.title.take(80),
                    "description" to backedChat.description.takeIf { it.isNotBlank() }?.take(240),
                    "participantIds" to participants,
                    "participantNames" to pNames,
                    "adminIds" to admins,
                    "publicChannel" to backedChat.publicChannel,
                    "channelHandle" to backedChat.channelHandle?.take(40),
                    "inviteCode" to backedChat.inviteCode?.take(32),
                    "lastMessageText" to backedChat.lastMessageText.take(300),
                    "lastMessageType" to backedChat.lastMessageType.takeIf {
                        it in listOf("TEXT", "IMAGE", "VIDEO", "AUDIO", "FILE", "POLL", "LOCATION", "SYSTEM")
                    }.orEmpty().ifBlank { "TEXT" },
                    "lastMessageSenderId" to backedChat.lastMessageSenderId.ifBlank { uid }.take(128),
                    "lastMessageAt" to safeLastAt,
                    "unreadCounts" to participants.associateWith { 0L },
                    "pinnedMessageId" to backedChat.pinnedMessageId?.take(128),
                    "pinnedMessagePreview" to backedChat.pinnedMessagePreview?.take(160),
                    "disappearAfterSeconds" to backedChat.disappearAfterSeconds.coerceIn(0L, 2_592_000L),
                    "themePreset" to backedChat.themePreset?.take(40),
                    "createdAt" to safeCreatedAt,
                    "updatedAt" to FieldValue.serverTimestamp(),
                ).filterValues { it != null }
                try {
                    chatRef.set(chatPayload).await()
                    existingChatIds.add(chatId)
                    chatParticipantsMap[chatId] = participants
                    mergedChats++
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    failedChats++
                    WesalCrashlytics.logWarning(ErrorDomain.STORAGE, "restore_chat_write", "Failed restoring chat $chatId", e)
                }
            }

            onProgress("دمج الرسائل المفقودة دون حذف الحالي…", 5, 5)
            var restoredOwnMessages = 0
            var archivedPeerMessages = 0
            var failedOwnMessages = 0
            var failedArchivedMessages = 0
            val existingRestoredIds = try {
                db.collection("users").document(uid).collection("restoredMessages").get().await()
                    .documents.map { it.id }.toMutableSet()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                restoreWarnings.add("تعذر قراءة الأرشيف المستعاد الحالي")
                WesalCrashlytics.logWarning(ErrorDomain.STORAGE, "restore_existing_archive_read", "Failed reading restoredMessages archive", e)
                mutableSetOf()
            }

            val messagesByChat = bundle.messages.groupBy { it.chatId }
            val nowMs = System.currentTimeMillis()
            val pendingOwnMsgWrites = mutableListOf<Triple<String, String, Map<String, Any?>>>()
            val pendingArchiveWrites = mutableListOf<Pair<String, Map<String, Any?>>>()
            messagesByChat.forEach { (rawChatId, msgs) ->
                val chatId = rawChatId.trim()
                if (chatId.isBlank() || !chatId.matches(validIdRegex)) return@forEach
                val canWriteChat = chatId in existingChatIds
                val existingMsgIds = if (canWriteChat) {
                    try {
                        db.collection("chats").document(chatId).collection("messages").get().await()
                            .documents.flatMap { doc ->
                                listOfNotNull(doc.id, doc.getString("messageId"))
                            }.toMutableSet()
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        WesalCrashlytics.logWarning(ErrorDomain.STORAGE, "restore_existing_msgs_read", "Failed reading existing messages for chat $chatId", e)
                        mutableSetOf()
                    }
                } else {
                    mutableSetOf()
                }

                msgs.forEach { msg ->
                    val msgId = msg.id.trim()
                    if (msgId.isBlank() || !msgId.matches(validIdRegex)) return@forEach
                    if (msgId in existingMsgIds) return@forEach

                    val safeCutoffMs = (nowMs - 15_000L).coerceAtLeast(1_000_000_000_000L)
                    val safeSentMs = msg.createdAtMillis.takeIf { it in 1L..safeCutoffMs } ?: safeCutoffMs
                    if (msg.senderId == uid && canWriteChat) {
                        val validMediaPath = !msg.storagePath.isNullOrBlank() && (
                            msg.storagePath.startsWith("chat_media/$chatId/") ||
                                msg.storagePath.startsWith("chats/$chatId/") ||
                                (!msg.forwardedFrom.isNullOrBlank() && (
                                    msg.storagePath.startsWith("chat_media/") || msg.storagePath.startsWith("chats/")
                                    ))
                            )
                        val hasValidRemoteMedia = !msg.mediaUrl.isNullOrBlank() &&
                            validMediaPath &&
                            (msg.fileSizeBytes ?: 0L) in 1L..31_457_280L
                        val hasInlineMedia = !msg.mediaBase64.isNullOrBlank() && msg.mediaBase64.length <= 600_000
                        val needsMediaFallback = msg.type in listOf("IMAGE", "VIDEO", "FILE") &&
                            !hasValidRemoteMedia && !hasInlineMedia

                        val effectiveType = if (needsMediaFallback) {
                            "TEXT"
                        } else {
                            msg.type.takeIf {
                                it in listOf("TEXT", "IMAGE", "VIDEO", "AUDIO", "FILE", "POLL", "LOCATION", "SYSTEM")
                            } ?: "TEXT"
                        }
                        val effectiveText = if (needsMediaFallback) {
                            when (msg.type) {
                                "IMAGE" -> msg.text.ifBlank { "📷 صورة (مستعادة من النسخة)" }
                                "VIDEO" -> msg.text.ifBlank { "🎬 فيديو (مستعاد من النسخة)" }
                                "FILE" -> "📎 ${msg.fileName ?: msg.text.ifBlank { "ملف (مستعاد من النسخة)" }}"
                                else -> msg.text
                            }
                        } else {
                            msg.text
                        }

                        val authoritativeParticipants = chatParticipantsMap[chatId]
                            ?.takeIf { uid in it }
                            ?: (msg.participantIds + uid).filter { it.isNotBlank() }.distinct().take(200)
                        val msgPayload = mutableMapOf<String, Any?>(
                            "messageId" to msgId.take(128),
                            "chatId" to chatId,
                            "senderId" to uid,
                            "senderName" to msg.senderName.ifBlank { currentProfile?.displayName ?: "مستخدم وصال" }.take(60),
                            "participantIds" to authoritativeParticipants,
                            "type" to effectiveType,
                            "text" to effectiveText.take(4000),
                            "mediaUrl" to if (!needsMediaFallback) msg.mediaUrl?.take(1000) else null,
                            "storagePath" to if (!needsMediaFallback && validMediaPath) msg.storagePath?.take(300) else null,
                            "mediaBase64" to if (!needsMediaFallback && hasInlineMedia) msg.mediaBase64 else null,
                            "thumbnailUrl" to msg.thumbnailUrl?.take(1000),
                            "fileName" to msg.fileName?.take(160),
                            "mimeType" to msg.mimeType?.take(100),
                            "fileSizeBytes" to if (hasValidRemoteMedia) msg.fileSizeBytes else null,
                            "durationMs" to msg.durationMs?.let { d ->
                                if (effectiveType == "AUDIO") d.coerceIn(0L, 120_000L) else d.coerceIn(0L, 3_600_000L)
                            },
                            "waveform" to msg.waveform?.take(64),
                            "replyToId" to msg.replyToId?.take(128),
                            "replyPreview" to msg.replyPreview?.take(160),
                            "forwardedFrom" to msg.forwardedFrom?.take(60),
                            "locationLat" to msg.locationLat?.takeIf { it in -90.0..90.0 },
                            "locationLng" to msg.locationLng?.takeIf { it in -180.0..180.0 },
                            "locationLabel" to msg.locationLabel?.take(160),
                            "important" to msg.important,
                            "edited" to msg.edited,
                            "deliveredTo" to listOf(uid),
                            "readBy" to listOf(uid),
                            "deleted" to msg.deleted,
                            "createdAt" to Timestamp(Date(safeSentMs)),
                        ).filterValues { it != null }

                        existingMsgIds.add(msgId)
                        pendingOwnMsgWrites.add(Triple(chatId, msgId, msgPayload))
                    } else if (msg.senderId.isNotBlank() && msg.senderId.matches(validIdRegex)) {
                        val archiveId = "${chatId}__${msgId}".replace(Regex("[^a-zA-Z0-9_\\-]"), "_").take(128)
                        if (archiveId in existingRestoredIds) return@forEach
                        val archivePayload = mutableMapOf<String, Any?>(
                            "originalMessageId" to msgId.take(128),
                            "chatId" to chatId,
                            "chatTitle" to (chatTitleMap[chatId] ?: "محادثة وصال").take(80),
                            "senderId" to msg.senderId.take(128),
                            "senderName" to msg.senderName.ifBlank { "مستخدم وصال" }.take(60),
                            "type" to msg.type.takeIf {
                                it in listOf("TEXT", "IMAGE", "VIDEO", "AUDIO", "FILE", "POLL", "LOCATION", "SYSTEM")
                            }.orEmpty().ifBlank { "TEXT" },
                            "text" to msg.text.ifBlank {
                                when (msg.type) {
                                    "IMAGE" -> "📷 صورة"
                                    "VIDEO" -> "🎬 فيديو"
                                    "AUDIO" -> "🎤 رسالة صوتية"
                                    "FILE" -> "📎 ${msg.fileName ?: "ملف"}"
                                    else -> ""
                                }
                            }.take(4000),
                            "mediaUrl" to msg.mediaUrl?.take(1000),
                            "fileName" to msg.fileName?.take(160),
                            "sentAtMillis" to safeSentMs,
                            "backupId" to backup.id.ifBlank { "backup" }.take(128),
                            "createdAt" to FieldValue.serverTimestamp(),
                        ).filterValues { it != null }

                        existingRestoredIds.add(archiveId)
                        pendingArchiveWrites.add(archiveId to archivePayload)
                    }
                }
            }

            pendingOwnMsgWrites.chunked(150).forEach { chunk ->
                try {
                    val batch = db.batch()
                    chunk.forEach { (chatId, msgId, payload) ->
                        val ref = db.collection("chats").document(chatId).collection("messages").document(msgId)
                        batch.set(ref, payload)
                    }
                    batch.commit().await()
                    restoredOwnMessages += chunk.size
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    WesalCrashlytics.logWarning(ErrorDomain.STORAGE, "restore_own_msg_batch", "Batch commit failed; falling back per message", e)
                    chunk.forEach { (chatId, msgId, payload) ->
                        try {
                            db.collection("chats").document(chatId).collection("messages").document(msgId)
                                .set(payload).await()
                            restoredOwnMessages++
                        } catch (innerCancel: CancellationException) {
                            throw innerCancel
                        } catch (innerErr: Exception) {
                            failedOwnMessages++
                            WesalCrashlytics.logWarning(ErrorDomain.STORAGE, "restore_own_msg_write", "Failed restoring message $msgId in chat $chatId", innerErr)
                        }
                    }
                }
            }

            pendingArchiveWrites.chunked(150).forEach { chunk ->
                try {
                    val batch = db.batch()
                    chunk.forEach { (archiveId, payload) ->
                        val ref = db.collection("users").document(uid).collection("restoredMessages").document(archiveId)
                        batch.set(ref, payload)
                    }
                    batch.commit().await()
                    archivedPeerMessages += chunk.size
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    WesalCrashlytics.logWarning(ErrorDomain.STORAGE, "restore_archive_msg_batch", "Archive batch commit failed; falling back per message", e)
                    chunk.forEach { (archiveId, payload) ->
                        try {
                            db.collection("users").document(uid).collection("restoredMessages").document(archiveId)
                                .set(payload).await()
                            archivedPeerMessages++
                        } catch (innerCancel: CancellationException) {
                            throw innerCancel
                        } catch (innerErr: Exception) {
                            failedArchivedMessages++
                            WesalCrashlytics.logWarning(ErrorDomain.STORAGE, "restore_archive_msg_write", "Failed archiving peer message $archiveId", innerErr)
                        }
                    }
                }
            }

            Result.success(
                RestoreMergeSummary(
                    mergedChats = mergedChats,
                    restoredOwnMessages = restoredOwnMessages,
                    archivedPeerMessages = archivedPeerMessages,
                    mergedContacts = mergedContacts,
                    mergedFolders = mergedFolders.size,
                    failedContacts = failedContacts,
                    failedChats = failedChats,
                    failedOwnMessages = failedOwnMessages,
                    failedArchivedMessages = failedArchivedMessages,
                    directorySyncFailed = directorySyncFailed,
                    chunkReadFailed = chunkReadFailed,
                    warnings = restoreWarnings.toList(),
                )
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "users/${auth.currentUser?.uid}")
            Result.failure(e)
        }
    }

    suspend fun deleteCloudBackup(backupId: String): Result<Unit> = withContext(Dispatchers.IO) {
        try {
            val uid = requireUserId()
            val backupRef = db.collection("users").document(uid).collection("backups").document(backupId)
            runCatching {
                val chunks = backupRef.collection("chunks").get().await()
                chunks.documents.chunked(200).forEach { batchDocs ->
                    val batch = db.batch()
                    batchDocs.forEach { batch.delete(it.reference) }
                    batch.commit().await()
                }
            }
            backupRef.delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, "users/${auth.currentUser?.uid}/backups/$backupId")
            Result.failure(e)
        }
    }
}
