package com.fperror404.app.security

import java.util.ArrayDeque
import java.util.LinkedHashMap
import java.util.Locale

enum class SpamDetectionReason {
    LONG_MESSAGE,
    RATE_LIMIT,
    ZALGO_TEXT,
}

/**
 * Lightweight in-memory rules for WhatsApp notification metadata.
 *
 * The sender label is derived from Notification.EXTRA_TITLE and may represent a group
 * title or a generic label rather than an individual account.
 */
class SpamDetectionEngine(
    private val rateWindowMillis: Long = DEFAULT_RATE_WINDOW_MILLIS,
    private val rateLimit: Int = DEFAULT_RATE_LIMIT,
) {
    private val lock = Any()
    private val senderEvents = LinkedHashMap<String, ArrayDeque<Long>>()

    init {
        require(rateWindowMillis > 0L) { "rateWindowMillis must be positive" }
        require(rateLimit > 0) { "rateLimit must be positive" }
    }

    /**
     * Burst accounting and content rules are independent: every notification is counted toward
     * the sender's rate window first (even when it has no preview text or is also flagged by a
     * content rule), then the content rules decide which reason is reported.
     */
    fun detect(
        sender: String,
        text: String,
        elapsedRealtimeMillis: Long,
    ): SpamDetectionReason? {
        val rateLimited = recordAndCheckRate(sender, elapsedRealtimeMillis)

        if (text.codePointCount(0, text.length) > MAX_MESSAGE_CODE_POINTS) {
            return SpamDetectionReason.LONG_MESSAGE
        }
        if (isZalgoLike(text)) {
            return SpamDetectionReason.ZALGO_TEXT
        }
        return if (rateLimited) SpamDetectionReason.RATE_LIMIT else null
    }

    /** Returns true when this event is the one that reaches the burst limit inside the window. */
    private fun recordAndCheckRate(sender: String, elapsedRealtimeMillis: Long): Boolean {
        val senderKey = sender.trim().lowercase(Locale.ROOT)
        if (senderKey.isEmpty()) return false

        return synchronized(lock) {
            val events = senderEvents.getOrPut(senderKey) { ArrayDeque() }
            while (events.isNotEmpty() &&
                elapsedRealtimeMillis - events.first() >= rateWindowMillis
            ) {
                events.removeFirst()
            }
            events.addLast(elapsedRealtimeMillis)

            val isRateLimited = events.size >= rateLimit
            while (events.size > rateLimit) {
                events.removeFirst()
            }
            pruneStaleSenders(elapsedRealtimeMillis)
            isRateLimited
        }
    }

    private fun isZalgoLike(text: String): Boolean {
        if (text.isEmpty()) return false

        var index = 0
        var markCount = 0
        var consecutiveMarks = 0
        var maxConsecutiveMarks = 0

        while (index < text.length) {
            val codePoint = text.codePointAt(index)
            val type = Character.getType(codePoint)
            val isCombiningMark =
                type == Character.NON_SPACING_MARK.toInt() ||
                    type == Character.COMBINING_SPACING_MARK.toInt() ||
                    type == Character.ENCLOSING_MARK.toInt()

            if (isCombiningMark) {
                markCount += 1
                consecutiveMarks += 1
                if (consecutiveMarks > maxConsecutiveMarks) {
                    maxConsecutiveMarks = consecutiveMarks
                }
            } else {
                consecutiveMarks = 0
            }
            index += Character.charCount(codePoint)
        }

        return markCount >= MIN_ZALGO_MARKS &&
            maxConsecutiveMarks >= MIN_CONSECUTIVE_MARKS
    }

    private fun pruneStaleSenders(nowMillis: Long) {
        val iterator = senderEvents.entries.iterator()
        while (iterator.hasNext()) {
            val events = iterator.next().value
            while (events.isNotEmpty() && nowMillis - events.first() >= rateWindowMillis) {
                events.removeFirst()
            }
            if (events.isEmpty()) iterator.remove()
        }

        while (senderEvents.size > MAX_TRACKED_SENDERS) {
            val oldestKey = senderEvents.entries.iterator().next().key
            senderEvents.remove(oldestKey)
        }
    }

    private companion object {
        const val DEFAULT_RATE_WINDOW_MILLIS = 2_000L
        const val DEFAULT_RATE_LIMIT = 5
        const val MAX_MESSAGE_CODE_POINTS = 500
        const val MIN_ZALGO_MARKS = 8
        const val MIN_CONSECUTIVE_MARKS = 5
        const val MAX_TRACKED_SENDERS = 200
    }
}
