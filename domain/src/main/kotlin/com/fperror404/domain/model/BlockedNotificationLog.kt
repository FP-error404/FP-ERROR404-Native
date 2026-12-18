package com.fperror404.domain.model

/** A WhatsApp notification that Spam Shield dismissed. Only bounded, sanitized text is kept. */
data class BlockedNotificationLog(
    val id: Long = 0,
    val sender: String,
    val snippet: String,
    val timestamp: Long,
)
