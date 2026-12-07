# Controlled staging acceptance evidence

No production deployment is authorized by this document. All records must be synthetic; never copy real customer/credential data into staging. Do not clear queues or uninstall a client with unresolved synthetic invoices until the persistence/recovery results are recorded.

## Environment prerequisites (not supplied yet)

- Approved staging web hostname, backend origin and PostgreSQL instance/schema/CA.
- Externally supplied runtime/migration DB secrets and TLS certificates.
- Reviewed private-origin firewall/network policy and an approved MFA-enforcing identity gateway for administrators. The ingress template alone does not supply MFA.
- GitHub environment `staging` with required reviewers and branch rules; supplied staging signing keystore/secrets and independently approved certificate fingerprint. No production keystore is generated here.
- Dedicated synthetic administrator created by bootstrap, forced password replacement and secure delivery procedure. No default production credential exists.

## Android signed artifact procedure

`.github/workflows/staging-apk.yml` is manual, uses environment `staging`, and **does not deploy**. Configure these through GitHub's protected environment settings, not chat/source:

| Type | Name |
|---|---|
| Variable | `STAGING_API_BASE_URL` — approved HTTPS hostname ending `/api/v1/` |
| Variable | `STAGING_SIGNING_CERT_SHA256` — expected public signing certificate SHA-256, 64 hex digits without colons |
| Secrets | `STAGING_KEYSTORE_BASE64`, `STAGING_KEYSTORE_PASSWORD`, `STAGING_KEY_ALIAS`, `STAGING_KEY_PASSWORD` |

Dispatch only after review, supplying a monotonically increasing `version_code`. The workflow decodes the external keystore to a temporary owner-only file, builds `assembleStaging`, runs `testStagingUnitTest`/`lintStaging`, runs `apksigner verify`, compares certificate SHA-256, computes APK SHA-256 and removes the temporary keystore even on failure. Failure never falls back to a debug key or an unsigned staging artifact.

Artifact on **successful** execution: `smart-dukaan-signed-staging`, containing `app-staging.apk`, `signature.txt`, `app-staging.apk.sha256` and JVM reports. No such signed staging artifact has been generated yet: required inputs have not been supplied. Ordinary CI debug/release artifacts are not substitutes.

Staging package: `com.smartdukaan.pos.staging`, label `Smart Dukaan POS - Staging`; separate storage/install from the production package. A staging APK does not upgrade a production/debug package. For staging-to-staging upgrades keep the same signer and increment version code. On an approved device:

```sh
sha256sum -c app-staging.apk.sha256
apksigner verify --verbose --print-certs app-staging.apk
adb install app-staging.apk
# Later, same signer and higher version code:
adb install -r app-staging.apk
adb shell dumpsys package com.smartdukaan.pos.staging
```

Record device/OS, version codes, public certificate fingerprint, APK checksum, install/upgrade output and invoice UUIDs before/after upgrade. Do not attach tokens, passwords, private keys or real customer data to reports. These install/upgrade commands have NOT been executed here.

## Acceptance matrix

| Scenario | Automated repository evidence | Required controlled-staging evidence |
|---|---|---|
| Admin shop onboarding | Spring transactions/MockMvc; new real HTTP login → create shop → owner forced change → branch request test | Run via deployed HTTPS gateway; verify admin MFA before admin API access |
| Owner/manager/cashier | Tenant/branch/cashier rejection tests, manager replay denial, owner administration | Complete role/endpoint matrix and legitimate manager stock/sales operation |
| Products/barcodes/stock | Product creation, barcode lookup, adjustment, weighted-cost receiving, branch transfer and stock race tests | Large catalog, duplicate barcode UX, physical scanners, cross-device counts |
| Sales/payments/returns | Decimal/split bank/cash, paid-credit refunds, partial tax reversal and immutable original tests | Actual HTTPS multi-client receipt totals and accountant review; payment recording is not payment-gateway settlement |
| Ledgers/expenses/reports | Supplier/customer debt, payments, expenses, COGS/tax-exclusive report assertions | Reconcile cross-branch shared parties, bank statements, periods and account allocation |
| Browser offline | Real browser shell with API fixtures; IndexedDB reload, multiple failure/retry, UUID and conflict checks | Installed PWA → disconnect → multiple invoices → browser/process restart → reconnect to real staging backend |
| Duplicate/conflict recovery | PostgreSQL concurrency/idempotency plus hash/replay tests; client retention tests | Lose acknowledgement, retry unchanged payload, stale prices/insufficient stock; verify one server sale and visible unresolved conflict |
| Android offline | Room/WorkManager reviewed, JVM tests and builds | Process death, reboot/doze, background retry and upgrade with pending invoices; no deletion of pending payloads |
| Recovery | New opt-in endpoint tests admin-only, hash, session revocation and forced change | Independent operator identity verification/MFA, secure delivery and audit review; no public self-service recovery |
| Platform compatibility | Chromium desktop/mobile fixture tests | Chrome/Edge camera/HID/USB/BLE; Safari/Firefox graceful fallback; actual PWA install, responsive/a11y review |

## Record results

For every run record: audited commit, approved environment label (not secrets), synthetic test IDs/invoice UUIDs, expected/actual totals, pass/fail, operator/date and log request IDs. No result may be marked passed because source exists or a previous unrelated CI run was green.

Physical printer/scanner/drawer, staging HTTPS deployment, PWA installation, signed APK installation, off-site backup and restoration remain NOT VERIFIED until actually performed. Production remains NO-GO.

### Current security admission failure

The new scans executed, and Spring WebMVC 6.2.19 still has two scanner-reported CRITICAL findings (details in SECURITY.md). This blocks staging exposure even after endpoint/signing secrets are supplied. Keep testing synthetic data in isolated CI until compatible remediation and rescan pass. Signing a binary does not resolve a backend vulnerability.

**WebMVC security update:** The earlier two-Critical WebMVC 6.2.19 snapshot is superseded by the coordinated Boot 4.0.10/Framework 7.0.11 remediation. Code verification `47896692985` and all four security gates `47896693043` pass on `c860ec9`; see [dependency upgrade report](DEPENDENCY-UPGRADE-REPORT.md) for exact evidence, scope and final-commit rerun requirements. External configuration, independent review and live/device acceptance remain release blockers; no deployment has been performed.
