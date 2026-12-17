package com.example.data.firestore

import android.content.Context
import com.example.R
import com.google.firebase.firestore.DocumentReference
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.FirebaseFirestoreSettings
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.QuerySnapshot
import com.google.firebase.firestore.Source
import com.google.firebase.firestore.firestoreSettings
import com.google.firebase.firestore.persistentCacheSettings
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executor
import java.util.concurrent.ExecutorService
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.ThreadFactory
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

/**
 * Centralized Firestore provider that explicitly enables persistent local disk caching
 * across all repositories, workers, and services using the project's named database ID.
 */
object FirestoreProvider {
    const val PERSISTENT_CACHE_SIZE_BYTES: Long = 100L * 1024L * 1024L
    const val SNAPSHOT_EXECUTOR_CORE_POOL_SIZE: Int = 2
    const val SNAPSHOT_EXECUTOR_MAX_POOL_SIZE: Int = 4
    private const val SNAPSHOT_EXECUTOR_KEEP_ALIVE_SECONDS: Long = 30L

    private val configuredInstances = ConcurrentHashMap<String, FirebaseFirestore>()
    private val lock = Any()
    private val persistenceResetMutex = Mutex()
    private val snapshotThreadCounter = AtomicInteger(1)
    private val executorLock = Any()

    @Volatile
    private var recommendedCacheSizeBytes: Long = PERSISTENT_CACHE_SIZE_BYTES

    @Volatile
    private var managedSnapshotExecutor: ExecutorService = createBoundedSnapshotExecutor()

    @Volatile
    private var testSnapshotExecutorOverride: Executor? = null

    val snapshotExecutor: Executor
        get() = testSnapshotExecutorOverride ?: ensureActiveSnapshotExecutor()

    fun configureRecommendedCacheSize(bytes: Long) {
        recommendedCacheSizeBytes = bytes.coerceIn(32L * 1024L * 1024L, PERSISTENT_CACHE_SIZE_BYTES)
    }

    private fun createBoundedSnapshotExecutor(): ExecutorService {
        val threadFactory = ThreadFactory { runnable ->
            Thread(runnable, "wesal-fs-snap-${snapshotThreadCounter.getAndIncrement()}").apply {
                isDaemon = true
                priority = Thread.NORM_PRIORITY
            }
        }
        return ThreadPoolExecutor(
            SNAPSHOT_EXECUTOR_CORE_POOL_SIZE,
            SNAPSHOT_EXECUTOR_MAX_POOL_SIZE,
            SNAPSHOT_EXECUTOR_KEEP_ALIVE_SECONDS,
            TimeUnit.SECONDS,
            LinkedBlockingQueue(),
            threadFactory,
        ).apply {
            allowCoreThreadTimeOut(true)
        }
    }

    private fun ensureActiveSnapshotExecutor(): ExecutorService {
        val current = managedSnapshotExecutor
        if (!current.isShutdown && !current.isTerminated) return current
        return synchronized(executorLock) {
            val rechecked = managedSnapshotExecutor
            if (!rechecked.isShutdown && !rechecked.isTerminated) {
                rechecked
            } else {
                createBoundedSnapshotExecutor().also { managedSnapshotExecutor = it }
            }
        }
    }

    fun shutdownSnapshotExecutor() {
        synchronized(executorLock) {
            runCatching { managedSnapshotExecutor.shutdown() }
        }
    }

    @androidx.annotation.VisibleForTesting
    fun replaceSnapshotExecutorForTest(executor: Executor?) {
        testSnapshotExecutorOverride = executor
    }

    fun buildPersistentSettings(
        cacheSizeBytes: Long = PERSISTENT_CACHE_SIZE_BYTES,
    ): FirebaseFirestoreSettings = firestoreSettings {
        setLocalCacheSettings(
            persistentCacheSettings {
                setSizeBytes(cacheSizeBytes.coerceIn(32L * 1024L * 1024L, PERSISTENT_CACHE_SIZE_BYTES))
            }
        )
    }

    fun getInstance(context: Context): FirebaseFirestore {
        val databaseId = context.applicationContext.getString(R.string.firestore_database_id)
        return getInstance(databaseId)
    }

    fun getInstance(databaseId: String): FirebaseFirestore {
        configuredInstances[databaseId]?.let { return it }
        return synchronized(lock) {
            configuredInstances[databaseId]?.let { return@synchronized it }
            val instance = FirebaseFirestore.getInstance(databaseId)
            configurePersistence(instance)
            configuredInstances[databaseId] = instance
            instance
        }
    }

    fun configurePersistence(db: FirebaseFirestore): Boolean {
        return try {
            db.firestoreSettings = buildPersistentSettings(recommendedCacheSizeBytes)
            true
        } catch (_: IllegalStateException) {
            // Firestore was already started in this process; settings are immutable after first use.
            false
        }
    }

    suspend fun getReadyInstance(context: Context): FirebaseFirestore {
        val databaseId = context.applicationContext.getString(R.string.firestore_database_id)
        return getReadyInstance(databaseId)
    }

    suspend fun getReadyInstance(databaseId: String): FirebaseFirestore =
        persistenceResetMutex.withLock {
            getInstance(databaseId)
        }

    /**
     * Terminates all cached FirebaseFirestore instances and clears their persistent local disk
     * cache so signing out or switching Google accounts never leaks cached documents or pending
     * offline mutations across accounts.
     */
    suspend fun resetAndClearPersistence(context: Context) = persistenceResetMutex.withLock {
        val databaseId = runCatching {
            context.applicationContext.getString(R.string.firestore_database_id)
        }.getOrNull()
        val activeInstances = synchronized(lock) {
            val list = configuredInstances.values.toList()
            configuredInstances.clear()
            list
        }
        val targets = if (activeInstances.isNotEmpty()) {
            activeInstances
        } else if (!databaseId.isNullOrBlank()) {
            listOf(FirebaseFirestore.getInstance(databaseId))
        } else {
            emptyList()
        }
        for (fs in targets) {
            runCatching { fs.terminate().await() }
            runCatching { fs.clearPersistence().await() }
        }
    }

    /**
     * Authoritative server-first document fetch. Unlike [getDocumentWithCacheFallback], this
     * NEVER returns a non-existent snapshot from an empty local cache (which happens on fresh
     * installs or new devices), preventing returning users from being treated as new registrations.
     * On offline/timeout fallback, returns cached snapshot ONLY if `exists() == true`.
     */
    suspend fun getDocumentServerFirst(
        docRef: DocumentReference,
        timeoutMs: Long = 10_000L,
    ): DocumentSnapshot? {
        val serverSnap = try {
            withTimeoutOrNull(timeoutMs) {
                docRef.get(Source.SERVER).await()
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isOfflineOrTransient(e)) throw e
            null
        }
        if (serverSnap != null) return serverSnap
        val cached = try {
            docRef.get(Source.CACHE).await()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        }
        return cached?.takeIf { it.exists() }
    }

    suspend fun getDocumentWithCacheFallback(
        docRef: DocumentReference,
        timeoutMs: Long = 2_000L,
    ): DocumentSnapshot? {
        val serverOrDefault = try {
            withTimeoutOrNull(timeoutMs) {
                docRef.get(Source.DEFAULT).await()
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isOfflineOrTransient(e)) throw e
            null
        }
        if (serverOrDefault != null) return serverOrDefault
        return try {
            docRef.get(Source.CACHE).await()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        }
    }

    suspend fun getQueryWithCacheFallback(
        query: Query,
        timeoutMs: Long = 2_200L,
    ): QuerySnapshot? {
        val serverOrDefault = try {
            withTimeoutOrNull(timeoutMs) {
                query.get(Source.DEFAULT).await()
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isOfflineOrTransient(e)) throw e
            null
        }
        if (serverOrDefault != null) return serverOrDefault
        return try {
            query.get(Source.CACHE).await()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        }
    }

    fun isOfflineOrTransient(error: Throwable): Boolean {
        val fsErr = generateSequence(error) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .firstOrNull() ?: return false
        return fsErr.code == FirebaseFirestoreException.Code.UNAVAILABLE ||
            fsErr.code == FirebaseFirestoreException.Code.DEADLINE_EXCEEDED ||
            fsErr.code == FirebaseFirestoreException.Code.ABORTED ||
            fsErr.code == FirebaseFirestoreException.Code.CANCELLED
    }
}
