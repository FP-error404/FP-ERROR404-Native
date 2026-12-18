package com.fperror404.domain.risk

import com.fperror404.domain.model.Confidence
import com.fperror404.domain.model.Evidence
import com.fperror404.domain.model.EvidenceType
import com.fperror404.domain.model.ExcludedFinding
import com.fperror404.domain.model.Finding
import com.fperror404.domain.model.FindingCategory
import com.fperror404.domain.model.RiskExclusionReason
import com.fperror404.domain.model.RiskLevel
import com.fperror404.domain.model.Severity
import com.fperror404.domain.model.ValidationStatus
import java.time.Instant
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.assertThrows
import org.junit.Test

class RiskAssessmentEngineTest {
    private val engine = RiskAssessmentEngine()
    private val now = Instant.parse("2026-01-02T03:04:05Z")
    private val assetId = "asset-ip-001"

    @Test
    fun `empty input produces zero low risk`() {
        val result = assess(emptyList(), emptyList())
        assertEquals(0, result.score)
        assertEquals(RiskLevel.LOW, result.level)
        assertTrue(result.contributions.isEmpty())
        assertTrue(result.exclusions.isEmpty())
    }

    @Test
    fun `validated high severity evidence contributes severity times confidence`() {
        val finding = finding("f-high", Severity.HIGH, 0.8, setOf("e-high"))
        val result = assess(
            listOf(finding),
            listOf(evidence("e-high", finding.id, ValidationStatus.VALIDATED)),
        )
        assertEquals(56, result.score)
        assertEquals(RiskLevel.HIGH, result.level)
        assertEquals(56.0, result.contributions.single().effectiveScore, 0.000001)
    }

    @Test
    fun `unverified evidence does not contribute`() {
        val finding = finding("f-1", Severity.CRITICAL, 1.0, setOf("e-1"))
        val result = assess(
            listOf(finding),
            listOf(evidence("e-1", finding.id, ValidationStatus.UNVERIFIED)),
        )
        assertEquals(0, result.score)
        assertEquals(
            RiskExclusionReason.NO_VALIDATED_EVIDENCE,
            result.exclusions.single().reason,
        )
    }

    @Test
    fun `rejected evidence does not contribute`() {
        val finding = finding("f-1", Severity.HIGH, 1.0, setOf("e-1"))
        val result = assess(
            listOf(finding),
            listOf(evidence("e-1", finding.id, ValidationStatus.REJECTED)),
        )
        assertEquals(0, result.score)
    }

    @Test
    fun `stale evidence does not contribute`() {
        val finding = finding("f-1", Severity.HIGH, 1.0, setOf("e-1"))
        val result = assess(
            listOf(finding),
            listOf(evidence("e-1", finding.id, ValidationStatus.STALE)),
        )
        assertEquals(0, result.score)
    }

    @Test
    fun `at least one validated evidence is sufficient`() {
        val finding = finding("f-1", Severity.HIGH, 1.0, setOf("e-1", "e-2"))
        val result = assess(
            listOf(finding),
            listOf(
                evidence("e-1", finding.id, ValidationStatus.UNVERIFIED),
                evidence("e-2", finding.id, ValidationStatus.VALIDATED),
            ),
        )
        assertEquals(70, result.score)
    }

    @Test
    fun `finding without evidence is excluded`() {
        val finding = finding("f-1", Severity.CRITICAL, 1.0, emptySet())
        val result = assess(listOf(finding), emptyList())
        assertEquals(0, result.score)
        assertEquals(RiskExclusionReason.NO_VALIDATED_EVIDENCE, result.exclusions.single().reason)
    }

    @Test
    fun `informational finding is excluded even with validated evidence`() {
        val finding = finding("f-1", Severity.INFORMATIONAL, 1.0, setOf("e-1"))
        val result = assess(
            listOf(finding),
            listOf(evidence("e-1", finding.id, ValidationStatus.VALIDATED)),
        )
        assertEquals(0, result.score)
        assertEquals(
            RiskExclusionReason.INFORMATIONAL_SEVERITY,
            result.exclusions.single().reason,
        )
    }

    @Test
    fun `zero confidence finding is excluded`() {
        val finding = finding("f-1", Severity.CRITICAL, 0.0, setOf("e-1"))
        val result = assess(
            listOf(finding),
            listOf(evidence("e-1", finding.id, ValidationStatus.VALIDATED)),
        )
        assertEquals(0, result.score)
        assertEquals(RiskExclusionReason.ZERO_CONFIDENCE, result.exclusions.single().reason)
    }

    @Test
    fun `multiple contributions use complement product aggregation`() {
        val first = finding("f-1", Severity.MEDIUM, 1.0, setOf("e-1"))
        val second = finding("f-2", Severity.MEDIUM, 1.0, setOf("e-2"))
        val result = assess(
            listOf(first, second),
            listOf(
                evidence("e-1", first.id, ValidationStatus.VALIDATED),
                evidence("e-2", second.id, ValidationStatus.VALIDATED),
            ),
        )
        // 100 * (1 - (1 - 0.4) * (1 - 0.4)) = 64
        assertEquals(64, result.score)
        assertEquals(RiskLevel.HIGH, result.level)
    }

    @Test
    fun `risk level thresholds are inclusive at exact boundaries`() {
        val cases = listOf(
            0 to RiskLevel.LOW,
            24 to RiskLevel.LOW,
            25 to RiskLevel.MEDIUM,
            49 to RiskLevel.MEDIUM,
            50 to RiskLevel.HIGH,
            74 to RiskLevel.HIGH,
            75 to RiskLevel.CRITICAL,
            100 to RiskLevel.CRITICAL,
        )

        cases.forEachIndexed { index, (expectedScore, expectedLevel) ->
            val finding = finding(
                id = "threshold-$index",
                severity = Severity.CRITICAL,
                confidence = expectedScore / 100.0,
                evidenceIds = if (expectedScore == 0) emptySet() else setOf("e-$index"),
            )
            val evidenceRecords = if (expectedScore == 0) emptyList() else listOf(
                evidence("e-$index", finding.id, ValidationStatus.VALIDATED),
            )
            val result = assess(listOf(finding), evidenceRecords)
            assertEquals(expectedScore, result.score)
            assertEquals(expectedLevel, result.level)
        }
    }

    @Test
    fun `critical finding at full confidence reaches critical risk`() {
        val finding = finding("f-1", Severity.CRITICAL, 1.0, setOf("e-1"))
        val result = assess(
            listOf(finding),
            listOf(evidence("e-1", finding.id, ValidationStatus.VALIDATED)),
        )
        assertEquals(100, result.score)
        assertEquals(RiskLevel.CRITICAL, result.level)
    }

    @Test
    fun `contribution output is sorted and independent of input order`() {
        val first = finding("f-a", Severity.LOW, 1.0, setOf("e-a"))
        val second = finding("f-b", Severity.MEDIUM, 1.0, setOf("e-b"))
        val evidence = listOf(
            evidence("e-b", second.id, ValidationStatus.VALIDATED),
            evidence("e-a", first.id, ValidationStatus.VALIDATED),
        )
        val forward = assess(listOf(first, second), evidence)
        val reverse = assess(listOf(second, first), evidence.reversed())
        assertEquals(forward.score, reverse.score)
        assertEquals(listOf("f-a", "f-b"), forward.contributions.map { it.findingId })
        assertEquals(forward.contributions, reverse.contributions)
    }

    @Test
    fun `exclusions are recorded with reasons`() {
        val noEvidence = finding("f-a", Severity.HIGH, 1.0, emptySet())
        val informational = finding("f-b", Severity.INFORMATIONAL, 1.0, setOf("e-b"))
        val result = assess(
            listOf(informational, noEvidence),
            listOf(evidence("e-b", informational.id, ValidationStatus.VALIDATED)),
        )
        assertEquals(
            listOf(
                ExcludedFinding("f-a", RiskExclusionReason.NO_VALIDATED_EVIDENCE),
                ExcludedFinding("f-b", RiskExclusionReason.INFORMATIONAL_SEVERITY),
            ),
            result.exclusions,
        )
    }

    @Test
    fun `rejects finding belonging to another asset`() {
        val wrongAsset = finding("f-1", Severity.HIGH, 1.0, emptySet(), asset = "different-asset")
        assertThrows(IllegalArgumentException::class.java) {
            assess(listOf(wrongAsset), emptyList())
        }
    }

    @Test
    fun `rejects duplicate finding IDs`() {
        val first = finding("same", Severity.LOW, 1.0, emptySet())
        val second = finding("same", Severity.HIGH, 1.0, emptySet())
        assertThrows(IllegalArgumentException::class.java) {
            assess(listOf(first, second), emptyList())
        }
    }

    @Test
    fun `rejects duplicate evidence IDs`() {
        val finding = finding("f-1", Severity.HIGH, 1.0, setOf("e-1"))
        val duplicateOne = evidence("e-1", finding.id, ValidationStatus.VALIDATED)
        val duplicateTwo = evidence("e-1", finding.id, ValidationStatus.VALIDATED)
        assertThrows(IllegalArgumentException::class.java) {
            assess(listOf(finding), listOf(duplicateOne, duplicateTwo))
        }
    }

    @Test
    fun `rejects evidence referencing unknown finding`() {
        val record = evidence("e-1", "missing-finding", ValidationStatus.VALIDATED)
        assertThrows(IllegalArgumentException::class.java) {
            assess(emptyList(), listOf(record))
        }
    }

    @Test
    fun `rejects evidence not referenced by its finding`() {
        val finding = finding("f-1", Severity.HIGH, 1.0, emptySet())
        val record = evidence("e-1", finding.id, ValidationStatus.VALIDATED)
        assertThrows(IllegalArgumentException::class.java) {
            assess(listOf(finding), listOf(record))
        }
    }

    @Test
    fun `rejects finding references to missing evidence`() {
        val finding = finding("f-1", Severity.HIGH, 1.0, setOf("missing-evidence"))
        assertThrows(IllegalArgumentException::class.java) {
            assess(listOf(finding), emptyList())
        }
    }

    @Test
    fun `records algorithm version`() {
        val customEngine = RiskAssessmentEngine("risk-test-42")
        val result = customEngine.assess("assessment-1", assetId, emptyList(), emptyList(), now)
        assertEquals("risk-test-42", result.algorithmVersion)
    }

    @Test
    fun `rejects blank algorithm version`() {
        assertThrows(IllegalArgumentException::class.java) { RiskAssessmentEngine(" ") }
    }

    private fun assess(
        findings: List<Finding>,
        evidence: List<Evidence>,
    ) = engine.assess(
        assessmentId = "assessment-001",
        assetId = assetId,
        findings = findings,
        evidence = evidence,
        assessedAt = now,
    )

    private fun finding(
        id: String,
        severity: Severity,
        confidence: Double,
        evidenceIds: Set<String>,
        asset: String = assetId,
    ) = Finding(
        id = id,
        assetId = asset,
        category = FindingCategory.REPUTATION,
        title = "Test finding $id",
        description = "Test description",
        severity = severity,
        confidence = Confidence.of(confidence),
        evidenceIds = evidenceIds,
        detectedAt = now,
    )

    private fun evidence(
        id: String,
        findingId: String,
        status: ValidationStatus,
    ) = Evidence(
        id = id,
        findingId = findingId,
        sourceId = "unit-test-provider",
        type = EvidenceType.LOCAL_ANALYSIS,
        summary = "Test evidence $id",
        observedAt = now,
        validationStatus = status,
    )
}
