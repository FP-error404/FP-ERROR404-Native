# Stage E — lazy lists (D, re-applied) and M15 guard strength

The ZIP this stage was built from did not contain the Stage D changes, so D is included here
again. Copying these files over the repo gives D + E together; files already carrying D are simply
overwritten with the same intent.

## D — lazy lists
- **M14 Network Recon:** `items(...)` now has `key = { it.ipAddress }`. Hosts are de-duplicated by IP first, because a duplicate key crashes `LazyColumn`.
- **M18 Vulnerability Report:** `key = { it.asset.id }` (one row per asset).
- **M06 Geo Lab:** `key = { it.id }` (Room primary key).
- **M10 Spam Shield:** the screen is now a `LazyColumn`. Header/settings stay in one item, the history (up to 300 cards) is `items(logs, key = { it.id })`, so only visible cards are composed.
- **M15 APK list:** the `LazyColumn` has `Modifier.weight(1f)`, so the "analyzing" indicator and error message stay on screen with a long app list.

## E — M15 permission guard strength (replaces "has a permission = guarded")
- `domain/.../ApkIntelligence.kt`: new `ApkGuardStrength` — `UNGUARDED`, `WEAK_PERMISSION`, `DANGEROUS_PERMISSION`, `SIGNATURE_PROTECTED`, `UNKNOWN`. `ApkGuardStrength.weakestOf()` combines a provider's read/write guards: the weakest wins, and an unreadable permission is never reported as strong.
- `ApkExportedComponent` gains `guardStrength` (defaults from `hasPermissionGuard`, so existing callers still compile) and `notes`.
- `ApkIntelligenceAnalyzer`: classifies each permission from `PackageManager` protection level (normal / dangerous / signature, including the deprecated signatureOrSystem). A permission that cannot be resolved is `UNKNOWN`.
- Providers: `pathPermissions` and URI-grant rules are **reported as notes, not evaluated**. They appear in the UI and in the finding description.
- `ScanFindingFactory` (M18): weak-permission findings now come from `guardStrength == WEAK_PERMISSION` instead of matching a text label. `DANGEROUS`, `SIGNATURE` and `UNKNOWN` guards create no finding.
- M15 screen: per-component label (OPEN, WEAK · NORMAL PERMISSION, DANGEROUS-LEVEL, SIGNATURE PROTECTED, STRENGTH UNKNOWN), the header counts open and weakly guarded separately, and provider notes are shown.

## Already in the repo before this stage (verified in the source, nothing to do)
- Open-port severity: only 21/23/445/3389 are MEDIUM, everything else INFORMATIONAL.
- M18 reads scan runs in one batch (`getScanResults`) and detects truncation with `MAX_SCANS + 1`.
- M17 shows `IPV4 DNS ONLY`; README states it.
- M10 copy: SMS hiding only with Strict SMS Mode. Dashboard shows 11 modules. Crash hub says COMING SOON.

## Tests
- New: `domain/.../ApkGuardStrengthTest.kt`.
- `ScanFindingFactoryTest`: weak permission → LOW finding; dangerous/signature/unknown → no finding; provider caveats reach the description.

## Verification
Not built with Gradle (no Android SDK here). The domain module compiled with the Kotlin compiler and the guard-strength logic passed a scratch assertion run. The app files were only checked for syntax errors (none), since Android and Compose classes are not available. Treat it as unverified until CI passes.

Check on the phone after CI is green:
1. M10: with many log entries, scroll the history, tap CLEAR.
2. M14: scan a large subnet and scroll the host list.
3. M15: open an app that has exported components; labels and counts should differ per guard strength. Open an app with a long list and trigger an analysis error — the message must be visible.
