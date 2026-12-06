# Continuation in progress

Retail schema V2 and Spring source have now been added for products/variants, inventory movements, employee/branch/device permissions, transactional sales/purchases/returns, ledgers, expenses and reports. These additions are not yet JVM integration-verified. Both Flyway migrations pass the embedded PostgreSQL migration suite. A Java 21 runtime and Maven were installed through reachable registries; Maven compilation remains blocked by Maven Central TLS/network restrictions. Connected web retail workflows, offline storage and Android are being implemented next. The historical foundation report below describes the previous checkpoint, not current complete scope.

# Delivery status — 2026-12-06

## Phase gate

Phase 1 is **implemented in part, not yet integration-verified**. Do not begin claiming Phase 2–6 completion. First run the backend build and Testcontainers suite on Java 21 with Docker; investigate and fix any errors. Then connect a real database, perform the end-to-end admin → business → owner flow, and review security.

### Phase 1 delivered in code

- npm workspace and separate Java module.
- PostgreSQL schema and Flyway migration for businesses, branches, users, plans, subscriptions, sessions, audit logs, and login attempt windows.
- Server-authenticated administrator routes and session-derived owner business access.
- Account bootstrap, mandatory password replacement, login throttling, CSRF, cookie sessions/revocation.
- Business creation, details editing, status management, subscription management, audit listing.
- API-connected administration web console and owner workspace profile.
- Error/empty/loading states and no production sample records.

### Phase 1 still required

- Compile/run the backend and execute the seven provided Java integration tests.
- Manual full-stack, responsive browser, keyboard/screen-reader and contrast validation.
- Stronger administrator authentication (MFA/passkeys), privileged action confirmation, password recovery workflow, and tested bootstrap concurrency control for multi-instance deployment.
- Devices, business licenses, support requests, granular entitlements, normalized memberships/permissions, and platform billing/payment revenue records.
- Plan CRUD (initial plans are migration data), configurable expiry policy, business detail concurrency/version checks, secure credential delivery/recovery after a lost creation response.
- Formal OpenAPI client generation once the API is executable.
- Operational hardening: IP/edge throttling, session/attempt retention jobs, audit retention/tamper controls, monitoring, secret rotation, deployment and restore drills.

## Subsequent phases (not started)

2. Product/category/barcode data, role permissions, branch management, real owner financial dashboard once transaction data exists.
3. Transactional POS: server-priced billing, payments, stock locking, invoices, receipts and barcode input.
4. Inventory, suppliers/purchases, customers/udhaar, expenses, returns and correct COGS-based financial reports.
5. Kotlin/Compose Android, Room/WorkManager, IndexedDB/PWA offline billing and a common idempotent sync protocol with stock conflicts and explicit provisional state. Then real-device hardware adapters/tests.
6. Cross-device recovery/concurrency/security/performance acceptance tests, managed deployment and backups, signed APK release.

Do not substitute Node APIs, Supabase client-side data access, or local mock transactions for the specified common Spring Boot backend. No cloud project/database was created or modified in this execution.

## Current test scope

Frontend: invitation-only login; password visibility; forced password replacement; real zero-result admin state; owner/admin navigation separation; login request/errors; API credentials/CSRF; permission errors; empty responses; bad upstream responses; network failure; PKR formatting.

Embedded PostgreSQL: migration/decimal plans; branch tenant predicates; foreign keys; role/tenant constraints; email uniqueness; rollback; business aggregates; subscription uniqueness/expiry; persistent throttle SQL.

Java suite (written, not run): auth/CSRF; atomic creation/hashing; mandatory password change/session revocation; owner isolation/admin permissions; suspension/revocation; subscription persistence/audit; login throttling.

These tests do not cover any unimplemented retail, offline, or hardware capability.
