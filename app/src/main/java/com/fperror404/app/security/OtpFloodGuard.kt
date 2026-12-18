package com.fperror404.app.security

import java.util.ArrayDeque
import java.util.Locale

/**
 * Notices an OTP flood — many one-time-code SMS from different services arriving at once — and
 * tells the caller to dismiss those notifications.
 *
 * What this can and cannot do: the codes are requested at other services and delivered by the
 * carrier, so nothing on the phone can stop them from arriving. This only keeps the notification
 * shade from being buried while it lasts. The messages themselves stay in the SMS app.
 *
 * Privacy: message text is inspected in memory and never stored. Only a lowercase sender key and
 * a timestamp are kept, and only for [windowMillis].
 */
class OtpFloodGuard(
    private val windowMillis: Long = DEFAULT_WINDOW_MILLIS,
    private val holdMillis: Long = DEFAULT_HOLD_MILLIS,
) {
    private data class Seen(val senderKey: String, val atMillis: Long, val otpLike: Boolean)

    private val lock = Any()
    private val seen = ArrayDeque<Seen>()
    private var holdUntilMillis = Long.MIN_VALUE

    init {
        require(windowMillis > 0L) { "windowMillis must be positive" }
        require(holdMillis > 0L) { "holdMillis must be positive" }
    }

    /**
     * Returns [SpamDetectionReason.OTP_FLOOD] when this notification should be dismissed, or null
     * to leave it alone. While a flood is being held, only OTP-looking or unreadable (blank or
     * redacted) notifications are dismissed; ordinary readable messages keep showing.
     */
    fun evaluate(sender: String, text: String, nowMillis: Long): SpamDetectionReason? =
        synchronized(lock) {
            prune(nowMillis)

            val otpLike = looksLikeOtp(text)
            val unreadable = isUnreadable(text)
            seen.addLast(Seen(sender.trim().lowercase(Locale.ROOT), nowMillis, otpLike))
            while (seen.size > MAX_TRACKED) seen.removeFirst()

            if (nowMillis >= holdUntilMillis && floodDetected(nowMillis)) {
                holdUntilMillis = nowMillis + holdMillis
            }

            if (nowMillis < holdUntilMillis && (otpLike || unreadable)) {
                SpamDetectionReason.OTP_FLOOD
            } else {
                null
            }
        }

    private fun floodDetected(nowMillis: Long): Boolean {
        val otp = seen.filter { it.otpLike }
        if (otp.size >= OTP_TOTAL_LIMIT && otp.map { it.senderKey }.toSet().size >= OTP_DISTINCT_LIMIT) {
            return true
        }
        if (otp.groupingBy { it.senderKey }.eachCount().values.any { it >= OTP_SINGLE_SENDER_LIMIT }) {
            return true
        }

        // Android 15+ can redact one-time-code text for notification listeners, so also look at
        // the raw shape of the burst: many SMS notifications from many different senders at once.
        val recent = seen.filter { nowMillis - it.atMillis < ANY_BURST_WINDOW_MILLIS }
        return recent.size >= ANY_BURST_LIMIT &&
            recent.map { it.senderKey }.toSet().size >= ANY_BURST_DISTINCT_LIMIT
    }

    private fun prune(nowMillis: Long) {
        while (seen.isNotEmpty() && nowMillis - seen.first().atMillis >= windowMillis) {
            seen.removeFirst()
        }
    }

    internal companion object {
        const val DEFAULT_WINDOW_MILLIS = 120_000L
        const val DEFAULT_HOLD_MILLIS = 300_000L
        private const val MAX_TRACKED = 200
        private const val OTP_TOTAL_LIMIT = 4
        private const val OTP_DISTINCT_LIMIT = 3
        private const val OTP_SINGLE_SENDER_LIMIT = 5
        private const val ANY_BURST_WINDOW_MILLIS = 60_000L
        private const val ANY_BURST_LIMIT = 8
        private const val ANY_BURST_DISTINCT_LIMIT = 5

        private val CODE = Regex("(?<!\\d)\\d{4,8}(?!\\d)")
        private val KEYWORDS = listOf(
            "otp", "kode", "code", "verif", "passcode", "token", "one-time", "one time",
            "sekali pakai", "jangan beri", "jangan bagi", "jangan sebar", "rahasia",
            "do not share", "don't share", "dont share",
        )
        private const val REDACTED_MARKER = "sensitive notification content hidden"

        /** A 4–8 digit code next to a typical OTP phrase, in Indonesian or English. */
        fun looksLikeOtp(text: String): Boolean {
            if (text.isBlank() || !CODE.containsMatchIn(text)) return false
            val lower = text.lowercase(Locale.ROOT)
            return KEYWORDS.any { lower.contains(it) }
        }

        fun isUnreadable(text: String): Boolean =
            text.isBlank() || text.lowercase(Locale.ROOT).contains(REDACTED_MARKER)
    }
}
