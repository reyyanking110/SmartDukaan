# Adversarial review of staging remediation

Date: 2026-12-06. Scope: current local backend OIDC changes, Phase 1 configurations/scripts/tests, image candidates and recovery procedures. No earlier audit verdict was treated as proof. All references are repository-relative and describe the files after this pass.

## Decision: NO-GO

Three additional code defects were addressed: source data could be opened before target identity validation; library JWT conversion could synthesize a supposedly mandatory claim; malformed recovery evidence could evade numeric checks. Source fencing, physical hardware assurance, replay protection, image provenance and actual recovery remain external/design gates. No successful Java compilation or JUnit execution was obtained. No live infrastructure security property was established.

## Findings ranked by severity

### A1 — HIGH — source data could be modified during target server startup

**References:** `infrastructure/staging/phase1/compose.restore.yaml:63-112`; new `restore-target-entrypoint.sh:1-18`; existing job checks `restore.sh:43-70`.

**Exploit/accident:** an operator accidentally sets RESTORE_PGDATA_DIRECTORY to source PGDATA, a source physical clone, or a symlink/bind alias. The old direct postgres entrypoint opens that writable volume and may recover/checkpoint it before the separate restore job performs cluster identity checks. Optional offline preflight and different Compose project/network names did not protect this earlier write boundary. A data-directory lock may prevent simultaneous source startup but is not protection for an offline source.

**Fix applied:** restore-target now runs a read-only entrypoint guard. It reads separately mounted source/target attestation files and `pg_controldata` under C locale; checks tool success, nonempty exact expected cluster ID and inequality with source; only then executes fixed postgres argv. Missing, malformed, wrong/source ID or failed control read aborts before the server. Both attestation files and reviewed scripts are mounted read-only. The writable PGDATA mount remains necessary for the actual disposable target.

**Test evidence:** `test_adversarial.py: test_target_mount_identity_checked_before_server_start` uses only fake pg_controldata/postgres and tests source/wrong/empty ID, failed tool with otherwise matching output, and a matching successful fake baseline. `test_guard_is_wired_and_readonly_identity_files_are_mounted` checks Compose wiring. These prove local control flow, not actual filesystem isolation or PostgreSQL behavior.

**External dependencies:** independently authenticated DBA attestations, correct original source inventory, protected host/mounts/scripts, actual pg_controldata/PG17 compatibility and real volume/network review. Root or a malicious privileged operator can change attestations/entrypoint/mounts between checks. This is not a defense against a malicious host or a forged expected identity. Native acceptance is outstanding.

### A2 — HIGH / OPEN — source fencing and credential/network separation are not independently proved

**References:** `compose.restore.yaml:75-120`; `deployment_preflight.py:22-53`; `restore.sh:27-71`; `docs/STAGING-HIGH-FINDINGS-REMEDIATION.md`, section 1.

**Exploit/accident:** a reused secret under a different role name, a wrongly attested source identity, host/direct routing, privileged database writer or operator performing an unapproved cutover defeats assumptions that names and internal Docker networks alone cannot establish. CONNECTION LIMIT 1 excludes ordinary concurrent target clients, not superusers/background workers; it does not freeze the source. The DB safety check and pg_restore use separate connections. Trusted malicious archive SQL can also change objects/DB policy inside its transaction.

**Fix applied/required:** owned internal target network, distinct-role denial, fixed target DNS/TLS, identity/empty-target/least-privilege/connection-limit checks remain. Added pre-server guard in A1 closes a real earlier boundary. Restore does not and must not contact source to attempt fencing. For an isolated drill, source writes are compatible with pg_dump's consistent snapshot and no cutover is permitted. Before any replacement/promotion, require independently evidenced source ingress block, stopped writers/schedulers, disabled runtime AND migrator logins, terminated/drained writer sessions and a single-writer decision. No code in this repository proves that external fence exists; promotion remains prohibited.

**Test evidence:** fake-operation tests reject reused source role, matching cluster attestations, wrong queried system ID, unsafe target flags, nonempty DB and bad TLS/input. Offline preflight tests reject path aliases/project/subnet overlap. SQL, credentials, network routing and absence of privileged writers were NOT tested live.

**External dependencies:** source/target DBAs, credential custodian, firewall/host administrators and independent reviewer. Distinct paths/usernames are not proof of different passwords or inaccessible source accounts. No absolute claim that source data can never be modified is supportable.

### A3 — HIGH / OPEN — JWT identity binding is not replay resistance or direct hardware-key proof

**References:** `backend/src/main/java/com/smartdukaan/pos/OidcAdminFilter.java:56-85,115-170`; `infrastructure/staging/phase1/nginx.conf.template:33-70`; `api-proxy.conf:18-25`; `oauth2-proxy.cfg.template:11-36`; `backend/src/main/java/com/smartdukaan/pos/Auth.java:168-250` (existing app-session filter).

**Exploit scenario:** a stolen still-valid ID token/proxy cookie plus an app session for the mapped same user can be replayed within the allowed time window. Claims validation stores no used-token/nonce state and does not bind ID token to one application session, browser, device or request. The backend does not verify an OIDC nonce/c_hash/at_hash or a per-request WebAuthn assertion. Proxy-side OIDC protocol/nonce validation has not been exercised. The auth_time policy allows 30 seconds future skew, so the effective window can be roughly 330 seconds depending on clocks, not a strict five-minute proof-of-possession guarantee.

`mfa` + `hwk` and exact configured ACR are signed **IdP assertions**, not proof that this request performed a fresh phishing-resistant security-key operation. hwk alone does not establish FIDO2 user verification, origin binding or transaction intent. A misconfigured approved IdP can issue misleading claims. No physical key ceremony was observed.

**Controls independently inspected:** RS256-only Nimbus decoder with pinned >=2048-bit RSA public key; exact issuer/kid, exact single audience/optional azp, sub→UUID and existing active SUPER_ADMIN Actor binding; exp/nbf/iat/auth_time and required AMR/ACR; app session/CSRF/password-change/RBAC retained. Untrusted incoming identity headers are overwritten/cleared by nginx; direct forged identity headers cannot create an Actor, and an invalid signature is intended to fail at decoder.decode. Actor-based gating avoids raw admin-prefix normalization bypass. No signature-verification success is claimed from source inspection.

**Fix required:** obtain explicit threat-model acceptance of short-lived bearer replay or implement and test server-side app-session-bound step-up/nonce state and lifecycle/revocation, with distributed/restart semantics specified. For high-risk actions, require an approved cryptographic proof-of-possession/WebAuthn/transaction step-up design if replay resistance is required. Do not add an in-memory one-use cache and call it distributed replay protection. Validate actual IdP ACR/AMR/enrollment/recovery semantics, fresh-auth behavior, nonce validation and correct principal binding using signed fixtures/live approved synthetic flows before use.

**Key rotation/session dependencies:** only one public key/kid is loaded at startup. Unknown keys fail closed; old key trust and map removals persist until restart. Define reviewed emergency revocation, key overlap/rotation timing and both-session logout/revocation tests; there is no hot reload or guaranteed instant token revocation. Host/Docker administrators can inspect backend secrets and mounted IDP/map files; native startup/error logging still needs redaction tests.

**Test evidence:** Java policy/path tests exist but were NOT compiled/run. Python tests check source/config wiring, not signatures, IdP semantics, replay denial or physical key possession. Remaining dependencies are the approved IdP/security owner and a compiled/tested implementation.

### A4 — HIGH / OPEN — no registry/provenance-approved complete image set

**References:** `infrastructure/staging/phase1/image-candidates.json:1-60`; new `image-review.json`; `validate.py:112-136` (literal image/UID preflight; line numbers may shift with structural assertions); `backend/Dockerfile:1-12`.

**Exploit scenario:** a digest string copied from a trusted-looking GitHub document is mistaken for verification of registry manifest bytes, architecture image contents, publisher signature or build provenance. A syntactically valid digest can identify an untrusted artifact. Existing backend mutable base tags also prevent a reproducible-source claim.

**Fix applied/required:** re-fetched every available candidate's exact pinned docker-library/repo-info GitHub document and matched its digest string (three service assignments, two distinct index digests). Added image-review.json with metadata blob IDs and explicit registry_verified=false/provenance_verified=false; all candidates remain deployment_approved=false. Marked even available candidates blocked pending registry/provenance verification. Backend, backup and OIDC candidate digests remain null; no invented digest, tag fallback, image pull or container execution.

**Test evidence:** GitHub metadata equality passed. This is NOT registry verification. Direct registry hosts are outside this sandbox's allowed outbound hosts. No registry manifest bytes, signature, attestation, transparency or SBOM/CVE proof was available; consequently **none of the six runtime image assignments is approved**. Action refs in the new CI draft were resolved to exact GitHub commit SHAs, but this does not establish provenance of the runtime images.

**External dependencies:** approved registry-connected verifier/build environment; actual backend/operation artifacts; independently verified publisher/builder issuer+identity, source materials, platform-specific digests and vulnerability review. Keep deployment blocked until obtained.

### A5 — HIGH / OPEN — authenticated backups and off-host recovery are procedural, not established

**References:** `infrastructure/staging/phase1/backup.sh:30-48`; `restore.sh:72-88`; `recovery_check.py:20-57`; `docs/STAGING-HIGH-FINDINGS-REMEDIATION.md`, section 4.

**Exploit scenario:** an attacker controlling backup storage replaces ciphertext and its adjacent checksum with a different valid age ciphertext (public recipients permit anyone to encrypt). Age authenticates ciphertext integrity for decryption, not the sender or correct database/recovery point. The script has no built-in signed-manifest verification; custody is an external prerequisite. A forged privileged recovery inventory can falsely claim immutability, successful off-host copies and drills. Old coherent backups can be replayed as recent unless authenticated recovery-point evidence is independently checked.

**Fix applied/required:** existing snapshot-before-hash/decrypt and transaction/no-clean protections remain. Only independently authenticated trusted archives may enter restore. Require a signed/authenticated manifest or equivalent independently protected custodian ledger binding ciphertext digest, source identity, recovery point, artifact/config versions and immutable object version; verify it before operator approval. The age identity must remain separately escrowed. Demonstrate actual off-host read-back, immutable lifecycle/deletion separation and recovery. No retention job, off-host storage or alert channel is enabled by these files.

**Test evidence:** fakes cover corruption, decryption/archive/restore failure and private cleanup, but do not test actual age, pg_dump completeness, SQL rollback, storage immutability or finance recovery. The checker enforces only documented evidence predicates, not all daily/weekly/monthly retention buckets or alert delivery. The documented 15-minute copy objective needs independent timing monitoring in addition to the 90-minute recovery-point check. A checksum-write failure can leave orphan finalized ciphertext; transfer must require successful job evidence and the complete pair.

**External dependencies:** authenticated provenance/custody, protected signing/ledger service, separate off-host account/object lock, named retention/monitor/on-call operators, clock/heartbeat trust and successful recovery/capacity/RPO/RTO evidence. Unknown/untrusted archives must not be restored merely because age decrypts them.

### A6 — MEDIUM — mandatory iat could be synthesized by library conversion (fixed in source)

**References:** `OidcAdminFilter.java:62-65,95-112`; `backend/src/test/java/com/smartdukaan/pos/OidcAdminPolicyTest.java`, `rawClaimsCannotSynthesizeMandatoryIatOrCoerceIdentity`.

**Exploit scenario:** a validly signed but malformed issuer token omits iat. Spring's default MappedJwtClaimSetConverter can synthesize iat as exp-1 second, allowing some short-lived malformed tokens to pass the later required-iat check. This is not signature forgery; it defeats the claimed raw mandatory-claim policy. Prior tests constructed Jwt objects directly and skipped this decoder conversion boundary.

**Fix applied:** register strictClaims before default conversion; require nonnull raw iat/exp/auth_time/identity/assurance claims and reject identity/AMR/AUD type coercions before defaults. Signature verification remains in Nimbus, not custom cryptography. Added JUnit cases for raw missing claims/type confusion and Python ordering/wiring checks.

**Test evidence:** source/Java syntax and Python wiring tests passed; Java JUnit test NOT executed. Spring source was inspected to confirm converter behavior. Compiled/signed decoder-boundary tests remain required; no token/key was generated here.

**External dependencies:** actual Boot4/Security7 dependency compilation and adversarial signed public fixtures on the exact resolved library versions.

### A7 — MEDIUM — malformed numeric/duplicate evidence could suppress recovery alerts (fixed)

**References:** `infrastructure/staging/phase1/recovery_check.py:20-32,60-83`; `test_adversarial.py: test_recovery_nonfinite_booleans_and_duplicate_keys_refused`.

**Exploit scenario:** Python's JSON reader accepts NaN/Infinity, and `NaN < minimum` is false; boolean True also compares as integer 1. Malformed capacity values could look healthy and a boolean drill duration could satisfy duration bounds. Duplicate JSON fields silently allowed later values to replace earlier evidence.

**Fix applied:** reject duplicate fields/nonfinite constants at parse time; require exact non-boolean integer capacity/duration fields and a backup array. CLI returns generic invalid-evidence alert/nonzero rather than publishing values/tracebacks.

**Test evidence:** negative NaN/Infinity/boolean/string/duplicate-field fixtures passed in the Python suite. This does not authenticate an otherwise well-formed forged inventory or send an alert.

**External dependencies:** independent inventory authentication and actual alert delivery/heartbeat/escalation.

### A8 — HIGH validation blocker — actual Java compilation/JUnit evidence unavailable

**References:** `.github/workflows/verify.yml:49-61`; `backend/src/test/java/com/smartdukaan/pos/PlatformIntegrationTest.java:35-51`; new `.github/workflows/staging-adversarial-static.yml:1-42`.

**Scenario:** accepting earlier syntax checks or a successful CI run on old committed code would falsely certify the latest uncommitted OIDC implementation. Running the existing unrestricted mvn verify workflow would start embedded PostgreSQL and execute Flyway, violating the present no-database/no-migration restriction.

**Actual attempt:** invoked the actual current backend POM with cached Maven in offline test-compile mode, tests skipped. It FAILED before compilation because Boot parent 4.0.10/dependencies are not cached. The only cached toolchain is a Java21 runtime without jdk.compiler and Maven3.5.0 (too old for a suitable Boot4 build). No Java class or JUnit test was executed. The command did not contact a database or run migrations; no dependency/network fallback or version downgrade was attempted. Console evidence: `.cache/adversarial-java-compile.log` (scratch, not committed).

**Fix prepared:** a workflow_dispatch-only pinned-action JDK21 CI file compiles actual main/test source and uses an explicit no-database JUnit allowlist, including OidcAdminPolicyTest. It does not run PlatformIntegrationTest, application startup, containers, migration, signing or deployment. It runs Python/shell checks too. It has no deployment permissions and checkout persistence is disabled. This workflow is a local draft, not published/dispatched/executed, and is NOT test-success evidence.

**External dependencies / approval:** a suitable JDK21/Maven3.6.3+ CI environment with dependency access and the exact current source snapshot. GitHub Actions cannot see local uncommitted changes. Publishing/commit/push was explicitly prohibited, so no workflow was dispatched. Publishing a PR can also trigger existing database workflows; any future publication/CI approval must explicitly prevent those disallowed jobs, not bypass branch policy. Full existing JUnit integration coverage conflicts with the current prohibition on database access/migrations; it remains unexecuted until restrictions are explicitly reconciled. Do not disable the integration suite or mark it passed.

## Validation actually completed

- **31 Phase 1 Python test methods passed**, including six new adversarial startup/evidence/wiring/CI-allowlist methods. All operation tools are fake local executables; no PostgreSQL process/database was started.
- Three existing safe bootstrap negative tests also passed (input/private-directory rejection, nonterminal refusal and mocked random-generation failure). The two other bootstrap tests were NOT RUN because they successfully generate credential material, which is prohibited in this request. No existing tests were disabled or marked passed.
- ShellCheck 0.11.0 (review-only cached PyPI shellcheck-py tool) passed on all Phase 1 shell scripts without suppressions.
- Current structural validator, official cached Compose JSON Schema for both manifests, sh/bash syntax, Python AST, generic TOML/JSON/XML/YAML parsing and local documentation links passed.
- Java tree-sitter syntax parse passed for changed Java files; NOT compilation or dependency/type checking. Actual Maven test-compile attempt FAILED as described above; Java/JUnit tests NOT RUN.
- Three candidate assignments matched pinned public GitHub digest metadata; registry manifest/provenance verification BLOCKED. No image is approved.
- Native Compose interpolation, nginx/PG/OIDC parser checks, real JWT/IdP/hardware/session/rotation behavior, firewall/mount/credential checks, backup/restore/retention/alert acceptance remain NOT VERIFIED.

## Changes in this adversarial pass

Created: `.github/workflows/staging-adversarial-static.yml`, `infrastructure/staging/phase1/restore-target-entrypoint.sh`, `infrastructure/staging/phase1/test_adversarial.py`, `infrastructure/staging/phase1/image-review.json`, this report.

Modified: `backend/src/main/java/com/smartdukaan/pos/OidcAdminFilter.java`, `backend/src/test/java/com/smartdukaan/pos/OidcAdminPolicyTest.java`; Phase 1 `compose.restore.yaml`, `validate.py`, `recovery_check.py`, `image-candidates.json`, `README.md`, `test_operations.py` (whitespace only); `docs/STAGING-PHASE1-SECURITY-AUDIT.md` and `docs/STAGING-HIGH-FINDINGS-REMEDIATION.md` with current evidence/limitations.

All changes remain local on `arena/9c52b242-smartdukaan`. No deployment, containers, DB access, migration, credential/signing-key generation, production change, commit, push or merge performed. **Final decision: NO-GO.**
