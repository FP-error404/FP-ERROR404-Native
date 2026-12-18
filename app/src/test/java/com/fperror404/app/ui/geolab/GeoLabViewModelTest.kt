package com.fperror404.app.ui.geolab

import android.location.Location
import com.fperror404.domain.model.GeoLocationRecord
import com.fperror404.domain.repository.GeoLocationHistoryRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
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
class GeoLabViewModelTest {
    private val dispatcher = UnconfinedTestDispatcher()

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private val unusedLocationClient = object : LocationClient {
        override suspend fun getCurrentFineLocation(): Location = error("not used in these tests")
    }

    private fun record(id: Long) = GeoLocationRecord(
        id = id,
        latitude = 1.0,
        longitude = 2.0,
        accuracyMeters = 5f,
        provider = "gps",
        capturedAtEpochMillis = id,
    )

    @Test
    fun retentionPurgeRunsWhenTheScreenOpens() = runTest(dispatcher) {
        val repository = FakeGeoRepository()

        GeoLabViewModel(repository, unusedLocationClient)
        advanceUntilIdle()

        assertEquals(1, repository.purgeCalls)
    }

    @Test
    fun aFailingPurgeDoesNotBreakTheHistoryList() = runTest(dispatcher) {
        val repository = FakeGeoRepository(purgeFailure = IllegalStateException("db busy"))
        repository.history.value = listOf(record(1))

        val viewModel = GeoLabViewModel(repository, unusedLocationClient)
        advanceUntilIdle()

        assertEquals(1, viewModel.uiState.value.history.size)
        assertNull(viewModel.uiState.value.errorMessage)
    }

    @Test
    fun clearingHistoryEmptiesTheList() = runTest(dispatcher) {
        val repository = FakeGeoRepository()
        repository.history.value = listOf(record(1), record(2))
        val viewModel = GeoLabViewModel(repository, unusedLocationClient)
        advanceUntilIdle()
        assertEquals(2, viewModel.uiState.value.history.size)

        viewModel.clearHistory()
        advanceUntilIdle()

        assertTrue(viewModel.uiState.value.history.isEmpty())
        assertNull(viewModel.uiState.value.errorMessage)
    }

    @Test
    fun clearFailureIsReportedToTheUi() = runTest(dispatcher) {
        val repository = FakeGeoRepository(deleteFailure = IllegalStateException("disk error"))
        val viewModel = GeoLabViewModel(repository, unusedLocationClient)
        advanceUntilIdle()

        viewModel.clearHistory()
        advanceUntilIdle()

        val message = viewModel.uiState.value.errorMessage
        assertNotNull(message)
        assertTrue(message.orEmpty().contains("disk error"))
    }

    @Test
    fun cancellationDuringClearIsNotShownAsAnError() = runTest(dispatcher) {
        val repository = FakeGeoRepository(deleteFailure = CancellationException("screen closed"))
        val viewModel = GeoLabViewModel(repository, unusedLocationClient)
        advanceUntilIdle()

        viewModel.clearHistory()
        advanceUntilIdle()

        assertNull(viewModel.uiState.value.errorMessage)
    }
}

private class FakeGeoRepository(
    private val purgeFailure: Exception? = null,
    private val deleteFailure: Throwable? = null,
) : GeoLocationHistoryRepository {
    val history = MutableStateFlow<List<GeoLocationRecord>>(emptyList())
    var purgeCalls = 0
        private set

    override suspend fun save(record: GeoLocationRecord): GeoLocationRecord = record

    override fun observeHistory(limit: Int): Flow<List<GeoLocationRecord>> = history

    override suspend fun purgeExpired(): Int {
        purgeCalls++
        purgeFailure?.let { throw it }
        return 0
    }

    override suspend fun deleteAll() {
        deleteFailure?.let { throw it }
        history.value = emptyList()
    }
}
