package com.example.data.network

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import com.example.lifecycle.ErrorDomain
import com.example.lifecycle.WesalCrashlytics
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * Shared connectivity monitor backed by ConnectivityManager.NetworkCallback.
 * Provides a reactive StateFlow<Boolean> for offline banners and auto-sync triggers.
 */
object NetworkConnectivityObserver {
    @Volatile
    private var stateFlow: MutableStateFlow<Boolean>? = null
    @Volatile
    private var sharedReadOnlyFlow: StateFlow<Boolean>? = null
    @Volatile
    private var registered = false
    @Volatile
    private var registrationScheduled = false
    private val lock = Any()
    private val observerScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    fun isCurrentlyOnline(context: Context): Boolean {
        val cm = context.applicationContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            ?: return true
        val activeNetwork = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(activeNetwork) ?: return false
        val hasInternet = caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
        val validated = caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
        return evaluateCapabilities(hasInternet = hasInternet, isValidated = validated)
    }

    internal fun evaluateCapabilities(hasInternet: Boolean, isValidated: Boolean): Boolean =
        hasInternet && isValidated

    fun observeOnlineStatus(context: Context): StateFlow<Boolean> {
        sharedReadOnlyFlow?.let { existing ->
            if (registered || registrationScheduled) return existing
        }
        val appCtx = context.applicationContext
        val flow = stateFlow ?: synchronized(lock) {
            stateFlow ?: MutableStateFlow(isCurrentlyOnline(appCtx)).also { created ->
                stateFlow = created
                sharedReadOnlyFlow = created.asStateFlow()
            }
        }
        if (!registered && !registrationScheduled) {
            val shouldRegister = synchronized(lock) {
                if (!registered && !registrationScheduled) {
                    registrationScheduled = true
                    true
                } else {
                    false
                }
            }
            if (shouldRegister) {
                observerScope.launch {
                    val current = runCatching { isCurrentlyOnline(appCtx) }.getOrDefault(flow.value)
                    flow.value = current
                    val ok = registerCallback(appCtx, flow)
                    synchronized(lock) {
                        registered = ok
                        if (!ok) registrationScheduled = false
                    }
                }
            }
        }
        return sharedReadOnlyFlow ?: flow.asStateFlow()
    }

    private fun registerCallback(appCtx: Context, flow: MutableStateFlow<Boolean>): Boolean {
        val cm = appCtx.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            ?: return false
        return runCatching {
            cm.registerDefaultNetworkCallback(object : ConnectivityManager.NetworkCallback() {
                override fun onAvailable(network: Network) {
                    val online = isCurrentlyOnline(appCtx)
                    flow.value = online
                    WesalCrashlytics.setNetworkStatus(online)
                }

                override fun onCapabilitiesChanged(
                    network: Network,
                    networkCapabilities: NetworkCapabilities,
                ) {
                    val hasInternet = networkCapabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                    val validated = networkCapabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
                    val online = evaluateCapabilities(hasInternet = hasInternet, isValidated = validated)
                    flow.value = online
                    WesalCrashlytics.setNetworkStatus(online)
                }

                override fun onLost(network: Network) {
                    val online = isCurrentlyOnline(appCtx)
                    flow.value = online
                    WesalCrashlytics.setNetworkStatus(online)
                }

                override fun onUnavailable() {
                    flow.value = false
                    WesalCrashlytics.setNetworkStatus(false)
                }
            })
            true
        }.onFailure { err ->
            WesalCrashlytics.reportError(
                domain = ErrorDomain.NETWORK,
                stage = "network_callback_register",
                throwable = err,
            )
        }.getOrDefault(false)
    }
}
