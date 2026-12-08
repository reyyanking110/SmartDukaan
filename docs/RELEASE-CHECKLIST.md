# Final release-readiness audit — 2026-12-06

## Decision: NO-GO for production

The implementation is suitable for further staging acceptance, **not unattended commercial operation**. Passing unit/integration/build jobs does not establish device compatibility, regulatory compliance, recoverability or a secure production deployment. No certification is implied.

Audit baseline: `84893d9`. Fixes: `34e31af`, `535355b`, `aee2b25`, `ab9072e`, `3461d12`, `dce8d46`, `fbb0dd9`. The final documentation commit and PR are recorded in the delivery response. See STATUS.md for the final CI run reference.

## Scope and evidence boundaries

Reviewed the tracked application, migrations, tests, CI, Docker/environment configuration and backup source (Spring controllers/services/security, SQL V1–V4, React/PWA, Kotlin/Room/WorkManager/OkHttp, scanner/printer transports). This is a source review and regression audit, not an independent penetration test or exhaustive proof of every path.

| Workflow | Evidence | Outstanding acceptance |
|---|---|---|
| Product creation/barcodes | Spring product helper creates real records; barcode lookup assertion, SQL tenant/unique constraints; catalog browser fixture | Duplicate-barcode UX, long catalogs, archive/reuse policy, real scanner |
| Stock receiving/adjustments | Spring opening/weighted-average purchase assertions; negative inventory rollback/race tests | Large-data performance, damage/stock-count procedures |
| Multi-branch stock | Idempotent transfer verifies destination stock and single application; tenant/employee branch tests | Cross-device branch transfer soak test |
| Sales/discount/tax | Server repricing, decimal unit tests, stale-price/oversell rollback; cash/bank split test | Tax/fiscal jurisdiction and accounting approval |
| Purchase/supplier payments | Weighted average and payable/payment integration; bank method retained by V4 | Supplier invoice reconciliation, bank-account statements, supplier returns not implemented |
| Credit/returns/refunds | Credit-not-cash, immutable original sale, restock/over-return rejection; paid-credit refund regression | Multiple invoices/payment allocation accounting policy; partial return edge-case acceptance |
| Ledgers/expenses/profit | SQL/transaction assertions; expense/report regression excludes tax from profit | Accountant reconciliation, period close, formal general ledger not implemented |
| Subscription/permissions | Expired subscription denies catalog/checkout; cashier finance/stock denial, tenant isolation; existing branch/device limit checks | Role-by-role full endpoint matrix and concurrent quota/downgrade tests |
| Offline browser | Persistent queue/restart, multiple failures/recovery, immutable payload/UUID, duplicate prevention and conflicts; production-browser offline reload/reconnect | Real backend disconnection/acknowledgement-loss cross-client tests; storage eviction/device loss |
| Offline Android | Room transactions/WorkManager source reviewed; JVM money tests/builds | Room instrumentation, process death, reboot, doze and real server retry recovery **not executed** |
| Hardware | Printer escape sanitization unit tests; real adapters in source | Camera/HID/BLE/SPP/USB/drawer/58–80mm physical tests **not executed** |

## Confirmed findings fixed

| ID | Priority | Defect and remedy | Regression |
|---|---|---|---|
| FIN-01 | High | A return after a later customer payment could reverse already-collected credit and leave negative debt. Cap credit reversal by locked current customer debt; refund the remainder. | `returnAfterCustomerPaymentRefundsCollectedMoneyWithoutNegativeDebt` |
| FIN-02 | High | Tax-inclusive sale totals inflated gross/operating profit. Exclude collected tax and reverse returned tax using cumulative per-line rounding. Gross sale totals remain available separately. | `barcodeTransferBankSplitExpenseAndExpiryAreEnforced`; needs accountant sign-off |
| FIN-03 | High | Initial purchase tender method was discarded, losing bank/card payment classification. V4 adds nullable method, new purchases persist it; unknown historical methods are not fabricated. | `bankPurchaseRetainsPaymentMethodWithoutInventingCash` |
| SEC-01 | High | An idempotency hit returned a cached result before action-level authorization, allowing another authorized same-tenant actor with the exact payload/key to replay it. Replay now requires original audit actor/reference. | `anotherActorCannotReplayACommittedReturn` |
| SEC-02 | High | Explicit server session rejection left the previous offline identity available for a later disconnected restart. Clear the identity after 401/403, privileged or mandatory-password-change login; keep all pending financial records. | App revoked-session and offline identity regressions |
| SEC-03 | High | Concurrent initial instances could both pass the no-admin check. Bootstrap now uses a transaction-scoped PostgreSQL advisory lock. | `concurrentBootstrapCreatesOnlyOneAdministrator` |
| SEC-04 | High | Cashier customer creation accepted arbitrary credit limits despite restricted credit editing. Cashier-created records now require zero limit; web form hides the unauthorized field. | Existing tenant/employee integration test extended |
| HW-01 | Medium | WebUSB ignored short successful writes and could truncate receipts. Continue at bytesWritten, reject stalled/invalid writes. | Two transport mocks; **not physical printer evidence** |
| SYNC-01 | High | Party-payment hashing depended on Map.of iteration order, which varies across JVM launches. Canonicalize map keys for new hashes and accept both historical two-key payment permutations without mutating old records. | `IdempotencyHashTest` verifies stable hash, historical compatibility and changed-payload rejection |
| OPS-01 | Medium | Generated deployment config had no explicit SW revalidation/API no-store/HSTS policy. Add those headers and origin/routing tests. | `infrastructure/deployment.test.mjs` |

Audit regression test correction: two invoices can share the same creation millisecond. A new test initially assumed stable order for tied timestamps and failed in CI. It now asserts immutable payloads by UUID and still checks both uploads and recovery; no failing test was disabled.

## Tests and limitations

Executed locally: 27 Vitest tests; 11 PGlite migration/constraint tests; 2 deployment configuration tests; production web build; lint (zero warnings/errors); 4 production-browser tests against API **fixtures**; npm dependency audit (zero reported advisories); backup shell syntax check. See STATUS.md for final rerun results.

Spring CI executes real Spring/MockMvc against embedded PostgreSQL, not JavaScript mocks: 19 integration tests plus 3 Amounts and 2 idempotency-hash tests after the audit additions. Android CI runs debug and release assembly, fatal release lint and JVM unit tests. CI success must be checked for the audited commit, not inferred from an earlier green run.

Local Maven and Gradle execution were attempted again: Maven parent POM and Gradle distribution downloads fail with TLS/SSL EOF under sandbox network restrictions. Docker, adb, pg_dump and age are absent locally. No local JVM success, emulator/phone installation or backup restore is claimed. Physical tests and deployment were not simulated and reported as real.

## Mandatory remaining release gates

- [ ] Administrator MFA/passkeys and secure credential recovery/delivery, with operator procedures.
- [ ] Independent tenant/branch/role penetration review, rate/request-size controls at the edge, dependency scans for Maven/Gradle and container images (npm audit does not cover these).
- [ ] Approved production/staging database and backend hostname; no target inferred from unrelated connected projects. Supabase project metadata was listed read-only; no app database was selected or altered. Vercel search `dukaan` returned no projects in the queried scope. This does not prove absence under all teams/names.
- [ ] Clean/upgrade Flyway V1–V4 staging test, least-privilege DB grants and no public Supabase Data API access; production backup before migration.
- [ ] Full deployed browser + Android → Spring → PostgreSQL acceptance including lost acknowledgement, multiple queued sales, revoked/expired users, conflicts, stock discrepancies and recovery after crashes.
- [ ] Signed release rebuilt with real HTTPS API endpoint; validate signature/checksum, supported OS installs (minSdk 26), upgrades, camera/permissions and Room persistence. Default CI release is unsigned and deliberately points to an invalid endpoint.
- [ ] Exact named scanner/printer/drawer compatibility matrix and physical 58/80mm receipt review. USB/Bluetooth HID scanners use keyboard input, not an independently certified scanner protocol. Android SPP differs from browser BLE.
- [ ] Encrypted backup/isolated restoration/reconciliation drill with measured RPO/RTO, off-site retention and key recovery. Shell syntax is not a successful restore.
- [ ] Monitoring/alerts, secret rotation, session/rate-limit retention, incident response, log redaction and disk/resource limits.
- [ ] Accountant sign-off: tax-exclusive revenue, COGS/restock/losses, cross-branch shared party ledgers, unallocated customer payments, tax/period policy and bank reconciliation. Party balances are business-wide, not branch-private; do not deploy if your policy requires branch-private customers/payables without changing that model.
- [ ] Data-loss procedures: unsynced payloads must never be cleared. Browser eviction/uninstall/device loss are not solved by an app-shell service worker. Conflicts are retained but require manual operational resolution; the server conflict_records table is not a complete resolution workflow.
- [ ] Performance/load and accessibility/manual responsive acceptance on target hardware and production-like data.

## APK locations

Known green pre-audit run: https://github.com/reyyanking110/SmartDukaan/actions/runs/47709779478 — artifact `smart-dukaan-android-builds` (artifact ID `16012319788`). Every successful current workflow uploads:

- `apps/android/app/build/outputs/apk/debug/*.apk`
- `apps/android/app/build/outputs/apk/release/*.apk`
- `apps/android/app/build/test-results/testDebugUnitTest/*.xml`

Use the final green audit run in STATUS.md for the preferred artifact. Download via GitHub Actions or `gh run download RUN_ID -n smart-dukaan-android-builds -D android-artifacts`. Blob download redirects are blocked in this sandbox; no APK was installed here. No APK binaries or credentials are committed.

## Release procedure

Follow DEPLOYMENT.md in order. Do not merge an unverified commit, erase pending data, bypass fatal lint/tests, disable integrity triggers, run migrations on an unapproved database or treat an unsigned placeholder-endpoint APK as deployable. Release owner must attach evidence and approve every unchecked gate before changing the NO-GO decision.

## Controlled staging preparation update

New implementation is documented in [STAGING-ACCEPTANCE.md](STAGING-ACCEPTANCE.md) and the staging section of DEPLOYMENT.md. V1–V4 are preserved. Prepared: separate fail-closed signed staging variant/workflow, TLS/permission-enforcing backend profile, private-gateway MFA/rate-limit template, allowlisted JSON request telemetry, disabled-by-default audited operator recovery, synthetic schema-upgrade and real-HTTP onboarding tests, and dependency/image scan workflow.

These are not equivalent to completed release gates. Still blocked: approved staging hostname/database/CA/network; supplied protected signing secrets/certificate fingerprint; actual signed APK/signature/checksum; device installs/upgrades and hardware; configured/verified MFA provider; live least-privilege PostgreSQL/HTTPS/ingress validation; installed-PWA and cross-client acceptance; independent security/Android dependency scans; backup restoration; monitoring and accountant/performance/a11y sign-off. Operator recovery does not replace a full secure break-glass/self-service recovery program. No production deployment is authorized.

Staging scan admission also requires the **final** backend SBOM/image scans to pass after the Boot/Tomcat/Jackson/JDBC/runtime-OS remediation. Original HIGH/CRITICAL scan failures are recorded in STATUS.md. Do not use an older green functional build as evidence that its dependencies are clean. Native Android dependency vulnerability coverage and independent review remain open even if these backend scans pass.

**Explicit current blocker:** the executed backend SBOM and built-image scans still report CRITICAL Spring WebMVC 6.2.19 findings `CVE-2026-47884` / `CVE-2026-47890` (scanner fixed version: 7.0.9). An approved compatible framework upgrade/backport and rescan is required before exposing staging. Boot 3.5.16 passing functional tests is not remediation for those findings. They remain failing gates, not accepted risk or ignored tests.

Completed staging code verification: functional run [47800239825](https://github.com/reyyanking110/SmartDukaan/actions/runs/47800239825) passes all four jobs on `85069c1`, including absent-signing rejection. Security run [47800239745](https://github.com/reyyanking110/SmartDukaan/actions/runs/47800239745) remains failing on the explicit critical findings; npm audit passes. This split result is intentional evidence, not an all-green release claim. No staging or production deployment, signed staging APK, device installation or restore drill is claimed.

### Spring WebMVC remediation review

- [x] Vendor and GitHub advisories compared; exact baseline 6.2.19 falls within affected ranges.
- [x] Enterprise 6.2.20 vs public 7.0.9+ availability documented; no unsupported Spring 7-on-Boot-3 override.
- [x] Coordinated Boot 4 candidate includes Flyway, Security, servlet/test imports and Jackson compatibility adjustments.
- [x] Added XSLT path rejection, SSE newline injection, legacy password and decimal/idempotency compatibility regressions.
- [x] Added independently gated Gradle-resolved Android runtime scanning alongside Maven and image scans.
- [x] Code CI `47896692985` and security scans `47896693043` pass all jobs on `c860ec9`; artifact identities and before/after outcomes recorded in DEPENDENCY-UPGRADE-REPORT.md. Final report/property-cleanup commit must also retain green checks.
- [ ] Independent upgrade/security review and all external operational acceptance gates remain required; no deployment is authorized by a green scanner alone.

The earlier WebMVC 6.2.19 critical-finding block is **historical**, superseded by the tested Boot 4/Framework 7 remediation above. Do not reopen staging just because these scanner gates pass: independent review and the existing signing, infrastructure and operational acceptance checkboxes remain mandatory.

## Final post-upgrade review — approval pending

See [FINAL-POST-UPGRADE-REVIEW.md](FINAL-POST-UPGRADE-REVIEW.md) for scope, endpoint/database compatibility, secret-scan triage and remaining gates.

- [x] Reviewed `586a8b7`: all 56 application HTTP method/path pairs unchanged; auth/controller and client contracts preserved in source and tested scope.
- [x] Confirmed V1–V4 byte-for-byte unchanged from merged baseline; synthetic upgrade/retention, existing PostgreSQL integration and legacy hash/password regressions pass.
- [x] Reconfirmed final code CI `47898619704` and all security jobs `47898620495` SUCCESS on the same reviewed SHA; 37 backend tests remain enabled.
- [x] Scanned tracked files and all unique text blobs in reviewed branch history; findings classified as synthetic tests or npm checksums, no real secret/signing-key finding identified.
- [ ] Explicit human approval to merge PR #3 (still draft/open; not merged).
- [ ] All operational release blockers in the final review, including historical snapshot restore/upgrade drill and real hosted/device acceptance. Source compatibility is not exhaustive live acceptance.

This review changes documentation only. It neither authorizes deployment nor claims unperformed tests passed.

## Authorized PR #3 merge and post-merge preparation

The operator authorized merge only after green current-head checks and final diff review. No deployment or destructive database operation is authorized. Verification now also supports explicit manual reruns; security scans run on main pushes as well as pull requests. A startup-only failure on the documentation head was not accepted as a green check; fresh current-head runs are required before merging.

Android staging preparation remains fail-closed: `assembleStaging` requires external signing configuration and an approved HTTPS API. Do not generate keys, substitute a debug signer or publish the reference release as staging. Intended signed artifact is `smart-dukaan-signed-staging`, containing `app-staging.apk`, `signature.txt` and `app-staging.apk.sha256`. Until approved variables/secrets exist and the protected manual workflow succeeds, there is **no staging APK artifact**. Existing unsigned reference APKs are not a staging release.

### Merge complete; staging release still input-blocked

- [x] PR #3 merged with normal merge after current-head green functional/security verification and final diff review.
- [x] Main merge `80a8b19a195b1f933e300719878e82a2dea1e3b7` verified; clean tree after merge; main tree equals checked PR head.
- [x] Main functional run `47905876253` and security run `47905876229` SUCCESS, all jobs.
- [x] Registered staging build workflow/procedure and fail-closed missing-signing behavior verified; no signing bypass.
- [ ] Approved staging environment/API/signing secrets/fingerprint/version code, then successful protected build and device acceptance. **No staging APK yet.**

[POST-MERGE-RELEASE.md](POST-MERGE-RELEASE.md) contains exact reference APK artifact location (`16097148709`), expected staging outputs and remaining operational gates. No staging/production deployment or destructive database operation authorized/performed.

## Consolidated staging approval packet

Use [STAGING-READINESS.md](STAGING-READINESS.md) for the current complete prerequisites, exact runtime/Flyway/web/Android settings, approval boundaries and synthetic acceptance matrix. Verified source baseline is main `e73951d38d239ae5bb81e37eb9f239e7ad79628a`, with main functional/security workflows `48143688237` / `48143688389` green. Inspected `a75f150`: documentation-only PR-state correction. No staging target/private secret/signing input or live acceptance is inferred from these checks. All execution gates in the staging checklist remain pending user/operator approval; production is out of scope.
