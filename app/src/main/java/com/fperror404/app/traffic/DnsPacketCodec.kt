package com.fperror404.app.traffic

/** A UDP/IPv4 datagram read off the VPN tunnel, with the DNS payload isolated. */
data class ParsedUdpDatagram(
    val sourceAddress: ByteArray,
    val destAddress: ByteArray,
    val sourcePort: Int,
    val destPort: Int,
    val payload: ByteArray,
)

/**
 * Minimal, pure (no Android dependency) codec for the one thing [TrafficShieldVpnService] needs:
 * reading an IPv4/UDP packet's payload and source/destination, and building a fresh IPv4/UDP
 * packet to send back into the tunnel.
 *
 * Deliberately narrow: only plain IPv4 headers with no options (the overwhelming majority of real
 * traffic, and the only case Android's own DNS client produces) are understood. Anything else
 * (IPv6, IPv4 with options, non-UDP) returns null from [parseIpv4Udp] so the caller can drop or
 * ignore it rather than guess.
 */
object DnsPacketCodec {
    private const val PROTOCOL_UDP = 17
    private const val MIN_IPV4_HEADER_BYTES = 20
    private const val UDP_HEADER_BYTES = 8

    fun parseIpv4Udp(packet: ByteArray, length: Int): ParsedUdpDatagram? {
        if (length < MIN_IPV4_HEADER_BYTES) return null
        val versionAndIhl = packet[0].toInt() and 0xFF
        val version = versionAndIhl shr 4
        if (version != 4) return null
        val headerLength = (versionAndIhl and 0x0F) * 4
        if (headerLength != MIN_IPV4_HEADER_BYTES) return null // no IP options supported
        if (length < headerLength + UDP_HEADER_BYTES) return null

        val protocol = packet[9].toInt() and 0xFF
        if (protocol != PROTOCOL_UDP) return null

        val sourceAddress = packet.copyOfRange(12, 16)
        val destAddress = packet.copyOfRange(16, 20)

        val udpOffset = headerLength
        val sourcePort = readUInt16(packet, udpOffset)
        val destPort = readUInt16(packet, udpOffset + 2)
        val udpLength = readUInt16(packet, udpOffset + 4)
        val payloadOffset = udpOffset + UDP_HEADER_BYTES
        val payloadLength = (udpLength - UDP_HEADER_BYTES).coerceAtLeast(0)
        if (payloadOffset + payloadLength > length) return null

        return ParsedUdpDatagram(
            sourceAddress = sourceAddress,
            destAddress = destAddress,
            sourcePort = sourcePort,
            destPort = destPort,
            payload = packet.copyOfRange(payloadOffset, payloadOffset + payloadLength),
        )
    }

    /**
     * Builds a fresh IPv4/UDP packet. The UDP checksum is set to 0 ("not computed"), which RFC 768
     * explicitly permits for IPv4; the IPv4 header checksum is mandatory and is computed here.
     */
    fun buildIpv4UdpPacket(
        sourceAddress: ByteArray,
        destAddress: ByteArray,
        sourcePort: Int,
        destPort: Int,
        payload: ByteArray,
    ): ByteArray {
        val udpSegment = ByteArray(UDP_HEADER_BYTES + payload.size)
        writeUInt16(udpSegment, 0, sourcePort)
        writeUInt16(udpSegment, 2, destPort)
        writeUInt16(udpSegment, 4, UDP_HEADER_BYTES + payload.size)
        writeUInt16(udpSegment, 6, 0) // checksum = not computed (valid for IPv4)
        System.arraycopy(payload, 0, udpSegment, UDP_HEADER_BYTES, payload.size)
        return buildIpv4Packet(PROTOCOL_UDP, sourceAddress, destAddress, udpSegment)
    }

    /**
     * Wraps an already-built transport-layer segment (a UDP datagram, or a TCP segment such as
     * [TcpResetBuilder]'s RST) in a fresh IPv4 header with a correct header checksum. [protocol]
     * is the IP protocol number (17 = UDP, 6 = TCP).
     */
    fun buildIpv4Packet(
        protocol: Int,
        sourceAddress: ByteArray,
        destAddress: ByteArray,
        transportSegment: ByteArray,
    ): ByteArray {
        require(sourceAddress.size == 4 && destAddress.size == 4) { "IPv4 addresses must be 4 bytes." }
        val totalLength = MIN_IPV4_HEADER_BYTES + transportSegment.size
        val packet = ByteArray(totalLength)

        packet[0] = ((4 shl 4) or (MIN_IPV4_HEADER_BYTES / 4)).toByte() // version=4, IHL=5
        packet[1] = 0 // DSCP/ECN
        writeUInt16(packet, 2, totalLength)
        writeUInt16(packet, 4, 0) // identification
        writeUInt16(packet, 6, 0) // flags/fragment offset
        packet[8] = 64 // TTL
        packet[9] = protocol.toByte()
        writeUInt16(packet, 10, 0) // checksum placeholder
        System.arraycopy(sourceAddress, 0, packet, 12, 4)
        System.arraycopy(destAddress, 0, packet, 16, 4)
        val headerChecksum = checksum(packet, 0, MIN_IPV4_HEADER_BYTES)
        writeUInt16(packet, 10, headerChecksum)

        System.arraycopy(transportSegment, 0, packet, MIN_IPV4_HEADER_BYTES, transportSegment.size)
        return packet
    }

    /** Standard ones'-complement-of-ones'-complement-sum checksum used by IPv4 headers. */
    internal fun checksum(data: ByteArray, offset: Int, length: Int): Int {
        var sum = 0L
        var index = offset
        val end = offset + length
        while (index < end - 1) {
            val word = ((data[index].toInt() and 0xFF) shl 8) or (data[index + 1].toInt() and 0xFF)
            sum += word
            index += 2
        }
        if (index < end) {
            sum += (data[index].toInt() and 0xFF) shl 8
        }
        while (sum shr 16 != 0L) {
            sum = (sum and 0xFFFF) + (sum shr 16)
        }
        return (sum.inv() and 0xFFFF).toInt()
    }

    private fun readUInt16(data: ByteArray, offset: Int): Int =
        ((data[offset].toInt() and 0xFF) shl 8) or (data[offset + 1].toInt() and 0xFF)

    private fun writeUInt16(data: ByteArray, offset: Int, value: Int) {
        data[offset] = ((value shr 8) and 0xFF).toByte()
        data[offset + 1] = (value and 0xFF).toByte()
    }
}

/**
 * Extracts just the first question's domain name from a raw DNS message, which is all a blocking
 * decision needs. Returns null for anything that is not a simple, uncompressed question name
 * (compression pointers in the question section are vanishingly rare from a real DNS client and
 * are treated as "can't tell" rather than guessed at).
 */
object DnsQuestionReader {
    fun readQuestionName(dnsMessage: ByteArray): String? {
        if (dnsMessage.size < 12) return null
        val questionCount = ((dnsMessage[4].toInt() and 0xFF) shl 8) or (dnsMessage[5].toInt() and 0xFF)
        if (questionCount < 1) return null

        val labels = mutableListOf<String>()
        var index = 12
        while (index < dnsMessage.size) {
            val lengthByte = dnsMessage[index].toInt() and 0xFF
            if (lengthByte == 0) {
                return if (labels.isEmpty()) null else labels.joinToString(".")
            }
            if (lengthByte and 0xC0 == 0xC0) return null // compression pointer: not supported here
            if (lengthByte > 0x3F) return null // invalid label length
            val start = index + 1
            val end = start + lengthByte
            if (end > dnsMessage.size) return null
            labels += String(dnsMessage, start, lengthByte, Charsets.US_ASCII)
            index = end
        }
        return null // ran off the end without a terminating zero length
    }
}
