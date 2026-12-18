# FP-ERROR404 CI and Navigation Update — 2026-12-15

## CI validation

- Replaced the single substring `grep` check for `distributionSha256Sum` with an explicit parser.
- CI now requires exactly one checksum property and compares it to the pinned Gradle 8.13 distribution checksum.
- Failure diagnostics now print the checked branch, commit, absolute properties-file path, and the relevant file lines. This helps distinguish a stale GitHub branch/commit from the checked source archive.
- The bootstrap helper uses the same exact-one-entry checksum validation.
- Updated README setup guidance: this archive already contains the Wrapper and Room schema snapshot; they must also be committed on the exact branch being built.

## UI/navigation

- Replaced the three-item bottom navigation with Home, Crash, Info, Tools, and RPC.
- Added a Home dashboard with quick access to M14 Network Recon, M15 APK Intelligence, M17 Traffic Shield, and M18 Vulnerability Report.
- Kept the existing module catalog under Tools.
- RPC opens the existing M13 pairing controller and remains independent from Crash.
- Added a separate Crash page. It is visibly marked as not yet active in this build and documents the requirement for recipient installation, explicit consent, and an always-available stop path.
- Updated dashboard branding from M13 to M14+ and renamed its prank card to Remote Prank Controller (RPC).

## Verification

- Gradle Wrapper JAR checksum matches the pinned SHA-256.
- `gradle-wrapper.properties` has exactly one matching Gradle distribution checksum.
- Wrapper JAR archive integrity and shell syntax checks pass.
- Wrapper files and Room schema snapshot are present in the archive.
- Old three-tab destination references were removed.
- A complete Gradle/Android build could not be run in this environment: the Gradle distribution download failed because `services.gradle.org` could not be resolved, and no Android SDK is configured here. GitHub Actions must still confirm Kotlin compilation, lint, unit tests, and APK assembly.
