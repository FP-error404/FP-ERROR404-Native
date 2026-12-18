# FP-ERROR404 — Neon Pink Cyberpunk M13

Native Android security-intelligence app built with Kotlin, Jetpack Compose Material 3, Room, Retrofit/OkHttp, and Kotlin Coroutines.

## Modules

- `:app` — Android application, Compose UI, ViewModels, navigation, notification listener service, and application dependency container.
- `:domain` — pure Kotlin validation, domain models, repository contracts, and unit tests.
- `:data` — Room persistence, database migrations, repositories, and Retrofit/OkHttp provider integration.

## Current modules

- **M04.2 — IP Intelligence:** validates IPv4/IPv6 literals locally and stores them in Room. Saving never uses the network. Provider metadata is a separate, explicit step: tap **LOOKUP** on a saved IP and confirm the privacy notice, and only then is that IP sent over HTTPS to the third-party service `ipwho.is`. Each IP shows its real state: `LOCAL`, `PENDING`, `ENRICHED`, or `FAILED`.
- **M06 — Geo Lab:** captures one foreground location only after the user grants location permission and stores the location history locally. Retention is enforced on storage, not just in the list: captures older than 30 days are deleted, at most 200 are kept (see `GeoLocationRetention`), and the purge also runs whenever the screen opens.
- **M07 — Device & Carrier Intel:** records supported device/build, SIM operator, active network type, and display resolution metadata with availability fallbacks.
- **M08 — Port Scanner:** checks the five configured TCP ports (21, 22, 80, 443, 8080) on a user-supplied authorized target using coroutines, with a 20-second end-to-end budget (DNS included), a 5-second DNS cap, at most four addresses, and a bounded DNS worker pool.
- **M08.1 — Sakura particles:** a bounded decorative Canvas animation on the Dashboard, now rendered with neon magenta/cyan glow.
- **M09.0 — Sakura Protocol (historical theme):** the original navy/purple and pastel pink/blue palette; superseded by M11.
- **M10.1 — WA Spam Shield Stress Test & Diagnostic Mode:** locally screens WhatsApp notifications for oversized text, sender-title bursts, and Zalgo-like stacked combining marks. SMS-app notifications are also observed to detect OTP floods; they are hidden only when SMS strict mode is on (off by default).
- **M11 — Hash & File Integrity Checker:** calculates local SHA-256 fingerprints for user-selected files using streaming IO and supports copying the digest.
- **M12 — Website Audit:** checks HTTPS and four common security response headers using OkHttp, with a weighted 0–100 score. Requests are cancellation-aware: leaving the screen cancels the in-flight OkHttp call.
- **M13 — Remote Prank Controller:** local Wi-Fi demo using NanoHTTPD + OkHttp over HTTPS with a pinned per-run certificate, one-time-per-run pairing code, 2-second heartbeat, 5-second auto-stop, and PANIC STOP (in-app and in the notification).
- **M14 — Network Recon:** finds responsive hosts on the phone's *current* private subnet only (no field for another target) and checks a small set of well-known TCP ports on each. The subnet is read from the real interface prefix (`LinkAddress.prefixLength` via `Ipv4SubnetMath`), never assumed to be /24, and a VPN interface — this app's own Traffic Shield included — is explicitly excluded when picking which network to read, so a running VPN can't make Recon scan the wrong "subnet". Scans are capped at 512 hosts; a subnet with more usable addresses than that is only probed up to the cap (shown in the result). No MAC/vendor lookup: modern Android restricts ARP-table access and randomizes MAC addresses.
- **M15 — APK Intelligence:** shows an installed app's requested permissions (flagging the dangerous ones) and exported components, read entirely from `PackageManager`. No decompilation, no secret scanning. minSdk here is 26, and the flags-object `PackageManager` overloads (`ApplicationInfoFlags`/`PackageInfoFlags`) only exist from API 33 — both calls are gated on `Build.VERSION.SDK_INT` with a pre-33 fallback to the old int-flag overloads, so this does not crash on API 26–32. Without `QUERY_ALL_PACKAGES` (not requested, to avoid the Play Store review burden that permission carries), the app list may be shorter than Settings → Apps. A granted dangerous permission or an unguarded exported component now also feeds M18.
- **M17 — Traffic Shield (experimental):** a local VPN (`VpnService`) scoped to the device's own system DNS server IP addresses, blocking a small built-in list of known ad/tracking domains. `Builder.addRoute` works on whole IP addresses, not ports — Android's VpnService API has no way to route "only port 53 of this IP" — so this service also handles the traffic that routing choice implies: a DNS query (UDP/53) is checked against the blocklist and either answered REFUSED locally or relayed to the real resolver and back (an allowed query's bytes *do* leave the device, same as always — only a blocked one never does); any other UDP to that IP is relayed transparently with no inspection; a new TCP connection (SYN) gets an immediate RST so it fails fast instead of hanging — **this service does not proxy TCP, so DoH/DoT-over-TCP to this same IP will not work while it is running.** `DnsPacketCodec`, `DnsQuestionReader`, `IpPacketInspector`, and `TcpResetBuilder` (the IPv4/UDP/TCP/DNS parsing and packet building) are unit-tested; the tun read/write loop in `TrafficShieldVpnService` itself has **not** been run on a device or emulator and should be treated as unverified until it has. **IPv4 DNS only:** IPv6 resolvers are not filtered yet.
- **M18 — Vulnerability Report:** one combined, risk-scored entry **per asset** (`AssetRiskAggregator`), not one disconnected entry per scan run — Port Scanner, Website Audit, Network Recon, and APK Intelligence findings for the *same* IP, URL, or app are pulled together through the risk-scoring engine that has existed in `domain` since M04 but was never connected to a screen before now. Re-detecting the same issue on a later re-scan does not inflate the score: findings are de-duplicated by (category, title), keeping only the most recently detected instance. IP Intelligence enriches an asset's own metadata (ISP, country) but does not itself produce findings, so it has nothing to contribute here. Nothing is sent anywhere; this is all computed locally from what the repository already has.

Module numbering note: an earlier patch used "M14" for the fullscreen-navigation/back-handling infrastructure change below. That was not a user-facing module, so M14 was reused here for Network Recon — the first of this batch's modules — to keep module numbers meaning "a thing in the Module Hub."

Stability patch note: a follow-up review of M14–M18 found four real bugs, since fixed — (1) Traffic Shield silently dropped (instead of handling) non-DNS traffic to the routed DNS IP, and its own UI text overclaimed "nothing ever leaves this device"; (2) APK Intelligence used API-33-only `PackageManager` overloads with no fallback, which would crash on API 26–32 despite minSdk 26; (3) Network Recon assumed a /24 subnet and could pick up a VPN interface's single-address "subnet" instead of the real LAN; (4) Vulnerability Report scored each scan run in isolation instead of combining everything known about one asset, and APK Intelligence findings were never wired into it at all. See `PATCH-NOTES-M14-M18-STABILITY-FIXES.md` for the full writeup.

**Not included — M16 "Red Team Lab":** a proposal for in-app authentication/injection/attack-simulation tooling was not built. Once written, that kind of code is general-purpose exploitation tooling regardless of the "your own two phones" framing it ships with, so it is out of scope for this app. For authorized testing of your own lab systems, a dedicated, purpose-built tool (OWASP ZAP, Burp Suite Community, a Metasploitable-style practice target) is the right fit instead of folding attack tooling into a general security-utilities app.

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

## First-time setup (required order)

The source archive includes the Gradle 8.13 Wrapper and the committed Room schema snapshot. Before running Android CI, make sure these files are present **on the exact GitHub branch being built** and are committed to Git: `gradlew`, `gradlew.bat`, `gradle/wrapper/gradle-wrapper.jar`, `gradle/wrapper/gradle-wrapper.properties`, and `data/schemas/**/*.json`.

If a branch is missing any generated file, run GitHub → **Actions** → **Bootstrap Gradle Wrapper and Room schema** → **Run workflow** on that branch. The workflow generates and verifies the wrapper, runs Room KSP, commits the generated files, and uploads a wrapper ZIP as a fallback if branch protection rejects the push. Then pull the generated commit and manually run **FP-ERROR404 Android CI** (pushes made with `GITHUB_TOKEN` do not automatically start another push workflow).

Do not remove the wrapper or schema checks from CI; they protect build reproducibility and database migrations. The optional **FP-ERROR404 Instrumented Tests (manual)** workflow runs `src/androidTest` on an emulator and can only be started by hand.

## Navigation and module separation

The primary bottom navigation is **Home · Crash · Info · Tools · RPC**. Home exposes quick links for M14, M15, M17, and M18; Tools contains the existing module hub; RPC opens the M13 local pairing controller. Crash remains a separate destination and is not merged into RPC. Its alarm workflow is not active in this build; any future alert session must require the recipient to install the app, explicitly accept, and retain a stop control.

Each tool opened from Home or Tools (M04.2, M06, M08, M10.1, M11, M12, M14, M15, M17, M18) runs as a **mini-app**: a full-screen `ToolShell` with its own toolbar and Back button, its own accent colour (`ui/design/ToolPalette.kt`), and a short slide/fade transition (`ui/design/MotionTokens.kt`). The primary bottom navigation is hidden while a tool is open; Back returns to the screen that opened it. Tools remain part of the same Compose app and the same navigation graph — they are not separate activities or Gradle modules.

## Build and CI

Run the **Bootstrap Gradle Wrapper and Room schema** workflow manually from the Actions tab on the branch that should receive the generated files. The workflow:

1. Generates the canonical Gradle 8.13 Wrapper using the Gradle 8.13 installation (it does not hand-write or fake the wrapper JAR).
2. Verifies all four Wrapper files and checks the official Gradle 8.13 Wrapper JAR SHA-256.
3. Runs Room KSP to generate `data/schemas/*.json`.
4. Force-stages the generated files, verifies that they are in the Git index, commits them, and pushes to the selected branch.
5. Uploads `FP-ERROR404-Gradle-Wrapper-8.13` as a downloadable Actions artifact as a fallback.

The same generation and integrity checks can be run on a machine with Gradle 8.13 installed:

```bash
./scripts/bootstrap-gradle-wrapper.sh
```

After the Wrapper and Room schema files are committed, install JDK 21 and Android SDK 36, then run:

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

GitHub Actions runs unit tests, lint, debug APK, and release APK validation on pushes to `main`/`develop`, pull requests to `main`/`develop`, or manual workflow dispatch. Android CI intentionally has no global-Gradle fallback: it requires and executes the committed `./gradlew`.

**Repository setting:** under **Settings → Actions → General → Workflow permissions**, allow read/write repository permissions for `GITHUB_TOKEN`. A branch protection rule may still reject the push; in that case the bootstrap run fails and the generated Wrapper ZIP remains available as an Actions artifact. Pushes made with `GITHUB_TOKEN` do not automatically trigger another `push` workflow, so manually run **FP-ERROR404 Android CI** after bootstrap completes.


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
