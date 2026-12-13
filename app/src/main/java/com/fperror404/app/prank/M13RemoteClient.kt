package com.fperror404.app.prank

import okhttp3.ConnectionSpec
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.net.Inet4Address
import java.net.InetAddress
import java.security.SecureRandom
import java.security.cert.CertificateException
import java.security.cert.X509Certificate
import java.util.concurrent.TimeUnit
import javax.net.ssl.SSLContext
import javax.net.ssl.X509TrustManager

/**
 * Small allow-listed client: only numeric RFC1918 IPv4 targets are accepted. Every state-changing
 * command uses POST over HTTPS, with normal IP-SAN hostname verification and an exact certificate
 * pin supplied out-of-band in the pairing code.
 */
class M13RemoteClient {
    private val clientLock = Any()
    private var cachedClient: Pair<String, OkHttpClient>? = null

    internal fun heartbeat(ip: String, pairingCode: String): Boolean =
        request(ip, pairingCode, "heartbeat")

    internal fun setPrank(ip: String, pairingCode: String, endpoint: String, enabled: Boolean): Boolean {
        val allowed = setOf("flashlight", "disco", "sound", "strobe", "fakelock")
        if (endpoint !in allowed) return false
        return request(ip, pairingCode, "$endpoint?state=${if (enabled) "on" else "off"}")
    }

    internal fun stopAll(ip: String, pairingCode: String): Boolean =
        request(ip, pairingCode, "stopall")

    private fun request(ip: String, rawPairingCode: String, path: String): Boolean {
        if (!isPrivateIpv4(ip)) return false
        val pairing = M13PairingCode.parse(rawPairingCode) ?: return false
        return try {
            val request = Request.Builder()
                .url("https://$ip:${M13Protocol.PORT}/$path")
                .header(M13Protocol.HEADER_TOKEN, pairing.token)
                .post(ByteArray(0).toRequestBody(null))
                .build()
            clientFor(pairing).newCall(request).execute().use { response -> response.isSuccessful }
        } catch (_: Exception) {
            false
        }
    }

    private fun clientFor(pairing: M13PairingCode): OkHttpClient = synchronized(clientLock) {
        val cached = cachedClient
        if (cached != null && cached.first == pairing.code) return@synchronized cached.second
        M13PinnedHttpClient.create(pairing).also { cachedClient = pairing.code to it }
    }

    companion object {
        fun isPrivateIpv4(value: String): Boolean {
            if (!value.matches(Regex("^(?:[0-9]{1,3}\\.){3}[0-9]{1,3}$"))) return false
            if (value.split('.').any { part -> part.length > 1 && part.startsWith('0') }) return false
            return try {
                val address = InetAddress.getByName(value) as? Inet4Address ?: return false
                val bytes = address.address.map { it.toInt() and 0xff }
                val isRfc1918 = bytes[0] == 10 ||
                    (bytes[0] == 172 && bytes[1] in 16..31) ||
                    (bytes[0] == 192 && bytes[1] == 168)
                isRfc1918 && !address.isLoopbackAddress && !address.isAnyLocalAddress &&
                    address.hostAddress == value
            } catch (_: Exception) {
                false
            }
        }
    }
}

/** Builds an OkHttp client that trusts exactly the pinned leaf certificate. */
internal object M13PinnedHttpClient {
    fun create(pairing: M13PairingCode): OkHttpClient {
        val trustManager = PinnedTrustManager(pairing)
        val sslContext = SSLContext.getInstance("TLS").apply {
            init(null, arrayOf(trustManager), SecureRandom())
        }
        return OkHttpClient.Builder()
            .sslSocketFactory(sslContext.socketFactory, trustManager)
            // Deliberately do not override hostnameVerifier: OkHttp verifies the IP SAN normally.
            .connectionSpecs(listOf(ConnectionSpec.MODERN_TLS))
            .connectTimeout(2, TimeUnit.SECONDS)
            .readTimeout(2, TimeUnit.SECONDS)
            .writeTimeout(2, TimeUnit.SECONDS)
            .callTimeout(3, TimeUnit.SECONDS)
            .retryOnConnectionFailure(false)
            .followRedirects(false)
            .followSslRedirects(false)
            .build()
    }

    private class PinnedTrustManager(private val pairing: M13PairingCode) : X509TrustManager {
        override fun checkClientTrusted(chain: Array<out X509Certificate>?, authType: String?) {
            throw CertificateException("Client certificates are not accepted.")
        }

        override fun checkServerTrusted(chain: Array<out X509Certificate>?, authType: String?) {
            val leaf = chain?.firstOrNull() ?: throw CertificateException("Empty certificate chain.")
            // Exact pinning does not replace certificate validity checks. Reject a pinned leaf
            // that is not currently valid before comparing its out-of-band SHA-256 fingerprint.
            leaf.checkValidity()
            if (!pairing.matchesCertificate(leaf.encoded)) {
                throw CertificateException("Server certificate does not match the pairing code.")
            }
        }

        override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray()
    }
}
