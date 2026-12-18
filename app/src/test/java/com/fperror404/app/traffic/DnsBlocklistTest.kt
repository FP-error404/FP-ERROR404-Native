package com.fperror404.app.traffic

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DnsBlocklistTest {
    @Test
    fun exactMatchIsBlocked() {
        val blocklist = DnsBlocklist(setOf("doubleclick.net"))
        assertTrue(blocklist.isBlocked("doubleclick.net"))
    }

    @Test
    fun subdomainOfABlockedDomainIsBlocked() {
        val blocklist = DnsBlocklist(setOf("doubleclick.net"))
        assertTrue(blocklist.isBlocked("ad.g.doubleclick.net"))
    }

    @Test
    fun unrelatedDomainIsNotBlocked() {
        val blocklist = DnsBlocklist(setOf("doubleclick.net"))
        assertFalse(blocklist.isBlocked("example.com"))
    }

    @Test
    fun matchingIsCaseInsensitiveAndIgnoresTrailingDot() {
        val blocklist = DnsBlocklist(setOf("doubleclick.net"))
        assertTrue(blocklist.isBlocked("DoubleClick.NET."))
    }

    @Test
    fun aDomainThatMerelyEndsWithTheSameLettersIsNotBlocked() {
        // "notdoubleclick.net" must not match "doubleclick.net" — subdomain matching is by label,
        // not by string suffix.
        val blocklist = DnsBlocklist(setOf("doubleclick.net"))
        assertFalse(blocklist.isBlocked("notdoubleclick.net"))
    }

    @Test
    fun addAndRemoveDomainChangeFutureDecisions() {
        val blocklist = DnsBlocklist(emptySet())
        assertFalse(blocklist.isBlocked("tracker.example"))

        blocklist.addDomain("tracker.example")
        assertTrue(blocklist.isBlocked("tracker.example"))

        blocklist.removeDomain("tracker.example")
        assertFalse(blocklist.isBlocked("tracker.example"))
    }
}
