package com.fperror404.domain.model

import java.time.Instant

enum class ProviderExecutionStatus {
    SUCCESS,
    PARTIAL,
    FAILED,
    SKIPPED,
}

/** Outcome and provenance metadata for one provider execution in a scan run. */
data class ProviderResult(
    val id: String,
    val scanRunId: String,
    val providerId: String,
    val status: ProviderExecutionStatus,
    val observedAt: Instant,
    val summary: String? = null,
    val errorCode: String? = null,
    val durationMillis: Long? = null,
) {
    init {
        require(id.isNotBlank()) { "Provider result id must not be blank." }
        require(scanRunId.isNotBlank()) { "Provider result scanRunId must not be blank." }
        require(providerId.isNotBlank()) { "Provider id must not be blank." }
        require(summary == null || summary.isNotBlank()) {
            "summary must be null or non-blank."
        }
        require(errorCode == null || errorCode.isNotBlank()) {
            "errorCode must be null or non-blank."
        }
        require(durationMillis == null || durationMillis >= 0L) {
            "durationMillis must be null or non-negative."
        }
    }
}
