package com.fperror404.app.traffic

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class IpPacketInspectorTest {
    private val source = byteArrayOf(10, 111, 222.toByte(), 1)
    private val dest = byteArrayOf(8, 8, 8, 8)

    @Test
    fun inspectsAUdpPacket() {
        val packet = DnsPacketCodec.buildIpv4UdpPacket(source, dest, 5000, 53, byteArrayOf(1, 2, 3))
        val info = IpPacketInspector.inspect(packet, packet.size)

        assertEquals(IpPacketInspector.PROTOCOL_UDP, info?.protocol)
        assertEquals(5000, info?.sourcePort)
        assertEquals(53, info?.destPort)
        assertEquals(packet.size, info?.transportPayloadOffset?.plus(3))
    }

    @Test
    fun inspectsATcpSynPacket() {
        val tcp = buildTcpSegment(sourcePort = 40000, destPort = 443, sequenceNumber = 12345L, flags = IpPacketInspector.TCP_FLAG_SYN)
        val packet = DnsPacketCodec.buildIpv4Packet(IpPacketInspector.PROTOCOL_TCP, source, dest, tcp)

        val info = IpPacketInspector.inspect(packet, packet.size)

        assertEquals(IpPacketInspector.PROTOCOL_TCP, info?.protocol)
        assertEquals(40000, info?.sourcePort)
        assertEquals(443, info?.destPort)
        assertEquals(12345L, info?.tcpSequenceNumber)
        assertEquals(IpPacketInspector.TCP_FLAG_SYN, info?.tcpFlags)
    }

    @Test
    fun rejectsIpv4PacketsWithOptions() {
        val packet = DnsPacketCodec.buildIpv4UdpPacket(source, dest, 1000, 53, byteArrayOf(1))
        packet[0] = ((4 shl 4) or 6).toByte() // IHL = 6 words (has options)
        assertNull(IpPacketInspector.inspect(packet, packet.size))
    }

    @Test
    fun rejectsUnknownProtocols() {
        val packet = DnsPacketCodec.buildIpv4UdpPacket(source, dest, 1000, 53, byteArrayOf(1))
        packet[9] = 1 // ICMP
        assertNull(IpPacketInspector.inspect(packet, packet.size))
    }

    @Test
    fun rejectsATruncatedTcpHeader() {
        val packet = ByteArray(25) // IPv4 header (20) + a few TCP bytes, not a full 20-byte TCP header
        packet[0] = (4 shl 4 or 5).toByte()
        packet[9] = IpPacketInspector.PROTOCOL_TCP.toByte()
        assertNull(IpPacketInspector.inspect(packet, packet.size))
    }

    companion object {
        fun buildTcpSegment(sourcePort: Int, destPort: Int, sequenceNumber: Long, flags: Int, ackNumber: Long = 0L): ByteArray {
            val segment = ByteArray(20)
            writeUInt16(segment, 0, sourcePort)
            writeUInt16(segment, 2, destPort)
            writeUInt32(segment, 4, sequenceNumber)
            writeUInt32(segment, 8, ackNumber)
            segment[12] = (5 shl 4).toByte() // data offset = 5 words, no options
            segment[13] = flags.toByte()
            return segment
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
}
