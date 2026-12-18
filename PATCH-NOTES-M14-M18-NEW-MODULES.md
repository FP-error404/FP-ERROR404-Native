# Patch notes — M14 Network Recon, M15 APK Intelligence, M17 Traffic Shield, M18 Vulnerability Report

Built on top of the M14 fullscreen-navigation patch (`PATCH-NOTES-M14-FULLSCREEN-NAVIGATION.md`).

## Added

- **M14 Network Recon** (`ui/networkrecon/`): scans only the phone's current private /24 subnet
  (no arbitrary-target field) for responsive hosts and a small well-known port set.
- **M15 APK Intelligence** (`ui/apkintel/`): installed-app permission/exported-component viewer,
  built entirely on `PackageManager`. No decompilation.
- **M17 Traffic Shield** (`traffic/`, `ui/traffic/`), marked **EXPERIMENTAL** in its own UI: a
  DNS-only `VpnService` that blocks a small built-in ad/tracker domain list. `DnsPacketCodec` and
  `DnsQuestionReader` are unit-tested; `TrafficShieldVpnService`'s tun I/O loop has not been run on
  a device and should be treated as unverified until it has.
- **M18 Vulnerability Report** (`ui/vulnreport/`): wires the `RiskAssessmentEngine` /
  `IntelligenceRepository` that already existed in `domain` (since M04) but was never connected to
  a screen. `ScanFindingFactory` (`security/`) turns Website Audit, Port Scanner, and Network Recon
  results into `Finding`/`Evidence` and saves them; the report screen lists every scored asset.

## Changed

- `WebAuditViewModel` and `PortScannerViewModel` now extend `AndroidViewModel` and, after each
  successful scan, best-effort persist findings for M18 (a storage failure never hides the scan
  result already shown).
- `DashboardHubScreen`: added a "Vulnerability Report" wide card, a "Recon & Expansion" section
  (Network Recon, APK Intelligence), and a Traffic Shield card marked EXPERIMENTAL. Module count
  updated 07 → 11.
- `AndroidManifest.xml`: added the `TrafficShieldVpnService` declaration
  (`BIND_VPN_SERVICE` + `android.net.VpnService` intent-filter). No new `<uses-permission>` — the
  VPN consent dialog is a runtime system dialog, not a manifest permission.
- `settings.gradle.kts`: reverted an unverified Google Cloud Storage Maven-mirror repository that
  had been added in the previous patch (presumably a workaround for that session's own sandboxed
  network, not needed by the project's real GitHub Actions CI).
- Version bumped to 1.4.0 (versionCode 14).

## Explicitly not built

- **M16 "Red Team Lab"** — authentication/input-validation/attack-simulation tooling. See the
  README's M16 note for why, and what to use instead for authorized testing of your own lab setup.

## Verification status

Unit tests were added for every pure/testable piece of new logic (`DnsPacketCodecTest`,
`DnsQuestionReaderTest`, `DnsBlocklistTest`, `ScanFindingFactoryTest`). As before, no Gradle build,
instrumentation test, or on-device run was possible in the environment that produced this patch —
run the CI workflow and, before trusting Traffic Shield specifically, test it on a real device.
