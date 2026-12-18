package com.fperror404.app.security

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class OtpFloodGuardTest {
    private val otpText = "Kode OTP kamu 482913. Jangan berikan kode ini ke siapa pun."

    @Test
    fun recognisesOtpStyleMessages() {
        assertTrue(OtpFloodGuard.looksLikeOtp(otpText))
        assertTrue(OtpFloodGuard.looksLikeOtp("Your verification code is 123456"))
    }

    @Test
    fun ordinaryMessagesAreNotOtpLike() {
        assertFalse(OtpFloodGuard.looksLikeOtp("Halo, apa kabar?"))
        assertFalse(OtpFloodGuard.looksLikeOtp("Besok jam 10 ya, bawa 5000 rupiah"))
        assertFalse(OtpFloodGuard.looksLikeOtp(""))
    }

    @Test
    fun oneOrTwoOtpMessagesAreLeftAlone() {
        val guard = OtpFloodGuard()

        assertNull(guard.evaluate("SHOPEE", otpText, 1_000L))
        assertNull(guard.evaluate("SHOPEE", otpText, 2_000L))
    }

    @Test
    fun otpsFromSeveralServicesTripTheFlood() {
        val guard = OtpFloodGuard()

        assertNull(guard.evaluate("SHOPEE", otpText, 1_000L))
        assertNull(guard.evaluate("GOJEK", otpText, 2_000L))
        assertNull(guard.evaluate("BCA", otpText, 3_000L))
        assertEquals(
            SpamDetectionReason.OTP_FLOOD,
            guard.evaluate("TOKOPEDIA", otpText, 4_000L),
        )
    }

    @Test
    fun repeatedOtpsFromOneServiceTripTheFlood() {
        val guard = OtpFloodGuard()

        repeat(4) { index -> assertNull(guard.evaluate("SHOPEE", otpText, 1_000L + index * 1_000L)) }

        assertEquals(SpamDetectionReason.OTP_FLOOD, guard.evaluate("SHOPEE", otpText, 5_000L))
    }

    @Test
    fun duringTheHoldOnlyOtpLikeOrUnreadableNotificationsAreDismissed() {
        val guard = OtpFloodGuard()
        listOf("SHOPEE", "GOJEK", "BCA", "TOKOPEDIA").forEachIndexed { index, sender ->
            guard.evaluate(sender, otpText, 1_000L + index * 1_000L)
        }

        assertNull(guard.evaluate("Mama", "Besok jadi ya", 6_000L))
        assertEquals(SpamDetectionReason.OTP_FLOOD, guard.evaluate("DANA", otpText, 7_000L))
        assertEquals(SpamDetectionReason.OTP_FLOOD, guard.evaluate("OVO", "", 8_000L))
        assertEquals(
            SpamDetectionReason.OTP_FLOOD,
            guard.evaluate("OVO", "Sensitive notification content hidden", 9_000L),
        )
    }

    @Test
    fun theHoldEnds() {
        val guard = OtpFloodGuard()
        listOf("SHOPEE", "GOJEK", "BCA", "TOKOPEDIA").forEachIndexed { index, sender ->
            guard.evaluate(sender, otpText, 1_000L + index * 1_000L)
        }

        assertNull(guard.evaluate("DANA", otpText, 400_000L))
    }

    @Test
    fun aRedactedBurstFromManySendersIsStillCaught() {
        val guard = OtpFloodGuard()
        val senders = listOf("a", "b", "c", "d", "e", "a", "b", "c")

        senders.take(7).forEachIndexed { index, sender ->
            assertNull(guard.evaluate(sender, "", 1_000L + index * 1_000L))
        }

        assertEquals(SpamDetectionReason.OTP_FLOOD, guard.evaluate(senders[7], "", 8_000L))
    }

    @Test
    fun invalidConfigurationIsRejected() {
        assertThrows(IllegalArgumentException::class.java) { OtpFloodGuard(windowMillis = 0L) }
        assertThrows(IllegalArgumentException::class.java) { OtpFloodGuard(holdMillis = -1L) }
    }
}
