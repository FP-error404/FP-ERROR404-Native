package com.fperror404.app.security

import com.fperror404.app.ui.portscanner.AddressScanReport
import com.fperror404.app.ui.portscanner.PortDefinition
import com.fperror404.app.ui.portscanner.PortScanReport
import com.fperror404.app.ui.portscanner.PortScanResult
import com.fperror404.app.ui.portscanner.PortState
import com.fperror404.app.ui.webaudit.WebAuditCheck
import com.fperror404.app.ui.webaudit.WebAuditReport
import com.fperror404.app.ui.webaudit.WebCheckStatus
import com.fperror404.domain.model.AssetReference
import com.fperror404.domain.model.AssetType
import com.fperror404.domain.model.IpGeolocation
import com.fperror404.domain.model.RiskAssessment
import com.fperror404.domain.model.ScanResultBundle
import com.fperror404.domain.repository.IntelligenceRepository
import java.time.Instant
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AssetRiskAggregatorTest {
    @Test
    fun twoDifferentModulesScanningTheSameAssetProduceOneCombinedEntry() = runBlocking {
        val repository = FakeIntelligenceRepository()
        val target = "203.0.113.10"
        val portReport = PortScanReport(
            target = target,
            addresses = listOf(
                AddressScanReport(
                    address = target,
                    results = listOf(PortScanResult(PortDefinition(23, "Telnet"), PortState.OPEN)),
                ),
            ),
        )
        ScanFindingFactory.savePortScanFindings(repository, portReport)

        val recon = com.fperror404.domain.model.NetworkHost(
            ipAddress = target,
            openPorts = listOf(com.fperror404.domain.model.OpenNetworkPort(445, "SMB")),
        )
        ScanFindingFactory.saveNetworkHostFindings(repository, recon)

        val entries = AssetRiskAggregator.aggregate(repository, repository.savedScanRuns())

        val entry = entries.single()
        assertEquals(2, entry.scanCount)
        assertEquals(2, entry.findings.size)
        assertTrue(entry.findings.any { it.title.contains("23") })
        assertTrue(entry.findings.any { it.title.contains("445") })
    }

    @Test
    fun everyCurrentFindingCarriesItsEvidenceRecord() = runBlocking {
        val repository = FakeIntelligenceRepository()
        val report = PortScanReport(
            target = "203.0.113.10",
            addresses = listOf(
                AddressScanReport(
                    address = "203.0.113.10",
                    results = listOf(PortScanResult(PortDefinition(23, "Telnet"), PortState.OPEN)),
                ),
            ),
        )
        // Scanned twice: the evidence shown must belong to the finding that is displayed.
        ScanFindingFactory.savePortScanFindings(repository, report)
        ScanFindingFactory.savePortScanFindings(repository, report)

        val entry = AssetRiskAggregator.aggregate(repository, repository.savedScanRuns()).single()

        val finding = entry.findings.single()
        val evidence = entry.evidenceByFindingId[finding.id].orEmpty()
        assertEquals(1, evidence.size)
        assertTrue(evidence.single().summary.contains("Port Scanner"))
        assertEquals(setOf(finding.id), entry.evidenceByFindingId.keys)
    }

    @Test
    fun reDetectingTheSameIssueDoesNotDuplicateOrInflateTheScore() = runBlocking {
        val repository = FakeIntelligenceRepository()
        val report = PortScanReport(
            target = "203.0.113.10",
            addresses = listOf(
                AddressScanReport(
                    address = "203.0.113.10",
                    results = listOf(PortScanResult(PortDefinition(23, "Telnet"), PortState.OPEN)),
                ),
            ),
        )

        // The user re-runs the exact same scan three times.
        ScanFindingFactory.savePortScanFindings(repository, report)
        ScanFindingFactory.savePortScanFindings(repository, report)
        ScanFindingFactory.savePortScanFindings(repository, report)

        val entries = AssetRiskAggregator.aggregate(repository, repository.savedScanRuns())

        val entry = entries.single()
        assertEquals(3, entry.scanCount) // scan history is preserved...
        assertEquals(1, entry.findings.size) // ...but the repeated finding is not triplicated
    }

    @Test
    fun aLaterCleanScanThatCoveredThePortResolvesTheFinding() = runBlocking {
        val repository = FakeIntelligenceRepository()
        ScanFindingFactory.savePortScanFindings(repository, telnetReport(PortState.OPEN))
        Thread.sleep(5) // keep the two runs on distinct timestamps
        ScanFindingFactory.savePortScanFindings(repository, telnetReport(PortState.CLOSED))

        val entry = AssetRiskAggregator.aggregate(repository, repository.savedScanRuns()).single()

        assertEquals(2, entry.scanCount)
        assertTrue(entry.findings.isEmpty())
        assertNull(entry.riskAssessment)
        assertEquals(1, entry.resolvedCount)
    }

    @Test
    fun aTimedOutProbeIsNeverReadAsFixed() = runBlocking {
        val repository = FakeIntelligenceRepository()
        ScanFindingFactory.savePortScanFindings(repository, telnetReport(PortState.OPEN))
        Thread.sleep(5)
        ScanFindingFactory.savePortScanFindings(repository, telnetReport(PortState.NO_RESPONSE))

        val entry = AssetRiskAggregator.aggregate(repository, repository.savedScanRuns()).single()

        assertEquals(1, entry.findings.size) // still counted: unknown is not fixed
        assertEquals(1, entry.needsRecheckCount)
        assertEquals(0, entry.resolvedCount)
        assertTrue(entry.riskAssessment != null)
    }

    @Test
    fun aRefusedPortOnARescannedHostResolvesTheNetworkReconFinding() = runBlocking {
        val repository = FakeIntelligenceRepository()
        val target = "203.0.113.10"
        ScanFindingFactory.saveNetworkHostFindings(
            repository,
            com.fperror404.domain.model.NetworkHost(
                ipAddress = target,
                openPorts = listOf(com.fperror404.domain.model.OpenNetworkPort(445, "SMB")),
            ),
        )
        Thread.sleep(5)
        ScanFindingFactory.saveNetworkHostFindings(
            repository,
            com.fperror404.domain.model.NetworkHost(ipAddress = target, verifiedClosedPorts = setOf(445)),
        )

        val entry = AssetRiskAggregator.aggregate(repository, repository.savedScanRuns()).single()

        assertTrue(entry.findings.isEmpty())
        assertEquals(1, entry.resolvedCount)
    }

    @Test
    fun aCleanScanFromADifferentModuleLeavesThePortFindingActive() = runBlocking {
        val repository = FakeIntelligenceRepository()
        val target = "203.0.113.10"
        ScanFindingFactory.savePortScanFindings(repository, telnetReport(PortState.OPEN))
        Thread.sleep(5)
        ScanFindingFactory.saveNetworkHostFindings(
            repository,
            com.fperror404.domain.model.NetworkHost(ipAddress = target, verifiedClosedPorts = setOf(23)),
        )

        val entry = AssetRiskAggregator.aggregate(repository, repository.savedScanRuns()).single()

        assertEquals(1, entry.findings.size)
        assertEquals(0, entry.resolvedCount)
    }

    @Test
    fun differentAssetsProduceSeparateEntries() = runBlocking {
        val repository = FakeIntelligenceRepository()
        ScanFindingFactory.saveWebAuditFindings(
            repository,
            WebAuditReport(
                targetUrl = "http://example.com",
                httpStatusCode = 200,
                checks = listOf(WebAuditCheck("HTTPS", WebCheckStatus.FAIL, "no")),
                score = 0,
            ),
        )
        ScanFindingFactory.saveWebAuditFindings(
            repository,
            WebAuditReport(
                targetUrl = "http://other.example",
                httpStatusCode = 200,
                checks = listOf(WebAuditCheck("HTTPS", WebCheckStatus.FAIL, "no")),
                score = 0,
            ),
        )

        val entries = AssetRiskAggregator.aggregate(repository, repository.savedScanRuns())

        assertEquals(2, entries.size)
    }

    @Test
    fun anAssetWithNoSurvivingFindingsIsOmitted() = runBlocking {
        val repository = FakeIntelligenceRepository()
        val entries = AssetRiskAggregator.aggregate(repository, scanRuns = emptyList())
        assertTrue(entries.isEmpty())
    }
}

private fun telnetReport(state: PortState) = PortScanReport(
    target = "203.0.113.10",
    addresses = listOf(
        AddressScanReport(
            address = "203.0.113.10",
            results = listOf(PortScanResult(PortDefinition(23, "Telnet"), state)),
        ),
    ),
)

private class FakeIntelligenceRepository : IntelligenceRepository {
    private val assets = mutableListOf<AssetReference>()
    private val bundles = mutableListOf<ScanResultBundle>()

    fun savedScanRuns() = bundles.map { it.scanRun }

    override suspend fun saveAsset(asset: AssetReference): AssetReference {
        assets += asset
        return asset
    }

    override suspend fun getAsset(assetId: String): AssetReference? =
        assets.firstOrNull { it.id == assetId }

    override suspend fun findAsset(type: AssetType, normalizedValue: String): AssetReference? =
        assets.firstOrNull { it.type == type && it.normalizedValue == normalizedValue }

    override suspend fun updateIpGeolocation(assetId: String, metadata: IpGeolocation?, checkedAt: Instant) {
        error("not used")
    }

    override fun observeAssets(): Flow<List<AssetReference>> = MutableStateFlow(assets)

    override suspend fun saveScanResult(bundle: ScanResultBundle) {
        bundles += bundle
    }

    override suspend fun getScanResult(scanRunId: String): ScanResultBundle? =
        bundles.firstOrNull { it.scanRun.id == scanRunId }

    override fun observeRecentScans(limit: Int) = MutableStateFlow(bundles.map { it.scanRun })

    override fun observeFindings(assetId: String) =
        MutableStateFlow(bundles.filter { it.asset.id == assetId }.flatMap { it.findings })

    override suspend fun getRiskAssessment(scanRunId: String): RiskAssessment? =
        bundles.firstOrNull { it.scanRun.id == scanRunId }?.riskAssessment

    override suspend fun deleteAssetHistory(assetId: String): Boolean = error("not used")
}
