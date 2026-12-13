package com.fperror404.app.prank

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class LocalNetworkSelectorTest {
    private fun candidate(name: String, address: String, source: LocalAddressSource) =
        LocalIpv4Candidate(name, address, source)

    @Test
    fun activeWifiNetworkBeatsEveryOtherCandidate() {
        val active = candidate("wlan1", "192.168.1.20", LocalAddressSource.ACTIVE_WIFI_NETWORK)

        val selected = LocalNetworkSelector.select(
            listOf(
                candidate("wlan0", "10.0.0.5", LocalAddressSource.WIFI_NETWORK),
                candidate("ap0", "192.168.43.1", LocalAddressSource.HOTSPOT_INTERFACE),
                active,
            ),
        )

        assertEquals(active, selected)
    }

    @Test
    fun resultDoesNotDependOnEnumerationOrder() {
        val a = candidate("wlan0", "10.0.0.5", LocalAddressSource.WIFI_NETWORK)
        val b = candidate("wlan1", "10.0.0.6", LocalAddressSource.WIFI_NETWORK)

        assertEquals(a, LocalNetworkSelector.select(listOf(a, b)))
        assertEquals(a, LocalNetworkSelector.select(listOf(b, a)))
    }

    @Test
    fun hotspotInterfaceIsUsedOnlyWhenNoWifiNetworkExists() {
        val hotspot = candidate("swlan0", "192.168.43.1", LocalAddressSource.HOTSPOT_INTERFACE)

        assertEquals(hotspot, LocalNetworkSelector.select(listOf(hotspot)))
    }

    @Test
    fun nonPrivateAndMobileDataAddressesAreIgnored() {
        val selected = LocalNetworkSelector.select(
            listOf(
                candidate("wlan0", "8.8.8.8", LocalAddressSource.ACTIVE_WIFI_NETWORK),
                candidate("rmnet_data0", "10.20.30.40", LocalAddressSource.HOTSPOT_INTERFACE),
                candidate("lo", "127.0.0.1", LocalAddressSource.HOTSPOT_INTERFACE),
            ),
        )

        assertNull(selected)
    }

    @Test
    fun emptyListHasNoSelection() {
        assertNull(LocalNetworkSelector.select(emptyList()))
    }
}
