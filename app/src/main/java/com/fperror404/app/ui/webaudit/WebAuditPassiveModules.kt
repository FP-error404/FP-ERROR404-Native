package com.fperror404.app.ui.webaudit

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import okhttp3.Call
import okhttp3.Callback
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.Dns
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.Closeable
import java.io.IOException
import java.io.InputStream
import java.net.Inet4Address
import java.net.Inet6Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket
import java.security.KeyStore
import java.security.cert.X509Certificate
import javax.net.ssl.HttpsURLConnection
import javax.net.ssl.SSLContext
import javax.net.ssl.TrustManagerFactory
import javax.net.ssl.X509TrustManager
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.TimeUnit
import javax.net.ssl.SNIHostName
import javax.net.ssl.SSLSocket
import javax.net.ssl.SSLSocketFactory
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.suspendCancellableCoroutine

/** A process-wide one-in-flight-request gate. Scans and their sub-requests are strictly serial. */
internal object WebAuditRequestGate {
    private val semaphore = Semaphore(1)
    suspend fun <T> run(block: suspend () -> T): T = semaphore.withPermit { block() }
}

internal object WebAuditSsrFGuard {
    suspend fun resolve(host: String, labMode: Boolean): List<InetAddress> = withContext(Dispatchers.IO) {
        resolveBlocking(host, labMode)
    }

    private fun resolveBlocking(host: String, labMode: Boolean): List<InetAddress> {
        val normalized = host.trim().trim('[', ']').trimEnd('.').lowercase(Locale.US)
        if (!labMode && (normalized == "localhost" || normalized.endsWith(".localhost") ||
                normalized.endsWith(".local") || normalized.endsWith(".internal"))) {
            throw IllegalArgumentException("SSRF guard: local hostnames are blocked. Enable Lab mode only for an isolated test environment.")
        }
        val addresses = try {
            InetAddress.getAllByName(normalized).distinctBy { it.hostAddress }
        } catch (error: Exception) {
            throw IOException("Unable to resolve target host.", error)
        }
        if (addresses.isEmpty()) throw IOException("Target host did not resolve to an IP address.")
        if (addresses.any { it.isAnyLocalAddress || it.isMulticastAddress }) {
            throw IllegalArgumentException("SSRF guard: unspecified and multicast addresses are always blocked.")
        }
        if (!labMode && addresses.any(::isNonPublicAddress)) {
            throw IllegalArgumentException("SSRF guard: private, loopback, link-local, or reserved IP addresses are blocked. Enable Lab mode only for an isolated test environment.")
        }
        return addresses
    }

    private fun isNonPublicAddress(address: InetAddress): Boolean {
        if (address.isAnyLocalAddress || address.isLoopbackAddress || address.isLinkLocalAddress ||
            address.isSiteLocalAddress || address.isMulticastAddress) return true
        val bytes = address.address
        if (address is Inet4Address) {
            val a = bytes[0].toInt() and 0xff
            val b = bytes[1].toInt() and 0xff
            val c = bytes[2].toInt() and 0xff
            return when {
                a == 0 || a == 10 || a == 127 || a >= 224 -> true
                a == 100 && b in 64..127 -> true // shared / CGNAT space
                a == 169 && b == 254 -> true
                a == 172 && b in 16..31 -> true
                a == 192 && (b == 168 || (b == 0 && c == 0) || (b == 0 && c == 2)) -> true
                a == 198 && (b == 18 || b == 19 || (b == 51 && c == 100)) -> true
                a == 203 && b == 0 && c == 113 -> true
                else -> false
            }
        }
        if (address is Inet6Address) {
            val first = bytes[0].toInt() and 0xff
            val second = bytes[1].toInt() and 0xff
            if ((first and 0xfe) == 0xfc || (first == 0x20 && second == 0x01 && (bytes[2].toInt() and 0xff) == 0x0d && (bytes[3].toInt() and 0xff) == 0xb8)) return true
            // IPv4-mapped IPv6 addresses must be screened using the embedded IPv4 address too.
            if (bytes.take(10).all { it.toInt() == 0 } && bytes[10].toInt() == -1 && bytes[11].toInt() == -1) {
                return isNonPublicAddress(InetAddress.getByAddress(bytes.copyOfRange(12, 16)))
            }
        }
        return false
    }
}

internal data class PassiveHttpSnapshot(
    val url: HttpUrl,
    val statusCode: Int,
    val headers: Map<String, List<String>>,
    val body: String,
    val redirects: List<String>,
)

/**
 * Runs blocking socket work on the IO dispatcher and closes [closeable] as soon as the coroutine is
 * cancelled. A blocking connect/handshake/read does not observe coroutine cancellation by itself,
 * so without this a cancelled or timed-out audit would keep running until the socket timeout.
 */
internal suspend fun <T> runBlockingClosing(closeable: Closeable, block: () -> T): T =
    withContext(Dispatchers.IO) {
        coroutineScope {
            val watcher = launch {
                try {
                    awaitCancellation()
                } finally {
                    runCatching { closeable.close() }
                }
            }
            try {
                block()
            } finally {
                watcher.cancel()
            }
        }
    }

internal object WebAuditTlsInspector {
    /** Only the first few resolved addresses are probed; the rest would only add latency. */
    private const val MAX_ADDRESSES = 3

    suspend fun inspect(host: String, addresses: List<InetAddress>): TlsInspection {
        var lastError: Exception? = null
        for (address in addresses.take(MAX_ADDRESSES)) {
            currentCoroutineContext().ensureActive()
            val raw = Socket()
            try {
                return runBlockingClosing(raw) { inspectBlocking(host, address, raw) }
            } catch (cancelled: CancellationException) {
                runCatching { raw.close() }
                throw cancelled
            } catch (error: Exception) {
                lastError = error
                runCatching { raw.close() }
            }
        }
        throw IOException("TLS inspection failed: ${lastError?.message ?: "no reachable address"}", lastError)
    }

    private fun inspectBlocking(host: String, address: InetAddress, raw: Socket): TlsInspection {
        raw.connect(InetSocketAddress(address, 443), TIMEOUT_MILLIS)
        raw.soTimeout = TIMEOUT_MILLIS
        val defaultTrustManagers = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm()).apply {
            init(null as KeyStore?)
        }
        val defaultTrust = defaultTrustManagers.trustManagers.filterIsInstance<X509TrustManager>().firstOrNull()
            ?: throw IOException("Default X.509 trust manager is unavailable.")
        var presentedChain: Array<X509Certificate>? = null
        var trustFailure: String? = null
        // This observer trust manager captures even expired/untrusted certificates so the
        // audit can report their dates. HTTP requests still use OkHttp's normal strict TLS.
        val observerTrust = object : X509TrustManager {
            override fun getAcceptedIssuers(): Array<X509Certificate> = defaultTrust.acceptedIssuers
            override fun checkClientTrusted(chain: Array<X509Certificate>, authType: String) = defaultTrust.checkClientTrusted(chain, authType)
            override fun checkServerTrusted(chain: Array<X509Certificate>, authType: String) {
                presentedChain = chain
                try {
                    defaultTrust.checkServerTrusted(chain, authType)
                } catch (error: Exception) {
                    trustFailure = error.message ?: error.javaClass.simpleName
                }
            }
        }
        val context = SSLContext.getInstance("TLS").apply {
            init(null, arrayOf<javax.net.ssl.TrustManager>(observerTrust), null)
        }
        val ssl = context.socketFactory.createSocket(raw, host, 443, true) as SSLSocket
        return ssl.use { socket ->
            val parameters = socket.sslParameters
            // Hostname verification is run explicitly below so certificate details can
            // still be collected when the name does not match.
            parameters.endpointIdentificationAlgorithm = null
            if (!isIpLiteral(host)) parameters.serverNames = listOf(SNIHostName(host))
            socket.sslParameters = parameters
            socket.soTimeout = TIMEOUT_MILLIS
            socket.startHandshake()
            val session = socket.session
            val cert = presentedChain?.firstOrNull()
                ?: session.peerCertificates.firstOrNull() as? X509Certificate
                ?: throw IOException("TLS peer did not provide an X.509 certificate.")
            val now = System.currentTimeMillis()
            val days = Math.floorDiv(cert.notAfter.time - now, MILLIS_PER_DAY)
            val sans = runCatching {
                cert.subjectAlternativeNames.orEmpty().mapNotNull { entry ->
                    val kind = entry.getOrNull(0) as? Int
                    val value = entry.getOrNull(1)?.toString()
                    if (kind == 2 || kind == 7) value else null
                }.distinct()
            }.getOrDefault(emptyList())
            val hostnameMatches = HttpsURLConnection.getDefaultHostnameVerifier().verify(host, session)
            TlsInspection(
                subject = cert.subjectX500Principal.name,
                issuer = cert.issuerX500Principal.name,
                validFrom = formatDate(cert.notBefore),
                validUntil = formatDate(cert.notAfter),
                daysUntilExpiry = days,
                subjectAlternativeNames = sans,
                protocol = session.protocol,
                cipherSuite = session.cipherSuite,
                certificateTrusted = trustFailure == null,
                hostnameMatches = hostnameMatches,
            )
        }
    }

    private fun formatDate(date: Date): String = SimpleDateFormat("yyyy-MM-dd HH:mm:ss 'UTC'", Locale.US).apply {
        timeZone = TimeZone.getTimeZone("UTC")
    }.format(date)

    private fun isIpLiteral(host: String): Boolean = host.contains(':') || host.matches(Regex("\\d{1,3}(\\.\\d{1,3}){3}"))

    private const val TIMEOUT_MILLIS = 10_000
    private const val MILLIS_PER_DAY = 86_400_000L
}

internal object WebAuditCookieParser {
    fun parse(setCookieValues: List<String>): List<CookieInspection> = setCookieValues.mapNotNull { raw ->
        val parts = raw.split(';').map(String::trim).filter(String::isNotEmpty)
        val name = parts.firstOrNull()?.substringBefore('=')?.trim().orEmpty()
        if (name.isBlank()) return@mapNotNull null
        val attrs = parts.drop(1).map { it.substringBefore('=').trim().lowercase(Locale.US) to it.substringAfter('=', "").trim() }
        val names = attrs.map { it.first }.toSet()
        val secure = "secure" in names
        val httpOnly = "httponly" in names
        val sameSite = attrs.firstOrNull { it.first == "samesite" }?.second
        val flags = buildList {
            if (secure) add("Secure")
            if (httpOnly) add("HttpOnly")
            add("SameSite=${sameSite ?: "missing"}")
            if (name.startsWith("__Host-")) add("__Host-")
            if (name.startsWith("__Secure-")) add("__Secure-")
        }
        val issues = buildList {
            if (!secure) add("Secure attribute missing")
            if (!httpOnly) add("HttpOnly attribute missing")
            if (sameSite.isNullOrBlank()) add("SameSite attribute missing")
            else if (!sameSite.equals("Strict", true) && !sameSite.equals("Lax", true) && !sameSite.equals("None", true)) add("Unrecognized SameSite value")
            if (sameSite.equals("None", true) && !secure) add("SameSite=None requires Secure")
            if (name.startsWith("__Host-") && (!secure || attrs.any { it.first == "domain" } || attrs.none { it.first == "path" && it.second == "/" })) {
                add("__Host- prefix requires Secure, Path=/, and no Domain attribute")
            }
            if (name.startsWith("__Secure-") && !secure) add("__Secure- prefix requires Secure")
        }
        CookieInspection(name, flags, issues.distinct())
    }
}

internal object WebAuditDohClient {
    private val client = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(10, TimeUnit.SECONDS)
        .callTimeout(10, TimeUnit.SECONDS)
        .followRedirects(false)
        .build()

    suspend fun inspect(domain: String): DnsInspection {
        val selectors = listOf("default", "google", "selector1", "selector2", "s1")
        val result = linkedMapOf<String, List<String>>()
        // Mail records live on the registrable domain (Public Suffix List), not on e.g. www.
        val mail = "https://$domain".toHttpUrlOrNull()?.topPrivateDomain() ?: domain
        var anyAuthenticated: Boolean? = null
        val commonQueries = listOf(
            "A" to domain,
            "AAAA" to domain,
            "MX" to mail,
            "TXT" to mail,
            "CAA" to domain,
            "DMARC" to "_dmarc.$mail",
        )
        for ((label, name) in commonQueries) {
            val type = if (label == "DMARC") "TXT" else label
            val response = query(name, type)
            result[label] = response.answers
            anyAuthenticated = combineDnssec(anyAuthenticated, response.authenticated)
        }
        if (mail != domain && result["CAA"].orEmpty().isEmpty()) {
            result["CAA"] = query(mail, "CAA").answers
        }
        val txts = result["TXT"].orEmpty()
        result["SPF"] = txts.filter { it.contains("v=spf1", ignoreCase = true) }
        val dkimMatches = mutableListOf<String>()
        for (selector in selectors) {
            val response = query("$selector._domainkey.$mail", "TXT")
            anyAuthenticated = combineDnssec(anyAuthenticated, response.authenticated)
            if (response.answers.any { it.contains("v=DKIM1", true) || it.contains("p=", true) }) {
                dkimMatches += selector
            }
        }
        result["DKIM heuristic"] = dkimMatches.map { "$it._domainkey.$mail" }
        result["DMARC policy"] = result["DMARC"].orEmpty()
        return DnsInspection(domain, result, anyAuthenticated, selectors)
    }

    internal data class DohResponse(val answers: List<String>, val authenticated: Boolean?)

    private suspend fun query(name: String, type: String): DohResponse {
        val url = "https://cloudflare-dns.com/dns-query".toHttpUrlOrNull()!!.newBuilder()
            .addQueryParameter("name", name)
            .addQueryParameter("type", type)
            .build()
        val request = Request.Builder().url(url).header("accept", "application/dns-json")
            .header("user-agent", "FP-ERROR404-WebAudit/2.0").get().build()
        val body = WebAuditRequestGate.run { client.newCall(request).awaitBoundedString(MAX_DOH_BODY_BYTES, requireJson = true) }
        return parseDohResponse(body)
    }

    /** Parses a DoH JSON body, capping how many answers and how much text per answer is kept. */
    internal fun parseDohResponse(body: String): DohResponse {
        val json = JSONObject(body)
        val answers = buildList {
            val answerArray = json.optJSONArray("Answer") ?: return@buildList
            for (index in 0 until minOf(answerArray.length(), MAX_DOH_ANSWERS)) {
                val answer = answerArray.optJSONObject(index) ?: continue
                val data = answer.optString("data").trim().trim('"').take(MAX_DOH_VALUE_CHARS)
                if (data.isNotBlank()) add(data)
            }
        }.distinct()
        return DohResponse(answers, if (json.has("AD")) json.optBoolean("AD") else null)
    }

    private fun combineDnssec(previous: Boolean?, current: Boolean?): Boolean? = when {
        current == null -> previous
        previous == null -> current
        else -> previous && current
    }

    private const val MAX_DOH_BODY_BYTES = 64 * 1024
    private const val MAX_DOH_ANSWERS = 20
    private const val MAX_DOH_VALUE_CHARS = 512
}

/**
 * Reads at most [limit] bytes. If the stream holds more than that it throws instead of returning a
 * truncated (and therefore possibly misleading) body.
 */
internal fun readAtMost(input: InputStream, limit: Int): ByteArray {
    val output = ByteArrayOutputStream()
    val buffer = ByteArray(8192)
    var total = 0
    while (true) {
        val read = input.read(buffer, 0, buffer.size)
        if (read < 0) break
        total += read
        if (total > limit) throw IOException("Response body exceeds the $limit byte limit.")
        output.write(buffer, 0, read)
    }
    return output.toByteArray()
}

/**
 * Like a plain "read the whole body" call, but rejects non-2xx statuses, optionally requires a JSON
 * content type, checks an advertised Content-Length first, and never buffers more than [limit] bytes.
 */
internal suspend fun Call.awaitBoundedString(limit: Int, requireJson: Boolean = false): String =
    suspendCancellableCoroutine { continuation ->
        continuation.invokeOnCancellation { cancel() }
        enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) {
                if (continuation.isActive) continuation.resumeWithException(e)
            }
            override fun onResponse(call: Call, response: Response) {
                val outcome = runCatching {
                    response.use { result ->
                        if (!result.isSuccessful) throw IOException("HTTP ${result.code} from resolver.")
                        if (requireJson) {
                            val contentType = result.header("content-type").orEmpty().lowercase(Locale.US)
                            if (!contentType.contains("json")) throw IOException("Unexpected response content type.")
                        }
                        val advertised = result.body?.contentLength() ?: -1L
                        if (advertised > limit) throw IOException("Response body exceeds the $limit byte limit.")
                        val bytes = result.body?.byteStream()?.let { readAtMost(it, limit) } ?: ByteArray(0)
                        String(bytes, Charsets.UTF_8)
                    }
                }
                if (!continuation.isActive) return
                outcome.fold(
                    onSuccess = { continuation.resume(it) },
                    onFailure = { continuation.resumeWithException(it) },
                )
            }
        })
    }

internal object WebAuditDeepAnalyzers {
    fun tlsChecks(tls: TlsInspection?): List<WebAuditCheck> {
        if (tls == null) return listOf(notChecked("TLS Certificate", "TLS", "TLS certificate details could not be collected.", 0))
        val checks = mutableListOf<WebAuditCheck>()
        checks += check(
            name = "TLS Certificate Expiry",
            status = when { tls.daysUntilExpiry < 0 -> WebCheckStatus.FAIL; tls.daysUntilExpiry <= 30 -> WebCheckStatus.WARNING; else -> WebCheckStatus.PASS },
            value = "${tls.daysUntilExpiry} days remaining; valid until ${tls.validUntil}",
            severity = if (tls.daysUntilExpiry <= 30) WebAuditSeverity.HIGH else WebAuditSeverity.INFO,
            category = "TLS",
            impact = "An expired or near-expiry certificate can break trust and availability for visitors.",
            remediation = "Renew the certificate before expiry and automate renewal monitoring.",
        )
        checks += check(
            name = "TLS Certificate Trust",
            status = if (tls.certificateTrusted) WebCheckStatus.PASS else WebCheckStatus.FAIL,
            value = if (tls.certificateTrusted) "Certificate chain accepted by the platform trust store" else "Certificate chain was not trusted by the platform trust store",
            severity = WebAuditSeverity.HIGH,
            category = "TLS",
            impact = "An untrusted certificate can allow impersonation or cause browser trust warnings.",
            remediation = "Use a certificate issued by a publicly trusted CA or install the correct chain for an authorized private lab service.",
        )
        checks += check(
            name = "TLS Hostname Match",
            status = if (tls.hostnameMatches) WebCheckStatus.PASS else WebCheckStatus.FAIL,
            value = if (tls.hostnameMatches) "Certificate matches target hostname" else "Certificate hostname mismatch",
            severity = WebAuditSeverity.HIGH,
            category = "TLS",
            impact = "A hostname mismatch means the certificate does not identify the requested host.",
            remediation = "Reissue the certificate with the requested hostname in its Subject Alternative Name extension.",
        )
        val protocolOkay = tls.protocol == "TLSv1.3" || tls.protocol == "TLSv1.2"
        checks += check(
            name = "TLS Protocol",
            status = if (protocolOkay) WebCheckStatus.PASS else WebCheckStatus.FAIL,
            value = tls.protocol,
            severity = if (protocolOkay) WebAuditSeverity.INFO else WebAuditSeverity.HIGH,
            category = "TLS",
            impact = "Legacy TLS versions may expose connections to weaker cryptographic protections.",
            remediation = "Disable TLS 1.0/1.1 and permit TLS 1.2 or TLS 1.3 with modern cipher suites.",
        )
        val weakCipher = listOf("RC4", "3DES", "DES_", "NULL", "EXPORT", "_ANON_").any { tls.cipherSuite.contains(it, true) }
        checks += check(
            name = "TLS Cipher Suite",
            status = if (weakCipher) WebCheckStatus.WARNING else WebCheckStatus.PASS,
            value = tls.cipherSuite,
            severity = if (weakCipher) WebAuditSeverity.HIGH else WebAuditSeverity.INFO,
            category = "TLS",
            impact = "Legacy or anonymous cipher suites can weaken confidentiality and authentication.",
            remediation = "Prefer authenticated AEAD suites such as AES-GCM or ChaCha20-Poly1305; disable legacy and anonymous suites.",
        )
        checks += check(
            name = "Certificate SAN",
            status = if (tls.subjectAlternativeNames.isNotEmpty()) WebCheckStatus.PASS else WebCheckStatus.WARNING,
            value = tls.subjectAlternativeNames.joinToString().ifBlank { "No SAN values returned" },
            severity = WebAuditSeverity.MEDIUM,
            category = "TLS",
            impact = "Subject Alternative Names identify the hostnames covered by the presented certificate.",
            remediation = "Issue a certificate with SAN entries for every hostname intended to serve this site.",
        )
        return checks
    }

    fun dnsChecks(dns: DnsInspection?): List<WebAuditCheck> {
        if (dns == null) return listOf(notChecked("DNS & Email", "DNS & Email", "DNS-over-HTTPS inspection was unavailable or skipped.", 0))
        val checks = mutableListOf<WebAuditCheck>()
        val spf = dns.records["SPF"].orEmpty()
        // Email controls only matter for a host that actually handles mail. A plain web host (most
        // audit targets, e.g. www.example.com) has neither MX nor SPF, and should not be marked down
        // for lacking mail authentication or for optional records.
        val handlesEmail = dns.records["MX"].orEmpty().isNotEmpty() || spf.isNotEmpty()
        for (type in listOf("A", "AAAA", "MX", "CAA")) {
            val values = dns.records[type].orEmpty()
            val optional = values.isEmpty() && when (type) {
                "A" -> false
                "AAAA", "CAA" -> true
                else -> !handlesEmail // MX
            }
            val note = when {
                values.isNotEmpty() -> values.joinToString()
                type == "MX" && optional -> "No MX answer observed (expected when this host does not handle email; not scored)"
                optional -> "No $type answer observed (optional; not scored)"
                else -> "No $type answer observed"
            }
            checks += check(
                name = "DNS $type",
                status = if (values.isNotEmpty() || optional) WebCheckStatus.PASS else WebCheckStatus.WARNING,
                value = note,
                severity = if (type == "MX" && values.isEmpty() && !optional) WebAuditSeverity.MEDIUM else WebAuditSeverity.LOW,
                category = "DNS & Email",
                impact = "DNS records describe address routing, mail routing, and certificate-authority policy.",
                remediation = "Review the authoritative zone and publish only the records required by the service. CAA is optional but helps restrict certificate issuance.",
                scored = !optional,
            )
        }
        checks += check(
            name = "SPF",
            status = if (spf.isNotEmpty() || !handlesEmail) WebCheckStatus.PASS else WebCheckStatus.WARNING,
            value = when {
                spf.isNotEmpty() -> spf.joinToString()
                !handlesEmail -> "No SPF TXT record detected; not scored because no MX/SPF suggests this host does not handle email"
                else -> "No SPF TXT record detected at the zone apex"
            },
            severity = WebAuditSeverity.MEDIUM,
            category = "DNS & Email",
            impact = "Without SPF, receiving mail systems have less information to verify authorized sending hosts.",
            remediation = "Publish one SPF TXT record listing approved senders; end with an intentional policy such as ~all or -all after validating mail flows.",
            scored = handlesEmail,
        )
        val dmarc = dns.records["DMARC"].orEmpty()
        val hasDmarc = dmarc.any { it.contains("v=DMARC1", true) }
        checks += check(
            name = "DMARC",
            status = if (hasDmarc || !handlesEmail) WebCheckStatus.PASS else WebCheckStatus.WARNING,
            value = when {
                dmarc.isNotEmpty() -> dmarc.joinToString()
                !handlesEmail -> "No DMARC TXT record detected at _dmarc on the mail domain; not scored because it does not appear to handle email"
                else -> "No DMARC TXT record detected at _dmarc"
            },
            severity = WebAuditSeverity.HIGH,
            category = "DNS & Email",
            impact = "DMARC gives recipient systems a policy and reporting mechanism for SPF/DKIM alignment.",
            remediation = "Publish a DMARC record at _dmarc with rua reporting; start with p=none and move toward quarantine/reject after reviewing reports.",
            scored = handlesEmail,
        )
        val dkim = dns.records["DKIM heuristic"].orEmpty()
        checks += check(
            name = "DKIM (selector heuristic)",
            status = if (dkim.isNotEmpty() || !handlesEmail) WebCheckStatus.PASS else WebCheckStatus.WARNING,
            value = dkim.joinToString().ifBlank { "No record found for common selectors: ${dns.dkimSelectorsChecked.joinToString()}" },
            severity = WebAuditSeverity.LOW,
            category = "DNS & Email",
            impact = "DKIM publishes public keys used to verify message signatures. This common-selector check is heuristic and cannot prove DKIM is absent.",
            remediation = "Check the selectors configured in your mail provider and publish the corresponding TXT/CNAME records under selector._domainkey.",
            scored = false, // a heuristic over five common selector names must not move the grade
        )
        checks += check(
            name = "DNSSEC (DoH AD flag)",
            status = when (dns.dnssecAuthenticated) { true -> WebCheckStatus.PASS; false -> WebCheckStatus.WARNING; null -> WebCheckStatus.NOT_CHECKED },
            value = when (dns.dnssecAuthenticated) { true -> "Authenticated Data (AD) observed"; false -> "AD flag not observed for one or more queries"; null -> "DNSSEC status unavailable" },
            severity = WebAuditSeverity.MEDIUM,
            category = "DNS & Email",
            impact = "DNSSEC validation helps detect forged or modified DNS responses. The AD flag is the resolver's validation signal, not a direct zone-signing proof.",
            remediation = "Enable DNSSEC signing at the authoritative provider and publish the matching DS record at the registrar; verify with independent validating resolvers.",
        )
        return checks
    }

    fun headerChecks(headers: Map<String, List<String>>, redirectChain: List<String>): List<WebAuditCheck> {
        val checks = mutableListOf<WebAuditCheck>()
        val csp = headers["content-security-policy"].orEmpty().joinToString(";")
        val directives = csp.split(';').map(String::trim).filter(String::isNotBlank)
            .mapNotNull { directive -> directive.split(Regex("\\s+"), limit = 2).takeIf { it.isNotEmpty() }?.let { it[0].lowercase(Locale.US) to it.getOrElse(1) { "" } } }
            .groupBy({ it.first }, { it.second })
        val cspIssues = buildList {
            val allTokens = directives.values.flatten().flatMap { it.split(Regex("\\s+")) }
            if (allTokens.any { it.equals("'unsafe-inline'", true) }) add("unsafe-inline")
            if (allTokens.any { it.equals("'unsafe-eval'", true) }) add("unsafe-eval")
            // A bare or scheme-only-host wildcard allows any origin; "*.example.com" only widens the
            // allow-list to one organisation's subdomains, so it is reported separately and lower.
            if (allTokens.any { it == "*" || it == "https://*" || it == "http://*" || it == "*://*" }) add("wildcard source")
            else if (allTokens.any { it.startsWith("*.") || it.contains("://*.") }) add("subdomain wildcard")
            listOf("frame-ancestors", "base-uri").forEach { if (it !in directives) add("missing $it") }
            // object-src falls back to default-src, so only a policy with neither leaves it open.
            if ("object-src" !in directives && "default-src" !in directives) add("missing object-src")
        }
        checks += check(
            name = "CSP Deep Parser",
            status = when { csp.isBlank() -> WebCheckStatus.WARNING; cspIssues.any { it == "unsafe-eval" || it == "wildcard source" } -> WebCheckStatus.FAIL; cspIssues.isNotEmpty() -> WebCheckStatus.WARNING; else -> WebCheckStatus.PASS },
            value = if (csp.isBlank()) "Content-Security-Policy missing" else cspIssues.joinToString().ifBlank { "No targeted CSP issues detected" },
            severity = if (cspIssues.any { it == "unsafe-eval" || it == "wildcard source" }) WebAuditSeverity.HIGH else WebAuditSeverity.MEDIUM,
            category = "Headers",
            impact = "Loose script sources or missing object/base/frame restrictions can increase the impact of content injection and framing attacks.",
            remediation = "Define explicit source allow-lists; remove unsafe-inline/unsafe-eval where practical; set frame-ancestors, base-uri, and object-src explicitly.",
        )
        val corsOrigin = headers["access-control-allow-origin"].orEmpty().firstOrNull()
        val corsCredentials = headers["access-control-allow-credentials"].orEmpty().any { it.equals("true", true) }
        val corsIssue = corsOrigin == "*" && corsCredentials
        checks += check(
            name = "CORS",
            status = when { corsIssue -> WebCheckStatus.FAIL; corsOrigin == "*" -> WebCheckStatus.WARNING; corsOrigin == null -> WebCheckStatus.PASS; else -> WebCheckStatus.PASS },
            value = "Access-Control-Allow-Origin=${corsOrigin ?: "not set"}; credentials=$corsCredentials",
            severity = if (corsIssue) WebAuditSeverity.HIGH else if (corsOrigin == "*") WebAuditSeverity.MEDIUM else WebAuditSeverity.INFO,
            category = "Headers",
            impact = "A wildcard origin broadens cross-origin read access; wildcard origin cannot be combined validly with credentialed browser requests.",
            remediation = "Allow only trusted origins and return Vary: Origin when responses vary by request origin. Do not reflect arbitrary Origin values.",
        )
        listOf(
            "Cross-Origin-Opener-Policy" to listOf("same-origin", "same-origin-allow-popups", "unsafe-none"),
            "Cross-Origin-Resource-Policy" to listOf("same-site", "same-origin", "cross-origin"),
            "Cross-Origin-Embedder-Policy" to listOf("require-corp", "credentialless", "unsafe-none"),
        ).forEach { (header, accepted) ->
            val value = headers[header.lowercase(Locale.US)].orEmpty().firstOrNull()
            val ok = value != null && value.lowercase(Locale.US) in accepted && value.lowercase(Locale.US) != "unsafe-none"
            checks += check(
                name = header,
                status = if (ok) WebCheckStatus.PASS else WebCheckStatus.WARNING,
                value = value ?: "MISSING",
                severity = WebAuditSeverity.LOW,
                category = "Headers",
                impact = "Cross-origin isolation policies reduce unintended cross-origin interactions and resource embedding.",
                remediation = "Set an appropriate $header value for the site's compatibility requirements; validate embedded resources before enforcing COEP.",
            )
        }
        val disclosure = listOf("server", "x-powered-by", "x-aspnet-version", "x-generator", "via")
            .mapNotNull { key -> headers[key]?.firstOrNull()?.let { "$key: $it" } }
        checks += check(
            name = "Information Disclosure Headers",
            status = if (disclosure.isEmpty()) WebCheckStatus.PASS else WebCheckStatus.WARNING,
            value = disclosure.joinToString().ifBlank { "No common software-identifying headers observed" },
            severity = WebAuditSeverity.LOW,
            category = "Headers",
            impact = "Detailed server and framework banners provide unnecessary technology fingerprinting information.",
            remediation = "Remove or normalize Server, X-Powered-By, framework version, and proxy-identifying headers where practical.",
        )
        checks += check(
            name = "Redirect Chain",
            status = if (redirectChain.size <= 1) WebCheckStatus.PASS else WebCheckStatus.WARNING,
            value = redirectChain.joinToString(" → ").ifBlank { "No redirect" },
            severity = WebAuditSeverity.INFO,
            category = "Headers",
            impact = "Long redirect chains add latency and can complicate canonical URL and transport policy management.",
            remediation = "Prefer one canonical HTTPS redirect and avoid unnecessary multi-hop redirects.",
        )
        return checks
    }

    fun cookieChecks(cookies: List<CookieInspection>): List<WebAuditCheck> {
        if (cookies.isEmpty()) return listOf(check(
            name = "Set-Cookie",
            status = WebCheckStatus.PASS,
            value = "No Set-Cookie headers observed on the inspected response",
            severity = WebAuditSeverity.INFO,
            category = "Cookies",
            impact = "No cookies were set by the inspected response.",
            remediation = "No action required. Audit authenticated and application-specific routes separately when authorized.",
        ))
        return cookies.map { cookie ->
            check(
                name = "Cookie ${cookie.name}",
                status = if (cookie.issues.isEmpty()) WebCheckStatus.PASS else WebCheckStatus.WARNING,
                value = cookie.flags.joinToString().ifBlank { "No attributes detected" },
                severity = if (cookie.issues.any { it.contains("Secure") || it.contains("HttpOnly") }) WebAuditSeverity.MEDIUM else WebAuditSeverity.LOW,
                category = "Cookies",
                impact = "Cookie attributes help limit script access, transport exposure, and cross-site request behavior.",
                remediation = cookie.issues.joinToString().ifBlank { "Keep cookie attributes aligned with the application's authentication and cross-site requirements." } + ". Set Secure, HttpOnly, and an intentional SameSite policy; honor prefix requirements.",
            )
        }
    }

    fun reconChecks(securityTxt: String?, robotsPaths: List<String>, title: String?, generator: String?): List<WebAuditCheck> = listOf(
        check(
            name = "security.txt",
            status = if (securityTxt.isNullOrBlank()) WebCheckStatus.WARNING else WebCheckStatus.PASS,
            value = if (securityTxt.isNullOrBlank()) "Not found at /.well-known/security.txt" else "Found (${securityTxt.length} characters)",
            severity = WebAuditSeverity.LOW,
            category = "Passive Recon",
            impact = "security.txt provides a standard contact and disclosure-policy location for security researchers.",
            remediation = "Publish /.well-known/security.txt with a valid Contact and optional Policy, Expires, and Preferred-Languages fields.",
        ),
        check(
            name = "robots.txt Sensitive Disallow",
            status = if (robotsPaths.isEmpty()) WebCheckStatus.PASS else WebCheckStatus.WARNING,
            value = robotsPaths.joinToString().ifBlank { "No common sensitive-path keywords found" },
            severity = WebAuditSeverity.LOW,
            category = "Passive Recon",
            impact = "Robots.txt is public and is not access control; disallowed paths can disclose names of private or administrative areas.",
            remediation = "Do not rely on robots.txt to protect sensitive routes. Require authentication/authorization and remove sensitive path names where feasible.",
        ),
        check(
            name = "Page Title",
            status = if (title.isNullOrBlank()) WebCheckStatus.WARNING else WebCheckStatus.PASS,
            value = title ?: "Not detected in the bounded HTML sample",
            severity = WebAuditSeverity.INFO,
            category = "Passive Recon",
            impact = "The title is a basic page-identification and usability signal.",
            remediation = "Provide a concise, meaningful title for the primary page.",
        ),
        check(
            name = "Meta Generator",
            status = if (generator.isNullOrBlank()) WebCheckStatus.PASS else WebCheckStatus.WARNING,
            value = generator ?: "No meta generator value observed",
            severity = WebAuditSeverity.LOW,
            category = "Passive Recon",
            impact = "A generator meta tag can disclose CMS or framework details useful for technology fingerprinting.",
            remediation = "Remove the generator meta tag or avoid publishing detailed product/version information unless required.",
        ),
    )
}

internal fun check(
    name: String,
    status: WebCheckStatus = WebCheckStatus.PASS,
    value: String,
    severity: WebAuditSeverity,
    category: String = "Headers",
    impact: String,
    remediation: String,
    weight: Int = 0,
    scored: Boolean = true,
): WebAuditCheck = WebAuditCheck(name, status, value, severity, impact, remediation, weight, category, scored)

private fun notChecked(name: String, category: String, value: String, severityWeight: Int): WebAuditCheck =
    check(name, WebCheckStatus.NOT_CHECKED, value, WebAuditSeverity.INFO, category,
        "This passive audit module did not return enough data to evaluate the control.",
        "Retry when the target is reachable and the required public response is available.", severityWeight)

internal fun extractHtmlMetadata(html: String): Pair<String?, String?> {
    val title = Regex("(?is)<title[^>]*>(.*?)</title>").find(html)?.groupValues?.getOrNull(1)
        ?.replace(Regex("<[^>]+>"), "")?.replace(Regex("\\s+"), " ")?.trim()?.takeIf(String::isNotBlank)
    val generator = Regex("(?is)<meta\\s+[^>]*name\\s*=\\s*['\"]generator['\"][^>]*content\\s*=\\s*['\"]([^'\"]+)['\"][^>]*>")
        .find(html)?.groupValues?.getOrNull(1)?.trim()?.takeIf(String::isNotBlank)
        ?: Regex("(?is)<meta\\s+[^>]*content\\s*=\\s*['\"]([^'\"]+)['\"][^>]*name\\s*=\\s*['\"]generator['\"][^>]*>")
            .find(html)?.groupValues?.getOrNull(1)?.trim()?.takeIf(String::isNotBlank)
    return title to generator
}

internal fun findSensitiveRobotsDisallows(robots: String): List<String> {
    val sensitive = listOf("admin", "backup", "config", "private", "secret", "database", "db", "staging", "internal", "debug", ".env", "dump")
    return robots.lineSequence().map(String::trim)
        .filter { it.startsWith("Disallow:", true) }
        .map { it.substringAfter(':').trim() }
        .filter { path -> path.isNotBlank() && sensitive.any { path.contains(it, true) } }
        .distinct().take(50).toList()
}

private val passiveBaseClient: OkHttpClient = OkHttpClient.Builder()
    .connectTimeout(10, TimeUnit.SECONDS)
    .readTimeout(10, TimeUnit.SECONDS)
    .writeTimeout(10, TimeUnit.SECONDS)
    .callTimeout(10, TimeUnit.SECONDS)
    .followRedirects(false)
    .followSslRedirects(false)
    .build()

/** Executes a single bounded GET with DNS pinned to addresses already screened by the SSRF guard. */
internal suspend fun fetchPassive(
    url: HttpUrl,
    labMode: Boolean,
    bodyLimit: Int = 256 * 1024,
): PassiveHttpSnapshot {
    var current = url
    val redirectChain = mutableListOf<String>()
    var redirects = 0
    while (true) {
        require(current.scheme == "https" && current.port == 443) { "SSRF guard permits HTTPS requests only on port 443." }
        val addresses = WebAuditSsrFGuard.resolve(current.host, labMode)
        // OkHttp 4.x: Dns is a plain Kotlin interface, so a lambda constructor does not compile.
        val dns = object : Dns {
            override fun lookup(hostname: String): List<InetAddress> {
                if (!hostname.equals(current.host, true)) throw IOException("SSRF guard blocked an unexpected DNS lookup.")
                return addresses
            }
        }
        // newBuilder() keeps the shared dispatcher and connection pool; only the pinned DNS differs
        // per hop, and a different Dns instance never matches a pooled connection of another hop.
        val client = passiveBaseClient.newBuilder().dns(dns).build()
        val request = Request.Builder().url(current)
            .header("User-Agent", "FP-ERROR404-WebAudit/2.0")
            .header("Accept", "text/html,text/plain,application/json;q=0.8,*/*;q=0.5")
            .header("Range", "bytes=0-${bodyLimit - 1}")
            .get().build()
        val snapshot = WebAuditRequestGate.run { client.newCall(request).awaitSnapshot(bodyLimit) }
        val location = snapshot.headers["location"]?.firstOrNull()
        if (snapshot.statusCode !in 300..399 || location.isNullOrBlank()) {
            return PassiveHttpSnapshot(current, snapshot.statusCode, snapshot.headers, snapshot.body, redirectChain.toList())
        }
        if (redirects >= MAX_REDIRECTS) {
            redirectChain += "Redirect limit reached (max $MAX_REDIRECTS)"
            return PassiveHttpSnapshot(current, snapshot.statusCode, snapshot.headers, snapshot.body, redirectChain.toList())
        }
        val next = current.resolve(location)
            ?: throw IOException("Server returned an invalid redirect Location.")
        require(next.username.isEmpty() && next.password.isEmpty()) { "SSRF guard blocked redirects containing credentials." }
        redirectChain += "${current.host} → ${next.host} (${snapshot.statusCode})"
        if (next.scheme != "https") {
            redirectChain += "Insecure HTTP redirect blocked"
            return PassiveHttpSnapshot(current, snapshot.statusCode, snapshot.headers, snapshot.body, redirectChain.toList())
        }
        require(next.port == 443) { "SSRF guard permits HTTPS redirects only on port 443." }
        current = next
        redirects++
    }
}

private data class BodySnapshot(
    val statusCode: Int,
    val headers: Map<String, List<String>>,
    val body: String,
)

private suspend fun Call.awaitSnapshot(bodyLimit: Int): BodySnapshot = suspendCancellableCoroutine { continuation ->
    continuation.invokeOnCancellation { cancel() }
    enqueue(object : Callback {
        override fun onFailure(call: Call, e: IOException) {
            if (continuation.isActive) continuation.resumeWithException(e)
        }
        override fun onResponse(call: Call, response: Response) {
            val outcome = runCatching {
                response.use { result ->
                    val headers = result.headers.names().associate { it.lowercase(Locale.US) to result.headers.values(it) }
                    val output = ByteArrayOutputStream()
                    val input = result.body?.byteStream()
                    if (input != null) {
                        val buffer = ByteArray(8192)
                        var remaining = bodyLimit
                        while (remaining > 0) {
                            val read = input.read(buffer, 0, minOf(buffer.size, remaining))
                            if (read <= 0) break
                            output.write(buffer, 0, read)
                            remaining -= read
                        }
                    }
                    BodySnapshot(result.code, headers, output.toString(Charsets.UTF_8.name()))
                }
            }
            if (!continuation.isActive) return
            outcome.fold(
                onSuccess = { continuation.resume(it) },
                onFailure = { continuation.resumeWithException(it) },
            )
        }
    })
}

private const val MAX_REDIRECTS = 5
