# Stage 1 — V3 hardening (from the "Updated V3" review)

Each finding was checked against the V3 source before changing anything. All five were real;
the fixes below are limited to what each finding needs.

## H1 — M17 Traffic Shield never became a foreground service  (fixed)
Confirmed: `TrafficShieldVpnService` called `stopForeground()` but never `startForeground()`, and the
view model used `startService()`.
- `onStartCommand` now promotes the service first (ongoing notification, channel `m17_traffic_shield`,
  action **STOP VPN**, tap opens the app), then builds the tunnel. If the system refuses the promotion,
  the reason is shown in the UI state and no tunnel is built.
- Android 14+: foreground type `systemExempted`, declared in the manifest, plus
  `FOREGROUND_SERVICE_SYSTEM_EXEMPTED`, and passed to `startForeground()`. Android's FGS-type page lists
  VPN apps (configured under Settings > Network & internet > VPN) as eligible for this type.
- `TrafficShieldViewModel.start()` uses `ContextCompat.startForegroundService()`.
- Every failed-start path goes through `abortStart()`, which removes the notification. Turning the VPN off in
  Android Settings reaches `onRevoke()` → `stopTunnel()`, which removes it and updates the UI state, as before.
- Not done: asking for `POST_NOTIFICATIONS` on Android 13+ before starting. Without it the service still runs,
  but the notification (and STOP button) is hidden. Same approach M13 uses; follow-up.

## H2 — M15 findings could inflate the M18 risk score  (fixed)
Confirmed with the engine's own numbers: LOW (20) × 0.40 = 8 points per granted dangerous permission, and
MEDIUM (40) × 0.70 = 28 points per unguarded exported component, combined per asset.
- Granted dangerous permission → `INFORMATIONAL`: still listed (permission inventory), no score.
- Unguarded or weakly guarded exported **activity or receiver** → `INFORMATIONAL`. These are exported on purpose in
  most apps (launcher, deep links, boot broadcasts) and M15 does not read intent filters to tell them apart. The
  description says so.
- Exported **service or provider** keep MEDIUM (unguarded) / LOW (weak): a reachable service or data provider is the real exposure.
- Not done: reading intent filters, provider URI grants and path permissions. That is the next step and would let
  activities and receivers be judged individually.
- Findings already stored keep their old severity until the app is scanned again.

## H3 — Authorization tick survived a target change  (fixed)
Confirmed in M08 and M12. `withTarget()` (both) and `withLabMode()` (M12) now clear the tick together with the old
result. An unchanged value keeps everything. The user types the target first, then ticks.
Not done: storing the approved target and re-verifying it at scan time (the reset already makes the two equal).

## H4 — M12 save failure not visible after the jump to Overview  (fixed)
A failed save and its **Retry** now sit directly under the tab bar, on every tab. "Saved" stays on the Scan tab.
While an audit runs, the result tabs offer **CANCEL AUDIT** (it used to be only on the Scan tab).

## H5 — Two unconnected blocklists in M17  (partly fixed)
Confirmed. Today nothing edits either list, so there was no visible bug, but a future editor would have changed
only the copy the service does not read. Now `TrafficShieldPolicy.blocklist` is the single instance used by the
service and the screen.
Not done on purpose: persistence, domain validation and an editor UI. Add them inside `TrafficShieldPolicy`.

## Files
- New: `traffic/TrafficShieldPolicy.kt`, `PortScannerUiStateTest`, `WebAuditUiStateTest`, `TrafficShieldPolicyTest`.
- Changed: `AndroidManifest.xml`, `TrafficShieldVpnService.kt`, `TrafficShieldViewModel.kt`, `ScanFindingFactory.kt`,
  `WebAuditScreen.kt`, `WebAuditViewModel.kt`, `PortScannerViewModel.kt`, `ScanFindingFactoryTest.kt` (3 new M15 tests).
- The supplied patch also contained `SavedScanHistoryTest.kt` and a G2 note. They are not applied here because the production `SavedScanHistory` implementation and corresponding M14 UI/ViewModel changes are absent; see `PENDING-STAGE-G2-NETWORK-RECON-MINIAPP.md`.

## Not changed (from the review)
- M13 into `ToolShell`, per-tool layouts, M08 service verification, M12 retest, M14 baseline, M15 APK picker,
  M19–M22, release signing: later stages, not part of this hardening patch.
- The review's M14 row says "one inventory flow"; V3 already has the Scan/Hosts/History tabs from stage G2.

## Verification
Not built with Gradle here (no Android SDK / kotlinc). All changed files and the manifest parse (Kotlin syntax,
XML well-formed) only. The VPN foreground behaviour cannot be unit-tested; it needs a phone.
Treat as unverified until CI is green; if red, send the lines with `error:` or `FAILED`.

## Check on the phone after CI
1. M17: start the VPN. An ongoing "M17 · Traffic Shield" notification with STOP VPN appears; leave the app,
   lock the screen for a few minutes, come back: still running (check on Android 14+ if you can).
2. M17: STOP VPN in the notification, then separately turn it off in Settings > VPN: the notification goes and the app shows stopped.
3. M17: deny VPN consent: no lingering notification, the error message shows.
4. M15: scan an app with many permissions (a camera or messaging app): its M18 risk stays LOW and the permissions are listed as informational.
5. M08 and M12: tick the box, change the target: the tick clears. M12: toggle Lab mode: the tick clears.
6. M12: make the save fail if you can (or trust the unit logic) and check the Retry shows on Overview.
