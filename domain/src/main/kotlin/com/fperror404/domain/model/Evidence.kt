package com.fperror404.domain.model

import java.time.Instant

enum class EvidenceType {
    REMOTE_PROVIDER,
    LOCAL_ANALYSIS,
    USER_SUBMITTED,
    MANUAL_REVIEW,
}

enum class ValidationStatus {
    UNVERIFIED,
    VALIDATED,
    REJECTED,
    STALE,
}

/** Provenance record supporting or contradicting a finding. */
data class Evidence(
    val id: String,
    val findingId: String,
    val sourceId: String,
    val type: EvidenceType,
    val summary: String,
    val observedAt: Instant,
    val validationStatus: ValidationStatus,
    val rawReference: String? = null,
) {
    init {
        require(id.isNotBlank()) { "Evidence id must not be blank." }
        require(findingId.isNotBlank()) { "Evidence findingId must not be blank." }
        require(sourceId.isNotBlank()) { "Evidence sourceId must not be blank." }
        require(summary.isNotBlank()) { "Evidence summary must not be blank." }
        require(rawReference == null || rawReference.isNotBlank()) {
            "rawReference must be null or non-blank."
        }
    }
}
