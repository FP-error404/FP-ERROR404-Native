package com.fperror404.app.ui.webaudit

import java.io.IOException
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/**
 * Uses real OkHttp clients with application interceptors, so no network, DNS, or TLS is involved
 * and the tests are deterministic.
 */
class WebAuditScannerTest {
    private fun response(request: Request, code: Int, vararg headers: Pair<String, String>): Response =
        Response.Builder()
            .request(request)
            .protocol(Protocol.HTTP_1_1)
            .code(code)
            .message("test")
            .apply { headers.forEach { (name, value) -> addHeader(name, value) } }
            .body("".toResponseBody(null))
            .build()

    private val allSecurityHeaders = arrayOf(
        "Strict-Transport-Security" to "max-age=31536000; includeSubDomains",
        "X-Frame-Options" to "DENY",
        "Content-Security-Policy" to "default-src 'self'",
        "X-Content-Type-Options" to "nosniff",
        "Referrer-Policy" to "strict-origin-when-cross-origin",
        "Permissions-Policy" to "geolocation=(), camera=(), microphone=()",
    )

    @Test
    fun httpTargetsAreNeverRequested() = runBlocking {
        val requests = AtomicInteger()
        val client = OkHttpClient.Builder()
            .addInterceptor { chain ->
                requests.incrementAndGet()
                response(chain.request(), 200)
            }
            .build()

        val report = WebAuditScanner(client).audit("http://example.com")

        assertEquals(0, requests.get())
        assertNull(report.httpStatusCode)
        assertTrue(report.checks.any { it.status == WebCheckStatus.NOT_CHECKED })
    }

    @Test
    fun httpsTargetWithAllHeadersScoresMaximum() = runBlocking {
        val client = OkHttpClient.Builder()
            .addInterceptor { chain -> response(chain.request(), 200, *allSecurityHeaders) }
            .build()

        val report = WebAuditScanner(client).audit("https://example.com")

        assertEquals(200, report.httpStatusCode)
        assertEquals(100, report.score)
    }

    @Test
    fun headRejectedWithMethodNotAllowedFallsBackToGet() = runBlocking {
        val methods = mutableListOf<String>()
        val client = OkHttpClient.Builder()
            .addInterceptor { chain ->
                val request = chain.request()
                methods += request.method
                if (request.method == "HEAD") {
                    response(request, 405)
                } else {
                    response(request, 200, *allSecurityHeaders)
                }
            }
            .build()

        val report = WebAuditScanner(client).audit("https://example.com")

        assertEquals(listOf("HEAD", "GET"), methods)
        assertEquals(100, report.score)
        assertTrue(report.notes.any { it.contains("GET") })
    }

    @Test
    fun networkFailuresReachTheCallerAsIoException() {
        val client = OkHttpClient.Builder()
            .addInterceptor { _ -> throw IOException("connection reset") }
            .build()

        try {
            runBlocking { WebAuditScanner(client).audit("https://example.com") }
            fail("expected an IOException")
        } catch (expected: IOException) {
            assertEquals("connection reset", expected.message)
        }
    }

    @Test
    fun cancellingTheCoroutineCancelsTheInFlightHttpCall() {
        val requestStarted = CountDownLatch(1)
        val callWasCancelled = CountDownLatch(1)
        val client = OkHttpClient.Builder()
            .addInterceptor { chain ->
                requestStarted.countDown()
                val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10)
                while (!chain.call().isCanceled() && System.nanoTime() < deadline) {
                    Thread.sleep(10)
                }
                if (chain.call().isCanceled()) callWasCancelled.countDown()
                throw IOException("Canceled")
            }
            .build()
        val scanner = WebAuditScanner(client)

        runBlocking {
            val job = launch(Dispatchers.Default) { scanner.audit("https://example.com") }
            assertTrue("the request never started", requestStarted.await(5, TimeUnit.SECONDS))
            job.cancelAndJoin()
        }

        assertTrue(
            "cancelling the coroutine must cancel the OkHttp call",
            callWasCancelled.await(5, TimeUnit.SECONDS),
        )
    }
}
