package com.fperror404.app.prank

import fi.iki.elonen.NanoHTTPD
import fi.iki.elonen.NanoHTTPD.IHTTPSession
import fi.iki.elonen.NanoHTTPD.Method
import fi.iki.elonen.NanoHTTPD.Response
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.IOException
import java.security.cert.CertificateFactory
import java.security.cert.X509Certificate

/** End-to-end HTTPS checks using a real NanoHTTPD socket and the pinned OkHttp client. */
class M13PinnedTlsTest {
    private val token = "B".repeat(32)

    private fun startServer(identity: M13TlsIdentity): NanoHTTPD {
        val server = object : NanoHTTPD("127.0.0.1", 0) {
            override fun serve(session: IHTTPSession): Response {
                if (session.method != Method.POST) {
                    return NanoHTTPD.newFixedLengthResponse(
                        Response.Status.METHOD_NOT_ALLOWED,
                        NanoHTTPD.MIME_PLAINTEXT,
                        "POST only",
                    )
                }
                val supplied = session.headers[M13Protocol.HEADER_TOKEN.lowercase()]
                return if (supplied == token) {
                    NanoHTTPD.newFixedLengthResponse(Response.Status.OK, NanoHTTPD.MIME_PLAINTEXT, "ok")
                } else {
                    NanoHTTPD.newFixedLengthResponse(Response.Status.UNAUTHORIZED, NanoHTTPD.MIME_PLAINTEXT, "no")
                }
            }
        }
        server.makeSecure(identity.sslContext.serverSocketFactory, arrayOf(M13Protocol.TLS_PROTOCOL))
        server.start(NanoHTTPD.SOCKET_READ_TIMEOUT, false)
        return server
    }

    private fun post(server: NanoHTTPD, pairing: M13PairingCode, sendToken: String = token): Int {
        val request = Request.Builder()
            .url("https://127.0.0.1:${server.listeningPort}/heartbeat")
            .header(M13Protocol.HEADER_TOKEN, sendToken)
            .post(ByteArray(0).toRequestBody(null))
            .build()
        return M13PinnedHttpClient.create(pairing).newCall(request).execute().use { it.code }
    }

    @Test
    fun clientWithMatchingPairingCodeAndIpSanReachesTheServer() {
        val identity = M13TlsIdentity.generate("127.0.0.1")
        val pairing = M13PairingCode.create(token, identity.certificateDer)
        val server = startServer(identity)
        try {
            assertEquals(200, post(server, pairing))
        } finally {
            server.stop()
        }
    }

    @Test
    fun generatedCertificateContainsExactIpAddressSan() {
        val identity = M13TlsIdentity.generate("127.0.0.1")
        val certificate = CertificateFactory.getInstance("X.509")
            .generateCertificate(ByteArrayInputStream(identity.certificateDer)) as X509Certificate

        assertTrue(
            certificate.subjectAlternativeNames.orEmpty().any { entry ->
                entry.size >= 2 && entry[0] == 7 && entry[1] == "127.0.0.1"
            },
        )
    }

    @Test
    fun identityRejectsNonNumericOrNonCanonicalAddresses() {
        assertThrows(IllegalArgumentException::class.java) { M13TlsIdentity.generate("localhost") }
        assertThrows(IllegalArgumentException::class.java) { M13TlsIdentity.generate("192.168.001.1") }
    }

    @Test
    fun wrongTokenIsRejectedByTheServer() {
        val identity = M13TlsIdentity.generate("127.0.0.1")
        val pairing = M13PairingCode.create(token, identity.certificateDer)
        val server = startServer(identity)
        try {
            assertEquals(401, post(server, pairing, sendToken = "C".repeat(32)))
        } finally {
            server.stop()
        }
    }

    @Test
    fun certificateForAnotherIpFailsNormalHostnameVerification() {
        val identity = M13TlsIdentity.generate("127.0.0.2")
        val pairing = M13PairingCode.create(token, identity.certificateDer)
        val server = startServer(identity)
        try {
            assertThrows(IOException::class.java) { post(server, pairing) }
        } finally {
            server.stop()
        }
    }

    @Test
    fun certificatePinMismatchIsRejected() {
        val expectedIdentity = M13TlsIdentity.generate("127.0.0.1")
        val impostorIdentity = M13TlsIdentity.generate("127.0.0.1")
        val pairing = M13PairingCode.create(token, expectedIdentity.certificateDer)
        val impostor = startServer(impostorIdentity)
        try {
            assertThrows(IOException::class.java) { post(impostor, pairing) }
        } finally {
            impostor.stop()
        }
    }

    @Test
    fun getIsRejectedForStateChangingEndpoint() {
        val identity = M13TlsIdentity.generate("127.0.0.1")
        val pairing = M13PairingCode.create(token, identity.certificateDer)
        val server = startServer(identity)
        try {
            val request = Request.Builder()
                .url("https://127.0.0.1:${server.listeningPort}/flashlight?state=on")
                .header(M13Protocol.HEADER_TOKEN, token)
                .get()
                .build()
            val response = M13PinnedHttpClient.create(pairing).newCall(request).execute()
            response.use { assertEquals(405, it.code) }
        } finally {
            server.stop()
        }
    }

    @Test
    fun plainHttpToTheTlsPortDoesNotSucceed() {
        val identity = M13TlsIdentity.generate("127.0.0.1")
        val server = startServer(identity)
        try {
            val client = okhttp3.OkHttpClient()
            val request = Request.Builder()
                .url("http://127.0.0.1:${server.listeningPort}/heartbeat")
                .header(M13Protocol.HEADER_TOKEN, token)
                .get()
                .build()
            assertThrows(IOException::class.java) { client.newCall(request).execute().close() }
        } finally {
            server.stop()
        }
    }
}
