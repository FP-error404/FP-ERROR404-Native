package com.fperror404.domain.model

import java.time.Instant

enum class RiskLevel {
    LOW,
    MEDIUM,
    HIGH,
    CRITICAL,
}

enum class RiskExclusionReason {
    INFORMATIONAL_SEVERITY,
    NO_VALIDATED_EVIDENCE,
    ZERO_CONFIDENCE,
}

data class RiskContribution(
    val findingId: String,
    val severity: Severity,
    val confidence: Confidence,
    val effectiveScore: Double,
) {
    init {
        require(findingId.isNotBlank()) { "Contribution findingId must not be blank." }
        require(effectiveScore.isFinite() && effectiveScore in 0.0..100.0) {
            "Contribution score must be finite and between 0 and 100."
        }
        val expected = severity.riskWeight * confidence.value
        require(kotlin.math.abs(effectiveScore - expected) < 0.000001) {
            "Contribution score must equal severity weight multiplied by confidence."
        }
    }
}

data class ExcludedFinding(
    val findingId: String,
    val reason: RiskExclusionReason,
) {
    init {
        require(findingId.isNotBlank()) { "Excluded findingId must not be blank." }
    }
}

/** Explainable output from one versioned risk-scoring pass. */
data class RiskAssessment(
    val id: String,
    val assetId: String,
    val score: Int,
    val level: RiskLevel,
    val contributions: List<RiskContribution>,
    val exclusions: List<ExcludedFinding>,
    val algorithmVersion: String,
    val assessedAt: Instant,
) {
    init {
        require(id.isNotBlank()) { "Assessment id must not be blank." }
        require(assetId.isNotBlank()) { "Assessment assetId must not be blank." }
        require(score in 0..100) { "Risk score must be between 0 and 100." }
        require(algorithmVersion.isNotBlank()) { "Algorithm version must not be blank." }
        require(contributions.map { it.findingId }.distinct().size == contributions.size) {
            "Risk contributions must not contain duplicate finding ids."
        }
        require(exclusions.map { it.findingId }.distinct().size == exclusions.size) {
            "Excluded findings must not contain duplicate finding ids."
        }
        require(contributions.map { it.findingId }.toSet().intersect(
            exclusions.map { it.findingId }.toSet(),
        ).isEmpty()) {
            "A finding cannot be both included and excluded."
        }
        val expectedLevel = when (score) {
            in 0..24 -> RiskLevel.LOW
            in 25..49 -> RiskLevel.MEDIUM
            in 50..74 -> RiskLevel.HIGH
            else -> RiskLevel.CRITICAL
        }
        require(level == expectedLevel) { "Risk level does not match the score band." }
        var remainingRiskFraction = 1.0
        contributions.forEach { contribution ->
            remainingRiskFraction *= 1.0 - (contribution.effectiveScore / 100.0)
        }
        val expectedScore = (100.0 * (1.0 - remainingRiskFraction))
            .let { kotlin.math.round(it).toInt() }
            .coerceIn(0, 100)
        require(score == expectedScore) {
            "Risk assessment score does not match its contribution records."
        }
    }
}
