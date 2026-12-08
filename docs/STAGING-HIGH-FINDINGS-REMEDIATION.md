# Staging HIGH findings: controls, operating procedures and closure gates

**Latest adversarial findings:** [current review](STAGING-ADVERSARIAL-REVIEW.md).
The target startup boundary now uses a read-only cluster-ID guard before starting
PostgreSQL. Raw JWT claims are checked before library conversion. Signed AMR/ACR
claims are provider assertions, not per-request hardware proof or replay prevention.
All runtime images remain registry/provenance blocked; metadata matches are not
registry verification. Actual Java compilation/JUnit and all live tests remain
outstanding. Earlier sections below describe the preceding design where superseded.

Date: 2026-12-06. Baseline fetched again: origin/main `e73951d38d239ae5bb81e37eb9f239e7ad79628a`; working branch remains `arena/9c52b242-smartdukaan`, with prior local drafts retained. No branch switch, merge, commit or push.

**Verdict: NO-GO.** Repository controls/design now address important parts of all three HIGH findings; none is represented as live-verified. Images are only partially resolved. Actual infrastructure values/secrets remain placeholders. The original two audits describe earlier snapshots; this document supersedes their external-network and unbound-OIDC design descriptions.

## 1. Restore isolation and independent identity

### Enforceable repository controls

- `infrastructure/staging/phase1/compose.restore.yaml`, services `restore` and `restore-target`: a **Compose-owned internal network**, with no external/name override and no host ports. Target is a separate PostgreSQL17 service with separate existing PGDATA/config/TLS mounts. No initdb, app/API/gateway or automatic dependency startup. The job is never connected to source networks by this manifest.
- `deployment_preflight.py: validate`: quiet, offline check of distinct literal project names, nonoverlapping private subnets, existing/nonnested/nonaliasing source/target data/config/TLS/CA/pgpass/identity paths and different attested cluster IDs. Run this before any approved start. This check is an operator gate, not automatically enforced by Compose. Root can always override Compose; do not grant arbitrary Docker privileges to operators who must be constrained.
- `restore.sh`: fixes PGHOST to logical service `restore-target`, port 5432, CA-verified TLS with GSS off, distinct source hostname/database, and distinct runtime/migration/backup usernames. Two read-only `/run/*-system-id` files must contain different independently attested cluster IDs. The actual target `pg_control_system().system_identifier` must match the target attestation and differ from source.
- Before writing, the script verifies actual TLS, primary status, non-elevated restore login, target DB ownership, database CONNECTION LIMIT 1, and absence of competing non-superuser login roles with CONNECT privilege. Then the nonempty-target and archive integrity checks run; restore remains transactional with no clean/drop.
- The one-client limit is server-enforced across precheck/restore connections. Another non-superuser connection can occupy the slot and cause refusal, not concurrent writes. Superusers/root remain trusted and must not use the target during a drill. This is not protection against a malicious privileged administrator or malicious trusted SQL archive.

### Separate approval and preparation — NOT executed

Two named people, source DBA and independent recovery reviewer, must supply privately authenticated evidence:

1. Exact source and target host/cluster inventory, provider/account/volume identity, PostgreSQL major and TLS trust chain. Target must be a **separately initialized cluster**, not a physical clone retaining the same system identifier. No shared PGDATA, disk snapshot attachment or production certificate/credential reuse.
2. Source system identifier captured by the source DBA on the approved source; target identifier captured by the target DBA during separate initialization. The reviewer validates them out of band against inventory and supplies the two root-controlled read-only attestation files. Do not populate the expected target ID by blindly reading whichever server the restore job reaches. IDs are not secrets; integrity/custody is essential.
3. Existing independently provisioned restore-only secret and username; no source login may use it, and source HBA/firewalls must reject it. Distinct paths and names alone do not prove distinct passwords. Credential custodian must confirm different secret values without exporting them to chat/logs. Check this independently in the approved environment.
4. Target DBA sets restore role to NOSUPERUSER/NOCREATEROLE/NOCREATEDB/NOREPLICATION/NOBYPASSRLS, no memberships in privileged roles, no extra login identities; gives it ownership of only the empty disposable database and CONNECT/CREATE there. REVOKE CONNECT/TEMP from PUBLIC and all other non-superuser logins. Set that DB CONNECTION LIMIT 1. Grant only the needed `pg_catalog.pg_control_system()` EXECUTE for identity observation, not broad monitoring/superuser access. No app is connected to this target.
5. Render `restore-postgresql.conf.template` and `restore-pg_hba.conf.template` into the dedicated config directory. Target certificate SAN must include logical DNS `restore-target`; use a restore-only CA/trust bundle. Match HBA to the nonoverlapping restore subnet and exact restore login/database. Verify existing PGDATA/auto.conf cannot override this policy.
6. Before any start approval: run quiet deployment_preflight and image preflight, native Compose/schema/PG syntax checks, inspect cloud/host rules including IPv6/direct-container routing. No target route/credential to source/production is allowed. Inspect network topology after approved startup, before permitting the job.
7. Start only the target after explicit deployment/DB approval. Do not use an operations-profile `up` of the normal stack. Independently inspect identity, grants and active connections. Only then approve `run --rm --no-deps restore` in the separate manifest. No source operations are performed by the job.

### Concurrent source writers and split-brain

An isolated recovery drill **does not write or switch the source**. pg_dump uses a consistent snapshot, so concurrent source transactions do not corrupt that snapshot; stopping source writes is not necessary for an isolated drill. The job must never reach source to attempt freezing it. The restore target's one-client/offline controls prevent concurrent target writers.

Any later **replacement/cutover** is explicitly out of scope and prohibited until a separately approved source-write fence exists. The source DBA must stop API/workers/schedulers and close client ingress, disable runtime and migrator LOGIN and other writer identities, drain/terminate their existing sessions, revoke unneeded CONNECT/write routes, and verify no writers/prepared transactions remain. Migrator credentials are present in the API environment, so stopping only the runtime role is insufficient. Record independent reviewer evidence, recovery point and irreversible-write boundary; keep the fence in place until exactly one approved writer endpoint is established. Read-only application settings/DNS TTL/advisory locks alone are not a fence. If fencing cannot be proven, **abort cutover**, do not promote both copies. No freezing or production SQL was executed or authorized here.

## 2. OIDC identity binding and enforceable MFA

### Request flow and trust boundary

- `oauth2-proxy.cfg.template` requests a fresh provider login and sets the authenticated session's ID token in the auth response Authorization header. Version-specific option declarations were inspected in oauth2-proxy source v7.15.6 (`pkg/apis/options/legacy_options.go`, source commit `ea755ac07aa200acc22e02f95d25b91de6c9fe20`). This is source evidence, not native compatibility testing or an approved image.
- nginx's internal `/_mfa_check` clears incoming Authorization and X-SD-OIDC, passes the proxy cookie, and captures the auth subrequest's Authorization response only for protected admin routes. `api-proxy.conf` overwrites X-SD-OIDC with that captured value, clears incoming Authorization and plain identity/access-token headers. Clients cannot choose trusted identity strings. Requests without proxy approval still fail at nginx.
- `backend/src/main/java/com/smartdukaan/pos/OidcAdminFilter.java`, staging-only security-chain filter **after SessionFilter**: independently validates the signed JWT using Spring Security NimbusJwtDecoder, pinned reviewed RSA public key, RS256 only, exact issuer/kid, single exact client audience and matching optional azp. No network discovery/remote key URL, email identity matching, JWT-based account provisioning, role import or insecure fallback.
- A private one-to-one JSON map binds **immutable issuer+subject to an existing user UUID**. Issuer is fixed in policy; `subjects.json.template` contains only subject→UUID. Duplicate JSON keys are rejected; duplicate UUID mappings are rejected. The signed subject must map to the already authenticated active SUPER_ADMIN Actor with unchanged app CSRF/RBAC/password-change controls. Header identity alone cannot create/authenticate an Actor.
- Required signed ACR equals the approved configured assurance class; required AMR must include at least **mfa AND hwk** (hardware-backed MFA), with optional additional approved methods. Required auth_time is at most 300 seconds old and not more than 30 seconds in the future; iat/exp/nbf are checked, and missing claims fail closed. These checks have no disable switch in staging. Proxy cookie lifetime does not extend this five-minute policy.
- The filter gates the SUPER_ADMIN Actor on all requests except exact normal auth/login/me/logout/password and health paths, rather than trusting a raw URI prefix. This prevents encoded admin paths from skipping identity binding. Other actor roles still require existing Spring RBAC. Non-admin business APIs are not a supported Super Admin workflow and fail closed without proof.
- Missing/duplicate/oversized header, bad signature, wrong issuer/audience/key/subject, stale auth or weak claims returns a generic 403 without claims/token/error logging. Token verification is additional to the existing app session, not a bearer replacement.

### Private inputs and approval

Supply approved issuer/client/kid/ACR/AMR via private backend environment, and read-only `public-key.pem` (X.509 SubjectPublicKeyInfo, existing IdP RSA key >=2048 bits) plus `subjects.json` in ADMIN_OIDC_DIRECTORY. Obtain the public key/kid out of band from authenticated IdP metadata and independent review; never trust a token-supplied JKU/JWK. No signing/private keys are created or mounted in the app. Rotate via reviewed key/kid change and restart; unknown kid fails closed. Current implementation pins one key and deliberately has no automatic rollover/fallback.

The IdP must issue these signed claims accurately, enforce hardware-backed MFA/enrollment/recovery policy and verified allowlisted identities, restrict this client redirect URI and token audience, and emit integer NumericDate auth_time. If a proposed IdP does not supply both approved mfa/hwk AMR and approved ACR, choose/configure another approved integration; do not weaken the checks. `prompt=login` alone does not prove MFA. Five-minute freshness can require explicit proxy-session logout/restart of the auth flow before the app's next admin action; test this UX rather than weakening freshness. Both application and IdP sessions require separate logout/revocation procedures; a signed bearer token can remain usable until its freshness/expiry bound, so immediate key/subject-map revocation requires a restart/reload plan. No direct IdP-to-Android Super Admin flow is added.

### Evidence still required

Java source was syntax-parsed only; JDK/Maven are unavailable. New `OidcAdminPolicyTest.java` policy tests were authored but **not compiled or executed**. Before approval, compile against Boot4's managed Spring Security dependencies; run these tests plus application regression tests in an isolated approved environment. Test signed good/bad signatures and algorithm confusion, issuer/aud/azp/key rollover, missing/weak claims, cross-user sessions, inactive users, duplicated/spoofed headers, fresh/expired/revoked sessions, path variants, cookies/CSRF and both-session logout. Full-flow IdP evidence remains a HIGH release gate until demonstrated.

## 3. Images: exact candidates and provenance gates

`infrastructure/staging/phase1/image-candidates.json` records selected public immutable candidates and exact metadata URLs pinned to docker-library/repo-info commit `2fcab4777c42180b53d8f64379f0f2e1dcb00b0a`:

| Use | Candidate immutable multi-platform index |
|---|---|
| PostgreSQL17, normal and isolated target | `docker.io/library/postgres@sha256:1eff563f6c868b9b433566e9f3cf6e5c79fbd3b95bf70ec7277d376cdbfc50d7` |
| nginx, also reusable curl/shell probe image | `docker.io/library/nginx@sha256:8eb04fe3b385090e9aa02961f77398ad09b6bf33ab07f6669a5bb7acce22c0d3` |

Public metadata reports PostgreSQL17.12/bookworm and nginx1.30.8/Alpine, with curl installed in nginx's published build metadata. nginx's stock entrypoint is bypassed and all runtime/tmp paths are configured for an explicit non-root UID; no privileged bind is required inside the container. Same PG17 client/server major is required for operation images. These choices are **metadata-compatible candidates**, not pulled, scanned, signed-provenance verified or runtime-tested artifacts. Actual host architecture, auth_request module, all binaries/permissions and CVE status still need verification. Environment templates stay placeholders until approval; candidates are not silently activated.

**Cannot honestly complete the immutable set here:** backend and PG17+age operation artifacts have not been built/published; there is no digest to select. The OIDC source release v7.15.6 was selected and inspected, but its registry digest/signature is not available from the allowed GitHub-only metadata reviewed. Registry hosts are outside this sandbox's outbound allowlist. An archive checksum is not a container digest. `image-candidates.json` intentionally keeps those three candidate fields null and deployment_approved=false. No made-up digest or mutable tag fallback is supplied.

### Provenance approval procedure — future controlled build/registry environment

1. Source/build owner reviews exact source commits (including new Java filter), Boot/Java21 dependency lock/resolution, SBOM and builder identity. Pin Dockerfile base images and build-tool/action references; do not claim the existing mutable-base backend Dockerfile is reproducible.
2. On an approved build system, build the backend and a reviewed operation image containing PG17 clients, age, shell, coreutils/awk and CA roots. Record exact package versions, source checksums, SBOM, build provenance and immutable output digest; no database or secret is needed for a build. This audit did not build them.
3. Registry verifier resolves each candidate index and architecture-specific manifest, independently recomputes digest from registry bytes, verifies publisher signature/attestation against pinned approved issuer AND builder identity (not just existence of any signature), compares source revision/build materials and checks transparency evidence. If the publisher has no trusted signature, require a documented exception and independent digest/SBOM/source review; never silently mark verified.
4. Scan final architecture-specific images and application dependencies without suppressions; archive full protected results and assess vulnerabilities against agreed policy. Native parser/health/UID tests happen only after separate permission to run containers. Pin final runtime images by digest, not version tags; archive images independently of short-lived CI retention.
5. Supply all six approved references/UIDs through the private interpolation file; run `validate.py --image-env <PRIVATE_COMPOSE_ENV>` and deployment_preflight. Two-person approval records source commit, platform, digests, scan/attestation evidence, approvers and revalidation date. Unknown/missing artifact = NO-GO.

## 4. Recovery service: complete proposed operating procedure

This policy is explicit but **not enabled, purchased or operationally verified**. Named owners must accept it or replace it with a reviewed stricter policy before collecting real data.

### Objectives and retention

- Proposed staging RPO: 90 minutes; RTO: four hours. Hourly encrypted backup at minute 05; independently verified off-host copy within 15 minutes of completion. Alert by 90 minutes since the newest verified backup recovery point (conservative snapshot/job-start time, not merely recent completion). Database backup excludes unapproved source roles/passwords; separately maintain reviewed schema grants, image/config versions and independent identity attestations.
- Immutable/off-host retention: all hourly copies for at least **14 days**, daily UTC checkpoints for 35 days, weekly Sunday UTC checkpoints for 12 weeks, month-end UTC checkpoints for 12 months. Retain the union of these buckets. Never expire the last independently restored known-good recovery point or the only copy required by an unresolved incident/legal hold, even outside normal retention. Local encrypted copies: keep 48 hours AND until off-host verification succeeds; retain failed-transfer inputs until incident resolution. Capacity estimates/quotas must cover this policy.
- Off-host custodian configures provider-side versioning/object lock on a separate approved account/bucket. Upload identity may create but must not delete/unlock retained objects; deletion/retention changes require a separate privileged custodian and reviewer. Do not store age private identity on the backup host. Keep identity escrow and recovery access under two-person control, with tested independent access if staging is lost.

### Hourly backup/copy/evidence transaction

1. Scheduler owner uses a restricted host service identity and fixed reviewed Compose paths/project; no credentials in argv, shell sourcing, env dumps or published rendered config. Invoke **only** the opt-in backup job with --no-deps. API startup/migrations are never part of a backup schedule. Set a single-job host scheduler lock and explicit job timeout; monitor failure and skipped/overlapping jobs. Scheduler installation/enabling requires separate approval.
2. A zero exit plus finalized ciphertext AND checksum constitutes local job evidence; an `.age` filename alone does not. Check cipher size/capacity and job timestamps. On dump/encryption/checksum/disk-full/timeout failure, record generic failure, page operator, do not transfer or label success. Plaintext exists only in bounded private tmpfs; require encrypted/no unsafe host swap and disabled core dumps.
3. Transfer ciphertext+checksum to the approved off-host destination over authenticated verified TLS using a private least-privilege credential file/secret facility. Record object version/retention lock and compare independently read-back ciphertext checksum/size. Do not place private destination credentials in tracked templates/chat or job logs. Authenticate provenance separately (protected operator evidence/approved existing signing service); age encryption and an adjacent checksum alone do not prove the sender.
4. Publish a private, access-controlled inventory entry only after both job and off-host verification succeed. Record UTC recovery_point_at (conservative snapshot/job-start time, never completion time), completed/copy/lock times, cipher digest/size, source revision/DB recovery point, artifact/config versions, object version and custodian approval. Never include row data/passwords/token claims. `recovery-inventory.json.template` describes the minimal non-secret fields accepted by the checker; store object locations and approvals in a protected separate ledger.
5. Run `recovery_check.py <PRIVATE_AUTHENTICATED_INVENTORY>` every five minutes from an independent monitor. It exits nonzero with reason codes only for malformed/stale/missing evidence, failed drill/financial/role checks, insufficient immutable retention, excessive restore duration or low capacity. It trusts inventory custody; it does not contact object storage, verify signatures or prove a restore itself. Feed it only independently authenticated evidence.

### Alerting and response

- Scheduler/job/copy failure: immediate alert to `<PRIMARY_STAGING_ONCALL>`; acknowledgement within 15 minutes, escalate to `<SECONDARY_RECOVERY_OWNER>` at 15 minutes and `<SECURITY_OWNER>` at 30. Alert on stale evidence at 90 minutes, unexpected job absence, checksum mismatch, credential/CA expiry, immutable-lock change, storage reaching `<APPROVED_CAPACITY_THRESHOLD>` or checker nonzero. Independent monitor failure/heartbeat absence itself alerts through a separate channel; do not rely only on the backup host.
- Send only generic reason codes, UTC job ID and protected runbook/evidence reference. No raw diagnostics, secrets, tokens or database values. Keep raw diagnostics private with explicit retention/access, or reproduce with synthetic data if script temporary diagnostics were removed. Test both alert delivery and acknowledgement/escalation before acceptance.
- On failure: pause retention expiry, preserve known-good copies, verify source health without modifying production, retry only on the approved target after cause review, and record the gap. On corruption/provenance failure: quarantine the input, do not restore it, open security incident. A failed check never authorizes automatic failover, destructive retry or migration.

### Retention execution (separate custodian, no automatic deletion script supplied)

Daily reviewer classifies **only successful off-host-verified** jobs by UTC hour/day/week/month, takes the union of retention buckets and holds, and checks at least one independently restored known-good point remains. Produce a private dry-run expiry list with reasons, copy count/lock state and projected capacity. A second custodian approves. Provider lifecycle executes only the approved policy after lock expiry; independently audit remaining versions and restore coverage. Pause expiry on failed recovery drills or incomplete inventory. No deletion was executed, and the repository intentionally cannot delete/unlock off-host objects.

### Monthly recovery drill and release gate

Within every 30 days and before relying on a new image/schema/crypto/retention change:

1. Pick an authenticated off-host object, record recovery point and start time, retrieve it with custodian approval and verify checksum/source independently. Use the isolated cluster/DB/network/credential/identity procedures above. Restore is not allowed to reach the source.
2. Demonstrate wrong source/target identity, reused role/secret, source routes, nonempty target, competing connections, corruption/wrong age identity, expired/untrusted/wrong-host cert, full tmpfs and mid-transaction error all fail closed. Real rollback proof is still required; fake-tool tests do not establish it.
3. Reapply separately reviewed grants; compare schema/Flyway, tenant/row/UUID invariants, sale/return/ledger totals, immutable triggers and hash/login compatibility. Any backend acceptance startup may migrate the target and needs separate approval. Use synthetic data initially, controlled private data only after approval.
4. Record elapsed duration <=14400 seconds, achieved recovery point, finance/role acceptance and independent reviewer. Publish authenticated checker evidence only after success. Securely retire the disposable target under separate approval, without touching original PGDATA/backups.
5. Failed or overdue drill blocks new deployment/data collection and retention expiry. No endpoint switch/promotion/cutover is authorized by a successful drill; source fencing is a separate gate.

## 5. Validation and remaining closure blockers

Executed offline: Python structural/mutation/policy/fake-operation regression tests; official Compose schema checks; shell/Python/XML/YAML/JSON/TOML syntax and Java tree-sitter syntax parsing. See current audit summary for exact results. Native parsers, Java compilation/JUnit tests, cryptography, IdP flow, target identity/credentials/network, permission/firewall, recovery, retention and alert delivery remain unverified.

All three HIGH findings remain release gates until their environment evidence is supplied. In particular, no complete image lock, approved IdP, independent cluster attestations/credentials, enabled backup/monitor/retention service or actual recovery drill exists. No successful runtime verification is claimed, and no commit/push/merge/deploy/key generation was performed.
