package com.fperror404.app.ui.webaudit

import kotlinx.coroutines.suspendCancellableCoroutine
import okhttp3.Call
import okhttp3.Callback
import okhttp3.Headers
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import java.io.IOException
import java.util.Locale
import java.util.concurrent.TimeUnit
import kotlin.math.roundToInt
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

enum class WebCheckStatus {
    PASS,
    WARNING,
    FAIL,
    NOT_CHECKED,
}

enum class WebAuditSeverity {
    HIGH,
    MEDIUM,
    LOW,
    INFO,
}

data class WebAuditCheck(
    val name: String,
    val status: WebCheckStatus,
    val value: String,
    val severity: WebAuditSeverity = WebAuditSeverity.INFO,
    val impact: String = "No additional impact details are available.",
    val remediation: String = "No action is required for this check.",
    val weight: Int = 0,
    val category: String = "Headers",
    /**
     * False for informational/optional controls (for example HSTS preload, CAA): they are shown in
     * the report but do not count toward the category score, the overall score or coverage.
     */
    val scored: Boolean = true,
)

data class WebAuditReport(
    val targetUrl: String,
    val httpStatusCode: Int?,
    val checks: List<WebAuditCheck>,
    val score: Int,
    val notes: List<String> = emptyList(),
    val advanced: WebAuditAdvancedReport? = null,
) {
    val highCount: Int
        get() = checks.count { it.isActionable() && it.severity == WebAuditSeverity.HIGH }

    val mediumCount: Int
        get() = checks.count { it.isActionable() && it.severity == WebAuditSeverity.MEDIUM }

    val lowCount: Int
        get() = checks.count { it.isActionable() && it.severity == WebAuditSeverity.LOW }
}

private fun WebAuditCheck.isActionable(): Boolean =
    status == WebCheckStatus.FAIL || status == WebCheckStatus.WARNING

/**
 * Performs a lightweight response-header review. It does not crawl a site,
 * submit forms, or follow redirects.
 *
 * Network calls are cancellation-aware: cancelling the coroutine that runs [audit] cancels the
 * in-flight OkHttp [Call], so no socket or dispatcher thread keeps working for a result nobody
 * wants any more.
 */
internal class WebAuditScanner(
    private val client: Call.Factory = defaultClient,
) {
    @Throws(IOException::class, IllegalArgumentException::class)
    suspend fun audit(rawTarget: String): WebAuditReport {
        val target = parseTarget(rawTarget)

        // Website Audit intentionally does not send cleartext requests. M13's
        // separate local-LAN controller is the only feature that uses HTTP.
        if (target.scheme == "http") {
            val checks = buildWebAuditChecks(
                isHttps = false,
                responseHeaders = null,
            )
            return WebAuditReport(
                targetUrl = target.toString(),
                httpStatusCode = null,
                checks = checks,
                score = calculateSecurityScore(checks),
                notes = listOf(
                    "HTTP request was not sent: Website Audit only checks response headers over HTTPS. " +
                        "Use the site's HTTPS URL to inspect its response headers. " +
                        "Header checks are marked NOT_CHECKED, not MISSING.",
                ),
            )
        }

        val responseSnapshot = fetchHeaders(target)
        val headerValues = responseSnapshot.headers.names().associate { name ->
            name.lowercase(Locale.US) to responseSnapshot.headers.values(name)
        }
        val checks = buildWebAuditChecks(
            isHttps = true,
            responseHeaders = headerValues,
        )
        val notes = buildList {
            if (responseSnapshot.usedGetFallback) {
                add("The server rejected HEAD; a GET request was used as a fallback. The response body was not read.")
            }
            if (responseSnapshot.location != null && responseSnapshot.statusCode in 300..399) {
                add("Redirect response detected. It was not followed automatically; audit the Location URL separately.")
            }
        }

        return WebAuditReport(
            targetUrl = target.toString(),
            httpStatusCode = responseSnapshot.statusCode,
            checks = checks,
            score = calculateSecurityScore(checks),
            notes = notes,
        )
    }

    private suspend fun fetchHeaders(target: HttpUrl): ResponseSnapshot {
        val head = client.newCall(buildRequest(target, useGet = false))
            .awaitSnapshot(usedGetFallback = false)
        if (head.statusCode == METHOD_NOT_ALLOWED || head.statusCode == NOT_IMPLEMENTED) {
            return client.newCall(buildRequest(target, useGet = true))
                .awaitSnapshot(usedGetFallback = true)
        }
        return head
    }

    /**
     * Enqueues the call and suspends until it completes. If the coroutine is cancelled the call is
     * cancelled too. The [Response] is turned into a plain snapshot and closed inside the callback,
     * so it can never leak, even when cancellation races with the response arriving.
     */
    private suspend fun Call.awaitSnapshot(usedGetFallback: Boolean): ResponseSnapshot =
        suspendCancellableCoroutine { continuation ->
            continuation.invokeOnCancellation { cancel() }
            enqueue(
                object : Callback {
                    override fun onFailure(call: Call, e: IOException) {
                        if (continuation.isActive) continuation.resumeWithException(e)
                    }

                    override fun onResponse(call: Call, response: Response) {
                        val outcome = runCatching {
                            response.use { it.toSnapshot(usedGetFallback) }
                        }
                        if (!continuation.isActive) return
                        outcome.fold(
                            onSuccess = { continuation.resume(it) },
                            onFailure = { continuation.resumeWithException(it) },
                        )
                    }
                },
            )
        }

    private fun buildRequest(target: HttpUrl, useGet: Boolean): Request {
        val builder = Request.Builder()
            .url(target)
            .header("Accept", "*/*")
            .header("Cache-Control", "no-cache")
            .header("User-Agent", USER_AGENT)

        if (useGet) {
            // Request only the first byte where supported; the body is never read.
            builder.get().header("Range", "bytes=0-0")
        } else {
            builder.head()
        }
        return builder.build()
    }

    private fun Response.toSnapshot(usedGetFallback: Boolean): ResponseSnapshot =
        ResponseSnapshot(
            statusCode = code,
            headers = headers,
            location = header("Location"),
            usedGetFallback = usedGetFallback,
        )

    private fun parseTarget(rawTarget: String): HttpUrl {
        val input = rawTarget.trim()
        require(input.isNotEmpty()) { "Enter a website URL." }

        val candidate = if (input.contains("://")) input else "https://$input"
        val parsed = candidate.toHttpUrlOrNull()
            ?: throw IllegalArgumentException("Invalid URL. Enter a valid domain or an HTTP/HTTPS URL.")

        require(parsed.scheme == "http" || parsed.scheme == "https") {
            "Only HTTP and HTTPS URLs are supported."
        }
        require(parsed.username.isEmpty() && parsed.password.isEmpty()) {
            "Do not include a username or password in the URL."
        }
        return parsed
    }

    private data class ResponseSnapshot(
        val statusCode: Int,
        val headers: Headers,
        val location: String?,
        val usedGetFallback: Boolean,
    )

    private companion object {
        const val METHOD_NOT_ALLOWED = 405
        const val NOT_IMPLEMENTED = 501
        const val USER_AGENT = "FP-ERROR404-WebAudit/1.1"

        val defaultClient: OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(8, TimeUnit.SECONDS)
            .readTimeout(8, TimeUnit.SECONDS)
            .writeTimeout(8, TimeUnit.SECONDS)
            .callTimeout(15, TimeUnit.SECONDS)
            .followRedirects(false)
            .followSslRedirects(false)
            .build()
    }
}

/**
 * Header weights total 100 points. A WARNING earns half of its weight; FAIL and NOT_CHECKED
 * earn zero. NOT_CHECKED is never silently treated as a passing control.
 */
internal fun buildWebAuditChecks(
    isHttps: Boolean,
    responseHeaders: Map<String, List<String>>?,
): List<WebAuditCheck> {
    val checks = mutableListOf<WebAuditCheck>()

    checks += if (isHttps) {
        check(
            name = "HTTPS",
            value = "ENABLED",
            severity = WebAuditSeverity.INFO,
            impact = "The target URL uses HTTPS, so transport encryption is requested for this audit.",
            remediation = "No action is needed for this check. Keep TLS certificates valid and renew them before expiry.",
            weight = 25,
        )
    } else {
        check(
            name = "HTTPS",
            status = WebCheckStatus.FAIL,
            value = "DISABLED",
            severity = WebAuditSeverity.HIGH,
            impact = "Without HTTPS, traffic can be read or modified in transit, including by an on-path attacker.",
            remediation = "Enable HTTPS with a valid TLS certificate and redirect HTTP to HTTPS at the web server or reverse proxy. This audit does not send the HTTP request.",
            weight = 25,
        )
    }

    if (!isHttps || responseHeaders == null) {
        checks += notChecked("HSTS", 25, "HSTS could not be evaluated because no HTTPS response headers were inspected.", "Serve the site over HTTPS, then return Strict-Transport-Security with a sufficiently long max-age and includeSubDomains.")
        checks += notChecked("X-Frame-Options", 15, "Clickjacking protection could not be evaluated because no HTTPS response headers were inspected.", "Return X-Frame-Options: DENY, or SAMEORIGIN when same-origin framing is required.")
        checks += notChecked("Content-Security-Policy", 15, "The browser's script and resource restrictions could not be evaluated.", "Define a restrictive Content-Security-Policy tailored to the site's scripts, styles, images, and API endpoints.")
        checks += notChecked("X-Content-Type-Options", 10, "MIME-sniffing protection could not be evaluated.", "Return X-Content-Type-Options: nosniff.")
        checks += notChecked("Referrer-Policy", 5, "Referrer information disclosure policy could not be evaluated.", "Return Referrer-Policy: strict-origin-when-cross-origin.")
        checks += notChecked("Permissions-Policy", 5, "Browser feature permissions could not be evaluated.", "Disable unused browser features, for example geolocation=(), camera=(), and microphone=().")
        return checks
    }

    val hstsValues = responseHeaders["strict-transport-security"].orEmpty()
    checks += evaluateHsts(hstsValues)

    val xfoValues = responseHeaders["x-frame-options"].orEmpty()
    checks += evaluateXFrameOptions(xfoValues)

    val cspValues = responseHeaders["content-security-policy"].orEmpty()
    checks += evaluateContentSecurityPolicy(cspValues)

    val xctoValues = responseHeaders["x-content-type-options"].orEmpty()
    checks += evaluateNoSniff(xctoValues)

    val referrerValues = responseHeaders["referrer-policy"].orEmpty()
    checks += evaluateReferrerPolicy(referrerValues)

    val permissionsValues = responseHeaders["permissions-policy"].orEmpty()
    checks += evaluatePermissionsPolicy(permissionsValues)

    return checks
}

internal fun calculateSecurityScore(checks: List<WebAuditCheck>): Int =
    checks.sumOf { check ->
        when (check.status) {
            WebCheckStatus.PASS -> check.weight.toDouble()
            WebCheckStatus.WARNING -> check.weight / 2.0
            WebCheckStatus.FAIL,
            WebCheckStatus.NOT_CHECKED -> 0.0
        }
    }.roundToInt().coerceIn(0, MAX_SECURITY_SCORE)

internal fun priorityRecommendation(checks: List<WebAuditCheck>): String {
    val issue = checks
        .filter { it.status == WebCheckStatus.FAIL || it.status == WebCheckStatus.WARNING }
        .sortedWith(compareBy<WebAuditCheck> { severityRank(it.severity) }.thenByDescending { it.weight })
        .firstOrNull()

    return when {
        issue == null && checks.any { it.status == WebCheckStatus.NOT_CHECKED } ->
            "Sebagian indikator belum diperiksa. Jalankan ulang menggunakan URL HTTPS yang dapat diakses."
        issue == null -> "Tidak ada masalah pada header yang diperiksa. Pertahankan konfigurasi dan tinjau ulang secara berkala."
        else -> "Prioritas ${issue.severity.name}: perbaiki ${issue.name}. ${issue.remediation}"
    }
}

private fun severityRank(severity: WebAuditSeverity): Int = when (severity) {
    WebAuditSeverity.HIGH -> 0
    WebAuditSeverity.MEDIUM -> 1
    WebAuditSeverity.LOW -> 2
    WebAuditSeverity.INFO -> 3
}

private fun evaluateHsts(values: List<String>): WebAuditCheck {
    if (values.isEmpty()) {
        return check(
            name = "HSTS",
            status = WebCheckStatus.FAIL,
            value = "MISSING",
            severity = WebAuditSeverity.HIGH,
            impact = "Without HSTS, a first visit or an HTTP entry point may be vulnerable to SSL stripping or protocol downgrade attacks.",
            remediation = "Return Strict-Transport-Security: max-age=31536000; includeSubDomains over HTTPS. Enable includeSubDomains only after confirming every subdomain supports HTTPS.",
            weight = 25,
        )
    }

    val directives = values.flatMap { it.split(';') }.map { it.trim() }.filter { it.isNotEmpty() }
    val maxAgeDirectives = directives.filter { it.substringBefore('=').trim().equals("max-age", ignoreCase = true) }
    val maxAge = maxAgeDirectives.singleOrNull()
        ?.substringAfter('=', missingDelimiterValue = "")
        ?.trim()
        ?.trim('"')
        ?.toLongOrNull()
    val hasSubdomains = directives.any { it.equals("includeSubDomains", ignoreCase = true) }

    if (maxAge == null) {
        return check(
            name = "HSTS",
            status = WebCheckStatus.FAIL,
            value = "INVALID max-age",
            severity = WebAuditSeverity.HIGH,
            impact = "The HSTS value has no single valid numeric max-age, so browsers may not establish the intended downgrade protection.",
            remediation = "Set Strict-Transport-Security: max-age=31536000; includeSubDomains. Verify the value is sent only over HTTPS.",
            weight = 25,
        )
    }

    val ageOkay = maxAge >= MIN_HSTS_MAX_AGE_SECONDS
    if (!ageOkay || !hasSubdomains) {
        val issues = buildList {
            if (!ageOkay) add("max-age is below 15552000 seconds")
            if (!hasSubdomains) add("includeSubDomains is absent")
        }
        return check(
            name = "HSTS",
            status = WebCheckStatus.WARNING,
            value = "max-age=$maxAge; includeSubDomains=${if (hasSubdomains) "present" else "missing"}",
            severity = if (!ageOkay) WebAuditSeverity.HIGH else WebAuditSeverity.MEDIUM,
            impact = "HSTS is present but incomplete (${issues.joinToString("; ")}). Short retention leaves downgrade exposure windows; omitting includeSubDomains leaves subdomains outside this policy.",
            remediation = "Use Strict-Transport-Security: max-age=31536000; includeSubDomains after confirming all subdomains are HTTPS-capable. The minimum audit threshold is 15552000 seconds (six months).",
            weight = 25,
        )
    }

    return check(
        name = "HSTS",
        value = "max-age=$maxAge; includeSubDomains",
        severity = WebAuditSeverity.INFO,
        impact = "HSTS is enabled for the requested host and its subdomains with at least six months of policy retention.",
        remediation = "No change is required. Keep the max-age long enough and review subdomain readiness before changing this policy.",
        weight = 25,
    )
}

private fun evaluateXFrameOptions(values: List<String>): WebAuditCheck {
    if (values.isEmpty()) {
        return check(
            name = "X-Frame-Options",
            status = WebCheckStatus.FAIL,
            value = "MISSING",
            severity = WebAuditSeverity.MEDIUM,
            impact = "Another site may be able to embed the page in a frame and trick users into clicking concealed or misleading controls (clickjacking).",
            remediation = "Return X-Frame-Options: DENY. Use X-Frame-Options: SAMEORIGIN when your own site must frame the page. Also set CSP frame-ancestors for modern browser enforcement.",
            weight = 15,
        )
    }
    val value = values.joinToString(", ").trim()
    val accepted = values.size == 1 &&
        (value.equals("DENY", true) || value.equals("SAMEORIGIN", true))
    return if (accepted) {
        check(
            name = "X-Frame-Options",
            value = value.uppercase(Locale.US),
            severity = WebAuditSeverity.INFO,
            impact = "The response restricts framing to deny all frames or same-origin frames.",
            remediation = "No change is required. Keep CSP frame-ancestors aligned with this policy.",
            weight = 15,
        )
    } else {
        check(
            name = "X-Frame-Options",
            status = WebCheckStatus.FAIL,
            value = value.ifBlank { "EMPTY" }.take(150),
            severity = WebAuditSeverity.MEDIUM,
            impact = "The X-Frame-Options value is not a single supported DENY or SAMEORIGIN policy, so browser clickjacking protection may not be applied.",
            remediation = "Set X-Frame-Options: DENY, or SAMEORIGIN when same-origin framing is required. Use CSP frame-ancestors 'none' or 'self' as the modern complementary control.",
            weight = 15,
        )
    }
}

private fun evaluateNoSniff(values: List<String>): WebAuditCheck {
    if (values.isEmpty()) {
        return check(
            name = "X-Content-Type-Options",
            status = WebCheckStatus.FAIL,
            value = "MISSING",
            severity = WebAuditSeverity.MEDIUM,
            impact = "Without nosniff, some browsers may infer a response MIME type instead of respecting Content-Type, increasing the risk of script or style content being interpreted unexpectedly.",
            remediation = "Return X-Content-Type-Options: nosniff on relevant responses and set accurate Content-Type values.",
            weight = 10,
        )
    }
    val accepted = values.isNotEmpty() && values.all { it.trim().equals("nosniff", ignoreCase = true) }
    return if (accepted) {
        check(
            name = "X-Content-Type-Options",
            value = "nosniff",
            severity = WebAuditSeverity.INFO,
            impact = "The response asks browsers not to MIME-sniff content types.",
            remediation = "No change is required. Continue to send accurate Content-Type values.",
            weight = 10,
        )
    } else {
        check(
            name = "X-Content-Type-Options",
            status = WebCheckStatus.FAIL,
            value = values.joinToString(", ").take(150),
            severity = WebAuditSeverity.MEDIUM,
            impact = "The value is not nosniff, so the expected MIME-sniffing protection is not active.",
            remediation = "Set X-Content-Type-Options: nosniff.",
            weight = 10,
        )
    }
}

private fun evaluateContentSecurityPolicy(values: List<String>): WebAuditCheck {
    if (values.isEmpty()) {
        return check(
            name = "Content-Security-Policy",
            status = WebCheckStatus.WARNING,
            value = "MISSING",
            severity = WebAuditSeverity.MEDIUM,
            impact = "The browser has no enforced CSP from this header to limit script and resource sources. This reduces defense in depth against cross-site scripting (XSS) and content injection.",
            remediation = "Start with Content-Security-Policy: default-src 'self'; object-src 'none'; base-uri 'self'; frame-ancestors 'none'. Add only the exact trusted origins and use nonces or hashes for required inline scripts; test before enforcement.",
            weight = 15,
        )
    }

    val combined = values.joinToString("; ")
    val lower = combined.lowercase(Locale.US)
    if (combined.isBlank()) {
        return check(
            name = "Content-Security-Policy",
            status = WebCheckStatus.WARNING,
            value = "EMPTY",
            severity = WebAuditSeverity.MEDIUM,
            impact = "The CSP header is present but empty, so it provides no effective source restrictions.",
            remediation = "Define a restrictive CSP, for example default-src 'self'; object-src 'none'; base-uri 'self'; frame-ancestors 'none', then tune trusted sources for the application.",
            weight = 15,
        )
    }

    val usesUnsafeEval = Regex("(?:^|[\\s;'])unsafe-eval(?:$|[\\s;'])").containsMatchIn(lower)
    val usesUnsafeInline = Regex("(?:^|[\\s;'])unsafe-inline(?:$|[\\s;'])").containsMatchIn(lower)
    val limitsScripts = Regex("(?:^|;)\\s*(?:default-src|script-src)\\b").containsMatchIn(lower)
    val issues = buildList {
        if (usesUnsafeEval) add("'unsafe-eval' is enabled")
        if (usesUnsafeInline) add("'unsafe-inline' is enabled")
        if (!limitsScripts) add("no default-src or script-src directive was found")
    }

    if (issues.isNotEmpty()) {
        val severity = if (usesUnsafeEval) WebAuditSeverity.HIGH else WebAuditSeverity.MEDIUM
        return check(
            name = "Content-Security-Policy",
            status = WebCheckStatus.WARNING,
            value = "${issues.joinToString("; ")} · ${combined.take(120)}",
            severity = severity,
            impact = "The CSP is present but has weak or incomplete directives (${issues.joinToString("; ")}). These settings can reduce protection against XSS or make injected script execution easier.",
            remediation = "Remove 'unsafe-eval' and avoid 'unsafe-inline'. Prefer script nonces or hashes; define default-src or script-src explicitly. Example baseline: default-src 'self'; object-src 'none'; base-uri 'self'; frame-ancestors 'none'. Adapt sources to the site before deployment.",
            weight = 15,
        )
    }

    return check(
        name = "Content-Security-Policy",
        value = combined.take(180),
        severity = WebAuditSeverity.INFO,
        impact = "A CSP with a script or default source restriction is present, and this basic review did not find unsafe-inline or unsafe-eval.",
        remediation = "No basic issue was detected. Review the full policy for overly broad sources, wildcard hosts, report-only deployment, and application-specific exceptions; this check is not a complete CSP parser.",
        weight = 15,
    )
}

private fun evaluateReferrerPolicy(values: List<String>): WebAuditCheck {
    if (values.isEmpty()) {
        return check(
            name = "Referrer-Policy",
            status = WebCheckStatus.WARNING,
            value = "MISSING",
            severity = WebAuditSeverity.LOW,
            impact = "The browser may use its default referrer behavior. URL paths or query strings could be disclosed to other origins depending on browser behavior and navigation context.",
            remediation = "Return Referrer-Policy: strict-origin-when-cross-origin. Use no-referrer for applications that should never send a Referer header.",
            weight = 5,
        )
    }
    val value = values.joinToString(",").trim().lowercase(Locale.US)
    val strongPolicies = setOf("no-referrer", "same-origin", "strict-origin", "strict-origin-when-cross-origin")
    if (value in strongPolicies) {
        return check(
            name = "Referrer-Policy",
            value = value,
            severity = WebAuditSeverity.INFO,
            impact = "The policy limits referrer information to a conservative scope.",
            remediation = "No change is required for this basic check.",
            weight = 5,
        )
    }
    val unsafe = value == "unsafe-url"
    return check(
        name = "Referrer-Policy",
        status = WebCheckStatus.WARNING,
        value = value.ifBlank { "EMPTY" }.take(150),
        severity = if (unsafe) WebAuditSeverity.MEDIUM else WebAuditSeverity.LOW,
        impact = if (unsafe) {
            "unsafe-url can send the full referrer URL, including path and query string, to other origins."
        } else {
            "The policy is weak, legacy, empty, or unrecognized by this basic validator; referrer data may be disclosed more broadly than intended."
        },
        remediation = "Prefer Referrer-Policy: strict-origin-when-cross-origin, or no-referrer when no referrer information should be sent.",
        weight = 5,
    )
}

private fun evaluatePermissionsPolicy(values: List<String>): WebAuditCheck {
    if (values.isEmpty()) {
        return check(
            name = "Permissions-Policy",
            status = WebCheckStatus.WARNING,
            value = "MISSING",
            severity = WebAuditSeverity.LOW,
            impact = "Browser capabilities such as camera, microphone, and geolocation are not explicitly restricted by this response header. Actual access still depends on browser permissions and other controls.",
            remediation = "Deny unused capabilities. Example: Permissions-Policy: geolocation=(), camera=(), microphone=(). Allow only the origins and features the application actually needs.",
            weight = 5,
        )
    }
    val value = values.joinToString(", ").trim()
    if (value.isBlank()) {
        return check(
            name = "Permissions-Policy",
            status = WebCheckStatus.FAIL,
            value = "EMPTY",
            severity = WebAuditSeverity.MEDIUM,
            impact = "The header is present but empty, so it does not define an effective feature allowlist.",
            remediation = "Set explicit feature directives, for example geolocation=(), camera=(), microphone=(), and add narrowly scoped allowlists only where required.",
            weight = 5,
        )
    }
    val allowsEveryone = Regex("=\\s*\\(\\s*\\*\\s*\\)|=\\s*\\*").containsMatchIn(value)
    val malformed = values.any { raw ->
        splitPolicyDirectives(raw).any { directive ->
            val trimmed = directive.trim()
            trimmed.isNotEmpty() && !Regex("^[a-zA-Z0-9-]+\\s*=\\s*(?:\\([^)]*\\)|\\*)$").matches(trimmed)
        }
    }
    if (allowsEveryone || malformed) {
        val problems = buildList {
            if (allowsEveryone) add("wildcard allowlist detected")
            if (malformed) add("one or more directives could not be validated")
        }
        return check(
            name = "Permissions-Policy",
            status = WebCheckStatus.WARNING,
            value = "${problems.joinToString("; ")} · ${value.take(120)}",
            severity = WebAuditSeverity.MEDIUM,
            impact = "The Permissions-Policy is broad or malformed (${problems.joinToString("; ")}); some browser features may remain available to more origins than intended.",
            remediation = "Replace wildcard allowlists with explicit origin lists or empty allowlists. Example: Permissions-Policy: geolocation=(), camera=(), microphone=().",
            weight = 5,
        )
    }
    return check(
        name = "Permissions-Policy",
        value = value.take(180),
        severity = WebAuditSeverity.INFO,
        impact = "A non-empty Permissions-Policy is present and this basic review did not detect wildcard allowlists.",
        remediation = "No basic issue was detected. Confirm each allowed feature and origin is necessary; this is not a full grammar or effective-policy evaluator.",
        weight = 5,
    )
}

/** Split a Permissions-Policy header on commas outside an allowlist's parentheses. */
private fun splitPolicyDirectives(value: String): List<String> {
    val parts = mutableListOf<String>()
    val current = StringBuilder()
    var depth = 0
    value.forEach { character ->
        when (character) {
            '(' -> {
                depth++
                current.append(character)
            }
            ')' -> {
                if (depth > 0) depth--
                current.append(character)
            }
            ',' -> if (depth == 0) {
                parts += current.toString()
                current.setLength(0)
            } else {
                current.append(character)
            }
            else -> current.append(character)
        }
    }
    if (current.isNotEmpty()) parts += current.toString()
    return parts
}

private fun notChecked(
    name: String,
    weight: Int,
    impact: String,
    remediation: String,
): WebAuditCheck = check(
    name = name,
    status = WebCheckStatus.NOT_CHECKED,
    value = "NOT CHECKED",
    severity = WebAuditSeverity.INFO,
    impact = impact,
    remediation = remediation,
    weight = weight,
)

private fun check(
    name: String,
    status: WebCheckStatus = WebCheckStatus.PASS,
    value: String,
    severity: WebAuditSeverity,
    impact: String,
    remediation: String,
    weight: Int,
): WebAuditCheck = WebAuditCheck(
    name = name,
    status = status,
    value = value,
    severity = severity,
    impact = impact,
    remediation = remediation,
    weight = weight,
)

private const val MIN_HSTS_MAX_AGE_SECONDS = 15_552_000L
private const val MAX_SECURITY_SCORE = 100
