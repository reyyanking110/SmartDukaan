# Phase 1 security and deployment-readiness audit

## Latest adversarial review — NO-GO (2026-12-06)

See [full severity-ranked adversarial report](STAGING-ADVERSARIAL-REVIEW.md) for
exploit scenarios, exact references, applied/required fixes and external dependencies.
This section supersedes earlier validation/design conclusions below.

| Finding | Severity/status | Current exact reference and evidence |
|---|---|---|
| Wrong PGDATA could be opened before job-time identity check | HIGH; source fix applied, native acceptance open | `infrastructure/staging/phase1/restore-target-entrypoint.sh:1-18`, `compose.restore.yaml:63-112`: read-only pg_controldata attestation check before fixed postgres exec. Fake startup tests passed; no real PG startup. |
| Source fencing / credential / privileged-writer separation | HIGH open | `restore.sh:27-71`, `deployment_preflight.py:22-53`: name/path/ID/role/DB controls do not independently establish source write fencing or distinct secret values. No cutover permitted. |
| Bearer replay and physical hardware proof | HIGH open | `backend/src/main/java/com/smartdukaan/pos/OidcAdminFilter.java:56-85,115-170`: identity binding/expiry/AMR/ACR inspected; no app-session-bound nonce, per-request WebAuthn proof or immediate revocation. Approved IdP semantics/signed tests required. |
| Runtime image registry/provenance evidence | HIGH open | `image-candidates.json`, `image-review.json`: all images blocked; three candidate assignments match pinned GitHub metadata, no registry manifests/signatures verified. Backend/backup/OIDC digests null. |
| Backup provenance / off-host recovery | HIGH open | `backup.sh:30-48`, `restore.sh:72-88`, `recovery_check.py:20-57`: adjacent checksum and age do not establish sender/source; storage custody, signed/authenticated manifests, retention, actual drills/alerts remain unproved. |
| Default JWT converter can synthesize missing iat | MEDIUM; fixed in source, Java test unrun | `OidcAdminFilter.java:62-65,95-112`: strict raw claim checks before conversion. Added JUnit boundary cases and passing Python wiring test. |
| NaN/boolean/duplicate recovery evidence | MEDIUM fixed | `recovery_check.py:20-32,60-83`: strict numeric types and duplicate/nonfinite JSON rejection; adversarial Python cases passed. |
| Actual Java compilation/JUnit CI unavailable under current constraints | HIGH validation blocker | Actual offline Maven test-compile FAILED on uncached Boot4.0.10 parent; cached runtime lacks compiler and Maven3.5.0 is unsuitable. `.github/workflows/staging-adversarial-static.yml:1-42` is a prepared, unrun no-DB CI path. Existing verify workflow would start embedded PG/Flyway; not dispatched. |

**Executed:** 31 Phase 1 Python methods + three safe existing bootstrap negative
methods passed; ShellCheck0.11.0, shell syntax, official cached Compose schema,
Python/Java syntax and JSON/TOML/XML/YAML/documentation checks passed. Two bootstrap
tests were not run because they generate credentials. Java/JUnit NOT RUN; no CI
result on the latest uncommitted source exists. No fake or syntax test is evidence
of live TLS, SQL rollback, hardware possession, network isolation or recoverability.

**No containers, DB access, migrations, credentials/signing keys, deployment,
production changes, commits, pushes or merges performed. Final decision: NO-GO.**

---

## Current status — HIGH-finding remediation (2026-12-06)

**NO-GO remains.** See [complete control design, provenance and recovery runbook](STAGING-HIGH-FINDINGS-REMEDIATION.md).
The older audit below is historical, not evidence that the new controls have been
compiled or live-tested.

| HIGH finding | Current repository change / exact reference | Remaining closure blocker |
|---|---|---|
| Restore isolation | `infrastructure/staging/phase1/compose.restore.yaml:5-106`: dedicated target, owned internal network, no published ports; `restore.sh:27-71`: source role denial, fixed target DNS, independent system-ID match, actual TLS/least-privilege/one-client checks; `deployment_preflight.py:22-53`: path/project/subnet/attestation separation. | Independent DBA identity/credential custody, native SQL/HBA/network/grant tests, no-superuser/concurrent-target-writer proof. Source write fencing required before ANY future cutover; isolated drill never writes/freezes source. |
| OIDC identity / MFA | `backend/src/main/java/com/smartdukaan/pos/OidcAdminFilter.java:62-145`: RS256 pinned-key issuer/aud/kid validation, immutable sub→Actor binding, required mfa+hwk/ACR/five-minute auth_time; `Auth.java:60-67`: security-chain ordering; nginx `nginx.conf.template:33-70`, `api-proxy.conf:18-25`: subrequest token capture/identity-header overwrite. Gate follows SUPER_ADMIN actor, not bypassable raw URI prefix; exact normal auth/health paths remain exempt. | JDK/Maven unavailable: compilation/JUnit and signed JWT/real IdP/full-path/session/CSRF/logout tests outstanding. Approved issuer/key/kid/client/ACR/AMR/subject map must be independently supplied. No verified tenant/keys/secrets exist. |
| Images and recovery | `infrastructure/staging/phase1/image-candidates.json`: real public PostgreSQL/nginx index candidates with immutable metadata source; three artifacts explicitly unresolved. `recovery_check.py:20-46`: stale/failed/retention/drill/capacity evidence checks; remediation runbook sections 3–4 specify provenance, immutable retention, hourly jobs/copy, independent alerts and monthly restore acceptance. | Full approved image digest set absent (backend, backup, OIDC). Native compatibility/scans/attestations and scheduled off-host storage/retention/monitoring/alert delivery/actual restore proof absent. |

Validation this pass: **25 Python unittest methods passed**, including new isolation,
source-cluster/role rejection, recovery-policy and fake-tool negative cases; official
Compose schema, shell syntax, Python AST, JSON/TOML/YAML/XML and Java tree-sitter
syntax parsing passed. New Java policy/path regression tests were authored but NOT
compiled/executed. Fakes do not establish TLS, SQL rollback or cryptography. No
container/image pulls, DB connections, deployment, migrations, signing/credential
generation, production modification or commit/push/merge was performed.

### Current-pass files

Modified: `backend/pom.xml`, `backend/src/main/java/com/smartdukaan/pos/Auth.java`,
`backend/src/main/resources/application-staging.yml`; Phase 1 `compose.yaml`,
`compose.restore.yaml`, `compose.env.template`, `backend.env.template`,
`operations.env.template`, `nginx.conf.template`, `api-proxy.conf`,
`oauth2-proxy.cfg.template`, `restore.sh`, `validate.py`, `test_operations.py`,
`README.md`; `docs/STAGING-PHASE1.md`, `docs/STAGING-PHASE1-SECOND-PASS-REVIEW.md`
and this audit.

Created: `backend/src/main/java/com/smartdukaan/pos/OidcAdminFilter.java`,
`backend/src/test/java/com/smartdukaan/pos/OidcAdminPolicyTest.java`,
`docs/STAGING-HIGH-FINDINGS-REMEDIATION.md`; Phase 1
`deployment_preflight.py`, `recovery_check.py`, `test_high_controls.py`,
`image-candidates.json`, `subjects.json.template`, `recovery-inventory.json.template`,
`restore-postgresql.conf.template`, `restore-pg_hba.conf.template`.

---

**Historical first-pass evidence:** see [independent second-pass review](STAGING-PHASE1-SECOND-PASS-REVIEW.md)
for additional confirmed gaps, fixes, updated tests and remaining blockers. The
eight-test count below describes the earlier pass, not current coverage.

Date: 2026-12-06. Scope: every file in `infrastructure/staging/phase1/`, plus the referenced backend runtime/profile and Phase 1 runbook. Static source/configuration audit only; not a penetration test, image scan, deployment or certification.

## Verdict

**NO-GO for deployment.** The draft has reasonable private-network defaults and the confirmed static issues below have been fixed. Resolved image references, native parsers, identity policy, actual filesystem ownership, firewall enforcement, certificate validation, backup custody and recovery evidence remain prerequisites. No containers or infrastructure connections were used; no migrations, secrets, keys or deployment were generated/executed. Changes are local/uncommitted.

No critical issue was identified by this static review. That does not establish the absence of vulnerabilities in unknown images or the eventual environment.

## Severity-ranked findings

### High — fixed: operation connection data could override intended TLS/target

`restore.sh` passed unrestricted `PGDATABASE` to `pg_restore --dbname`. That option accepts URI/conninfo, not just a database name; connection-string settings can override libpq environment settings, including TLS mode. Inherited `PGSERVICE` settings can likewise override environment-based configuration for both operation scripts.

Both scripts now accept only restricted database/role identifiers, a single DNS hostname and numeric port, require the exact mounted pgpass/CA paths, unset service/hostaddr/options/password overrides, require `verify-full`, and bound connection establishment to ten seconds. Restore adds independently supplied source host and source database deny checks; **both target values must differ**. Regression tests exercise insecure TLS, conninfo/URI input, multiple hosts, socket paths, source matches and invalid approval before any database/encryption tool is reached.

Residual: different DNS spellings are not independent servers. Operators must confirm target identity, separate credentials, grants and network isolation. An approved operator controlling all inputs can defeat literal comparisons. Do not interpret the guard as protection against a malicious operator or database administrator.

### High — open release gate: actual MFA policy and identity binding are not proven

nginx protects both the exact `/api/v1/admin` root and its slash-prefixed subtree with an internal auth subrequest; matrix parameters are rejected. Public OIDC flow endpoints are intentional, not a published OIDC container port. The proxy allowlist is explicit, cookies are Secure/HttpOnly/host-only, logging is disabled, and issuer/email/TLS verification bypasses are explicitly false. A one-hour proxy cookie lifetime is now explicit.

However, an `openid email profile` token does not itself prove MFA. The approved IdP must enforce and demonstrate MFA, authentication freshness, recovery controls and authorization. The app session and IdP session are **independent and not identity-bound**: an allowed IdP identity can accompany a different authenticated application identity. Spring RBAC still applies. Obtain explicit security approval for this two-session design or implement/test identity matching before use. Proxy cookie expiration is not IdP session revocation or forced fresh MFA. Test both-session logout, revocation and denial paths. No approved IdP/tenant exists in the draft.

### High — open release gate: image pinning/compatibility remains unresolved

All image fields require external assignments, but Compose's nonempty-value requirement alone does not enforce a digest. There are **no approved actual versions/digests to verify**. Added `validate.py --image-env <PRIVATE_LITERAL_COMPOSE_ENV>` rejects placeholders, mutable tags, malformed digest references and root/non-numeric UID/GID assignments without printing their values. This check is opt-in and must be part of operator preflight; Compose does not invoke it automatically. It validates spelling, not artifact authenticity, existence or compatibility.

Before approval, supply verified immutable digests/provenance/SBOMs/scans for PostgreSQL 17, backend Java 21, nginx with auth_request, oauth2-proxy, curl with shell/sleep, and the PG17 client + age operation image. Check version-specific OIDC options and every command/health binary. The referenced backend Dockerfile still uses mutable build/runtime base tags; resolving/scanning the final artifact is required, and reproducible-build base pinning remains a supply-chain follow-up outside this directory.

### High — open release gate: backup recoverability, retention and off-host resilience

The script creates an application-schema custom dump in private tmpfs, encrypts with age, finalizes ciphertext, then writes a checksum. It exports neither role passwords nor original ownership/ACLs. A failure must not be treated as a completed backup. Dump/encryption diagnostics are private temporary files; normal success logs contain no names/credentials/data.

There is **no automated schedule, off-host transfer, retention enforcement, quota alert, restore drill or backup-age alert**. The local directory is not disaster recovery. Approve and implement the runbook's custodian/retention/RPO/RTO/off-host workflow before any real data. Checksums detect corruption, not sender authenticity; age recipient encryption does not authenticate who created the backup. Authenticate the source through an independent custody channel. Restore only trusted dumps: database definitions can execute code. Role/grant recovery is separate, and schema-only selection must be checked for extensions/large objects/cross-schema dependencies. The 128 MiB plaintext tmpfs may be insufficient; failure is intentional, but capacity and memory/swap protections require measurement.

### Medium — fixed: empty-target query had SQL wildcard ambiguity

`nspname NOT LIKE 'pg_%'` treated underscore as any character, wrongly excluding schemas such as `pgx_business` from the emptiness check. Replaced with a literal prefix check `left(nspname,3) <> 'pg_'`; the validator guards against regression. Public relations, routines and types are also refused. Restore keeps `--single-transaction --exit-on-error --no-owner --no-privileges`, with no clean/drop action. A nonempty normal source database is refused; errors roll back the restore transaction. The precheck and restore are separate connections: require a dedicated offline target without concurrent writers. Empty-target checking is not a complete malicious-object/security audit of a preexisting cluster.

### Medium — fixed: runtime privilege/mount hardening gaps

The backend previously relied on the image's USER. It now requires explicit numeric non-root UID/GID input. All bind mounts now use `create_host_path: false`, avoiding Docker creating misspelled missing input paths as directories. Every service has read-only rootfs, dropped capabilities, no-new-privileges, bounded process count and disabled core dumps. Existing memory/log bounds remain. Ownership/0600 pgpass, PostgreSQL key permissions, TLS key readability, encrypted host disks/no unsafe swap and host Docker access controls still require real-host inspection. PID limit 256 is a conservative draft setting, not measured capacity.

### Medium — fixed: static checks could silently disappear

The checker used Python `assert`, which disappears under `-O`/`PYTHONOPTIMIZE`. It now refuses optimized execution before checks. Expanded checks cover restore privilege/network boundaries, bind autocreation/read-only inputs, operation guards/encryption markers, process/core limits, immutable-image preflight and initial dependency conditions. Mutation tests prove several controls fail closed. The checker is intentionally specific to these drafts and is not a general policy engine or substitute for native validation.

### Medium — partially hardened / operational testing required: health and startup

Backend health originally piped wget directly to grep, testing only the final command exit status. It now requires wget success before inspecting the captured response. DB readiness remains deliberately listener-only (`pg_isready` can report ready despite HBA denial); the API's real DB health and gateway dependency on healthy probes provide later gates. The OIDC `/ping` probe is liveness, not successful discovery/login/MFA evidence. Gateway `nginx -t` checks config readability/syntax, not a working HTTPS listener or certificate validity.

Compose `depends_on` gates initial startup only. Unhealthy containers are not automatically restarted, and nginx's fixed DNS resolution needs reload/recreation after upstream address changes. Alerting and recovery drills are mandatory. Existing localhost DB rejection may produce probe-related database error logs; verify noise/retention without relaxing HBA.

### Low — open: operational logging and internal plaintext trust boundary

No commands dump environments, enable shell tracing, log passwords on argv, or print rendered secret files. nginx's access format omits URL/query/body/cookies; OIDC request/auth/standard logs are disabled; PostgreSQL statement/parameter logging is restricted. Java may echo JAVA_TOOL_OPTIONS: **never put secrets in JVM options**. Spring/driver startup and error logs still need synthetic redaction tests. Docker inspect/root can read backend environment and mounted files: raw env_file preserves literal secrets, not secrecy from host administrators. Never run/share non-quiet Compose config, inspect/env dumps or diagnostic bundles containing private config.

Gateway-to-backend and gateway-to-OIDC HTTP is plaintext on private Docker networks, not end-to-end TLS. This assumes a trusted dedicated host/Docker administrator; require mTLS/separate design if that trust boundary is unacceptable. HBA CIDR is subnet-based, not container-identity-based; separate least-privilege credentials are essential.

## File-by-file disposition

| File | Review/disposition |
|---|---|
| `compose.yaml` | Only gateway publishes host 443→8443; API/postgres on internal networks; OIDC has egress but no host port. Explicit backend UID, safe binds, process/core limits and wget status handling added. |
| `compose.restore.yaml` | Single job, no DB/API dependencies/startup; separate external network, read-only backup/identity inputs; safe binds and process/core limits added. External network isolation is an operator prerequisite, not proven by `external: true`. |
| `compose.env.template` | Placeholder inventory only; backend UID added. No actual secrets/hosts/digests. |
| `backend.env.template` | JDBC requires verify-full with CA; separate runtime/migration users; no bootstrap. Resolved URL must retain one sslmode/sslrootcert and correct schema, without duplicate override parameters. Migration credentials remain in API environment: restrict host access. |
| `operations.env.template` | Separate backup/restore renders; verify-full and mounted pgpass; independent source deny values added. |
| `nginx.conf.template` | TLS 1.2/1.3, hostname filter, bounded body/rates, redacted logs, internal MFA guard and no-store routes. Host-only routing/path canonicalization/header/CSP/cookie behavior requires native and browser negative tests. |
| `api-proxy.conf` | Fixed private upstream; canonical forwarded headers; identity/MFA headers cleared; no cache. Spring authentication remains authoritative. |
| `oauth2-proxy.cfg.template` | Explicit verification-safe switches and bounded cookie lifetime added; generic TOML parse passes. IdP policy and version-specific option parsing remain unverified. |
| `postgresql.conf.template` | TLS on, minimum 1.2, SCRAM password storage, external key/cert and reduced SQL/parameter logging. Existing data directory/config/auto.conf and actual negotiated settings must be inspected. |
| `pg_hba.conf.template` | Exact role/database/CIDR hostssl rules, remote default deny including IPv6, local peer; no remote trust or non-TLS allow. Actual rendered ordering and role grants must be tested. |
| `backup.sh` | Connection-data/TLS hardening; opt-in, encryption before finalization, private work dir/diagnostics; no automatic retention/deletion. |
| `restore.sh` | Connection-data/TLS/source-denial hardening, literal system-schema prefix test, checksum, trusted age input, transactional non-clean restore to empty target. |
| `validate.py` | Expanded structural checks, optimized-mode refusal and optional private image/UID preflight. No infrastructure or native startup. |
| `test_security.py` | New offline regression suite: mutations plus negative shell guards with fail-on-use fake database/encryption tools. Does not perform a successful backup/restore. |
| `README.md` | Updated audit/preflight instructions and limitations. |

## Safe validation executed

- **8 unittest methods passed**, including subcases for five accidental public port mappings, MFA/encryption/TLS regressions, unsafe restore privileges, auto-created bind mounts, mutable images/root UIDs and negative operation inputs. Fake tools were never reached in negative script tests.
- Both manifests passed official Compose JSON Schema validation using the locally cached public compose-spec schema. This is not native Compose interpolation.
- Structural validator passed, including 37 required main interpolation keys and restore-variable coverage.
- Both shell scripts passed `sh -n` and `bash -n`; no successful operations executed.
- OIDC template passed generic TOML parsing; Python files passed AST parsing; local documentation links and Git whitespace checked.
- Environment templates passed assignment syntax, duplicate-key and placeholder checks. No private-key markers found (limited check, not a general secrets scan).
- Expected negative preflight: unresolved `compose.env.template` rejected as an image/UID input. No values printed.
- Docker/Compose, nginx, PostgreSQL tools, age, oauth2-proxy and shellcheck are not installed; native parsers, ShellCheck, image/CVE scanning and runtime tests could not be run. Cached schema tooling is not an application dependency and was not added to Git.

## Mandatory real-environment testing before GO

1. On an approved target, resolve private files and immutable artifacts; run quiet native Compose config and version-specific nginx/PG/OIDC parsing without publishing secrets. Verify numeric ownership, key/pgpass modes, mounts, process/memory limits, host encryption/swap, artifact provenance and patch/CVE status.
2. Inspect effective published ports, Docker/host/cloud firewall routing (including IPv6/direct container routing) from an authorized external network. Public probes to DB/API/OIDC must fail. Verify only gateway HTTPS is reachable and wrong-host traffic denied. Confirm the restore network cannot route to source/production and restore credentials cannot access either.
3. Exercise trusted-CA/matching-host success and wrong-host/untrusted/expired CA and non-TLS failure for JDBC/libpq. Inspect effective server TLS/HBA settings, including preexisting `postgresql.auto.conf`, grants and inherited configuration. No silent insecure fallback is acceptable.
4. Test real IdP MFA, unverified/unlisted identities, fresh/expired/revoked sessions, proxy-vs-app identity mismatch, forged headers, encoded/matrix/path variants, CSRF, both-session logout and Android role restrictions.
5. Test fail/recover/restart/IP-change health behavior, certificate renewal and HTTPS monitoring. Separately approve any backend start: it runs Flyway.
6. With synthetic approved data only, run encrypted backup + independent off-host custody/checksum/retention/alerts. Restore to a dedicated empty isolated target; prove wrong source identity/nonempty target/corruption/wrong decryption identity/TLS failure/disk-full fail closed. Check grants/schema dependencies/row and financial totals/Flyway state. Measure RPO/RTO and tmpfs capacity; ensure no plaintext survives or spills to unsafe swap.
7. Trigger synthetic authentication/DB/application errors and inspect protected logs/argv/process metadata for secrets and sensitive records. Verify restricted access and retention; do not export raw diagnostics.

None of these runtime steps was performed or authorized by this audit.
