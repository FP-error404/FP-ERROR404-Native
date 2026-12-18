> STATUS: PENDING / NOT MERGED. The supplied ZIP contains this note and a test, but not the `SavedScanHistory.kt` production class or the stated `NetworkReconScreen`, `NetworkReconRoute`, and `NetworkReconViewModel` implementation changes. The current project therefore does not contain the described G2 History UI. Do not treat the bullets below as implemented behavior. The orphaned `SavedScanHistoryTest.kt` was excluded from source sets so it cannot break test compilation.

# Stage G2 — internal mini-app layout: Network Recon (M14)

Same pattern as G1 (shared `ToolTabBar`, `ToolStatusStrip`, `ToolEmptyState`), no new dependency.

## M14 Network Recon
- Tabs: **Scan · Hosts · History**.
- **Scan**: description, scan button, radar whose ring and centre text follow the scanner's real
  progress callback (unchanged), "Probed x / y", limitations text, errors, and a "last scan" shortcut.
- **Hosts** (one lazy list, was already lazy since stage E):
  - summary card: hosts found, hosts with an open port, probed `scanned/total`, subnet CIDR;
  - the existing PARTIAL (timed out) and "window around this device" notices;
  - filter chips **All / With open ports** (useful on a /20 with hundreds of hosts);
  - host card: open ports as before; tap for "Refused (verified closed)" ports and a short note that an open
    port proves reachability only, and that a probed port in neither list gave no answer.
- **History** (new): saved Network Recon results, one entry per host per scan: IP, time, open ports, the ports
  the run actually determined (open + refused), partial flag, risk level and score. It is collected only while
  this tab is open, so saved scans are not reloaded in the background during a scan.
- A host is stored only when it has an open port or already had findings (existing M18 rule), so a quiet host that
  was never flagged is not listed. The empty state says so.
- Opens Hosts once when a running scan finishes with a report. Rotating or re-entering never forces a tab.
- Status strip: Ready / Scanning (probed x/y) / Result or Partial result (hosts, subnet) / Error.
- Tab bodies use `SaveableStateProvider`, so scroll position and the filter survive tab switches.
- The in-body "Network Recon / M14…" heading was removed; the shell toolbar already shows it.

## Shared: `ui/common/SavedScanHistory.kt` (new)
Generic version of the G1 history mapper: `SavedScanHistory.from(bundles, sourceId, limit)` plus
`SavedScanEntry` and `SavedScanHistoryUiState`. Window 300 recent scans, cap 100 entries (a recon scan can save
dozens of hosts at once). The ViewModel uses `conflate()` so the burst of Room emissions while hosts are saved
reloads once instead of once per host. M08 still uses its own `PortScanHistory` from G1; moving it onto the
shared mapper is a safe follow-up, left alone because G1 is green.

## Files
- New: `ui/common/SavedScanHistory.kt`, `SavedScanHistoryTest.kt`.
- Changed: `NetworkReconScreen.kt`, `NetworkReconRoute.kt` (the screen now owns the status bar), `NetworkReconViewModel.kt` (adds `history`).

## Tests
`SavedScanHistoryTest`: each module sees only its own runs; a recon entry records open and refused ports as determined;
a quiet host is stored only if it had findings before; newest first and capped; empty input. Compose screens: device check.

## Verification
Not built with Gradle here (no Android SDK / kotlinc). New and changed files pass a Kotlin syntax parse only.
Treat as unverified until CI is green; if red, send the lines with `error:` or `FAILED`.

## Check on the phone after CI
1. Open M14 on Wi-Fi. Scan: radar ring and `x/y` follow the real probe count; Hosts opens by itself at the end.
2. Hosts: chips switch between All and With open ports; scroll a long list smoothly; tap a host for refused ports.
3. Leave Hosts for Scan and come back: scroll position and the chosen filter are kept.
4. Force a partial scan (weak Wi-Fi / big subnet): status strip says "Partial result" and the notice is shown.
5. History: after a scan that found hosts with open ports, the entries are listed, newest first.
6. Rotate the phone on Hosts: it stays on Hosts. Animator scale off: no panel animation.
