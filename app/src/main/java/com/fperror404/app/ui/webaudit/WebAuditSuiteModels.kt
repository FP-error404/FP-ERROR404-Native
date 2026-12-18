package com.fperror404.app.ui.webaudit

import org.json.JSONArray
import org.json.JSONObject

/** Additional metadata is deliberately kept outside the Room schema. The existing M18 finding
 * pipeline continues to receive the same WebAuditReport and its original checks. */
data class TlsInspection(
    val subject: String,
    val issuer: String,
    val validFrom: String,
    val validUntil: String,
    val daysUntilExpiry: Long,
    val subjectAlternativeNames: List<String>,
    val protocol: String,
    val cipherSuite: String,
    val certificateTrusted: Boolean = true,
    val hostnameMatches: Boolean = true,
)

data class DnsInspection(
    val host: String,
    val records: Map<String, List<String>>,
    val dnssecAuthenticated: Boolean?,
    val dkimSelectorsChecked: List<String>,
)

data class CookieInspection(
    val name: String,
    val flags: List<String>,
    val issues: List<String>,
)

data class WebAuditExtras(
    val tls: TlsInspection? = null,
    val dns: DnsInspection? = null,
    val cookies: List<CookieInspection> = emptyList(),
    val redirectChain: List<String> = emptyList(),
    val securityTxt: String? = null,
    val robotsSensitivePaths: List<String> = emptyList(),
    val pageTitle: String? = null,
    val metaGenerator: String? = null,
)

data class WebAuditAdvancedReport(
    val extras: WebAuditExtras = WebAuditExtras(),
    val grade: String = "F",
    val categoryScores: Map<String, Int> = emptyMap(),
    val remediationSnippets: Map<String, String> = defaultRemediationSnippets(),
    /** Share of scored controls that could actually be evaluated (0-100). Below 100 the score is partial. */
    val coveragePercent: Int = 100,
)

fun gradeForScore(score: Int): String = when {
    score >= 97 -> "A+"
    score >= 93 -> "A"
    score >= 90 -> "A-"
    score >= 87 -> "B+"
    score >= 83 -> "B"
    score >= 80 -> "B-"
    score >= 77 -> "C+"
    score >= 73 -> "C"
    score >= 70 -> "C-"
    score >= 60 -> "D"
    else -> "F"
}

/** A control counts only if it is scored and was actually evaluated: "could not check" is not "failed". */
private fun WebAuditCheck.countsTowardScore(): Boolean = scored && status != WebCheckStatus.NOT_CHECKED

/**
 * Average per category over evaluated, scored controls only. A category in which nothing could be
 * evaluated is left out rather than scored 0; [calculateCoveragePercent] reports what was missed.
 */
internal fun calculateCategoryScores(checks: List<WebAuditCheck>): Map<String, Int> =
    checks.filter { it.countsTowardScore() }.groupBy { it.category }.mapValues { (_, categoryChecks) ->
        val points = categoryChecks.sumOf {
            when (it.status) {
                WebCheckStatus.PASS -> 100.0
                WebCheckStatus.WARNING -> 50.0
                WebCheckStatus.FAIL,
                WebCheckStatus.NOT_CHECKED -> 0.0
            }
        }
        (points / categoryChecks.size.coerceAtLeast(1)).toInt().coerceIn(0, 100)
    }

internal fun calculateSuiteScore(categoryScores: Map<String, Int>): Int =
    if (categoryScores.isEmpty()) 0 else categoryScores.values.average().toInt().coerceIn(0, 100)

/** Percentage of scored controls that were evaluated. 0 when nothing scored could be evaluated. */
internal fun calculateCoveragePercent(checks: List<WebAuditCheck>): Int {
    val scoredChecks = checks.filter { it.scored }
    if (scoredChecks.isEmpty()) return 0
    return scoredChecks.count { it.status != WebCheckStatus.NOT_CHECKED } * 100 / scoredChecks.size
}

/** "N/A" instead of an F when no scored control could be evaluated at all. */
internal fun gradeForCoverage(score: Int, coveragePercent: Int): String =
    if (coveragePercent <= 0) "N/A" else gradeForScore(score)

fun defaultRemediationSnippets(): Map<String, String> = linkedMapOf(
    "Apache .htaccess" to """# Review CSP sources before deployment; avoid unsafe-inline/unsafe-eval.
<IfModule mod_headers.c>
  Header always set Strict-Transport-Security "max-age=31536000; includeSubDomains"
  Header always set X-Content-Type-Options "nosniff"
  Header always set X-Frame-Options "DENY"
  Header always set Referrer-Policy "strict-origin-when-cross-origin"
  Header always set Content-Security-Policy "default-src 'self'; object-src 'none'; base-uri 'self'; frame-ancestors 'none'"
</IfModule>""",
    "Nginx" to """# Put inside the HTTPS server block. Validate CSP against application assets first.
add_header Strict-Transport-Security "max-age=31536000; includeSubDomains" always;
add_header X-Content-Type-Options "nosniff" always;
add_header X-Frame-Options "DENY" always;
add_header Referrer-Policy "strict-origin-when-cross-origin" always;
add_header Content-Security-Policy "default-src 'self'; object-src 'none'; base-uri 'self'; frame-ancestors 'none'" always;""",
    "Cloudflare" to """# Create a Response Header Transform Rule for the intended hostnames.
# Set: Strict-Transport-Security = max-age=31536000; includeSubDomains
# Set: X-Content-Type-Options = nosniff
# Set: X-Frame-Options = DENY
# Set: Referrer-Policy = strict-origin-when-cross-origin
# Set: Content-Security-Policy = default-src 'self'; object-src 'none'; base-uri 'self'; frame-ancestors 'none'
# Roll out CSP in Report-Only mode first; verify all required origins.""",
    "Express + Helmet" to """import helmet from 'helmet';

app.use(helmet({
  contentSecurityPolicy: {
    directives: {
      defaultSrc: ["'self'"],
      objectSrc: ["'none'"],
      baseUri: ["'self'"],
      frameAncestors: ["'none'"],
    },
  },
  hsts: { maxAge: 31536000, includeSubDomains: true },
  referrerPolicy: { policy: 'strict-origin-when-cross-origin' },
}));""",
)

fun WebAuditReport.toJsonExport(advanced: WebAuditAdvancedReport? = null): String {
    val root = JSONObject()
        .put("targetUrl", targetUrl)
        .put("httpStatusCode", httpStatusCode ?: JSONObject.NULL)
        .put("score", score)
        .put("coveragePercent", (advanced ?: this.advanced)?.coveragePercent ?: JSONObject.NULL)
        .put("grade", advanced?.grade ?: this.advanced?.grade ?: gradeForScore(score))
        .put("checks", JSONArray().also { array ->
            checks.forEach { check ->
                array.put(JSONObject()
                    .put("name", check.name)
                    .put("category", check.category)
                    .put("status", check.status.name)
                    .put("severity", check.severity.name)
                    .put("value", check.value)
                    .put("impact", check.impact)
                    .put("remediation", check.remediation))
            }
        })
        .put("notes", JSONArray(notes))
    (advanced ?: this.advanced)?.let { suite ->
        root.put("categoryScores", JSONObject(suite.categoryScores))
            .put("redirectChain", JSONArray(suite.extras.redirectChain))
            .put("securityTxt", suite.extras.securityTxt ?: JSONObject.NULL)
            .put("robotsSensitivePaths", JSONArray(suite.extras.robotsSensitivePaths))
            .put("pageTitle", suite.extras.pageTitle ?: JSONObject.NULL)
            .put("metaGenerator", suite.extras.metaGenerator ?: JSONObject.NULL)
        suite.extras.tls?.let { tls ->
            root.put("tls", JSONObject()
                .put("subject", tls.subject)
                .put("issuer", tls.issuer)
                .put("validFrom", tls.validFrom)
                .put("validUntil", tls.validUntil)
                .put("daysUntilExpiry", tls.daysUntilExpiry)
                .put("sans", JSONArray(tls.subjectAlternativeNames))
                .put("protocol", tls.protocol)
                .put("cipherSuite", tls.cipherSuite)
                .put("certificateTrusted", tls.certificateTrusted)
                .put("hostnameMatches", tls.hostnameMatches))
        }
        suite.extras.dns?.let { dns ->
            root.put("dns", JSONObject()
                .put("host", dns.host)
                .put("records", JSONObject().also { records -> dns.records.forEach { (k, v) -> records.put(k, JSONArray(v)) } })
                .put("dnssecAuthenticated", dns.dnssecAuthenticated ?: JSONObject.NULL)
                .put("dkimSelectorsChecked", JSONArray(dns.dkimSelectorsChecked)))
        }
        root.put("cookies", JSONArray().also { array ->
            suite.extras.cookies.forEach { cookie ->
                array.put(JSONObject().put("name", cookie.name).put("flags", JSONArray(cookie.flags)).put("issues", JSONArray(cookie.issues)))
            }
        })
        root.put("remediationSnippets", JSONObject(suite.remediationSnippets))
    }
    return root.toString(2)
}

fun WebAuditReport.toMarkdownExport(advanced: WebAuditAdvancedReport? = null): String = buildString {
    appendLine("# Website Audit")
    appendLine()
    appendLine("- Target: `$targetUrl`")
    appendLine("- HTTP status: `${httpStatusCode ?: "not available"}`")
    appendLine("- Score: **$score/100**")
    (advanced ?: this@toMarkdownExport.advanced)?.let { appendLine("- Coverage: **${it.coveragePercent}%** of scored controls could be evaluated") }
    appendLine("- Grade: **${advanced?.grade ?: this@toMarkdownExport.advanced?.grade ?: gradeForScore(score)}**")
    appendLine()
    (advanced ?: this@toMarkdownExport.advanced)?.categoryScores?.forEach { (category, value) -> appendLine("- $category: $value/100") }
    appendLine()
    appendLine("## Findings")
    checks.forEach { check ->
        appendLine("### ${check.name} — ${check.status} (${check.severity})")
        appendLine("- Category: ${check.category}")
        appendLine("- Observed: ${check.value}")
        appendLine("- Impact: ${check.impact}")
        appendLine("- Remediation: ${check.remediation}")
        appendLine()
    }
    if (notes.isNotEmpty()) {
        appendLine("## Notes")
        notes.forEach { appendLine("- $it") }
    }
    (advanced ?: this@toMarkdownExport.advanced)?.let { suite ->
        appendLine()
        appendLine("## TLS")
        suite.extras.tls?.let { tls ->
            appendLine("- Subject: ${tls.subject}")
            appendLine("- Issuer: ${tls.issuer}")
            appendLine("- Valid until: ${tls.validUntil} (${tls.daysUntilExpiry} days remaining)")
            appendLine("- Protocol / cipher: ${tls.protocol} / ${tls.cipherSuite}")
            appendLine("- Certificate chain trusted: ${tls.certificateTrusted}; hostname matches: ${tls.hostnameMatches}")
            appendLine("- SAN: ${tls.subjectAlternativeNames.joinToString()}")
        } ?: appendLine("- Not available")
        appendLine()
        appendLine("## DNS & Email")
        suite.extras.dns?.let { dns -> dns.records.forEach { (type, values) -> appendLine("- $type: ${values.joinToString()}") } }
        appendLine("- DNSSEC authenticated: ${suite.extras.dns?.dnssecAuthenticated ?: "unknown"}")
        appendLine()
        appendLine("## Cookies")
        suite.extras.cookies.forEach { cookie -> appendLine("- `${cookie.name}`: ${cookie.flags.joinToString()}, issues: ${cookie.issues.joinToString().ifBlank { "none" }}") }
        appendLine()
        appendLine("## Passive Recon")
        appendLine("- Title: ${suite.extras.pageTitle ?: "not found"}")
        appendLine("- Generator: ${suite.extras.metaGenerator ?: "not found"}")
        appendLine("- security.txt: ${suite.extras.securityTxt?.take(500) ?: "not found"}")
        appendLine("- robots.txt sensitive paths: ${suite.extras.robotsSensitivePaths.joinToString().ifBlank { "none detected" }}")
        appendLine("- Redirect chain: ${suite.extras.redirectChain.joinToString(" -> ")}")
        appendLine()
        appendLine("## Remediation Snippets")
        suite.remediationSnippets.forEach { (platform, snippet) ->
            appendLine("### $platform")
            appendLine("```")
            appendLine(snippet)
            appendLine("```")
            appendLine()
        }
    }
}
