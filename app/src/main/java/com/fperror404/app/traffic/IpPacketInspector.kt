package com.fperror404.app.traffic

/** Enough of an IPv4 packet's transport-layer header to route it, regardless of protocol. */
data class InspectedPacket(
    val protocol: Int,
    val sourceAddress: ByteArray,
    val destAddress: ByteArray,
    val sourcePort: Int,
    val destPort: Int,
    /** TCP control bits (SYN/ACK/RST/FIN/...); always 0 for UDP. */
    val tcpFlags: Int,
    /** TCP sequence number; always 0 for UDP. */
    val tcpSequenceNumber: Long,
    val transportPayloadOffset: Int,
)

/**
 * Reads just enough of an IPv4 packet to decide what [TrafficShieldVpnService] should do with it,
 * for TCP as well as UDP. Only plain (no-options) IPv4 headers are understood, matching
 * [DnsPacketCodec]'s existing scope.
 */
object IpPacketInspector {
    const val PROTOCOL_TCP = 6
    const val PROTOCOL_UDP = 17

    const val TCP_FLAG_SYN = 0x02
    const val TCP_FLAG_RST = 0x04
    const val TCP_FLAG_ACK = 0x10

    private const val MIN_IPV4_HEADER_BYTES = 20
    private const val MIN_TCP_HEADER_BYTES = 20
    private const val UDP_HEADER_BYTES = 8

    fun inspect(packet: ByteArray, length: Int): InspectedPacket? {
        if (length < MIN_IPV4_HEADER_BYTES) return null
        val versionAndIhl = packet[0].toInt() and 0xFF
        if (versionAndIhl shr 4 != 4) return null
        val ipHeaderLength = (versionAndIhl and 0x0F) * 4
        if (ipHeaderLength != MIN_IPV4_HEADER_BYTES) return null // no IP options supported

        val protocol = packet[9].toInt() and 0xFF
        val sourceAddress = packet.copyOfRange(12, 16)
        val destAddress = packet.copyOfRange(16, 20)

        return when (protocol) {
            PROTOCOL_UDP -> {
                if (length < ipHeaderLength + UDP_HEADER_BYTES) return null
                InspectedPacket(
                    protocol = protocol,
                    sourceAddress = sourceAddress,
                    destAddress = destAddress,
                    sourcePort = readUInt16(packet, ipHeaderLength),
                    destPort = readUInt16(packet, ipHeaderLength + 2),
                    tcpFlags = 0,
                    tcpSequenceNumber = 0L,
                    transportPayloadOffset = ipHeaderLength + UDP_HEADER_BYTES,
                )
            }
            PROTOCOL_TCP -> {
                if (length < ipHeaderLength + MIN_TCP_HEADER_BYTES) return null
                val dataOffsetWords = (packet[ipHeaderLength + 12].toInt() ushr 4) and 0x0F
                val tcpHeaderLength = dataOffsetWords * 4
                if (tcpHeaderLength < MIN_TCP_HEADER_BYTES || length < ipHeaderLength + tcpHeaderLength) return null
                InspectedPacket(
                    protocol = protocol,
                    sourceAddress = sourceAddress,
                    destAddress = destAddress,
                    sourcePort = readUInt16(packet, ipHeaderLength),
                    destPort = readUInt16(packet, ipHeaderLength + 2),
                    tcpFlags = packet[ipHeaderLength + 13].toInt() and 0xFF,
                    tcpSequenceNumber = readUInt32(packet, ipHeaderLength + 4),
                    transportPayloadOffset = ipHeaderLength + tcpHeaderLength,
                )
            }
            else -> null
        }
    }

    private fun readUInt16(data: ByteArray, offset: Int): Int =
        ((data[offset].toInt() and 0xFF) shl 8) or (data[offset + 1].toInt() and 0xFF)

    private fun readUInt32(data: ByteArray, offset: Int): Long {
        var value = 0L
        for (i in 0 until 4) {
            value = (value shl 8) or (data[offset + i].toLong() and 0xFF)
        }
        return value
    }
}
