package com.fperror404.app.service

import android.app.Notification
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import com.fperror404.app.FPError404Application
import com.fperror404.app.security.SpamDetectionReason
import com.fperror404.app.security.SpamShieldEvent
import com.fperror404.app.security.SpamShieldNotificationFilter
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.channels.Channel

/**
 * Filters WhatsApp notifications, and watches the default SMS apps only for an OTP flood. It
 * cannot stop WhatsApp from receiving or processing messages, and it cannot stop an SMS from
 * arriving; it can only dismiss matching notifications after Android posts them.
 */
class SpamShieldService : NotificationListenerService() {
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val blockedLogQueue = Channel<BlockedNotificationLog>(
        capacity = LOG_QUEUE_CAPACITY,
        onBufferOverflow = BufferOverflow.DROP_OLDEST,
    )
    private var logConsumerJob: Job? = null

    override fun onCreate() {
        super.onCreate()
        logConsumerJob = serviceScope.launch {
            val app = application as? FPError404Application ?: return@launch
            for (entry in blockedLogQueue) {
                try {
                    // A slow database write must not stall queue draining forever during teardown.
                    withTimeout(LOG_WRITE_TIMEOUT_MILLIS) {
                        app.container.spamLogRepository.recordBlocked(
                            sender = entry.sender,
                            snippet = entry.snippet,
                            timestamp = entry.timestamp,
                        )
                    }
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    // Keep consuming later entries; one failed record must not poison the queue.
                }
            }
        }
    }

    override fun onNotificationPosted(sbn: StatusBarNotification) {
        val packageName = sbn.packageName
        val notificationFlags = runCatching { sbn.notification.flags }.getOrDefault(0)
        when {
            SpamShieldNotificationFilter.shouldInspect(packageName, notificationFlags) ->
                handleWhatsApp(sbn)
            SpamShieldNotificationFilter.shouldInspectSms(packageName, notificationFlags) ->
                handleSms(sbn)
        }
    }

    private fun handleWhatsApp(sbn: StatusBarNotification) {
        val extras = runCatching { sbn.notification.extras }.getOrNull() ?: return
        // Hidden previews leave this empty. The notification is still processed so that it
        // counts toward the sender's burst window; text-based rules simply have nothing to inspect.
        val messageText = readText(extras, Notification.EXTRA_TEXT)
        val senderLabel = runCatching {
            extras.getCharSequence(Notification.EXTRA_TITLE)?.toString()?.trim().orEmpty()
        }.getOrDefault("")
        // The preview line can be shorter than what the chat really holds, so every other text
        // surface of the same notification is inspected too.
        val extraTexts = collectExtraTexts(extras, messageText)

        val app = application as? FPError404Application ?: return
        val reason = app.container.spamShieldEventProcessor.process(
            SpamShieldEvent(
                senderLabel = senderLabel,
                text = messageText,
                elapsedRealtimeMillis = SystemClock.elapsedRealtime(),
                extraTexts = extraTexts,
            ),
        )
        if (reason == null) return

        runCatching {
            cancelNotification(sbn.key)
        }

        val snippetSource = messageText.ifBlank { extraTexts.firstOrNull().orEmpty() }
        val safeSnippet = sanitizeSnippet(snippetSource)
        enqueueLog(
            sender = senderLabel,
            snippet = "[${reason.logTag()}] ${safeSnippet.ifBlank { "filtered notification" }}",
        )
    }

    /**
     * SMS apps are watched only to notice an OTP flood. The text is judged in memory and never
     * stored; the log entry carries a fixed placeholder instead of the message.
     */
    private fun handleSms(sbn: StatusBarNotification) {
        val extras = runCatching { sbn.notification.extras }.getOrNull() ?: return
        val senderLabel = runCatching {
            extras.getCharSequence(Notification.EXTRA_TITLE)?.toString()?.trim().orEmpty()
        }.getOrDefault("")
        val text = readText(extras, Notification.EXTRA_TEXT)

        val app = application as? FPError404Application ?: return
        val reason = app.container.otpFloodGuard.evaluate(
            sender = senderLabel,
            text = text,
            nowMillis = SystemClock.elapsedRealtime(),
        ) ?: return

        // OTPs guard account access: keep them visible unless the user opted into strict mode.
        val strict = getSharedPreferences(PREFS_NAME, MODE_PRIVATE).getBoolean(KEY_STRICT_SMS, false)
        if (strict) runCatching { cancelNotification(sbn.key) }
        enqueueLog(
            sender = senderLabel,
            snippet = "[${reason.logTag()}] " +
                if (strict) SMS_HIDDEN_PLACEHOLDER else "OTP flood detected, notification kept",
        )
    }

    private fun enqueueLog(sender: String, snippet: String) {
        blockedLogQueue.trySend(
            BlockedNotificationLog(
                sender = sanitizeSender(sender).ifBlank { UNKNOWN_SENDER },
                snippet = truncateCodePoints(snippet, MAX_SNIPPET_LENGTH),
                timestamp = System.currentTimeMillis(),
            ),
        )
    }

    private fun readText(extras: Bundle, key: String): String =
        runCatching {
            extras.getCharSequence(key)?.toString().orEmpty().take(MAX_INSPECT_CHARS)
        }.getOrDefault("")

    private fun collectExtraTexts(extras: Bundle, primary: String): List<String> {
        val collected = LinkedHashSet<String>()

        fun add(value: CharSequence?) {
            if (value == null || collected.size >= MAX_EXTRA_TEXTS) return
            val text = runCatching { value.toString().take(MAX_INSPECT_CHARS) }.getOrNull() ?: return
            if (text.isNotEmpty() && text != primary) collected.add(text)
        }

        runCatching { add(extras.getCharSequence(Notification.EXTRA_BIG_TEXT)) }
        runCatching { extras.getCharSequenceArray(Notification.EXTRA_TEXT_LINES)?.forEach { add(it) } }
        runCatching { messagingTexts(extras).forEach { add(it) } }
        return collected.toList()
    }

    /** MessagingStyle keeps each unread message of a chat as a Bundle with a "text" entry. */
    @Suppress("DEPRECATION")
    private fun messagingTexts(extras: Bundle): List<CharSequence> {
        val bundles: List<Bundle> = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            extras.getParcelableArray(Notification.EXTRA_MESSAGES, Bundle::class.java)
                ?.filterNotNull()
                .orEmpty()
        } else {
            extras.getParcelableArray(Notification.EXTRA_MESSAGES)
                ?.filterIsInstance<Bundle>()
                .orEmpty()
        }
        return bundles.mapNotNull { it.getCharSequence(MESSAGE_TEXT_KEY) }
    }

    override fun onDestroy() {
        // Closing the channel lets the consumer finish all buffered records. Do not cancel its
        // parent scope here; cancellation would discard queued audit entries before Room commits.
        blockedLogQueue.close()
        val consumer = logConsumerJob
        if (consumer == null) {
            serviceScope.cancel()
        } else {
            consumer.invokeOnCompletion { serviceScope.cancel() }
        }
        super.onDestroy()
    }

    private fun SpamDetectionReason.logTag(): String = when (this) {
        SpamDetectionReason.LONG_MESSAGE -> "LONG"
        SpamDetectionReason.RATE_LIMIT -> "RATE"
        SpamDetectionReason.ZALGO_TEXT -> "ZALGO"
        SpamDetectionReason.INVISIBLE_TEXT -> "INVIS"
        SpamDetectionReason.GLOBAL_BURST -> "BURST"
        SpamDetectionReason.OTP_FLOOD -> "OTP"
    }

    /** Control and "format" characters (bidi overrides, zero-width) never belong in a log label. */
    private fun isInvisibleControl(codePoint: Int): Boolean =
        Character.isISOControl(codePoint) ||
            Character.getType(codePoint) == Character.FORMAT.toInt()

    private fun sanitizeSender(value: String): String {
        val output = StringBuilder()
        var index = 0
        while (index < value.length) {
            val codePoint = value.codePointAt(index)
            if (!isInvisibleControl(codePoint)) output.appendCodePoint(codePoint)
            index += Character.charCount(codePoint)
        }
        return truncateCodePoints(output.toString().trim(), MAX_SENDER_LENGTH)
    }

    private fun sanitizeSnippet(value: String): String {
        val output = StringBuilder()
        var index = 0
        while (index < value.length) {
            val codePoint = value.codePointAt(index)
            val type = Character.getType(codePoint)
            val isCombiningMark =
                type == Character.NON_SPACING_MARK.toInt() ||
                    type == Character.COMBINING_SPACING_MARK.toInt() ||
                    type == Character.ENCLOSING_MARK.toInt()
            if (!isCombiningMark && !isInvisibleControl(codePoint)) {
                output.appendCodePoint(codePoint)
            }
            index += Character.charCount(codePoint)
        }
        return truncateCodePoints(
            output.toString().replace(WHITESPACE, " ").trim(),
            MAX_SNIPPET_LENGTH,
        )
    }

    private fun truncateCodePoints(value: String, maxCodePoints: Int): String {
        val count = value.codePointCount(0, value.length)
        if (count <= maxCodePoints) return value
        val endIndex = value.offsetByCodePoints(0, maxCodePoints)
        return value.substring(0, endIndex)
    }

    private data class BlockedNotificationLog(
        val sender: String,
        val snippet: String,
        val timestamp: Long,
    )

    companion object {
        const val PREFS_NAME = "spam_shield"
        const val KEY_STRICT_SMS = "strict_sms_dismiss"

        private const val UNKNOWN_SENDER = "Unknown sender"
        private const val SMS_HIDDEN_PLACEHOLDER = "SMS content hidden (OTP flood)"
        private const val MESSAGE_TEXT_KEY = "text"
        private const val MAX_SENDER_LENGTH = 80
        private const val MAX_SNIPPET_LENGTH = 80
        private const val MAX_INSPECT_CHARS = 20_000
        private const val MAX_EXTRA_TEXTS = 16
        private const val LOG_QUEUE_CAPACITY = 64
        private const val LOG_WRITE_TIMEOUT_MILLIS = 3_000L
        private val WHITESPACE = Regex("\\s+")
    }
}
