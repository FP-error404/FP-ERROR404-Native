package com.fperror404.app.security

/**
 * Minimal notification payload consumed by the same rule processor for both real
 * Android notifications and synthetic developer-test events.
 *
 * [text] is the preview line; [extraTexts] carries the other text surfaces of the same
 * notification (expanded text, text lines, MessagingStyle messages) so oversized or invisible
 * payloads cannot hide behind a truncated preview.
 */
data class SpamShieldEvent(
    val senderLabel: String,
    val text: String,
    val elapsedRealtimeMillis: Long,
    val extraTexts: List<String> = emptyList(),
)

/** Explicit name for synthetic payloads created by the developer stress harness. */
typealias MockNotificationEvent = SpamShieldEvent

/** Shared decision stage used by SpamShieldService and the isolated stress-test engine. */
class SpamShieldEventProcessor(
    private val detectionEngine: SpamDetectionEngine,
) {
    fun process(event: SpamShieldEvent): SpamDetectionReason? {
        val rateLimitKey = event.senderLabel.takeUnless {
            it.isBlank() || it.equals(WHATSAPP_GENERIC_TITLE, ignoreCase = true)
        }.orEmpty()

        return detectionEngine.detect(
            sender = rateLimitKey,
            texts = listOf(event.text) + event.extraTexts,
            elapsedRealtimeMillis = event.elapsedRealtimeMillis,
        )
    }

    private companion object {
        const val WHATSAPP_GENERIC_TITLE = "WhatsApp"
    }
}
