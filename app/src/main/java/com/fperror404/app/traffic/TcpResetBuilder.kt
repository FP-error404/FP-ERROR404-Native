package com.fperror404.app.traffic

/**
 * Builds a TCP RST segment answering one incoming SYN, so a connection attempt to a port this
 * service does not proxy (anything but UDP/53 on the one IP it routes) fails fast and cleanly
 * instead of hanging until the client's own connect timeout.
 *
 * This deliberately does not implement a real TCP proxy — tracking window sizes, retransmission,
 * and in-order delivery for arbitrary TCP connections is a much larger, harder-to-verify-by-hand
 * undertaking. A clean, immediate refusal is the safer, honest scope for this service.
 */
object TcpResetBuilder {
    private const val TCP_HEADER_BYTES = 20
    private const val PSEUDO_HEADER_BYTES = 12

    /** [incoming] must be a SYN segment, as reported by [IpPacketInspector]. */
    fun buildResetSegment(incoming: InspectedPacket): ByteArray {
        val segment = ByteArray(TCP_HEADER_BYTES)
        writeUInt16(segment, 0, incoming.destPort) // source port = original destination port
        writeUInt16(segment, 2, incoming.sourcePort) // destination port = original source port
        writeUInt32(segment, 4, 0L) // sequence number
        // ACK = client's ISN + 1: a SYN logically occupies one sequence number.
        writeUInt32(segment, 8, incoming.tcpSequenceNumber + 1)
        segment[12] = ((TCP_HEADER_BYTES / 4) shl 4).toByte() // data offset, no options
        segment[13] = (IpPacketInspector.TCP_FLAG_RST or IpPacketInspector.TCP_FLAG_ACK).toByte()
        writeUInt16(segment, 14, 0) // window = 0
        writeUInt16(segment, 16, 0) // checksum placeholder
        writeUInt16(segment, 18, 0) // urgent pointer

        val checksum = tcpChecksum(
            sourceAddress = incoming.destAddress,
            destAddress = incoming.sourceAddress,
            segment = segment,
        )
        writeUInt16(segment, 16, checksum)
        return segment
    }

    private fun tcpChecksum(sourceAddress: ByteArray, destAddress: ByteArray, segment: ByteArray): Int {
        val buffer = ByteArray(PSEUDO_HEADER_BYTES + segment.size)
        System.arraycopy(sourceAddress, 0, buffer, 0, 4)
        System.arraycopy(destAddress, 0, buffer, 4, 4)
        buffer[8] = 0
        buffer[9] = IpPacketInspector.PROTOCOL_TCP.toByte()
        writeUInt16(buffer, 10, segment.size)
        System.arraycopy(segment, 0, buffer, PSEUDO_HEADER_BYTES, segment.size)
        return DnsPacketCodec.checksum(buffer, 0, buffer.size)
    }

    private fun writeUInt16(data: ByteArray, offset: Int, value: Int) {
        data[offset] = ((value shr 8) and 0xFF).toByte()
        data[offset + 1] = (value and 0xFF).toByte()
    }

    private fun writeUInt32(data: ByteArray, offset: Int, value: Long) {
        data[offset] = ((value shr 24) and 0xFF).toByte()
        data[offset + 1] = ((value shr 16) and 0xFF).toByte()
        data[offset + 2] = ((value shr 8) and 0xFF).toByte()
        data[offset + 3] = (value and 0xFF).toByte()
    }
}
