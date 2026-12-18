# Stage F — premium interaction (phase 3)

All motion uses Compose's built-in animation APIs; no new dependency. Every animation has a
reason, and none runs without real work behind it.

## New design components (`ui/design/`)
- **`ReduceMotion.kt`** — `rememberReduceMotion()`: true when Android's animator duration scale is 0 ("Remove animations"). Radar sweep, score count-up and expand/collapse then show the final state at once.
- **`ScannerRadar.kt`** — Canvas radar. The sweep turns only while `active` (a scan is really running) and is drawn in the draw phase, so frames redraw instead of recompose. It never shows a made-up number: the outer progress ring and centre text appear only when the caller passes real progress.
- **`ScoreRing.kt`** — ring plus number that settle on an existing result in 450 ms. It plays once per result (`rememberSaveable` flag), so scrolling a row back into a list does not replay it. The accessibility description always carries the real value.
- **`ExpandableSection.kt`** — 200 ms expand/collapse for evidence panels.
- **`MotionTokens`** — new `SCORE_SETTLE_MS`, `EXPAND_MS`, `RADAR_PERIOD_MS`.

## Where they are used
- **M14 Network Recon:** radar while scanning; its ring and centre text show addresses probed so far / total, which come straight from the scanner's progress callback. The linear bar was replaced by the ring; the "Probed x / y" text stays.
- **M08 Port Scanner:** radar while scanning, with no counter and no filling ring, because the scanner reports no per-port progress.
- **M12 Website Audit:** score ring and a separate coverage ring (coverage turns amber under 70%, matching the existing "provisional" warning).
- **M18 Vulnerability Report:**
  - Risk score ring per asset.
  - Each finding is tappable and opens its evidence: description, confidence, detected time, first/last seen and times seen, and the stored evidence records (source summary, type, validation status, observed time).
  - "+ N more" now expands to show all findings.
  - `AssetRiskReport` carries `evidenceByFindingId`, filled by `AssetRiskAggregator` for current findings only.

## System bars
- `MainActivity` implements `SystemBarsHost`. Primary tabs stay immersive (their bottom navigation needs the space); inside a tool the status and navigation bars are shown. A swipe still reveals them temporarily on tabs.
- `FPError404App` calls `SystemBarsEffect(visible = inTool)`. `ToolShell` content adds `navigationBarsPadding()`.
- Bar icons are forced light (`SystemBarStyle.dark`) because the whole app is dark, whatever the system theme.

## Tests
- `AssetRiskAggregatorTest`: evidence is attached to the displayed finding after repeated scans.
- The UI pieces have no unit tests; they need a device check.

## Verification
Not built with Gradle here (no Android SDK). New and changed files passed a Kotlin syntax check only; Compose and Android types were not resolved. Treat as unverified until CI is green.

Check on the phone after CI:
1. M14: start a scan; the radar turns and its ring and count follow the real progress. It stops when the scan ends or is cancelled.
2. M08: radar turns during a scan with no numbers.
3. M12 / M18: the score ring settles once; scroll the M18 list away and back, and it does not replay.
4. M18: tap a finding; the evidence opens and closes. Tap "+ N more".
5. Open a tool: status bar and system navigation are visible and nothing is hidden behind them. Go back: tabs are immersive again. Check the status-bar icons are readable in a light system theme.
6. In Android developer options set "Animator duration scale" to off: no sweep, no count-up, panels appear instantly.
