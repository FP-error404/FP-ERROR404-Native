# Patch notes — review of the M12 Passive Audit build

Every finding in the review was checked against the source first. Most were accurate; a few were
adjusted or declined, and the reasons are listed. **Nothing here was compiled or run** (no Android
SDK / Gradle in the environment that produced it): let GitHub Actions build it, run the unit tests,
and test the camera service and the VPN on a real device.

## Fixed

| Review | Change |
| --- | --- |
| H1 camera FGS | Manifest: `FOREGROUND_SERVICE_CAMERA` + `camera` type on `PrankServerService`. The type is passed to `startForeground()` **only when CAMERA is already granted**: on Android 14+ a camera-type service without that permission throws `SecurityException`, which (if added blindly) would stop the whole server from starting. If CAMERA is granted later, the next START re-declares the types. |
| M1 VPN relay | Upstream UDP relays run on bounded worker coroutines (32 at once, surplus UDP dropped) so a silent resolver no longer blocks the TUN read loop. The relay socket is `connect()`ed to the resolver; DNS answers are checked for transaction ID, QR bit and question section (`DnsResponseValidator`) before being written back. Tunnel writes are serialised; relay sockets are closed on stop. |
| M2 DoH | Body capped at 64 KiB (Content-Length check + streaming cap), non-2xx and non-JSON rejected, at most 20 answers / 512 chars each kept. The target hostname going to cloudflare-dns.com is now disclosed on the form and in the report notes. |
| M3 scoring | `NOT_CHECKED` is no longer scored as a failure: it is excluded from the category/overall score and reported as **coverage** (`Score 82/100 · Coverage 72%`, "provisional" under 70%). New `WebAuditCheck.scored` flag: optional/informational controls (HSTS preload when absent, AAAA, CAA, MX/SPF/DMARC on a host with no MX/SPF, the DKIM selector guess) show but are not scored. Grade is `N/A` when nothing scored could be evaluated. Coverage is in the JSON/Markdown export. |
| M4 deadline | 45-second limit for the whole audit, a CANCEL AUDIT button, a stage label, and at most 3 addresses probed for TLS. The TLS socket is closed on cancel/timeout so a blocked handshake stops immediately. |
| M5 save failures | The UI now says when a report was not saved to history (with the reason) and offers a retry; the report is never discarded. |
| M6 retention (part) | Spam log now also expires by age (30 days, same as Geo Lab), not just by count. No schema change. |
| L2 | One shared OkHttp base client for redirect hops. |
| L3 (part) | CSP: `object-src` falls back to `default-src`; `*.example.com` is a "subdomain wildcard" warning, only `*` / `https://*` is the high-severity "wildcard source". |

## Not changed, and why

- **M6 database encryption (SQLCipher):** not added. It needs a new native dependency, key
  management and a migration of existing unencrypted databases; none of that can be validated
  without a build. The review also missed that Geo Lab already deletes rows older than 30 days /
  beyond 200 records (`GeoLocationRetention`). Revisit as its own change.
- **L1 package split of `ui/webaudit`:** pure churn with no behaviour change; not worth the risk now.
- **L3 HttpOnly cookie severity:** left as is.
- **L4 release signing:** already marked QA-only in the build file; needs a real upload key, which
  is a secrets/CI decision, not a code change.
- `WebAuditViewModel` still casts to `FPError404Application`; not changed.

## Tests

New: `DnsResponseValidatorTest`, `WebAuditHardeningTest` (coverage/scoring, contextual DNS, CSP,
bounded body reads), spam-log age retention. Updated: `WebAuditPassiveModulesTest` (the old test
asserted `NOT_CHECKED = 0`). Not unit-tested: DoH JSON parsing (`org.json` has no unit-test
dependency in `:app`), the VPN loop, the camera foreground service, and ViewModel save-failure
state — those need a device or extra test dependencies.

## Files changed

- `app/src/main/AndroidManifest.xml`
- `app/src/main/java/com/fperror404/app/prank/PrankServerService.kt`
- `app/src/main/java/com/fperror404/app/traffic/TrafficShieldVpnService.kt`
- `app/src/main/java/com/fperror404/app/traffic/DnsResponseValidator.kt` (new)
- `app/src/main/java/com/fperror404/app/ui/webaudit/WebAuditScanner.kt`
- `app/src/main/java/com/fperror404/app/ui/webaudit/WebAuditPassiveModules.kt`
- `app/src/main/java/com/fperror404/app/ui/webaudit/WebAuditSuiteModels.kt`
- `app/src/main/java/com/fperror404/app/ui/webaudit/WebAuditSuiteScanner.kt`
- `app/src/main/java/com/fperror404/app/ui/webaudit/WebAuditViewModel.kt`
- `app/src/main/java/com/fperror404/app/ui/webaudit/WebAuditScreen.kt`
- `app/src/main/java/com/fperror404/app/ui/webaudit/WebAuditRoute.kt`
- `app/src/test/java/com/fperror404/app/traffic/DnsResponseValidatorTest.kt` (new)
- `app/src/test/java/com/fperror404/app/ui/webaudit/WebAuditHardeningTest.kt` (new)
- `app/src/test/java/com/fperror404/app/ui/webaudit/WebAuditPassiveModulesTest.kt`
- `data/src/main/kotlin/com/fperror404/data/local/dao/SpamLogDao.kt`
- `data/src/main/kotlin/com/fperror404/data/repository/RoomSpamLogRepository.kt`
- `data/src/test/kotlin/com/fperror404/data/repository/RoomSpamLogRepositoryTest.kt`
