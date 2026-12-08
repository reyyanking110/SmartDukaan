# Private first Super Admin setup and Android connectivity

## What is known vs unknown

There is no default username/password. Existing bootstrap code runs at backend startup, uses a PostgreSQL transaction/advisory lock, and inserts ONE Super Admin only if no `SUPER_ADMIN` row exists. Passwords are SHA256-prehashed then BCrypt-hashed; the account has `must_change_password=true`. Existing SUPER_ADMIN accounts (even inactive ones) prevent another bootstrap; ordinary shop accounts do not. A conflicting existing email still prevents insertion through the users table unique constraint. Bootstrap never resets an existing admin. No public setup endpoint exists.

The repository does not contain your running backend/database identity or the installed APK. Consequently this session has **not** verified whether your real database contains an administrator or whether your particular installed APK reaches a backend. No live DB operation, deployment or real credential generation was performed.

The historical ordinary reference APK artifact `16097148709` from main CI run `47905876253` used the reference CI configuration, whose source default is `https://configure-your-backend.invalid/api/v1/`. That reserved `.invalid` hostname cannot be your working backend. If you installed that reference APK, login will not work regardless of credentials. A separately configured APK might differ; establish its artifact/build provenance first. Historical CI artifact availability depends on retention; this identifier is not a guarantee of a current download.

## Prerequisites and execution scope

Run repository-relative commands from the **repository root** containing `infrastructure/`, `backend/` and `apps/`; obtain the reviewed checkout first. A bare POSIX shell is not sufficient:

- Setup tool: Python **3.6+** standard library (`secrets`, `pathlib`, `getpass`), POSIX ownership/permissions, Python support for `O_DIRECTORY`, `O_NOFOLLOW` and `dir_fd`, and a private interactive terminal with hidden input. Verified preflight host: Linux. Not all POSIX/Python ports supply those filesystem features; no universal portability claim is made. Both stdin and stderr must be terminals; do not pipe/redirect them. Use a trusted encrypted local filesystem and a `$HOME` outside the checkout; the new private directory must not already exist. Do not use `sudo` to run the tool and accidentally create root-owned setup files.
- Database diagnosis: an identified PostgreSQL database, schema/search path, installed migrations and authorized read-only SQL-client connection. The SQL block below is a query, not a shell command; paste it into that client's SQL editor. `psql` is not bundled and no connection string is selected here. If `users` is missing, STOP and resolve the database/schema/migration configuration; do not infer zero admins from an error.
- Running backend: Java **21**, built backend artifact (or Maven/dependency access for building), PostgreSQL credentials, completed Flyway migrations and the required table privileges. The two bootstrap values alone do not create or connect a backend. Merely writing `bootstrap.env` does **not** load it into Spring; import both values into the backend process environment using the operator's secret manager. No `.env` auto-loader or backend deployment is supplied by this tool.
- Web console: built/served web app and **same-origin `/api/` proxy** to the identified backend. The web client uses relative `/api/v1` and `credentials: same-origin`; opening the frontend alone or hosting it on an unrelated origin without a proxy is insufficient. `apps/web/vite.config.ts` provides the development proxy (`API_PROXY_TARGET`, default `http://127.0.0.1:8080`); Vite **preview does not configure that API proxy**. Production ingress/routing must preserve session cookies and forwarded HTTPS. Build tools require Node/npm dependencies; none of this document's setup steps deploy the frontend.
- Real HTTPS use: trusted TLS, DNS and access from the device, `Secure` cookies (default backend behavior), approved admin MFA ingress/provider policy. HTTP local development with secure-cookie overrides is not this Android setup procedure.

### Backend configuration that must already exist

| Variable | Actual use / prerequisite |
|---|---|
| `DATABASE_URL`, `DATABASE_USER`, `DATABASE_PASSWORD` | Spring datasource. Supply the approved JDBC PostgreSQL URL/user/password; base profile has local URL/user defaults, not a deployed database. |
| `SPRING_PROFILES_ACTIVE=staging` | Explicitly opts into `application-staging.yml` and `StagingGuard`; not enabled by the setup file. |
| `MIGRATION_DATABASE_USER`, `MIGRATION_DATABASE_PASSWORD` | Required staging Flyway migration identity, distinct from runtime user. |
| `DATABASE_SCHEMA` | Staging Flyway schema/default schema; defaults to `dukaan`. Precreate/grant schema and configure matching runtime JDBC `currentSchema=dukaan` (or the selected schema). |
| `BOOTSTRAP_ADMIN_EMAIL`, `BOOTSTRAP_ADMIN_PASSWORD` | Only setup-generated values. Empty email disables startup initialization; remove both after creation. |
| `SECURE_COOKIE` | Base default `true`; staging hardcodes `app.secure-cookie=true`, regardless of this variable. |
| `CREDENTIAL_RECOVERY_ENABLED` | Defaults false; does not provide unauthenticated first-admin recovery when enabled. |
| `API_DOCS_ENABLED` | Base default false; staging explicitly disables docs/UI. Not needed for setup. |
| `PORT` | Backend listener, defaults to 8080; proxy/upstream must match. |

Staging `DATABASE_URL` must include verified TLS (`sslmode=verify-full`) and the approved CA configuration. Runtime role must not be superuser, CREATEDB, CREATEROLE, BYPASSRLS or schema CREATE owner; Flyway uses the separate migration identity. See `backend/src/main/java/com/smartdukaan/pos/StagingGuard.java` and [DEPLOYMENT.md](DEPLOYMENT.md). These are prerequisites to a successful startup; do not run permissions/migration commands against an unidentified database. Raw Spring property overrides can also exist in operator configuration: confirm the effective environment rather than assuming the generated file overrides them.

## 1. Operator-only diagnosis (no passwords or data export)

On the **identified, approved backend host**, an authorized operator should use the existing secret-managed PostgreSQL connection, not copy credentials into chat or GitHub. Run this read-only query with the SQL client's search path pointing to the backend's actual application schema (staging Flyway default is `dukaan`, otherwise normally `public`). Qualify `users` with the approved schema if needed. Staging also requires the runtime JDBC `currentSchema`/search path to match Flyway; `DATABASE_SCHEMA` alone does not change the runtime search path:

```sql
SELECT count(*) AS super_admin_count,
       count(*) FILTER (WHERE active) AS active_super_admin_count,
       count(*) FILTER (WHERE must_change_password) AS awaiting_password_change
FROM users WHERE role = 'SUPER_ADMIN';
```

Do not truncate/delete users or migration history. If count > 0, do NOT bootstrap again or change the database password hash manually. Recover the existing administrator through your authorized operator procedure; credential recovery is disabled by default and requires an authenticated different Super Admin when enabled. With no accessible administrator, an independently reviewed, identity-verified break-glass recovery is required; none is exposed here.

Check the approved HTTPS backend from the phone's network: `GET https://<approved-host>/api/v1/health` must return HTTP 200 with JSON status `UP` and service `Smart Dukaan API`. Health does not prove an administrator exists. Check certificate validity, DNS, proxy `/api/v1/` forwarding and firewall/private-origin policy; never use `localhost` as the phone's backend. Do not disable certificate checks. Ask for the public hostname and sanitized status/error code only, never secrets/cookies.

## 2. Generate temporary credentials privately — only after confirming zero admins

Run locally on a trusted POSIX administrator machine with an encrypted disk and private terminal. Do not run in GitHub Actions, screen sharing, captured terminals or chat. This repository tool writes a newly generated 288-bit random password directly to an owner-only file, never stdout. It refuses overwrite/symlinks, directories not owned by you or accessible to others, malformed/injected email, repository-local output and noninteractive/echoed input. Email uses a conservative unquoted-env-safe format (letters/digits with separated `.`, `_`, `+`, `-` in the local part and a dotted DNS domain); quoted or unusual RFC mailbox syntax is intentionally refused.

```sh
# Choose a NEW private directory outside this checkout; do not reuse shared directories.
mkdir -m 700 "$HOME/smartdukaan-private-setup"
python3 infrastructure/bootstrap-admin.py \
  --output "$HOME/smartdukaan-private-setup/bootstrap.env"
# Enter the intended administrator email at the hidden prompt.
```

The file contains `BOOTSTRAP_ADMIN_EMAIL` and `BOOTSTRAP_ADMIN_PASSWORD`. Treat it as data: **do not `source` or execute the file**. Open it ONLY in your trusted local password manager/secret-manager import UI; do not print it into logs, attach it to an issue, commit it, or send it here. The tool generates a real temporary secret only when you run it; tests use temporary files which are deleted automatically. Store/transfer to the authorized operator using an approved password manager with restricted recipient access. Do not pass password values on shell command lines.

## 3. Authorized backend initialization (operator action, not performed here)

Through the backend host's secret manager, set **exactly** `BOOTSTRAP_ADMIN_EMAIL` and `BOOTSTRAP_ADMIN_PASSWORD` from the private file for a single controlled startup. `backend/src/main/resources/application.yml` maps them to `app.bootstrap-email` / `app.bootstrap-password`, which the startup runner reads; absent values default to empty and blank email disables creation. Ensure the configured database/schema is the one inspected above. Bootstrap is serialized across concurrent backend instances. This is not a deployment instruction to execute without approval; no host or DB is selected by this document.

On startup the backend creates the account only when zero Super Admins exist. There is no persistent external "already initialized" marker; a subsequently emptied database can bootstrap again if secrets remain configured. Input validation failures use a generic message without echoing credentials; unrelated SQL/startup failures may have different diagnostics, so do not publish raw logs or enable SQL parameter logging. When an admin already exists the bootstrap ignores these inputs rather than resetting that admin. For a new account, email must be valid/<=254 chars, password 16–200 chars. The bootstrap runner itself has no credential-returning API and does not print the temporary password. This does not apply to the separate authenticated owner-creation response described below. Verify the read-only counts and login privately. Remove both bootstrap secrets after successful creation, and securely remove the local temporary file according to the host's storage policy (simple deletion is not guaranteed erasure on SSDs). Keep the permanent password only in your approved password manager. Never leave first-use secrets enabled for a future empty database.

## 4. First login — WEB CONSOLE, not Android

**Android explicitly rejects `SUPER_ADMIN` in `Repository.remember()` with “Use the web console for platform administration.”** This is an existing deliberate role boundary, not a missing default password. Use the approved web console connected to the same backend for platform administration. This session does not deploy that console or provide a web hostname.

Use the selected email and the privately generated temporary password. The web console must force password replacement before administrator operations. Choose a different strong permanent password (16–200 characters), stored privately. The change revokes the initial session; log in again. The backend requires its `sd_session` cookie and issued `X-CSRF-Token` for mutations. There is no public self-registration. Once logged in as Super Admin, choose **Add business** (or **Add your first business**), fill the business/owner/contact/category/initial-branch/plan/expiry fields, then **Create business**. A valid migrated subscription plan and future expiry are required. The existing web admin UI creates the shop and owner together; newly created temporary accounts also require replacement. The success dialog displays the owner email and temporary password and offers **Copy login details**. This is a deliberate credential-delivery response to the authorized administrator, not a public default; keep the screen/clipboard out of recordings/shared clipboard history and transfer through a password manager, never GitHub/chat. Deliver these credentials privately, then use that OWNER account (or an authorized shop employee account) in Android. Android supports its own forced-change screen for these shop accounts. Do not attempt to bypass the Android Super Admin restriction or grant a staff account platform privileges.

## 5. Connect Android to the real backend

API URL is compiled into `BuildConfig.API_BASE_URL`; current app has no runtime server-settings switch. A working backend and a correctly configured APK are both required. Changing an env file on the server does NOT update an installed APK.

For approved staging, configure the protected workflow described in [STAGING-ACCEPTANCE.md](STAGING-ACCEPTANCE.md):
- `STAGING_API_BASE_URL=https://<approved-host>/api/v1/` (trailing slash required).
- Protected GitHub environment `staging`: configure required reviewers/branch policy yourself; the workflow's `environment: staging` declaration does not prove protection exists.
- Environment variable `STAGING_SIGNING_CERT_SHA256`: approved public certificate fingerprint, exactly 64 hex characters without colons.
- Environment secrets: `STAGING_KEYSTORE_BASE64`, `STAGING_KEYSTORE_PASSWORD`, `STAGING_KEY_ALIAS`, `STAGING_KEY_PASSWORD`; never generate a substitute production/staging key in CI.
- Dispatch **`.github/workflows/staging-apk.yml`** only with authorization, selecting the approved code ref and supplying input **`version_code`** (workflow accepts 1–9 positive digits; must increase over the installed staging build). This review does not authorize or execute that dispatch.

The workflow maps its variables to Gradle `-PSTAGING_API_BASE_URL` / `-PANDROID_VERSION_CODE`, and its secrets to process variables `ANDROID_KEYSTORE_PATH`, `ANDROID_KEYSTORE_PASSWORD`, `ANDROID_KEY_ALIAS`, `ANDROID_KEY_PASSWORD`. These `ANDROID_*` signing variables must be all supplied or all absent; any partial configuration fails even for debug. For staging all four and a real keystore file are mandatory. The API must be HTTPS with a DNS hostname, exact `/api/v1/` path, no userinfo/query/fragment and not the placeholder/local/IP address rejected by the guard. A passing syntactic hostname check is NOT approval or a connectivity test.

Build prerequisites: working JDK **21** (as CI uses), Android SDK platform **35**/compatible build-tools with `apksigner`, SDK location via `ANDROID_HOME` or ignored `apps/android/local.properties`, accepted Android SDK licenses, and network access to Gradle **8.13**, Google/Maven/plugin dependencies. The Ubuntu GitHub runner supplies SDK/tooling; the workflow itself only installs Java explicitly. Signing/checksum steps use GNU/Linux tools (`base64 --decode`, `sort -V`, `sha256sum`) and Bash; do not treat the workflow as a portable local POSIX shell script. These tools/keys are not bundled by the setup generator.

Debug/release inherit `API_BASE_URL` from `defaultConfig`; staging overrides the SAME generated field with `STAGING_API_BASE_URL`. Setting `API_BASE_URL` alone does not configure staging. Conversely setting only `STAGING_API_BASE_URL` leaves debug on its reference default. The following is a **template for an authorized developer build**, not executed or deployed by this review (replace the example host with the approved one):

```sh
# From repository root, after installing Android prerequisites; creates a debug APK only.
(cd apps/android && ./gradlew '-PAPI_BASE_URL=https://api.example.test/api/v1/' :app:assembleDebug)
```

`api.example.test` is illustrative, NOT a reachable configured service. Debug has no equivalent full staging URL validation; its runtime check only requires `https://` and a trailing slash. Supply a plain approved URL with exact `/api/v1/` yourself; do not embed credentials, queries, quotes or backslashes. Default debug output: `apps/android/app/build/outputs/apk/debug/app-debug.apk`. Source wiring and successful reference CI builds are verified; an approved custom debug endpoint and complete signed staging build have **not** been exercised here. Staging `preStagingBuild` deliberately refuses missing inputs, so there is no successful unsigned staging recipe.

Only a successful protected workflow produces artifact **`smart-dukaan-signed-staging`** (7-day retention), containing staging output `apps/android/app/build/outputs/apk/staging/app-staging.apk`, `signature.txt`, `app-staging.apk.sha256` and staging unit-test XML. It runs `assembleStaging`, `testStagingUnitTest`, `lintStaging`, verifies `apksigner` certificate fingerprint and computes checksum, then removes the temporary key. There is no such configured staging artifact from this setup review.

For a separately authorized non-staging build the Gradle property is `-PAPI_BASE_URL=https://<approved-host>/api/v1/`; this is not the staging property's name. Reference debug/release builds are not release approval. Keep signer/package/version compatibility for upgrades. `.staging` is a different package/storage area; do not uninstall an existing app with unresolved offline invoices. Follow documented signature/checksum and install/upgrade checks on an approved device.

No new deployment, APK signing, database modification or network connection to an unidentified service is performed by the setup tool. Supplying the public backend hostname and APK run/artifact identity will allow further non-secret connectivity diagnosis, but administrator existence still needs the authorized database check.

## Tests and limits

- Five private setup-tool unit tests: secure file mode/unique random passwords/no overwrite; validation/shared-directory rejection; shell characters/symlink/repository-path rejection; noninteractive CLI refusal without echoing input; random-generation failure leaves no partial file.
- Existing backend concurrent-bootstrap test: only one administrator across racing startups.
- Added integration test: bootstrap→login→forced-change rejection→password replacement→old-session revocation→administrator access; rerunning bootstrap cannot create/replace another admin.
- Added integration test: no-email disabled behavior; invalid email/short/oversized password rejected without inserting users.
- Review regression: inactive administrators cannot be replaced/reactivated by bootstrap, and bootstrap credential object string rendering is redacted.
- These tests use isolated synthetic databases/temporary files, not your real account. See CI results for execution status; source tests alone do not prove a live administrator was initialized.

## Exact private operator checklist

1. Identify the intended backend and APK artifact. Do not enter credentials into the reference placeholder build. Use the approved web console for SUPER_ADMIN; the owner/shop employee account is for Android.
2. On the approved database connection, run only the count query above. If any administrator row exists, STOP bootstrap and use an authorized recovery process. No automatic recovery/reset is provided by this tool.
3. If zero administrators exist, run the private-directory/tool commands above on a trusted interactive POSIX terminal. Do not run the tool through a pipe or CI. It outputs only a success/failure notice, not the email/password.
4. Import the two values separately as backend runtime secrets. Do not replace the application's DB configuration or upload the file. Coordinate startup authorization with the infrastructure operator; this PR does not deploy anything.
5. On a controlled startup, bootstrap creates the first admin. Confirm the count becomes one, then remove BOTH bootstrap runtime secrets promptly after account creation (before normal operation). Restart/reload configuration only through the approved operator process. Keeping secrets enabled can recreate access if a database is later accidentally empty.
6. Privately retrieve the temporary password from your password manager, log in to the web console, replace it with a different strong permanent password, and sign in again. Confirm admin overview works. Never post either password or a session cookie to GitHub/chat.
7. Create the business/owner through web administration; privately deliver that generated owner temporary password. In the approved HTTPS-configured Android build, sign in as OWNER and replace its password. Super Admin login in Android is deliberately unsupported.
8. Delete temporary setup material according to your encrypted-storage policy and record only non-secret evidence: account-count result, reviewed commit/artifact, public hostname, generic success status and time. Device installation/live login remain unverified until actually executed by an authorized operator.

## Documentation verification

See [ADMIN-SETUP-VERIFICATION.md](ADMIN-SETUP-VERIFICATION.md) for exact implementation references, safe command-preflight results, prior CI evidence and remaining environment-specific blockers. Documentation templates are not evidence of executed credential creation, successful custom-endpoint/signing builds or deployed infrastructure.
