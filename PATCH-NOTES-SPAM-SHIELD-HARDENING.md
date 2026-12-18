# Patch notes — Spam Shield hardening

Field test: a "WA bug" app was sent to the owner's number. The shield did not hold: WhatsApp
force-closed and stopped responding, and a flood of OTP messages from unrelated services arrived.

## What the shield can and cannot do

- It is a notification listener. It dismisses notifications **after** Android posts them. A
  malicious message that crashes WhatsApp does so inside WhatsApp's own process, so no
  notification-level filter can prevent that crash. The real defences are WhatsApp-side: keep it
  updated from the official store (WhatsApp mods are not patched), Settings > Privacy > Advanced >
  "Block unknown account messages", "Who can add me to groups" = My contacts, and two-step
  verification.
- OTP SMS are requested at other services and delivered by the carrier. Nothing on the phone can
  stop them arriving. The shield can only keep the notification shade from being buried.

## Detection gaps closed

1. **Only the preview line was inspected.** Expanded text, text lines and every MessagingStyle
   message of the same notification are now inspected too, each on its own, so an empty or
   truncated preview no longer hides an oversized or invisible payload.
2. **Generic "WhatsApp" title and rotating sender names bypassed the rate limit.** A global window
   (20 notifications from any senders within 3 s) now reports `GLOBAL_BURST`. The per-sender rule
   is unchanged and still wins when both apply.
3. **New content rule `INVISIBLE_TEXT`.** Many zero-width / format characters (24+), explicit bidi
   controls (8+), blank filler glyphs, or excessive joiners (60+). Normal text, emoji ZWJ
   sequences, Persian ZWNJ and the odd LRM/RLM stay well under the limits.
4. **New `OtpFloodGuard`** watches the default SMS apps (`SpamShieldNotificationFilter.SMS_PACKAGES`)
   and dismisses OTP-style notifications while a flood lasts (4+ OTP-looking messages from 3+
   senders, or 5+ from one, within 2 min; also a content-independent burst check because Android
   15+ can redact OTP text). The hold lasts 5 min; readable non-OTP messages are left alone. The
   SMS stay in the SMS app. **SMS text is judged in memory and never stored**; the log row holds a
   fixed placeholder.
5. **Log hygiene.** Bidi/format characters are stripped from logged sender and snippet, so a hostile
   label cannot scramble the app's own UI. Each WhatsApp log row now starts with the rule tag
   (`[LONG]`, `[RATE]`, `[ZALGO]`, `[INVIS]`, `[BURST]`, `[OTP]`).

## Privacy change

Notification access now also reads notifications from the default SMS apps, only to detect an OTP
flood. The in-app privacy text was updated to say so.

## Compatibility

`SpamDetectionEngine(rateWindowMillis, rateLimit)` and `detect(sender, text, elapsed)` keep working;
new constructor parameters have defaults. `SpamShieldEvent.extraTexts` defaults to empty. Existing
tests and stress-test counts are unchanged (verified by hand against the new window logic; run CI to
confirm).

## Files

- `security/SpamDetectionEngine.kt`, `security/SpamShieldEventProcessor.kt`,
  `security/SpamShieldNotificationFilter.kt`, `security/OtpFloodGuard.kt` (new)
- `service/SpamShieldService.kt`, `FPError404Application.kt`, `ui/spamshield/SpamShieldScreen.kt`
- tests: `SpamShieldHardeningTest.kt` (new), `OtpFloodGuardTest.kt` (new)
