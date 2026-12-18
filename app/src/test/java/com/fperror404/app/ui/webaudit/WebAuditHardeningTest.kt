package com.fperror404.app.ui.webaudit

import java.io.ByteArrayInputStream
import java.io.IOException
import kotlinx.coroutines.runBlocking
import okhttp3.MediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.Buffer
import okio.BufferedSource
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class WebAuditHardeningTest {
    // ---- scoring and coverage -------------------------------------------------------------

    @Test
    fun unscoredAndNotCheckedControlsDoNotMoveScoreOrCoverageDenominatorWrongly() {
        val checks = listOf(
            WebAuditCheck("one", WebCheckStatus.PASS, "ok", category = "TLS"),
            WebAuditCheck("two", WebCheckStatus.NOT_CHECKED, "unknown", category = "TLS"),
            WebAuditCheck("three", WebCheckStatus.WARNING, "warn", category = "DNS"),
            WebAuditCheck("four", WebCheckStatus.NOT_CHECKED, "unknown", category = "Cookies"),
            WebAuditCheck("optional", WebCheckStatus.PASS, "optional", category = "TLS", scored = false),
        )

        val scores = calculateCategoryScores(checks)

        assertEquals(100, scores["TLS"])
        assertEquals(50, scores["DNS"])
        assertFalse("a category with nothing evaluated is omitted, not scored 0", scores.containsKey("Cookies"))
        // 4 scored controls (the optional one is excluded), 2 of them evaluated.
        assertEquals(50, calculateCoveragePercent(checks))
        assertEquals(75, calculateSuiteScore(scores))
    }

    @Test
    fun failedControlsStillCountAgainstTheScore() {
        val checks = listOf(
            WebAuditCheck("a", WebCheckStatus.FAIL, "bad", category = "TLS"),
            WebAuditCheck("b", WebCheckStatus.PASS, "ok", category = "TLS"),
        )
        assertEquals(50, calculateCategoryScores(checks)["TLS"])
        assertEquals(100, calculateCoveragePercent(checks))
    }

    @Test
    fun gradeIsNotApplicableWhenNothingScoredCouldBeEvaluated() {
        val checks = listOf(WebAuditCheck("a", WebCheckStatus.NOT_CHECKED, "?", category = "TLS"))
        val coverage = calculateCoveragePercent(checks)

        assertEquals(0, coverage)
        assertEquals("N/A", gradeForCoverage(calculateSuiteScore(calculateCategoryScores(checks)), coverage))
        assertEquals("B", gradeForCoverage(85, 100))
    }

    // ---- contextual DNS / email checks ----------------------------------------------------

    private fun dns(vararg records: Pair<String, List<String>>) = DnsInspection(
        host = "www.example.com",
        records = mapOf(
            "A" to listOf("203.0.113.9"),
            "AAAA" to emptyList(),
            "MX" to emptyList(),
            "CAA" to emptyList(),
            "SPF" to emptyList(),
            "DMARC" to emptyList(),
            "DKIM heuristic" to emptyList(),
        ) + records.toMap(),
        dnssecAuthenticated = true,
        dkimSelectorsChecked = listOf("default"),
    )

    @Test
    fun aPlainWebHostIsNotMarkedDownForMissingMailOrOptionalRecords() {
        val checks = WebAuditDeepAnalyzers.dnsChecks(dns()).associateBy { it.name }

        assertTrue(checks.getValue("DNS A").scored)
        assertEquals(WebCheckStatus.PASS, checks.getValue("DNS A").status)
        listOf("DNS AAAA", "DNS MX", "DNS CAA", "SPF", "DMARC", "DKIM (selector heuristic)").forEach { name ->
            val check = checks.getValue(name)
            assertFalse("$name should not be scored for a host without mail", check.scored)
            assertEquals("$name should not be a warning", WebCheckStatus.PASS, check.status)
        }
    }

    @Test
    fun aMailDomainMissingSpfAndDmarcIsScoredAndWarned() {
        val checks = WebAuditDeepAnalyzers.dnsChecks(dns("MX" to listOf("10 mail.example.com."))).associateBy { it.name }

        assertEquals(WebCheckStatus.WARNING, checks.getValue("SPF").status)
        assertTrue(checks.getValue("SPF").scored)
        assertEquals(WebCheckStatus.WARNING, checks.getValue("DMARC").status)
        assertTrue(checks.getValue("DMARC").scored)
        // The common-selector DKIM guess can never prove absence, so it never changes the score.
        assertFalse(checks.getValue("DKIM (selector heuristic)").scored)
    }

    // ---- CSP ------------------------------------------------------------------------------

    private fun cspCheck(policy: String): WebAuditCheck = WebAuditDeepAnalyzers.headerChecks(
        headers = mapOf("content-security-policy" to listOf(policy)),
        redirectChain = emptyList(),
    ).first { it.name == "CSP Deep Parser" }

    @Test
    fun objectSrcFallsBackToDefaultSrc() {
        val check = cspCheck("default-src 'self'; frame-ancestors 'none'; base-uri 'self'")

        assertFalse(check.value.contains("object-src"))
        assertEquals(WebCheckStatus.PASS, check.status)
    }

    @Test
    fun objectSrcIsReportedWhenNeitherItNorDefaultSrcIsSet() {
        val check = cspCheck("script-src 'self'; frame-ancestors 'none'; base-uri 'self'")

        assertTrue(check.value.contains("missing object-src"))
    }

    @Test
    fun subdomainWildcardIsAWarningButBareWildcardFails() {
        val subdomain = cspCheck("default-src 'self'; script-src https://*.cdn.example.com; frame-ancestors 'none'; base-uri 'self'")
        assertTrue(subdomain.value.contains("subdomain wildcard"))
        assertFalse(subdomain.value.contains("wildcard source"))
        assertEquals(WebCheckStatus.WARNING, subdomain.status)

        val bare = cspCheck("default-src 'self'; script-src *; frame-ancestors 'none'; base-uri 'self'")
        assertTrue(bare.value.contains("wildcard source"))
        assertEquals(WebCheckStatus.FAIL, bare.status)
    }

    // ---- bounded reading (DoH parsing itself needs org.json, which has no unit-test dependency) ----

    @Test
    fun readAtMostReturnsSmallBodiesAndRejectsOversizedOnes() {
        assertEquals(5, readAtMost(ByteArrayInputStream(ByteArray(5)), 10).size)
        assertEquals(10, readAtMost(ByteArrayInputStream(ByteArray(10)), 10).size)
        try {
            readAtMost(ByteArrayInputStream(ByteArray(11)), 10)
            fail("a body over the limit must not be silently truncated")
        } catch (_: IOException) {
            // expected
        }
    }

    private fun clientReturning(
        code: Int = 200,
        contentType: String = "application/dns-json",
        body: ResponseBody,
    ): OkHttpClient = OkHttpClient.Builder()
        .addInterceptor { chain ->
            Response.Builder()
                .request(chain.request())
                .protocol(Protocol.HTTP_1_1)
                .code(code)
                .message("test")
                .header("content-type", contentType)
                .body(body)
                .build()
        }
        .build()

    private fun fetch(client: OkHttpClient, limit: Int = 1024, requireJson: Boolean = true): String = runBlocking {
        client.newCall(Request.Builder().url("https://resolver.test/dns-query").build())
            .awaitBoundedString(limit, requireJson)
    }

    @Test
    fun boundedFetchReturnsAValidJsonBody() {
        val client = clientReturning(body = """{"Status":0}""".toResponseBody(null))
        assertEquals("""{"Status":0}""", fetch(client))
    }

    @Test
    fun boundedFetchRejectsErrorStatusWrongContentTypeAndOversizedBodies() {
        listOf(
            clientReturning(code = 503, body = "{}".toResponseBody(null)),
            clientReturning(contentType = "text/html", body = "<html></html>".toResponseBody(null)),
            // Advertised length already over the limit.
            clientReturning(body = ByteArray(2_048).toResponseBody(null)),
            // Unknown length: caught while streaming.
            clientReturning(body = unknownLengthBody(ByteArray(2_048))),
        ).forEach { client ->
            try {
                fetch(client)
                fail("expected the bounded fetch to be rejected")
            } catch (_: IOException) {
                // expected
            }
        }
    }

    private fun unknownLengthBody(bytes: ByteArray): ResponseBody = object : ResponseBody() {
        override fun contentType(): MediaType? = null
        override fun contentLength(): Long = -1L
        override fun source(): BufferedSource = Buffer().write(bytes)
    }
}
