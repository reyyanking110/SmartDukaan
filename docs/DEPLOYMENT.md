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

## Controlled staging preparation (supersedes generic staging assumptions)

No target has been provisioned or deployed. Use [STAGING-ACCEPTANCE.md](STAGING-ACCEPTANCE.md) for signing secrets, exact manual APK workflow and device/upgrade evidence. Do not use a production signing key or database for synthetic acceptance.

### Backend profile and permissions

Opt in with `SPRING_PROFILES_ACTIVE=staging`. `application-staging.yml` requires all DB settings (no credential defaults), separate `MIGRATION_DATABASE_USER`/`MIGRATION_DATABASE_PASSWORD`, `DATABASE_SCHEMA` (default `dukaan`), verified PostgreSQL TLS, graceful shutdown and a bounded connection pool. Supply a JDBC URL containing `sslmode=verify-full` and `currentSchema=dukaan` (or the approved schema), plus a mounted trusted CA via `sslrootcert` if needed. The schema must already exist: Flyway schema auto-creation is disabled. V1–V4 remain unmodified.

Pre-provision external role credentials in the secret manager; the operator-reviewed `infrastructure/staging/permissions.sql` grants schema usage, table CRUD and sequence usage, not schema ownership/CREATE/TRUNCATE. Execute it as the approved DBA with `psql -v migration_role=APPROVED_MIGRATOR -v runtime_role=APPROVED_RUNTIME -v schema=APPROVED_SCHEMA -f infrastructure/staging/permissions.sql`. Identifiers are placeholders, not accounts to invent. Confirm roles are distinct, non-superuser, NOCREATEDB/NOCREATEROLE/NOBYPASSRLS and the runtime has no inherited administrative membership. The startup guard checks TLS settings, matching runtime/migration schema, role attributes and absence of runtime CREATE privilege. It does not independently audit all inherited privileges or provider networking.

Migration credentials are necessarily available to Flyway in the application process in this profile; for stronger isolation run migrations as a separate protected deployment job and review an alternative runtime-only profile. Do not give either identity public Data API access. Clean/upgrade synthetic SQL tests are not evidence of a managed TLS/least-privilege deployment.

### HTTPS, rate limits and administrator MFA boundary

`infrastructure/staging/nginx.conf.template` and `staging-api-proxy.conf` are a reviewed starting template, not deployed infrastructure. Render only `STAGING_HOST`, retain nginx `$variables`, supply real TLS certificates and private `api:8080`/`oauth2-proxy:4180` services. Mount the proxy include at `/etc/nginx/staging-api-proxy.conf`, web assets at `/srv/dukaan-web` and TLS files at the referenced secret paths. Keep the backend origin inaccessible except through this gateway. Validate with `nginx -t` in the target environment before serving traffic.

The template sets HTTPS, body limits, login/API rate limits (429), API no-store and SW revalidation. `/api/v1/admin/` uses `auth_request`; absent/failed identity-gateway authentication fails closed. Configure the **approved external provider** to require actual MFA/AMR/ACR and an administrator group, test bypass attempts and block direct-origin access. OAuth login alone is NOT MFA. No OIDC provider, cookie keys, TLS certificates, DNS or firewall was configured here. This is not application-native MFA. If using Vercel, its API origin must route through the reviewed security boundary; the rewrite generator alone does not enforce admin MFA/rate limits.

Health probe remains `/api/v1/health` (database SELECT); JSON request telemetry includes generated `X-Request-ID`, status and duration, never request paths/bodies/headers/identities. The staging profile uses structured console logs; unexpected controller failures use a generic response and error class, not raw SQL/exception text. Restrict framework/ingress diagnostic logs and add alerting/retention externally; allowlisted request telemetry is not a guarantee that every library/startup/provider log is redacted.

### Operator-assisted recovery

Recovery is disabled unless `CREDENTIAL_RECOVERY_ENABLED=true`. Enable only AFTER validating the administrator MFA/private-origin boundary. An independently authenticated super-admin may `POST /api/v1/admin/users/{id}/credentials` with `temporaryPassword` (externally supplied, 16–200 characters) and a nonempty reason; the response is 204 with no credentials. The endpoint hashes through the existing encoder, forces password replacement, revokes all target sessions and appends a recovery audit event without the password/free-text reason. Self-reset through this endpoint is forbidden. Verify identity out-of-band and deliver through an approved secret channel. This does not implement public email recovery, second-admin enrollment, compromised-admin recovery or a complete break-glass process. Never put the body in shell history/logs or send credentials through chat.

### Dependency scanning

`.github/workflows/security-audit.yml` adds npm auditing, backend CycloneDX SBOM/Trivy HIGH/CRITICAL gating and a backend image scan. It is manual or triggered by dependency/build-file PR changes and never deploys. Scan execution/results must be checked; unavailable vulnerability databases or findings block the scan, not count as success. Android transitive vulnerability coverage, licensing, image pinning and supply-chain policy remain additional gates.

**Current staging admission decision:** do NOT expose or deploy this candidate yet. Functional CI `47800239825` is green, but security CI `47800239745` still blocks on two CRITICAL Spring WebMVC 6.2.19 findings. Complete an approved compatible framework remediation and clean rescan in addition to supplying/validating the external configuration above. No signed staging artifact exists; only reference CI APKs were produced. Preparing this runbook is not authorization for production deployment.

**WebMVC security update:** The earlier two-Critical WebMVC 6.2.19 snapshot is superseded by the coordinated Boot 4.0.10/Framework 7.0.11 remediation. Code verification `47896692985` and all four security gates `47896693043` pass on `c860ec9`; see [dependency upgrade report](DEPENDENCY-UPGRADE-REPORT.md) for exact evidence, scope and final-commit rerun requirements. External configuration, independent review and live/device acceptance remain release blockers; no deployment has been performed.

Final review/approval gate: [FINAL-POST-UPGRADE-REVIEW.md](FINAL-POST-UPGRADE-REVIEW.md). Code `586a8b7` has green final functional/security runs `47898619704` / `47898620495`; PR #3 remains draft and unmerged. Require human approval plus all staging infrastructure, historical restore/upgrade, signing, live/device and operational checks before deployment. No environment has been deployed by this review.

PR #3 is now merged at `80a8b19a195b1f933e300719878e82a2dea1e3b7`; post-merge functional/security CI passes. [Post-merge release handoff](POST-MERGE-RELEASE.md) records exact artifacts and protected staging build prerequisites. The available reference APK is **not** staging; no signed staging build exists. Merge authorization did not include deployment or destructive DB operations, and none were performed.
