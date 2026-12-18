package com.fperror404.app.ui.webaudit

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class WebAuditUiStateTest {
    private val confirmed = WebAuditUiState(
        target = "https://own-site.example",
        authorized = true,
        report = WebAuditReport(
            targetUrl = "https://own-site.example",
            httpStatusCode = 200,
            checks = emptyList(),
            score = 90,
        ),
        errorMessage = "old error",
        saveStatus = WebAuditSaveStatus.FAILED,
        saveError = "disk full",
    )

    @Test
    fun changingTheTargetDropsTheAuthorizationAndTheOldResult() {
        val next = confirmed.withTarget("https://another.example")

        assertEquals("https://another.example", next.target)
        assertFalse(next.authorized)
        assertNull(next.report)
        assertNull(next.errorMessage)
        assertEquals(WebAuditSaveStatus.NONE, next.saveStatus)
        assertNull(next.saveError)
    }

    @Test
    fun anUnchangedTargetKeepsEverything() {
        assertSame(confirmed, confirmed.withTarget("https://own-site.example"))
    }

    @Test
    fun switchingLabModeEitherWayDropsTheAuthorization() {
        val on = confirmed.withLabMode(true)
        assertTrue(on.labMode)
        assertFalse(on.authorized)
        assertNull(on.report)

        val off = on.copy(authorized = true).withLabMode(false)
        assertFalse(off.labMode)
        assertFalse(off.authorized)
    }

    @Test
    fun anUnchangedLabModeKeepsEverything() {
        assertSame(confirmed, confirmed.withLabMode(false))
    }
}
