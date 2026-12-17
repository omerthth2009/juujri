package com.example.data.firestore

import com.google.firebase.firestore.DocumentReference
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.MetadataChanges
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.QuerySnapshot
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.channels.trySendBlocking
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.shareIn
import java.util.Collections
import java.util.concurrent.Executor

/**
 * Observes a Firestore [Query] using an explicit bounded background [Executor] so both
 * SDK snapshot delivery and [transform] (reflection `toObjects`, sorting, filtering) run off
 * the Android main thread. Preserves listener cancellation, Firestore error propagation,
 * and [MetadataChanges] semantics.
 */
fun <T> Query.observeSnapshotsOnBackground(
    metadataChanges: MetadataChanges = MetadataChanges.EXCLUDE,
    executor: Executor = FirestoreProvider.snapshotExecutor,
    transform: (QuerySnapshot) -> T,
): Flow<T> = callbackFlow {
    val registration = addSnapshotListener(executor, metadataChanges) { snapshot, error ->
        if (error != null) {
            close(error)
            return@addSnapshotListener
        }
        if (snapshot != null) {
            try {
                val mapped = transform(snapshot)
                val sendResult = trySend(mapped)
                if (sendResult.isFailure && !isClosedForSend) {
                    runCatching { trySendBlocking(mapped) }
                }
            } catch (t: Throwable) {
                if (t is CancellationException) throw t
                close(t)
            }
        }
    }
    awaitClose { registration.remove() }
}

/**
 * Observes a Firestore [DocumentReference] using an explicit bounded background [Executor] so
 * both SDK snapshot delivery and [transform] (`toObject` deserialization, cache updates) run off
 * the Android main thread. Preserves listener cancellation, Firestore error propagation,
 * and [MetadataChanges] semantics.
 */
fun <T> DocumentReference.observeSnapshotsOnBackground(
    metadataChanges: MetadataChanges = MetadataChanges.EXCLUDE,
    executor: Executor = FirestoreProvider.snapshotExecutor,
    transform: (DocumentSnapshot) -> T,
): Flow<T> = callbackFlow {
    val registration = addSnapshotListener(executor, metadataChanges) { snapshot, error ->
        if (error != null) {
            close(error)
            return@addSnapshotListener
        }
        if (snapshot != null) {
            try {
                val mapped = transform(snapshot)
                val sendResult = trySend(mapped)
                if (sendResult.isFailure && !isClosedForSend) {
                    runCatching { trySendBlocking(mapped) }
                }
            } catch (t: Throwable) {
                if (t is CancellationException) throw t
                close(t)
            }
        }
    }
    awaitClose { registration.remove() }
}

/**
 * Shares a cold snapshot [Flow] across concurrent collectors while keeping at most one
 * active Firestore listener per key. Automatically tears down the upstream listener when no
 * collectors remain after [stopTimeoutMillis], and notifies [onErrorEvict] on non-cancellation
 * errors so the registry entry can be evicted and retried cleanly by future subscribers.
 */
internal fun <T> Flow<T>.shareWhileSubscribedResult(
    scope: CoroutineScope,
    stopTimeoutMillis: Long = 5_000L,
    onErrorEvict: (Throwable) -> Unit = {},
): SharedFlow<Result<T>> = this
    .map { Result.success(it) }
    .catch { err ->
        if (err is CancellationException) throw err
        onErrorEvict(err)
        emit(Result.failure(err))
    }
    .shareIn(
        scope = scope,
        started = SharingStarted.WhileSubscribed(
            stopTimeoutMillis = stopTimeoutMillis,
            replayExpirationMillis = 0L,
        ),
        replay = 1,
    )

internal fun <T> SharedFlow<Result<T>>.unwrapResultFlow(): Flow<T> = flow {
    collect { result ->
        emit(result.getOrThrow())
    }
}

/**
 * Thread-safe bounded LRU map to prevent unbounded session memory growth on caches and
 * per-peer shared flow registries.
 */
internal class BoundedLruCache<K, V>(private val maxEntries: Int) {
    private val map: MutableMap<K, V> = Collections.synchronizedMap(
        object : LinkedHashMap<K, V>(maxEntries.coerceAtMost(64), 0.75f, true) {
            override fun removeEldestEntry(eldest: MutableMap.MutableEntry<K, V>?): Boolean {
                return size > maxEntries
            }
        }
    )

    operator fun get(key: K): V? = synchronized(map) { map[key] }

    operator fun set(key: K, value: V) {
        synchronized(map) { map[key] = value }
    }

    fun getOrPut(key: K, create: () -> V): V = synchronized(map) {
        map[key] ?: create().also { created -> map[key] = created }
    }

    fun remove(key: K): V? = synchronized(map) { map.remove(key) }

    fun clear() {
        synchronized(map) { map.clear() }
    }
}
