package com.fperror404.app.ui.portscanner

import com.fperror404.app.ui.common.SaveStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class PortScannerUiStateTest {
    private val confirmed = PortScannerUiState(
        target = "own-server.example",
        authorizationConfirmed = true,
        report = PortScanReport(target = "own-server.example", addresses = emptyList()),
        errorMessage = "old error",
        saveStatus = SaveStatus.SAVED,
    )

    @Test
    fun changingTheTargetDropsTheAuthorizationAndTheOldResult() {
        val next = confirmed.withTarget("another.example")

        assertEquals("another.example", next.target)
        assertFalse(next.authorizationConfirmed)
        assertNull(next.report)
        assertNull(next.errorMessage)
        assertEquals(SaveStatus.NONE, next.saveStatus)
    }

    @Test
    fun anUnchangedTargetKeepsEverything() {
        assertSame(confirmed, confirmed.withTarget("own-server.example"))
    }

    @Test
    fun tickingTheBoxAfterTypingStillWorks() {
        val typed = PortScannerUiState().withTarget("own-server.example")

        assertFalse(typed.authorizationConfirmed)
        assertTrue(typed.copy(authorizationConfirmed = true).authorizationConfirmed)
    }
}
