# FP-ERROR404 — Neon Pink Cyberpunk M13

Native Android security-intelligence app built with Kotlin, Jetpack Compose Material 3, Room, Retrofit/OkHttp, and Kotlin Coroutines.

## Modules

- `:app` — Android application, Compose UI, ViewModels, navigation, notification listener service, and application dependency container.
- `:domain` — pure Kotlin validation, domain models, repository contracts, and unit tests.
- `:data` — Room persistence, database migrations, repositories, and Retrofit/OkHttp provider integration.

## Current modules

- **M04.2 — IP Intelligence:** validates IPv4/IPv6 literals locally, stores assets in Room, and optionally enriches IP metadata over HTTPS using `ipwho.is`.
- **M06 — Geo Lab:** captures one foreground location only after the user grants location permission and stores the location history locally.
- **M07 — Device & Carrier Intel:** records supported device/build, SIM operator, active network type, and display resolution metadata with availability fallbacks.
- **M08 — Port Scanner:** checks the five configured TCP ports (21, 22, 80, 443, 8080) on a user-supplied authorized target using coroutines, with a 20-second end-to-end budget (DNS included), a 5-second DNS cap, at most four addresses, and a bounded DNS worker pool.
- **M08.1 — Sakura particles:** a bounded decorative Canvas animation on the Dashboard, now rendered with neon magenta/cyan glow.
- **M09.0 — Sakura Protocol (historical theme):** the original navy/purple and pastel pink/blue palette; superseded by M11.
- **M10.1 — WA Spam Shield Stress Test & Diagnostic Mode:** locally screens WhatsApp notifications for oversized text, sender-title bursts, and Zalgo-like stacked combining marks.
- **M11 — Hash & File Integrity Checker:** calculates local SHA-256 fingerprints for user-selected files using streaming IO and supports copying the digest.
- **M12 — Website Audit:** checks HTTPS and four common security response headers using OkHttp, with a weighted 0–100 score.
- **M13 — Remote Prank Controller:** local Wi-Fi demo using NanoHTTPD + OkHttp over HTTPS with a pinned per-run certificate, one-time-per-run pairing code, 2-second heartbeat, 5-second auto-stop, and PANIC STOP (in-app and in the notification).

## M10.0 notification filtering (base module)

Android notification access is an explicit special-access setting controlled by the user. The service is declared with `android.permission.BIND_NOTIFICATION_LISTENER_SERVICE` and filters only notifications whose package is `com.whatsapp`.

The detector reads `Notification.EXTRA_TITLE` and `Notification.EXTRA_TEXT` when available. It dismisses a matching notification after Android posts it when any of these rules trigger:

- Text length is greater than 500 Unicode code points.
- Five notifications carrying the same non-generic title label arrive inside a rolling two-second window.
- Text contains at least eight Unicode combining marks with a run of at least five consecutive marks.

The title label may be a group title or generic notification title, not necessarily an individual sender or phone number. Hidden notification previews may provide no message text: text-based rules cannot inspect those notifications, but they are still counted toward the sender-title burst window. Group-summary and ongoing notifications are skipped so one message is never counted twice.

**Important limitation:** `NotificationListenerService` sees a notification after WhatsApp has posted it. It can dismiss the notification from the notification shade; it cannot stop message delivery, prevent WhatsApp from parsing the message, or guarantee that WhatsApp will not freeze/crash from processing a high-volume message burst. Use WhatsApp's built-in **Block unknown account messages** feature where available as an additional mitigation.

The service ignores non-WhatsApp notification packages. It does not access WhatsApp's private database, decrypt messages, automate WhatsApp, or upload notification content. Android's notification-listener special access is broad at the operating-system level; the implementation itself filters to WhatsApp. Only blocked sender labels and short sanitized snippets are stored locally. The pending log queue is bounded to 64 events under heavy bursts, and the database retains the newest 300 entries; the UI displays the latest 50 and supports clearing history. On service shutdown the channel is closed and the consumer drains buffered log records before its scope is released. A process kill or database failure can still prevent a write; use a persistent work queue if every audit event must survive abrupt process termination.

## Database safety

Room is at schema version 6. Migration `5 → 6` creates `spam_logs` and its timestamp index. The existing migration chain `1 → 2 → 3 → 4 → 5 → 6` is retained and covered by upgrade tests (`FPError404MigrationTest`) that start from every older version. No destructive migration fallback is configured.

## Compatibility

- `minSdk = 26`
- `targetSdk = 36`
- Java/Kotlin JVM target 17
- Kotlin 2.3.20
- Room 2.8.5
- Compose Material 3

## Build and CI

Run the **Bootstrap Gradle Wrapper and Room schema** workflow once from the Actions tab to generate and commit `gradlew`, `gradlew.bat`, the wrapper JAR, and the Room schema JSON. After that, install JDK 21 and Android SDK 36, then run:

```bash
./gradlew \
  :domain:test \
  :data:testDebugUnitTest \
  :app:testDebugUnitTest \
  :data:lintDebug \
  :app:lintDebug \
  :app:assembleDebug \
  --no-daemon \
  --stacktrace
```

GitHub Actions runs unit-test, lint, debug APK, and release APK validation on pushes to `main`/`develop`, pull requests to `main`/`develop`, or manual workflow dispatch. The one-off bootstrap workflow generates the Gradle Wrapper and Room schema snapshot; until those generated files are committed, the repository is not release-ready.


## M10.1 · Stress Test & Diagnostic Mode

The WA Spam Shield screen includes an expandable **Developer Tools** panel with three offline synthetic scenarios: 100 oversized messages, 50 rapid-fire events, and 100 Zalgo-like messages. Results report processed events, elapsed processing time, blocked events, and block-reason totals.

All generated payloads remain in-process. The stress engine creates its own detector instance and runs on `Dispatchers.Default` through a cold `Flow`, so simulations cannot change the live service's rate-limit state or add rows to the production notification log. Both real WhatsApp notification handling and synthetic events use the shared `SpamShieldEventProcessor` decision stage. An optional 500-event rapid-fire profile is available to tests through `runRapidFireBurst`.

The stress tests do not send messages, launch WhatsApp, or prevent WhatsApp from receiving messages. Notification filtering remains a local post-notification action controlled by Android Notification Listener permission.


## M11 · Hash & File Integrity Checker

The Dashboard exposes a Hash & File Integrity module. It opens Android's system file picker with `ActivityResultContracts.GetContent()`, reads the selected content URI locally, displays the provider's display name and the number of bytes actually processed, and computes SHA-256 using `MessageDigest` in 64 KB chunks on `Dispatchers.IO`. The input stream is closed after processing and the coroutine checks cancellation between reads. The digest can be copied to the Android clipboard. No broad storage permission is requested and file contents are not uploaded.

The active Material 3 palette is Neon Pink Cyberpunk: deep background `#0B0914`, primary neon pink `#FF10F0`, cyan secondary `#00FFFF`, and white foreground text. Dashboard petals use layered low-cost glow passes.


## M12 · Website Audit / Security Header Checker

The Dashboard exposes a Website Audit module for an authorized website. It reviews HTTPS plus the presence of `Strict-Transport-Security`, `X-Frame-Options`, `Content-Security-Policy`, and `X-Content-Type-Options`. Each passing indicator is worth 20 points. Requests run on `Dispatchers.IO`, use bounded network timeouts, and do not read the response body. The scanner tries `HEAD` first and falls back to a range-limited `GET` only when the server returns 405 or 501. Redirects are not followed automatically.

Website Audit deliberately does not send requests to `http://` targets; it reports HTTPS disabled and response-header checks as **NOT CHECKED**. Cleartext traffic is disabled app-wide; M13's local control channel uses HTTPS too, and the Website Audit code remains HTTPS-only. Enter the HTTPS URL to perform the complete header review. A present header is scored by presence only; this module is not a full vulnerability scan or penetration test.


## M13 · Local Prank Controller

M13 has two explicit roles in one screen. On HP B, the user starts the foreground server, copies the private-Wi-Fi IP and per-run pairing code (`token.full-SHA256-certificate-fingerprint`), and grants Camera permission only if flashlight/disco is wanted. On HP A, the user enters that IP and pairing code, connects, and controls five effects. The client sends `/heartbeat` with POST every two seconds; if the server receives no valid heartbeat for more than five seconds, it stops every effect, revokes the token, closes the listener, and ends the session. Restarting the server generates a new key, certificate, and pairing code. A **PANIC STOP** button is pinned at the top of the M13 screen while the server runs (it also works when notification access has been revoked), and the foreground notification has the same action. Both stop all effects and shut down the listener.

Strobe and Fake Lock are Compose overlays inside this app only. Strobe changes color every 600 ms, requires an explicit warning confirmation, and remains unsuitable for people sensitive to flashing light. The flashlight Disco mode changes state every 500 ms. Fake Lock can be dismissed by tapping X or swiping; it does not lock Android, replace the system lock screen, or create a system-wide overlay. Camera permission denial and missing audio assets are handled as endpoint errors rather than fatal crashes.

For the optional audio, add a file you own or have permission to use as `app/src/main/res/raw/ghost_prank.mp3`. The runtime resource key is `ghost_prank`; MP3, WAV, and OGG formats are supported.

M13 uses HTTPS on `port 8443`. Each server run generates a fresh EC P-256 key and self-signed certificate with an IP-address Subject Alternative Name for the bound Wi-Fi IPv4 address. The client uses normal hostname verification and additionally pins the full 32-byte SHA-256 certificate fingerprint encoded in the pairing code. The client accepts only canonical RFC1918 private IPv4 literals, and all commands require the random token plus a fresh heartbeat. Heartbeat expiry permanently closes the pairing gate, revokes the token, stops the listener, and requires a new pairing. State-changing endpoints use POST; GET is rejected. Use trusted private Wi-Fi only; do not use router port forwarding.

The local server binds to a Wi-Fi interface address (interface names such as `wlan*`, `swlan*`, or `ap*`) rather than all network interfaces. On Android 13+, notification permission is requested before server startup so the PANIC STOP notification action can be shown.
