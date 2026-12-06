# Deployment and recovery

**No production deployment was performed.** Finish the phase gate in STATUS.md and security blockers before accepting business data. The live Arena preview serves the real web source, but its backend is not running in this sandbox.

## Backend: Render or Railway

Use `backend/Dockerfile` with backend as the Docker build context (the Compose build is configured accordingly). Supply Java/JDBC PostgreSQL settings through the host's secret environment configuration:

- `DATABASE_URL=jdbc:postgresql://<private-db-host>:5432/<database>?sslmode=verify-full` (use your provider's approved CA/hostname settings).
- `DATABASE_USER`, `DATABASE_PASSWORD` — server-side only.
- `BOOTSTRAP_ADMIN_EMAIL`, `BOOTSTRAP_ADMIN_PASSWORD` — first deployment only; remove afterward.
- `SECURE_COOKIE=true`, `API_DOCS_ENABLED=false`.
- `PORT` if required by the host; default 8080. Configure health check `/api/v1/health`.

The initial Compose database is on a private Docker network and is not published. Compose publishes API port 8080 to the local machine only; the Vite proxy can reach it. For remote environments use HTTPS and a same-origin application gateway.

The Docker image runs as a non-root account. Its build compiles but skips executing tests; CI must execute `mvn verify` separately with Docker/Testcontainers. A passing web build is not sufficient to release this application.

## Web: Vercel

The Vercel connector is enabled, but no project was created and no account settings were changed. Use repository root as the Vercel root, `npm ci` for installation, `npm run build` as build command, and `apps/web/dist` as the output directory.

Frontend code uses only relative `/api/v1/...` URLs. Before deploying, generate a root `vercel.json` using your actual HTTPS backend origin:

```sh
API_ORIGIN=https://your-api-host node infrastructure/configure-vercel.mjs
```

This creates route configuration (not a secret). Review it, then use it for your Vercel deployment. `/api/:path*` must be proxied to the backend before the SPA fallback. Do not use a VITE secret or call localhost from the deployed browser. Verify Set-Cookie forwarding and SameSite/Secure behavior through the deployed proxy. Never enable wildcard credentialed CORS as a shortcut.

`npm run dev` uses `API_PROXY_TARGET` only on the dev-server side; default is `http://127.0.0.1:8080`. This address is not bundled into frontend API calls.

## Managed PostgreSQL / Supabase

A managed database can be used through JDBC, without changing the Spring authentication model. Supabase connectivity is enabled in this conversation, but no project/schema was selected or mutated. Do not run the migration in a shared exposed Supabase public schema without first isolating it and reviewing API grants/RLS. Use a provider-supported direct/session PostgreSQL connection compatible with Flyway, transactions and row locks; do not silently use a transaction pooler that changes these semantics. Keep database credentials in the backend host only.

## Migrations

Flyway applies `backend/src/main/resources/db/migration/V1__identity_platform.sql` at startup. Never edit applied migrations after a real deployment; add a new versioned migration. Back up before schema changes. Use a migration-capable role during deployment and plan a restricted runtime role. Test a clean install and upgrade in staging. Plan names/prices are initial product configuration, not recorded payments.

To inspect generated OpenAPI locally, set `API_DOCS_ENABLED=true`, start Spring, and visit `/swagger-ui/index.html` or `/v3/api-docs` on the API. Disable this in production unless access is controlled.

## Backup / restore procedure (operator-run; not automated or tested here)

1. Enable managed PostgreSQL encrypted backups/PITR with separate retention and access controls.
2. Use `pg_dump --format=custom` with a dedicated backup role and an owner-only `.pgpass` file or provider secret injection. Do not put passwords in command arguments, source control, chat, or logs.
3. Encrypt the resulting dump with an approved tool/KMS (for example age), then store it in restricted object storage outside Git. Encryption keys must not share the dump's access boundary.
4. In an isolated staging database, decrypt a backup and use `pg_restore --no-owner --exit-on-error`. Verify schema/migration history, user isolation, counts, and a login/business/subscription flow.
5. Record recovery point/time and perform regular restore drills. Financial ledger reconciliation must be added when financial modules are implemented.

Do not delete Compose's `postgres` volume to reset a real installation. It contains the database. No backup files should be checked into this repository.

## Android

No Android app or signed APK is produced in this foundation release. Android/Room/WorkManager/ML Kit/ESC-POS implementations and physical device validation remain later work; no hardware compatibility is asserted.
