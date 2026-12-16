package com.feldman.ha.api

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.util.Log
import com.feldman.ha.widgets.WidgetNetworkGate
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit

/**
 * One HTTP stack for the whole app, plus a watcher for the phone's default network.
 *
 * Every REST call and WebSocket shares [client], so a network change can drop all pooled
 * connections in one place. Without this, moving from mobile data to Wi-Fi kept reusing sockets
 * bound to the old network: requests hung until their timeout and the live socket only noticed
 * after a missed ping, which is why reconnecting took so long.
 */
object HaNetwork {
    private const val TAG = "HA_Network"

    val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(6, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .writeTimeout(15, TimeUnit.SECONDS)
        // Detects a silently dead WebSocket in ~20 s instead of OkHttp's default of never.
        .pingInterval(20, TimeUnit.SECONDS)
        .retryOnConnectionFailure(true)
        .build()

    private val _generation = MutableStateFlow(0L)

    /** Bumped every time the default network changes or becomes usable again. */
    val generation: StateFlow<Long> = _generation.asStateFlow()

    @Volatile private var started = false
    @Volatile private var currentNetwork: Network? = null
    @Volatile private var currentValidated = false

    fun start(context: Context) {
        if (started) return
        synchronized(this) {
            if (started) return
            started = true
        }
        val connectivity = context.applicationContext.getSystemService(ConnectivityManager::class.java) ?: return
        runCatching {
            connectivity.registerDefaultNetworkCallback(object : ConnectivityManager.NetworkCallback() {
                override fun onAvailable(network: Network) {
                    val previous = currentNetwork
                    currentNetwork = network
                    if (previous != null && previous != network) {
                        onNetworkChanged("default network switched")
                    }
                }

                override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) {
                    if (network != currentNetwork) return
                    val validated = caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
                    val wasValidated = currentValidated
                    currentValidated = validated
                    if (validated && !wasValidated) onNetworkChanged("network validated")
                }

                override fun onLost(network: Network) {
                    if (network == currentNetwork) {
                        currentNetwork = null
                        currentValidated = false
                        client.connectionPool.evictAll()
                        Log.d(TAG, "default network lost")
                    }
                }
            })
        }.onFailure { Log.w(TAG, "Could not watch the default network", it) }
    }

    private fun onNetworkChanged(reason: String) {
        Log.d(TAG, "network changed: $reason")
        // Pooled sockets belong to the previous network; a fresh request must open a new one.
        client.connectionPool.evictAll()
        // A backoff earned on the old network says nothing about the new one.
        WidgetNetworkGate.reportSuccess()
        _generation.value = _generation.value + 1
    }
}
