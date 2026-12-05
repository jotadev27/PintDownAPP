package com.jotadev.pintdown.data.network

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import com.jotadev.pintdown.di.AppScope
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.stateIn
import javax.inject.Inject
import javax.inject.Singleton

/** Online = a validated internet connection. Unmetered ≈ Wi-Fi / Ethernet. */
data class NetworkState(val online: Boolean, val unmetered: Boolean)

@Singleton
class NetworkMonitor @Inject constructor(
    @ApplicationContext context: Context,
    @AppScope scope: CoroutineScope,
) {
    private val cm = context.getSystemService(ConnectivityManager::class.java)

    private fun read(caps: NetworkCapabilities?) = NetworkState(
        online = caps != null && caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED),
        unmetered = caps?.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED) == true,
    )

    private fun current() = read(cm.getNetworkCapabilities(cm.activeNetwork))

    val state: StateFlow<NetworkState> = callbackFlow {
        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) { trySend(read(caps)) }
            // The default network is gone; if another one takes over, onAvailable / onCapabilitiesChanged follow.
            // (Reading activeNetwork here can still return the network being lost.)
            override fun onLost(network: Network) { trySend(NetworkState(online = false, unmetered = false)) }
            override fun onAvailable(network: Network) { trySend(read(cm.getNetworkCapabilities(network))) }
        }
        trySend(current())
        cm.registerDefaultNetworkCallback(callback)
        awaitClose { cm.unregisterNetworkCallback(callback) }
    }.distinctUntilChanged().stateIn(scope, SharingStarted.Eagerly, current())
}
