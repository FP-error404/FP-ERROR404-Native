package com.fperror404.app.security

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test

class SpamDetectionEngineTest {
    @Test
    fun longMessageIsFlagged() {
        val engine = SpamDetectionEngine()

        val result = engine.detect(
            sender = "Sender",
            text = "a".repeat(501),
            elapsedRealtimeMillis = 1_000L,
        )

        assertEquals(SpamDetectionReason.LONG_MESSAGE, result)
    }

    @Test
    fun exactlyFiveHundredCharactersAreAllowed() {
        val engine = SpamDetectionEngine()

        val result = engine.detect(
            sender = "Sender",
            text = "a".repeat(500),
            elapsedRealtimeMillis = 1_000L,
        )

        assertNull(result)
    }

    @Test
    fun fifthNotificationFromSameSenderInsideTwoSecondsIsFlagged() {
        val engine = SpamDetectionEngine()

        repeat(4) { index ->
            assertNull(
                engine.detect(
                    sender = "Sender",
                    text = "Hello",
                    elapsedRealtimeMillis = 1_000L + (index * 200L),
                ),
            )
        }

        val result = engine.detect(
            sender = "Sender",
            text = "Hello again",
            elapsedRealtimeMillis = 1_800L,
        )

        assertEquals(SpamDetectionReason.RATE_LIMIT, result)
    }

    @Test
    fun zalgoLikeStackedCombiningMarksAreFlagged() {
        val engine = SpamDetectionEngine()

        val result = engine.detect(
            sender = "Sender",
            text = "Hi" + "\u0301".repeat(12),
            elapsedRealtimeMillis = 1_000L,
        )

        assertEquals(SpamDetectionReason.ZALGO_TEXT, result)
    }

    @Test
    fun ordinaryTextAndNormalDiacriticsAreAllowed() {
        val engine = SpamDetectionEngine()

        assertNull(engine.detect("Sender", "Assalamu'alaikum", 1_000L))
        assertNull(engine.detect("Sender", "Café, déjà vu", 1_100L))
        assertNull(engine.detect("Sender", "عَلَيْكُم", 1_200L))
    }

    @Test
    fun rateLimitStateIsIndependentPerSender() {
        val engine = SpamDetectionEngine()

        repeat(4) { index ->
            assertNull(engine.detect("Alice", "Hi", 1_000L + index))
        }
        assertNull(engine.detect("Bob", "Hi", 1_004L))
    }

    @Test
    fun blankSenderDoesNotUseSharedRateLimitBucket() {
        val engine = SpamDetectionEngine()

        repeat(8) { index ->
            assertNull(engine.detect("", "Hi", 1_000L + index))
        }
    }

    @Test
    fun emptyPreviewNotificationsStillCountTowardBurst() {
        val engine = SpamDetectionEngine()

        repeat(4) { index ->
            assertNull(engine.detect("Sender", "", 1_000L + (index * 100L)))
        }

        assertEquals(
            SpamDetectionReason.RATE_LIMIT,
            engine.detect("Sender", "", 1_400L),
        )
    }

    @Test
    fun mixedEmptyAndNormalPreviewsShareTheSameBurstWindow() {
        val engine = SpamDetectionEngine()

        assertNull(engine.detect("Sender", "", 1_000L))
        assertNull(engine.detect("Sender", "Hello", 1_100L))
        assertNull(engine.detect("Sender", "", 1_200L))
        assertNull(engine.detect("Sender", "Hello", 1_300L))

        assertEquals(SpamDetectionReason.RATE_LIMIT, engine.detect("Sender", "Hi", 1_400L))
    }

    @Test
    fun contentFlaggedMessagesCountTowardBurstWindow() {
        val engine = SpamDetectionEngine()

        assertEquals(
            SpamDetectionReason.LONG_MESSAGE,
            engine.detect("Sender", "a".repeat(501), 1_000L),
        )
        assertEquals(
            SpamDetectionReason.ZALGO_TEXT,
            engine.detect("Sender", "Hi" + "\u0301".repeat(12), 1_100L),
        )
        assertNull(engine.detect("Sender", "Hello", 1_200L))
        assertNull(engine.detect("Sender", "Hello", 1_300L))

        // Fifth event inside the window: the earlier flagged events were counted too.
        assertEquals(SpamDetectionReason.RATE_LIMIT, engine.detect("Sender", "Hello", 1_400L))
    }

    @Test
    fun contentReasonWinsOverRateLimitOnTheSameEvent() {
        val engine = SpamDetectionEngine()
        repeat(4) { index -> engine.detect("Sender", "Hello", 1_000L + index) }

        assertEquals(
            SpamDetectionReason.LONG_MESSAGE,
            engine.detect("Sender", "a".repeat(501), 1_010L),
        )
    }

    @Test
    fun eventsOutsideTheWindowAreNotCounted() {
        val engine = SpamDetectionEngine()

        repeat(4) { index -> assertNull(engine.detect("Sender", "", 1_000L + index)) }

        assertNull(engine.detect("Sender", "", 3_500L))
    }

    @Test
    fun invalidConfigurationIsRejected() {
        assertThrows(IllegalArgumentException::class.java) { SpamDetectionEngine(rateWindowMillis = 0L) }
        assertThrows(IllegalArgumentException::class.java) { SpamDetectionEngine(rateWindowMillis = -5L) }
        assertThrows(IllegalArgumentException::class.java) { SpamDetectionEngine(rateLimit = 0) }
        assertThrows(IllegalArgumentException::class.java) { SpamDetectionEngine(rateLimit = -1) }
    }
}
