package com.fperror404.app.traffic

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class DnsPacketCodecTest {
    private val source = byteArrayOf(10, 111, 222.toByte(), 1)
    private val dest = byteArrayOf(8, 8, 8, 8)

    @Test
    fun buildThenParseRoundTripsExactly() {
        val payload = "hello-dns-payload".toByteArray()
        val packet = DnsPacketCodec.buildIpv4UdpPacket(
            sourceAddress = source,
            destAddress = dest,
            sourcePort = 54321,
            destPort = 53,
            payload = payload,
        )

        val parsed = DnsPacketCodec.parseIpv4Udp(packet, packet.size)

        assertEquals(listOf(10, 111, 222, 1), parsed?.sourceAddress?.map { it.toInt() and 0xFF })
        assertEquals(listOf(8, 8, 8, 8), parsed?.destAddress?.map { it.toInt() and 0xFF })
        assertEquals(54321, parsed?.sourcePort)
        assertEquals(53, parsed?.destPort)
        assertEquals(payload.toList(), parsed?.payload?.toList())
    }

    @Test
    fun headerChecksumIsInternallyConsistent() {
        val packet = DnsPacketCodec.buildIpv4UdpPacket(source, dest, 1000, 53, byteArrayOf(1, 2, 3))
        // Summing the 20-byte header (checksum field included) over ones'-complement arithmetic
        // must fold to zero: that is the definition of a correct IPv4 header checksum.
        assertEquals(0, DnsPacketCodec.checksum(packet, 0, 20))
    }

    @Test
    fun nonIpv4PacketIsRejected() {
        val packet = ByteArray(20)
        packet[0] = (6 shl 4).toByte() // version = 6 (IPv6)
        assertNull(DnsPacketCodec.parseIpv4Udp(packet, packet.size))
    }

    @Test
    fun nonUdpProtocolIsRejected() {
        val packet = DnsPacketCodec.buildIpv4UdpPacket(source, dest, 1000, 53, byteArrayOf(1))
        packet[9] = 6 // TCP instead of UDP
        assertNull(DnsPacketCodec.parseIpv4Udp(packet, packet.size))
    }

    @Test
    fun truncatedPacketIsRejected() {
        assertNull(DnsPacketCodec.parseIpv4Udp(ByteArray(10), 10))
    }

    @Test
    fun ipHeaderWithOptionsIsRejectedRatherThanMisread() {
        val packet = DnsPacketCodec.buildIpv4UdpPacket(source, dest, 1000, 53, byteArrayOf(1))
        packet[0] = ((4 shl 4) or 6).toByte() // IHL = 6 words = 24-byte header (has options)
        assertNull(DnsPacketCodec.parseIpv4Udp(packet, packet.size))
    }
}
