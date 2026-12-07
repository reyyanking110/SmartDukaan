# Deployment and recovery runbook

**Status: not deployed or production-approved.** Follow [release gates](RELEASE-CHECKLIST.md) first. Commands below are operator instructions, not evidence they were executed successfully. No cloud projects, secrets or production tables were mutated in this audit.

## 1. Approved environment and database

Use a separate PostgreSQL 17 staging database first. Obtain approved host/database/user/CA and recovery requirements through your secret manager, not chat or Git. If using Supabase, select the intended project explicitly and isolate application tables from exposed schemas/Data API grants. The connector listing alone does not approve a target.

Backend host secret environment (exact variable names):

| Variable | Required setting |
|---|---|
| `DATABASE_URL` | `jdbc:postgresql://APPROVED_DB_HOST:5432/APPROVED_DB?sslmode=verify-full` with approved CA/hostname; never use the example literally |
| `DATABASE_USER`, `DATABASE_PASSWORD` | Dedicated server-side connection credentials |
| `SECURE_COOKIE` | `true` for HTTPS deployment |
| `API_DOCS_ENABLED` | `false` unless isolated staging access is controlled |
| `PORT` | Host-provided HTTP port, default `8080` behind TLS gateway |
| `BOOTSTRAP_ADMIN_EMAIL`, `BOOTSTRAP_ADMIN_PASSWORD` | First deployment only; password >=16 characters, supplied through secrets; remove after initial forced password replacement |

For a private non-default schema, pre-provision it with the correct owner/grants and use the approved JDBC `currentSchema` plus `SPRING_FLYWAY_DEFAULT_SCHEMA`/`SPRING_FLYWAY_SCHEMAS` consistently. Verify migration and runtime search paths in staging. Never expose database/service-role credentials to Vite or Android. Do not disable certificate validation to make connectivity work.

## 2. Build/test and backend deployment

Use Node 24+, Java 21, Maven 3.9+, Android SDK 35 for the full verification environment:

```sh
npm ci
npm test
npm run lint
npm run build
(cd backend && mvn -B verify)
docker build -t smart-dukaan-api:release backend
```

Deploy that image to the approved Render/Railway Docker service, with `backend` as build context when the provider builds it. Image runs non-root; its Dockerfile skips test execution, so the prior CI/test gate is mandatory. Spring health endpoint: `/api/v1/health`. TLS terminates at the provider/gateway; restrict direct API origin access and trust forwarded headers only from that gateway. No production hostname or deployment ID is configured by this runbook.

Flyway runs **V1–V4** on startup. V4 retains new purchase tender methods; historical NULL methods mean unknown. Validate fresh install and upgrade from a copy of the previous schema, row counts, tenant references and append-only triggers. Never edit an applied migration or disable financial immutability triggers in normal operation. Do not start old application binaries against changed financial semantics without an approved rollback plan. Database restore is not a casual code rollback.

## 3. Same-origin web deployment on Vercel

Use repository root, Node 24+, install `npm ci`, build `npm run build`, output `apps/web/dist`. Before deployment, set `API_ORIGIN` to the **approved public HTTPS backend origin**, with no path, query, credentials or localhost address:

```sh
node infrastructure/configure-vercel.mjs
```

The command consumes `API_ORIGIN` from the environment and writes ignored `vercel.json`. Review API-first rewrite and security/cache headers. Deploy the audited commit/config through the approved Vercel project (none selected/created here). `/api/:path*` must proxy to Spring before the SPA fallback. Keep API calls relative to the web origin. Never enable wildcard credentialed CORS or add browser localhost calls.

Verify on actual HTTPS: Set-Cookie forwarding, Secure/HttpOnly/SameSite=Strict session, CSRF mutation rejection, cross-site rejection, subscription/tenant/branch enforcement, CSP compatibility with camera/PDF/BLE, API `no-store`, SW revalidation, hashed asset caching. Do not cache private API responses at CDN edges. Origin configuration tests are not proof that the deployed proxy behaves correctly.

PWA assets must be served at origin root. Register the browser in Settings and load the permitted catalog online before offline tests. Test disconnect → queue multiple sales → close/reopen → reconnect; retain payload UUIDs and conflicts. A service worker caches the shell, not durable off-device invoice backups. Preview port 4173 serves production web assets, not a running backend.

## 4. Android configured/signed release

In an Android build environment, inject `ANDROID_KEYSTORE_PATH`, `ANDROID_KEYSTORE_PASSWORD`, `ANDROID_KEY_ALIAS`, `ANDROID_KEY_PASSWORD` from a protected signing store. Do not create or expose signing secrets in Git/chat. Set `API_BASE_URL` below from the approved environment, ending in `/api/v1/`:

```sh
cd apps/android
./gradlew -PAPI_BASE_URL="$API_BASE_URL" assembleDebug assembleRelease testDebugUnitTest
# Inspect the actual resulting file names before running these commands:
apksigner verify --verbose --print-certs app/build/outputs/apk/release/app-release.apk
sha256sum app/build/outputs/apk/release/app-release.apk
adb install -r app/build/outputs/apk/release/app-release.apk
```

Without signing secrets, release output is **unsigned** (normally `app-release-unsigned.apk`). CI defaults to an intentionally invalid endpoint. Do not distribute that as a functional production build. Validate device installs/upgrades, minSdk 26 compatibility, Keystore, Room process-death/restart, WorkManager/doze, permission denial and physical scanner/printer behavior. These steps require real test devices/emulators and were not executed in the sandbox.

## 5. Backup and isolated restore drill

Enable managed encrypted backups/PITR with approved off-site retention first. `infrastructure/backup.sh` additionally requires PostgreSQL 17 `pg_dump`, age, a secret-injected PG connection, `BACKUP_AGE_RECIPIENT` (public recipient) and a writable `BACKUP_DIRECTORY`. Build the helper from `infrastructure` context:

```sh
docker build -f infrastructure/backup.Dockerfile -t smart-dukaan-backup infrastructure
# In a secret-managed job with pg_dump/age installed and PG* already injected:
BACKUP_DIRECTORY=/approved/backup-volume infrastructure/backup.sh
```

The non-root helper requires a writable mounted directory. Schedule it externally, alert on failure, verify generated `.sha256`, and copy encrypted dumps to restricted off-site storage. A local volume alone is not a backup. Keep private age identities separately recoverable.

On an **isolated, explicitly approved restore database**, with PG* set to that target and owner-only temporary storage:

```sh
umask 077
sha256sum -c "$ENCRYPTED_BACKUP.sha256"
age --decrypt --identity "$AGE_IDENTITY_FILE" --output "$RESTORE_DUMP" "$ENCRYPTED_BACKUP"
pg_restore --no-owner --exit-on-error --dbname="$RESTORE_DATABASE" "$RESTORE_DUMP"
# Remove plaintext only after required verification, under the approved retention policy.
```

Never point restore at the live database. Verify Flyway history, schema/constraints/triggers, inventory/movement reconciliation, sale/payment/tax/return totals, party debt, cash/expenses, tenant separation and login; measure RPO/RTO and recovery time, record operator/date/output checksums. Backup encryption and restoration have **not been executed** in this sandbox (pg_dump/age/Docker unavailable).

## 6. Monitoring and go-live acceptance

Configure provider health/availability/latency/5xx alerts, DB pool/storage/backup monitoring, stock conflict/blocked sync escalation and an on-call owner. Review log redaction; never log credentials, sessions, CSRF tokens, request financial/customer bodies or signing secrets. Current source does not provide a complete monitoring/alerting deployment. Apply edge rate/body-size limits, secret rotation and retention jobs. Complete security/accountant/hardware/manual load acceptance in RELEASE-CHECKLIST.md, then obtain explicit release approval. CI alone is not a go-live decision.
