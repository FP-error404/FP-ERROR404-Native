package com.fperror404.app.ui.spamshield

import com.fperror404.domain.model.BlockedNotificationLog
import com.fperror404.domain.repository.SpamLogRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class SpamShieldViewModelTest {
    private val dispatcher = UnconfinedTestDispatcher()

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun log(id: Long) = BlockedNotificationLog(
        id = id,
        sender = "Sender $id",
        snippet = "snippet $id",
        timestamp = id,
    )

    @Test
    fun logsAreExposedAsDomainModels() = runTest(dispatcher) {
        val repository = FakeSpamLogRepository()
        repository.logs.value = listOf(log(2), log(1))
        val viewModel = SpamShieldViewModel(repository)
        backgroundScope.launch { viewModel.logs.collect { } }
        advanceUntilIdle()

        assertEquals(listOf(2L, 1L), viewModel.logs.value.map { it.id })
        assertEquals("Sender 2", viewModel.logs.value.first().sender)
    }

    @Test
    fun clearingHistorySucceedsAndEmptiesTheLog() = runTest(dispatcher) {
        val repository = FakeSpamLogRepository()
        repository.logs.value = listOf(log(1))
        val viewModel = SpamShieldViewModel(repository)
        backgroundScope.launch { viewModel.logs.collect { } }
        advanceUntilIdle()

        viewModel.clearHistory()
        advanceUntilIdle()

        assertTrue(viewModel.logs.value.isEmpty())
        assertTrue(viewModel.historyState.value.clearCompleted)
        assertFalse(viewModel.historyState.value.isClearing)
        assertNull(viewModel.historyState.value.errorMessage)
    }

    @Test
    fun clearFailureIsSurfacedInsteadOfBeingSilentlyIgnored() = runTest(dispatcher) {
        val repository = FakeSpamLogRepository(clearFailure = IllegalStateException("db locked"))
        repository.logs.value = listOf(log(1))
        val viewModel = SpamShieldViewModel(repository)

        viewModel.clearHistory()
        advanceUntilIdle()

        val state = viewModel.historyState.value
        assertTrue(state.errorMessage.orEmpty().contains("db locked"))
        assertFalse(state.isClearing)
        assertFalse(state.clearCompleted)

        viewModel.dismissHistoryMessage()
        assertNull(viewModel.historyState.value.errorMessage)
    }

    @Test
    fun cancellationIsRethrownNotReportedAsAFailure() = runTest(dispatcher) {
        val repository = FakeSpamLogRepository(clearFailure = CancellationException("screen closed"))
        val viewModel = SpamShieldViewModel(repository)

        viewModel.clearHistory()
        advanceUntilIdle()

        assertEquals(SpamHistoryUiState(), viewModel.historyState.value)
    }

    @Test
    fun aSecondClearWhileOneIsRunningIsIgnored() = runTest(dispatcher) {
        val gate = CompletableDeferred<Unit>()
        val repository = FakeSpamLogRepository(clearGate = gate)
        val viewModel = SpamShieldViewModel(repository)

        viewModel.clearHistory()
        advanceUntilIdle()
        assertTrue(viewModel.historyState.value.isClearing)

        viewModel.clearHistory()
        advanceUntilIdle()
        assertEquals(1, repository.clearCalls)

        gate.complete(Unit)
        advanceUntilIdle()
        assertTrue(viewModel.historyState.value.clearCompleted)
    }
}

private class FakeSpamLogRepository(
    private val clearFailure: Throwable? = null,
    private val clearGate: CompletableDeferred<Unit>? = null,
) : SpamLogRepository {
    val logs = MutableStateFlow<List<BlockedNotificationLog>>(emptyList())
    var clearCalls = 0
        private set

    override fun observeRecent(limit: Int): Flow<List<BlockedNotificationLog>> = logs

    override suspend fun recordBlocked(sender: String, snippet: String, timestamp: Long) {
        logs.value = listOf(BlockedNotificationLog(0, sender, snippet, timestamp)) + logs.value
    }

    override suspend fun clearAll() {
        clearCalls++
        clearGate?.await()
        clearFailure?.let { throw it }
        logs.value = emptyList()
    }
}
