# Phase 1: low-cost secure staging configuration draft

**Superseded design sections:** see [current HIGH-finding remediation](STAGING-HIGH-FINDINGS-REMEDIATION.md).
Restore now uses an owned internal network/target; staging admin identity is
cryptographically bound to the app user. Runtime approval/evidence is still absent.

## Decision and boundaries

Verified remote main: **`e73951d38d239ae5bb81e37eb9f239e7ad79628a`**. Application/workflow
code has not changed. Existing local [implementation plan](STAGING-IMPLEMENTATION-PLAN.md)
and [readiness checklist](STAGING-READINESS.md) remain governing approval/acceptance
records. This phase prepares a Compose configuration, not a live staging environment.
No purchase, infrastructure access, credential/key creation, deployment, migration,
DB write, production change, commit, push or merge performed.

Recommended target remains one dedicated 4 GB/2 vCPU Linux VM (prior public price
comparison: $24/month host-only example), plus separately approved domain, IdP and
encrypted off-host backup. This is not a purchased plan or tested capacity guarantee.
A named Linux/DB operator is mandatory. Resource limit placeholders must fit measured
JVM heap/native headroom + PostgreSQL + nginx/OIDC/probes/jobs + host OS. Build Java
and React in approved CI/off-host, not on the memory-constrained staging VM.

**No approved MFA tenant exists in the supplied inputs.** The OIDC adapter is
prepared for the future approved integration; it does not assert that MFA is
configured. Signing remains the existing protected workflow, not part of Compose.

Security review follow-up: see [Phase 1 security audit](STAGING-PHASE1-SECURITY-AUDIT.md)
for fixed issues, new preflight/regression checks and remaining NO-GO gates. Restore
requires independently supplied SOURCE_DATABASE_HOST/SOURCE_DATABASE_NAME, with a
different target host and database name. All services now require a numeric non-root
UID/GID, all binds must preexist, and image digests require explicit preflight.

## 1. Topology and controls

```text
browser (admin MFA + app session) / Android (shop app session)
                 HTTPS 443
                     |
         nginx :8443 + read-only React dist
          |         |                 |
      private api   /oauth2/      /admin/ auth_request
          |           +---------- private oidc -> external approved IdP
          |
     verified PostgreSQL TLS -> private postgres + existing durable PGDATA
          |
     opt-in encrypted backup -> operator-authenticated off-host copy

Restore: separate Compose project -> preexisting empty isolated TLS DB/network
```

Only `gateway` publishes a port. `frontend` and `database` are internal Compose
networks. `edge` gives OIDC outbound IdP access and gateway connectivity; api has no
edge/public port. Private service names `api`, `postgres`, `oidc` and container
loopback addresses are logical internal addresses, not hardcoded infrastructure
hosts. The DB's chosen private DNS alias must match its supplied certificate SAN.
Host firewall must ALSO prevent public DB/backend/operator access; Docker networking
is not proof of host policy. No Docker socket/host network/privileged mode is mounted.

Containers are read-only, drop all capabilities, use no-new-privileges, bounded log
files and explicit memory limits. PGDATA/backups are approved host directories;
read-only files/CA/keys must have verified numeric UID/group access. Backend image
already runs as its `app` user. Gateway image must support non-root nginx, the
`auth_request` module and port 8443. Not every nginx/OIDC image has shell/probe tools.

React is served from **`apps/web/dist`** by nginx; no separate Node service is needed
at runtime. Web uses relative `/api/v1`; no CORS wildcard or client localhost calls.
NGINX supplies API-first routing, API no-store, SW revalidation, immutable hashed
assets, SPA fallback, HTTPS headers, request/body limits and safe access logs. Admin
prefix root and `/api/v1/admin/` require an internal OIDC auth subrequest. Semicolon
paths are rejected to avoid matrix-parameter normalization bypass. Acceptance must
also test encoded/slash/path variants against actual nginx/Spring versions.

MFA proxy does not replace Spring login/session/CSRF/tenant checks. It authorizes
only an approved explicit admin allowlist; no domain-wide allow fallback. IdP must
enforce MFA, groups and expiry. Confirm auth-request behavior on the selected OIDC
version. OIDC's secure `__Host-` cookie is separate from Spring's secure
SameSite=Strict `sd_session`. No automatic API-to-HTML login redirects: missing MFA
returns 401/403. An authorized tester first visits `/oauth2/start?rd=/`, completes
IdP MFA, then uses web app login. The app does not itself provide an MFA-login
button/complete identity federation. Verify session refresh, IdP failure and logout
of BOTH sessions. No identity-binding between IdP email and Spring admin account is
implemented: enforce authorized operator identities and explicitly review this
limitation before acceptance. Native Android intentionally rejects SUPER_ADMIN.

## 2. Files and values to render privately

All drafts live in `infrastructure/staging/phase1/`. No real hostname or secret has
been inserted. Select a private external configuration directory; never render
secrets/keys into this checkout. Existing `planning/` files remain planning records;
Phase 1 uses different mount paths/ports consistently as described in its README.

### Compose interpolation (`compose.env.template`)

| Group | Required variable names and meaning |
|---|---|
| Isolation/address | `STAGING_PROJECT`, `PUBLIC_BIND_IP` (gateway host bind), `STAGING_DATABASE`, `DB_HEALTH_ROLE`, `DB_TLS_HOST` (certificate SAN/Compose alias), `DATABASE_NETWORK_CIDR` (non-overlapping subnet matching HBA). |
| Pinned images | `POSTGRES_IMAGE` (PG17), `BACKEND_IMAGE` (selected tested SHA), `OIDC_IMAGE`, `NGINX_IMAGE`, `CURL_IMAGE` (sh/sleep/curl present), `BACKUP_IMAGE` (PG17 tools + age + sha256sum + awk). Use repository@sha256:digest, no mutable tag at approval. Existing `infrastructure/backup.Dockerfile` is a build starting point, not a pinned/scanned approved job image. |
| UID/GID | `POSTGRES_UID_GID`, `OIDC_UID_GID`, `NGINX_UID_GID`, `PROBE_UID_GID`, `BACKUP_UID_GID`: verified numeric uid:gid from chosen image, able to read intended files only. Never chmod private keys world-readable. |
| Normal paths | `PRIVATE_CONFIG_DIRECTORY`, `BACKEND_ENV_FILE`, `PGDATA_DIRECTORY`, `DB_TLS_DIRECTORY`, `DB_CA_FILE`, `PUBLIC_TLS_DIRECTORY`, `ADMIN_ALLOWLIST_FILE`, `WEB_DIST_DIRECTORY`, `OPERATIONS_SCRIPT_DIRECTORY`. Absolute existing host paths, owner-restricted. Required rendered names listed below. |
| Backup paths | `BACKUP_DIRECTORY`, `BACKUP_ENV_FILE`, `BACKUP_PGPASS_FILE`. Backup profile is opt-in; Compose may still require its interpolation values during config parsing. A path placeholder is not a secret. |
| Resource limits | `JVM_MEMORY_OPTIONS`, `POSTGRES_MEMORY_LIMIT`, `BACKEND_MEMORY_LIMIT`, `OIDC_MEMORY_LIMIT`, `GATEWAY_MEMORY_LIMIT`, `PROBE_MEMORY_LIMIT`, `BACKUP_MEMORY_LIMIT`. Explicit measured limits and headroom; do not copy an arbitrary heap value. |
| Separate restore | `RESTORE_PROJECT`, `RESTORE_NETWORK`, `RESTORE_ENV_FILE`, `RESTORE_INPUT_DIRECTORY`, `RESTORE_CA_FILE`, `RESTORE_PGPASS_FILE`, `AGE_IDENTITY_FILE`; reuses operations image/UID/limit/script path. Never resolve to active staging/production resources. |

### Rendered application/DB/gateway files

- **backend.env** from `backend.env.template`: exact `SPRING_PROFILES_ACTIVE=staging`,
  `PORT=8080`, `DATABASE_URL` with `sslmode=verify-full`, `sslrootcert=/run/db-tls/ca.crt`
  and correct `currentSchema`; `DATABASE_USER/PASSWORD`; distinct
  `MIGRATION_DATABASE_USER/PASSWORD`; `DATABASE_SCHEMA`; recovery false. Compose
  force-sets staging/port to match gateway. No bootstrap values in routine config.
  `env_file.format: raw` requires **Compose 2.30+** and preserves literal password
  characters. File is environment DATA, not shell code; do not quote raw values as
  shell strings. Host Docker admins can inspect env; approve host/secret policy.
- **postgresql.conf**, **pg_hba.conf**: choose max_connections/shared_buffers within
  resource budget, exact application DB/runtime/migration/backup role and private
  CIDR; TLS/SCRAM only for TCP, reject all other remote peers. Default 10-connection
  Hikari pool plus Flyway/backup/admin concurrency must fit. `local ... peer` is
  for approved OS identities, not public passwordless access. The mounted
  `server.crt/server.key` under DB_TLS_DIRECTORY must have certificate SAN DB_TLS_HOST
  and key ownership matching POSTGRES_UID_GID, typically key mode 0600. Client CA
  must validate that exact server chain. No disabling TLS to make it start.
- **nginx.conf**, **api-proxy.conf**: render `<STAGING_HOST>` ONLY, retain all nginx
  `$variables`. Copy provided api-proxy.conf into private config. Public TLS
  directory must contain supplied `fullchain.pem/privkey.pem`, narrowly readable by
  nginx UID/group. Host 443 maps container 8443. No HTTP listener/ACME automation
  supplied: separately approve DNS-based renewal or external issuance/renewal and
  nginx reload. No certificates/private keys created here. Set trusted public DNS
  to the approved host only AFTER approval. Rendered name must be DNS-safe, not
  arbitrary nginx syntax; run native `nginx -t` later before start.
- **oauth2-proxy.cfg**: approved HTTPS issuer, client ID, externally supplied client
  secret/cookie secret, callback `https://<STAGING_HOST>/oauth2/callback`. Private
  ADMIN_ALLOWLIST_FILE one approved email per line; IdP enforces actual MFA and
  authorized identities/groups. Review config options against pinned version;
  errors/auth data must not leak through platform logs. Never enable insecure
  email/issuer/TLS skipping. Group/auth-claim additions need independent review.
- **existing initialized PGDATA**: mounted read-write, not a fresh empty volume.
  Official PostgreSQL entrypoint is intentionally bypassed (`entrypoint: postgres`),
  so there is NO auto-initdb/default account/password. Missing/uninitialized data
  fails startup. A separate approved DBA process must supply cluster, DB, schema,
  roles and grants. No automatic initialization SQL is mounted. The existing
  permissions.sql is review material, not run here. Schema ownership/no runtime
  CREATE/superuser/CREATEDB/CREATEROLE/BYPASSRLS/inherited bypass must satisfy guard.

**Secret inventory:** externally supplied runtime/migration/DB operator/backup role
passwords (backup via pgpass), OIDC client/cookie secrets, public/DB TLS private
keys, backup decrypt identity/off-host access/encryption credentials, private
operator/registry/DNS/alert credentials where needed. The age backup recipient and
public certificate fingerprints are non-secret. First-admin temporary password and
Android key material remain separately approved, externally supplied/private.
Do not create ANY of these to fill placeholders during preparation.

## 3. Startup order — instructions for later approval, NOT executed

1. Approve target/account/budget, exact code/images/hostnames, trusted operator,
   IdP MFA policy, firewall, storage, RPO/RTO and private configuration review.
2. Separately approve provisioning/DB initialization/TLS issuance where required.
   DBA prepares isolated PG17 data directory, schema/roles/grants; custodian supplies
   keys/CA/secret files. No localhost DB shortcut or public DB port. Avoid SQL/log
   parameter logging. Precreate writable backup directory for backup numeric UID.
3. Build and scan backend image/React dist/offline operation images in approved CI;
   verify all selected UIDs/binaries and memory assumptions. Mount built React
   assets read-only. Protect source artifact access and resolve exact digests.
4. Render external private files; validate placeholder absence, path existence,
   permissions, DNS-safe names, image digests, Compose interpolation/schema and
   native nginx/PG/OIDC configuration. Do not use `docker compose up` as a parser.
5. After EXPLICIT deployment and DB-migration approval, start PostgreSQL only and
   verify actual TLS-authenticated runtime/migration/backup connections and grants.
   `pg_isready` health is listener status only and may succeed despite rejected
   authentication. No claim that this is TLS/account validation.
6. Start `api`: startup automatically runs **Flyway V1–V4** using migration identity,
   then staging privilege/schema guard. Stop on failure; do not baseline/repair/clean
   or edit applied SQL. Backend health calls real DB `select 1`; chosen Alpine image
   must include wget/grep. JAVA_TOOL_OPTIONS is non-secret and may be echoed by Java.
7. Start `oidc`, then `probes`, then `gateway`. Compose dependencies enforce that
   DB/api/probe health succeeds before gateway start. `/ping` and HTTP200 probes
   are liveness only, NOT proof of upstream IdP MFA or full API semantics.
8. Verify public HTTPS, correct-host handling, no public upstream ports, rate/body
   limits, no-cache/headers, positive/negative admin MFA including path variants,
   app cookies/CSRF and log redaction. Gateway health `nginx -t` checks config only;
   run real external HTTPS checks from authorized device network separately.
9. Only with first-admin approval/zero count: private bootstrap procedure; remove
   both secrets after creation. Web first-password change → relogin → create
   owner; owner temporary credential privately delivered for Android. No native
   Super Admin support promised. Deployed auth and real DB state are unknown now.

Later-only command shapes (placeholders cannot be used literally):

```sh
# Parsing only; may read secret file paths, never publish rendered stdout/config.
docker compose --env-file <PRIVATE_COMPOSE_ENV> -f <PHASE1_COMPOSE_PATH> config --quiet
# Separate operator approvals required before EACH start; api startup migrates DB.
docker compose --env-file <PRIVATE_COMPOSE_ENV> -f <PHASE1_COMPOSE_PATH> up -d postgres
# Subsequent authorized starts: api, oidc, probes, gateway, in that order.
```

An image/UID/mount/config failure must stop progression. depends_on gates initial
startup only, not continuous failover. Compose does not restart unhealthy containers
merely because health fails. Configure external alerts/operator response. nginx
resolves fixed upstream service names at startup: after api/oidc replacement or IP
change, validate and reload/recreate gateway so stale addresses do not cause 502s;
exercise this failure/recovery case. Back up
before approved changes; do not down -v/delete PGDATA or uninstall unresolved queues.

## 4. Backup, off-host copy and isolated restore

These are **procedures/tools prepared only**, not executed, scheduled or validated
against data. Run only after target-specific operation approval.

### Backup

1. DBA grants a dedicated backup role CONNECT, schema USAGE, SELECT on every
   required table/sequence (including future migration tables and schema history),
   without runtime-write/superuser privileges. Supply private exact-match pgpass
   file mode 0600 owned by backup numeric UID and readable CA. No password argv.
2. Render separate private backup environment from operations.env.template:
   PGHOST/PORT/DATABASE/USER/PASSFILE, PGSSLMODE=verify-full, PGSSLROOTCERT,
   independently checked EXPECTED_DATABASE, APPLICATION_SCHEMA (non-public),
   externally supplied BACKUP_AGE_RECIPIENT, OPERATIONS_APPROVAL=staging-backup.
3. Approved job runs only backup service via `docker compose ... --profile
   operations run --rm --no-deps backup`, NOT `up` of a whole profile. pg_dump17
   creates custom-format application-schema dump including Flyway history; no
   cluster roles/passwords/source ownership/ACLs are exported. age encrypts the
   dump; only after successful dump+encryption is encrypted output finalized and
   checksum written. No completed claim unless both files exist and job exits 0.
4. Plaintext/diagnostics live in per-job private tmpfs (initial cap 128 MiB) and are
   removed on exit. This bounds fixture-size jobs; if dump exceeds capacity it
   fails, never silently skips records. Approve/retest larger memory/tmpfs or a
   separately designed streaming backup before growth. Host root can inspect
   memory; restrict operator access/core dumps and require encrypted/no host swap
   or an approved swap policy to prevent plaintext spill. No remote logs of data.
5. Named operator authenticates checksum/source, transfers ENCRYPTED output +
   checksum to an independently encrypted/access-controlled off-host destination
   using approved existing credentials, records timestamps/count/provenance and
   verifies remote checksum. Local backup folder is not off-site resilience.
   Scheduling, retention/delete policy, off-host transfer and failure-alert
   integration require operator configuration; NOT auto-enabled here. No deletion
   commands supplied. Test actual restore before considering backup successful.

### Restore drill (never production or active staging)

1. Separate approval names exact isolated empty restore DB/network, operator,
   source authenticated backup, acceptable writes and RPO/RTO. Custodian supplies
   existing age decrypt identity privately. Do not mount production CA/credentials.
2. DBA preinitializes a separate PG17 target with verified TLS and isolated network,
   an appropriately scoped restore login (CREATE needed for application schema),
   and no application schema/relations. Protect roles/grants separately. Render
   compose.restore.yaml using a distinct RESTORE_PROJECT/RESTORE_NETWORK and
   operations.env with EXPECTED_DATABASE matching target, BACKUP_FILENAME basename,
   and OPERATIONS_APPROVAL=isolated-staging-restore.
3. Use only `docker compose ... -f <PHASE1_RESTORE_COMPOSE_PATH> run --rm --no-deps
   restore`. Separate manifest starts no DB/api/gateway and connects only the
   preapproved network. Script refuses mismatched DB/TLS, nonempty target or invalid
   filename/checksum. Operator must still verify target identity—matching a name
   is not proof a host is nonproduction.
4. age decrypts into private tmpfs. pg_restore17 uses --single-transaction,
   --exit-on-error, --no-owner, --no-privileges; no --clean/drop/trigger disabling.
   Restore only trusted authenticated dumps: PostgreSQL restore executes database
   definitions. Review on isolated target; don't treat arbitrary dumps as inert.
5. DBA reapplies reviewed role/grant configuration separately (not copied blindly
   from source). Compare schema/Flyway history, synthetic row counts/tenant IDs,
   UUID idempotency, password-hash compatibility, original sale/return/ledger totals,
   immutable triggers. Run approved backend acceptance against restore target;
   startup can migrate it and requires separate DB approval. Record elapsed restore
   time and recovery point. No production endpoint switch or automatic rollback.

## 5. Android protection unchanged

Compose doesn't sign/build Android. Retain `.github/workflows/staging-apk.yml`,
protected `staging` reviewers/ref rules; approved API URL and public signer SHA-256;
existing externally supplied STAGING_KEYSTORE_BASE64/PASSWORD, STAGING_KEY_ALIAS,
STAGING_KEY_PASSWORD; increasing version_code and explicit dispatch permission.
No keys/signature/checksum generated here. Configured physical install, first owner
login/change, logout/restart/offline/sync/upgrade and signer/data-retention tests
remain in STAGING-ACCEPTANCE.md. No debug/default signer substitution.

## 6. Validation results and remaining prerequisites

**Executed safely offline:**
- YAML parsing and validation of both manifests against the public official
  Compose JSON schema fetched from `compose-spec/compose-spec/schema/compose-spec.json`.
- `sh -n` on backup.sh/restore.sh (parses only, no operation).
- `validate.py`: structural checks of private ports/networks, required variable
  coverage, no automatic initdb, capability/read-only boundaries, MFA route guards,
  TLS/restore markers and shell syntax. No placeholder resolution/secret generation.
- Checked local links and Git whitespace. Only draft files changed.

**Not executable in this sandbox:** Docker/Compose engine, nginx, PostgreSQL,
pg_dump/pg_restore, age and selected OIDC binaries are absent. Therefore official
Compose schema validation is NOT a successful `docker compose config`, image/UID
compatibility check, `nginx -t`, native PostgreSQL/OIDC parser, health probe, TLS/MFA,
backup/restore or live acceptance test. Placeholder configs intentionally cannot
pass native startup. All these native/rendered tests are mandatory after inputs and
approvals; do not label syntax markers as verified security controls.

Before implementation approval supply: provider/account/region/budget and named
operator; approved public/private DNS, firewall/CIDR plan and persistent encrypted
storage; reviewed image digests/UIDs/resource limits; preinitialized isolated PG17,
separate runtime/migration/backup roles and TLS/private inputs; approved MFA IdP,
client/explicit allowlist/MFA policy/recovery and private secrets; public/DB TLS
material/renewal owner; web/backend artifact provenance; private backup/decrypt and
off-host access/retention/alerts; distinct restore target; protected Android signer
and approval owners; synthetic test/device plan. Then explicitly approve limited
provision/config/deploy/migration/sign/install steps—none is authorized now.

A complete runnable dry-run cannot be honestly claimed without those inputs and
native tooling. No production operation or unrequested credential generation is
necessary to finish the remaining design/native-validation review.

## Second-pass safety updates

See [second-pass review](STAGING-PHASE1-SECOND-PASS-REVIEW.md). Operation jobs force
libpq GSS encryption off to require certificate-verified TLS. Restore validates
source identifiers and normalizes host case/trailing dot, but DNS aliases and
operator inputs still cannot prove isolation. Restore snapshots encrypted input
before hashing and decrypting: the 128 MiB tmpfs must hold **ciphertext plus plaintext
dump plus diagnostics/TOC**. Approve capacity and prove oversize failure; do not
redirect plaintext to a persistent disk as a workaround. Backup consumers require
both files and successful job evidence; checksum failure may leave orphan ciphertext.
