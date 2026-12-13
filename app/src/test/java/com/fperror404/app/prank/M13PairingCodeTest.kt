package com.fperror404.app.prank

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class M13PairingCodeTest {
    private val token = "A".repeat(32)
    private val certificate = byteArrayOf(1, 2, 3, 4, 5)

    @Test
    fun codeRoundTripsThroughParse() {
        val created = M13PairingCode.create(token, certificate)

        val parsed = M13PairingCode.parse(created.code)

        assertNotNull(parsed)
        assertEquals(token, parsed!!.token)
        assertEquals(created.code, parsed.code)
        assertEquals(43, created.code.substringAfterLast('.').length)
    }

    @Test
    fun parseTrimsWhitespace() {
        val created = M13PairingCode.create(token, certificate)

        assertNotNull(M13PairingCode.parse("  ${created.code}\n"))
    }

    @Test
    fun parseRejectsMalformedCodes() {
        val pin = M13PairingCode.pinOf(certificate)

        assertNull(M13PairingCode.parse(""))
        assertNull(M13PairingCode.parse(token)) // no pin
        assertNull(M13PairingCode.parse("$token.")) // empty pin
        assertNull(M13PairingCode.parse(".$pin")) // empty token
        assertNull(M13PairingCode.parse("short.$pin")) // token too short
        assertNull(M13PairingCode.parse("$token.${pin.dropLast(1)}")) // pin too short
        assertNull(M13PairingCode.parse("$token.${pin}x")) // pin too long
        assertNull(M13PairingCode.parse("${token.dropLast(1)}!.$pin")) // not Base64URL
    }

    @Test
    fun createRejectsShortOrNonBase64Tokens() {
        assertThrows(IllegalArgumentException::class.java) { M13PairingCode.create("short", certificate) }
        assertThrows(IllegalArgumentException::class.java) {
            M13PairingCode.create("!".repeat(32), certificate)
        }
    }

    @Test
    fun matchesOnlyTheCertificateItWasCreatedFor() {
        val code = M13PairingCode.create(token, certificate)

        assertTrue(code.matchesCertificate(certificate))
        assertFalse(code.matchesCertificate(byteArrayOf(9, 9, 9)))
    }

    @Test
    fun parsedCodeKeepsTheCertificatePin() {
        val parsed = M13PairingCode.parse(M13PairingCode.create(token, certificate).code)!!

        assertTrue(parsed.matchesCertificate(certificate))
        assertFalse(parsed.matchesCertificate(byteArrayOf(0)))
    }
}
