# FP-ERROR404 merge review report

## Inputs
- Base project: `FP-ERROR404-Native-main.zip`
- Overlay: `FP-ERROR404-stage-1-v3-hardening.zip`

## Merge strategy
The complete `FP-ERROR404-Native-main` project is the base. Stage 1 hardening source and test files were overlaid at their existing relative paths. Existing unrelated project files and modules were retained.

## Applied Stage 1 files
- `app/src/main/AndroidManifest.xml`
- `app/src/main/java/com/fperror404/app/security/ScanFindingFactory.kt`
- `app/src/main/java/com/fperror404/app/traffic/TrafficShieldPolicy.kt`
- `app/src/main/java/com/fperror404/app/traffic/TrafficShieldVpnService.kt`
- `app/src/main/java/com/fperror404/app/ui/portscanner/PortScannerViewModel.kt`
- `app/src/main/java/com/fperror404/app/ui/traffic/TrafficShieldViewModel.kt`
- `app/src/main/java/com/fperror404/app/ui/webaudit/WebAuditScreen.kt`
- `app/src/main/java/com/fperror404/app/ui/webaudit/WebAuditViewModel.kt`
- `app/src/test/java/com/fperror404/app/security/ScanFindingFactoryTest.kt`
- `app/src/test/java/com/fperror404/app/traffic/TrafficShieldPolicyTest.kt`
- `app/src/test/java/com/fperror404/app/ui/portscanner/PortScannerUiStateTest.kt`
- `app/src/test/java/com/fperror404/app/ui/webaudit/WebAuditUiStateTest.kt`

## Deliberately not applied
- `app/src/test/java/com/fperror404/app/ui/common/SavedScanHistoryTest.kt` was excluded because it references the production class `SavedScanHistory`, which is absent from both supplied ZIPs. Keeping this test in the app test source set would create an unresolved reference at compile time.
- The supplied G2 note claims M14 History UI/ViewModel changes, but the corresponding production changes (`SavedScanHistory.kt` and M14 screen/route/ViewModel edits) are not present in either ZIP. The note is preserved as `PENDING-STAGE-G2-NETWORK-RECON-MINIAPP.md`, clearly marked as not merged.

## Review observations
- The Stage 1 hardening overlay adds M17 foreground-service handling and a shared in-process DNS blocklist policy; it does not add persistence or a user-facing blocklist editor.
- M15 granted dangerous permissions are changed to informational findings; exported activities/receivers are informational because intent filters are not evaluated. Exported services/providers retain the reviewable exposure severities.
- M08/M12 authorization confirmations are reset when target/scope changes; M12 save retry visibility and cancel actions are improved.
- The base project still carries QA/debug signing for the release build. It is not ready for store publishing until a protected release keystore and signing configuration are set up.

## Validation performed
- Both input ZIPs passed CRC validation before merge.
- The merged Android manifest is XML-well-formed.
- The merged ZIP passed CRC validation after creation.
- A Gradle build/unit-test run was not possible in this environment: there is no Android SDK configured and no Gradle 8.13 distribution cached. CI and a real-device smoke test remain required.

## Important runtime verification
The M17 `systemExempted` foreground-service type is restricted by Android to eligible cases, including VPN apps configured through system VPN settings. Validate starting/stopping M17 on Android 14+ and Android 15/16 target devices. The patch notes also record that requesting `POST_NOTIFICATIONS` at runtime was not implemented; on Android 13+, denying notification permission can hide the foreground notification and its STOP action from the notification drawer.

## Merge status
The supplied base project plus the complete Stage 1 hardening files available in the overlay are merged. G2 Network Recon History is explicitly pending because its production implementation was missing from the supplied inputs. This archive is a source merge, not a verified APK build.
