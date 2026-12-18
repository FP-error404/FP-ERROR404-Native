package com.fperror404.app.ui.webaudit

import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.withTimeout
import java.net.InetAddress
import java.util.Locale
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

/** M12.2–M12.7 orchestration. Every probe is read-only and runs serially with bounded requests. */
internal class WebAuditSuiteScanner {
    /**
     * The whole audit shares one deadline on top of the per-request timeouts. On expiry the
     * coroutine is cancelled, which closes any socket blocked in the TLS inspector, and
     * [kotlinx.coroutines.TimeoutCancellationException] reaches the caller.
     */
    suspend fun audit(
        rawTarget: String,
        authorized: Boolean,
        labMode: Boolean,
        onStage: (String) -> Unit = {},
    ): WebAuditReport = withTimeout(AUDIT_DEADLINE_MILLIS) {
        runAudit(rawTarget, authorized, labMode, onStage)
    }

    private suspend fun runAudit(rawTarget: String, authorized: Boolean, labMode: Boolean, onStage: (String) -> Unit): WebAuditReport {
        require(authorized) { "Confirm that you own the target or have explicit permission to audit it." }
        val target = parseTarget(rawTarget)
        val notes = mutableListOf<String>(
            "Passive-only mode: no exploitation, brute force, form submission, crawling, or state-changing requests are performed.",
            "Network policy: 10-second per-request timeout, ${AUDIT_DEADLINE_MILLIS / 1000}-second limit for the whole audit, one in-flight request, maximum 5 redirects per URL, and a bounded 256 KiB response sample.",
        )
        val host = target.host
        val isHttps = target.scheme == "https"
        var addresses: List<InetAddress>? = null
        var rootSnapshot: PassiveHttpSnapshot? = null
        var tls: TlsInspection? = null
        var dns: DnsInspection? = null
        var securityTxt: String? = null
        var robotsPaths: List<String> = emptyList()
        var title: String? = null
        var generator: String? = null
        var cookies: List<CookieInspection> = emptyList()
        var redirects: List<String> = emptyList()
        var headerValues: Map<String, List<String>>? = null

        onStage("Resolving host")
        try {
            addresses = WebAuditSsrFGuard.resolve(host, labMode)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            if (!labMode) throw error
            notes += "Target DNS resolution note: ${error.message ?: "unavailable"}"
        }

        if (isHttps && addresses != null) {
            onStage("Inspecting TLS certificate")
            try {
                tls = WebAuditRequestGate.run { WebAuditTlsInspector.inspect(host, addresses!!) }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                notes += "TLS inspection unavailable: ${error.message ?: error.javaClass.simpleName}"
            }
        }

        try {
            if (isDnsName(host) && !labMode) {
                onStage("Checking DNS and email records")
                notes += "DNS records for this hostname were looked up through Cloudflare DNS-over-HTTPS (cloudflare-dns.com), so the hostname was disclosed to that third-party resolver. Lab mode skips this."
                dns = WebAuditDohClient.inspect(host)
            } else {
                notes += if (labMode) "DNS-over-HTTPS checks were skipped in Lab mode to avoid disclosing local test hostnames to an external resolver." else "DNS-over-HTTPS checks were skipped because the target is an IP literal or local-only hostname."
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            notes += "DNS-over-HTTPS inspection unavailable: ${error.message ?: error.javaClass.simpleName}"
        }

        if (isHttps && addresses != null) {
            onStage("Fetching headers and cookies")
            try {
                rootSnapshot = fetchPassive(target, labMode)
                headerValues = rootSnapshot.headers
                cookies = WebAuditCookieParser.parse(rootSnapshot.headers["set-cookie"].orEmpty())
                redirects = rootSnapshot.redirects
                if (redirects.isNotEmpty()) notes += "Redirects were followed passively after validating each destination; no more than five redirects were followed for this URL."
                val metadata = extractHtmlMetadata(rootSnapshot.body)
                title = metadata.first
                generator = metadata.second

                onStage("Reading security.txt and robots.txt")
                val securityUrl = rootSnapshot.url.newBuilder()
                    .encodedPath("/.well-known/security.txt").query(null).build()
                val robotsUrl = rootSnapshot.url.newBuilder()
                    .encodedPath("/robots.txt").query(null).build()
                securityTxt = try {
                    val result = fetchPassive(securityUrl, labMode, bodyLimit = 64 * 1024)
                    if (result.statusCode in 200..299) result.body else null
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (error: Exception) {
                    notes += "security.txt fetch unavailable: ${error.message ?: "request failed"}"
                    null
                }
                val robotsText = try {
                    val result = fetchPassive(robotsUrl, labMode, bodyLimit = 64 * 1024)
                    if (result.statusCode in 200..299) result.body else null
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (error: Exception) {
                    notes += "robots.txt fetch unavailable: ${error.message ?: "request failed"}"
                    null
                }
                robotsPaths = findSensitiveRobotsDisallows(robotsText.orEmpty())
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                notes += "HTTPS response inspection unavailable: ${error.message ?: error.javaClass.simpleName}"
            }
        } else if (!isHttps) {
            notes += "HTTP target was not requested. Website Audit sends no cleartext requests; enter the HTTPS URL to inspect headers, cookies, security.txt, and robots.txt."
        }

        val checks = buildWebAuditChecks(isHttps, headerValues).toMutableList()
        checks += WebAuditDeepAnalyzers.tlsChecks(tls)
        checks += WebAuditDeepAnalyzers.dnsChecks(dns)
        if (headerValues != null) {
            checks += WebAuditDeepAnalyzers.headerChecks(headerValues!!, redirects)
            val hsts = headerValues!!["strict-transport-security"].orEmpty().joinToString(";")
            val preload = hsts.split(';').any { it.trim().equals("preload", true) }
            checks += check(
                name = "HSTS preload directive",
                status = WebCheckStatus.PASS,
                value = if (preload) "preload directive present" else "preload directive not present (optional; not scored)",
                scored = preload,
                severity = WebAuditSeverity.LOW,
                category = "Headers",
                impact = "The preload directive signals intent to request browser preload eligibility; it does not itself add a domain to browser preload lists.",
                remediation = "Consider HSTS preload only after confirming all subdomains are HTTPS-only and meeting current preload submission criteria.",
            )
        } else {
            checks += check("CSP Deep Parser", WebCheckStatus.NOT_CHECKED, "No HTTPS response headers", WebAuditSeverity.INFO, "Headers", "CSP could not be parsed because no HTTPS response was inspected.", "Retry with a reachable HTTPS URL.")
            checks += check("CORS / COOP / CORP / COEP", WebCheckStatus.NOT_CHECKED, "No HTTPS response headers", WebAuditSeverity.INFO, "Headers", "Cross-origin policies could not be evaluated.", "Retry with a reachable HTTPS URL.")
            checks += check("Information Disclosure Headers", WebCheckStatus.NOT_CHECKED, "No HTTPS response headers", WebAuditSeverity.INFO, "Headers", "Response headers were not available.", "Retry with a reachable HTTPS URL.")
        }
        checks += if (headerValues != null) WebAuditDeepAnalyzers.cookieChecks(cookies) else listOf(
            check("Set-Cookie", WebCheckStatus.NOT_CHECKED, "No HTTPS response headers", WebAuditSeverity.INFO, "Cookies", "Cookies could not be evaluated.", "Retry with a reachable HTTPS URL."),
        )
        checks += if (headerValues != null) WebAuditDeepAnalyzers.reconChecks(securityTxt, robotsPaths, title, generator) else listOf(
            check("Passive Recon", WebCheckStatus.NOT_CHECKED, "No HTTPS response", WebAuditSeverity.INFO, "Passive Recon", "Public metadata endpoints were not requested.", "Retry with a reachable HTTPS URL."),
        )

        onStage("Scoring")
        val categoryScores = calculateCategoryScores(checks)
        val score = calculateSuiteScore(categoryScores)
        val coverage = calculateCoveragePercent(checks)
        if (coverage < 100) {
            notes += "Partial audit: $coverage% of scored controls could be evaluated. Controls that could not be checked are excluded from the score instead of counting as failures."
        }
        val extras = WebAuditExtras(
            tls = tls,
            dns = dns,
            cookies = cookies,
            redirectChain = redirects,
            securityTxt = securityTxt,
            robotsSensitivePaths = robotsPaths,
            pageTitle = title,
            metaGenerator = generator,
        )
        return WebAuditReport(
            targetUrl = target.toString(),
            httpStatusCode = rootSnapshot?.statusCode,
            checks = checks,
            score = score,
            notes = notes,
            advanced = WebAuditAdvancedReport(
                extras = extras,
                grade = gradeForCoverage(score, coverage),
                categoryScores = categoryScores,
                coveragePercent = coverage,
            ),
        )
    }

    private fun parseTarget(rawTarget: String): HttpUrl {
        val input = rawTarget.trim()
        require(input.isNotEmpty()) { "Enter a website URL." }
        val candidate = if (input.contains("://")) input else "https://$input"
        val parsed = candidate.toHttpUrlOrNull()
            ?: throw IllegalArgumentException("Invalid URL. Enter a valid domain or an HTTP/HTTPS URL.")
        require(parsed.scheme == "http" || parsed.scheme == "https") { "Only HTTP and HTTPS URLs are supported." }
        require(parsed.username.isEmpty() && parsed.password.isEmpty()) { "Do not include a username or password in the URL." }
        require(parsed.port == (if (parsed.scheme == "https") 443 else 80)) { "Only standard web ports 80 and 443 are allowed by the passive audit guard." }
        return parsed
    }

    private companion object {
        /** Overall wall-clock limit for one audit, on top of the 10-second per-request timeouts. */
        const val AUDIT_DEADLINE_MILLIS = 45_000L
    }

    private fun isDnsName(host: String): Boolean {
        val normalized = host.trimEnd('.').lowercase(Locale.US)
        return !normalized.contains(':') && !normalized.matches(Regex("\\d{1,3}(\\.\\d{1,3}){3}")) && normalized.contains('.') &&
            normalized != "localhost" && !normalized.endsWith(".localhost") &&
            !normalized.endsWith(".local") && !normalized.endsWith(".internal") && !normalized.endsWith(".test")
    }
}
