package com.fperror404.app.prank

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class M13RemoteClientTest {
    @Test
    fun acceptsOnlyPrivateIpv4Addresses() {
        assertTrue(M13RemoteClient.isPrivateIpv4("192.168.1.12"))
        assertTrue(M13RemoteClient.isPrivateIpv4("10.0.0.8"))
        assertTrue(M13RemoteClient.isPrivateIpv4("172.16.0.5"))
        assertTrue(M13RemoteClient.isPrivateIpv4("172.31.255.254"))
    }

    @Test
    fun rejectsPublicLoopbackAndMalformedAddresses() {
        assertFalse(M13RemoteClient.isPrivateIpv4("8.8.8.8"))
        assertFalse(M13RemoteClient.isPrivateIpv4("127.0.0.1"))
        assertFalse(M13RemoteClient.isPrivateIpv4("172.32.0.1"))
        assertFalse(M13RemoteClient.isPrivateIpv4("192.168.1.999"))
        assertFalse(M13RemoteClient.isPrivateIpv4("192.168.001.1"))
        assertFalse(M13RemoteClient.isPrivateIpv4("example.com"))
    }
}
