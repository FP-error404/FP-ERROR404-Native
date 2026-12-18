# M13 Dashboard Tabs Patch

## Changes

- Replaces the old GRID/CARDS selector with two Material 3 primary tabs:
  - CYBER OPS: M04 IP Intelligence, M08 Port Scanner, M10 WA Spam Shield, M11 Hash & File Integrity, M12 Website Audit.
  - PRANK LAB: M06 Geo Lab, M13 Remote Prank Controller.
- Selected tab uses the app's Neon Pink primary color; unselected tab labels use dark gray.
- Keeps the existing navigation callbacks and all seven module click handlers unchanged.
- Updates the hero caption from COMMAND CENTER M11 to COMMAND CENTER M13.

## Install

Extract this patch at the repository root and overwrite:

`app/src/main/java/com/fperror404/app/ui/dashboard/DashboardHubScreen.kt`

No Gradle dependency, manifest, permission, or SDK setting is changed. The project's existing `minSdk = 26` remains untouched.

## Compose API

Uses `PrimaryTabRow` and `Tab` from the Material 3 dependency already declared by the project (`composeBom = 2025.10.01`). This is the current Material 3 tab-row API and avoids the deprecated generic `TabRow` API.

## Validation scope

The patch archive was inspected for required category membership and all seven navigation callbacks, and its ZIP CRC was verified. An Android Gradle build and Android Lint run were not performed in this environment because the project archive does not include a Gradle wrapper and an Android SDK is not installed here.
