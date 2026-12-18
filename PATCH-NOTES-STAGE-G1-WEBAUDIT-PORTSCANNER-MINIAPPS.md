# Stage G1 — internal mini-app layouts: Website Audit and Port Scanner

First half of phase 2 "different layout per tool". Hash Checker, Network Recon and the rest follow
tool by tool (G2…). No new dependency; the tab bar is a small own composable, so nothing depends
on Material3 tab-row APIs that changed between releases.

## Shared kit (`ui/design/ToolMiniAppKit.kt`, new)
- **`ToolTabBar`** — sideways-scrolling tab bar, accent underline from `MaterialTheme.colorScheme.primary`
  (which `ToolShell` already sets per tool), 48 dp targets, `Role.Tab` semantics, optional badge. No animation.
- **`ToolStatusStrip`** — one line under the toolbar: state word + detail. Words come from real state only.
- **`ToolEmptyState`** — title, message and an optional action for a tab with nothing to show yet.

## M12 Website Audit
- Tabs: **Scan · Overview · TLS · DNS · Headers · Cookies** (was: form on top, result tabs below it in one list).
- Scan tab: form, guardrails/privacy text, errors, save status (with retry), a "last audit" shortcut, methodology.
- Result tabs show an empty state with a "GO TO SCAN" action until a report exists, and a different
  message while an audit is running.
- When an audit that was running finishes with a report, the app opens Overview once. Reopening the
  tool or rotating the phone never forces a tab.
- Tab badges = number of failed / needs-review checks in that category (only shown when > 0).
- Status strip: Ready / Auditing (current stage) / Result (grade + coverage) / Error.
- Check rows use `ExpandableSection` (same 200 ms panel as M18 evidence; instant with Remove animations).
- The in-body "Website Audit / M12…" heading was removed: the shell toolbar already shows it.

## M08 Port Scanner
- Tabs: **Scanner · Results · History**.
- Scanner: form, radar while scanning (still no counter — the scanner reports no per-port progress), errors, "last scan" shortcut.
- Results: summary tiles (OPEN / CLOSED / NO REPLY / UNREACH. counted over all scanned addresses),
  one lazy list of addresses and ports. Tap a port for "what this means" (an open port proves
  reachability, not the service or a risk; a timeout does not prove a port is closed).
- History (new): saved Port Scanner runs, newest first (max 50, taken from the latest 200 saved scans
  of any module): address, time, open ports, which ports the run actually determined, partial-run flag, risk level and score.
  The list updates by itself when a scan is saved (Room re-emits `observeRecentScans`).
- **History is a history of *saved* results.** A scan is stored when it finds an open port or when the
  address already had findings; a clean scan of a never-seen address is not stored (existing M18 rule),
  so it is not listed. The empty state says so.
- Opens Results once when a running scan finishes with a report.

## Both screens
- Each tab body is wrapped in `SaveableStateProvider`, so switching tabs keeps scroll position and the
  "already animated" flag of `ScoreRing` (otherwise the score ring would replay every time Overview is reopened).
- Every tab body is its own `LazyColumn`.

## Files
- New: `ui/design/ToolMiniAppKit.kt`, `ui/portscanner/PortScanHistory.kt`, `PortScanHistoryTest.kt`.
- Changed: `WebAuditScreen.kt`, `PortScannerRoute.kt`, `PortScannerViewModel.kt` (adds `history`).

## Tests
- `PortScanHistoryTest`: only M08 runs are listed; open ports and determined ports are parsed (a timeout is not "determined");
  a clean follow-up run is listed with no risk; a clean first scan is not stored so not listed; newest first and capped.
- The Compose screens have no unit tests; they need a device check.

## Verification
Not built with Gradle here (no Android SDK or kotlinc in this environment). All new and changed files
pass a Kotlin syntax parse (tree-sitter) only; Compose and Android types were not resolved.
Treat as unverified until CI is green. If CI fails, send the lines with `error:` or `FAILED`.

## Check on the phone after CI
1. M12: open the tool → Scan tab. Run an audit; it jumps to Overview when done. Badges on TLS/DNS/Headers/Cookies match the failed or review checks.
2. M12: switch Overview → TLS → Overview. The score ring must not replay; scroll position is kept.
3. M12: before any audit, tap TLS: empty state, "GO TO SCAN" returns to Scan.
4. M08: scan a host you own. Radar on Scanner, then Results opens. Tap a port row: panel opens and closes.
5. M08: open History after a scan that found an open port: the run is listed; a second scan appears without leaving the screen.
6. Rotate the phone on a result tab: it stays on that tab.
7. Animator duration scale = off: no panel animation, no score count-up.
