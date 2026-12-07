# PR #3 — final post-upgrade review

## Decision

**Code/CI review: no new blocking regression identified in the reviewed scope. Merge: awaiting explicit human approval. Deployment: NOT approved.** PR #3 remains draft/open and must not be merged automatically.

Reviewed code: `586a8b7c6f332c240c9452f7c56a142c84a2475a`, compared with pre-upgrade `14adba78c6a76ade98d9cc1e9ba7a40f42e79a71` and merged PR #2 baseline `7987634e2ae5d257c54d833d02832e3a980b9d0a`. This review adds documentation only; it does not alter the tested application. See the PR checks for the documentation commit's reruns.

## 1. Spring Boot 4 / Framework 7 migration

Verified the complete application migration diff:

- Boot **4.0.10**, Framework **7.0.11**, Security **7.0.9**, Tomcat **11.0.27**, Java **21**; coordinated dependency management, not Framework 7 inside Boot 3 or Tomcat 10 inside Boot 4.
- Dedicated WebMVC starter/test module and relocated auto-configuration imports compile in CI. Security's default generated-user auto-configuration stays excluded.
- Dedicated Flyway starter enables Boot 4's modular migration auto-configuration. Tests previously detected its absence; the failure was fixed, not disabled.
- Jackson 2 compatibility module resolves **2.21.8**; `spring.jackson2.time-zone=UTC` and the explicit `jackson2` preferred HTTP converter retain the existing wire format. Integration test verifies that MVC uses the injected legacy mapper. Boot-managed Jackson 3 dependencies are not mistaken for a wire-format migration.
- Security 7's protected BCrypt hooks preserve SHA256-hex prehashing followed by cost-12 BCrypt. Legacy-format/Unicode password regression passes.
- springdoc upgraded **2.8.6 → 3.0.3** for Boot 4. Documentation remains disabled by default/staging. Enabled Swagger/OpenAPI rendering has not been separately exercised; validate before enabling it in an environment.
- No financial/business-service changes, schema migrations or client transport changes introduced by the upgrade.

**Maintenance follow-up:** Jackson 2 compatibility is deprecated upstream, with planned removal in Boot 4.3. A later Jackson 3 migration must retain historic idempotency hashes and decimal/wire contracts. This is a maintenance risk, not an unresolved scanner-reported Critical CVE.

## 2. API and authentication compatibility

Compared all application request-mapping annotations before/after: **56 expanded HTTP method/path pairs unchanged** (including route aliases). Catalog, platform, retail and credential-recovery controllers, retail service/access logic and client transport files are unchanged. Authentication controller endpoint bodies are unchanged; only password-encoder extension hooks were adapted.

The preserved contract includes `/api/v1`, JSON request bodies, `sd_session` HttpOnly cookie (`/api`, SameSite=Strict, Secure in staging), `X-CSRF-Token`, `Idempotency-Key`, UUID identities, role/tenant checks, profile fields and error `message` payloads. REST-only mapping/converter regression passes. Password-change/logout remain void successful responses; clients support empty responses. No new public registration, recovery or bypass route was added.

Passing test coverage includes login failure/CSRF rejection, forced password change and session revocation, super-admin shop provisioning, owner/manager/cashier and tenant/branch permissions, suspension, operator credential recovery and rate limiting, plus actual embedded-server HTTP onboarding/cookies/health. Recovery remains disabled by default; external admin MFA is still an undeployed ingress/provider integration, not native completed MFA.

**Boundary:** unchanged source routes and passing suites do not constitute exhaustive live contract tests of every endpoint/status/payload combination. Logout, managed-provider MFA, browser cookie behavior through the final HTTPS proxy and optional enabled OpenAPI UI need environment-specific acceptance. No universal live-API compatibility claim is made.

## 3. Database and historical data

V1–V4 are byte-for-byte identical to the merged baseline. SHA-256 checks:

| Migration | SHA-256 |
|---|---|
| V1__identity_platform.sql | `0efcc93fdbef34c7fec4408e9651cf3c9d54107656407cd4181f59b1b4941a3f` |
| V2__retail_operations.sql | `aa39690f56ba5e7e3794f016294fb016caca68ef8073fc65fc473625a6efc633` |
| V3__retail_integrity.sql | `340a16930d75c5aaec92ce0bf3f96ecf2d952e3ebd6354d3705ba2c86a8ec728` |
| V4__purchase_payment_method.sql | `eaed18285e8a22acdb6ffc6e2ea97d1999264464459c086774d2cfce746a4e27` |

CI Spring tests execute Flyway against embedded real PostgreSQL. Infrastructure's synthetic PGlite V1→V4 upgrade test retains an existing tenant/user and checks added schema/audit immutability. Financial integration tests cover returns, debt, fractional amounts, inventory/concurrent writes and idempotency. Literal pre-upgrade JSON/hash and historical password-format tests pass after migration. Staging retains separate migration/runtime identities, verified-TLS policy, no automatic baseline and no Flyway clean.

**Not verified:** restore of a real historical database/backup, actual deployed Flyway schema-history checksums, managed PostgreSQL version/CA/role grants, retained client sessions across a real rolling upgrade, dataset-scale performance or disaster recovery. No real customer data was imported. A synthetic production-like snapshot restore/upgrade/rollback drill is still required before deployment; do not assume source checks alone prove every historical data condition.

## 4. CI and regression evidence

Both workflows below target reviewed code SHA `586a8b7c6f332c240c9452f7c56a142c84a2475a`; outcomes were re-read through GitHub's API during this review:

| Workflow | Result |
|---|---|
| [47898619704 — Verify foundation](https://github.com/reyyanking110/SmartDukaan/actions/runs/47898619704) | SUCCESS: Spring/PostgreSQL, web/database, browser/PWA, Android |
| [47898620495 — vulnerability audits](https://github.com/reyyanking110/SmartDukaan/actions/runs/47898620495) | SUCCESS: Maven SBOM, Gradle/Android runtime inventory, actual built backend image, npm |

Backend source suite contains **37 enabled tests: 24 integration + 13 focused**. The workflow runs `mvn -B verify` without test skipping. Five added regression methods cover XSLT traversal, SSE fragment newline injection, REST/Jackson compatibility, persisted decimal/idempotency hashes and historical password format. All corresponding CI jobs pass. JUnit artifact upload is confirmed, but sandbox artifact download again failed at GitHub's external blob host; XML was not independently re-parsed locally. Count is from the source suite, not a fabricated local JVM execution.

Other passing coverage: **27 web unit + 15 infrastructure + 4 browser/PWA fixture tests**, Android debug/release assembly, existing Android JVM money tests and rejection of staging builds without signing material. During this review, local npm tests/build/lint were rerun successfully. Physical Android, instrumentation/UI, actual signed staging installation/upgrade and live cross-client sync were not run.

Artifacts:
- `16094714239`: Maven BOM/dependency tree/security JSON.
- `16095311544`: Android resolved runtime BOM/security JSON.
- `16095346886`: actual backend image security JSON.
- `16095496602`: backend test reports.
- `16095069995`: reference Android builds, **not signed staging**.

## 5. Vulnerability review

See [DEPENDENCY-UPGRADE-REPORT.md](DEPENDENCY-UPGRADE-REPORT.md) for authoritative vendor/GitHub advisories and before/after scans. Both named CVEs affect baseline WebMVC 6.2.19; the package is now 7.0.11, beyond public fix 7.0.9. Both are absent from the passing final HIGH/CRITICAL admission scans. Vendor Medium/Low versus GitHub/Trivy Critical discrepancy is documented; no scanner gate was lowered.

No unresolved HIGH/CRITICAL finding is reported in the reviewed Maven/runtime-Android/image scans. **This does not mean no vulnerabilities at all severities.** Lower severity findings, build-time Gradle/Maven plugins, native SDK/tooling, incomplete AAR advisory indexing and unknown vulnerabilities are not cleared by those runtime gates. Independent security assessment remains required. Container tags are mutable; rebuild/rescan and approve an immutable deployable image digest before release. CI action runtime deprecation warnings are maintenance follow-up, not failed application tests or discovered application CVEs.

## 6. Secrets, credentials and signing material

Ran `detect-secrets` on tracked files and on every unique text blob reachable from reviewed branch HEAD: **48 commits, 259 unique blobs**, of which three binary blobs are the Gradle wrapper and two web icons. Also checked tracked/history paths for signing-key/credential files. No actual credentials, private/signing keys or production secrets were detected in this scope.

Current-tree four flagged locations were reviewed: synthetic integration-test passphrase, negative-login fixture and rejected credential-bearing example URLs in validation tests. Full-history findings were likewise classified as those fixtures or npm `sha512` integrity checksums; no unclassified candidate remained. History scan blobs were stored only under ignored `.cache`, with reports containing hashed findings, not added to Git. No secret value is reproduced in this report. `.env.example` is the sole tracked environment-template path; real env/signing files are ignored. External signing configuration remains supplied through protected secrets, never a generated/committed keystore.

**Limit:** automated/source review cannot prove no undiscoverable or externally leaked secret exists. Scope is the current branch's reachable history, not deleted remote refs, external systems or operator machines. No external secret-validity requests were made.

## 7. Android/web compatibility

Web transport continues to use relative same-origin `/api/v1`, cookie credentials, JSON, CSRF and error `message`. API transport tests verify these behaviors and empty success bodies; browser tests use fixtures. Android continues using OkHttp with `sd_session`, secure local session storage, CSRF/idempotency headers and the same JSON/profile contract. Neither transport changed during the upgrade. Both build/test CI jobs pass.

Neither the Android JVM money tests nor fixture-based web browser tests establish live signed-device interoperability with the upgraded hosted API. Approved HTTPS endpoint/proxy, supplied signer/fingerprint, actual install/upgrade, cookie/session restart and cross-client offline/sync acceptance are still mandatory.

## Remaining gates / approval requested

1. Human code/security review and explicit PR #3 merge approval. **Do not auto-merge.**
2. Approved staging host, managed PostgreSQL/CA/least-privilege grants/private routing, IdP MFA/recovery/rate-limit configuration and validation.
3. Supplied protected signing secrets + expected certificate fingerprint; signed APK signature/checksum and physical install/upgrade/data-retention evidence.
4. Synthetic historical snapshot restore/upgrade/rollback and backup-restore drill; operational monitoring, redaction, rotation and recovery validation.
5. Live HTTPS web/Android roles, logout/password/session behavior, offline/cross-client sync/conflict/device-loss acceptance, optional API-doc enablement if required.
6. Independent security/tooling/lower-severity review, performance/accessibility/browser matrix, physical peripherals and accounting/fiscal sign-off.

No staging/production deployment, signing-key generation, merge or real-data mutation was performed. Waiting for approval.
