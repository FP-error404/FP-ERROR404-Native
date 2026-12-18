package com.fperror404.app.ui.networkrecon

/**
 * Pure IPv4 CIDR arithmetic, with no Android dependency so it can be unit-tested directly.
 *
 * This replaces an earlier version of [NetworkReconScanner] that always assumed a /24 subnet
 * (1–254 on the last octet) regardless of the interface's real prefix length. That was wrong in
 * two directions: on a smaller subnet (say /25) it would probe addresses outside the actual local
 * broadcast domain — undermining the "only your own local network" scope this feature is built
 * on — and on a larger one (say /16) it would silently miss most of the real network.
 */
object Ipv4SubnetMath {
    /** Usable host addresses for [ipAddress]/[prefixLength] (network and broadcast addresses excluded). */
    fun usableHostAddresses(ipAddress: String, prefixLength: Int): List<String> {
        require(prefixLength in 0..32) { "prefixLength must be between 0 and 32." }
        val address = toInt(ipAddress)
        val hostBits = 32 - prefixLength

        // /31 and /32 have no network/broadcast addresses to exclude (RFC 3021 / single host).
        if (hostBits <= 1) return listOf(ipAddress)

        val mask = if (prefixLength == 0) 0 else (-1 shl hostBits)
        val networkAddress = address and mask
        val broadcastAddress = networkAddress or mask.inv()

        return ((networkAddress + 1) until broadcastAddress).map { toDottedQuad(it) }
    }

    fun toInt(ipAddress: String): Int {
        val octets = ipAddress.split(".")
        require(octets.size == 4) { "Not a dotted-quad IPv4 address: $ipAddress" }
        var result = 0
        for (octet in octets) {
            val value = octet.toIntOrNull()
            require(value != null && value in 0..255) { "Invalid IPv4 octet in $ipAddress" }
            result = (result shl 8) or value
        }
        return result
    }

    fun toDottedQuad(address: Int): String {
        val a = (address ushr 24) and 0xFF
        val b = (address ushr 16) and 0xFF
        val c = (address ushr 8) and 0xFF
        val d = address and 0xFF
        return "$a.$b.$c.$d"
    }
}
