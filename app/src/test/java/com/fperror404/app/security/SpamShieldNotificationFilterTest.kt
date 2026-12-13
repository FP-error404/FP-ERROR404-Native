package com.fperror404.app.security

import android.app.Notification
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SpamShieldNotificationFilterTest {
    @Test
    fun whatsappNotificationsAreInspected() {
        assertTrue(SpamShieldNotificationFilter.shouldInspect("com.whatsapp", 0))
    }

    @Test
    fun otherPackagesAreIgnored() {
        assertFalse(SpamShieldNotificationFilter.shouldInspect("com.example.chat", 0))
        assertFalse(SpamShieldNotificationFilter.shouldInspect(null, 0))
    }

    @Test
    fun groupSummaryAndOngoingNotificationsAreSkipped() {
        assertFalse(
            SpamShieldNotificationFilter.shouldInspect("com.whatsapp", Notification.FLAG_GROUP_SUMMARY),
        )
        assertFalse(
            SpamShieldNotificationFilter.shouldInspect("com.whatsapp", Notification.FLAG_ONGOING_EVENT),
        )
    }
}

class SpamShieldEventProcessorBurstTest {
    private fun event(title: String, text: String, at: Long) =
        SpamShieldEvent(senderLabel = title, text = text, elapsedRealtimeMillis = at)

    @Test
    fun emptyPreviewBurstFromSameTitleIsBlocked() {
        val processor = SpamShieldEventProcessor(SpamDetectionEngine())

        repeat(4) { index ->
            assertTrue(processor.process(event("Alice", "", 1_000L + index)) == null)
        }

        assertTrue(processor.process(event("Alice", "", 1_010L)) == SpamDetectionReason.RATE_LIMIT)
    }

    @Test
    fun genericWhatsAppTitleIsNeverGroupedIntoOneBucket() {
        val processor = SpamShieldEventProcessor(SpamDetectionEngine())

        repeat(10) { index ->
            assertTrue(processor.process(event("WhatsApp", "", 1_000L + index)) == null)
        }
    }
}
