# Smart Dukaan — staging-readiness checklist and approval packet

**Decision: preparation only; staging execution is BLOCKED pending the inputs/approvals below.** No provisioning, deployment, infrastructure discovery, credential generation, signing-key creation, database access or production modification was performed to prepare this checklist. An enabled connector is not approval to use one of its projects.

## 0. Verified source baseline and follow-up

- Latest remote `main` verified by `git fetch origin main` and GitHub commit API: **`e73951d38d239ae5bb81e37eb9f239e7ad79628a`**, merge of PR #5.
- Main [functional run 48143688237](https://github.com/reyyanking110/SmartDukaan/actions/runs/48143688237): SUCCESS. Main [security run 48143688389](https://github.com/reyyanking110/SmartDukaan/actions/runs/48143688389): SUCCESS. Both point to that exact merge commit. These are existing CI outcomes, not new live staging tests.
- Inspected **`a75f150054867ff87e5f08c197cf0d4ce371b31f`**: one-line documentation correction recording the observed PR #5 merge; no application/workflow change. Combined preceding documentation follow-up (`c491788`) adds ADMIN-SETUP-VERIFICATION.md and corrects ADMIN-SETUP.md prerequisites.
- Session branch remains `arena/9c52b242-smartdukaan` as required by this environment. Its application/workflow files match remote main; only the two admin setup documentation files differed before this checklist. No branch switch or main push was performed.
- Code evidence includes 40 backend tests, five private-setup-tool tests, existing web/infrastructure/browser fixtures and Android unit/reference-build checks. Passing runtime scans do not clear all severities, build tooling or unknown vulnerabilities. Independent review and exact-candidate rescan remain required.
- [ADMIN-SETUP.md](ADMIN-SETUP.md) and [ADMIN-SETUP-VERIFICATION.md](ADMIN-SETUP-VERIFICATION.md) contain corrected operator prerequisites. These documentation follow-ups are not assumed to be merged into main.

Legend: `[x]` source/CI evidence checked; `[ ]` must be supplied, approved or executed later. Do not interpret unchecked operator steps as executed commands.

## 1. What you must provide or approve

### A. Non-secret approval packet — safe to describe without credentials

| Required decision/input | Exactly what to supply or approve |
|---|---|
| Release candidate | Exact code commit/ref to stage; whether to review/merge documentation follow-up separately. Confirm synthetic-only scope and who can approve/revoke staging access. |
| Backend target | Provider, organization/account/project/service identifiers, region, budget/resource limits, staging-only naming and responsible operator. Explicitly state whether creating NEW infrastructure is authorized. No project is selected by this checklist. |
| Database target | Separate staging PostgreSQL project/instance/database/schema identifiers, approved version (runbook targets PostgreSQL 17), region, network policy and DBA. Confirm it is not production/shared application data. Supply sanitized metadata only. |
| Network/design | Public staging web and API hostnames; DNS owner; chosen gateway/proxy layout; which endpoints are device-reachable; private backend-origin access control. Select single gateway or separately hosted web + protected API ingress, with named owner. |
| Web target | Static host/provider/project, approved domain, repo root/build settings and API proxy destination **origin** (no path). A Vercel deployment is an option, not an existing approved target. |
| Admin protection | Approved IdP/MFA tenant/group policy, gateway operator, callback/domain plan, authorized admin users, recovery approver and break-glass policy. MFA cannot be inferred from a template or app password. |
| Admin onboarding | Intended first-admin identity delivered privately if sensitive; authorized operator confirms read-only admin count in the identified database. Approve private credential setup/startup only if count is zero. |
| Android release | Approved staging API base `https://<approved-host>/api/v1/`; public expected signer SHA-256 (64 hex digits); key custodian; version code greater than existing staging installs; GitHub environment reviewers/branch rules. No new key creation is authorized. |
| Device/testing | Current installed APK source/run/artifact, package/version/signer if known, supported physical Android devices/OS, tester accounts/roles, browser matrix, peripherals and synthetic acceptance owner. Do not uninstall a client holding unresolved invoices. |
| Operations | Backup retention/RPO/RTO, restore/rollback approver, log access/retention/redaction, alerts/incident owner, rotation/revocation process, staging shutdown/delete plan and accounting/fiscal sign-off owner. No teardown is authorized now. |

### B. Private inputs — configure through approved secret stores, never chat/Git/issues

- Backend runtime `DATABASE_PASSWORD`; Flyway `MIGRATION_DATABASE_PASSWORD`; approved role/user identifiers and JDBC host/database/CA configuration. Keep the complete connection configuration server-side. No Android/Vite database secret.
- Backend TLS private key/certificate delivery or approved managed TLS service; database CA bundle mounted at the approved readable path. Public certificate fingerprints can be recorded, private keys cannot.
- IdP/OAuth client secrets, gateway session/cookie encryption secrets and any provider credentials, supplied by the authorized custodian. Do not generate them as part of this checklist.
- Only after zero-admin confirmation and explicit approval: temporary `BOOTSTRAP_ADMIN_EMAIL` / `BOOTSTRAP_ADMIN_PASSWORD`, generated privately by the operator procedure, never published here. Existing administrator means recovery, not bootstrap replacement.
- Protected GitHub environment secrets: **`STAGING_KEYSTORE_BASE64`, `STAGING_KEYSTORE_PASSWORD`, `STAGING_KEY_ALIAS`, `STAGING_KEY_PASSWORD`**. Custodian supplies the EXISTING approved keystore privately; neither repository nor this checklist creates a signer.

### C. Separate execution approvals — none granted by this preparation

1. Provision the identified staging resources and DNS/TLS/IdP configuration, within the approved budget and access boundary.
2. Apply reviewed staging roles/schema/grants and run V1–V4 migrations ONLY on the named staging database; approve synthetic fixture creation and restore drills. No destructive production operations.
3. Deploy the exact approved backend/web candidate and enable ingress; authorize temporary private bootstrap secrets/controlled startup if needed.
4. Dispatch the protected Android signing workflow using externally supplied key material; sign/install the candidate only after explicit approval. A permission to provision is not permission to sign.
5. Execute device/browser/synthetic acceptance; approve staging access or keep NO-GO. Production deployment requires a separate future authorization.

## 2. Backend hosting and PostgreSQL provisioning gate

- [ ] Record approved target IDs/region/operator and verify staging isolation before any access. No automatic selection of unrelated connected projects.
- [ ] Provision only after approval: Java 21 compatible Docker host, non-root backend image, port/health-check support, graceful shutdown, persistent external secret mounts and resource/connection limits.
- [ ] Approve immutable image digest built from selected commit; Dockerfile uses mutable upstream tags and `apk upgrade`. Rebuild/rescan actual image rather than assuming historical CI image equals deployable bytes. Docker packaging skips tests, so require independent CI first.
- [ ] Approve PostgreSQL 17 target, available storage/connection capacity, backup encryption/retention and private/restricted ingress. If using a managed pooler, verify Flyway DDL/session behavior and JDBC transaction/advisory-lock support; prefer an approved direct migration connection. Current staging config does not define a separate Flyway URL, so any separate endpoint needs explicit reviewed configuration.
- [ ] For a hosted platform with a Data API, ensure application schema is not exposed and no unintended anonymous/public/service grants bypass app authorization. An enabled integration or healthy unrelated project is not a target approval.
- [ ] Configure health monitoring to `GET /api/v1/health` (DB `select 1`, JSON `status=UP`, `service=Smart Dukaan API`). Health does not prove MFA, migrations' full integrity or an initialized admin.
- [ ] Restrict direct backend origin, management/log access and trusted forwarded headers to the approved gateway; forwarded-header mode is `framework`, not an automatic trusted-proxy firewall.

Sources: `backend/Dockerfile`; `backend/src/main/resources/application.yml`; `docs/DEPLOYMENT.md`; health method in `backend/src/main/java/com/smartdukaan/pos/Auth.java`.

## 3. Runtime and Flyway database configuration gate

| Backend variable | Approved staging requirement |
|---|---|
| `SPRING_PROFILES_ACTIVE` | `staging` explicitly; otherwise staging guard/profile is not active. |
| `DATABASE_URL` | JDBC PostgreSQL URL with approved host/database, `sslmode=verify-full`, approved `sslrootcert` path when needed, and runtime `currentSchema` matching schema below. No credentials in URL. Retain verification, no permissive custom TLS verifier. |
| `DATABASE_USER`, `DATABASE_PASSWORD` | Least-privilege runtime identity/secret, not schema owner/superuser; no CREATEDB/CREATEROLE/BYPASSRLS/schema CREATE or inherited bypass grants. |
| `MIGRATION_DATABASE_USER`, `MIGRATION_DATABASE_PASSWORD` | Distinct Flyway migration identity, owns/manages only approved application schema; not the runtime identity. |
| `DATABASE_SCHEMA` | Default `dukaan`; precreate using approved DBA and match runtime search path. This variable alone does not configure JDBC currentSchema. |
| `PORT` | Platform listener or default 8080; match gateway upstream and health probes. |
| `BOOTSTRAP_ADMIN_EMAIL`, `BOOTSTRAP_ADMIN_PASSWORD` | Normally absent. Use only for approved first-admin creation after read-only zero count; remove both promptly after creation. No env-file auto-loading. |
| `SECURE_COOKIE` / `API_DOCS_ENABLED` | Base defaults true/false; staging profile explicitly forces secure cookies and disables docs/UI, regardless of these variables. |
| `CREDENTIAL_RECOVERY_ENABLED` | Leave false unless separately reviewed/approved; not unauthenticated recovery or a solution for no accessible admin. |

- [ ] DBA reviews `infrastructure/staging/permissions.sql` before applying. Template assumes roles exist; does not create passwords. Confirm identity inheritance/schema ownership/least privileges independently; do not apply to shared/production schemas.
- [ ] Mount CA with correct permissions; verify hostname and chain from backend runtime without disabling TLS. Guard accepts only its JDBC query allowlist—do not add arbitrary pooler/provider parameters without review.
- [ ] Create schema/permissions before startup: Flyway `create-schemas=false`, `clean-disabled=true`, `baseline-on-migrate=false`. No automatic clean/baseline/repair or edited applied SQL.
- [ ] Let approved startup run V1–V4 using migration identity. Record Flyway schema history/success/checksums without exposing secrets. Confirm runtime SELECT/INSERT/UPDATE/DELETE needed by app works but role/schema/trigger privileges cannot be escalated.
- [ ] Validate fresh database and synthetic previous-schema upgrade: retained tenant/user/financial rows, historical purchase NULL payment method remains unknown, original sales/idempotency/password hashes compatible, audit/financial immutability intact.
- [ ] Demonstrate isolated synthetic snapshot backup/restore/rollback with authorized operator before wider acceptance; define no-data-loss rollback process. Do not equate code rollback with safe database rollback.

Sources: `backend/src/main/resources/application-staging.yml`; `backend/src/main/java/com/smartdukaan/pos/StagingGuard.java`; `backend/src/main/resources/db/migration/V1__identity_platform.sql` through `V4__purchase_payment_method.sql`; `infrastructure/staging/permissions.sql`.

## 4. HTTPS, TLS and same-origin proxy gate

- [ ] Select a concrete topology. Simplest repository template: one TLS gateway serves web root and proxies `/api/` to private Spring, with `/api/v1/admin/` MFA enforcement. If web is hosted elsewhere, prove that its proxy path still traverses the admin-MFA ingress and cannot reach an unprotected origin.
- [ ] Configure approved DNS, trusted server certificates/renewal, TLS 1.2/1.3, device/browser trust, TLS termination/forwarded headers, secure HttpOnly SameSite=Strict `sd_session` cookie path `/api`, CSRF and API no-store. Database TLS is separate from browser/device HTTPS.
- [ ] Review/render `infrastructure/staging/nginx.conf.template` and `staging-api-proxy.conf`; do not execute templates blindly. They assume reachable `api:8080`, `oauth2-proxy:4180`, `/srv/dukaan-web`, `/etc/nginx/staging-api-proxy.conf` and externally mounted `/run/secrets/staging.crt` / `staging.key`. Adapt names/paths to approved target; template alone provisions none.
- [ ] Prove configured IdP enforces MFA for authorized admins; `auth_request` only checks configured gateway auth. Spoofed identity/MFA headers must not bypass Spring's session or edge controls. Test that absent/failed MFA denies admin access. Gateway login/redirect and recovery flows need real acceptance.
- [ ] Verify `/api/` routes before SPA fallback, no API caching, no wildcard credentialed CORS, no browser/device localhost targets, no mixed content, TLS certificate errors not bypassed.
- [ ] Exercise login/body/rate limits including real trusted-client-IP handling. Edge limit is not payment/fraud protection. Restrict error logs and verify no body/password/token/query/cookie disclosure in app/proxy/IdP/platform logs.

## 5. Web console deployment preparation gate

- [x] Source supports Super Admin sign-in, forced first-password change and business/owner creation; see `apps/web/src/App.tsx`, `features/auth/Auth.tsx`, `features/platform/BusinessDialogs.tsx` and backend `PlatformController.java`.
- [ ] Approve host/project/domain/ref/build operator. Repository root, Node 24 as CI, `npm ci`, `npm run build`, output **`apps/web/dist`**; these are future build settings, not commands run by this checklist.
- [ ] If selecting Vercel, review `infrastructure/configure-vercel.mjs`: reads **`API_ORIGIN`** (approved HTTPS origin WITHOUT `/api/v1/` path), writes ignored root `vercel.json`; API-first rewrite then SPA fallback. Do not confuse API_ORIGIN with Android's full base URL. Generator is configuration preparation, not deployment or proof of origin privacy/MFA.
- [ ] For other static hosts use equivalent same-origin `/api/` gateway. `apps/web/src/api.ts` uses relative `/api/v1` + same-origin cookies + `X-CSRF-Token`. Vite dev proxy uses `API_PROXY_TARGET`; Vite preview does NOT proxy API. A preview page or static upload alone cannot establish backend connectivity.
- [ ] Serve PWA at origin root; revalidate `sw.js`, keep hashed assets immutable, API responses no-store. Test CSP/camera/PDF behavior, reload and service worker upgrade on real HTTPS. Do not cache authenticated API responses/private records at edge or shell cache.
- [ ] On identified DB, authorized operator checks admin count privately. Zero count permits separately approved private setup; any existing/inactive admin requires authorized recovery, not bootstrap replacement. Follow [ADMIN-SETUP.md](ADMIN-SETUP.md); never post a password or generated file in GitHub/chat.
- [ ] Super Admin first login → forced replacement → old session invalid → sign in again → Add business → owner temporary credentials privately delivered. Plans/future expiry must be valid. Clear private clipboard/screen exposure; do not include temporary-password dialogs in acceptance screenshots.

## 6. Protected Android staging build/signing gate

- [ ] Operator establishes current installed package/version/signer/offline queue state. Reference CI debug/unsigned release with `.invalid` base is NOT staging and cannot authenticate against a real API.
- [ ] Approve `com.smartdukaan.pos.staging`, label `Smart Dukaan POS - Staging`, separate storage from `com.smartdukaan.pos`; no promise of production/debug data migration to staging.
- [ ] Configure GitHub environment **`staging`** with required reviewers and permitted refs; verify settings explicitly. Workflow declaration alone does not establish protection.
- [ ] Environment variables: **`STAGING_API_BASE_URL`** = approved HTTPS DNS base ending exactly `/api/v1/`, no userinfo/query/fragment/placeholder/local/IP; **`STAGING_SIGNING_CERT_SHA256`** = approved existing signer's public fingerprint, 64 hex characters, no colons.
- [ ] Custodian privately supplies all four STAGING secrets listed in section 1B. No generator/default/debug substitution. Confirm repository Actions/artifact access and retention policy are acceptable for staging distribution.
- [ ] Explicit approval to dispatch **`.github/workflows/staging-apk.yml`** on exact approved ref with **`version_code`** (positive 1–9 digits, strictly greater than installed staging). Workflow validates format, not actual device version history.
- [ ] Ensure JDK 21, Android SDK 35/licenses/build-tools/apksigner and Gradle 8.13/plugin dependencies are available on runner. Workflow is Ubuntu/Bash/GNU-specific, not a portable bare POSIX script.
- [ ] Workflow maps `-PSTAGING_API_BASE_URL` and `-PANDROID_VERSION_CODE`, all four `ANDROID_*` signer env variables; preStagingBuild rejects absent/incomplete/fileless inputs. Debug uses `-PAPI_BASE_URL` instead; it does not configure staging.
- [ ] Run approved workflow's `assembleStaging`, `testStagingUnitTest`, `lintStaging`, `apksigner verify`, expected certificate comparison and SHA-256 generation; confirm temporary key cleanup. Not dispatched here.
- [ ] Successful artifact must be **`smart-dukaan-signed-staging`**, 7-day retention, APK output **`apps/android/app/build/outputs/apk/staging/app-staging.apk`**, `signature.txt`, `app-staging.apk.sha256`, unit reports. Record exact source SHA/run/artifact/version/checksum/public signer identity at actual build time. **No configured staging APK/checksum/run is asserted by this checklist.**

Sources: `.github/workflows/staging-apk.yml`; `apps/android/app/build.gradle.kts`; Android `Api.kt`, `Repository.kt`, `MainActivity.kt`; [STAGING-ACCEPTANCE.md](STAGING-ACCEPTANCE.md).

## 7. Installation and login acceptance — synthetic data only

Each record needs tester/device/browser, candidate SHA + exact artifact/checksum, sanitized expected/actual result and pass/fail. Never attach passwords, cookie/token values, keystores, raw sensitive logs or real customer information.

| Gate | Required expected outcome |
|---|---|
| Signed APK identity | Verify checksum and apksigner report against independently approved fingerprint before installation. Confirm package/version/label/endpoint from build provenance. |
| Physical install | Approved Android 8+/API26 minimum device, target SDK35 behavior tested on chosen OS matrix. Install staging without deleting existing production/debug data or unresolved offline invoices. Permissions/camera/network failures handled clearly. |
| Staging upgrade | Same staging package + same signer + higher version code; approved `adb install -r` procedure only after backup/queue review. Retain synthetic queued invoices/configuration and record before/after UUIDs. Different signer/package is not an upgrade. |
| Health/connectivity | Device network reaches approved HTTPS `/api/v1/health` with valid TLS; backend DB check succeeds. Phone never targets desktop localhost. Negative DNS/TLS/offline case gives a failure, not simulated login. |
| Web admin | On web console only: MFA ingress verified; private initial password login, forced replacement before admin operations, old session rejected, new login works, business/owner creation persists/audits and produces privately delivered owner credential. |
| Android shop login | OWNER or authorized shop employee, NOT SUPER_ADMIN. Temporary shop password forces change/relogin; reboot/session restore, logout, expiry, suspension/revocation and invalid-password behavior verified. `Repository.remember()` intentionally rejects SUPER_ADMIN. |
| Authorization | Owner/manager/cashier/inventory/accountant scope as applicable; negative cross-tenant/branch and admin access tests, CSRF rejection and edge login limit; no permission leakage via sync/replay. |
| Financial workflow | Synthetic products/barcodes/inventory, purchases, cash/bank/credit split sales, partial/full returns using original sale, customer/supplier ledger/payments, expenses and reports reconcile; no invented cash/COGS/tax totals. |
| Offline/recovery | Load permitted catalog online; disconnect → persist multiple UUID sales → force close/reopen → reconnect → idempotent exactly-once sync. Replays, stale price/stock, conflicts/manual recovery, cross-device races and device loss are handled without silent overwrite/data loss. |
| Web/PWA | Real HTTPS web proxy cookies + CSRF, install/reload/offline shell, SW update, browser/responsive/accessibility matrix. Fixture browser CI is not this live acceptance. |
| Hardware/operations | Actual printers/scanners/camera/scales/payment peripherals as applicable; backup restore, monitoring/redaction/rotation/incident drills and accounting/fiscal sign-off. No untested compatibility claim. |

## 8. Go/no-go and exact handoff

**Current: NO-GO for executing staging.** Source/main CI is green; all environment provisioning, private inputs, approvals, signed build and live/device acceptance gates above remain unchecked. Documented runbooks are not evidence of live infrastructure.

Before proceeding, return only the non-secret packet in 1A and identify the secret-store/operator for 1B. Explicitly approve the next limited action in 1C (or request further planning). Do NOT paste passwords, keystore/base64, DB URLs containing credentials, tokens, OAuth secrets or private keys. Once staging is approved, record its exact resource IDs, deployed commit/image digest, configuration review, CI/scan results, APK artifact/certificate/checksum and acceptance outcomes in a new evidence record. Stop on failures; do not bypass guards, migrations, signing checks or MFA. Production remains outside scope.
