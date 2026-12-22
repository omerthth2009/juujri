package com.example.lifecycle

import android.app.Activity
import android.app.Application
import android.content.res.Configuration
import android.os.Bundle
import android.util.Log
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

data class LifecycleTransitionRecord(
    val timestampMs: Long,
    val activityName: String,
    val state: String,
    val detail: String,
)

/**
 * Application-wide [Application.ActivityLifecycleCallbacks] listener that logs every
 * Activity lifecycle transition, configuration change, and composition/startup error
 * to Logcat while maintaining a bounded in-memory ring buffer for diagnostics.
 */
object WesalActivityLifecycleLogger : Application.ActivityLifecycleCallbacks {

    const val TAG = "WesalLifecycle"
    private const val MAX_HISTORY = 64

    private val lock = Any()
    private val history = ArrayDeque<LifecycleTransitionRecord>(MAX_HISTORY)
    private val uncaughtHandlerInstalled = AtomicBoolean(false)
    private val startedCount = AtomicInteger(0)
    private val resumedCount = AtomicInteger(0)

    private val _isAppForegroundFlow = MutableStateFlow(false)
    val isAppForegroundFlow: StateFlow<Boolean> = _isAppForegroundFlow.asStateFlow()

    private val _isAppResumedFlow = MutableStateFlow(false)
    val isAppResumedFlow: StateFlow<Boolean> = _isAppResumedFlow.asStateFlow()

    fun isAppForeground(): Boolean = startedCount.get() > 0

    fun isAppResumed(): Boolean = resumedCount.get() > 0

    @Volatile
    var lastTransitionSummary: String = "NONE"
        private set

    fun recentTransitions(): List<LifecycleTransitionRecord> = synchronized(lock) {
        history.toList()
    }

    fun clearHistoryForTest() {
        synchronized(lock) {
            history.clear()
            lastTransitionSummary = "NONE"
            startedCount.set(0)
            resumedCount.set(0)
            _isAppForegroundFlow.value = false
            _isAppResumedFlow.value = false
        }
    }

    fun installUncaughtExceptionLogger() {
        if (!uncaughtHandlerInstalled.compareAndSet(false, true)) return
        val previousHandler = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            Log.e(
                TAG,
                "Uncaught exception on thread=${thread.name} lastLifecycle=$lastTransitionSummary",
                throwable,
            )
            WesalCrashlytics.recordFatalContext(thread.name, throwable)
            previousHandler?.uncaughtException(thread, throwable)
        }
    }

    override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) {
        record(
            activity = activity,
            state = "CREATED",
            detail = "restored=${savedInstanceState != null} ${formatConfig(activity.resources.configuration)}",
        )
    }

    override fun onActivityStarted(activity: Activity) {
        _isAppForegroundFlow.value = startedCount.incrementAndGet() > 0
        record(
            activity = activity,
            state = "STARTED",
            detail = formatConfig(activity.resources.configuration),
        )
    }

    override fun onActivityResumed(activity: Activity) {
        _isAppResumedFlow.value = resumedCount.incrementAndGet() > 0
        record(
            activity = activity,
            state = "RESUMED",
            detail = "inMultiWindow=${activity.isInMultiWindowModeCompat()} ${formatConfig(activity.resources.configuration)}",
        )
    }

    override fun onActivityPaused(activity: Activity) {
        val rem = resumedCount.decrementAndGet().coerceAtLeast(0)
        if (rem == 0) resumedCount.set(0)
        _isAppResumedFlow.value = rem > 0
        record(
            activity = activity,
            state = "PAUSED",
            detail = "changingConfigs=${activity.isChangingConfigurations} finishing=${activity.isFinishing}",
        )
    }

    override fun onActivityStopped(activity: Activity) {
        val rem = startedCount.decrementAndGet().coerceAtLeast(0)
        if (rem == 0) startedCount.set(0)
        _isAppForegroundFlow.value = rem > 0
        record(
            activity = activity,
            state = "STOPPED",
            detail = "changingConfigs=${activity.isChangingConfigurations} finishing=${activity.isFinishing}",
        )
    }

    override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) {
        record(
            activity = activity,
            state = "SAVE_INSTANCE_STATE",
            detail = "changingConfigs=${activity.isChangingConfigurations}",
        )
    }

    override fun onActivityDestroyed(activity: Activity) {
        record(
            activity = activity,
            state = "DESTROYED",
            detail = "changingConfigs=${activity.isChangingConfigurations} finishing=${activity.isFinishing}",
        )
    }

    fun logConfigurationChange(activity: Activity, newConfig: Configuration) {
        val label = "${activity.javaClass.simpleName}@${System.identityHashCode(activity)}"
        val detail = formatConfig(newConfig)
        recordRaw(
            activityName = label,
            state = "CONFIG_CHANGED",
            detail = detail,
        )
    }

    fun logApplicationConfigurationChange(newConfig: Configuration) {
        recordRaw(
            activityName = "WesalApplication",
            state = "APP_CONFIG_CHANGED",
            detail = formatConfig(newConfig),
        )
    }

    fun logCompositionError(stage: String, throwable: Throwable) {
        val msg = "Composition/startup error at stage=$stage: ${throwable.javaClass.simpleName}: ${throwable.message}"
        Log.e(TAG, msg, throwable)
        WesalCrashlytics.recordNonFatal(stage = stage, throwable = throwable)
        synchronized(lock) {
            if (history.size >= MAX_HISTORY) history.removeFirst()
            history.addLast(
                LifecycleTransitionRecord(
                    timestampMs = System.currentTimeMillis(),
                    activityName = "ComposeRoot",
                    state = "ERROR_$stage",
                    detail = msg,
                )
            )
            lastTransitionSummary = "ComposeRoot -> ERROR_$stage"
        }
    }

    private fun record(activity: Activity, state: String, detail: String) {
        val label = "${activity.javaClass.simpleName}@${System.identityHashCode(activity)}"
        recordRaw(activityName = label, state = state, detail = detail)
    }

    private fun recordRaw(activityName: String, state: String, detail: String) {
        val line = "$activityName -> $state ($detail)"
        Log.d(TAG, line)
        synchronized(lock) {
            if (history.size >= MAX_HISTORY) history.removeFirst()
            history.addLast(
                LifecycleTransitionRecord(
                    timestampMs = System.currentTimeMillis(),
                    activityName = activityName,
                    state = state,
                    detail = detail,
                )
            )
            lastTransitionSummary = "$activityName -> $state"
        }
        WesalCrashlytics.setCustomKey("last_lifecycle", "$activityName -> $state")
        WesalCrashlytics.setCustomKey("last_config", detail)
        WesalCrashlytics.logBreadcrumb(line)
    }

    private fun formatConfig(config: Configuration): String {
        val orient = when (config.orientation) {
            Configuration.ORIENTATION_LANDSCAPE -> "LAND"
            Configuration.ORIENTATION_PORTRAIT -> "PORT"
            else -> "UNDEF"
        }
        val night = when (config.uiMode and Configuration.UI_MODE_NIGHT_MASK) {
            Configuration.UI_MODE_NIGHT_YES -> "DARK"
            Configuration.UI_MODE_NIGHT_NO -> "LIGHT"
            else -> "UNDEF"
        }
        val rtl = if (config.layoutDirection == android.view.View.LAYOUT_DIRECTION_RTL) "RTL" else "LTR"
        return "orient=$orient size=${config.screenWidthDp}x${config.screenHeightDp}dp " +
            "dpi=${config.densityDpi} fontScale=${config.fontScale} uiMode=$night dir=$rtl"
    }

    private fun Activity.isInMultiWindowModeCompat(): Boolean =
        runCatching { isInMultiWindowMode }.getOrDefault(false)
}
