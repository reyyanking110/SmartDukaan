# Delivery status — 2026-12-06

The project now has interconnected Spring/PostgreSQL, web/PWA, and Kotlin Android source across all six phases. **This is an implementation checkpoint, not commercial-readiness certification.** No production database, deployment, or physical device has been provisioned/tested.

## Implementation and verification

| Phase | Implemented | Evidence / remaining gate |
|---|---|---|
| 1 Platform | Auth, invitation onboarding, subscriptions, tenant/session security, append-only audit | Spring + embedded PostgreSQL integration CI passed. Admin MFA/passkeys, recovery, operational security review remain. |
| 2 Catalog | Branches, employees/permissions, categories, brands, variants/barcodes, inventory adjustments/transfers/movements, low stock | Connected merchant web UI; server permissions and database tenant constraints. Wider acceptance and load testing remain. |
| 3 Billing | Server-priced transactional checkout, UUID replay protection, split payments, invoices, returns, camera/HID scanning | Spring financial/concurrency tests pass; browser durable checkout test passes with API fixtures. Physical scanners/printers not verified. |
| 4 Operations | Customers/Udhaar/ledgers, suppliers/purchases/payables, expenses/cash movements, summary/profit/valuation, PDF/CSV | Real API-backed web workflows. Accountant acceptance, fiscal/tax certification and comprehensive report reconciliation remain. |
| 5 Offline/native | IndexedDB scoped queue/cache, PWA shell, explicit browser registration; Android Compose/Room/WorkManager source, camera scanning, local receipts/sync | Production PWA disconnect → checkout → reload → reconnect acknowledgement test passes. Android compilation is being verified in CI; no APK success claimed yet. |
| 6 Hardware/operations | Web USB/BLE ESC/POS, Android USB/SPP, 58/80mm print layouts, deployment config, encrypted backup scripts | Physical hardware, cash drawer, restore drills, managed deployment, signed release and performance acceptance remain unverified. |

## Latest executed checks

- `npm test`: **22 frontend/unit + 11 embedded PostgreSQL tests pass**.
- `npm run build`: TypeScript + production Vite build pass.
- `npm run lint`: zero warnings/errors.
- Browser production checks (also passing in CI run `47709143259`): desktop sign-in, durable checkout acknowledgement, mobile catalog/theme passed; offline restart/resync passed after fixing shell cache matching. Browser API responses are fixtures, **not a live full-stack test**.
- Spring/PostgreSQL CI passed on commit `2733f5e` (run `47707713240`); Android compiles after fixing syntax, byte literals and PdfDocument lifecycle; release lint identified an obsolete transitive Fragment version, now pinned to 1.8.6 for Activity Result compatibility. CI rerun pending; no successful full release build claimed.
- Local Maven/Gradle external artifact TLS access is blocked; GitHub Actions is used for JVM compilation/integration.
- Backups have not been executed or restored. No real hardware test, signed APK, penetration/load test or production deploy has been performed.

## Important guarantees and limits

Sales are persisted locally before upload; immutable request UUIDs survive restarts. Server acknowledgements and conflicts are explicit. Offline stock is provisional, not globally synchronized inventory. Do not clear browser data or uninstall Android with unsynced invoices. Register a browser online in Settings before relying on offline billing. Sign-out and account changes do not silently convert another user's cached data into the current account.

Financial totals and permissions are validated server-side; credit is a receivable, not received cash. Returns append reversals. Database triggers prevent financial/audit row update/delete. Operational migrations therefore require explicit planning rather than editing historical rows.

## Next release gates

1. Finish Android build/unit-test iterations; publish CI APKs, then configure environment-based signing and test install on actual devices.
2. Run web → live Spring → PostgreSQL acceptance including onboarding, inventory, multi-role checkout, returns and offline conflict recovery.
3. Verify camera/HID/USB/BLE/SPP printing and cash drawer on named supported devices.
4. Add MFA/recovery, formal security review, load/concurrency acceptance and backup restore drills.
5. Deploy only with approved secrets, managed PostgreSQL, same-origin API routing, HTTPS and monitoring. No production readiness claim until those gates pass.
