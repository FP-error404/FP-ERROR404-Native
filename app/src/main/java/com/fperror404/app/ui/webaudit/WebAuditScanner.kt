package com.fperror404.app.ui.webaudit

import okhttp3.Headers
import okhttp3.HttpUrl
import okhttp3.Request
import okhttp3.Response
import okhttp3.OkHttpClient
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import java.io.IOException
import java.util.Locale
import java.util.concurrent.TimeUnit

enum class WebCheckStatus {
    PASS,
    FAIL,
    NOT_CHECKED,
}

data class WebAuditCheck(
    val name: String,
    val status: WebCheckStatus,
    val value: String,
)

data class WebAuditReport(
    val targetUrl: String,
    val httpStatusCode: Int?,
    val checks: List<WebAuditCheck>,
    val score: Int,
    val notes: List<String> = emptyList(),
)

/**
 * Performs a lightweight response-header review. It does not crawl a site,
 * submit forms, or follow redirects.
 */
internal class WebAuditScanner(
    private val client: OkHttpClient = defaultClient,
) {
    @Throws(IOException::class, IllegalArgumentException::class)
    fun audit(rawTarget: String): WebAuditReport {
        val target = parseTarget(rawTarget)

        // Website Audit intentionally does not send cleartext requests. M13's
        // separate local-LAN controller is the only feature that uses HTTP.
        if (target.scheme == "http") {
            val checks = buildWebAuditChecks(
                isHttps = false,
                responseHeaderNames = null,
            )
            return WebAuditReport(
                targetUrl = target.toString(),
                httpStatusCode = null,
                checks = checks,
                score = calculateSecurityScore(checks),
                notes = listOf(
                    "HTTP request was not sent: Website Audit only checks response headers over HTTPS. " +
                        "Use the site's HTTPS URL to inspect its response headers. " +
                        "Header checks are marked NOT CHECKED, not MISSING.",
                ),
            )
        }

        val responseSnapshot = fetchHeaders(target)
        val checks = buildWebAuditChecks(
            isHttps = true,
            responseHeaderNames = responseSnapshot.headers.names()
                .map { it.lowercase(Locale.US) }
                .toSet(),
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

    private fun fetchHeaders(target: HttpUrl): ResponseSnapshot {
        val headRequest = buildRequest(target, useGet = false)
        val headResponse = client.newCall(headRequest).execute()
        if (headResponse.code == METHOD_NOT_ALLOWED || headResponse.code == NOT_IMPLEMENTED) {
            headResponse.close()
            val getResponse = client.newCall(buildRequest(target, useGet = true)).execute()
            return getResponse.use { it.toSnapshot(usedGetFallback = true) }
        }
        return headResponse.use { it.toSnapshot(usedGetFallback = false) }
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
        const val USER_AGENT = "FP-ERROR404-WebAudit/1.0"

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

internal fun buildWebAuditChecks(
    isHttps: Boolean,
    responseHeaderNames: Set<String>?,
): List<WebAuditCheck> {
    val checks = mutableListOf(
        WebAuditCheck(
            name = "HTTPS",
            status = if (isHttps) WebCheckStatus.PASS else WebCheckStatus.FAIL,
            value = if (isHttps) "ENABLED" else "DISABLED",
        ),
    )

    val securityHeaders = listOf(
        "Strict-Transport-Security" to "HSTS",
        "X-Frame-Options" to "X-Frame-Options",
        "Content-Security-Policy" to "Content-Security-Policy",
        "X-Content-Type-Options" to "X-Content-Type-Options",
    )
    securityHeaders.forEach { (headerName, label) ->
        val isPresent = responseHeaderNames?.contains(headerName.lowercase(Locale.US))
        checks += when (isPresent) {
            true -> WebAuditCheck(label, WebCheckStatus.PASS, "PRESENT")
            false -> WebAuditCheck(label, WebCheckStatus.FAIL, "MISSING")
            null -> WebAuditCheck(label, WebCheckStatus.NOT_CHECKED, "NOT CHECKED")
        }
    }
    return checks
}

internal fun calculateSecurityScore(checks: List<WebAuditCheck>): Int =
    (checks.count { it.status == WebCheckStatus.PASS } * POINTS_PER_CHECK)
        .coerceIn(0, MAX_SECURITY_SCORE)

private const val POINTS_PER_CHECK = 20
private const val MAX_SECURITY_SCORE = 100
