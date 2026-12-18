package com.fperror404.app.ui.intelligence

import com.fperror404.domain.model.AssetReference
import com.fperror404.domain.model.AssetType
import com.fperror404.domain.model.Finding
import com.fperror404.domain.model.IpGeolocation
import com.fperror404.domain.model.IpLookupStatus
import com.fperror404.domain.model.RiskAssessment
import com.fperror404.domain.model.ScanResultBundle
import com.fperror404.domain.model.ScanRun
import com.fperror404.domain.repository.IntelligenceRepository
import com.fperror404.domain.service.IpGeolocationLookup
import java.io.IOException
import java.time.Instant
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class IpIntelligenceViewModelTest {
    private val dispatcher = UnconfinedTestDispatcher()

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun TestScope.newViewModel(
        repository: FakeIntelligenceRepository,
        lookup: FakeIpLookup,
    ): IpIntelligenceViewModel {
        val viewModel = IpIntelligenceViewModel(repository, lookup)
        // uiState uses WhileSubscribed, so something has to collect it.
        backgroundScope.launch { viewModel.uiState.collect { } }
        return viewModel
    }

    private fun IpIntelligenceViewModel.save(ip: String) {
        onInputChanged(ip)
        saveLocally()
    }

    @Test
    fun savingStoresTheIpLocallyAndNeverCallsTheProvider() = runTest(dispatcher) {
        val repository = FakeIntelligenceRepository()
        val lookup = FakeIpLookup()
        val viewModel = newViewModel(repository, lookup)

        viewModel.save("203.0.113.10")
        advanceUntilIdle()

        val asset = repository.assets.value.single()
        assertEquals("203.0.113.10", asset.normalizedValue)
        assertEquals(IpLookupStatus.NOT_REQUESTED, asset.ipLookupStatus)
        assertTrue("saving must not contact the provider", lookup.requestedIps.isEmpty())
        assertEquals("Saved Locally", viewModel.uiState.value.message?.title)
        assertEquals("", viewModel.uiState.value.input)
        assertEquals(IpAssetStatus.LOCAL, ipAssetStatus(asset, viewModel.uiState.value.lookupInProgressAssetId))
    }

    @Test
    fun savingTheSameIpTwiceKeepsASingleRecord() = runTest(dispatcher) {
        val repository = FakeIntelligenceRepository()
        val viewModel = newViewModel(repository, FakeIpLookup())

        viewModel.save("203.0.113.10")
        advanceUntilIdle()
        viewModel.save("203.0.113.10")
        advanceUntilIdle()

        assertEquals(1, repository.assets.value.size)
        assertEquals("Already Saved", viewModel.uiState.value.message?.title)
    }

    @Test
    fun invalidInputShowsAnErrorAndStoresNothing() = runTest(dispatcher) {
        val repository = FakeIntelligenceRepository()
        val lookup = FakeIpLookup()
        val viewModel = newViewModel(repository, lookup)

        viewModel.save("999.1.1.1")
        advanceUntilIdle()

        assertEquals(IpMessageType.ERROR, viewModel.uiState.value.message?.type)
        assertTrue(repository.assets.value.isEmpty())
        assertTrue(lookup.requestedIps.isEmpty())
    }

    @Test
    fun lookupAsksForConsentFirstAndSendsNothingUntilConfirmed() = runTest(dispatcher) {
        val repository = FakeIntelligenceRepository()
        val lookup = FakeIpLookup()
        val viewModel = newViewModel(repository, lookup)
        viewModel.save("203.0.113.10")
        advanceUntilIdle()
        val asset = viewModel.uiState.value.recentIpAssets.single()

        viewModel.requestLookup(asset)
        advanceUntilIdle()

        assertEquals(asset, viewModel.uiState.value.pendingConsentAsset)
        assertTrue("nothing may be sent before the user confirms", lookup.requestedIps.isEmpty())

        viewModel.dismissLookupConsent()
        advanceUntilIdle()

        assertNull(viewModel.uiState.value.pendingConsentAsset)
        assertTrue(lookup.requestedIps.isEmpty())
        assertEquals(IpLookupStatus.NOT_REQUESTED, repository.assets.value.single().ipLookupStatus)
    }

    @Test
    fun confirmingConsentRunsTheLookupAndStoresTheResult() = runTest(dispatcher) {
        val repository = FakeIntelligenceRepository()
        val lookup = FakeIpLookup()
        val viewModel = newViewModel(repository, lookup)
        viewModel.save("203.0.113.10")
        advanceUntilIdle()
        val asset = viewModel.uiState.value.recentIpAssets.single()

        viewModel.requestLookup(asset)
        viewModel.confirmLookupConsent()
        advanceUntilIdle()

        assertEquals(listOf("203.0.113.10"), lookup.requestedIps)
        val stored = viewModel.uiState.value.recentIpAssets.single()
        assertEquals(IpLookupStatus.SUCCESS, stored.ipLookupStatus)
        assertEquals("TestNet", stored.ipGeolocation?.isp)
        assertEquals(IpAssetStatus.LOOKUP_SUCCESS, ipAssetStatus(stored, null))
        assertNull(viewModel.uiState.value.lookupInProgressAssetId)
        assertEquals("Lookup Complete", viewModel.uiState.value.message?.title)
    }

    @Test
    fun consentIsRememberedForTheRestOfTheSession() = runTest(dispatcher) {
        val repository = FakeIntelligenceRepository()
        val lookup = FakeIpLookup()
        val viewModel = newViewModel(repository, lookup)
        viewModel.save("203.0.113.10")
        advanceUntilIdle()
        viewModel.save("198.51.100.7")
        advanceUntilIdle()
        val first = repository.assets.value.first { it.normalizedValue == "203.0.113.10" }
        val second = repository.assets.value.first { it.normalizedValue == "198.51.100.7" }

        viewModel.requestLookup(first)
        viewModel.confirmLookupConsent()
        advanceUntilIdle()
        viewModel.requestLookup(second)
        advanceUntilIdle()

        assertNull("no second confirmation expected", viewModel.uiState.value.pendingConsentAsset)
        assertEquals(listOf("203.0.113.10", "198.51.100.7"), lookup.requestedIps)
    }

    @Test
    fun enrichedAssetsAreNotLookedUpAgain() = runTest(dispatcher) {
        val repository = FakeIntelligenceRepository()
        val lookup = FakeIpLookup()
        val viewModel = newViewModel(repository, lookup)
        viewModel.save("203.0.113.10")
        advanceUntilIdle()
        viewModel.requestLookup(viewModel.uiState.value.recentIpAssets.single())
        viewModel.confirmLookupConsent()
        advanceUntilIdle()

        viewModel.requestLookup(viewModel.uiState.value.recentIpAssets.single())
        advanceUntilIdle()

        assertEquals(1, lookup.requestedIps.size)
        assertNull(viewModel.uiState.value.pendingConsentAsset)
    }

    @Test
    fun providerFailureKeepsTheLocalRecordAndMarksTheLookupAsFailed() = runTest(dispatcher) {
        val repository = FakeIntelligenceRepository()
        val lookup = FakeIpLookup { throw IOException("offline") }
        val viewModel = newViewModel(repository, lookup)
        viewModel.save("203.0.113.10")
        advanceUntilIdle()

        viewModel.requestLookup(viewModel.uiState.value.recentIpAssets.single())
        viewModel.confirmLookupConsent()
        advanceUntilIdle()

        val stored = viewModel.uiState.value.recentIpAssets.single()
        assertEquals("203.0.113.10", stored.normalizedValue)
        assertEquals(IpLookupStatus.UNAVAILABLE, stored.ipLookupStatus)
        assertNull(stored.ipGeolocation)
        assertEquals(IpAssetStatus.LOOKUP_FAILED, ipAssetStatus(stored, null))
        assertEquals("Lookup Failed", viewModel.uiState.value.message?.title)
        assertNull(viewModel.uiState.value.lookupInProgressAssetId)
    }

    @Test
    fun aRunningLookupIsPendingAndASecondRequestIsIgnored() = runTest(dispatcher) {
        val repository = FakeIntelligenceRepository()
        val gate = CompletableDeferred<IpGeolocation>()
        val lookup = FakeIpLookup { gate.await() }
        val viewModel = newViewModel(repository, lookup)
        viewModel.save("203.0.113.10")
        advanceUntilIdle()
        val asset = viewModel.uiState.value.recentIpAssets.single()

        viewModel.requestLookup(asset)
        viewModel.confirmLookupConsent()
        advanceUntilIdle()

        assertEquals(asset.id, viewModel.uiState.value.lookupInProgressAssetId)
        assertEquals(
            IpAssetStatus.LOOKUP_PENDING,
            ipAssetStatus(asset, viewModel.uiState.value.lookupInProgressAssetId),
        )

        viewModel.requestLookup(asset)
        advanceUntilIdle()
        assertEquals(1, lookup.requestedIps.size)

        gate.complete(IpGeolocation(country = "ID", isp = "TestNet"))
        advanceUntilIdle()

        assertNull(viewModel.uiState.value.lookupInProgressAssetId)
        assertEquals(IpLookupStatus.SUCCESS, viewModel.uiState.value.recentIpAssets.single().ipLookupStatus)
    }

    @Test
    fun cancellationIsNotTurnedIntoAFailedLookup() = runTest(dispatcher) {
        val repository = FakeIntelligenceRepository()
        val lookup = FakeIpLookup { throw CancellationException("scope cancelled") }
        val viewModel = newViewModel(repository, lookup)
        viewModel.save("203.0.113.10")
        advanceUntilIdle()

        viewModel.requestLookup(viewModel.uiState.value.recentIpAssets.single())
        viewModel.confirmLookupConsent()
        advanceUntilIdle()

        val stored = repository.assets.value.single()
        assertEquals("a cancelled lookup must not be recorded as a failure", IpLookupStatus.NOT_REQUESTED, stored.ipLookupStatus)
        assertNull(viewModel.uiState.value.lookupInProgressAssetId)
        assertNull(viewModel.uiState.value.message)
    }

    @Test
    fun savingStateIsClearedEvenWhenTheDatabaseFails() = runTest(dispatcher) {
        val repository = FakeIntelligenceRepository(saveFailure = IllegalStateException("disk full"))
        val viewModel = newViewModel(repository, FakeIpLookup())

        viewModel.save("203.0.113.10")
        advanceUntilIdle()

        assertEquals("Save failed", viewModel.uiState.value.message?.title)
        assertTrue(!viewModel.uiState.value.isSaving)
        assertNotNull(viewModel.uiState.value.message)
    }
}

private class FakeIpLookup(
    private val behaviour: suspend (String) -> IpGeolocation = {
        IpGeolocation(country = "ID", isp = "TestNet")
    },
) : IpGeolocationLookup {
    val requestedIps = mutableListOf<String>()

    override suspend fun lookup(ipAddress: String): IpGeolocation {
        requestedIps += ipAddress
        return behaviour(ipAddress)
    }
}

private class FakeIntelligenceRepository(
    private val saveFailure: Exception? = null,
) : IntelligenceRepository {
    val assets = MutableStateFlow<List<AssetReference>>(emptyList())

    override suspend fun saveAsset(asset: AssetReference): AssetReference {
        saveFailure?.let { throw it }
        assets.update { it + asset }
        return asset
    }

    override suspend fun getAsset(assetId: String): AssetReference? =
        assets.value.firstOrNull { it.id == assetId }

    override suspend fun findAsset(type: AssetType, normalizedValue: String): AssetReference? =
        assets.value.firstOrNull { it.type == type && it.normalizedValue == normalizedValue }

    override suspend fun updateIpGeolocation(
        assetId: String,
        metadata: IpGeolocation?,
        checkedAt: Instant,
    ) {
        assets.update { list ->
            list.map { asset ->
                if (asset.id != assetId) {
                    asset
                } else {
                    asset.copy(
                        ipGeolocation = metadata,
                        ipLookupStatus = if (metadata != null) IpLookupStatus.SUCCESS else IpLookupStatus.UNAVAILABLE,
                        ipLookupAt = checkedAt,
                    )
                }
            }
        }
    }

    override fun observeAssets(): Flow<List<AssetReference>> = assets

    override suspend fun saveScanResult(bundle: ScanResultBundle) = error("not used")

    override suspend fun getScanResult(scanRunId: String): ScanResultBundle? = error("not used")

    override fun observeRecentScans(limit: Int): Flow<List<ScanRun>> = emptyFlow()

    override fun observeFindings(assetId: String): Flow<List<Finding>> = emptyFlow()

    override suspend fun getRiskAssessment(scanRunId: String): RiskAssessment? = error("not used")

    override suspend fun deleteAssetHistory(assetId: String): Boolean = error("not used")
}
