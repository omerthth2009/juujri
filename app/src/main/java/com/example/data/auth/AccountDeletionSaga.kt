package com.example.data.auth

import android.content.Context
import android.content.SharedPreferences

enum class AccountDeletionStage {
    IDLE,
    PRECHECK_REAUTH,
    CLEAN_AVATAR_STORAGE,
    CLEAN_STATUSES,
    CLEAN_BACKUPS,
    CLEAN_SUBCOLLECTIONS,
    RELEASE_USERNAME,
    DELETE_PROFILE_AND_DIRECTORY,
    DELETE_AUTH_USER,
    COMPLETED;

    companion object {
        val REQUIRED_BEFORE_AUTH_DELETE: Set<AccountDeletionStage> = setOf(
            PRECHECK_REAUTH,
            CLEAN_AVATAR_STORAGE,
            CLEAN_STATUSES,
            CLEAN_BACKUPS,
            CLEAN_SUBCOLLECTIONS,
            RELEASE_USERNAME,
            DELETE_PROFILE_AND_DIRECTORY,
        )

        fun fromNameOrNull(raw: String?): AccountDeletionStage? =
            entries.firstOrNull { it.name == raw }
    }
}

data class AccountDeletionSagaState(
    val uid: String,
    val completedStages: Set<AccountDeletionStage> = emptySet(),
    val cachedNormalizedUsername: String? = null,
    val cachedAvatarStoragePath: String? = null,
    val pendingReauth: Boolean = false,
    val lastFailedStage: AccountDeletionStage? = null,
    val lastErrorMessage: String? = null,
    val updatedAtMillis: Long = 0L,
) {
    fun hasCompletedAllCleanupBeforeAuthDelete(): Boolean =
        completedStages.containsAll(AccountDeletionStage.REQUIRED_BEFORE_AUTH_DELETE)
}

interface AccountDeletionSagaStore {
    fun load(uid: String): AccountDeletionSagaState
    fun save(state: AccountDeletionSagaState)
    fun clear(uid: String)
}

class InMemoryAccountDeletionSagaStore : AccountDeletionSagaStore {
    private val states = LinkedHashMap<String, AccountDeletionSagaState>()

    @Synchronized
    override fun load(uid: String): AccountDeletionSagaState =
        states[uid] ?: AccountDeletionSagaState(uid = uid)

    @Synchronized
    override fun save(state: AccountDeletionSagaState) {
        if (state.uid.isBlank()) return
        states[state.uid] = state
    }

    @Synchronized
    override fun clear(uid: String) {
        states.remove(uid)
    }
}

class SharedPrefsAccountDeletionSagaStore(context: Context) : AccountDeletionSagaStore {
    private val prefs: SharedPreferences = context.applicationContext.getSharedPreferences(
        PREFS_NAME,
        Context.MODE_PRIVATE,
    )

    @Synchronized
    override fun load(uid: String): AccountDeletionSagaState {
        val cleanUid = uid.trim()
        if (cleanUid.isEmpty()) return AccountDeletionSagaState(uid = "")
        val prefix = keyPrefix(cleanUid)
        val rawStages = prefs.getStringSet("${prefix}stages", emptySet()).orEmpty()
        val parsedStages = rawStages.mapNotNullTo(LinkedHashSet()) { AccountDeletionStage.fromNameOrNull(it) }
        return AccountDeletionSagaState(
            uid = cleanUid,
            completedStages = parsedStages,
            cachedNormalizedUsername = prefs.getString("${prefix}username", null)?.takeIf { it.isNotBlank() },
            cachedAvatarStoragePath = prefs.getString("${prefix}avatar", null)?.takeIf { it.isNotBlank() },
            pendingReauth = prefs.getBoolean("${prefix}pending_reauth", false),
            lastFailedStage = AccountDeletionStage.fromNameOrNull(prefs.getString("${prefix}failed_stage", null)),
            lastErrorMessage = prefs.getString("${prefix}last_error", null)?.takeIf { it.isNotBlank() },
            updatedAtMillis = prefs.getLong("${prefix}updated_at", 0L),
        )
    }

    @Synchronized
    override fun save(state: AccountDeletionSagaState) {
        val cleanUid = state.uid.trim()
        if (cleanUid.isEmpty()) return
        val prefix = keyPrefix(cleanUid)
        prefs.edit()
            .putStringSet("${prefix}stages", state.completedStages.map { it.name }.toSet())
            .apply {
                if (state.cachedNormalizedUsername.isNullOrBlank()) {
                    remove("${prefix}username")
                } else {
                    putString("${prefix}username", state.cachedNormalizedUsername)
                }
                if (state.cachedAvatarStoragePath.isNullOrBlank()) {
                    remove("${prefix}avatar")
                } else {
                    putString("${prefix}avatar", state.cachedAvatarStoragePath)
                }
                if (state.lastFailedStage == null) {
                    remove("${prefix}failed_stage")
                } else {
                    putString("${prefix}failed_stage", state.lastFailedStage.name)
                }
                if (state.lastErrorMessage.isNullOrBlank()) {
                    remove("${prefix}last_error")
                } else {
                    putString("${prefix}last_error", state.lastErrorMessage)
                }
            }
            .putBoolean("${prefix}pending_reauth", state.pendingReauth)
            .putLong("${prefix}updated_at", state.updatedAtMillis)
            .commit()
    }

    @Synchronized
    override fun clear(uid: String) {
        val cleanUid = uid.trim()
        if (cleanUid.isEmpty()) return
        val prefix = keyPrefix(cleanUid)
        prefs.edit()
            .remove("${prefix}stages")
            .remove("${prefix}username")
            .remove("${prefix}avatar")
            .remove("${prefix}pending_reauth")
            .remove("${prefix}failed_stage")
            .remove("${prefix}last_error")
            .remove("${prefix}updated_at")
            .commit()
    }

    private fun keyPrefix(uid: String): String {
        val safe = uid.replace(Regex("[^A-Za-z0-9_-]"), "_").take(128)
        return "saga_${safe}_"
    }

    companion object {
        private const val PREFS_NAME = "wesal_account_deletion_saga"
    }
}
