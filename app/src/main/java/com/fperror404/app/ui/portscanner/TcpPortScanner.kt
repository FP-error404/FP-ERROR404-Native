package com.fperror404.app.ui.portscanner

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.CancellableContinuation
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.isActive
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import java.io.IOException
import java.net.ConnectException
import java.net.IDN
import java.net.Inet4Address
import java.net.Inet6Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.NoRouteToHostException
import java.net.Socket
import java.net.SocketTimeoutException
import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.Callable
import java.util.concurrent.CancellationException
import java.util.concurrent.ExecutionException
import java.util.concurrent.FutureTask
import java.util.concurrent.RejectedExecutionException
import java.util.concurrent.ThreadFactory
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

data class PortDefinition(
    val port: Int,
    val service: String,
)

enum class PortState {
    OPEN,
    CLOSED,
    NO_RESPONSE,
    UNREACHABLE,
}

data class PortScanResult(
    val definition: PortDefinition,
    val state: PortState,
)

/** Results for one concrete IP address the target name resolved to. */
data class AddressScanReport(
    val address: String,
    val results: List<PortScanResult>,
)

data class PortScanReport(
    val target: String,
    val addresses: List<AddressScanReport>,
    /** Number of resolved addresses that were not scanned because of the per-scan cap. */
    val skippedAddressCount: Int = 0,
)

/** The scan ran out of its DNS-specific or overall time budget. */
class PortScanTimeoutException(message: String) : IOException(message)

/** Blocking name resolution, injectable so tests never touch real DNS. */
internal fun interface HostResolver {
    fun resolve(host: String): List<InetAddress>
}

/**
 * A hard-bounded pool for blocking DNS calls. InetAddress.getAllByName() is not reliably
 * interruptible on every Android resolver implementation, so cancellation alone is not a
 * resource bound. Two workers and a finite queue cap abandoned work even when native DNS stalls.
 */
private object BoundedDnsExecutor {
    private const val DNS_WORKER_COUNT = 2
    private const val DNS_QUEUE_CAPACITY = 8

    val executor = ThreadPoolExecutor(
        DNS_WORKER_COUNT,
        DNS_WORKER_COUNT,
        0L,
        TimeUnit.MILLISECONDS,
        ArrayBlockingQueue(DNS_QUEUE_CAPACITY),
        ThreadFactory { runnable ->
            Thread(runnable, "FP-ERROR404-DNS").apply { isDaemon = true }
        },
        ThreadPoolExecutor.AbortPolicy(),
    )
}

private fun <T> CancellableContinuation<T>.resumeSafely(value: T) {
    if (!isActive) return
    try {
        resume(value)
    } catch (_: IllegalStateException) {
        // Cancellation may win between isActive and resume; there is no result consumer anymore.
    }
}

private fun <T> CancellableContinuation<T>.resumeExceptionSafely(error: Throwable) {
    if (!isActive) return
    try {
        resumeWithException(error)
    } catch (_: IllegalStateException) {
        // Cancellation may win between isActive and resumeWithException.
    }
}

/**
 * Performs fixed TCP connect checks against a bounded set of addresses resolved for a target.
 * The complete timeout starts before normalization/DNS and covers every socket check. No payload
 * is sent. DNS work is executed by a process-wide pool with a strict worker and queue limit.
 */
internal class TcpPortScanner(
    private val connectTimeoutMillis: Int = DEFAULT_CONNECT_TIMEOUT_MILLIS,
    private val dnsTimeoutMillis: Long = DEFAULT_DNS_TIMEOUT_MILLIS,
    private val totalTimeoutMillis: Long = DEFAULT_TOTAL_TIMEOUT_MILLIS,
    private val ports: List<PortDefinition> = STANDARD_PORTS,
    private val resolver: HostResolver = HostResolver { host -> InetAddress.getAllByName(host).toList() },
) {
    init {
        require(connectTimeoutMillis > 0) { "Connect timeout must be positive." }
        require(dnsTimeoutMillis > 0L) { "DNS timeout must be positive." }
        require(totalTimeoutMillis > 0L) { "Total timeout must be positive." }
        require(ports.isNotEmpty()) { "At least one port must be configured." }
        require(ports.all { it.port in 1..65_535 }) { "Port definitions must be valid TCP ports." }
    }

    suspend fun scan(rawTarget: String): PortScanReport = try {
        withTimeout(totalTimeoutMillis) {
            withContext(Dispatchers.IO) {
                val target = normalizeTarget(rawTarget)
                val allAddresses = resolveAll(target)
                val addresses = allAddresses.take(MAX_ADDRESSES)
                val reports = coroutineScope {
                    addresses.map { address ->
                        async(Dispatchers.IO) {
                            val results = ports.map { definition ->
                                async(Dispatchers.IO) { probe(address, definition) }
                            }.awaitAll().sortedBy { it.definition.port }
                            AddressScanReport(address.hostAddress.orEmpty(), results)
                        }
                    }.awaitAll()
                }

                PortScanReport(
                    target = target,
                    addresses = reports,
                    skippedAddressCount = allAddresses.size - addresses.size,
                )
            }
        }
    } catch (timeout: TimeoutCancellationException) {
        // Do not convert a caller/ViewModel cancellation into a scanner timeout.
        currentCoroutineContext().ensureActive()
        throw PortScanTimeoutException(
            "The complete scan (DNS and TCP checks) did not finish within ${totalTimeoutMillis / 1000.0} seconds.",
        )
    }

    private suspend fun resolveAll(host: String): List<InetAddress> {
        val resolved = try {
            withTimeout(dnsTimeoutMillis) { resolveBlocking(host) }
        } catch (timeout: TimeoutCancellationException) {
            // Distinguish the DNS-specific budget from cancellation by the outer total timeout.
            currentCoroutineContext().ensureActive()
            throw PortScanTimeoutException(
                "DNS lookup for $host did not finish within ${dnsTimeoutMillis / 1000.0} seconds.",
            )
        }

        val unique = resolved
            .distinctBy { it.hostAddress }
            // IPv4 first so the common case is listed first; order is otherwise stable.
            .sortedBy { if (it is Inet4Address) 0 else 1 }
        if (unique.isEmpty()) throw IOException("The target did not resolve to an IP address.")
        return unique
    }

    /** Awaits blocking DNS without allocating an unbounded IO coroutine for each abandoned call. */
    private suspend fun resolveBlocking(host: String): List<InetAddress> =
        suspendCancellableCoroutine { continuation ->
            val task = object : FutureTask<List<InetAddress>>(Callable { resolver.resolve(host) }) {
                override fun done() {
                    try {
                        continuation.resumeSafely(get())
                    } catch (_: CancellationException) {
                        // The awaiting coroutine already cancelled this FutureTask.
                    } catch (error: ExecutionException) {
                        continuation.resumeExceptionSafely(error.cause ?: error)
                    } catch (error: InterruptedException) {
                        Thread.currentThread().interrupt()
                        continuation.resumeExceptionSafely(error)
                    } catch (error: Exception) {
                        continuation.resumeExceptionSafely(error)
                    }
                }
            }

            continuation.invokeOnCancellation {
                task.cancel(true)
                // Remove a not-yet-started task so repeated timeouts cannot fill the bounded queue.
                BoundedDnsExecutor.executor.remove(task)
            }

            try {
                BoundedDnsExecutor.executor.execute(task)
            } catch (rejected: RejectedExecutionException) {
                continuation.resumeExceptionSafely(
                    IOException("DNS resolver is busy. Wait for an active lookup to finish and retry.", rejected),
                )
            }
        }

    private fun probe(
        address: InetAddress,
        definition: PortDefinition,
    ): PortScanResult {
        val state = try {
            Socket().use { socket ->
                socket.connect(
                    InetSocketAddress(address, definition.port),
                    connectTimeoutMillis,
                )
            }
            PortState.OPEN
        } catch (_: SocketTimeoutException) {
            PortState.NO_RESPONSE
        } catch (_: ConnectException) {
            PortState.CLOSED
        } catch (_: NoRouteToHostException) {
            PortState.UNREACHABLE
        } catch (_: IOException) {
            PortState.UNREACHABLE
        }
        return PortScanResult(definition, state)
    }

    private fun normalizeTarget(rawTarget: String): String {
        val candidate = rawTarget.trim().removeSurrounding("[", "]")
        require(candidate.isNotEmpty()) { "Enter an IP address or domain." }
        require(candidate.length <= MAX_TARGET_LENGTH) { "The target is too long." }
        require(candidate.none { it.isWhitespace() || it == '/' || it == '\\' || it == '@' }) {
            "Enter only an IP address or domain, without a URL or path."
        }
        require(!candidate.contains("://") && !candidate.contains('#') && !candidate.contains('?')) {
            "Enter a host only, not a URL."
        }

        if (candidate.contains(':')) {
            val parsed = try {
                InetAddress.getByName(candidate)
            } catch (_: IOException) {
                null
            }
            require(parsed is Inet6Address) { "Enter a valid IPv6 address." }
            return candidate
        }

        val asciiHost = try {
            IDN.toASCII(candidate.trimEnd('.'))
        } catch (_: IllegalArgumentException) {
            ""
        }
        require(asciiHost.length in 1..MAX_TARGET_LENGTH && DOMAIN_PATTERN.matches(asciiHost)) {
            "Enter a valid IPv4 address or domain name."
        }
        return asciiHost
    }

    private companion object {
        const val DEFAULT_CONNECT_TIMEOUT_MILLIS = 1_500
        const val DEFAULT_DNS_TIMEOUT_MILLIS = 5_000L
        const val DEFAULT_TOTAL_TIMEOUT_MILLIS = 20_000L
        const val MAX_ADDRESSES = 4
        const val MAX_TARGET_LENGTH = 253
        val DOMAIN_PATTERN = Regex(
            "(?i)^(?=.{1,253}$)[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?(?:\\.[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?)*$",
        )
        val STANDARD_PORTS = listOf(
            PortDefinition(port = 21, service = "FTP"),
            PortDefinition(port = 22, service = "SSH"),
            PortDefinition(port = 80, service = "HTTP"),
            PortDefinition(port = 443, service = "HTTPS"),
            PortDefinition(port = 8080, service = "HTTP ALT"),
        )
    }
}
