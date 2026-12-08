# Delivery status — 2026-12-06

The project now has interconnected Spring/PostgreSQL, web/PWA, and Kotlin Android source across all six phases. **This is an implementation checkpoint, not commercial-readiness certification.** No production database, deployment, or physical device has been provisioned/tested.

## Implementation and verification

| Phase | Implemented | Evidence / remaining gate |
|---|---|---|
| 1 Platform | Auth, invitation onboarding, subscriptions, tenant/session security, append-only audit | Spring + embedded PostgreSQL integration CI passed. Admin MFA/passkeys, recovery, operational security review remain. |
| 2 Catalog | Branches, employees/permissions, categories, brands, variants/barcodes, inventory adjustments/transfers/movements, low stock | Connected merchant web UI; server permissions and database tenant constraints. Wider acceptance and load testing remain. |
| 3 Billing | Server-priced transactional checkout, UUID replay protection, split payments, invoices, returns, camera/HID scanning | Spring financial/concurrency tests pass; browser durable checkout test passes with API fixtures. Physical scanners/printers not verified. |
| 4 Operations | Customers/Udhaar/ledgers, suppliers/purchases/payables, expenses/cash movements, summary/profit/valuation, PDF/CSV | Real API-backed web workflows. Accountant acceptance, fiscal/tax certification and comprehensive report reconciliation remain. |
| 5 Offline/native | IndexedDB scoped queue/cache, PWA shell, explicit browser registration; Android Compose/Room/WorkManager source, camera scanning, local receipts/sync | Production PWA disconnect → checkout → reload → reconnect acknowledgement test passes. Android debug/release assemblies and unit tests pass in CI run `47709779478`; physical installation remains untested. |
| 6 Hardware/operations | Web USB/BLE ESC/POS, Android USB/SPP, 58/80mm print layouts, deployment config, encrypted backup scripts | Physical hardware, cash drawer, restore drills, managed deployment, signed release and performance acceptance remain unverified. |

## Latest executed checks

- `npm test`: **22 frontend/unit + 11 embedded PostgreSQL tests pass**.
- `npm run build`: TypeScript + production Vite build pass.
- `npm run lint`: zero warnings/errors.
- Browser production checks (also passing in CI run `47709143259`): desktop sign-in, durable checkout acknowledgement, mobile catalog/theme passed; offline restart/resync passed after fixing shell cache matching. Browser API responses are fixtures, **not a live full-stack test**.
- Spring/PostgreSQL CI passed on commit `2733f5e` (run `47707713240`); Complete CI run `47709779478` on `fde1839` is green: web/database, production PWA browser, Spring/PostgreSQL and Android. Android debug/release assembly, release lint and unit tests pass after fixing Kotlin/PDF/rounding errors and upgrading Fragment to 1.8.6.
- Local Maven/Gradle external artifact TLS access is blocked; GitHub Actions is used for JVM compilation/integration.
- Backups have not been executed or restored. No real hardware test, signed APK, penetration/load test or production deploy has been performed.

## Important guarantees and limits

Sales are persisted locally before upload; immutable request UUIDs survive restarts. Server acknowledgements and conflicts are explicit. Offline stock is provisional, not globally synchronized inventory. Do not clear browser data or uninstall Android with unsynced invoices. Register a browser online in Settings before relying on offline billing. Sign-out and account changes do not silently convert another user's cached data into the current account.

Financial totals and permissions are validated server-side; credit is a receivable, not received cash. Returns append reversals. Database triggers prevent financial/audit row update/delete. Operational migrations therefore require explicit planning rather than editing historical rows.

## Next release gates

1. CI APK artifacts are generated; configure approved API endpoint/environment-based signing and test installation on actual devices.
2. Run web → live Spring → PostgreSQL acceptance including onboarding, inventory, multi-role checkout, returns and offline conflict recovery.
3. Verify camera/HID/USB/BLE/SPP printing and cash drawer on named supported devices.
4. Add MFA/recovery, formal security review, load/concurrency acceptance and backup restore drills.
5. Deploy only with approved secrets, managed PostgreSQL, same-origin API routing, HTTPS and monitoring. No production readiness claim until those gates pass.

## Build artifacts

[Successful verification run](https://github.com/reyyanking110/SmartDukaan/actions/runs/47709779478) publishes `smart-dukaan-android-builds` (20,331,739-byte archive, artifact ID `16012319788`), containing debug/release APK outputs and unit-test reports. The release is unsigned without signing secrets; the default API hostname is intentionally invalid. This sandbox cannot download the artifact because the redirected blob host is outside its network allowlist; download it from GitHub Actions. Do not represent this as a configured production APK.

## Final release-readiness audit update

**Decision: NO-GO for production.** [RELEASE-CHECKLIST.md](RELEASE-CHECKLIST.md) supersedes historical checkpoint wording where it conflicts. [DEPLOYMENT.md](DEPLOYMENT.md) is the consolidated runbook; no live deployment or restore is claimed.

Audit fixes committed: paid-credit refunds/negative debt prevention; tax-exclusive profit and cumulative return tax; purchase tender retention (new Flyway V4); actor-bound idempotency replay; stale offline identity clearing; serialized administrator bootstrap; cashier credit-limit authorization; WebUSB short-write handling; generated deployment cache/HSTS policy. Existing workflows are preserved; no test was disabled.

Latest local rerun: **27 frontend/unit, 11 PGlite, 2 deployment tests pass**, TypeScript/Vite build passes, lint has zero warnings/errors, **4 production-browser fixture tests pass**. npm audit reports zero advisories. Backup shell syntax passes, not a real backup/restore. Local Maven/Gradle attempts still fail TLS artifact downloads; CI is used for those toolchains. Docker/adb/pg_dump/age are not installed.

The current Spring suite has **19 integration + 3 decimal + 2 idempotency-hash tests**, including paid-credit refund, another-actor replay rejection, split bank/cash/expense/profit, subscription expiry, bank purchase method, concurrent bootstrap and fractional tax returns. Current audited CI run results will be appended after completion, rather than inferred from previous green runs.

Cloud metadata was read only. Supabase returned existing projects, none explicitly approved/selected as this app's production database. Vercel search `dukaan` returned no project in the queried scope. No cloud project, credentials, schema, deployment, signing key or backup was created/changed.

PR #1 is already merged (verified with GitHub); audit fixes are on the existing `arena/9c52b242-smartdukaan` branch and need a new PR for outstanding commits. The final delivery response records that PR and exact final commit.

Audit CI run [47794363813](https://github.com/reyyanking110/SmartDukaan/actions/runs/47794363813) is green on `dce8d46`: web/database, browser/PWA, Spring/PostgreSQL and Android. This includes fractional tax reversals and cashier credit authorization. The subsequent `fbb0dd9` adds cross-JVM canonical/legacy idempotency-hash coverage and needs its own final verification below.

## Controlled staging preparation

Merged audit baseline confirmed: tested head `34af6a08c79af9849fbe58534f29eebd1caf1ecc`, merge `7987634e2ae5d257c54d833d02832e3a980b9d0a`; PR #2 is merged and its CI finished green. No production deployment followed.

Prepared on the existing session branch (branch changes are not supported by this session): externally signed staging APK variant/workflow with endpoint/certificate checks; isolated application ID; strict staging DB profile/role template; health/correlation JSON telemetry and generic errors; private ingress admin MFA/rate-limit blueprint; opt-in audited operator recovery; security-scan workflow; synthetic V1→V4 upgrade and actual HTTP onboarding tests.

Local results so far: 27 frontend/unit + 15 infrastructure tests pass (11 clean-schema constraints, 2 deployment configuration, 1 upgrade preservation/immutability, 1 ingress policy); web build/lint pass, zero lint warnings. YAML syntax parses for new workflows/profile. JVM/Android changes are under CI verification; an initial Gradle URI namespace error was fixed, not suppressed. Final CI evidence is appended after execution.

**Not completed:** no approved staging API URL, DB/TLS/identity-provider configuration or signing secrets were supplied; no signed staging APK, signature/checksum verification, installation, staging deployment, actual PWA install, physical hardware, managed backup/restore or external MFA test. The manual signing job is intentionally not dispatched with invented values. Android dependency scanning and broader operational/security gates remain. See STAGING-ACCEPTANCE.md for supplied-secret names and installation/upgrade evidence requirements.

Staging verification progress: synthetic manager provisioning/assigned-branch operation, operator recovery, telemetry redaction and real PostgreSQL restricted-role checks pass Spring CI. Actual HTTP onboarding (not browser fixtures) now exercises the embedded server's health/correlation header, admin login/shop creation, owner forced password change, session cookie and forbidden admin access. The current JVM suite contains 23 integration tests plus 9 focused unit tests. Reference Android debug/release builds pass on `5cda796`; later changes additionally test that staging refuses missing signing secrets. Signed staging/real HTTPS installation remains blocked.

The new dependency/image scans executed and FAILED on HIGH/CRITICAL findings (rather than being ignored): initially Tomcat/Jackson, then Boot/PostgreSQL-driver and additional Tomcat findings. Updated to Boot 3.5.16, Tomcat 10.1.59, Jackson BOM 2.21.9, PostgreSQL JDBC 42.7.15 and patched runtime OS packages; final scan and full compatibility reruns are pending. No clean scan is claimed until the final jobs finish. An unavailable Trivy action tag was replaced with a verified commit-pinned v0.36.0 action. Superseded verification runs are now cancelled to avoid duplicate push/PR Android builds; final-commit jobs are still mandatory.

Current staging security gate is **BLOCKED**, not green: scan run `47799669456` reports CRITICAL `CVE-2026-47884` and `CVE-2026-47890` in Spring WebMVC 6.2.19, with fixed version 7.0.9 reported by the scanner. The Boot 3.5 dependency line remains affected; do not assume a major framework migration or a backport is compatible without a separate tested remediation. No finding was suppressed. Earlier Tomcat/Jackson/JDBC/runtime-OS findings no longer appear in that scan. A proposed Tomcat 10.1.63 tag was unavailable from Maven Central; the build now uses published 10.1.59. Functional test results are independent of this failing security admission gate.

### Completed staging preparation verification

Code verification commit `85069c1ac174d2a5bce65a9297cd59650929de67`:

- [Functional CI 47800239825](https://github.com/reyyanking110/SmartDukaan/actions/runs/47800239825): **SUCCESS** for web/database, browser/PWA, Spring/PostgreSQL and Android. Android's debug/release assembly and unit tests pass; the separate negative check confirms missing signing material is rejected for staging. This does not generate a signed staging APK.
- JVM source suite: **23 integration + 9 focused unit tests**. Includes real HTTP onboarding, operator recovery, manager permissions and actual restricted PostgreSQL role checks; HTTPS/provider MFA/managed-DB TLS remain untested.
- Local verification: **27 Vitest + 15 infrastructure tests**, build/lint and **4 production-browser API-fixture tests** pass. YAML parses; no failed functional test was removed.
- [Security CI 47800239745](https://github.com/reyyanking110/SmartDukaan/actions/runs/47800239745): npm audit **SUCCESS**; backend SBOM and image scans **FAIL** on the two documented CRITICAL Spring WebMVC findings. Security admission remains blocked.
- Reference APK artifact (unsigned release/placeholder production endpoint, NOT signed staging): run `47800239825`, `smart-dukaan-android-builds`, artifact ID `16050931638`. Signed staging artifact: **NONE** (secrets/endpoint not supplied, manual job not dispatched).

PR #3 contains staging preparation only; no merge or deployment performed by this session. The final documentation commit is recorded in the delivery response. Session branch remains fixed; creating a different branch is not supported here. Source/profile/gateway preparation is complete for review, but **staging exposure and production release remain NO-GO** pending vulnerability remediation and the external configuration/acceptance gates.

## WebMVC remediation completed in CI (supersedes prior two-Critical scan snapshot)

Authoritative advisory analysis and before/after results: [DEPENDENCY-UPGRADE-REPORT.md](DEPENDENCY-UPGRADE-REPORT.md). Vendor fixes on the existing line require enterprise Framework 6.2.20; the public, tested upgrade is coordinated **Boot 4.0.10 / Framework 7.0.11 / Security 7.0.9 / Tomcat 11.0.27**, not a Spring 7 override inside Boot 3. Jackson 2 compatibility preserves existing wire/decimal/idempotency contracts; protected BCrypt hooks preserve stored credentials. Boot 4 Flyway starter restores automatic V1–V4 execution.

On `c860ec9b0e11cdfd56ab64424c21c3f8ccb98d2c`, full CI **47896692985 SUCCESS** (all four jobs); security CI **47896693043 SUCCESS** (Maven, Android runtime, actual container and npm). No HIGH/CRITICAL findings reported in those scans. JVM suite now **37 tests (24 integration + 13 focused)**, including XSLT traversal, SSE fragment newline injection, Jackson converter/REST-only surface, legacy decimal hash and password compatibility regressions. Existing tests were retained. Local 27 web + 15 infrastructure tests, build, lint and 4 browser fixture tests pass. Final documentation/unused-property cleanup is followed by fresh CI; see PR #3 for the final commit's check results.

Earlier failing security/functional run descriptions above are historical evidence, not the current candidate verdict. A vendor/GitHub severity discrepancy is documented without changing scanner gates. Current source is fixed for both targeted CVEs; independent review, lower-severity/tooling assessment, approved external staging endpoint/database/TLS/MFA, signing/install/upgrade, real devices, restore and live acceptance still block release. No staging or production deployment has occurred.

## Final post-upgrade review — waiting for approval

[FINAL-POST-UPGRADE-REVIEW.md](FINAL-POST-UPGRADE-REVIEW.md) records the final review of code `586a8b7`. Both CI runs `47898619704` / `47898620495` were rechecked: all four functional and all four security jobs SUCCESS. All 37 backend tests remain enabled. All 56 endpoint method/path pairs are unchanged against pre-upgrade; Flyway V1–V4 are byte-for-byte unchanged against merged PR #2. Source/client/auth review, synthetic database/history-format regressions and current-tree/reachable-history secret scanning found no new blocking code regression or actual secret/key. Local npm tests/build/lint pass again.

This is documentation-only follow-up. Exhaustive live endpoint/client compatibility, actual historical snapshot restoration, managed infrastructure/MFA, signed APK/device install and the operational release gates remain NOT VERIFIED/BLOCKED. Artifact downloads from the sandbox's external blob host still fail; CI status/upload identities and source test count are verified, not local XML re-execution. PR #3 stays draft/open/unmerged pending explicit human approval. No deployment performed.

## PR #3 merged — final main verification

User-authorized PR #3 merge is complete: main **`80a8b19a195b1f933e300719878e82a2dea1e3b7`**, identical tree to verified PR head `02eb613`. Working tree clean after merge. Post-merge functional CI **47905876253 SUCCESS** and security CI **47905876229 SUCCESS**, all four jobs in each. Earlier waiting-for-merge notes are historical. See [POST-MERGE-RELEASE.md](POST-MERGE-RELEASE.md) for exact evidence and Android artifact link.

Main reference Android artifact **16097148709** (`smart-dukaan-android-builds`) is available, but **no staging APK exists**: protected environment/approved endpoint/external signer inputs remain missing; signed workflow was not dispatched. Staging guards remain intact. No deployment, destructive database operation or protected staging/release signing was performed. Post-merge documentation is committed on the session branch for follow-up review, not directly pushed to main.

## Private Super Admin setup follow-up

Inspected startup bootstrap and Android API configuration. Existing bootstrap already serializes first-admin creation and forces password replacement; it does not provide default credentials or reset existing admins. Added input bounds/email validation, a private local credential-file generator and end-to-end bootstrap/auth/one-time regressions. See ADMIN-SETUP.md. Actual backend admin count and installed APK identity remain UNKNOWN: no approved backend/database or installed APK was supplied. Reference CI APK uses a reserved `.invalid` API and cannot authenticate against a real server. No live DB connection, deployment or real setup secret generation performed. Private setup-tool unit tests pass locally; backend integration additions require current-head CI confirmation.

Android role-boundary finding: `Repository.remember()` explicitly refuses SUPER_ADMIN and directs platform administrators to the web console. Correct onboarding is private Super Admin setup → web console password replacement → create shop/owner → shop account login/password replacement in Android. No native platform-administration feature was removed or bypassed.

## PR #5 full-review fixes

Hardened local private setup: reject getpass echo fallback/noninteractive execution, constrain unquoted env-file email values, validate owner/private directory and anchor exclusive file creation to its descriptor. Added failure/symlink/shell-character tests (5 Python tests pass locally), inactive-admin no-replacement integration regression and redacted credential record rendering. Exact private operator checklist and Android web-admin/shop-login distinction documented in ADMIN-SETUP.md. Current-head CI rerun pending at commit time; live admin/backend/installed artifact remain unidentified, not verified. No real secrets generated, deployment, merge or live DB mutation performed.

## Consolidated staging-readiness preparation

Verified latest remote main `e73951d38d239ae5bb81e37eb9f239e7ad79628a` (PR #5 merge), main functional run `48143688237` and security run `48143688389`: all jobs SUCCESS. Inspected documentation follow-up `a75f150` (PR merge-state wording only); session branch application/workflow files match main, earlier differences are admin-setup documentation. Added STAGING-READINESS.md with exact non-secret approval packet, private input handoff, backend/PostgreSQL/Flyway/TLS/proxy/web/signing prerequisites and physical/live acceptance gates. Preparation only: no infrastructure discovery/access, deployment, credential generation, signing-key creation, DB operation or production modification performed. Secret values must be supplied only through approved secret stores. Execution remains blocked pending selected targets, explicit scoped approvals, external inputs and operational acceptance.
