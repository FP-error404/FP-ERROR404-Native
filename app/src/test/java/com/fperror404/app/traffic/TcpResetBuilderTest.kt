package com.fperror404.app.traffic

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TcpResetBuilderTest {
    private val clientAddress = byteArrayOf(10, 111, 222.toByte(), 1)
    private val serverAddress = byteArrayOf(8, 8, 8, 8)

    private fun incomingSyn(sequenceNumber: Long = 999L): InspectedPacket = InspectedPacket(
        protocol = IpPacketInspector.PROTOCOL_TCP,
        sourceAddress = clientAddress,
        destAddress = serverAddress,
        sourcePort = 50000,
        destPort = 443,
        tcpFlags = IpPacketInspector.TCP_FLAG_SYN,
        tcpSequenceNumber = sequenceNumber,
        transportPayloadOffset = 0,
    )

    @Test
    fun swapsPortsForTheResponse() {
        val reset = TcpResetBuilder.buildResetSegment(incomingSyn())
        assertEquals(443, readUInt16(reset, 0)) // source port = original dest
        assertEquals(50000, readUInt16(reset, 2)) // dest port = original source
    }

    @Test
    fun setsRstAndAckFlags() {
        val reset = TcpResetBuilder.buildResetSegment(incomingSyn())
        val flags = reset[13].toInt() and 0xFF
        assertTrue(flags and IpPacketInspector.TCP_FLAG_RST != 0)
        assertTrue(flags and IpPacketInspector.TCP_FLAG_ACK != 0)
        assertTrue(flags and IpPacketInspector.TCP_FLAG_SYN == 0)
    }

    @Test
    fun acknowledgesTheClientsSynPlusOne() {
        val reset = TcpResetBuilder.buildResetSegment(incomingSyn(sequenceNumber = 999L))
        assertEquals(1000L, readUInt32(reset, 8))
    }

    @Test
    fun checksumIsInternallyConsistent() {
        val reset = TcpResetBuilder.buildResetSegment(incomingSyn())
        val pseudoHeaderAndSegment = ByteArray(12 + reset.size)
        System.arraycopy(serverAddress, 0, pseudoHeaderAndSegment, 0, 4) // response source = original dest
        System.arraycopy(clientAddress, 0, pseudoHeaderAndSegment, 4, 4)
        pseudoHeaderAndSegment[9] = IpPacketInspector.PROTOCOL_TCP.toByte()
        pseudoHeaderAndSegment[10] = 0
        pseudoHeaderAndSegment[11] = reset.size.toByte()
        System.arraycopy(reset, 0, pseudoHeaderAndSegment, 12, reset.size)

        assertEquals(0, DnsPacketCodec.checksum(pseudoHeaderAndSegment, 0, pseudoHeaderAndSegment.size))
    }

    private fun readUInt16(data: ByteArray, offset: Int): Int =
        ((data[offset].toInt() and 0xFF) shl 8) or (data[offset + 1].toInt() and 0xFF)

    private fun readUInt32(data: ByteArray, offset: Int): Long {
        var value = 0L
        for (i in 0 until 4) value = (value shl 8) or (data[offset + i].toLong() and 0xFF)
        return value
    }
}
