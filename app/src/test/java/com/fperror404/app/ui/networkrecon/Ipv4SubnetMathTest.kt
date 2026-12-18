package com.fperror404.app.ui.networkrecon

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class Ipv4SubnetMathTest {
    @Test
    fun slash24ExcludesNetworkAndBroadcastAddresses() {
        val hosts = Ipv4SubnetMath.usableHostAddresses("192.168.1.50", 24)

        assertEquals(254, hosts.size)
        assertTrue("192.168.1.0" !in hosts)
        assertTrue("192.168.1.255" !in hosts)
        assertTrue("192.168.1.1" in hosts)
        assertTrue("192.168.1.254" in hosts)
    }

    @Test
    fun slash25CoversOnlyHalfOfASlash24() {
        // A device at 192.168.1.50/25 is in the 192.168.1.0–127 half, not the full /24.
        val hosts = Ipv4SubnetMath.usableHostAddresses("192.168.1.50", 25)

        assertEquals(126, hosts.size)
        assertTrue(hosts.all { it.startsWith("192.168.1.") })
        assertTrue("192.168.1.1" in hosts)
        assertTrue("192.168.1.126" in hosts)
        assertTrue("192.168.1.127" !in hosts) // broadcast for this half
        assertTrue("192.168.1.128" !in hosts) // belongs to the OTHER /25 half
    }

    @Test
    fun slash23SpansTwoOctets() {
        val hosts = Ipv4SubnetMath.usableHostAddresses("10.0.0.10", 23)

        assertEquals(510, hosts.size)
        assertTrue("10.0.1.254" in hosts) // the /23 extends into the second /24
        assertTrue("10.0.0.0" !in hosts)
        assertTrue("10.0.1.255" !in hosts)
    }

    @Test
    fun slash31HasNoNetworkOrBroadcastAddressToExclude() {
        val hosts = Ipv4SubnetMath.usableHostAddresses("10.0.0.0", 31)
        assertEquals(listOf("10.0.0.0"), hosts)
    }

    @Test
    fun slash32IsASingleAddress() {
        val hosts = Ipv4SubnetMath.usableHostAddresses("10.111.222.1", 32)
        assertEquals(listOf("10.111.222.1"), hosts)
    }

    @Test
    fun toIntAndToDottedQuadRoundTrip() {
        val address = "203.0.113.77"
        assertEquals(address, Ipv4SubnetMath.toDottedQuad(Ipv4SubnetMath.toInt(address)))
    }

    @Test
    fun handlesTheHighBitWithoutSignOverflow() {
        // 255.x.x.x has the sign bit set when stored as a signed Int; this must not go negative
        // or wrap incorrectly through the mask arithmetic.
        val hosts = Ipv4SubnetMath.usableHostAddresses("255.255.255.10", 24)
        assertEquals(254, hosts.size)
        assertTrue("255.255.255.1" in hosts)
        assertTrue("255.255.255.254" in hosts)
    }
}
