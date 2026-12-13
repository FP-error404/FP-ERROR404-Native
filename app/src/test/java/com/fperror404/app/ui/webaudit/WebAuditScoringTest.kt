package com.fperror404.app.ui.webaudit

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class WebAuditScoringTest {
    @Test
    fun allSecurityChecksPresentProducesMaximumScore() {
        val checks = buildWebAuditChecks(
            isHttps = true,
            responseHeaderNames = setOf(
                "strict-transport-security",
                "x-frame-options",
                "content-security-policy",
                "x-content-type-options",
            ),
        )

        assertEquals(100, calculateSecurityScore(checks))
        assertTrue(checks.all { it.status == WebCheckStatus.PASS })
    }

    @Test
    fun missingHeadersReduceScoreByTwentyPointsEach() {
        val checks = buildWebAuditChecks(
            isHttps = true,
            responseHeaderNames = setOf("strict-transport-security"),
        )

        assertEquals(40, calculateSecurityScore(checks))
        assertEquals("MISSING", checks.first { it.name == "X-Frame-Options" }.value)
    }

    @Test
    fun httpTargetDoesNotPretendUnrequestedHeadersAreMissing() {
        val checks = buildWebAuditChecks(
            isHttps = false,
            responseHeaderNames = null,
        )

        assertEquals(0, calculateSecurityScore(checks))
        assertEquals("DISABLED", checks.first().value)
        assertTrue(checks.drop(1).all { it.status == WebCheckStatus.NOT_CHECKED })
    }
}
