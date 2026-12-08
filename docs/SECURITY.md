# Security and architecture notes

## Trust boundary

All protected business operations must derive the business from the authenticated session. The context endpoint `/businesses/current` ignores client tenant parameters and restricts employees to their assigned branch. Administrative routes are protected by Spring Security's `SUPER_ADMIN` authority. Retail endpoints enforce server-side role permissions and branch checks. Tests cover employee restrictions and tenant isolation; a full security review is still required.

PostgreSQL is accessed only by Spring. Do not expose the application tables through a public REST API or grant anonymous/authenticated Supabase roles access to them. The current migration assumes a private, dedicated PostgreSQL database; it does not enable Supabase RLS. Before selecting Supabase as a host, use a private non-exposed schema, least-privilege JDBC role, and review all API grants/RLS. No service-role database key belongs in the browser.

## Authentication

- 256-bit random session secrets; SHA-256 hashes in the database, never raw secrets.
- Cookie: HttpOnly, SameSite=Strict, Path=/api, Secure by default, 12-hour expiry.
- CSRF: separate random token retrieved via same-origin login/session profile, required as `X-CSRF-Token` on authenticated mutations. Cross-site unsafe Fetch Metadata requests are rejected. Cross-origin credentialed access is not enabled; deploy through a same-origin reverse proxy.
- BCrypt cost 12 over a SHA-256 hex prehash. This encoding convention is part of the stored-password contract; do not replace the encoder with raw BCrypt without a migration strategy. Passwords may contain Unicode and are limited to 200 characters by API validation.
- A failed login window is counted in PostgreSQL per normalized email hash (10 attempts per 15 minutes). Generic credential rejection and a dummy password comparison prevent direct account enumeration. This is not a substitute for edge/IP controls against distributed attacks or intentional account lockout.
- First login always requires a unique password of at least 16 characters. Password change revokes every session. Logout also revokes all sessions for the user.
- Owner credentials are returned once over the authenticated administrator API, not logged or persisted in plaintext. The browser keeps them only in modal state. Deliver them through a secure out-of-band channel. A lost successful response currently requires operator intervention; implement a recovery/reset flow before production.

## Integrity

Business creation, owner/branch/subscription insertion, and its audit event are transactional. Business mutations lock the business row and append an audit entry. Login identifiers are normalized lowercase. Database UUIDs, foreign keys, role constraints, unique emails, subscription uniqueness, decimal pricing and timestamptz constrain stored data. Retail transactions lock stock, validate decimal totals and use durable UUID idempotency. V3 rejects updates/deletes on financial history and audit rows; composite foreign keys prevent cross-tenant actor/device and inventory references.

The API validates request bodies and allowlists list sorting/filter values. Search wildcard characters are escaped. Errors do not return stack traces or raw database messages. Expiry is metadata, not payment recognition. Health probes query the database but expose only status/service name.

## Release blockers

Not production-approved: administrator MFA/passkeys, password recovery, independent endpoint penetration review, retention/cleanup of sessions and login attempts, global rate limits/request size limits, security headers/TLS at the edge, least-privilege database credentials, encrypted backups and tested restores, physical-device permissions review, full audit policy, and ongoing dependency review are still required. Spring/PostgreSQL integration CI has executed successfully; it does not replace a penetration test. Concurrent business profile edits currently use last writer wins; financial records must never adopt that strategy.

The service worker caches only the public application shell, never authenticated API responses. IndexedDB and Android Room intentionally retain tenant/user-scoped catalog and invoice data for offline billing. These stores are not application-level encrypted: require device encryption, screen locks and controlled browser profiles. XSS or a compromised unlocked device can access offline records. A pending invoice is not synchronized until a real server acknowledgement is persisted. Never clear data with unresolved pending/conflict entries. Review retention, revocation during disconnection, shared-device policy and device-loss handling before rollout.


## Final audit fixes (2026-12-06)

- Transaction replay now checks the original actor/reference in the append-only audit trail before returning a stored result. Cross-actor replay is denied even with the original UUID and exact payload. Replay evidence depends on retaining those audit records; do not prune them independently of financial/idempotency history.
- Explicit 401/403 at web session restoration clears offline identity, not pending invoices. Privileged/mandatory-password-change identities also invalidate the previous cached identity. Disconnected revocation cannot be learned instantly; device-loss/offline authorization policy remains a release gate.
- Initial administrator creation is serialized by a transaction-scoped PostgreSQL advisory lock, with a concurrent bootstrap regression test.
- Cashiers can create zero-limit customer records but cannot grant a nonzero credit limit through creation; manager/finance approval is required. Customer edit remains manager/owner-only. This closes an inconsistent create-versus-update credit authorization boundary.
- Paid-credit returns are capped by locked current debt to avoid negative customer balances. Profit reporting excludes collected tax. New purchase records retain payment method; historical NULL methods remain unknown.
- Generated Vercel policy adds HSTS, SW revalidation and API no-store, with origin/routing tests. It still requires validation on the actual deployed proxy, and does not configure backend-provider edge access/rate limits.

The audit inspected SQL construction: dynamic table/sort identifiers come from server allowlists and values use JDBC parameters. That review and integration tests are not an exhaustive SQL injection proof. Spring's built-in CSRF is disabled in favor of the explicit cookie-session CSRF filter; authenticated unsafe requests require `X-CSRF-Token` and reject cross-site Fetch Metadata. Native clients use the same API checks, not an authorization bypass.

Account-specific login throttling exists; distributed/IP rate limiting, maximum request bodies, session/login-attempt retention, MFA/recovery, deployment secret/CA review, and an independent security assessment remain blocking operational work. npm audit reported zero advisories; no equivalent Maven/Gradle/container vulnerability scan is claimed. No secret values were requested from cloud connectors or committed. A filename-level credential-artifact review is not a professional historical secret scan.

Idempotency hashes now sort map keys to remain stable across JVM launches. Historical party-payment records hashed a two-key Map.of in randomized iteration order; both exact legacy permutations remain accepted for the same payload. The actor check and changed-payload conflict check still apply; financial/idempotency history is not rewritten.

## Controlled staging security changes

- Opt-in `staging` profile fails startup on unverified DB TLS, duplicate/unsafe connection options, equal runtime/migration identities, mismatched schemas or excessive runtime role/schema permissions. An operator template grants limited table/sequence access; no roles/passwords were created.
- Structured, allowlisted request telemetry generates its own correlation UUID; untrusted request IDs, paths, query strings, bodies, cookies and credentials are not logged by that logger. Unexpected controller responses/log events do not include exception text/stack traces. Framework/provider/ingress diagnostics still need access/retention review. Tests exercise metadata redaction and generic failure responses, not every possible library log.
- Operator recovery is implemented but **disabled by default**. It is super-admin-only, rejects self-reset, forces password change and revokes all target sessions in a transaction, with an append-only audit record. Supply credentials externally and deliver out-of-band. No public self-service/email recovery or full break-glass mechanism is claimed.
- Staging ingress template adds rate/body limits and an admin `auth_request` boundary. Its external identity provider must enforce MFA and authorized groups; no MFA provider was configured/tested. Native application MFA is still absent. No production access decision can rely on the existence of this template. Block direct backend access, which otherwise bypasses ingress controls.
- Manual signed staging builds require external keystore/passwords/alias, approved HTTPS endpoint and expected public signing-certificate fingerprint; verify signature/certificate/checksum before artifact publication. Separate staging application ID prevents sharing production data. No key was generated, supplied or committed, and no signed staging artifact exists yet.
- A dependency/container security workflow is provided with failure gating. A configured scan is not an executed clean scan; inspect current CI results. Android dependency vulnerability scanning remains incomplete.

The production NO-GO decision and independent security assessment requirements remain. Synthetic tests do not establish a secure live HTTPS/DB/OIDC deployment.

Executed staging security scans exposed HIGH/CRITICAL dependency and image findings; these failures were retained and remediated, not allowlisted. Current remediation candidate uses Boot 3.5.16, Tomcat 10.1.59, Jackson BOM 2.21.9 and pgjdbc 42.7.15; the runtime image applies OS security upgrades. Compatibility and clean scan results must be checked on the final commit. A clean HIGH/CRITICAL scan would not cover Android, lower severity findings, unknown vulnerabilities or replace an independent assessment. Rebuild and rescan the exact deployable image, then approve/pin its immutable digest; floating upstream tags are not a reproducible-release guarantee.

Residual executed-scan findings: Spring WebMVC 6.2.19 reports CRITICAL `CVE-2026-47884` and `CVE-2026-47890`; Trivy's reported fixed version is 7.0.9. This needs an approved compatible framework remediation/backport and complete retest. No claim of exploitability assessment, false positive, acceptable risk or scan cleanliness is made. The current security gate must remain failing until resolved; controlled staging must not be publicly exposed meanwhile.

## WebMVC advisory investigation and coordinated remediation (2026-12-06)

See [dependency upgrade report](DEPENDENCY-UPGRADE-REPORT.md) for authoritative sources, affected ranges and compatibility decisions. Spring's vendor ratings are Medium (CVE-2026-47884, XSLT view traversal) and Low (CVE-2026-47890, SSE view-fragment stream corruption); GitHub/Trivy rate both Critical. **Scanner severity and failure gates are unchanged.** Baseline Framework 6.2.19 is in both affected ranges; the application's REST-only routes do not exhibit the documented view/XSLT/SSE prerequisites, but that is not a waiver.

The same-line fix 6.2.20 is enterprise-only. With no enterprise repository entitlement configured, the public candidate migrates to Boot 4.0.10's coordinated Framework 7.0.11/Security/Tomcat 11 set. It retains Jackson 2 wire/idempotency compatibility using Boot's compatibility module, preserves SHA256-prehashed BCrypt storage and explicitly enables Boot 4 Flyway auto-configuration. Targeted framework-path and persisted-format regressions were added. Final CI admission status is recorded in STATUS.md and the upgrade report; candidate versions alone do not establish remediation.

Maven SBOM, Gradle-resolved Android runtime SBOM and actual built-image scans now have separate failing HIGH/CRITICAL gates. Raw JSON, dependency inventories and backend test results are retained as workflow artifacts. No CVE ignore or test bypass was added. Review scanner database timestamps/tool versions in the artifact for any subsequent release; rerun on the exact release commit/image.

**Verified remediation:** security run [47896693043](https://github.com/reyyanking110/SmartDukaan/actions/runs/47896693043) and full functional run [47896692985](https://github.com/reyyanking110/SmartDukaan/actions/runs/47896692985) both pass on `c860ec9`. Maven, Gradle-resolved Android runtime and actual built-image scans report no HIGH/CRITICAL findings; both targeted CVEs are no longer reported with WebMVC 7.0.11. This supersedes earlier historical 6.2.19 findings, not every other release gate. Resolved Jackson 2 is Boot-managed 2.21.8 (not the initially proposed 2.21.9); the unused property is removed. Final report/cleanup commit requires its own green checks; see PR #3. No CVE ignore, severity downgrade or test removal was used.

### Final post-upgrade review

[Final review](FINAL-POST-UPGRADE-REVIEW.md) revalidates final code security CI `47898620495` on `586a8b7`: Maven SBOM, Gradle-resolved Android runtime, built-image and npm gates pass. No unresolved HIGH/CRITICAL finding is reported within those gates; lower severity/tooling/unknown vulnerabilities and independent assessment remain outside that clearance. Exact artifacts and limitations are listed in the report.

Tracked-file and complete reachable reviewed-branch text-history scanning (`detect-secrets`, 48 commits/259 unique blobs) identified only synthetic test credentials/negative-validation URLs and npm integrity checksums after triage. No real credentials/private signing keys were detected. This is not proof about deleted refs or external systems; no secrets were tested against external services. Reports/history scratch data remain ignored, not committed. Merge and all environment/signing/live operational gates still need approval/validation.

## PR #5 bootstrap security review

The first-admin initializer is startup-only, transaction/advisory-lock serialized, and gated on zero SUPER_ADMIN rows (including inactive admins). It neither resets existing passwords nor reactivates disabled admins; forced password replacement and session revocation are tested. Configuration validation matches login password bounds and validates email; bootstrap credential string rendering is explicitly redacted. No default credentials/public bootstrap endpoint were added.

The private operator tool generates 288-bit random temporary credentials only on request in a trusted interactive terminal. It refuses echoed/noninteractive input, shell metacharacter email values, repository output, non-owner/shared directories, symlinks and existing files. Creation uses a validated directory descriptor and exclusive owner-only file; random generation occurs before file creation. Import as data via a secret manager, never execute/source the file. Tool/test output never prints generated values. Remove bootstrap secrets promptly after creation; a future empty database with bootstrap secrets still enabled could initialize again. No durable "ever bootstrapped" marker beyond the database admin rows is claimed.

Current installed APK/live database identity is unknown; no real credential bundle or remote account was created by review. Android rejects SUPER_ADMIN and requires shop credentials after web-console provisioning. See ADMIN-SETUP.md for exact operator actions and boundaries. Keep PR #5 unmerged pending approval.
