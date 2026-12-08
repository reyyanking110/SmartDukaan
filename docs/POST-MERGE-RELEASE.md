# PR #3 merged — Android staging release preparation

## Verified merge and final CI

PR [#3](https://github.com/reyyanking110/SmartDukaan/pull/3) was merged using the normal merge path after current-head checks passed and the final diff was reviewed. No administrative bypass or auto-merge was used. The final added changes were explicit manual verification support, main-push security scanning and release-checklist documentation; no unexpected application changes were found.

- Merged PR head: `02eb6137933123274b7097089b0505f22db47a76`.
- Verified `origin/main` merge commit: **`80a8b19a195b1f933e300719878e82a2dea1e3b7`**.
- Main merge tree is identical to the checked PR head tree.
- Working tree was clean after merge. Work stayed on the fixed session branch; no local main checkout or direct push to main was performed.
- Pre-merge functional run `47902740837`: SUCCESS after retrying a KSP plugin resolution failure; independent manual functional run `47900837756` also passed on the same head. No plugin/test bypass was added.
- Pre-merge security run `47902740886`: SUCCESS, all four jobs. A superseded manual scan was cancelled by workflow concurrency, not counted as a clean scan.
- Earlier documentation-head startup failure was not accepted as verification; current-head full runs completed before merging. Detailed branch-protection settings were not readable with this integration (403); the normal GitHub merge operation was used without an override.

Post-merge workflows run against the exact main merge commit above:

| Workflow | Result |
|---|---|
| [47905876253 — functional CI](https://github.com/reyyanking110/SmartDukaan/actions/runs/47905876253) | **SUCCESS** — Android, Spring/PostgreSQL, browser/PWA, web/database |
| [47905876229 — security audits](https://github.com/reyyanking110/SmartDukaan/actions/runs/47905876229) | **SUCCESS** — Maven SBOM, built backend image, Android runtime SBOM, npm |

Existing coverage remains enabled: 37 backend tests, 27 web unit tests, 15 infrastructure tests, 4 browser/PWA fixture tests, Android unit/build checks and staging missing-signing rejection. No HIGH/CRITICAL findings are reported within the configured scan scope. Lower-severity/tooling/unknown vulnerabilities and independent assessment are not cleared by these gates.

## Exact available Android artifact

**Reference build only — NOT a staging release:**

- Workflow run: `47905876253`, main commit `80a8b19a195b1f933e300719878e82a2dea1e3b7`.
- Artifact name: **`smart-dukaan-android-builds`**.
- Artifact ID: **`16097148709`**.
- Download location: <https://github.com/reyyanking110/SmartDukaan/actions/runs/47905876253/artifacts/16097148709>.
- CI APK output paths:
  - `apps/android/app/build/outputs/apk/debug/app-debug.apk` — ordinary debug build, not the externally approved staging signer.
  - `apps/android/app/build/outputs/apk/release/app-release-unsigned.apk` — unsigned reference release.
- Both use the reference package/API configuration, not the approved `.staging` package/endpoint. Do not distribute either as staging. Binary contents/signatures were not independently downloaded/inspected locally; identity/upload is confirmed through GitHub's API. No staging/release key was supplied or generated. Ordinary Android debug signing is distinct from the protected staging/release signing procedure.

Other main-run evidence artifacts:
- `16098381579`: backend test reports.
- `16098173300`: Maven dependency BOM/tree/security JSON.
- `16097587723`: Android runtime BOM/security JSON.
- `16097103271`: built-image security JSON.

## Staging release preparation: ready procedure, build blocked on inputs

The manual [staging build workflow](../.github/workflows/staging-apk.yml) is now present on main and registered as active. Its build, lint/unit checks, signature/certificate verification, checksum and temporary-key cleanup steps are prepared. The `.staging` package and label remain separate from reference/production storage. CI confirms that staging refuses absent signing material; no guard was weakened to produce a placeholder APK.

**No staging APK artifact exists.** Signing and approved endpoint inputs were not supplied. The GitHub `staging` environment was not listed during preflight; environment secret/variable lookup returned 404. No environment or secret was created/changed. The protected signed workflow was deliberately **not dispatched** with missing inputs.

An operator must configure a protected GitHub environment `staging` with reviewers and appropriate branch rules, then provide through its secure settings (not chat or source):

| Type | Required input |
|---|---|
| Variable | `STAGING_API_BASE_URL`: approved HTTPS hostname ending `/api/v1/` |
| Variable | `STAGING_SIGNING_CERT_SHA256`: independently approved certificate SHA-256, 64 hex digits |
| Secrets | `STAGING_KEYSTORE_BASE64`, `STAGING_KEYSTORE_PASSWORD`, `STAGING_KEY_ALIAS`, `STAGING_KEY_PASSWORD` |
| Dispatch input | `version_code`: approved monotonically increasing positive version code |

Only after those inputs are externally supplied and approved should an operator dispatch `staging-apk.yml` on main. This workflow builds/signs but does **not** deploy or install. Expected output, only on successful execution:

- Artifact: **`smart-dukaan-signed-staging`** (7-day retention).
- CI output: `apps/android/app/build/outputs/apk/staging/app-staging.apk`.
- Companion evidence: `signature.txt`, `app-staging.apk.sha256`, unit test reports.
- Required verification: actual signer fingerprint must match the independently approved fingerprint; record run/commit/artifact identities, checksum and device installation/upgrade results. No APK SHA-256 or signer identity is invented here.

## Remaining requirements / prohibited operations

- Approved staging host, backend/private routing, PostgreSQL CA/grants/migration/runtime identities, IdP MFA and operator recovery/rate-limit validation.
- Supplied signing inputs and successful signed staging build, signature/checksum, physical install/upgrade/data retention.
- Synthetic historical snapshot restore/upgrade/rollback, backup restore, monitoring/redaction/rotation and recovery drills.
- Live HTTPS web/Android roles, cookies/logout/session/offline/sync/conflict validation; physical peripherals, browser/accessibility/load matrix and accounting/fiscal review.
- Independent security/release sign-off and explicit deployment authorization.

**No staging/production deployment, destructive database operation, real-data mutation, staging/release signing-key generation or protected staging signing was performed.** This is preparation/evidence, not release authorization. Post-merge documentation is a follow-up on the fixed session branch; it does not silently modify main or broaden the authorization to another PR merge.
