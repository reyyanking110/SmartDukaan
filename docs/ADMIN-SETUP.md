# Private first Super Admin setup and Android connectivity

## What is known vs unknown

There is no default username/password. Existing bootstrap code runs at backend startup, uses a PostgreSQL transaction/advisory lock, and inserts ONE Super Admin only if no `SUPER_ADMIN` row exists. Passwords are SHA256-prehashed then BCrypt-hashed; the account has `must_change_password=true`. Existing accounts (even inactive ones) prevent another bootstrap. Bootstrap never resets an existing admin. No public setup endpoint exists.

The repository does not contain your running backend/database identity or the installed APK. Consequently this session has **not** verified whether your real database contains an administrator or whether your particular installed APK reaches a backend. No live DB operation, deployment or real credential generation was performed.

The ordinary reference APK artifact `16097148709` from main CI run `47905876253` was built with the default `https://configure-your-backend.invalid/api/v1/`. That reserved `.invalid` hostname cannot be your working backend. If you installed that reference APK, login will not work regardless of credentials. A separately configured APK might differ; establish its artifact/build provenance first.

## 1. Operator-only diagnosis (no passwords or data export)

On the **identified, approved backend host**, an authorized operator should use the existing secret-managed PostgreSQL connection, not copy credentials into chat or GitHub. Run this read-only query in its configured application schema (staging default is `dukaan`, otherwise normally `public`):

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

Through the backend host's secret manager, set the two `BOOTSTRAP_ADMIN_*` values from the private file for a single controlled startup. Ensure the configured database/schema is the one inspected above. Bootstrap is serialized across concurrent backend instances. This is not a deployment instruction to execute without approval; no host or DB is selected by this document.

On startup the backend creates the account only when zero Super Admins exist. Invalid inputs fail generically without echoing credentials; email must be valid/<=254 chars, password 16–200 chars. No credential is returned in an API response or startup log. Verify the read-only counts and login privately. Remove both bootstrap secrets after successful creation, and securely remove the local temporary file according to the host's storage policy (simple deletion is not guaranteed erasure on SSDs). Keep the permanent password only in your approved password manager. Never leave first-use secrets enabled for a future empty database.

## 4. First login — WEB CONSOLE, not Android

**Android explicitly rejects `SUPER_ADMIN` in `Repository.remember()` with “Use the web console for platform administration.”** This is an existing deliberate role boundary, not a missing default password. Use the approved web console connected to the same backend for platform administration. This session does not deploy that console or provide a web hostname.

Use the selected email and the privately generated temporary password. The web console must force password replacement before administrator operations. Choose a different strong permanent password (16–200 characters), stored privately. The change revokes the initial session; log in again. The backend requires its `sd_session` cookie and issued `X-CSRF-Token` for mutations. There is no public self-registration. Once logged in as Super Admin, create shop/owner accounts through the existing web admin UI; newly created temporary accounts also require replacement. Deliver the generated owner temporary credentials privately, then use that OWNER account (or an authorized shop employee account) in Android. Android supports its own forced-change screen for these shop accounts. Do not attempt to bypass the Android Super Admin restriction or grant a staff account platform privileges.

## 5. Connect Android to the real backend

API URL is compiled into `BuildConfig.API_BASE_URL`; current app has no runtime server-settings switch. A working backend and a correctly configured APK are both required. Changing an env file on the server does NOT update an installed APK.

For approved staging, configure the protected workflow described in [STAGING-ACCEPTANCE.md](STAGING-ACCEPTANCE.md):
- `STAGING_API_BASE_URL=https://<approved-host>/api/v1/` (trailing slash required).
- Externally supplied signing secrets and independent `STAGING_SIGNING_CERT_SHA256`; never generate a substitute production/staging key in CI.
- Dispatch `staging-apk.yml` only with authorization and an appropriate increasing version code.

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
