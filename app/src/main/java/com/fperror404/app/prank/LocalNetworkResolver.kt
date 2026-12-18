package com.fperror404.app.prank

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import java.net.Inet4Address
import java.net.NetworkInterface
import java.util.Collections

/** Where a candidate address came from; lower ordinal wins during selection. */
internal enum class LocalAddressSource {
    ACTIVE_WIFI_NETWORK,
    WIFI_NETWORK,
    HOTSPOT_INTERFACE,
}

internal data class LocalIpv4Candidate(
    val interfaceName: String,
    val address: String,
    val source: LocalAddressSource,
)

/** Pure, deterministic choice between candidate addresses so the result never depends on enumeration order. */
internal object LocalNetworkSelector {
    private val HOTSPOT_INTERFACE_PREFIXES = listOf("wlan", "swlan", "softap", "ap")

    fun select(candidates: List<LocalIpv4Candidate>): LocalIpv4Candidate? =
        candidates
            .filter { M13RemoteClient.isPrivateIpv4(it.address) }
            .filter { it.source != LocalAddressSource.HOTSPOT_INTERFACE || isHotspotInterfaceName(it.interfaceName) }
            .sortedWith(
                compareBy<LocalIpv4Candidate>(
                    { it.source.ordinal },
                    { it.interfaceName },
                    { it.address },
                ),
            )
            .firstOrNull()

    fun isHotspotInterfaceName(name: String): Boolean =
        HOTSPOT_INTERFACE_PREFIXES.any { prefix -> name.startsWith(prefix, ignoreCase = true) }
}

/**
 * Finds the private IPv4 address M13 should bind to. Wi-Fi networks reported by
 * ConnectivityManager are preferred (the active one first); a hotspot has no Wi-Fi "Network",
 * so interface enumeration is only a fallback for that case.
 */
internal class AndroidLocalNetworkResolver(context: Context) {
    private val connectivityManager: ConnectivityManager? =
        context.applicationContext.getSystemService(ConnectivityManager::class.java)

    fun resolve(): LocalIpv4Candidate? = LocalNetworkSelector.select(collectCandidates())

    @Suppress("DEPRECATION") // allNetworks is deprecated on API 31+, but still the only way to list Wi-Fi links.
    private fun collectCandidates(): List<LocalIpv4Candidate> {
        val candidates = mutableListOf<LocalIpv4Candidate>()

        val manager = connectivityManager
        if (manager != null) {
            val activeNetwork = runCatching { manager.activeNetwork }.getOrNull()
            val networks = runCatching { manager.allNetworks.toList() }.getOrDefault(emptyList())
            for (network in networks) {
                val capabilities = manager.getNetworkCapabilities(network) ?: continue
                if (!capabilities.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)) continue
                if (capabilities.hasTransport(NetworkCapabilities.TRANSPORT_VPN)) continue
                val properties = manager.getLinkProperties(network) ?: continue
                val interfaceName = properties.interfaceName ?: continue
                val source = if (network == activeNetwork) {
                    LocalAddressSource.ACTIVE_WIFI_NETWORK
                } else {
                    LocalAddressSource.WIFI_NETWORK
                }
                properties.linkAddresses
                    .mapNotNull { link -> (link.address as? Inet4Address)?.hostAddress }
                    .forEach { address -> candidates += LocalIpv4Candidate(interfaceName, address, source) }
            }
        }

        val interfaces = runCatching {
            NetworkInterface.getNetworkInterfaces()?.let { Collections.list(it) }.orEmpty()
        }.getOrDefault(emptyList())
        for (networkInterface in interfaces) {
            val usable = runCatching { networkInterface.isUp && !networkInterface.isLoopback }.getOrDefault(false)
            if (!usable) continue
            Collections.list(networkInterface.inetAddresses)
                .filterIsInstance<Inet4Address>()
                .mapNotNull { it.hostAddress }
                .forEach { address ->
                    candidates += LocalIpv4Candidate(
                        interfaceName = networkInterface.name,
                        address = address,
                        source = LocalAddressSource.HOTSPOT_INTERFACE,
                    )
                }
        }
        return candidates
    }
}
