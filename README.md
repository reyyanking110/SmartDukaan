# Smart Dukaan POS

**SMART BUSINESS. SIMPLE MANAGEMENT.**

React/TypeScript web/PWA and native Kotlin/Compose Android clients sharing a Spring Boot 3 / Java 21 / PostgreSQL backend. Existing platform, retail and offline functionality is preserved.

## Release decision: NO-GO for production

The [release-readiness audit and checklist](docs/RELEASE-CHECKLIST.md) records evidence, fixed defects and remaining gates. Automated builds/tests do **not** establish physical-device compatibility, recoverability, security certification or deployment success. See [latest results](docs/STATUS.md), [security](docs/SECURITY.md) and [exact deployment runbook](docs/DEPLOYMENT.md).

### Implemented

- Invitation-only platform onboarding, temporary credentials/mandatory password change, subscriptions and administration.
- Tenant/branch/role checks, owner employee management, catalog/variants/barcodes and inventory movements/transfers.
- Transactional POS with server pricing, decimal discount/tax, cash/card/bank/split tenders, credit, receipts and reversing returns.
- Customers/Udhaar, suppliers/purchases/payables, payments, expenses, cash management, tax-exclusive profit/valuation and PDF/CSV exports.
- Scoped IndexedDB queues and PWA shell, provisional receipts, UUID/idempotent sync and retained conflicts.
- Android Compose/Room/WorkManager, Keystore-protected session cookie, camera scanner and real USB/classic Bluetooth printer transport source.
- Browser camera/HID input, USB/BLE ESC/POS adapters, 58/80mm layouts and explicit cash-drawer test control.

### Evidence and limits

- Latest local audit: **27 frontend/unit tests, 11 embedded PostgreSQL checks, 2 deployment configuration tests, 2 staging upgrade/ingress checks**, web build and lint pass.
- **4 production-browser tests pass against API fixtures**, including offline invoice reload/reconnect and one upload; not a deployed full-stack test.
- Spring CI uses real embedded PostgreSQL/MockMvc, not browser mocks. Current suite: 23 integration + 9 focused unit tests. Check the audited commit's result in STATUS.md.
- Android debug/release builds, fatal release lint and JVM unit tests have passed CI. CI artifacts have an invalid placeholder API endpoint and no production release signature unless explicitly configured.
- No physical hardware, Android installation/process-death instrumentation, managed deployment, penetration/load test or successful backup restore is claimed.
- npm audit reports zero advisories; Maven/Gradle/container dependency vulnerability scanning remains a separate gate.

## Controlled staging preparation

See [staging acceptance and signed-build procedure](docs/STAGING-ACCEPTANCE.md). Functional staging-preparation CI passes; security scanning still reports two CRITICAL Spring WebMVC findings, so staging exposure is blocked. Approved endpoint/database/MFA configuration and external signing secrets have not been supplied. No deployment or signed staging APK is claimed.

## Local development

Requirements: Node 24+, Docker Compose; or Java 21, Maven 3.9+ and PostgreSQL 17.

```sh
npm ci
cp .env.example .env
```

Edit `.env` privately: unique `DATABASE_PASSWORD`, `BOOTSTRAP_ADMIN_EMAIL` and `BOOTSTRAP_ADMIN_PASSWORD` (at least 16 characters). **No default credentials.**

```sh
docker compose --env-file .env -f infrastructure/compose.yml up --build
# Another terminal, repository root:
npm run dev
```

Vite normally serves port 5173 on `0.0.0.0`, accepts Arena preview hosts and proxies relative `/api` to Spring port 8080. The browser never calls localhost directly for API access. Production assets can be previewed with:

```sh
npm run build
npm run preview --workspace apps/web -- --host 0.0.0.0 --port 4173
```

The asset preview does not start a backend. Use the development proxy or an approved same-origin gateway for API access.

1. Sign in as the bootstrap administrator; replace the temporary password and sign in again.
2. Create a business, select plan/expiry and securely deliver the one-time owner credentials.
3. Sign in as owner and replace the temporary password; create permitted branches/team/catalog.
4. Record stock/receiving, register the device online, then test sales/returns and offline conflicts in staging.
5. Remove bootstrap secrets from the runtime environment. Local HTTP only: `SECURE_COOKIE=false`; production requires `true` and HTTPS.

Without Docker, supply JDBC `DATABASE_URL`, `DATABASE_USER`, `DATABASE_PASSWORD` and bootstrap environment to `cd backend && mvn spring-boot:run`. Spring does not automatically load the root `.env`; Compose does.

## Verification

```sh
npm test
npm run lint
npm run build
# Java 21, Maven Central access; integration suite starts embedded PostgreSQL (no Docker required):
npm run test:backend
# Browser test dependencies/native libraries must be available; serve production assets on 4173 first:
BROWSER_TEST_URL=http://127.0.0.1:4173 node --test e2e/browser.test.mjs
# Android SDK 35, Java 21, Google/Maven artifact access:
(cd apps/android && ./gradlew assembleDebug assembleRelease testDebugUnitTest)
```

See [Android build/signing instructions](apps/android/README.md). Download APKs from the `smart-dukaan-android-builds` artifact on the green audited Actions run linked in STATUS.md. No APKs/secrets are stored in Git.

## Repository layout

```text
apps/web/                  React merchant/platform modules, PWA, tests
apps/android/              Native Compose/Room/WorkManager and hardware adapters
backend/                   Spring API, financial services, Flyway V1–V4, tests
shared/api-contracts/      Platform contract and generation guidance
e2e/                       Production-browser fixture-based regression tests
infrastructure/            Compose, DB/deployment tests, encrypted-backup helper
.github/workflows/         Web/database, browser/PWA, Spring/Postgres, Android CI
docs/                      Audit/checklist, status, security, API and deployment
```

## Remaining scope

Administrator MFA/recovery, Urdu/RTL, statutory general ledger/fiscal certification, bank-statement reconciliation, supplier returns, platform payment revenue accounting, license/support administration, comprehensive conflict resolution, automated off-site backup/restore drills, observability rollout, signed/configured mobile distribution and physical compatibility certification remain incomplete/unverified. Shared customers/suppliers and balances are business-wide, not branch-private. Branch/device quotas and active subscription checks are enforced; this is not a complete feature-entitlement billing engine.

**WebMVC security update:** The earlier two-Critical WebMVC 6.2.19 snapshot is superseded by the coordinated Boot 4.0.10/Framework 7.0.11 remediation. Code verification `47896692985` and all four security gates `47896693043` pass on `c860ec9`; see [dependency upgrade report](docs/DEPENDENCY-UPGRADE-REPORT.md) for exact evidence, scope and final-commit rerun requirements. External configuration, independent review and live/device acceptance remain release blockers; no deployment has been performed.
