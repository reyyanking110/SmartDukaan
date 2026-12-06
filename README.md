# Smart Dukaan POS

**SMART BUSINESS. SIMPLE MANAGEMENT.**

A retail management ecosystem in development: a React web client and, in a later phase, a Kotlin Android client sharing a Spring Boot/PostgreSQL backend.

## Current release: the platform foundation

**This is not a complete POS, and it is not cleared for production use.** The repository began empty. This implementation starts Phase 1; subsequent phases are intentionally not represented by fake screens, sample transactions, or disconnected local simulations.

### Implemented in source

- Responsive, animated React/TypeScript/Vite interface with Tailwind, Framer Motion, bundled Inter, and Lucide icons.
- Invitation-only login, forced first-login password change, session restoration, and sign-out.
- Admin overview with database-derived business/subscription counts and recent businesses.
- Business creation (owner + initial branch + subscription in one transaction), details editing, activation/suspension, and one-time temporary credentials.
- Search, status/expiry filters, allowlisted sorting, and pagination.
- Subscription assignment/renewal, PKR plan prices, and paginated administrative audit history.
- Owner-only current business/branch/subscription view; business identity comes from the authenticated session, never a client-supplied tenant ID.
- Light/dark workspace themes, responsive navigation, modal keyboard handling/focus restoration, reduced-motion support, loading/empty/error states, and animated notifications.
- Spring Boot 3 / Java 21 REST API, Spring Security, PostgreSQL/Flyway migrations, database-backed opaque sessions and per-identity login throttling.
- BCrypt cost 12 over a SHA-256 hex prehash (explicitly avoids BCrypt’s 72-byte password truncation); 256-bit random session tokens stored only as SHA-256 digests; HTTP-only SameSite cookies; CSRF checks on authenticated mutations.
- Session revocation on password change, logout (all sessions), and business suspension.
- Docker Compose, backend Dockerfile, environment example, and verification workflow.

### Verification performed in the development sandbox

| Check | Result |
|---|---|
| `npm run build` | Passed: TypeScript and production Vite bundle |
| `npm run lint` | Passed with no warnings/errors |
| `npm test` | 21 passed: 12 frontend/API tests + 9 embedded PostgreSQL tests |
| `npm run test:backend` | Blocked: Maven is not installed |
| Real Spring Boot + PostgreSQL integration | Not run: Java/Maven/Docker unavailable; Maven Central is inaccessible here |
| Browser/device/hardware testing | Not performed |

The embedded PostgreSQL tests execute the actual migration using PGlite. They verify constraints, tenant-scoped queries, rollback, stored aggregates, subscriptions, and rate-limiter SQL. **They do not prove the Java API runs correctly.** Seven additional MockMvc/Testcontainers integration tests are supplied for a Java 21 + Docker environment. The GitHub Actions workflow runs them, but no CI success is claimed.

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
