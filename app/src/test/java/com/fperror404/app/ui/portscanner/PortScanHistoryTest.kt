package com.fperror404.app.ui.portscanner

import com.fperror404.app.security.ScanFindingFactory
import com.fperror404.domain.model.AssetReference
import com.fperror404.domain.model.AssetType
import com.fperror404.domain.model.IpGeolocation
import com.fperror404.domain.model.NetworkHost
import com.fperror404.domain.model.OpenNetworkPort
import com.fperror404.domain.model.RiskAssessment
import com.fperror404.domain.model.ScanResultBundle
import com.fperror404.domain.repository.IntelligenceRepository
import java.time.Instant
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PortScanHistoryTest {
    private val target = "203.0.113.10"

    private fun report(vararg results: Pair<Int, PortState>) = PortScanReport(
        target = target,
        addresses = listOf(
            AddressScanReport(
                address = target,
                results = results.map { (port, state) ->
                    PortScanResult(PortDefinition(port, "svc-$port"), state)
                },
            ),
        ),
    )

    @Test
    fun onlyPortScannerRunsAreListed() = runBlocking {
        val repository = HistoryFakeRepository()
        ScanFindingFactory.savePortScanFindings(repository, report(23 to PortState.OPEN))
        // Another module scanning the same address must not show up in the Port Scanner history.
        ScanFindingFactory.saveNetworkHostFindings(
            repository,
            NetworkHost(ipAddress = target, openPorts = listOf(OpenNetworkPort(445, "SMB"))),
        )

        val entries = PortScanHistory.from(repository.bundles)

        assertEquals(1, entries.size)
        assertEquals(target, entries.single().address)
    }

    @Test
    fun entryCarriesOpenPortsAndTheDeterminedCoverage() = runBlocking {
        val repository = HistoryFakeRepository()
        ScanFindingFactory.savePortScanFindings(
            repository,
            report(
                21 to PortState.NO_RESPONSE,
                23 to PortState.OPEN,
                80 to PortState.CLOSED,
                443 to PortState.OPEN,
            ),
        )

        val entry = PortScanHistory.from(repository.bundles).single()

        assertEquals(listOf(23, 443), entry.openPorts)
        // A timeout proves nothing, so port 21 is not "determined".
        assertEquals(setOf(23, 80, 443), entry.determinedPorts)
        assertTrue(entry.complete)
        assertNotNull(entry.riskScore)
        assertNotNull(entry.riskLevel)
    }

    @Test
    fun aCleanFollowUpScanIsKeptWhenTheAssetHadFindingsBefore() = runBlocking {
        val repository = HistoryFakeRepository()
        ScanFindingFactory.savePortScanFindings(repository, report(23 to PortState.OPEN))
        ScanFindingFactory.savePortScanFindings(repository, report(23 to PortState.CLOSED))

        val entries = PortScanHistory.from(repository.bundles)

        assertEquals(2, entries.size)
        val clean = entries.first { it.openPorts.isEmpty() }
        assertEquals(setOf(23), clean.determinedPorts)
        assertNull(clean.riskScore)
        assertNull(clean.riskLevel)
    }

    @Test
    fun aCleanScanOfAnAddressThatNeverHadFindingsIsNotStoredSoItIsNotListed() = runBlocking {
        val repository = HistoryFakeRepository()
        ScanFindingFactory.savePortScanFindings(repository, report(80 to PortState.CLOSED))

        assertTrue(PortScanHistory.from(repository.bundles).isEmpty())
    }

    @Test
    fun entriesAreNewestFirstAndCapped() = runBlocking {
        val repository = HistoryFakeRepository()
        repeat(3) { ScanFindingFactory.savePortScanFindings(repository, report(23 to PortState.OPEN)) }
        val base = Instant.parse("2026-12-01T10:00:00Z")
        // Spread the runs over distinct times, in a deliberately shuffled order.
        val shuffled = repository.bundles.mapIndexed { index, bundle ->
            val at = base.plusSeconds(listOf(60L, 0L, 120L)[index])
            bundle.copy(scanRun = bundle.scanRun.copy(startedAt = at, finishedAt = at))
        }

        val all = PortScanHistory.from(shuffled)
        assertEquals(listOf(120L, 60L, 0L), all.map { it.scannedAt.epochSecond - base.epochSecond })

        val capped = PortScanHistory.from(shuffled, limit = 2)
        assertEquals(2, capped.size)
        assertEquals(base.plusSeconds(120), capped.first().scannedAt)
    }

    @Test
    fun anEmptyInputGivesAnEmptyHistory() {
        assertTrue(PortScanHistory.from(emptyList()).isEmpty())
    }
}

private class HistoryFakeRepository : IntelligenceRepository {
    private val assets = mutableListOf<AssetReference>()
    val bundles = mutableListOf<ScanResultBundle>()

    override suspend fun saveAsset(asset: AssetReference): AssetReference {
        assets += asset
        return asset
    }

    override suspend fun getAsset(assetId: String): AssetReference? = assets.firstOrNull { it.id == assetId }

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
