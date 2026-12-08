# Phase 1 staging draft — current adversarial review

**Latest review:** `docs/STAGING-ADVERSARIAL-REVIEW.md` (repository root). NO-GO.
The target now has a read-only pg_controldata identity guard BEFORE PostgreSQL starts,
not merely a job-time check. Independent attestation/script/host custody remains
mandatory. No registry/provenance-approved image or actual Java compile/JUnit success
is claimed. A manually dispatched no-DB CI workflow is prepared but NOT published
or executed. Authenticated inventory now rejects duplicate/nonfinite/nonnumeric
fields; no checker result proves off-host custody or actual recovery.

**Earlier remediation source of truth:** `docs/STAGING-HIGH-FINDINGS-REMEDIATION.md` and the
current-status section of `docs/STAGING-PHASE1-SECURITY-AUDIT.md` from repository root.
The older sections below describe earlier draft snapshots and are historical where
superseded. Do not execute any start commands without separate approval.

The restore manifest now contains a dedicated target plus job, attached only to a
Compose-owned internal network (not a preexisting external network). It requires
separate existing PGDATA/config/TLS, independent source/target system-ID files,
source-role deny inputs and a one-client offline target database. It starts nothing
automatically for validation. The private target certificate SAN must match the
fixed logical hostname `restore-target`. See new restore-specific PG/HBA templates.

Spring staging admin requests now also verify a pinned-key signed ID token and
bind issuer+sub to the existing app Actor UUID; `subjects.json.template` supplies the
shape. Required signed mfa+hwk AMR, approved ACR and <=5-minute auth_time have no
staging bypass. Plain identity headers do not authenticate. Java compilation and
signed-token/full IdP testing are outstanding; do not deploy the source unchecked.

`image-candidates.json` has two public immutable index candidates (nginx can also
supply the curl probe); backend, operation and OIDC digests remain unresolved.
`deployment_preflight.py <PRIVATE_COMPOSE_ENV>` checks local isolation inputs;
`recovery_check.py <PRIVATE_AUTHENTICATED_INVENTORY>` checks recovery evidence only.
Neither contacts infrastructure, enables a scheduler, performs retention deletion
or proves evidence authenticity. Run all `test_*.py` using unittest discovery.

---

# Earlier Phase 1 preparation notes

**Do not start this configuration yet.** Docker startup of `api` executes Flyway
V1–V4; it is a database migration/deployment, NOT a syntax validation step. No
IdP/provider/hostname/secret/key has been selected or supplied. No image was pulled,
container started, credential generated, DB initialized/migrated or backup restored.
No changes in this turn are committed/pushed. See `docs/STAGING-PHASE1.md` from repo
root for operator gates, variable inventory, start order and backup/restore runbook.

Contents:
- `compose.yaml`: normal stack; only gateway maps host port 443. React is a read-only
  build artifact served by nginx (no unnecessary Node runtime). Spring, PostgreSQL,
  OIDC and probes are private; backup is opt-in operations profile.
- `compose.restore.yaml`: separate one-service project, requires a preexisting
  isolated restore target/network. Never attaches automatically to active staging.
- `compose.env.template`: private path/image/resource/DNS interpolation names.
- `backend.env.template`: runtime environment; imported as raw data (Compose 2.30+
  required), preserving `$` in externally supplied password values. No bootstrap.
- `nginx.conf.template`, `api-proxy.conf`: non-root TLS gateway, static React,
  cookie/CSRF proxy, rate limits, no-store and MFA subrequest guards. `api`, `oidc`
  are logical service-discovery names, not selected public infrastructure hosts.
- `postgresql.conf.template`, `pg_hba.conf.template`: verified TLS and explicit
  role/database/private-CIDR access. No remote trust auth, no auto-initdb.
- `oauth2-proxy.cfg.template`: explicit admin email allowlist and external IdP MFA
  requirement. No IdP has been approved/configured here; validate selected version.
- `operations.env.template`, `backup.sh`, `restore.sh`: opt-in encrypted app-schema
  dump and single-transaction empty-target restore with fail-closed approvals.
- `validate.py`: offline structural checks, depends on PyYAML. Never renders actual
  values, starts services or generates credentials. Native parsers remain required.

Render ONLY angle-bracket values in config fragments; preserve nginx `$variables`.
Compose `${VAR:?message}` values must be supplied in a separate PRIVATE interpolation
file. Do not `source` env templates. Do not put real hostnames/IDs/secret material in
tracked files; render outside checkout, directory 0700, files 0600 unless verified
container-readable UID/group modes require a narrowly scoped exception. Pin every
image to a reviewed digest and validate its binaries, numeric UID/GID and config
schema before approving runtime. Compose local file mounts are not an encrypted
secret manager; host root/Docker admins can inspect env/mounts.

Do not copy the old planning OIDC fragment or nginx 443 config unmodified into this
stack: Phase 1 nginx listens unprivileged 8443 internally and uses `/run/public-tls`,
`/etc/nginx/api-proxy.conf`, and the logical `oidc` service. All corresponding file
names/mounts must match. New fragment does not modify existing deployment templates.

## Security audit and offline regression checks

See `docs/STAGING-PHASE1-SECURITY-AUDIT.md` from repository root. Deployment remains
NO-GO until its open gates are closed. Restore now requires a different host **and**
database name from the independently supplied source identity, in addition to a
separate isolated network and credentials. DNS spelling alone cannot prove isolation.

With Python 3.11+ and review-time PyYAML installed, run without Python optimization:

```sh
python3 infrastructure/staging/phase1/validate.py
python3 -m unittest discover -s infrastructure/staging/phase1 -p 'test_*.py' -v
# Optional preflight on PRIVATE literal Compose interpolation assignments only:
python3 infrastructure/staging/phase1/validate.py --image-env <PRIVATE_COMPOSE_ENV>
```

The last check requires literal repository@sha256 references and numeric non-root
UID:GID for every image/service; it never prints values. It does not pull or attest
images, evaluate shell/dotenv expressions, or verify native compatibility. Compose
does not automatically invoke this checker. Never pass a backend-secret env file,
source env files, or publish rendered Compose config/environment dumps.
All bind inputs must preexist; missing paths now fail instead of being auto-created.
Process limit 256 and disabled core dumps apply to every service; measure actual
headroom on the approved host. Operation clients refuse interactive password prompts.

Second-pass review: `docs/STAGING-PHASE1-SECOND-PASS-REVIEW.md` from repository root.
`test_operations.py` runs copies with local temporary paths and fake DB/age/hash
commands only. It verifies failure control flow, not actual SQL, TLS, encryption or
recovery. Restore now snapshots ciphertext into tmpfs before verification; budget
for ciphertext + plaintext + diagnostics within the existing cap. libpq jobs force
GSS off to require verified TLS. Source DNS case/final-dot variants are denied;
CNAMEs and same-server aliases still require independent operator verification.
