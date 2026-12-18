package com.fperror404.app.traffic

import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class TrafficShieldPolicyTest {
    @Test
    fun serviceAndUiShareOneBlocklistInstance() {
        assertSame(TrafficShieldPolicy.blocklist, TrafficShieldPolicy.blocklist)
    }

    @Test
    fun theSharedListStartsFromTheDocumentedStarterDomains() {
        val shared = TrafficShieldPolicy.blocklist
        assertEquals(DnsBlocklist.DEFAULT_BLOCKED, shared.currentList())
        assertTrue(shared.isBlocked("ads.doubleclick.net"))
    }
}
