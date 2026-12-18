# M12.1 — Actionable Website Audit Report

## Scope

M12 Website Audit now evaluates actual response-header values instead of checking header names only. The scanner remains a passive response-header review: it does not crawl, submit forms, inspect response bodies, follow redirects, or exploit the target. HTTPS-only request behavior is retained; an HTTP URL is not requested and its header controls are reported as `NOT_CHECKED`.

Only M12 UI/scanner code, its unit tests, and the M12-to-M18 finding adapter were changed.

## Controls and validation

| Control | Weight | Validation |
|---|---:|---|
| HTTPS | 25 | HTTPS URL required; HTTP target fails without sending a cleartext request |
| HSTS | 25 | Exactly one numeric `max-age`; at least 15,552,000 seconds; `includeSubDomains` required for PASS |
| X-Frame-Options | 15 | Single value `DENY` or `SAMEORIGIN` |
| Content-Security-Policy | 15 | Checks empty/missing policy, `unsafe-inline`, `unsafe-eval`, and absence of `default-src`/`script-src` |
| X-Content-Type-Options | 10 | Must be `nosniff` |
| Referrer-Policy | 5 | Accepts conservative values; warns on missing, legacy, weak, or unrecognized values |
| Permissions-Policy | 5 | Warns on missing, empty, malformed, or wildcard allowlists |

Weights total 100. `PASS` earns full weight, `WARNING` earns half, and `FAIL`/`NOT_CHECKED` earn zero. Fractional totals are rounded to the nearest integer. An untested control is never treated as passing.

## UI

- Replaced the result's eager `Column` list with a `LazyColumn`.
- Added PASS / WARNING / FAIL / NOT_CHECKED and High / Medium / Low / Info labels.
- Each header card expands to show the observed value, impact/risk, and concrete remediation.
- Added weighted score summary, unresolved severity counts, and a severity-first priority recommendation.
- Retained the Neon Pink/Sakura color theme and added authorization reminders.
- Footer explicitly states this is a basic header review, not a full penetration test.

## M18 integration

Both `FAIL` and `WARNING` findings are now persisted with severity, observation, impact, and remediation. `NOT_CHECKED` still keeps the scan marked partial and cannot be interpreted as a fixed finding.

## R8 / Release

No reflection or dynamic class lookup was introduced by M12.1. The project Release build already enables `isMinifyEnabled = true` and `isShrinkResources = true`; the existing QA debug signing remains unchanged. No extra keep rule is required for these directly referenced models and Compose functions.

## Tests added/updated

- Full control set scores 100.
- HSTS minimum age and `includeSubDomains` checks.
- X-Frame-Options accepted values and invalid-value failure.
- XCTO must equal `nosniff`.
- CSP weak directive warning handling.
- Referrer-Policy and Permissions-Policy coverage.
- Permissions-Policy wildcard handling.
- Weighted warning scoring and recommendation priority.
- M18 persists warning findings with concrete remediation.

## Validation limitation

`./gradlew :app:testDebugUnitTest` could not start in the current environment because the wrapper distribution (Gradle 8.13) is not cached and DNS resolution for `services.gradle.org` failed (`UnknownHostException`). Run the unit-test and Release tasks in GitHub Actions or another environment with the wrapper distribution available before treating the APK as build-verified.
