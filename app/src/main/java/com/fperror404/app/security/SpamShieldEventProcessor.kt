package com.fperror404.app.security

/**
 * Minimal notification payload consumed by the same rule processor for both real
 * Android notifications and synthetic developer-test events.
 */
data class SpamShieldEvent(
    val senderLabel: String,
    val text: String,
    val elapsedRealtimeMillis: Long,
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
            text = event.text,
            elapsedRealtimeMillis = event.elapsedRealtimeMillis,
        )
    }

    private companion object {
        const val WHATSAPP_GENERIC_TITLE = "WhatsApp"
    }
}
