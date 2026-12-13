package com.fperror404.domain.model

import com.fperror404.domain.risk.RiskAssessmentEngine
import java.time.Instant
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class ScanResultBundleTest {
    private val start = Instant.parse("2026-12-12T04:00:00Z")

    @Test
    fun completedScanRequiresFinishTime() {
        assertThrows(IllegalArgumentException::class.java) {
            ScanRun(
                id = "scan-1",
                assetId = "asset-1",
                status = ScanStatus.COMPLETED,
                startedAt = start,
            )
        }
    }

    @Test
    fun runningScanCannotHaveFinishTime() {
        assertThrows(IllegalArgumentException::class.java) {
            ScanRun(
                id = "scan-1",
                assetId = "asset-1",
                status = ScanStatus.RUNNING,
                startedAt = start,
                finishedAt = start.plusSeconds(1),
            )
        }
    }

    @Test
    fun scanRunRejectsFinishBeforeStart() {
        assertThrows(IllegalArgumentException::class.java) {
            ScanRun(
                id = "scan-1",
                assetId = "asset-1",
                status = ScanStatus.COMPLETED,
                startedAt = start,
                finishedAt = start.minusNanos(1),
            )
        }
    }

    @Test
    fun validBundlePreservesProviderAndRiskRelationships() {
        val asset = AssetReference.ip("asset-1", "192.0.2.44")
        val finding = Finding(
            id = "finding-1",
            assetId = asset.id,
            category = FindingCategory.NETWORK,
            title = "Network metadata",
            description = "Validated test metadata.",
            severity = Severity.LOW,
            confidence = Confidence.of(0.5),
            evidenceIds = setOf("evidence-1"),
            detectedAt = start,
        )
        val evidence = Evidence(
            id = "evidence-1",
            findingId = finding.id,
            sourceId = "local-test",
            type = EvidenceType.LOCAL_ANALYSIS,
            summary = "The parser accepted the address.",
            observedAt = start,
            validationStatus = ValidationStatus.VALIDATED,
        )
        val risk = RiskAssessmentEngine().assess(
            assessmentId = "risk-1",
            assetId = asset.id,
            findings = listOf(finding),
            evidence = listOf(evidence),
            assessedAt = start.plusSeconds(1),
        )
        val scan = ScanRun(
            id = "scan-1",
            assetId = asset.id,
            status = ScanStatus.COMPLETED,
            startedAt = start,
            finishedAt = start.plusSeconds(2),
        )
        val provider = ProviderResult(
            id = "provider-result-1",
            scanRunId = scan.id,
            providerId = "local-ip-validator",
            status = ProviderExecutionStatus.SUCCESS,
            observedAt = start.plusMillis(10),
            durationMillis = 10,
        )

        val bundle = ScanResultBundle(
            asset = asset,
            scanRun = scan,
            providerResults = listOf(provider),
            findings = listOf(finding),
            evidence = listOf(evidence),
            riskAssessment = risk,
        )

        assertEquals(asset.id, bundle.scanRun.assetId)
        assertEquals(scan.id, bundle.providerResults.single().scanRunId)
        assertEquals(finding.id, bundle.evidence.single().findingId)
        assertEquals(finding.id, bundle.riskAssessment?.contributions?.single()?.findingId)
    }

    @Test
    fun bundleRejectsEvidenceThatIsNotReferencedByFinding() {
        val asset = AssetReference.ip("asset-1", "192.0.2.45")
        val finding = Finding(
            id = "finding-1",
            assetId = asset.id,
            category = FindingCategory.OTHER,
            title = "Test finding",
            description = "Finding with no evidence reference.",
            severity = Severity.LOW,
            confidence = Confidence.of(0.2),
            evidenceIds = emptySet(),
            detectedAt = start,
        )
        val evidence = Evidence(
            id = "evidence-orphan",
            findingId = finding.id,
            sourceId = "test",
            type = EvidenceType.LOCAL_ANALYSIS,
            summary = "Not linked from Finding.evidenceIds.",
            observedAt = start,
            validationStatus = ValidationStatus.UNVERIFIED,
        )

        assertThrows(IllegalArgumentException::class.java) {
            ScanResultBundle(
                asset = asset,
                scanRun = ScanRun(
                    id = "scan-1",
                    assetId = asset.id,
                    status = ScanStatus.COMPLETED,
                    startedAt = start,
                    finishedAt = start.plusSeconds(1),
                ),
                providerResults = emptyList(),
                findings = listOf(finding),
                evidence = listOf(evidence),
            )
        }
    }
}
