package com.fperror404.domain.model

/** One open TCP port found on a [NetworkHost] during a local network reconnaissance scan. */
data class OpenNetworkPort(
    val port: Int,
    val serviceName: String,
) {
    init {
        require(port in 1..65535) { "Port must be between 1 and 65535." }
        require(serviceName.isNotBlank()) { "Service name must not be blank." }
    }
}

/**
 * One host discovered while scanning the device's own local network (M14).
 *
 * Recon is intentionally limited to the subnet the device is currently connected to; it is not a
 * general-purpose scanner for arbitrary remote targets (that is M08's Port Scanner, which requires
 * an explicit authorization checkbox).
 */
data class NetworkHost(
    val ipAddress: String,
    val hostname: String? = null,
    val openPorts: List<OpenNetworkPort> = emptyList(),
    /**
     * Probed ports the host actively refused. Unlike a port that merely timed out, a refusal
     * proves the port is closed, which is what lets a later scan mark an old open-port finding
     * as resolved.
     */
    val verifiedClosedPorts: Set<Int> = emptySet(),
) {
    init {
        require(ipAddress.isNotBlank()) { "ipAddress must not be blank." }
    }
}
