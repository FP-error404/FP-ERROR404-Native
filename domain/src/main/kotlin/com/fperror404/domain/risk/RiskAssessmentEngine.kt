package com.fperror404.domain.risk

import com.fperror404.domain.model.Evidence
import com.fperror404.domain.model.ExcludedFinding
import com.fperror404.domain.model.Finding
import com.fperror404.domain.model.RiskAssessment
import com.fperror404.domain.model.RiskContribution
import com.fperror404.domain.model.RiskExclusionReason
import com.fperror404.domain.model.RiskLevel
import com.fperror404.domain.model.Severity
import com.fperror404.domain.model.ValidationStatus
import java.time.Instant
import kotlin.math.roundToInt

/**
 * Deterministic, explainable risk aggregation.
 *
 * Rules:
 * 1. Every finding must belong to the assessed asset.
 * 2. Finding IDs and evidence IDs must be unique within this assessment.
 * 3. Every supplied evidence record must point to a supplied finding and be
 *    referenced by that finding's evidenceIds.
 * 4. A finding contributes only when it is non-informational, has confidence
 *    greater than zero, and has at least one VALIDATED evidence record.
 * 5. Contribution = severity.riskWeight * confidence (0..100).
 * 6. Independent contributions are combined using the complement product:
 *    100 * (1 - product(1 - contribution/100)).
 * 7. Final score is rounded to the nearest integer; output lists are sorted
 *    by finding ID so results do not depend on input ordering.
 *
 * Thresholds: 0..24 LOW, 25..49 MEDIUM, 50..74 HIGH, 75..100 CRITICAL.
 */
class RiskAssessmentEngine(
    private val algorithmVersion: String = CURRENT_ALGORITHM_VERSION,
) {
    init {
        require(algorithmVersion.isNotBlank()) { "Algorithm version must not be blank." }
    }

    fun assess(
        assessmentId: String,
        assetId: String,
        findings: List<Finding>,
        evidence: List<Evidence>,
        assessedAt: Instant,
    ): RiskAssessment {
        require(assessmentId.isNotBlank()) { "Assessment id must not be blank." }
        require(assetId.isNotBlank()) { "Asset id must not be blank." }
        require(findings.all { it.assetId == assetId }) {
            "All findings must belong to the assessed asset."
        }
        require(findings.map { it.id }.distinct().size == findings.size) {
            "Finding IDs must be unique within an assessment."
        }
        require(evidence.map { it.id }.distinct().size == evidence.size) {
            "Evidence IDs must be unique within an assessment."
        }

        val findingsById = findings.associateBy { it.id }
        val evidenceById = evidence.associateBy { it.id }

        for (record in evidence) {
            val finding = findingsById[record.findingId]
                ?: throw IllegalArgumentException(
                    "Evidence '${record.id}' references unknown finding '${record.findingId}'.",
                )
            require(record.id in finding.evidenceIds) {
                "Evidence '${record.id}' is not referenced by finding '${finding.id}'."
            }
        }

        for (finding in findings) {
            val missingEvidence = finding.evidenceIds - evidenceById.keys
            require(missingEvidence.isEmpty()) {
                "Finding '${finding.id}' references missing evidence: ${missingEvidence.sorted()}."
            }
        }

        val contributions = ArrayList<RiskContribution>()
        val exclusions = ArrayList<ExcludedFinding>()

        findings.sortedBy { it.id }.forEach { finding ->
            val reason = when {
                finding.severity == Severity.INFORMATIONAL ->
                    RiskExclusionReason.INFORMATIONAL_SEVERITY
                finding.confidence.value == 0.0 ->
                    RiskExclusionReason.ZERO_CONFIDENCE
                finding.evidenceIds.none { evidenceById.getValue(it).validationStatus == ValidationStatus.VALIDATED } ->
                    RiskExclusionReason.NO_VALIDATED_EVIDENCE
                else -> null
            }

            if (reason != null) {
                exclusions += ExcludedFinding(finding.id, reason)
            } else {
                val effectiveScore = finding.severity.riskWeight * finding.confidence.value
                contributions += RiskContribution(
                    findingId = finding.id,
                    severity = finding.severity,
                    confidence = finding.confidence,
                    effectiveScore = effectiveScore,
                )
            }
        }

        var remainingRiskFraction = 1.0
        contributions.forEach { contribution ->
            remainingRiskFraction *= 1.0 - (contribution.effectiveScore / 100.0)
        }
        val score = (100.0 * (1.0 - remainingRiskFraction)).roundToInt().coerceIn(0, 100)

        return RiskAssessment(
            id = assessmentId,
            assetId = assetId,
            score = score,
            level = levelFor(score),
            contributions = contributions,
            exclusions = exclusions,
            algorithmVersion = algorithmVersion,
            assessedAt = assessedAt,
        )
    }

    private fun levelFor(score: Int): RiskLevel = when (score) {
        in 0..24 -> RiskLevel.LOW
        in 25..49 -> RiskLevel.MEDIUM
        in 50..74 -> RiskLevel.HIGH
        else -> RiskLevel.CRITICAL
    }

    companion object {
        const val CURRENT_ALGORITHM_VERSION = "risk-v1"
    }
}
