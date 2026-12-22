package com.example.data.repository.chat

import com.example.data.firestore.BoundedLruCache
import com.example.data.firestore.FirestoreProvider
import com.example.data.firestore.OperationType
import com.example.data.firestore.handleFirestoreError
import com.example.data.firestore.observeSnapshotsOnBackground
import com.example.data.model.DirectoryUser
import com.example.data.model.UsernameLookupState
import com.example.data.model.UsernamePolicy
import com.example.data.model.UsernameValidationResult
import com.example.lifecycle.ErrorDomain
import com.example.lifecycle.WesalCrashlytics
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Source
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.shareIn
import kotlinx.coroutines.tasks.await
import java.util.concurrent.atomic.AtomicReference

internal class ChatDirectoryDelegate(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth,
    private val repoCacheScope: CoroutineScope,
    private val requireUserId: () -> String,
    private val ensureCacheScopeForUid: (String) -> Unit,
    private val isActiveSessionUid: (String) -> Boolean,
) {
    private val cachedDirectoryByUid = BoundedLruCache<String, DirectoryUser>(maxEntries = 200)
    private val sharedDirectoryFlows = BoundedLruCache<String, SharedFlow<DirectoryUser?>>(maxEntries = 150)

    fun clearCaches() {
        cachedDirectoryByUid.clear()
        sharedDirectoryFlows.clear()
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    fun observeDirectoryUsersByIds(
        uidsFlow: Flow<Set<String>>,
        currentUid: String,
    ): Flow<Map<String, DirectoryUser>> {
        if (currentUid.isBlank()) return flowOf(emptyMap())
        return uidsFlow
            .map { ids -> ids.filter { it.isNotBlank() && it != currentUid }.distinct().take(60) }
            .distinctUntilChanged()
            .flatMapLatest { cleanIds ->
                if (cleanIds.isEmpty()) {
                    flowOf(emptyMap())
                } else {
                    val perUserFlows = cleanIds.map { peerUid ->
                        observeDirectoryUser(peerUid)
                            .map { user -> peerUid to user }
                            .catch { emit(peerUid to null) }
                    }
                    combine(perUserFlows) { pairs ->
                        buildMap {
                            pairs.forEach { (uid, user) ->
                                if (user != null) put(uid, user)
                            }
                        }
                    }
                }
            }
            .catch { emit(emptyMap()) }
    }

    fun observeDirectoryUsersByIdsList(
        uidsFlow: Flow<Set<String>>,
        currentUid: String,
    ): Flow<List<DirectoryUser>> = observeDirectoryUsersByIds(uidsFlow, currentUid)
        .map { map -> map.values.sortedBy { it.displayName } }

    fun observeDirectoryUser(targetUid: String): Flow<DirectoryUser?> = flow {
        val uid = requireUserId()
        if (targetUid.isBlank()) {
            emit(null)
            return@flow
        }
        ensureCacheScopeForUid(uid)
        cachedDirectoryByUid[targetUid]?.let { cached ->
            emit(cached)
        }
        val path = "directory/$targetUid"
        val flowKey = "$uid:$targetUid"
        val shared = sharedDirectoryFlows.getOrPut(flowKey) {
            val flowRef = AtomicReference<SharedFlow<DirectoryUser?>?>(null)
            db.collection("directory").document(targetUid)
                .observeSnapshotsOnBackground { snapshot ->
                    snapshot.toObject(
                        DirectoryUser::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                }
                .onEach { user ->
                    if (isActiveSessionUid(uid)) {
                        if (user != null) {
                            cachedDirectoryByUid[targetUid] = user
                        } else {
                            cachedDirectoryByUid.remove(targetUid)
                        }
                    }
                }
                .catch { error ->
                    if (error is CancellationException) throw error
                    // D-04: Evict dead/errored flow entry so future subscribers retry instead of
                    // replaying a stale null negative cache entry.
                    val self = flowRef.get()
                    if (self == null || sharedDirectoryFlows[flowKey] === self) {
                        sharedDirectoryFlows.remove(flowKey)
                    }
                    if (auth.currentUser?.uid == uid) {
                        handleFirestoreError(error, OperationType.GET, path)
                    }
                    emit(cachedDirectoryByUid[targetUid])
                }
                .shareIn(
                    scope = repoCacheScope,
                    started = SharingStarted.WhileSubscribed(stopTimeoutMillis = 10_000L, replayExpirationMillis = 0L),
                    replay = 1,
                )
                .also { flowRef.set(it) }
        }
        emitAll(shared)
    }.distinctUntilChanged()

    suspend fun getDirectoryUsersByIds(uids: List<String>): Map<String, DirectoryUser> {
        val cleanIds = uids.filter { it.isNotBlank() }.distinct().take(60)
        if (cleanIds.isEmpty()) return emptyMap()
        val result = LinkedHashMap<String, DirectoryUser>(cleanIds.size)
        val uncached = mutableListOf<String>()
        cleanIds.forEach { targetUid ->
            val cached = cachedDirectoryByUid[targetUid]
            if (cached != null) {
                result[targetUid] = cached
            } else {
                uncached += targetUid
            }
        }
        uncached.chunked(10).forEach { batch ->
            val resolved = coroutineScope {
                batch.map { targetUid ->
                    async {
                        try {
                            val snap = FirestoreProvider.getDocumentWithCacheFallback(
                                db.collection("directory").document(targetUid),
                                timeoutMs = 1_800L,
                            )
                            val user = snap?.toObject(
                                DirectoryUser::class.java,
                                DocumentSnapshot.ServerTimestampBehavior.ESTIMATE,
                            )
                            if (user != null) targetUid to user else null
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            WesalCrashlytics.logWarning(
                                domain = ErrorDomain.FIRESTORE,
                                stage = "directory_batch_get_failed",
                                message = "Failed fetching directory profile $targetUid",
                                throwable = e,
                            )
                            null
                        }
                    }
                }.awaitAll()
            }
            resolved.forEach { entry ->
                if (entry != null) {
                    cachedDirectoryByUid[entry.first] = entry.second
                    result[entry.first] = entry.second
                }
            }
        }
        return result
    }

    suspend fun findUserByUsername(rawQuery: String): UsernameLookupState {
        val validation = UsernamePolicy.validate(rawQuery)
        if (validation is UsernameValidationResult.Invalid) {
            return UsernameLookupState.InvalidFormat(validation.message)
        }
        val valid = validation as UsernameValidationResult.Valid
        return try {
            requireUserId()
            val mappingSnap = db.collection("usernames").document(valid.normalizedUsername).get(Source.SERVER).await()
            if (!mappingSnap.exists()) {
                return UsernameLookupState.NotFound(valid.normalizedUsername)
            }
            val targetUid = mappingSnap.getString("uid")?.takeIf { it.isNotBlank() }
                ?: return UsernameLookupState.NotFound(valid.normalizedUsername)

            val dirSnap = db.collection("directory").document(targetUid).get().await()
            val dirUser = dirSnap.toObject(
                DirectoryUser::class.java,
                DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
            ) ?: DirectoryUser(
                uid = targetUid,
                displayName = "@${mappingSnap.getString("username") ?: valid.username}",
                username = mappingSnap.getString("username") ?: valid.username,
                normalizedUsername = valid.normalizedUsername,
                discoverable = false,
            )

            UsernameLookupState.Found(user = dirUser, normalizedQuery = valid.normalizedUsername)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.GET, "usernames/${valid.normalizedUsername}")
            UsernameLookupState.Error(
                message = "تعذر البحث عن المستخدم. تحقق من اتصالك بالإنترنت ثم حاول مجدداً.",
                lastQuery = valid.normalizedUsername,
            )
        }
    }

    suspend fun searchDirectoryUsersByPrefix(rawQuery: String, limit: Long = 15L): List<DirectoryUser> {
        val result = findUserByUsername(rawQuery)
        return listOfNotNull((result as? UsernameLookupState.Found)?.user)
    }

    suspend fun searchUsersByUsernameQuery(rawQuery: String): UsernameLookupState {
        val trimmed = rawQuery.trim()
        if (trimmed.isEmpty()) return UsernameLookupState.Idle
        return findUserByUsername(trimmed)
    }
}
