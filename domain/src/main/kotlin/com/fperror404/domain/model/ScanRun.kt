package com.fperror404.domain.model

import java.time.Instant

enum class ScanStatus {
    QUEUED,
    RUNNING,
    COMPLETED,
    PARTIAL,
    FAILED,
    CANCELLED,
}

/** Lifecycle record for one analysis execution against an asset. */
data class ScanRun(
    val id: String,
    val assetId: String,
    val status: ScanStatus,
    val startedAt: Instant,
    val finishedAt: Instant? = null,
    val errorSummary: String? = null,
) {
    init {
        require(id.isNotBlank()) { "Scan run id must not be blank." }
        require(assetId.isNotBlank()) { "Scan run assetId must not be blank." }
        require(errorSummary == null || errorSummary.isNotBlank()) {
            "errorSummary must be null or non-blank."
        }
        require(finishedAt == null || !finishedAt.isBefore(startedAt)) {
            "finishedAt must not be before startedAt."
        }

        when (status) {
            ScanStatus.QUEUED, ScanStatus.RUNNING -> require(finishedAt == null) {
                "$status scan runs must not have finishedAt."
            }
            ScanStatus.COMPLETED, ScanStatus.PARTIAL, ScanStatus.FAILED, ScanStatus.CANCELLED ->
                require(finishedAt != null) {
                    "$status scan runs must have finishedAt."
                }
        }
    }
}
