package com.fperror404.app.traffic

/**
 * The one DNS blocklist of this process. [TrafficShieldVpnService] enforces it and the UI shows it,
 * so the two can never disagree (they used to hold separate copies).
 *
 * It is in memory and starts from [DnsBlocklist.DEFAULT_BLOCKED]. Letting the user edit it needs
 * persistence and domain validation first; add those here, not in the screen, so the service keeps
 * reading the same list.
 */
object TrafficShieldPolicy {
    val blocklist: DnsBlocklist = DnsBlocklist()
}
