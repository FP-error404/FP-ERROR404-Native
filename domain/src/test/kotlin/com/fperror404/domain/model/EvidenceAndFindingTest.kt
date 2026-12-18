package com.fperror404.domain.model

import java.time.Instant
import org.junit.Assert.assertThrows
import org.junit.Test

class EvidenceAndFindingTest {
    private val now = Instant.parse("2026-01-02T03:04:05Z")

    @Test
    fun `evidence accepts a valid provenance record`() {
        Evidence(
            id = "e-1",
            findingId = "f-1",
            sourceId = "provider-1",
            type = EvidenceType.REMOTE_PROVIDER,
            summary = "Provider observed a relevant indicator.",
            observedAt = now,
            validationStatus = ValidationStatus.UNVERIFIED,
        )
    }

    @Test
    fun `evidence rejects blank id`() {
        assertThrows(IllegalArgumentException::class.java) {
            evidence(id = " ")
        }
    }

    @Test
    fun `evidence rejects blank finding id`() {
        assertThrows(IllegalArgumentException::class.java) {
            evidence(findingId = " ")
        }
    }

    @Test
    fun `evidence rejects blank source id`() {
        assertThrows(IllegalArgumentException::class.java) {
            evidence(sourceId = " ")
        }
    }

    @Test
    fun `evidence rejects blank summary`() {
        assertThrows(IllegalArgumentException::class.java) {
            evidence(summary = " ")
        }
    }

    @Test
    fun `evidence rejects blank raw reference`() {
        assertThrows(IllegalArgumentException::class.java) {
            evidence(rawReference = " ")
        }
    }

    @Test
    fun `finding accepts valid normalized record`() {
        finding()
    }

    @Test
    fun `finding rejects blank id`() {
        assertThrows(IllegalArgumentException::class.java) { finding(id = " ") }
    }

    @Test
    fun `finding rejects blank asset id`() {
        assertThrows(IllegalArgumentException::class.java) { finding(assetId = " ") }
    }

    @Test
    fun `finding rejects blank title`() {
        assertThrows(IllegalArgumentException::class.java) { finding(title = " ") }
    }

    @Test
    fun `finding rejects blank description`() {
        assertThrows(IllegalArgumentException::class.java) { finding(description = " ") }
    }

    @Test
    fun `finding rejects blank evidence id`() {
        assertThrows(IllegalArgumentException::class.java) { finding(evidenceIds = setOf(" ")) }
    }

    private fun evidence(
        id: String = "e-1",
        findingId: String = "f-1",
        sourceId: String = "provider-1",
        summary: String = "Evidence summary",
        rawReference: String? = null,
    ) = Evidence(
        id = id,
        findingId = findingId,
        sourceId = sourceId,
        type = EvidenceType.REMOTE_PROVIDER,
        summary = summary,
        observedAt = now,
        validationStatus = ValidationStatus.UNVERIFIED,
        rawReference = rawReference,
    )

    private fun finding(
        id: String = "f-1",
        assetId: String = "asset-1",
        title: String = "Finding title",
        description: String = "Finding description",
        evidenceIds: Set<String> = emptySet(),
    ) = Finding(
        id = id,
        assetId = assetId,
        category = FindingCategory.OTHER,
        title = title,
        description = description,
        severity = Severity.LOW,
        confidence = Confidence.of(0.5),
        evidenceIds = evidenceIds,
        detectedAt = now,
    )
}
