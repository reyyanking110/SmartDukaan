# Independent second-pass staging security review

**Superseded design sections:** see [current HIGH-finding remediation](STAGING-HIGH-FINDINGS-REMEDIATION.md).
Restore now uses an owned internal network/target; staging admin identity is
cryptographically bound to the app user. Runtime approval/evidence is still absent.

Date: 2026-12-06. Scope: `infrastructure/staging/phase1/`, every regression test there, and `STAGING-PHASE1-SECURITY-AUDIT.md`. References below use repository-relative paths and line numbers after this pass. This is an independent re-evaluation of implementation and test evidence, not a separate human auditor's certification.

## Verdict: NO-GO

No critical finding identified in this source review. High-severity release blockers remain: actual restore-target/network/credential separation, actual MFA enforcement/identity mapping, resolved trustworthy images, and demonstrated recoverability. Static checks cannot establish these properties for unspecified infrastructure.

Confirmed additional code-level gaps were fixed locally. No containers, infrastructure access, real database operations, encryption/key generation, migrations, deployment, commit or push were performed. Tests executing shell scripts use copied scripts with temporary-path rewrites and fake DB/age/checksum executables, not real clients.

## Severity-ranked findings

### High / OPEN — restore isolation remains an external safety dependency

**References:** `infrastructure/staging/phase1/compose.restore.yaml:48-56`; `restore.sh:27-51,67-68`.

A separately named Compose project does not isolate a job attached to an arbitrary preexisting external network. RESTORE_NETWORK can still name the active staging network or another routable network. Different DNS names are not proof of different machines, and different database names may reside on the same cluster. Both source deny values are operator inputs, not authenticated source-server identity. The script does not independently establish that restore credentials lack access to source/production.

The empty-target check and pg_restore are separate connections, with a concurrency window. Single-transaction restore and absence of --clean prevent ordinary destructive overwrite of an existing application schema, but are not a guarantee against a misidentified target, concurrent writers, or malicious trusted archive SQL. `pg_restore --list` only parses the archive; it does not make database definitions safe.

**Required before GO:** a dedicated empty offline restore cluster/database, distinct minimally scoped non-superuser credentials with no source/production access, proven non-routability to active/production services, independent target/certificate verification and authenticated archive custody. Keep concurrent clients out. Demonstrate refusal on nonempty/source targets and rollback on error with synthetic data. No infrastructure was contacted to prove these controls.

### High / OPEN — OIDC gate is neither identity mapping nor demonstrated MFA

**References:** `infrastructure/staging/phase1/nginx.conf.template:33-64`; `api-proxy.conf:8-10`; `oauth2-proxy.cfg.template:3-20,26-34`.

The two admin locations do require an internal auth subrequest. Nevertheless, no comparison binds the proxy identity to the authenticated Spring user; the proxy identity headers are deliberately cleared on API requests. Any allowed IdP session may accompany a different application identity, subject to Spring RBAC. There is no implemented ACR/AMR check, mandatory fresh authentication or approved tenant conditional-access configuration in these files. Cookie Secure/HttpOnly and a one-hour lifetime are not proof of MFA or revocation.

**Required:** approve and prove IdP-enforced MFA/freshness/recovery and explicit allowlisting; implement identity matching or explicitly approve the two-independent-session model; test mismatch/revocation/expiry/both-session logout and route-normalization bypass cases. Do not label the draft OIDC adapter as verified MFA.

### High / OPEN — no actual pinned/compatible artifact set or recovery service

**References:** `infrastructure/staging/phase1/compose.env.template:9-14`; `validate.py:112-129`; `backup.sh:38-48`; `README.md`.

Image references are unresolved placeholders. The optional image-env check verifies spelling of immutable references and numeric non-root IDs, not artifact existence, security, version compatibility, provenance or command availability. Native version-specific parsers and image scans have not run. Compose does not invoke this preflight automatically.

Backup code does not provide scheduling, off-host transfer, retention enforcement, backup-age/quota alerts, authenticated provenance or a tested RPO/RTO. A checksum packaged beside an encrypted dump is not source authentication; anyone holding the public age recipient can encrypt a replacement. Schema-only dumps must be checked for cross-schema/extension/large-object dependencies and separate role/grant recovery. These remain release gates, not completed controls.

### Medium / FIXED — literal source guard accepted placeholders and DNS-equivalent names

**References:** `infrastructure/staging/phase1/restore.sh:27-37`; `test_operations.py:173-180`.

Before this pass, nonempty `<UNRESOLVED>` source values passed the guard, and host comparisons were case-sensitive without final-dot normalization. That weakened the claimed independent-source denial. The script now validates source-host/name syntax, lowercases DNS names and strips the terminal dot before comparison. Both target host and database name must still differ. Tests run with otherwise valid, readable fixture inputs and prove refusal before any fake DB tool.

**Residual:** this handles spelling variants, not CNAMEs, alternate IPs, changed DNS, same-cluster databases or false operator inputs. See the high-severity isolation blocker.

### Medium / FIXED — libpq could prefer GSS instead of certificate-verified TLS

**References:** `infrastructure/staging/phase1/backup.sh:5-17`; `restore.sh:6-17`; `operations.env.template:7-10`; `test_operations.py:164-171,190-202`.

`PGSSLMODE=verify-full` alone does not force libpq to use SSL if GSS encryption is available/preferred. GSS is an authenticated encrypted alternative, not plaintext, but it does not establish the promised CA/hostname TLS verification. The main hostssl-only HBA would refuse non-SSL access, whereas an independently supplied restore server's HBA is unknown.

Both operation scripts now forcibly export `PGGSSENCMODE=disable` in addition to verifying SSL mode and removing service/connection overrides. Simulations confirm inherited require/prefer settings are replaced and sensitive override variables are absent at fake-tool entry. Real trusted/wrong-host/untrusted/expired-certificate tests remain mandatory. JDBC's verify-full template was independently inspected; no live JDBC negotiation was tested.

### Medium / FIXED — checksum-to-decryption input substitution window

**References:** `infrastructure/staging/phase1/restore.sh:52-64`; `test_operations.py:141-146,158-162`.

Previously, sha256sum and age independently reopened the host-mounted backup pathname. Read-only container access does not stop a host-side process replacing that pathname between reads. The job now copies ciphertext into its private work directory, hashes the snapshot and decrypts that same snapshot. Tests replace the original after hashing and confirm the mock decryption consumes the verified bytes; corruption stops before decryption or restore.

**Residual:** a malicious host/root or malicious authorized custodian remains outside this boundary; replacing both backup and expected digest before ingestion is addressed by independent provenance, not this fix. Restore tmpfs must now hold **ciphertext plus decrypted dump plus diagnostics/TOC**, under the existing 128 MiB cap. Oversize must fail, not spill to an unapproved disk.

### Medium / FIXED — prior tests could pass for the wrong reason; restore image check omitted

**References:** `infrastructure/staging/phase1/test_security.py:101-140`; `test_operations.py:64-203`; `validate.py:62-102`.

The earlier negative shell tests used missing fixed mount paths. Removing some guards could still leave a nonzero exit at the later readability check, so those tests did not independently prove each safety check. Also, the validator checked image interpolation for normal services but omitted the restore image; a literal mutable restore image could pass.

Added complete local simulations with readable synthetic fixtures and successful mock baselines. Failure scenarios include connection failure, wrong database, nonempty target, checksum tool failure/corruption, age failure, archive rejection, restore error, input replacement, unsafe connection strings/TLS/path inputs, cleanup and diagnostic suppression. The restore image is now checked too; OIDC insecure switches/cookie settings are parsed as TOML values rather than relying only on substrings. Capability additions/devices and conflicting security options are rejected. Mutable-restore-image and insecure-OIDC mutations have regression tests.

**Residual:** SQL is not executed by these tests, fake age is not cryptography, and fake pg_restore cannot prove rollback. Some validator checks remain source-marker checks, not semantic proofs; code review and native tests cannot be replaced by them.

### Low / OPEN — operational secret confidentiality and backup publication edge cases

**References:** `infrastructure/staging/phase1/backend.env.template:4-8`; `compose.yaml:64-78,94-106,173-197`; `compose.restore.yaml:17-46`; `postgresql.conf.template:12-17`; `backup.sh:30-48`; `restore.sh:42-68`.

No environment dumps, shell tracing, password command arguments or deliberate credential output were found in the production scripts/config. PostgreSQL SQL/parameter logging is restricted, nginx access logs omit request contents and OIDC request/auth/standard logs are disabled. Fake client diagnostics are captured privately and are absent from captured stdout/stderr in simulations.

This is not a guarantee about native startup/error logs. Runtime and migration passwords remain container environment values readable to Docker/host administrators. OIDC secrets, age identity, pgpass and TLS keys remain host-mounted files; read-only is not confidentiality or correct ownership. The scripts check readability, not every host owner/mode/ACL or backup-directory property. Validate 0600 pgpass/identity, correct DB key ownership/modes, narrowly scoped OIDC/key access, parent directories, disk encryption, swap/core policy, retention and log redaction on the actual host. Never put secrets in JAVA_TOOL_OPTIONS (Java may echo it) or publish Compose config/inspect/env output.

The backup finalizes ciphertext before creating its checksum. A checksum write failure can leave orphan ciphertext/incomplete checksum, although the job fails and prints no success. Transfer/retention tooling must require a completed pair AND successful job evidence, not just an `.age` filename. A power-loss-consistent two-file publication protocol and durability/fsync guarantees are not implemented. The code does not silently overwrite/drop the source database, but do not claim an atomic or crash-tested backup service.

## Independent verification of prior claimed fixes

| Prior claim | Implementation rechecked | Second-pass conclusion |
|---|---|---|
| No publicly published DB/API/OIDC ports | compose.yaml:17-133 and networks:203-208; restore manifest | True at manifest level; direct routing/firewall and external restore network unproven. |
| Connection strings/services cannot override operation TLS | Both scripts' discrete-input checks, unset service variables, no-password flags | Original conninfo/service fix present; added missing GSS disable. |
| Empty-target SQL excludes only literal pg_ schemas | restore.sh:50 | Literal `left(nspname,3)` check present; public relation/routine/type checks present. Not live SQL-validated. |
| Source-target denial prevents overwrite | restore.sh:27-51,67-68 | Partial defense only; source validation/normalization gaps fixed; isolation remains open. |
| Explicit non-root and hardened mounts | compose.yaml:4-15,60-78; compose.restore.yaml:5-46 | Explicit UID placeholders, dropped caps, read-only rootfs, no-new-privileges, PID/core bounds and non-autocreated binds present. Actual resolved UIDs/modes and memory sizing unproven. |
| Optimized Python cannot silently skip checks | validate.py:10-11; test_security.py:29-30 | Refusal confirmed; no deployment invokes validator automatically. |
| wget failure is checked before body match | compose.yaml:84-86 | `body=$(wget ...) && ...` present; no real endpoint/image test. |
| Verified-TLS DB configuration | backend.env.template:4; postgresql.conf.template:5-8; pg_hba.conf.template:7-13 | verify-full/CA, server TLS and hostssl-only remote rules present. Actual rendered URL/auto.conf/cert/grants remain unverified. |
| Encrypted backup/integrity and isolated restore | backup.sh:40-48; restore.sh:50-68 | age invocation/checksum/transaction flags present; no cryptographic/recovery proof and no guaranteed isolation. |
| Admin OIDC enforcement | nginx.conf.template:33-64; oauth2-proxy.cfg.template; api-proxy.conf | Auth gate present, identity mapping and actual MFA absent/unproven. |
| Secrets never logged | production scripts, nginx/OIDC/PG config and env/mount wiring | No deliberate dump found; absolute claim is too strong without native error-path/log/host-access tests. |
| All images pinned and compatible | compose variables and optional image preflight | Not established: actual values remain absent. |

## Safe validation evidence

Run with Python 3.11+ and review-time PyYAML:

```sh
python3 infrastructure/staging/phase1/validate.py
python3 -m unittest discover -s infrastructure/staging/phase1 -p 'test_*.py' -v
```

- **19 unittest methods passed**, with additional negative/mutation subcases. Nine methods are new operation-flow simulations. Ten are structural/mutation/guard tests. No actual DB/client/age/checksum binaries are used in the operation-flow suite; file hashes there are computed by Python fakes.
- Both Compose manifests passed the locally cached official Compose JSON Schema.
- Both shell scripts passed sh/bash syntax parsing; Python AST and generic OIDC TOML parsing passed.
- Environment assignment/duplicate/placeholder checks and local documentation links passed; Git whitespace check passed. Unresolved image preflight refused the template as expected.
- Docker/Compose, nginx, PostgreSQL clients/server, age, oauth2-proxy and ShellCheck are absent. No native configuration, CVE/image, actual TLS/MFA/permission/network, cryptographic or recovery acceptance tests were possible. Schema checks and fakes are not substitutes.

## Exact files changed in this pass

Modified:
- `infrastructure/staging/phase1/backup.sh`
- `infrastructure/staging/phase1/restore.sh`
- `infrastructure/staging/phase1/operations.env.template`
- `infrastructure/staging/phase1/validate.py`
- `infrastructure/staging/phase1/test_security.py`
- `infrastructure/staging/phase1/README.md`
- `docs/STAGING-PHASE1.md`
- `docs/STAGING-PHASE1-SECURITY-AUDIT.md` (second-pass pointer; earlier audit retained as historical evidence)

Created:
- `infrastructure/staging/phase1/test_operations.py`
- `docs/STAGING-PHASE1-SECOND-PASS-REVIEW.md`

All remain local on the required branch. No commit/push performed.
