package com.fperror404.app.traffic

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DnsResponseValidatorTest {
    private fun message(domain: String, id: Int = 0x1234, response: Boolean = false, questions: Int = 1): ByteArray {
        val header = ByteArray(12)
        header[0] = (id shr 8).toByte()
        header[1] = id.toByte()
        if (response) header[2] = 0x81.toByte() // QR=1, RD=1
        header[5] = questions.toByte()
        val body = java.io.ByteArrayOutputStream()
        domain.split(".").forEach { label ->
            body.write(label.length)
            body.write(label.toByteArray(Charsets.US_ASCII))
        }
        body.write(0)
        body.write(byteArrayOf(0, 1, 0, 1)) // QTYPE=A, QCLASS=IN
        return header + body.toByteArray()
    }

    @Test
    fun acceptsAResponseWithTheSameIdAndQuestion() {
        val query = message("example.com")
        assertTrue(DnsResponseValidator.isMatchingResponse(query, message("example.com", response = true)))
    }

    @Test
    fun acceptsAResponseThatChangesOnlyTheLetterCaseOfTheName() {
        val query = message("example.com")
        assertTrue(DnsResponseValidator.isMatchingResponse(query, message("ExAmPle.CoM", response = true)))
    }

    @Test
    fun rejectsAResponseWithADifferentTransactionId() {
        val query = message("example.com", id = 0x1234)
        assertFalse(DnsResponseValidator.isMatchingResponse(query, message("example.com", id = 0x4321, response = true)))
    }

    @Test
    fun rejectsADatagramThatIsAQueryNotAResponse() {
        val query = message("example.com")
        assertFalse(DnsResponseValidator.isMatchingResponse(query, message("example.com", response = false)))
    }

    @Test
    fun rejectsAResponseToADifferentQuestion() {
        val query = message("example.com")
        assertFalse(DnsResponseValidator.isMatchingResponse(query, message("evil.example.net", response = true)))
    }

    @Test
    fun rejectsTruncatedOrEmptyMessages() {
        val query = message("example.com")
        assertFalse(DnsResponseValidator.isMatchingResponse(query, ByteArray(0)))
        assertFalse(DnsResponseValidator.isMatchingResponse(query, ByteArray(11)))
        assertFalse(DnsResponseValidator.isMatchingResponse(ByteArray(4), message("example.com", response = true)))
    }

    @Test
    fun rejectsAQuestionSectionThatRunsPastTheEndOfTheMessage() {
        val query = message("example.com")
        val truncated = message("example.com", response = true).copyOfRange(0, 20)
        assertFalse(DnsResponseValidator.isMatchingResponse(query, truncated))
    }
}
