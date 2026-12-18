package com.fperror404.app.traffic

/**
 * Decides which DNS lookups to block. A domain is blocked if it exactly matches an entry, or is a
 * subdomain of one ("ads.example.com" blocked ⇒ "x.ads.example.com" is blocked too).
 *
 * The starter list below names only well-known, publicly documented ad/tracking domains (the same
 * kind of list shipped by many open-source DNS blockers); it blocks nothing security-sensitive and
 * is meant as a small, honest starting point, not a maintained threat-intel feed.
 */
class DnsBlocklist(
    initialBlocked: Set<String> = DEFAULT_BLOCKED,
) {
    @Volatile
    private var blocked: Set<String> = initialBlocked.map(::normalize).toSet()

    fun isBlocked(domain: String): Boolean {
        val normalized = normalize(domain)
        if (normalized.isEmpty()) return false
        if (normalized in blocked) return true
        var suffix = normalized
        while (true) {
            val dotIndex = suffix.indexOf('.')
            if (dotIndex < 0) return false
            suffix = suffix.substring(dotIndex + 1)
            if (suffix in blocked) return true
        }
    }

    fun addDomain(domain: String) {
        blocked = blocked + normalize(domain)
    }

    fun removeDomain(domain: String) {
        blocked = blocked - normalize(domain)
    }

    fun currentList(): Set<String> = blocked

    private fun normalize(domain: String): String =
        domain.trim().trimEnd('.').lowercase()

    companion object {
        val DEFAULT_BLOCKED: Set<String> = setOf(
            "doubleclick.net",
            "googlesyndication.com",
            "googleadservices.com",
            "adnxs.com",
            "adsrvr.org",
            "scorecardresearch.com",
            "moatads.com",
            "advertising.com",
        )
    }
}
