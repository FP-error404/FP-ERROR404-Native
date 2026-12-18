package com.fperror404.app.traffic

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class DnsQuestionReaderTest {
    private fun dnsQueryFor(domain: String): ByteArray {
        val header = ByteArray(12)
        header[5] = 1 // QDCOUNT = 1
        val question = ByteArrayOutputStreamHelper()
        domain.split(".").forEach { label ->
            question.writeByte(label.length)
            question.writeBytes(label.toByteArray(Charsets.US_ASCII))
        }
        question.writeByte(0) // terminating root label
        question.writeShort(1) // QTYPE = A
        question.writeShort(1) // QCLASS = IN
        return header + question.toByteArray()
    }

    @Test
    fun readsASimpleDomainName() {
        val message = dnsQueryFor("ads.example.com")
        assertEquals("ads.example.com", DnsQuestionReader.readQuestionName(message))
    }

    @Test
    fun readsASingleLabelDomain() {
        val message = dnsQueryFor("localhost")
        assertEquals("localhost", DnsQuestionReader.readQuestionName(message))
    }

    @Test
    fun returnsNullForAMessageShorterThanAHeader() {
        assertNull(DnsQuestionReader.readQuestionName(ByteArray(5)))
    }

    @Test
    fun returnsNullWhenQuestionCountIsZero() {
        val header = ByteArray(12) // QDCOUNT defaults to 0
        assertNull(DnsQuestionReader.readQuestionName(header))
    }

    @Test
    fun returnsNullOnACompressionPointerInTheQuestion() {
        val header = ByteArray(12)
        header[5] = 1
        // 0xC0 marks a compression pointer, which this reader deliberately does not follow.
        val message = header + byteArrayOf(0xC0.toByte(), 0x0C)
        assertNull(DnsQuestionReader.readQuestionName(message))
    }

    private class ByteArrayOutputStreamHelper {
        private val buffer = java.io.ByteArrayOutputStream()
        fun writeByte(value: Int) = buffer.write(value and 0xFF)
        fun writeBytes(bytes: ByteArray) = buffer.write(bytes)
        fun writeShort(value: Int) {
            buffer.write((value shr 8) and 0xFF)
            buffer.write(value and 0xFF)
        }
        fun toByteArray(): ByteArray = buffer.toByteArray()
    }
}
