package com.fperror404.app.security

import android.app.Notification
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class GlobalBurstTest {
    @Test
    fun twentiethNotificationFromRotatingSendersInsideThreeSecondsIsFlagged() {
        val engine = SpamDetectionEngine()

        repeat(19) { index ->
            assertNull(engine.detect("Sender $index", "Hi", 1_000L + index))
        }

        assertEquals(
            SpamDetectionReason.GLOBAL_BURST,
            engine.detect("Sender 19", "Hi", 1_019L),
        )
    }

    @Test
    fun genericWhatsAppTitleFloodIsCaughtByTheGlobalWindow() {
        val processor = SpamShieldEventProcessor(SpamDetectionEngine())
        val results = List(25) { index ->
            processor.process(
                SpamShieldEvent(
                    senderLabel = "WhatsApp",
                    text = "",
                    elapsedRealtimeMillis = 1_000L + index,
                ),
            )
        }

        assertTrue(results.take(19).all { it == null })
        assertEquals(SpamDetectionReason.GLOBAL_BURST, results[19])
    }

    @Test
    fun globalWindowExpires() {
        val engine = SpamDetectionEngine()

        repeat(19) { index -> assertNull(engine.detect("Sender $index", "Hi", 1_000L + index)) }

        assertNull(engine.detect("Late sender", "Hi", 10_000L))
    }

    @Test
    fun senderRateLimitStillReportsRateLimitFirst() {
        val engine = SpamDetectionEngine()

        repeat(4) { index -> assertNull(engine.detect("Sender", "Hi", 1_000L + index)) }

        assertEquals(SpamDetectionReason.RATE_LIMIT, engine.detect("Sender", "Hi", 1_005L))
    }

    @Test
    fun invalidGlobalConfigurationIsRejected() {
        assertThrows(IllegalArgumentException::class.java) { SpamDetectionEngine(globalWindowMillis = 0L) }
        assertThrows(IllegalArgumentException::class.java) { SpamDetectionEngine(globalLimit = 0) }
    }
}

class InvisibleTextTest {
    private val engine = SpamDetectionEngine()

    @Test
    fun manyZeroWidthCharactersAreFlagged() {
        assertEquals(
            SpamDetectionReason.INVISIBLE_TEXT,
            engine.detect("Sender", "Hi" + "\u200B".repeat(30), 1_000L),
        )
    }

    @Test
    fun manyBidiControlsAreFlagged() {
        assertEquals(
            SpamDetectionReason.INVISIBLE_TEXT,
            engine.detect("Sender", "Hi" + "\u202E".repeat(10), 1_000L),
        )
    }

    @Test
    fun manyBlankFillersAreFlagged() {
        assertEquals(
            SpamDetectionReason.INVISIBLE_TEXT,
            engine.detect("Sender", "\u3164".repeat(30), 1_000L),
        )
    }

    @Test
    fun excessiveJoinersAreFlagged() {
        assertEquals(
            SpamDetectionReason.INVISIBLE_TEXT,
            engine.detect("Sender", "a" + "\u200D".repeat(60), 1_000L),
        )
    }

    @Test
    fun ordinaryTextWithAFewInvisibleCharactersIsAllowed() {
        val familyEmoji = "\uD83D\uDC68\u200D\uD83D\uDC69\u200D\uD83D\uDC67\u200D\uD83D\uDC66"
        assertNull(engine.detect("Sender", familyEmoji.repeat(5), 1_000L))
        assertNull(engine.detect("Sender", "\u0645\u06CC\u200C\u062E\u0648\u0627\u0647\u0645", 1_100L))
        assertNull(engine.detect("Sender", "abc\u200Edef\u200Fghi", 1_200L))
    }
}

class MultiSurfaceTextTest {
    private fun event(text: String, extras: List<String>) = SpamShieldEvent(
        senderLabel = "Alice",
        text = text,
        elapsedRealtimeMillis = 1_000L,
        extraTexts = extras,
    )

    @Test
    fun oversizedTextHiddenBehindAnEmptyPreviewIsCaught() {
        val processor = SpamShieldEventProcessor(SpamDetectionEngine())

        assertEquals(
            SpamDetectionReason.LONG_MESSAGE,
            processor.process(event("", listOf("a".repeat(600)))),
        )
    }

    @Test
    fun theSameMessageInTwoFieldsIsNotCountedTwice() {
        val engine = SpamDetectionEngine()
        val message = "a".repeat(300)

        assertNull(engine.detect("Alice", listOf(message, message), 1_000L))
    }

    @Test
    fun highestPriorityContentReasonWins() {
        val engine = SpamDetectionEngine()

        assertEquals(
            SpamDetectionReason.LONG_MESSAGE,
            engine.detect("Alice", listOf("Hi" + "\u0301".repeat(12), "a".repeat(501)), 1_000L),
        )
    }

    @Test
    fun aNotificationWithSeveralTextsCountsOnceTowardTheBurstWindow() {
        val engine = SpamDetectionEngine()

        repeat(4) { index ->
            assertNull(engine.detect("Alice", listOf("one", "two", "three"), 1_000L + index))
        }
    }
}

class SmsFilterTest {
    @Test
    fun defaultSmsAppsAreInspected() {
        assertTrue(SpamShieldNotificationFilter.shouldInspectSms("com.google.android.apps.messaging", 0))
        assertTrue(SpamShieldNotificationFilter.shouldInspectSms("com.samsung.android.messaging", 0))
    }

    @Test
    fun otherPackagesAreNotSmsInspected() {
        assertFalse(SpamShieldNotificationFilter.shouldInspectSms("com.whatsapp", 0))
        assertFalse(SpamShieldNotificationFilter.shouldInspectSms("com.example.chat", 0))
        assertFalse(SpamShieldNotificationFilter.shouldInspectSms(null, 0))
    }

    @Test
    fun smsPackagesAreNotTreatedAsWhatsApp() {
        assertFalse(SpamShieldNotificationFilter.shouldInspect("com.google.android.apps.messaging", 0))
    }

    @Test
    fun groupSummaryAndOngoingSmsNotificationsAreSkipped() {
        assertFalse(
            SpamShieldNotificationFilter.shouldInspectSms(
                "com.google.android.apps.messaging",
                Notification.FLAG_GROUP_SUMMARY,
            ),
        )
        assertFalse(
            SpamShieldNotificationFilter.shouldInspectSms(
                "com.google.android.apps.messaging",
                Notification.FLAG_ONGOING_EVENT,
            ),
        )
    }
}
