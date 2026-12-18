# FP-ERROR404-Native — M12.2–M12.7 Passive Website Audit

## Scope

This patch extends only the existing `app/.../ui/webaudit/` feature package and its unit tests. It does not change the Room schema, migrations, Gradle wrapper, version catalog, dependencies, CI workflows, or other application modules.

## Added modules

- **M12.2 TLS Inspector** — captures certificate subject, issuer, validity dates, days until expiry, SANs, negotiated TLS protocol and cipher suite. Trust and hostname match are reported separately. HSTS checks expose `max-age`, `includeSubDomains`, and `preload` observations.
- **M12.3 DNS & Email** — Cloudflare DNS-over-HTTPS JSON queries for A, AAAA, MX, TXT, CAA, DMARC, SPF, and common DKIM selectors. DKIM selector discovery is explicitly heuristic; DNSSEC reflects the resolver's `AD` flag.
- **M12.4 Cookie Auditor** — parses each `Set-Cookie` value and evaluates `Secure`, `HttpOnly`, `SameSite`, `__Host-`, and `__Secure-` requirements.
- **M12.5 Header Deep Analysis** — expands CSP checks for `unsafe-inline`, `unsafe-eval`, wildcard sources, and missing `frame-ancestors`, `base-uri`, and `object-src`; reviews CORS, COOP, CORP, COEP, disclosure headers, and redirect chains.
- **M12.6 Passive Recon** — reads `/.well-known/security.txt`, `/robots.txt`, HTML title, and the meta generator tag. Sensitive robots paths are keyword heuristics, not proof of an exposed resource.
- **M12.7 Grading & Remediation** — grade bands A+ through F, per-category scores, JSON/Markdown export, and copyable Apache, Nginx, Cloudflare, and Express/Helmet examples.

## Guardrails

- An explicit authorization checkbox is required before scan execution.
- Private, loopback, link-local, local, and reserved targets are blocked by default; Lab mode allows isolated private targets. Unspecified and multicast addresses remain blocked.
- HTTP page requests are not sent; page inspection requires HTTPS on standard port 443. Only read-only GET requests are used.
- HTTP requests use 10-second connect/read/write/call timeouts, one in-flight request at a time, a maximum of five redirects per URL, DNS-pinned destinations rechecked at each hop, and a bounded response sample (256 KiB for the landing page; 64 KiB for metadata files).
- Redirect credentials, non-HTTPS redirects, and nonstandard destination ports are rejected.
- DoH is skipped in Lab mode to avoid sending lab hostnames to a public resolver.

## Storage compatibility

The original `WebAuditReport` continues through the existing `ScanFindingFactory.saveWebAuditFindings(...)` Room pipeline. Advanced metadata is carried in an optional in-memory report field; no Room entities or migrations are changed.

## Verification

New unit tests cover cookie flags/prefixes, CSP parsing, HSTS parsing, passive recon heuristics, localhost/private-IP handling, category scoring, and grade bands. The Gradle wrapper and CI configuration are unchanged. Build/test execution remains unverified in the current environment because Gradle 8.13 could not be downloaded from `services.gradle.org` (DNS/network unavailable).
