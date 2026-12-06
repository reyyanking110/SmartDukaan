# Smart Dukaan POS

**SMART BUSINESS. SIMPLE MANAGEMENT.**

React/TypeScript web/PWA and Kotlin/Compose Android clients sharing a Spring Boot 3 / Java 21 / PostgreSQL backend.

## Current checkpoint

Connected retail modules now include platform administration, branch/employee permissions, catalog and inventory, POS/split payments/returns, customer and supplier ledgers, purchases, expenses, cash management, reports and offline invoice synchronization. Android has Compose/Room/WorkManager source and real hardware adapters; debug/release compilation, release lint and unit tests pass in CI.

**Not yet production-certified.** Physical hardware, Android release signing, managed deployment, recovery drills and full live-stack acceptance remain outstanding. See [current verification and release gates](docs/STATUS.md), [retail API](docs/RETAIL-API.md), and [deployment](docs/DEPLOYMENT.md).

### Verified

- [All four CI jobs pass](https://github.com/reyyanking110/SmartDukaan/actions/runs/47709779478), including Android APK generation.
- Production web build and lint pass; 22 frontend/unit and 11 embedded database checks pass.
- Spring/PostgreSQL integration CI passes, including financial idempotency, inventory races and tenant/role checks.
- Production-browser tests cover desktop/mobile, persisted checkout, and offline invoice restart/reconnection using API fixtures (not a live backend).
- IndexedDB durable scoped queues and an app-shell-only service worker; no authenticated API responses cached in CacheStorage.
- Real camera/HID scanning and USB/BLE ESC/POS adapters are implemented but require physical-device testing.

## Local development

Requirements: Node.js 24+, Docker with Compose. Alternatively, Java 21, Maven 3.9+, and PostgreSQL 17.

```sh
npm ci
cp .env.example .env
```

Edit `.env` privately. Set a strong `DATABASE_PASSWORD`, your `BOOTSTRAP_ADMIN_EMAIL`, and a unique `BOOTSTRAP_ADMIN_PASSWORD` of at least 16 characters. There are **no default credentials**.

```sh
docker compose --env-file .env -f infrastructure/compose.yml up --build
# In another terminal, from the repository root:
npm run dev
```

Open the Vite URL (normally port 5173). It binds to `0.0.0.0`, accepts Arena preview hosts, and proxies relative `/api` requests to Spring on port 8080. The browser never calls localhost for API requests.

1. Sign in using your bootstrap administrator email/password.
2. Change the temporary password, then sign in again.
3. Add a business, select a plan and expiry, and copy the one-time owner credentials.
4. Sign out and sign in as the owner; change their temporary password.
5. The owner can see only their business profile and its initial branch. Retail operations are not implemented yet.

Remove bootstrap variables from the runtime environment after the first administrator has been provisioned. For local HTTP only, `SECURE_COOKIE=false`; production must use `true` and HTTPS.

To run without Docker, set `DATABASE_URL` to a **JDBC** PostgreSQL URL, `DATABASE_USER`, `DATABASE_PASSWORD`, and bootstrap variables in your shell; then `cd backend && mvn spring-boot:run`. Spring does not automatically read the root `.env` file; Compose does.

### Tests

```sh
npm test
npm run lint
npm run build
# Requires Java 21, Maven 3.9+, Docker, and Maven Central access:
npm run test:backend
```

## Repository layout

```text
apps/web/                  React application, feature modules, UI primitives, tests
backend/                   Spring Boot API, Flyway migrations, integration tests
shared/api-contracts/      Implemented API and contract generation guidance
infrastructure/            Compose, database tests, deployment helpers
.github/workflows/         Web/database and Java/PostgreSQL verification
docs/                     Delivery status, security, deployment and backups
```

An Android directory is not fabricated before its implementation phase. Flyway SQL lives with the backend that owns it, rather than in a second competing migration tree.

## What is not implemented

POS billing, products/inventory, customer/supplier ledgers, financial reporting, sales/returns/purchases/expenses, employees and fine-grained permissions, additional branch creation/transfers, offline queues/IndexedDB/service workers, PWA installation, synchronization, Urdu/RTL, Android, camera scanning, device/license/support management, platform payment/revenue accounting, exports, hardware printing, signed APKs, administrator MFA, and automated encrypted backup jobs.

Subscription prices are initial configurable database plan data, **not** fake dashboard metrics. The UI exposes plan limits as metadata; limits/feature entitlements are not enforced yet. Expiry is recorded and reported but does not yet gate retail operations (which do not exist). No monthly revenue is invented from subscription assignments.

See [delivery status](docs/STATUS.md), [security and architecture](docs/SECURITY.md), [deployment](docs/DEPLOYMENT.md), and [API contracts](shared/api-contracts/README.md). Continue from this foundation rather than replacing it.
