package com.fperror404.domain.risk

import com.fperror404.domain.model.AssetReference
import com.fperror404.domain.model.Confidence
import com.fperror404.domain.model.Evidence
import com.fperror404.domain.model.EvidenceType
import com.fperror404.domain.model.Finding
import com.fperror404.domain.model.FindingCategory
import com.fperror404.domain.model.ProviderExecutionStatus
import com.fperror404.domain.model.ProviderResult
import com.fperror404.domain.model.ScanResultBundle
import com.fperror404.domain.model.ScanRun
import com.fperror404.domain.model.ScanStatus
import com.fperror404.domain.model.Severity
import com.fperror404.domain.model.ValidationStatus
import java.time.Instant
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FindingLifecycleResolverTest {
    private val asset = AssetReference.ip(id = "asset-1", input = "203.0.113.10")
    private val t0 = Instant.parse("2026-12-01T10:00:00Z")
    private val t1 = t0.plusSeconds(3_600)
    private val t2 = t0.plusSeconds(7_200)

    private val portTitle = "Open port 23 (Telnet)"
    private val headerTitle = "Content-Security-Policy missing"

    private fun finding(
        id: String,
        title: String,
        at: Instant,
        category: FindingCategory = FindingCategory.NETWORK,
        evidenceIds: Set<String> = emptySet(),
    ) = Finding(
        id = id,
        assetId = asset.id,
        category = category,
        title = title,
        description = "description",
        severity = Severity.MEDIUM,
        confidence = Confidence.of(0.7),
        evidenceIds = evidenceIds,
        detectedAt = at,
    )

    private fun bundle(
        runId: String,
        at: Instant,
        source: String?,
        findings: List<Finding> = emptyList(),
        evidence: List<Evidence> = emptyList(),
        scanStatus: ScanStatus = ScanStatus.COMPLETED,
        providerStatus: ProviderExecutionStatus = ProviderExecutionStatus.SUCCESS,
        coverage: String? = null,
    ): ScanResultBundle {
        val run = ScanRun(id = runId, assetId = asset.id, status = scanStatus, startedAt = at, finishedAt = at)
        val providers = if (source == null) {
            emptyList()
        } else {
            listOf(
                ProviderResult(
                    id = "$runId-provider",
                    scanRunId = runId,
                    providerId = source,
                    status = providerStatus,
                    observedAt = at,
                    summary = coverage,
                ),
            )
        }
        return ScanResultBundle(
            asset = asset,
            scanRun = run,
            providerResults = providers,
            findings = findings,
            evidence = evidence,
        )
    }

    @Test
    fun anIssueDetectedAgainByTheNewestScanIsActiveAndKeepsItsHistory() {
        val tracked = FindingLifecycleResolver.resolve(
            listOf(
                bundle("r1", t0, ScanSources.PORT_SCANNER, listOf(finding("f1", portTitle, t0))),
                bundle("r2", t1, ScanSources.PORT_SCANNER, listOf(finding("f2", portTitle, t1))),
            ),
        ).single()

        assertEquals(FindingLifecycleStatus.ACTIVE, tracked.status)
        assertEquals(2, tracked.timesSeen)
        assertEquals(t0, tracked.firstSeenAt)
        assertEquals(t1, tracked.lastSeenAt)
        assertEquals("f2", tracked.finding.id)
    }

    @Test
    fun anIssueMissingFromALaterCompleteScanIsResolved() {
        val tracked = FindingLifecycleResolver.resolve(
            listOf(
                bundle(
                    "r1", t0, ScanSources.WEB_AUDIT,
                    listOf(finding("f1", headerTitle, t0, FindingCategory.EXPOSURE)),
                ),
                bundle("r2", t1, ScanSources.WEB_AUDIT),
            ),
        ).single()

        assertEquals(FindingLifecycleStatus.RESOLVED, tracked.status)
    }

    @Test
    fun aPortFindingIsResolvedOnlyWhenTheLaterScanDeterminedThatPort() {
        fun statusWith(coverage: String?): FindingLifecycleStatus =
            FindingLifecycleResolver.resolve(
                listOf(
                    bundle("r1", t0, ScanSources.PORT_SCANNER, listOf(finding("f1", portTitle, t0)), coverage = "ports=23"),
                    bundle("r2", t1, ScanSources.PORT_SCANNER, coverage = coverage),
                ),
            ).single().status

        assertEquals(FindingLifecycleStatus.RESOLVED, statusWith("ports=22,23"))
        assertEquals(FindingLifecycleStatus.NEEDS_RECHECK, statusWith("ports=80"))
        assertEquals(FindingLifecycleStatus.NEEDS_RECHECK, statusWith("ports="))
        assertEquals(FindingLifecycleStatus.NEEDS_RECHECK, statusWith(null))
    }

    @Test
    fun aPartialLatestScanNeverResolvesAnything() {
        val tracked = FindingLifecycleResolver.resolve(
            listOf(
                bundle(
                    "r1", t0, ScanSources.WEB_AUDIT,
                    listOf(finding("f1", headerTitle, t0, FindingCategory.EXPOSURE)),
                ),
                bundle(
                    "r2", t1, ScanSources.WEB_AUDIT,
                    scanStatus = ScanStatus.PARTIAL,
                    providerStatus = ProviderExecutionStatus.PARTIAL,
                ),
            ),
        ).single()

        assertEquals(FindingLifecycleStatus.NEEDS_RECHECK, tracked.status)
    }

    @Test
    fun aCleanScanFromAnotherModuleDoesNotResolveAFinding() {
        val tracked = FindingLifecycleResolver.resolve(
            listOf(
                bundle("r1", t0, ScanSources.PORT_SCANNER, listOf(finding("f1", portTitle, t0)), coverage = "ports=23"),
                bundle("r2", t1, ScanSources.WEB_AUDIT),
            ),
        ).single()

        assertEquals(FindingLifecycleStatus.ACTIVE, tracked.status)
    }

    @Test
    fun scansSavedBeforeModuleTrackingAreAttributedFromTheirEvidenceText() {
        val evidence = Evidence(
            id = "e1",
            findingId = "f1",
            sourceId = "local-scan",
            type = EvidenceType.LOCAL_ANALYSIS,
            summary = "Network Recon (M14) connected successfully to this port.",
            observedAt = t0,
            validationStatus = ValidationStatus.VALIDATED,
        )
        val legacy = bundle(
            "r1", t0, source = null,
            findings = listOf(finding("f1", "Open port 445 (SMB) on local network", t0, evidenceIds = setOf("e1"))),
            evidence = listOf(evidence),
        )
        assertEquals(ScanSources.NETWORK_RECON, ScanSources.of(legacy))

        val tracked = FindingLifecycleResolver.resolve(
            listOf(legacy, bundle("r2", t1, ScanSources.NETWORK_RECON, coverage = "ports=445")),
        ).single()

        assertEquals(FindingLifecycleStatus.RESOLVED, tracked.status)
    }

    @Test
    fun aLegacyScanWithNoModuleTagCanNeverProveAPortIsClosed() {
        val tracked = FindingLifecycleResolver.resolve(
            listOf(
                bundle("r1", t0, source = null, findings = listOf(finding("f1", portTitle, t0))),
                bundle("r2", t1, source = null, findings = listOf(finding("f2", "Open port 80 (HTTP)", t1))),
            ),
        ).first { it.finding.title == portTitle }

        assertEquals(ScanSources.LEGACY_UNKNOWN, ScanSources.of(bundle("x", t0, source = null)))
        assertEquals(FindingLifecycleStatus.NEEDS_RECHECK, tracked.status)
    }

    @Test
    fun theSameIssueFromTwoModulesIsOneRecordAndActiveWins() {
        val tracked = FindingLifecycleResolver.resolve(
            listOf(
                bundle("r1", t0, ScanSources.PORT_SCANNER, listOf(finding("f1", portTitle, t0)), coverage = "ports=23"),
                bundle("r2", t0, ScanSources.NETWORK_RECON, listOf(finding("f2", portTitle, t0)), coverage = "ports=23"),
                bundle("r3", t2, ScanSources.NETWORK_RECON, coverage = "ports=23"),
            ),
        )

        assertEquals(1, tracked.size)
        assertEquals(FindingLifecycleStatus.ACTIVE, tracked.single().status)
    }

    @Test
    fun activeIssuesSortBeforeResolvedOnes() {
        val tracked = FindingLifecycleResolver.resolve(
            listOf(
                bundle(
                    "r1", t0, ScanSources.WEB_AUDIT,
                    listOf(
                        finding("f1", headerTitle, t0, FindingCategory.EXPOSURE),
                        finding("f2", "X-Frame-Options missing", t0, FindingCategory.EXPOSURE),
                    ),
                ),
                bundle(
                    "r2", t1, ScanSources.WEB_AUDIT,
                    listOf(finding("f3", "X-Frame-Options missing", t1, FindingCategory.EXPOSURE)),
                ),
            ),
        )

        assertEquals("X-Frame-Options missing", tracked.first().finding.title)
        assertEquals(FindingLifecycleStatus.RESOLVED, tracked.last().status)
    }

    @Test
    fun noScansMeansNoTrackedFindings() {
        assertTrue(FindingLifecycleResolver.resolve(emptyList()).isEmpty())
    }
}

class ScanCoverageTest {
    @Test
    fun portsSummaryIsSortedAndDeduplicated() {
        assertEquals("ports=22,80", ScanCoverage.portsSummary(listOf(80, 22, 80)))
        assertEquals("ports=", ScanCoverage.portsSummary(emptyList()))
    }

    @Test
    fun parsePortsReadsBackWhatPortsSummaryWrote() {
        assertEquals(setOf(22, 80), ScanCoverage.parsePorts("ports=22,80"))
        assertEquals(emptySet<Int>(), ScanCoverage.parsePorts("ports="))
        assertNull(ScanCoverage.parsePorts(null))
        assertNull(ScanCoverage.parsePorts("something else"))
    }

    @Test
    fun portOfReadsThePortFromBothOpenPortTitleShapes() {
        assertEquals(23, ScanCoverage.portOf("Open port 23 (Telnet)"))
        assertEquals(445, ScanCoverage.portOf("Open port 445 (SMB) on local network"))
        assertNull(ScanCoverage.portOf("Content-Security-Policy missing"))
    }
}
