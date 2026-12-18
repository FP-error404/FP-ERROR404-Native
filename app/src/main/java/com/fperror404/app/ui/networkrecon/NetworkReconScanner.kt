package com.fperror404.app.ui.networkrecon

import android.content.Context
import android.net.ConnectivityManager
import android.net.LinkProperties
import android.net.Network
import android.net.NetworkCapabilities
import com.fperror404.domain.model.NetworkHost
import com.fperror404.domain.model.OpenNetworkPort
import java.io.IOException
import java.net.InetSocketAddress
import java.net.Socket
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/** The device is not on a usable, private Wi-Fi/Ethernet network right now. */
class NoLocalNetworkException(message: String) : IOException(message)

data class NetworkReconProgress(val scanned: Int, val total: Int)

/** How a scan ended. Anything but [COMPLETED] means the host list is a partial result. */
enum class NetworkReconCompletion {
    /** Every selected address was probed within the time budget. */
    COMPLETED,

    /** The time budget ran out; [NetworkReconReport.hosts] holds only what was found by then. */
    TIMED_OUT,
}

data class NetworkReconReport(
    val subnetCidr: String,
    val hosts: List<NetworkHost>,
    /** Addresses whose probe actually finished. Equals [totalAddressCount] only on a full scan. */
    val scannedAddressCount: Int,
    /** True when the real subnet has more usable hosts than [MAX_HOSTS]; only a window around this device was probed. */
    val truncated: Boolean,
    val completion: NetworkReconCompletion = NetworkReconCompletion.COMPLETED,
    /** Addresses selected for probing (capped by [MAX_HOSTS]). */
    val totalAddressCount: Int = scannedAddressCount,
)

/**
 * Discovers responsive devices on the network the phone is CURRENTLY connected to, and checks a
 * small set of well-known TCP ports on each one.
 *
 * Scope is deliberately narrow and non-configurable:
 * - Only the device's own current local Wi-Fi/Ethernet subnet is ever scanned — there is no field
 *   for an arbitrary target, unlike M08's Port Scanner. The real subnet size is read from the
 *   interface's own prefix length ([Ipv4SubnetMath]); it is never assumed to be /24. A VPN
 *   interface (this app's own Traffic Shield included) is explicitly skipped when picking which
 *   network to read, since its "subnet" is a single tunnel address, not the real LAN.
 * - Only private (RFC 1918) IPv4 ranges are accepted; a public or carrier-grade NAT address aborts
 *   the scan rather than touching addresses outside the local network.
 * - Host discovery has no raw ICMP/ARP access on modern Android, so "responsive" means at least one
 *   of the probed TCP ports accepted or actively refused a connection within the timeout. A host
 *   that silently drops every probe will not appear, the same limitation every consumer LAN scanner
 *   on Android has.
 * - No MAC address or vendor lookup: Android randomizes MAC addresses and restricts ARP-table access
 *   on modern versions, so that information is not reliably available to a normal app.
 */
class NetworkReconScanner(
    private val context: Context,
) {
    suspend fun scan(onProgress: (NetworkReconProgress) -> Unit = {}): NetworkReconReport {
        val subnet = currentLocalSubnet()
        val allAddresses = Ipv4SubnetMath.usableHostAddresses(subnet.address, subnet.prefixLength)
        // Large subnet: probe the window around this device instead of always the lowest addresses.
        val start = (allAddresses.indexOf(subnet.address) - MAX_HOSTS / 2)
            .coerceIn(0, maxOf(0, allAddresses.size - MAX_HOSTS))
        val addresses = allAddresses.drop(start).take(MAX_HOSTS)
        val truncated = allAddresses.size > addresses.size

        val semaphore = Semaphore(MAX_CONCURRENT_PROBES)
        // Many coroutines finish at once, so the counter must be atomic or progress drifts.
        val scanned = AtomicInteger(0)
        // Hosts are collected as each probe finishes, so hitting the time budget keeps everything
        // found so far instead of discarding it.
        val found = ConcurrentLinkedQueue<NetworkHost>()

        val finishedInBudget = withTimeoutOrNull(OVERALL_BUDGET_MILLIS) {
            coroutineScope {
                addresses.map { address ->
                    async(Dispatchers.IO) {
                        val host = semaphore.withPermit { probeHost(address) }
                        if (host != null) found.add(host)
                        onProgress(NetworkReconProgress(scanned.incrementAndGet(), addresses.size))
                    }
                }.awaitAll()
            }
            true
        }

        return NetworkReconReport(
            subnetCidr = "${subnet.address}/${subnet.prefixLength}",
            hosts = found.sortedBy { Ipv4SubnetMath.toInt(it.ipAddress) },
            scannedAddressCount = scanned.get(),
            truncated = truncated,
            completion = if (finishedInBudget == true) {
                NetworkReconCompletion.COMPLETED
            } else {
                NetworkReconCompletion.TIMED_OUT
            },
            totalAddressCount = addresses.size,
        )
    }

    private suspend fun probeHost(address: String): NetworkHost? {
        val openPorts = mutableListOf<OpenNetworkPort>()
        val refusedPorts = mutableSetOf<Int>()
        for (port in PROBE_PORTS) {
            when (probePort(address, port)) {
                ProbeOutcome.OPEN -> openPorts += OpenNetworkPort(port, serviceNameFor(port))
                ProbeOutcome.REFUSED -> refusedPorts += port
                ProbeOutcome.NO_ANSWER -> Unit
            }
        }
        // An active refusal still proves the host is up, and the refused ports are verified closed.
        val responded = openPorts.isNotEmpty() || refusedPorts.isNotEmpty()
        return if (responded) {
            NetworkHost(ipAddress = address, openPorts = openPorts, verifiedClosedPorts = refusedPorts)
        } else {
            null
        }
    }

    private enum class ProbeOutcome { OPEN, REFUSED, NO_ANSWER }

    /**
     * TCP connect probe. Only a genuine "connection refused" counts as the host answering: other
     * connect failures (network unreachable, timeout) say nothing about whether a host is there.
     */
    private suspend fun probePort(address: String, port: Int): ProbeOutcome = withContext(Dispatchers.IO) {
        try {
            Socket().use { socket ->
                socket.connect(InetSocketAddress(address, port), PER_PORT_TIMEOUT_MILLIS)
            }
            ProbeOutcome.OPEN
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (exception: java.net.ConnectException) {
            // Prefer the errno: exception text differs between Android versions.
            val errno = (exception.cause as? android.system.ErrnoException)?.errno
            val refused = if (errno != null) {
                errno == android.system.OsConstants.ECONNREFUSED
            } else {
                exception.message?.contains("refused", ignoreCase = true) == true
            }
            if (refused) ProbeOutcome.REFUSED else ProbeOutcome.NO_ANSWER
        } catch (_: Exception) {
            ProbeOutcome.NO_ANSWER
        }
    }

    private fun serviceNameFor(port: Int): String = WELL_KNOWN_PORTS[port] ?: "unknown"

    private data class LocalSubnet(val address: String, val prefixLength: Int)

    /**
     * Finds the device's real Wi-Fi/Ethernet network and its reported prefix length — never the
     * "active" default network blindly, since a running VPN (including this app's own Traffic
     * Shield) can make a single-address tunnel the active network instead of the real LAN.
     */
    private fun currentLocalSubnet(): LocalSubnet {
        val connectivityManager = context.getSystemService(ConnectivityManager::class.java)
            ?: throw NoLocalNetworkException("Connectivity service is unavailable.")

        val candidates = connectivityManager.allNetworks.mapNotNull { network ->
            val capabilities = connectivityManager.getNetworkCapabilities(network) ?: return@mapNotNull null
            if (capabilities.hasTransport(NetworkCapabilities.TRANSPORT_VPN)) return@mapNotNull null
            val isLanTransport = capabilities.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ||
                capabilities.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)
            if (!isLanTransport) return@mapNotNull null
            network
        }
        if (candidates.isEmpty()) {
            throw NoLocalNetworkException("No Wi-Fi or Ethernet connection found. Connect to Wi-Fi and try again.")
        }

        // Prefer whichever candidate is also the active default route, but fall back to the first
        // Wi-Fi/Ethernet network found if the active network is something else (e.g. a VPN).
        val network = candidates.firstOrNull { it == connectivityManager.activeNetwork } ?: candidates.first()
        val linkProperties: LinkProperties = connectivityManager.getLinkProperties(network)
            ?: throw NoLocalNetworkException("Could not read network link properties.")

        val ipv4Link = linkProperties.linkAddresses
            .firstOrNull { it.address is java.net.Inet4Address }
            ?: throw NoLocalNetworkException("No IPv4 address on this network. Connect to Wi-Fi and try again.")

        val address = ipv4Link.address.hostAddress
            ?: throw NoLocalNetworkException("Could not read the local IPv4 address.")
        val prefixLength = ipv4Link.prefixLength

        if (!isPrivateRange(address)) {
            throw NoLocalNetworkException(
                "This network ($address) is not a private local network. Recon only scans your own private Wi-Fi/LAN subnet.",
            )
        }
        if (prefixLength < MIN_SUPPORTED_PREFIX_LENGTH) {
            throw NoLocalNetworkException(
                "This network's subnet ($address/$prefixLength) is too large to scan safely from this app.",
            )
        }

        return LocalSubnet(address = address, prefixLength = prefixLength)
    }

    private fun isPrivateRange(ipAddress: String): Boolean {
        val octets = ipAddress.split(".")
        if (octets.size != 4) return false
        val first = octets[0].toIntOrNull() ?: return false
        val second = octets[1].toIntOrNull() ?: return false
        return when (first) {
            10 -> true
            172 -> second in 16..31
            192 -> second == 168
            else -> false
        }
    }

    companion object {
        /** Caps a single scan; a subnet larger than this is probed only up to this many hosts. */
        private const val MAX_HOSTS = 512

        /** Below a /20 (4096 addresses), scanning stops being "your own local network" sized. */
        private const val MIN_SUPPORTED_PREFIX_LENGTH = 20

        private const val MAX_CONCURRENT_PROBES = 24
        private const val PER_PORT_TIMEOUT_MILLIS = 450
        private const val OVERALL_BUDGET_MILLIS = 25_000L

        /** A small, well-known set, not a full 65535-port sweep. */
        private val PROBE_PORTS = listOf(22, 80, 443, 445, 3389, 5000, 8080, 8443)

        private val WELL_KNOWN_PORTS = mapOf(
            22 to "SSH",
            80 to "HTTP",
            443 to "HTTPS",
            445 to "SMB",
            3389 to "RDP",
            5000 to "UPnP/HTTP-alt",
            8080 to "HTTP-alt",
            8443 to "HTTPS-alt",
        )
    }
}
