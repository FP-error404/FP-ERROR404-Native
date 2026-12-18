package com.fperror404.app.ui.portscanner

import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.InetAddress
import java.net.ServerSocket
import java.net.UnknownHostException
import java.util.concurrent.atomic.AtomicInteger

class TcpPortScannerTest {
    private val loopback = InetAddress.getByAddress(byteArrayOf(127, 0, 0, 1))
    private val otherLoopback = InetAddress.getByAddress(byteArrayOf(127, 0, 0, 2))

    @Test
    fun everyResolvedAddressIsScannedAndReportedSeparately() = runBlocking {
        ServerSocket(0, 5, loopback).use { server ->
            val ports = listOf(PortDefinition(server.localPort, "TEST"))
            // The first address does not listen on the port; the second one does.
            val scanner = TcpPortScanner(
                connectTimeoutMillis = 500,
                ports = ports,
                resolver = HostResolver { listOf(otherLoopback, loopback) },
            )

            val report = scanner.scan("example.test")

            assertEquals(2, report.addresses.size)
            val byAddress = report.addresses.associateBy { it.address }
            assertEquals(PortState.OPEN, byAddress.getValue("127.0.0.1").results.single().state)
            assertNotEquals(PortState.OPEN, byAddress.getValue("127.0.0.2").results.single().state)
        }
    }

    @Test
    fun duplicateAddressesAreScannedOnce() = runBlocking {
        val scanner = TcpPortScanner(
            connectTimeoutMillis = 200,
            ports = listOf(PortDefinition(1, "X")),
            resolver = HostResolver { listOf(loopback, loopback) },
        )

        assertEquals(1, scanner.scan("example.test").addresses.size)
    }

    @Test
    fun addressCountIsCappedAndTheRemainderIsReported() = runBlocking {
        val many = (1..6).map { InetAddress.getByAddress(byteArrayOf(127, 0, 0, it.toByte())) }
        val scanner = TcpPortScanner(
            connectTimeoutMillis = 200,
            ports = listOf(PortDefinition(1, "X")),
            resolver = HostResolver { many },
        )

        val report = scanner.scan("example.test")

        assertEquals(4, report.addresses.size)
        assertEquals(2, report.skippedAddressCount)
    }

    @Test
    fun dnsFailureIsReportedAsUnknownHostNotAsClosedPorts() {
        val scanner = TcpPortScanner(
            resolver = HostResolver { throw UnknownHostException("nope") },
        )

        assertThrows(UnknownHostException::class.java) { runBlocking { scanner.scan("missing.example") } }
    }

    @Test
    fun stuckDnsLookupTimesOutInsteadOfHangingTheScan() {
        val scanner = TcpPortScanner(
            dnsTimeoutMillis = 150,
            resolver = HostResolver {
                Thread.sleep(3_000)
                listOf(loopback)
            },
        )

        val started = System.nanoTime()
        val error = assertThrows(PortScanTimeoutException::class.java) {
            runBlocking { scanner.scan("slow.example") }
        }

        assertTrue(error.message.orEmpty().contains("DNS"))
        assertTrue("returned too late", (System.nanoTime() - started) / 1_000_000 < 2_000)
    }


    @Test
    fun totalTimeoutIncludesDnsResolution() {
        val scanner = TcpPortScanner(
            dnsTimeoutMillis = 3_000,
            totalTimeoutMillis = 150,
            resolver = HostResolver {
                Thread.sleep(2_000)
                listOf(loopback)
            },
        )

        val started = System.nanoTime()
        val error = assertThrows(PortScanTimeoutException::class.java) {
            runBlocking { scanner.scan("slow-total.example") }
        }

        assertTrue(error.message.orEmpty().contains("complete scan"))
        assertTrue("total timeout did not include DNS", (System.nanoTime() - started) / 1_000_000 < 1_500)
    }

    @Test
    fun abandonedDnsLookupsNeverExceedTheFixedWorkerLimit() = runBlocking {
        val active = AtomicInteger()
        val peak = AtomicInteger()
        val scanner = TcpPortScanner(
            dnsTimeoutMillis = 50,
            totalTimeoutMillis = 500,
            ports = listOf(PortDefinition(1, "TEST")),
            resolver = HostResolver {
                val now = active.incrementAndGet()
                peak.updateAndGet { previous -> maxOf(previous, now) }
                try {
                    Thread.sleep(1_000)
                    listOf(loopback)
                } finally {
                    active.decrementAndGet()
                }
            },
        )

        (1..12).map { index ->
            async { runCatching { scanner.scan("bounded-$index.example") } }
        }.awaitAll()

        assertTrue("DNS worker count exceeded the hard limit: ${peak.get()}", peak.get() <= 2)
    }

    @Test
    fun invalidTargetsAreRejectedBeforeAnyLookup() {
        var lookups = 0
        val scanner = TcpPortScanner(resolver = HostResolver { lookups++; listOf(loopback) })

        listOf("", "http://example.com", "exa mple.com", "example.com/path").forEach { input ->
            assertThrows(IllegalArgumentException::class.java) { runBlocking { scanner.scan(input) } }
        }
        assertEquals(0, lookups)
    }
}
