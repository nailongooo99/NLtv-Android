package com.rcst20.currentmusic.engine

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.os.Handler
import android.os.Looper
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Observe the application's default network, including VPN connect/disconnect and handoffs. */
internal data class CtNetworkState(val network: Network? = null, val vpn: Boolean = false, val online: Boolean = false)
internal class CtSourceNetwork(context: Context) {
    private val manager = requireNotNull(context.getSystemService(ConnectivityManager::class.java))
    private val handler = Handler(Looper.getMainLooper())
    private fun snapshot(): CtNetworkState {
        val network = manager.activeNetwork
        val caps = network?.let(manager::getNetworkCapabilities)
        return CtNetworkState(network, caps?.hasTransport(NetworkCapabilities.TRANSPORT_VPN) == true,
            caps?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true)
    }
    private val mutable = MutableStateFlow(snapshot())
    val state = mutable.asStateFlow()
    private val callback = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) = refresh()
        override fun onLost(network: Network) = refresh()
        override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) = refresh()
    }
    private fun refresh() { handler.post { mutable.value = snapshot() } }
    init { manager.registerDefaultNetworkCallback(callback) }
}

/** Explicit source rules are separate from a measurement of current reachability. */
internal object CtRoutePolicy {
    val options = linkedMapOf("auto" to "自动检测", "direct" to "无需 VPN", "vpn" to "需要 VPN")
    fun allowed(rule: String, vpn: Boolean): Boolean = CtReleaseRules.routeAllowed(rule, vpn)
}
