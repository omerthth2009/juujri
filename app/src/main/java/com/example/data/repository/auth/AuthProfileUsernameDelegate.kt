package com.example.data.repository.auth

import android.content.Context
import android.net.Uri
import android.util.Log
import com.example.data.firestore.FirestoreProvider
import com.example.data.firestore.OperationType
import com.example.data.firestore.handleFirestoreError
import com.example.data.media.MediaCompressor
import com.example.data.media.SupabaseStorageRepository
import com.example.data.model.AvatarFramePreset
import com.example.data.model.CustomFolder
import com.example.data.model.EmailPolicy
import com.example.data.model.PresenceStatus
import com.example.data.model.PrivateUser
import com.example.data.model.ProfileBadgePreset
import com.example.data.model.StoryPrivacy
import com.example.data.model.UsernameAvailability
import com.example.data.model.UsernamePolicy
import com.example.data.model.UsernameValidationResult
import com.example.data.model.VisibilityLevel
import com.example.data.repository.AuthRepository
import com.example.data.repository.UploadedAvatarResult
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Source
import com.google.firebase.messaging.FirebaseMessaging
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.math.abs

internal class AuthProfileUsernameDelegate(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth,
    private val storageRepository: SupabaseStorageRepository,
    private val requireUserId: () -> String,
) {
    suspend fun ensureUserProfileSynced(firebaseUser: FirebaseUser): Result<Unit> {
        val uid = firebaseUser.uid
        val privatePath = "users/$uid"
        val directoryPath = "directory/$uid"
        var currentOp = OperationType.GET
        var currentPath = privatePath
        return try {
            val rawName = firebaseUser.displayName?.trim()?.takeIf { it.isNotEmpty() }
                ?: firebaseUser.email?.substringBefore("@")?.trim()?.takeIf { it.isNotEmpty() }
                ?: "مستخدم وصال"
            val safeName = rawName.take(60)
            val safeEmail = firebaseUser.email?.trim()?.take(254)
            val safePhoto = firebaseUser.photoUrl?.toString()?.take(500)
            val colorIdx = (abs(uid.hashCode()) % 16).toLong()

            val privateRef = db.collection("users").document(uid)
            val dirRef = db.collection("directory").document(uid)
            val (rawPrivate, rawDir) = coroutineScope {
                val privDeferred = async {
                    try {
                        FirestoreProvider.getDocumentServerFirst(privateRef, timeoutMs = 10_000L)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        currentOp = OperationType.GET
                        currentPath = privatePath
                        throw e
                    }
                }
                val dirDeferred = async {
                    try {
                        FirestoreProvider.getDocumentServerFirst(dirRef, timeoutMs = 8_000L)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        currentOp = OperationType.GET
                        currentPath = directoryPath
                        throw e
                    }
                }
                privDeferred.await() to dirDeferred.await()
            }
            val usedCacheFallback = rawPrivate == null || rawDir == null
            val existingPrivate = rawPrivate ?: runCatching {
                withTimeoutOrNull(2_000L) { privateRef.get(Source.CACHE).await() }
            }.getOrNull()?.takeIf { it.exists() }
            val existingDir = rawDir ?: runCatching {
                withTimeoutOrNull(2_000L) { dirRef.get(Source.CACHE).await() }
            }.getOrNull()?.takeIf { it.exists() }
            if (existingPrivate == null) {
                return Result.failure(IllegalStateException("تعذر الوصول للخادم لتجهيز الحساب، تحقق من الاتصال بالإنترنت ثم حاول مجدداً"))
            }
            if (existingDir == null) {
                return Result.failure(IllegalStateException("تعذر مزامنة دليل الحساب، تحقق من الاتصال بالإنترنت ثم حاول مجدداً"))
            }
            if (usedCacheFallback && existingPrivate.exists() && existingDir.exists()) {
                return Result.success(Unit)
            }

            var showOnline = true
            var showPhoto = true
            var existingUsername: String? = null
            var existingNormalized: String? = null
            var existingObj: PrivateUser? = null
            var resolvedPresence = PresenceStatus.AVAILABLE
            var pendingPrivateCreate: Map<String, Any>? = null
            var pendingPrivateUpdate: Map<String, Any>? = null

            if (!existingPrivate.exists()) {
                currentOp = OperationType.CREATE
                currentPath = privatePath
                val payload = mutableMapOf<String, Any?>(
                    "uid" to uid,
                    "displayName" to safeName,
                    "email" to safeEmail,
                    "about" to "متاح على وصال",
                    "photoUrl" to safePhoto,
                    "pinnedChatIds" to emptyList<String>(),
                    "archivedChatIds" to emptyList<String>(),
                    "mutedChatIds" to emptyList<String>(),
                    "blockedUserIds" to emptyList<String>(),
                    "savedContactIds" to emptyList<String>(),
                    "recentDiscoveredIds" to emptyList<String>(),
                    "mutedStoryAuthorIds" to emptyList<String>(),
                    "customFolders" to emptyList<String>(),
                    "lastSeenPrivacy" to "EVERYONE",
                    "profilePhotoPrivacy" to "EVERYONE",
                    "storyPrivacyDefault" to "CONTACTS",
                    "storyExcludedIds" to emptyList<String>(),
                    "readReceiptsEnabled" to true,
                    "wallpaperPreset" to "AURORA_LAVENDER",
                    "onlineStatus" to "ONLINE",
                    "presenceStatus" to PresenceStatus.AVAILABLE.name,
                    "lastSeen" to FieldValue.serverTimestamp(),
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
                pendingPrivateCreate = payload.mapNotNull { (k, v) -> v?.let { k to it } }.toMap()
            } else {
                val obj = existingPrivate.toObject(PrivateUser::class.java)
                existingObj = obj
                showOnline = obj?.lastSeenPrivacy != "NOBODY"
                showPhoto = obj?.profilePhotoPrivacy != "NOBODY"
                resolvedPresence = obj?.resolvedPresenceStatus() ?: PresenceStatus.AVAILABLE
                val preservedOnlineStatus = if (!showOnline) {
                    "OFFLINE"
                } else if (resolvedPresence == PresenceStatus.AVAILABLE && obj?.onlineStatus == "ONLINE") {
                    "ONLINE"
                } else {
                    resolvedPresence.name
                }
                existingUsername = obj?.username?.trim()?.takeIf { it.isNotEmpty() }
                existingNormalized = obj?.normalizedUsername?.trim()?.lowercase()?.takeIf { it.isNotEmpty() }
                    ?: existingUsername?.lowercase()
                val updates = mutableMapOf<String, Any>(
                    "onlineStatus" to preservedOnlineStatus,
                    "lastSeen" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
                if (existingPrivate.getString("displayName").isNullOrBlank()) {
                    updates["displayName"] = safeName
                }
                if (existingPrivate.get("about") !is String) {
                    updates["about"] = "متاح على وصال"
                }
                if (obj?.email.isNullOrBlank() && safeEmail != null) {
                    updates["email"] = safeEmail
                }
                val hasExplicitPhotoUrlField = existingPrivate.contains("photoUrl")
                if (safePhoto != null && !hasExplicitPhotoUrlField && obj?.photoBase64.isNullOrBlank()) {
                    updates["photoUrl"] = safePhoto
                }
                pendingPrivateUpdate = updates
            }

            var checkedUsernameSnapKey: String? = null
            var checkedUsernameOwned: Boolean? = null
            suspend fun isUsernameOwnedInRegistry(normalized: String): Boolean {
                if (checkedUsernameSnapKey == normalized && checkedUsernameOwned != null) {
                    return checkedUsernameOwned!!
                }
                val dirNorm = existingDir.getString("normalizedUsername")
                if (existingDir.exists() && dirNorm == normalized) {
                    checkedUsernameSnapKey = normalized
                    checkedUsernameOwned = true
                    return true
                }
                currentOp = OperationType.GET
                currentPath = "usernames/$normalized"
                val usernameSnap = FirestoreProvider.getDocumentServerFirst(
                    db.collection("usernames").document(normalized),
                    timeoutMs = 5_000L,
                )
                val owned = usernameSnap != null && usernameSnap.exists() && usernameSnap.getString("uid") == uid
                checkedUsernameSnapKey = normalized
                checkedUsernameOwned = owned
                return owned
            }

            val currentPrivateUpdate = pendingPrivateUpdate
            if (currentPrivateUpdate != null &&
                existingUsername != null &&
                existingNormalized != null &&
                existingObj?.normalizedUsername.isNullOrBlank() &&
                UsernamePolicy.validateExisting(existingUsername) is UsernameValidationResult.Valid
            ) {
                if (isUsernameOwnedInRegistry(existingNormalized)) {
                    pendingPrivateUpdate = currentPrivateUpdate + ("normalizedUsername" to existingNormalized)
                }
            }

            val validatedUsername = existingUsername?.let { UsernamePolicy.validateExisting(it) as? UsernameValidationResult.Valid }
            val usernameOwnedInRegistry = if (validatedUsername != null) {
                isUsernameOwnedInRegistry(validatedUsername.normalizedUsername)
            } else {
                false
            }
            val canAttachClaimedUsername = validatedUsername != null && usernameOwnedInRegistry
            val resolvedProfileName = (existingObj?.displayName?.trim()?.takeIf { it.isNotEmpty() } ?: safeName).take(60)
            val resolvedSearchName = resolvedProfileName.lowercase().ifBlank { "user" }.take(60)
            val resolvedAbout = (existingObj?.about?.trim()?.takeIf { it.isNotEmpty() } ?: "متاح على وصال").take(140)
            val resolvedPhotoBase64 = existingObj?.photoBase64?.takeIf { it.isNotBlank() }
            val resolvedPhotoUrl = existingObj?.photoUrl?.takeIf { it.isNotBlank() }
                ?: safePhoto?.takeIf { !existingPrivate.contains("photoUrl") && resolvedPhotoBase64 == null }
            val resolvedDirOnline = showOnline && resolvedPresence.showsOnlineDot

            val syncBatch = db.batch()
            if (pendingPrivateCreate != null) {
                syncBatch.set(privateRef, pendingPrivateCreate)
            } else if (pendingPrivateUpdate != null) {
                syncBatch.update(privateRef, pendingPrivateUpdate)
            }

            if (!existingDir.exists()) {
                currentOp = OperationType.CREATE
                currentPath = "$privatePath & $directoryPath"
                val dirPayload = mutableMapOf<String, Any?>(
                    "uid" to uid,
                    "displayName" to resolvedProfileName,
                    "searchName" to resolvedSearchName,
                    "about" to resolvedAbout,
                    "avatarColorIndex" to colorIdx,
                    "photoUrl" to if (showPhoto) resolvedPhotoUrl else null,
                    "photoBase64" to if (showPhoto) resolvedPhotoBase64 else null,
                    "profileTheme" to existingObj?.profileTheme?.takeIf { it.isNotBlank() },
                    "profileBadge" to existingObj?.profileBadge?.takeIf { it.isNotBlank() },
                    "avatarFrame" to existingObj?.avatarFrame?.takeIf { it.isNotBlank() },
                    "profileLinks" to existingObj?.profileLinks?.takeIf { it.isNotEmpty() },
                    "online" to resolvedDirOnline,
                    "presenceStatus" to resolvedPresence.name,
                    "discoverable" to true,
                    "showOnlineStatus" to showOnline,
                    "showPhoto" to showPhoto,
                    "lastSeenAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
                if (canAttachClaimedUsername && validatedUsername != null) {
                    dirPayload["username"] = validatedUsername.username
                    dirPayload["normalizedUsername"] = validatedUsername.normalizedUsername
                    dirPayload["searchUsername"] = validatedUsername.normalizedUsername
                }
                syncBatch.set(dirRef, dirPayload.filterValues { it != null })
            } else {
                currentOp = OperationType.UPDATE
                currentPath = "$privatePath & $directoryPath"
                val resolvedDirName = (
                    existingDir.getString("displayName")?.trim()?.takeIf { it.isNotEmpty() }
                        ?: existingPrivate.getString("displayName")?.trim()?.takeIf { it.isNotEmpty() }
                        ?: safeName
                    ).take(60)
                val dirUpdates = mutableMapOf<String, Any>(
                    "online" to resolvedDirOnline,
                    "showOnlineStatus" to showOnline,
                    "showPhoto" to showPhoto,
                    "lastSeenAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
                if (existingDir.get("about") !is String) {
                    dirUpdates["about"] = resolvedAbout
                }
                if (existingDir.getLong("avatarColorIndex") == null) {
                    dirUpdates["avatarColorIndex"] = colorIdx
                }
                if (existingDir.getString("displayName").isNullOrBlank()) {
                    dirUpdates["displayName"] = resolvedDirName
                    dirUpdates["searchName"] = resolvedDirName.lowercase().ifBlank { "user" }.take(60)
                } else if (existingDir.getString("searchName").isNullOrBlank()) {
                    dirUpdates["searchName"] = resolvedDirName.lowercase().ifBlank { "user" }.take(60)
                }
                if (!existingDir.contains("discoverable")) {
                    dirUpdates["discoverable"] = true
                }
                if (canAttachClaimedUsername && validatedUsername != null) {
                    val dirNorm = existingDir.getString("normalizedUsername")
                    val dirUser = existingDir.getString("username")
                    if (dirNorm != validatedUsername.normalizedUsername ||
                        dirUser != validatedUsername.username ||
                        existingDir.getString("searchUsername").isNullOrBlank()
                    ) {
                        dirUpdates["username"] = validatedUsername.username
                        dirUpdates["normalizedUsername"] = validatedUsername.normalizedUsername
                        dirUpdates["searchUsername"] = validatedUsername.normalizedUsername
                    }
                }
                if (!showPhoto) {
                    if (!existingDir.getString("photoUrl").isNullOrBlank()) {
                        dirUpdates["photoUrl"] = ""
                    }
                    if (!existingDir.getString("photoBase64").isNullOrBlank()) {
                        dirUpdates["photoBase64"] = ""
                    }
                } else {
                    if (resolvedPhotoUrl != null &&
                        existingDir.getString("photoUrl").isNullOrBlank() &&
                        existingDir.getString("photoBase64").isNullOrBlank()
                    ) {
                        dirUpdates["photoUrl"] = resolvedPhotoUrl
                    }
                    if (resolvedPhotoBase64 != null &&
                        existingDir.getString("photoBase64").isNullOrBlank()
                    ) {
                        dirUpdates["photoBase64"] = resolvedPhotoBase64
                    }
                }
                syncBatch.update(dirRef, dirUpdates)
            }
            val committed = withTimeoutOrNull(10_000L) {
                syncBatch.commit().await()
                true
            } ?: false
            if (!committed) {
                return Result.failure(
                    IllegalStateException("انتهت مهلة حفظ بيانات الحساب، تحقق من الاتصال بالإنترنت ثم أعد المحاولة")
                )
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, currentOp, currentPath)
            Result.failure(e)
        }
    }

    private suspend fun ensureProfileDocsReadyForUpdate(uid: String) {
        val userRef = db.collection("users").document(uid)
        val dirRef = db.collection("directory").document(uid)
        val userCached = runCatching { userRef.get(Source.CACHE).await() }.getOrNull()?.exists() == true
        val dirCached = runCatching { dirRef.get(Source.CACHE).await() }.getOrNull()?.exists() == true
        if (userCached && dirCached) return

        val (userExists, dirExists) = coroutineScope {
            val uDef = async {
                userCached || (FirestoreProvider.getDocumentServerFirst(userRef, timeoutMs = 2_500L)?.exists() == true)
            }
            val dDef = async {
                dirCached || (FirestoreProvider.getDocumentServerFirst(dirRef, timeoutMs = 2_500L)?.exists() == true)
            }
            uDef.await() to dDef.await()
        }
        if (!userExists || !dirExists) {
            val currentUser = auth.currentUser
                ?: throw IllegalStateException("يجب تسجيل الدخول بحساب Google أولاً.")
            ensureUserProfileSynced(currentUser).getOrThrow()
        }
    }

    suspend fun checkUsernameAvailability(rawUsername: String): UsernameAvailability {
        val validation = UsernamePolicy.validate(rawUsername)
        if (validation is UsernameValidationResult.Invalid) {
            return UsernameAvailability.Invalid(validation.message)
        }
        val valid = validation as UsernameValidationResult.Valid
        return try {
            val uid = auth.currentUser?.uid
                ?: return UsernameAvailability.Error("يجب تسجيل الدخول بحساب Google أولاً.")
            val snap = db.collection("usernames").document(valid.normalizedUsername)
                .get(Source.SERVER)
                .await()
            when {
                !snap.exists() -> UsernameAvailability.Available(valid.username, valid.normalizedUsername)
                snap.getString("uid") == uid -> UsernameAvailability.OwnCurrent(valid.username, valid.normalizedUsername)
                else -> UsernameAvailability.Taken(valid.normalizedUsername)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.GET, "usernames/${valid.normalizedUsername}")
            UsernameAvailability.Error("تعذر التحقق من توفر اسم المستخدم. تحقق من اتصالك.")
        }
    }

    suspend fun reserveOrUpdateUsername(
        rawUsername: String,
        displayName: String? = null,
        about: String? = null,
        photoBase64: String? = null,
        clearPhoto: Boolean = false,
        email: String? = null,
    ): Result<String> {
        val validation = UsernamePolicy.validate(rawUsername)
        if (validation is UsernameValidationResult.Invalid) {
            return Result.failure(IllegalArgumentException(validation.message))
        }
        val valid = validation as UsernameValidationResult.Valid
        val cleanDisplayName = displayName?.trim()?.take(60)
        if (displayName != null && cleanDisplayName.isNullOrEmpty()) {
            return Result.failure(IllegalArgumentException("الاسم لا يمكن أن يكون فارغاً"))
        }
        val cleanAbout = about?.trim()?.take(140)
        val cleanEmail: String? = if (email != null) {
            val emailError = EmailPolicy.validate(email)
            if (emailError != null) {
                return Result.failure(IllegalArgumentException(emailError))
            }
            EmailPolicy.normalize(email)
        } else {
            null
        }

        return try {
            val user = auth.currentUser
                ?: return Result.failure(IllegalStateException("يجب تسجيل الدخول بحساب Google أولاً."))
            val uid = user.uid
            val userRef = db.collection("users").document(uid)
            val dirRef = db.collection("directory").document(uid)
            val targetUsernameRef = db.collection("usernames").document(valid.normalizedUsername)

            var previousOwnedAvatarPathForCleanup: String? = null
            db.runTransaction { transaction ->
                val userSnap = transaction.get(userRef)
                val dirSnap = transaction.get(dirRef)
                val targetUsernameSnap = transaction.get(targetUsernameRef)
                if ((clearPhoto || !photoBase64.isNullOrBlank()) && userSnap.exists()) {
                    previousOwnedAvatarPathForCleanup = AuthRepository.extractOwnedAvatarStoragePath(
                        photoUrl = userSnap.getString("photoUrl"),
                        uid = uid,
                    )
                }

                val previousNormalized = userSnap.getString("normalizedUsername")
                    ?.takeIf { it.isNotBlank() }
                    ?: userSnap.getString("username")?.lowercase()?.takeIf { it.isNotBlank() }

                val oldUsernameRef = if (!previousNormalized.isNullOrBlank() && previousNormalized != valid.normalizedUsername) {
                    db.collection("usernames").document(previousNormalized)
                } else {
                    null
                }
                val oldUsernameSnap = oldUsernameRef?.let { transaction.get(it) }

                if (targetUsernameSnap.exists()) {
                    val ownerUid = targetUsernameSnap.getString("uid")
                    if (ownerUid != uid) {
                        throw IllegalStateException("اسم المستخدم @${valid.normalizedUsername} محجوز بالفعل، اختر معرّفاً آخر")
                    }
                } else {
                    transaction.set(
                        targetUsernameRef,
                        mapOf(
                            "uid" to uid,
                            "username" to valid.username,
                            "normalizedUsername" to valid.normalizedUsername,
                            "createdAt" to FieldValue.serverTimestamp(),
                        )
                    )
                }
                if (oldUsernameRef != null && oldUsernameSnap != null && oldUsernameSnap.exists() && oldUsernameSnap.getString("uid") == uid) {
                    transaction.delete(oldUsernameRef)
                }

                val effectiveName = cleanDisplayName
                    ?: userSnap.getString("displayName")?.takeIf { it.isNotBlank() }
                    ?: user.displayName?.trim()?.takeIf { it.isNotBlank() }
                    ?: "مستخدم وصال"
                val safeEffectiveName = effectiveName.take(60)
                val effectiveAbout = cleanAbout
                    ?: userSnap.getString("about")
                    ?: "متاح على وصال"
                val showOnline = userSnap.getString("lastSeenPrivacy") != "NOBODY"
                val showPhoto = userSnap.getString("profilePhotoPrivacy") != "NOBODY"
                val colorIdx = (abs(uid.hashCode()) % 16).toLong()
                val safeEmail = cleanEmail ?: userSnap.getString("email")?.trim()?.takeIf { it.isNotBlank() }?.take(254)
                    ?: user.email?.trim()?.take(254)
                val safePhotoUrl = user.photoUrl?.toString()?.take(500)

                if (userSnap.exists()) {
                    val userUpdates = mutableMapOf<String, Any>(
                        "username" to valid.username,
                        "normalizedUsername" to valid.normalizedUsername,
                        "updatedAt" to FieldValue.serverTimestamp(),
                    )
                    if (cleanDisplayName != null) userUpdates["displayName"] = safeEffectiveName
                    if (cleanAbout != null) userUpdates["about"] = effectiveAbout
                    if (cleanEmail != null) userUpdates["email"] = cleanEmail
                    if (clearPhoto) {
                        userUpdates["photoBase64"] = ""
                        userUpdates["photoUrl"] = ""
                    } else if (!photoBase64.isNullOrBlank()) {
                        userUpdates["photoBase64"] = photoBase64.take(180_000)
                        userUpdates["photoUrl"] = ""
                    }
                    transaction.update(userRef, userUpdates)
                } else {
                    val effectiveNewPhotoUrl = if (clearPhoto || !photoBase64.isNullOrBlank()) null else safePhotoUrl
                    val newUserPayload = mutableMapOf<String, Any?>(
                        "uid" to uid,
                        "displayName" to safeEffectiveName,
                        "username" to valid.username,
                        "normalizedUsername" to valid.normalizedUsername,
                        "email" to safeEmail,
                        "about" to effectiveAbout,
                        "photoUrl" to effectiveNewPhotoUrl,
                        "photoBase64" to if (!clearPhoto && !photoBase64.isNullOrBlank()) photoBase64.take(180_000) else null,
                        "pinnedChatIds" to emptyList<String>(),
                        "archivedChatIds" to emptyList<String>(),
                        "mutedChatIds" to emptyList<String>(),
                        "blockedUserIds" to emptyList<String>(),
                        "savedContactIds" to emptyList<String>(),
                        "recentDiscoveredIds" to emptyList<String>(),
                        "mutedStoryAuthorIds" to emptyList<String>(),
                        "customFolders" to emptyList<String>(),
                        "lastSeenPrivacy" to "EVERYONE",
                        "profilePhotoPrivacy" to "EVERYONE",
                        "storyPrivacyDefault" to "CONTACTS",
                        "storyExcludedIds" to emptyList<String>(),
                        "readReceiptsEnabled" to true,
                        "wallpaperPreset" to "AURORA_LAVENDER",
                        "onlineStatus" to "ONLINE",
                        "lastSeen" to FieldValue.serverTimestamp(),
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp(),
                    ).filterValues { it != null }
                    transaction.set(userRef, newUserPayload)
                }

                if (dirSnap.exists()) {
                    val dirUpdates = mutableMapOf<String, Any>(
                        "username" to valid.username,
                        "normalizedUsername" to valid.normalizedUsername,
                        "searchUsername" to valid.normalizedUsername,
                        "updatedAt" to FieldValue.serverTimestamp(),
                    )
                    if (cleanDisplayName != null) {
                        dirUpdates["displayName"] = safeEffectiveName
                        dirUpdates["searchName"] = safeEffectiveName.lowercase().take(60)
                    }
                    if (cleanAbout != null) dirUpdates["about"] = effectiveAbout
                    if (clearPhoto || !showPhoto) {
                        dirUpdates["photoBase64"] = ""
                        dirUpdates["photoUrl"] = ""
                    } else if (!photoBase64.isNullOrBlank()) {
                        dirUpdates["photoBase64"] = photoBase64.take(180_000)
                        dirUpdates["photoUrl"] = ""
                    }
                    dirUpdates["showPhoto"] = showPhoto
                    transaction.update(dirRef, dirUpdates)
                } else {
                    val effectiveNewPhotoUrl = if (clearPhoto || !photoBase64.isNullOrBlank()) null else safePhotoUrl
                    val newDirPayload = mutableMapOf<String, Any?>(
                        "uid" to uid,
                        "displayName" to safeEffectiveName,
                        "searchName" to safeEffectiveName.lowercase().take(60),
                        "username" to valid.username,
                        "normalizedUsername" to valid.normalizedUsername,
                        "searchUsername" to valid.normalizedUsername,
                        "about" to effectiveAbout,
                        "avatarColorIndex" to colorIdx,
                        "photoUrl" to if (showPhoto) effectiveNewPhotoUrl else null,
                        "photoBase64" to if (showPhoto && !clearPhoto && !photoBase64.isNullOrBlank()) photoBase64.take(180_000) else null,
                        "online" to showOnline,
                        "discoverable" to true,
                        "showOnlineStatus" to showOnline,
                        "showPhoto" to showPhoto,
                        "lastSeenAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp(),
                    ).filterValues { it != null }
                    transaction.set(dirRef, newDirPayload)
                }
            }.await()

            previousOwnedAvatarPathForCleanup?.let { stalePath ->
                withContext(NonCancellable) {
                    runCatching { storageRepository.deleteObject(stalePath) }
                }
            }
            Result.success(valid.username)
        } catch (e: CancellationException) {
            throw e
        } catch (e: IllegalStateException) {
            Result.failure(e)
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, "usernames/${valid.normalizedUsername}")
            Result.failure(e)
        }
    }

    suspend fun updateProfile(
        displayName: String,
        about: String,
        username: String = "",
        photoBase64: String? = null,
        clearPhoto: Boolean = false,
        email: String? = null,
    ): Result<Unit> {
        val cleanName = displayName.trim().take(60)
        val cleanAbout = about.trim().take(140)
        if (cleanName.isEmpty()) {
            return Result.failure(IllegalArgumentException("الاسم لا يمكن أن يكون فارغاً"))
        }
        val cleanEmail: String? = if (email != null) {
            val emailError = EmailPolicy.validate(email)
            if (emailError != null) {
                return Result.failure(IllegalArgumentException(emailError))
            }
            EmailPolicy.normalize(email)
        } else {
            null
        }
        val rawUsername = username.trim()
        if (rawUsername.isNotEmpty()) {
            return reserveOrUpdateUsername(
                rawUsername = rawUsername,
                displayName = cleanName,
                about = cleanAbout,
                photoBase64 = photoBase64,
                clearPhoto = clearPhoto,
                email = cleanEmail,
            ).map { }
        }
        return try {
            val uid = requireUserId()
            ensureProfileDocsReadyForUpdate(uid)
            val userRef = db.collection("users").document(uid)
            val dirRef = db.collection("directory").document(uid)
            val existingUserSnap = runCatching { userRef.get().await() }.getOrNull()
            val showPhoto = existingUserSnap?.getString("profilePhotoPrivacy") != "NOBODY"
            val previousOwnedAvatarPath = if (clearPhoto || !photoBase64.isNullOrBlank()) {
                val oldUrl = existingUserSnap?.getString("photoUrl")
                AuthRepository.extractOwnedAvatarStoragePath(oldUrl, uid)
            } else {
                null
            }

            val userUpdates = mutableMapOf<String, Any>(
                "displayName" to cleanName,
                "about" to cleanAbout,
                "updatedAt" to FieldValue.serverTimestamp(),
            )
            if (cleanEmail != null) {
                userUpdates["email"] = cleanEmail
            }
            if (clearPhoto) {
                userUpdates["photoBase64"] = ""
                userUpdates["photoUrl"] = ""
            } else if (!photoBase64.isNullOrBlank()) {
                userUpdates["photoBase64"] = photoBase64.take(180_000)
                userUpdates["photoUrl"] = ""
            }
            val dirUpdates = mutableMapOf<String, Any>(
                "displayName" to cleanName,
                "searchName" to cleanName.lowercase().take(60),
                "about" to cleanAbout,
                "showPhoto" to showPhoto,
                "updatedAt" to FieldValue.serverTimestamp(),
            )
            if (clearPhoto || !showPhoto) {
                dirUpdates["photoBase64"] = ""
                dirUpdates["photoUrl"] = ""
            } else if (!photoBase64.isNullOrBlank()) {
                dirUpdates["photoBase64"] = photoBase64.take(180_000)
                dirUpdates["photoUrl"] = ""
            }
            val batch = db.batch()
            batch.update(userRef, userUpdates)
            batch.update(dirRef, dirUpdates)
            batch.commit().await()
            previousOwnedAvatarPath?.let { stalePath ->
                withContext(NonCancellable) {
                    runCatching { storageRepository.deleteObject(stalePath) }
                }
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "users/${auth.currentUser?.uid}")
            Result.failure(e)
        }
    }

    suspend fun uploadAvatarToStorage(
        context: Context,
        imageUri: Uri,
        onProgress: (Float) -> Unit = {},
    ): Result<UploadedAvatarResult> {
        val uid = auth.currentUser?.uid
            ?: return Result.failure(IllegalStateException("يجب تسجيل الدخول بحساب Google أولاً."))
        val prepared = MediaCompressor.prepareAvatarForStorageUpload(context, imageUri)
            .getOrElse { return Result.failure(it) }

        val storagePath = "avatars/$uid/avatar_${System.currentTimeMillis()}.jpg"
        return try {
            onProgress(0.02f)
            val uploadResult = storageRepository.uploadFile(
                storagePath = storagePath,
                file = prepared.file,
                contentType = prepared.mimeType,
                operationId = "avatar_$uid",
                onProgress = { uploaded, total ->
                    if (total > 0L) {
                        onProgress((uploaded.toFloat() / total.toFloat()).coerceIn(0.02f, 0.98f))
                    }
                },
            ).getOrThrow()

            val downloadUrl = uploadResult.mediaUrl.trim()
            if (downloadUrl.isBlank()) {
                return Result.failure(IllegalStateException("تعذر الحصول على رابط الصورة المرفوعة"))
            }
            if (downloadUrl.length > 500) {
                return Result.failure(IllegalStateException("رابط الصورة يتجاوز الحد المسموح به"))
            }
            onProgress(1f)
            Result.success(
                UploadedAvatarResult(
                    downloadUrl = downloadUrl,
                    storagePath = uploadResult.storagePath,
                    previewBase64 = prepared.previewBase64,
                )
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e("AuthRepository", "Avatar upload to Supabase Storage failed at $storagePath", e)
            Result.failure(e)
        } finally {
            runCatching { prepared.file.delete() }
        }
    }

    suspend fun updateUserProfileWithStorageAvatar(
        displayName: String,
        about: String,
        presenceStatus: PresenceStatus,
        customStatusText: String = "",
        newAvatarUri: Uri? = null,
        context: Context? = null,
        clearAvatar: Boolean = false,
        onUploadProgress: (Float) -> Unit = {},
    ): Result<Unit> {
        val cleanName = displayName.trim().take(60)
        if (cleanName.isEmpty()) {
            return Result.failure(IllegalArgumentException("الاسم الظاهر لا يمكن أن يكون فارغاً"))
        }
        val cleanAbout = about.trim().take(140)
        val cleanCustomStatus = customStatusText.trim().take(60)

        val uploadedAvatar: UploadedAvatarResult? = if (newAvatarUri != null) {
            if (context == null) {
                return Result.failure(IllegalStateException("تعذر الوصول إلى سياق التطبيق لمعالجة الصورة"))
            }
            uploadAvatarToStorage(context, newAvatarUri, onUploadProgress)
                .getOrElse { return Result.failure(it) }
        } else {
            null
        }

        return try {
            val uid = requireUserId()
            ensureProfileDocsReadyForUpdate(uid)
            val userRef = db.collection("users").document(uid)
            val dirRef = db.collection("directory").document(uid)
            val shouldDeleteOldAvatar = clearAvatar || (uploadedAvatar != null && !uploadedAvatar.isInlineFallback)
            val existingUserSnap = runCatching { userRef.get().await() }.getOrNull()
            val showPhoto = existingUserSnap?.getString("profilePhotoPrivacy") != "NOBODY"
            val previousOwnedAvatarPath = if (shouldDeleteOldAvatar) {
                val oldPhotoUrl = existingUserSnap?.getString("photoUrl")
                    ?: runCatching { dirRef.get().await().getString("photoUrl") }.getOrNull()
                AuthRepository.extractOwnedAvatarStoragePath(oldPhotoUrl, uid)
            } else {
                null
            }

            val showOnline = presenceStatus.showsOnlineDot
            val userUpdates = mutableMapOf<String, Any>(
                "displayName" to cleanName,
                "about" to cleanAbout,
                "presenceStatus" to presenceStatus.name,
                "onlineStatus" to presenceStatus.name,
                "customStatusText" to cleanCustomStatus,
                "lastSeen" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp(),
            )
            val dirUpdates = mutableMapOf<String, Any>(
                "displayName" to cleanName,
                "searchName" to cleanName.lowercase().take(60),
                "about" to cleanAbout,
                "presenceStatus" to presenceStatus.name,
                "online" to showOnline,
                "customStatusText" to cleanCustomStatus,
                "showPhoto" to showPhoto,
                "lastSeenAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp(),
            )

            when {
                clearAvatar -> {
                    userUpdates["photoUrl"] = ""
                    userUpdates["photoBase64"] = ""
                    dirUpdates["photoUrl"] = ""
                    dirUpdates["photoBase64"] = ""
                }
                uploadedAvatar != null -> {
                    val previewB64 = uploadedAvatar.previewBase64?.take(180_000)
                    if (uploadedAvatar.isInlineFallback || uploadedAvatar.downloadUrl.isBlank()) {
                        userUpdates["photoUrl"] = ""
                        dirUpdates["photoUrl"] = ""
                    } else {
                        userUpdates["photoUrl"] = uploadedAvatar.downloadUrl.take(500)
                        dirUpdates["photoUrl"] = if (showPhoto) uploadedAvatar.downloadUrl.take(500) else ""
                    }
                    if (!previewB64.isNullOrBlank()) {
                        userUpdates["photoBase64"] = previewB64
                        dirUpdates["photoBase64"] = if (showPhoto) previewB64 else ""
                    } else if (!showPhoto) {
                        dirUpdates["photoBase64"] = ""
                    }
                }
                !showPhoto -> {
                    dirUpdates["photoUrl"] = ""
                    dirUpdates["photoBase64"] = ""
                }
            }

            val batch = db.batch()
            batch.update(userRef, userUpdates)
            batch.update(dirRef, dirUpdates)
            batch.commit().await()
            if (previousOwnedAvatarPath != null &&
                (clearAvatar || previousOwnedAvatarPath != uploadedAvatar?.storagePath)
            ) {
                withContext(NonCancellable) {
                    runCatching { storageRepository.deleteObject(previousOwnedAvatarPath) }
                }
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            if (uploadedAvatar != null && !uploadedAvatar.isInlineFallback && uploadedAvatar.storagePath.isNotBlank()) {
                withContext(NonCancellable) {
                    runCatching { storageRepository.deleteObject(uploadedAvatar.storagePath) }
                }
            }
            throw e
        } catch (e: Exception) {
            if (uploadedAvatar != null && !uploadedAvatar.isInlineFallback && uploadedAvatar.storagePath.isNotBlank()) {
                withContext(NonCancellable) {
                    runCatching { storageRepository.deleteObject(uploadedAvatar.storagePath) }
                }
            }
            handleFirestoreError(e, OperationType.UPDATE, "users/${auth.currentUser?.uid}")
            Result.failure(e)
        }
    }

    suspend fun saveEmail(rawEmail: String): Result<String> {
        val emailError = EmailPolicy.validate(rawEmail)
        if (emailError != null) {
            return Result.failure(IllegalArgumentException(emailError))
        }
        val cleanEmail = EmailPolicy.normalize(rawEmail)
        return try {
            val uid = requireUserId()
            ensureProfileDocsReadyForUpdate(uid)
            db.collection("users").document(uid).update(
                mapOf(
                    "email" to cleanEmail,
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
            ).await()
            Result.success(cleanEmail)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "users/${auth.currentUser?.uid}")
            Result.failure(e)
        }
    }

    suspend fun updatePrivacySettings(
        lastSeenPrivacy: VisibilityLevel,
        profilePhotoPrivacy: VisibilityLevel,
        storyPrivacyDefault: StoryPrivacy,
        readReceiptsEnabled: Boolean,
    ): Result<Unit> {
        return try {
            val uid = requireUserId()
            ensureProfileDocsReadyForUpdate(uid)
            val showOnline = lastSeenPrivacy != VisibilityLevel.NOBODY
            val showPhoto = profilePhotoPrivacy != VisibilityLevel.NOBODY
            val userRef = db.collection("users").document(uid)
            val existingUserSnap = if (showPhoto) runCatching { userRef.get().await() }.getOrNull() else null
            val dirUpdates = mutableMapOf<String, Any>(
                "online" to showOnline,
                "showOnlineStatus" to showOnline,
                "showPhoto" to showPhoto,
                "updatedAt" to FieldValue.serverTimestamp(),
            )
            if (!showPhoto) {
                dirUpdates["photoUrl"] = ""
                dirUpdates["photoBase64"] = ""
            } else if (existingUserSnap != null) {
                existingUserSnap.getString("photoUrl")?.takeIf { it.isNotBlank() }?.let {
                    dirUpdates["photoUrl"] = it.take(500)
                }
                existingUserSnap.getString("photoBase64")?.takeIf { it.isNotBlank() }?.let {
                    dirUpdates["photoBase64"] = it.take(180_000)
                }
            }
            val batch = db.batch()
            batch.update(
                userRef,
                mapOf(
                    "lastSeenPrivacy" to lastSeenPrivacy.name,
                    "profilePhotoPrivacy" to profilePhotoPrivacy.name,
                    "storyPrivacyDefault" to storyPrivacyDefault.name,
                    "readReceiptsEnabled" to readReceiptsEnabled,
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
            )
            batch.update(
                db.collection("directory").document(uid),
                dirUpdates,
            )
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "users/${auth.currentUser?.uid}")
            Result.failure(e)
        }
    }

    suspend fun saveCustomFolders(folders: List<CustomFolder>): Result<Unit> {
        return try {
            val uid = requireUserId()
            ensureProfileDocsReadyForUpdate(uid)
            db.collection("users").document(uid).update(
                mapOf(
                    "customFolders" to folders.take(20).map { it.encode() },
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "users/${auth.currentUser?.uid}")
            Result.failure(e)
        }
    }

    suspend fun updateChatPreferenceList(
        fieldName: String,
        targetId: String,
        currentList: List<String>,
    ): Result<Boolean> {
        if (targetId.isBlank()) return Result.success(false)
        val maxItems = when (fieldName) {
            "savedContactIds" -> 500
            "recentDiscoveredIds" -> 50
            else -> 100
        }
        return try {
            val uid = requireUserId()
            ensureProfileDocsReadyForUpdate(uid)
            val userRef = db.collection("users").document(uid)
            val added = db.runTransaction { transaction ->
                val snap = transaction.get(userRef)
                val liveList = (snap.get(fieldName) as? List<*>)
                    ?.mapNotNull { it as? String }
                    ?: currentList
                val exists = targetId in liveList
                val nextList = if (exists) {
                    liveList.filterNot { it == targetId }
                } else {
                    (liveList + targetId).distinct().take(maxItems)
                }
                transaction.update(
                    userRef,
                    mapOf(
                        fieldName to nextList,
                        "updatedAt" to FieldValue.serverTimestamp(),
                    )
                )
                !exists
            }.await()
            Result.success(added)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "users/${auth.currentUser?.uid}")
            Result.failure(e)
        }
    }

    suspend fun setCloudWallpaperPreset(presetName: String): Result<Unit> {
        return try {
            val uid = requireUserId()
            db.collection("users").document(uid).update(
                mapOf(
                    "wallpaperPreset" to presetName.take(32),
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "users/${auth.currentUser?.uid}")
            Result.failure(e)
        }
    }

    suspend fun syncFcmToken(
        tokenOverride: String? = null,
        expectedUid: String? = null,
        propagateFailures: Boolean = false,
        sessionId: String? = null,
        languageTag: String? = null,
    ): Result<Unit> {
        val uid = auth.currentUser?.uid ?: return Result.success(Unit)
        val cleanExpectedUid = expectedUid?.trim()?.takeIf { it.isNotEmpty() }
        if (cleanExpectedUid != null && uid != cleanExpectedUid) {
            return Result.success(Unit)
        }
        val cleanSessionId = sessionId?.trim()?.takeIf { it.isNotEmpty() }
        val normalizedLang = if (languageTag?.trim()?.lowercase()?.startsWith("ar") == true) "ar" else "en"
        return try {
            val token = tokenOverride?.takeIf { it.isNotBlank() }
                ?: withTimeoutOrNull(2_000L) { FirebaseMessaging.getInstance().token.await() }.orEmpty()
            if (token.isNotBlank()) {
                val safeToken = token.take(512)
                val writeOutcome = withTimeoutOrNull(3_000L) {
                    if (auth.currentUser?.uid != uid || (cleanExpectedUid != null && auth.currentUser?.uid != cleanExpectedUid)) {
                        return@withTimeoutOrNull false
                    }
                    ensureProfileDocsReadyForUpdate(uid)
                    if (auth.currentUser?.uid != uid || (cleanExpectedUid != null && auth.currentUser?.uid != cleanExpectedUid)) {
                        return@withTimeoutOrNull false
                    }
                    // Write legacy single-token field for backwards compatibility with deployed functions.
                    db.collection("users").document(uid).update(
                        mapOf(
                            "fcmToken" to safeToken,
                            "updatedAt" to FieldValue.serverTimestamp(),
                        )
                    ).await()
                    // Also record token & locale per device session for multi-device fan-out.
                    // Non-fatal so older deployed firestore.rules without session fcmToken/language do not fail sync.
                    if (cleanSessionId != null) {
                        runCatching {
                            db.collection("users").document(uid)
                                .collection("sessions").document(cleanSessionId)
                                .update(
                                    mapOf(
                                        "fcmToken" to safeToken,
                                        "language" to normalizedLang,
                                        "lastActiveAt" to FieldValue.serverTimestamp(),
                                    )
                                ).await()
                        }
                    }
                    true
                }
                if (writeOutcome == null && propagateFailures) {
                    return Result.failure(java.io.IOException("Timed out syncing push notification token"))
                }
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (propagateFailures) Result.failure(e) else Result.success(Unit)
        }
    }

    suspend fun updatePresenceStatus(
        status: PresenceStatus,
        customText: String,
    ): Result<Unit> {
        val cleanText = customText.trim().take(60)
        return try {
            val uid = requireUserId()
            ensureProfileDocsReadyForUpdate(uid)
            val showOnline = status.showsOnlineDot
            db.collection("users").document(uid).update(
                mapOf(
                    "onlineStatus" to status.name,
                    "presenceStatus" to status.name,
                    "customStatusText" to cleanText,
                    "lastSeen" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
            ).await()
            db.collection("directory").document(uid).update(
                mapOf(
                    "online" to showOnline,
                    "presenceStatus" to status.name,
                    "customStatusText" to cleanText,
                    "lastSeenAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "users/${auth.currentUser?.uid}")
            Result.failure(e)
        }
    }

    internal fun normalizeProfileLinksForSave(
        inputLinks: List<String>,
        existingLinks: List<String> = emptyList(),
    ): Result<List<String>> {
        val existingHttpNormalized = existingLinks
            .map { it.trim() }
            .filter { it.startsWith("http://", ignoreCase = true) }
            .map { it.lowercase() }
            .toSet()

        val result = mutableListOf<String>()
        for (rawInput in inputLinks) {
            val raw = rawInput.trim()
            if (raw.isEmpty()) continue
            val normalized = when {
                raw.startsWith("https://", ignoreCase = true) -> raw
                raw.startsWith("http://", ignoreCase = true) -> {
                    if (raw.lowercase() in existingHttpNormalized) {
                        raw
                    } else {
                        return Result.failure(
                            IllegalArgumentException("يجب أن تستخدم الروابط الجديدة بروتوكول https:// الآمن")
                        )
                    }
                }
                Regex("^[a-zA-Z][a-zA-Z0-9+.-]*:").containsMatchIn(raw) -> {
                    return Result.failure(IllegalArgumentException("الرابط غير صالح؛ استخدم رابط https://"))
                }
                else -> "https://$raw"
            }
            if (normalized !in result) {
                result.add(normalized)
                if (result.size >= 3) break
            }
        }
        return Result.success(result)
    }

    suspend fun updateAdvancedProfile(
        profileTheme: String,
        profileCoverBase64: String? = null,
        clearCover: Boolean = false,
        profileLinks: List<String> = emptyList(),
        profileBadge: String = "NONE",
        avatarFrame: String = "CLASSIC",
    ): Result<Unit> {
        val cleanTheme = profileTheme.trim().ifBlank { "DEFAULT" }.take(40)
        val cleanBadge = ProfileBadgePreset.fromRaw(profileBadge).name
        val cleanFrame = AvatarFramePreset.fromRaw(avatarFrame).name
        return try {
            val uid = requireUserId()
            ensureProfileDocsReadyForUpdate(uid)
            val existingLinks = db.collection("users").document(uid).get().await()
                .get("profileLinks")
                .let { raw -> (raw as? List<*>)?.mapNotNull { it as? String } ?: emptyList() }
            val cleanLinks = normalizeProfileLinksForSave(
                inputLinks = profileLinks,
                existingLinks = existingLinks,
            ).getOrElse { err ->
                return Result.failure(err)
            }
            val userUpdates = mutableMapOf<String, Any>(
                "profileTheme" to cleanTheme,
                "profileBadge" to cleanBadge,
                "avatarFrame" to cleanFrame,
                "profileLinks" to cleanLinks,
                "updatedAt" to FieldValue.serverTimestamp(),
            )
            val dirUpdates = mutableMapOf<String, Any>(
                "profileTheme" to cleanTheme,
                "profileBadge" to cleanBadge,
                "avatarFrame" to cleanFrame,
                "profileLinks" to cleanLinks,
                "updatedAt" to FieldValue.serverTimestamp(),
            )
            if (clearCover) {
                userUpdates["profileCoverBase64"] = ""
                dirUpdates["profileCoverBase64"] = ""
            } else if (!profileCoverBase64.isNullOrBlank()) {
                val safeCover = profileCoverBase64.take(245_000)
                userUpdates["profileCoverBase64"] = safeCover
                dirUpdates["profileCoverBase64"] = safeCover
            }
            val batch = db.batch()
            batch.update(db.collection("users").document(uid), userUpdates)
            batch.update(db.collection("directory").document(uid), dirUpdates)
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "users/${auth.currentUser?.uid}")
            Result.failure(e)
        }
    }

    suspend fun updateOnlinePresence(online: Boolean): Result<Unit> {
        val uid = auth.currentUser?.uid ?: return Result.success(Unit)
        return try {
            withTimeoutOrNull(1_500L) {
                val batch = db.batch()
                batch.update(
                    db.collection("directory").document(uid),
                    mapOf(
                        "online" to online,
                        "lastSeenAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp(),
                    )
                )
                batch.update(
                    db.collection("users").document(uid),
                    mapOf(
                        "onlineStatus" to if (online) "ONLINE" else "OFFLINE",
                        "lastSeen" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp(),
                    )
                )
                batch.commit().await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!FirestoreProvider.isOfflineOrTransient(e)) {
                handleFirestoreError(e, OperationType.UPDATE, "directory/$uid")
            }
            Result.failure(e)
        }
    }
}
