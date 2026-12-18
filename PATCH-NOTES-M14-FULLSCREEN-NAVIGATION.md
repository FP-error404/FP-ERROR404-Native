# M14 patch — immersive display and dashboard navigation

## Changes

- Hide Android status and navigation system bars for an immersive, full-screen app view.
- Allow system bars to appear temporarily when the user swipes from the screen edge.
- Remove reserved system-bar insets from the Compose scaffold so the Sakura app navigation is not pushed under the Android navigation area.
- Keep the Overview/Home tab highlighted while any dashboard module is open.
- Route Android Back from every module (and secondary bottom tab) to the Dashboard. Back on the Dashboard retains Android's normal behavior.

## Files changed

- `app/src/main/java/com/fperror404/app/MainActivity.kt`
- `app/src/main/java/com/fperror404/app/ui/FPError404App.kt`

## Build status

The source changes are applied. An APK build could not be verified in this environment because the Gradle 8.13 wrapper distribution was not cached and the build environment could not reach `services.gradle.org`.
