# Patch notes — M14–M18 stability fixes

A follow-up review of the previous patch (`PATCH-NOTES-M14-M18-NEW-MODULES.md`) found four real
bugs. No new features were added; this patch is fixes only, per the explicit ask that came with it.

## 1. M17 Traffic Shield — routing scope and honesty

**Bug:** `Builder.addRoute` was called with the DNS server's `/32` address, which routes *all*
traffic to that IP through the tunnel — not just UDP/53. Anything else to that same IP (DoH/DoT,
or any other service sharing the IP) was silently read into the tunnel and then dropped, instead
of failing cleanly or passing through. Separately, the in-app text claimed "nothing ever leaves
this device", which is simply false for an *allowed* DNS query — it has to reach the real resolver
to work at all.

**Fix:**
- Android's `VpnService` has no port-level routing — once an IP is routed into the tunnel, every
  protocol to it arrives there. `TrafficShieldVpnService`'s loop now dispatches by what actually
  shows up: UDP/53 is handled as DNS (unchanged logic); any other UDP is relayed transparently with
  no inspection (`IpPacketInspector`); a new TCP connection (SYN) gets an immediate RST
  (`TcpResetBuilder`) so it fails fast instead of hanging. A full TCP proxy was deliberately not
  attempted — correctly tracking TCP state (windows, retransmission, ordering) is a much larger,
  much harder to verify by hand undertaking, and a half-working one would be worse than a clean,
  fast refusal.
- Fixed the UI copy: it now says a blocked query's bytes never leave the device, and an allowed one
  is still sent to the normal DNS server exactly as before.
- Added to the in-app EXPERIMENTAL notice and the README: DoH/DoT over TCP to the same IP will not
  work while this runs.

## 2. M15 APK Intelligence — minSdk 26 crash

**Bug:** `listInstalledApps` and `analyze` called the `PackageManager.ApplicationInfoFlags` /
`PackageInfoFlags` overloads of `getInstalledApplications` / `getPackageInfo`. Those overloads were
added in API 33; minSdk here is 26, so this would throw on every device running API 26–32.

**Fix:** both calls are now gated on `Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU`, with
an explicit fallback to the pre-33 int-flag overloads (`@Suppress("DEPRECATION")`: deprecated, not
removed — exactly what has to keep running on 26–32).

## 3. M14 Network Recon — subnet detection

**Bug:** the scan range was hardcoded to the first three octets of the device's IP plus `.1`–`.254`
— a /24 assumption. On a smaller real subnet (e.g. /25) this touches addresses outside the actual
local broadcast domain, which undermines the "only your own local network" scope the feature is
built on; on a larger one it silently misses most of the network. Separately, the network was
picked via `ConnectivityManager.activeNetwork` with no transport check, so a running VPN —
including this app's own Traffic Shield — could become "the network", and Recon would compute a
scan range from the VPN's single-address tunnel instead of the real Wi-Fi/Ethernet subnet.

**Fix:**
- `Ipv4SubnetMath` (new, pure, unit-tested) computes the real usable host range from the
  interface's actual `LinkAddress.prefixLength`, excluding the network and broadcast addresses.
- The network is now chosen by explicitly checking `NetworkCapabilities` for Wi-Fi/Ethernet
  transport and explicitly excluding `TRANSPORT_VPN`, rather than trusting whichever network is
  "active".
- A subnet above 512 usable hosts is scanned only up to that cap, and the report says so
  (`truncated`); a subnet smaller than a /20 is rejected outright as "too large to scan safely"
  were the math somehow still off, and the private-range (RFC 1918) check still applies.

## 4. M18 Vulnerability Report — per-asset aggregation, APK Intelligence not wired in

**Bug:** every scan run was scored and shown on its own. Scanning the same IP from both Port
Scanner and Network Recon produced two disconnected report entries instead of one combined picture
of that asset. Separately, APK Intelligence (M15) was never wired to `ScanFindingFactory` at all,
so its findings never reached the risk engine, despite the previous patch's README claiming
broader coverage than the code actually provided.

**Fix:**
- `ScanFindingFactory.saveApkIntelligenceFindings` turns a granted dangerous permission or an
  unguarded exported component into a `Finding`, the same shape every other module already uses.
  `ApkIntelligenceViewModel` now saves these best-effort after a successful analysis.
- `AssetRiskAggregator` (new) groups every historical `ScanRun` by `assetId`, pulls every finding
  from every one of that asset's scans regardless of which module wrote it, de-duplicates by
  (category, title) — keeping only the most recently detected instance of each so re-scanning the
  same issue does not inflate the score — and recomputes one `RiskAssessment` over that set. This
  is read-only/derived: nothing new is persisted, it is recomputed from what was already saved.
  `VulnerabilityReportViewModel`/`Screen` now show one entry per asset, with a scan count.
- Corrected the README/UI copy: IP Intelligence enriches an asset's metadata but does not produce
  findings, so it was never really "feeding" M18 — that line was inaccurate in the previous patch
  and has been fixed rather than force-fitting a contrived finding out of geolocation data.
- Added `AssetType.APPLICATION` (additive: the `type` column is a plain string, so this needed no
  schema version bump) so an installed app can be a first-class scored asset.

## Verification status

Unit tests were added for every new/changed pure-logic piece: `Ipv4SubnetMathTest`,
`IpPacketInspectorTest`, `TcpResetBuilderTest`, `AssetRiskAggregatorTest`, plus new cases in
`ScanFindingFactoryTest`. As before, no Gradle build, instrumentation test, or on-device run was
possible in the environment that produced this patch. `TrafficShieldVpnService`'s tun I/O loop
specifically still has not been exercised on a device — test it there before trusting it, same
caveat as the previous patch.
