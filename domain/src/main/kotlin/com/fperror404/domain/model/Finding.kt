package com.fperror404.domain.model

import java.time.Instant

enum class FindingCategory {
    REPUTATION,
    GEOLOCATION,
    ASN,
    NETWORK,
    EXPOSURE,
    ANOMALY,
    POLICY,
    OTHER,
}

/** Normalized analytical result attached to exactly one asset. */
data class Finding(
    val id: String,
    val assetId: String,
    val category: FindingCategory,
    val title: String,
    val description: String,
    val severity: Severity,
    val confidence: Confidence,
    val evidenceIds: Set<String>,
    val detectedAt: Instant,
) {
    init {
        require(id.isNotBlank()) { "Finding id must not be blank." }
        require(assetId.isNotBlank()) { "Finding assetId must not be blank." }
        require(title.isNotBlank()) { "Finding title must not be blank." }
        require(description.isNotBlank()) { "Finding description must not be blank." }
        require(evidenceIds.all { it.isNotBlank() }) {
            "Evidence ids must not contain blank values."
        }
    }
}
