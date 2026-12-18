package com.fperror404.app.ui.webaudit

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class WebAuditScoringTest {
    private fun allStrongHeaders(): Map<String, List<String>> = mapOf(
        "strict-transport-security" to listOf("max-age=31536000; includeSubDomains"),
        "x-frame-options" to listOf("DENY"),
        "content-security-policy" to listOf("default-src 'self'; object-src 'none'; base-uri 'self'"),
        "x-content-type-options" to listOf("nosniff"),
        "referrer-policy" to listOf("strict-origin-when-cross-origin"),
        "permissions-policy" to listOf("geolocation=(), camera=(), microphone=()"),
    )

    @Test
    fun allStrongControlsProduceMaximumScore() {
        val checks = buildWebAuditChecks(isHttps = true, responseHeaders = allStrongHeaders())

        assertEquals(100, calculateSecurityScore(checks))
        assertTrue(checks.all { it.status == WebCheckStatus.PASS })
        assertEquals(7, checks.size)
    }

    @Test
    fun hstsBelowSixMonthsAndWithoutSubdomainsIsWarning() {
        val headers = allStrongHeaders().toMutableMap()
        headers["strict-transport-security"] = listOf("max-age=86400")

        val checks = buildWebAuditChecks(isHttps = true, responseHeaders = headers)
        val hsts = checks.first { it.name == "HSTS" }

        assertEquals(WebCheckStatus.WARNING, hsts.status)
        assertEquals(WebAuditSeverity.HIGH, hsts.severity)
        assertTrue(hsts.remediation.contains("max-age=31536000"))
        assertEquals(88, calculateSecurityScore(checks)) // 12.5 earned points, rounded in the aggregate.
    }

    @Test
    fun hstsAtThresholdWithIncludeSubdomainsPasses() {
        val headers = allStrongHeaders().toMutableMap()
        headers["strict-transport-security"] = listOf("max-age=15552000; includeSubDomains")

        val hsts = buildWebAuditChecks(true, headers).first { it.name == "HSTS" }
        assertEquals(WebCheckStatus.PASS, hsts.status)
    }

    @Test
    fun invalidFrameOptionsFailsAndGivesClickjackingGuidance() {
        val headers = allStrongHeaders().toMutableMap()
        headers["x-frame-options"] = listOf("ALLOWALL")

        val check = buildWebAuditChecks(true, headers).first { it.name == "X-Frame-Options" }
        assertEquals(WebCheckStatus.FAIL, check.status)
        assertTrue(check.impact.contains("clickjacking"))
        assertTrue(check.remediation.contains("X-Frame-Options: DENY"))
    }

    @Test
    fun xContentTypeOptionsMustBeNosniff() {
        val headers = allStrongHeaders().toMutableMap()
        headers["x-content-type-options"] = listOf("nosniff-invalid")

        val check = buildWebAuditChecks(true, headers).first { it.name == "X-Content-Type-Options" }
        assertEquals(WebCheckStatus.FAIL, check.status)
        assertTrue(check.remediation.contains("X-Content-Type-Options: nosniff"))
    }

    @Test
    fun cspUnsafeInlineAndUnsafeEvalAreWarnings() {
        val headers = allStrongHeaders().toMutableMap()
        headers["content-security-policy"] = listOf("default-src 'self'; script-src 'self' 'unsafe-inline' 'unsafe-eval'")

        val check = buildWebAuditChecks(true, headers).first { it.name == "Content-Security-Policy" }
        assertEquals(WebCheckStatus.WARNING, check.status)
        assertEquals(WebAuditSeverity.HIGH, check.severity)
        assertTrue(check.value.contains("unsafe-eval"))
    }


    @Test
    fun emptyCspIsReportedAsWarning() {
        val headers = allStrongHeaders().toMutableMap()
        headers["content-security-policy"] = listOf("")

        val check = buildWebAuditChecks(true, headers).first { it.name == "Content-Security-Policy" }
        assertEquals(WebCheckStatus.WARNING, check.status)
        assertEquals(WebAuditSeverity.MEDIUM, check.severity)
    }

    @Test
    fun missingReferrerAndPermissionsPoliciesBecomeLowWarnings() {
        val headers = allStrongHeaders().toMutableMap()
        headers.remove("referrer-policy")
        headers.remove("permissions-policy")

        val checks = buildWebAuditChecks(true, headers)
        assertEquals(WebCheckStatus.WARNING, checks.first { it.name == "Referrer-Policy" }.status)
        assertEquals(WebCheckStatus.WARNING, checks.first { it.name == "Permissions-Policy" }.status)
        assertEquals(2, checks.count { it.severity == WebAuditSeverity.LOW && it.status == WebCheckStatus.WARNING })
    }

    @Test
    fun broadPermissionsPolicyIsWarning() {
        val headers = allStrongHeaders().toMutableMap()
        headers["permissions-policy"] = listOf("camera=*")

        val check = buildWebAuditChecks(true, headers).first { it.name == "Permissions-Policy" }
        assertEquals(WebCheckStatus.WARNING, check.status)
        assertTrue(check.impact.contains("wildcard"))
    }

    @Test
    fun httpTargetDoesNotPretendUnrequestedHeadersAreMissing() {
        val checks = buildWebAuditChecks(isHttps = false, responseHeaders = null)

        assertEquals(0, calculateSecurityScore(checks))
        assertEquals("DISABLED", checks.first().value)
        assertEquals(WebCheckStatus.FAIL, checks.first().status)
        assertTrue(checks.drop(1).all { it.status == WebCheckStatus.NOT_CHECKED })
    }

    @Test
    fun warningEarnsHalfItsWeightAndPriorityIsSeverityBased() {
        val checks = buildWebAuditChecks(true, allStrongHeaders().toMutableMap().apply {
            this["strict-transport-security"] = listOf("max-age=86400")
            this["content-security-policy"] = listOf("default-src 'self'; script-src 'unsafe-eval'")
        })

        assertEquals(80, calculateSecurityScore(checks))
        assertTrue(priorityRecommendation(checks).contains("HSTS"))
    }
}
