# Patch notes — M18 finding lifecycle + Network Recon / APK / Traffic Shield fixes

Addresses the latest ChatGPT review. Every claim in it was checked against the source first; all
of the ones below were accurate. Work is split in stages, as the review itself recommends — this
patch is stages 1–3 plus one small stage-5 item.

## Stage 1 — M18 finding lifecycle (no Room migration)

Problems confirmed: a clean scan was never stored (`saveBundle` returned on empty findings), so an
old finding could never be recognised as fixed; findings were de-duplicated but never retired; the
scan history cap (200) was silent.

Design: lifecycle is **derived**, not stored. Each scan run now records its module as a
`ProviderResult` (`ScanSources`), and port scans record which ports they positively determined
(`ScanCoverage`, in the provider summary). `FindingLifecycleResolver` (pure, in `:domain`) folds
every scan of one asset into per-issue records:

| Status | Meaning |
| --- | --- |
| ACTIVE | newest scan **from the same module** detects it again |
| RESOLVED | newest scan from that module completed fully, all providers succeeded, and (port findings) the port was actually determined |
| NEEDS_RECHECK | not detected, but the newest scan cannot prove it is gone (partial scan, timed-out port, narrower port list, old scan with no module info) |

- Another module's clean scan never resolves a finding. A timeout is never "fixed".
- Each record carries `firstSeenAt`, `lastSeenAt`, `timesSeen` and a stable fingerprint
  (`category|title`).
- The score counts ACTIVE **and** NEEDS_RECHECK findings; RESOLVED ones drop out. Unknown is not fixed.
- A clean scan is saved only when the asset already has findings (nothing to resolve otherwise), so
  scanning a clean LAN does not fill the database.
- Scans saved before this patch are attributed to their module from the evidence text
  ("Network Recon (M14) ..."), so old findings can still be resolved by a new clean scan.
- History cap raised 200 → 1000 and the screen now says when it is truncated.
- Not done: **ACCEPTED** (user accepts a risk). It needs a user action plus persistence, so it
  deserves its own change with a migration. Not faked here.

## Confidence by evidence (review section 3)

Findings no longer all claim `CERTAIN`. Observations stay `VALIDATED` (they really happened);
confidence now reflects what they prove: dangerous permission granted 0.40, open TCP port and
unguarded exported component 0.70, header missing in the response 0.90. Port descriptions now say the
service name is the usual one for that port, not confirmed. Scores therefore come out lower than
before for the same findings — intended.

## Stage 2 — Network Recon

- Progress counter is `AtomicInteger` (was a plain `Int` bumped by many coroutines).
- Hosts are collected as each probe finishes, so hitting the 25 s budget keeps what was found
  instead of returning an empty list. `NetworkReconReport.completion` is `COMPLETED` or
  `TIMED_OUT`; the screen shows a partial-result warning and never says "no hosts" after a timeout.
- `refusedHosts` shared state removed; each probe now returns OPEN / REFUSED / NO_ANSWER.
  Only a genuine "connection refused" counts as the host answering (before, any `ConnectException`
  did, including "network unreachable").
- Refused ports are stored as `NetworkHost.verifiedClosedPorts`, which is what lets a rescan resolve
  an old open-port finding.
- Cancellation (leaving the screen) still discards the report by design, so there is no CANCELLED
  status to return.

## Stage 3 — APK Intelligence

Provider read/write permissions are judged separately instead of `read != null || write != null`.
`ApkExportedComponent.unguardedOperations` lists `READ` / `WRITE`, and the finding text says which.
A provider with only one direction guarded is now flagged.

## Stage 5 (small piece) — Traffic Shield

The `protect(socket)` result is checked; on failure the DNS relay fails explicitly instead of
sending the query back into the tunnel.

## Not done yet (next rounds)

- Website Audit header **values** (HSTS `max-age`, CSP policy, X-Frame-Options, Referrer-Policy,
  Permissions-Policy; PASS/WARNING/FAIL/NOT_CHECKED).
- Traffic Shield: DNS relay blocking the packet loop (up to 5 s per query), IPv6 DNS, device tests.
  These need on-device testing; not changed blind.
- Home dashboard "Recent activity" wired to Room; M19–M22; CI items (emulator smoke test, SHA-pinned
  actions, dependency locking).

## Tests

New: `FindingLifecycleResolverTest` + `ScanCoverageTest` (`:domain`); new cases in
`AssetRiskAggregatorTest` and `ScanFindingFactoryTest` (`:app`). Existing tests are unchanged and
should still pass (clean first scans are still not stored). Not compiled in the authoring
environment — run CI.
