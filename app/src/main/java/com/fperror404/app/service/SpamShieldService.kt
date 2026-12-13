package com.fperror404.app.service

import android.app.Notification
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.os.SystemClock
import com.fperror404.app.FPError404Application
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
 * Filters only WhatsApp notifications. It cannot stop WhatsApp from receiving or processing
 * messages; it can only dismiss matching notifications after Android posts them.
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
        val notificationFlags = runCatching { sbn.notification.flags }.getOrDefault(0)
        if (!SpamShieldNotificationFilter.shouldInspect(sbn.packageName, notificationFlags)) return

        val extras = runCatching { sbn.notification.extras }.getOrNull() ?: return
        // Hidden previews leave this empty. The notification is still processed so that it
        // counts toward the sender's burst window; text-based rules simply have nothing to inspect.
        val messageText = runCatching {
            extras.getCharSequence(Notification.EXTRA_TEXT)?.toString().orEmpty()
        }.getOrDefault("")

        val senderLabel = runCatching {
            extras.getCharSequence(Notification.EXTRA_TITLE)?.toString()?.trim().orEmpty()
        }.getOrDefault("")
        val app = application as? FPError404Application ?: return
        val reason = app.container.spamShieldEventProcessor.process(
            SpamShieldEvent(
                senderLabel = senderLabel,
                text = messageText,
                elapsedRealtimeMillis = SystemClock.elapsedRealtime(),
            ),
        )
        if (reason == null) return

        runCatching {
            cancelNotification(sbn.key)
        }

        val safeSender = sanitizeSender(senderLabel).ifBlank { UNKNOWN_SENDER }
        val safeSnippet = sanitizeSnippet(messageText)
        val timestamp = System.currentTimeMillis()

        blockedLogQueue.trySend(
            BlockedNotificationLog(
                sender = safeSender,
                snippet = safeSnippet.ifBlank { "[filtered notification]" },
                timestamp = timestamp,
            ),
        )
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

    private fun sanitizeSender(value: String): String =
        truncateCodePoints(
            value.filterNot { Character.isISOControl(it) }.trim(),
            MAX_SENDER_LENGTH,
        )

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
            if (!isCombiningMark && !Character.isISOControl(codePoint)) {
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

    private companion object {
        const val UNKNOWN_SENDER = "Unknown sender"
        const val MAX_SENDER_LENGTH = 80
        const val MAX_SNIPPET_LENGTH = 80
        const val LOG_QUEUE_CAPACITY = 64
        const val LOG_WRITE_TIMEOUT_MILLIS = 3_000L
        val WHITESPACE = Regex("\\s+")
    }
}
