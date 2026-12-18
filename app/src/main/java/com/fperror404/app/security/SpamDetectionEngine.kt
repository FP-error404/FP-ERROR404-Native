package com.fperror404.app.security

import java.util.ArrayDeque
import java.util.LinkedHashMap
import java.util.Locale

/**
 * Declaration order is also the priority order of the content reasons: when several pieces of a
 * notification trip different content rules, the lowest ordinal is the one reported.
 */
enum class SpamDetectionReason {
    LONG_MESSAGE,
    RATE_LIMIT,
    ZALGO_TEXT,
    INVISIBLE_TEXT,
    GLOBAL_BURST,
    OTP_FLOOD,
}

/**
 * Lightweight in-memory rules for WhatsApp notification metadata.
 *
 * The sender label is derived from Notification.EXTRA_TITLE and may represent a group
 * title or a generic label rather than an individual account.
 *
 * Besides the per-sender burst window there is a global burst window across every sender, so an
 * attacker that rotates sender names (or a flood that only shows the generic "WhatsApp" title)
 * cannot slip under the per-sender limit.
 */
class SpamDetectionEngine(
    private val rateWindowMillis: Long = DEFAULT_RATE_WINDOW_MILLIS,
    private val rateLimit: Int = DEFAULT_RATE_LIMIT,
    private val globalWindowMillis: Long = DEFAULT_GLOBAL_WINDOW_MILLIS,
    private val globalLimit: Int = DEFAULT_GLOBAL_LIMIT,
) {
    private val lock = Any()
    private val senderEvents = LinkedHashMap<String, ArrayDeque<Long>>()
    private val globalEvents = ArrayDeque<Long>()

    init {
        require(rateWindowMillis > 0L) { "rateWindowMillis must be positive" }
        require(rateLimit > 0) { "rateLimit must be positive" }
        require(globalWindowMillis > 0L) { "globalWindowMillis must be positive" }
        require(globalLimit > 0) { "globalLimit must be positive" }
    }

    fun detect(
        sender: String,
        text: String,
        elapsedRealtimeMillis: Long,
    ): SpamDetectionReason? = detect(sender, listOf(text), elapsedRealtimeMillis)

    /**
     * Burst accounting and content rules are independent: every notification is counted toward
     * the sender's rate window and the global window first (even when it has no preview text or
     * is also flagged by a content rule), then the content rules decide which reason is reported.
     *
     * [texts] holds every text surface of one notification (preview text, expanded text, each
     * MessagingStyle message). Each piece is judged on its own so that the same message appearing
     * in two fields is never counted as one oversized message.
     */
    fun detect(
        sender: String,
        texts: List<String>,
        elapsedRealtimeMillis: Long,
    ): SpamDetectionReason? {
        val rateLimited = recordAndCheckRate(sender, elapsedRealtimeMillis)
        val globalBurst = recordAndCheckGlobal(elapsedRealtimeMillis)

        val contentReason = texts
            .mapNotNull { contentReasonFor(it) }
            .minByOrNull { it.ordinal }
        if (contentReason != null) return contentReason

        return when {
            rateLimited -> SpamDetectionReason.RATE_LIMIT
            globalBurst -> SpamDetectionReason.GLOBAL_BURST
            else -> null
        }
    }

    private fun contentReasonFor(text: String): SpamDetectionReason? {
        if (text.isEmpty()) return null
        if (text.codePointCount(0, text.length) > MAX_MESSAGE_CODE_POINTS) {
            return SpamDetectionReason.LONG_MESSAGE
        }
        if (isZalgoLike(text)) return SpamDetectionReason.ZALGO_TEXT
        if (isInvisibleFlood(text)) return SpamDetectionReason.INVISIBLE_TEXT
        return null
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

    /** Same sliding window as the per-sender one, but shared by every sender (blank included). */
    private fun recordAndCheckGlobal(elapsedRealtimeMillis: Long): Boolean =
        synchronized(lock) {
            while (globalEvents.isNotEmpty() &&
                elapsedRealtimeMillis - globalEvents.first() >= globalWindowMillis
            ) {
                globalEvents.removeFirst()
            }
            globalEvents.addLast(elapsedRealtimeMillis)

            val isBurst = globalEvents.size >= globalLimit
            while (globalEvents.size > globalLimit) {
                globalEvents.removeFirst()
            }
            isBurst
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

    /**
     * Text that is mostly made of characters that draw nothing: zero-width and other "format"
     * characters, explicit bidi controls, and blank filler glyphs. Ordinary text — including
     * emoji ZWJ sequences, Persian ZWNJ and the occasional LRM/RLM — stays far below the limits.
     */
    private fun isInvisibleFlood(text: String): Boolean {
        var index = 0
        var invisible = 0
        var bidi = 0
        var joiners = 0

        while (index < text.length) {
            val codePoint = text.codePointAt(index)
            when {
                codePoint == ZWNJ || codePoint == ZWJ -> joiners += 1
                isBidiControl(codePoint) -> {
                    bidi += 1
                    invisible += 1
                }
                Character.getType(codePoint) == Character.FORMAT.toInt() ||
                    codePoint in BLANK_FILLERS -> invisible += 1
            }
            index += Character.charCount(codePoint)
        }

        return invisible >= MIN_INVISIBLE_CHARS ||
            bidi >= MIN_BIDI_CONTROLS ||
            joiners >= MIN_JOINERS
    }

    private fun isBidiControl(codePoint: Int): Boolean =
        codePoint in 0x202A..0x202E || codePoint in 0x2066..0x2069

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
        const val DEFAULT_GLOBAL_WINDOW_MILLIS = 3_000L
        const val DEFAULT_GLOBAL_LIMIT = 20
        const val MAX_MESSAGE_CODE_POINTS = 500
        const val MIN_ZALGO_MARKS = 8
        const val MIN_CONSECUTIVE_MARKS = 5
        const val MIN_INVISIBLE_CHARS = 24
        const val MIN_BIDI_CONTROLS = 8
        const val MIN_JOINERS = 60
        const val MAX_TRACKED_SENDERS = 200
        const val ZWNJ = 0x200C
        const val ZWJ = 0x200D

        // Hangul fillers and the blank Braille cell: they render as empty space.
        val BLANK_FILLERS = setOf(0x115F, 0x1160, 0x2800, 0x3164, 0xFFA0)
    }
}
