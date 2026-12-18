package com.fperror404.app.ui.hashchecker

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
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
import java.io.IOException

@OptIn(ExperimentalCoroutinesApi::class)
class HashCheckerViewModelTest {
    private val dispatcher = StandardTestDispatcher()
    private val unusedHasher = object : FileHasher {
        override suspend fun hash(uri: android.net.Uri): SelectedFileHash = error("not used")
    }

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun viewModel() = HashCheckerViewModel(unusedHasher, ioDispatcher = dispatcher)

    private fun file(name: String) = SelectedFileHash(name, 3L, "ab".repeat(32))

    @Test
    fun successfulHashPublishesTheFileAndStopsLoading() = runTest(dispatcher) {
        val vm = viewModel()

        vm.startHashing { file("a.bin") }
        assertTrue(vm.uiState.value.isHashing)
        advanceUntilIdle()

        assertEquals("a.bin", vm.uiState.value.selectedFile?.name)
        assertFalse(vm.uiState.value.isHashing)
        assertNull(vm.uiState.value.errorMessage)
    }

    @Test
    fun failureShowsAMessageAndClearsTheLoadingFlag() = runTest(dispatcher) {
        val vm = viewModel()

        vm.startHashing { throw IOException("disk gone") }
        advanceUntilIdle()

        assertEquals("disk gone", vm.uiState.value.errorMessage)
        assertFalse(vm.uiState.value.isHashing)
        assertNull(vm.uiState.value.selectedFile)
    }

    @Test
    fun securityExceptionGetsAFriendlyMessage() = runTest(dispatcher) {
        val vm = viewModel()

        vm.startHashing { throw SecurityException("denied") }
        advanceUntilIdle()

        assertTrue(vm.uiState.value.errorMessage.orEmpty().contains("Permission"))
    }

    @Test
    fun aNewSelectionCancelsTheRunningOneAndOnlyTheNewestResultIsShown() = runTest(dispatcher) {
        val vm = viewModel()
        val firstGate = CompletableDeferred<Unit>()

        vm.startHashing {
            firstGate.await()
            file("old.bin")
        }
        advanceUntilIdle()
        vm.startHashing { file("new.bin") }
        advanceUntilIdle()
        firstGate.complete(Unit)
        advanceUntilIdle()

        assertEquals("new.bin", vm.uiState.value.selectedFile?.name)
        assertFalse(vm.uiState.value.isHashing)
    }
}
