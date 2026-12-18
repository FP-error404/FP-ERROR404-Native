package com.fperror404.app.ui.webaudit

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlinx.coroutines.runBlocking

class WebAuditPassiveModulesTest {
    @Test
    fun cookieParserReportsFlagsAndPrefixViolations() {
        val cookies = WebAuditCookieParser.parse(
            listOf(
                "session=abc; Path=/; SameSite=None",
                "__Host-auth=xyz; Domain=example.com; Path=/; HttpOnly",
            ),
        )

        assertEquals(2, cookies.size)
        assertTrue(cookies[0].issues.any { it.contains("Secure") })
        assertTrue(cookies[1].issues.any { it.contains("__Host-") })
        assertTrue(cookies[1].flags.contains("HttpOnly"))
    }

    @Test
    fun cspDeepParserFindsUnsafeDirectivesWildcardAndMissingDirectives() {
        val checks = WebAuditDeepAnalyzers.headerChecks(
            headers = mapOf(
                "content-security-policy" to listOf("default-src *; script-src 'self' 'unsafe-inline' 'unsafe-eval'"),
            ),
            redirectChain = emptyList(),
        )
        val csp = checks.first { it.name == "CSP Deep Parser" }

        assertEquals(WebCheckStatus.FAIL, csp.status)
        assertTrue(csp.value.contains("unsafe-inline"))
        assertTrue(csp.value.contains("unsafe-eval"))
        assertTrue(csp.value.contains("wildcard"))
        assertTrue(csp.value.contains("missing frame-ancestors"))
    }

    @Test
    fun hstsParserReportsMaxAgeAndIncludeSubdomains() {
        val checks = buildWebAuditChecks(
            isHttps = true,
            responseHeaders = mapOf("strict-transport-security" to listOf("max-age=31536000; includeSubDomains; preload")),
        )
        val hsts = checks.first { it.name == "HSTS" }
        assertEquals(WebCheckStatus.PASS, hsts.status)
        assertTrue(hsts.value.contains("max-age=31536000"))
        assertTrue(hsts.value.contains("includeSubDomains"))
    }

    @Test
    fun passiveReconExtractsTitleGeneratorAndSensitiveRobotsPaths() {
        val html = "<html><head><title>Portal Home</title><meta name=\"generator\" content=\"CMS 1.2\"></head></html>"
        val (title, generator) = extractHtmlMetadata(html)
        val paths = findSensitiveRobotsDisallows("User-agent: *\nDisallow: /admin/\nDisallow: /images/")

        assertEquals("Portal Home", title)
        assertEquals("CMS 1.2", generator)
        assertEquals(listOf("/admin/"), paths)
    }

    @Test
    fun privateAddressIsBlockedUnlessLabModeIsEnabled() = runBlocking {
        try {
            WebAuditSsrFGuard.resolve("127.0.0.1", labMode = false)
            throw AssertionError("loopback address should be blocked")
        } catch (_: IllegalArgumentException) {
            // Expected guard behavior.
        }
        assertEquals("127.0.0.1", WebAuditSsrFGuard.resolve("127.0.0.1", labMode = true).first().hostAddress)
        try {
            WebAuditSsrFGuard.resolve("localhost.", labMode = false)
            throw AssertionError("trailing-dot localhost should be blocked")
        } catch (_: IllegalArgumentException) {
            // Hostname normalization must not bypass the local-host guard.
        }
    }

    @Test
    fun categoryScoreIgnoresNotCheckedControlsAndGradeBandsAreStable() {
        val checks = listOf(
            WebAuditCheck("one", WebCheckStatus.PASS, "ok", category = "TLS"),
            WebAuditCheck("two", WebCheckStatus.NOT_CHECKED, "unknown", category = "TLS"),
            WebAuditCheck("three", WebCheckStatus.WARNING, "warn", category = "DNS"),
        )
        val scores = calculateCategoryScores(checks)

        // "Could not check" is not "failed": TLS is judged on the one control that was evaluated.
        assertEquals(100, scores["TLS"])
        assertEquals(50, scores["DNS"])
        assertEquals("A+", gradeForScore(100))
        assertEquals("F", gradeForScore(59))
        assertFalse(scores.isEmpty())
    }
}
