# Retail API and client contract

Base `/api/v1`. All merchant calls require authenticated session cookies, active business/subscription, forced-password-change completion and role/branch permission checks. Mutations require the CSRF header returned by authentication. Never send a tenant ID to select another business; tenant comes from the session. See controller request records for exact field validation and the integration tests for executable examples.

| Resource | Methods / routes |
|---|---|
| Context | `GET /businesses/current`, `GET /branches` |
| Catalog and team | CatalogController: categories, brands, products, branches, employees, devices; permission-controlled mutations |
| Stock | `POST /inventory/adjustments`, `POST /stock-transfers`, `GET /stock-movements` |
| Billing | `POST /sales` or `/sync/sales`, `GET /sales`, `GET /sales/{id}`, `POST /returns` |
| Purchases | `POST /purchases`, `GET /purchases` |
| Parties | `GET/POST /customers` and `/suppliers`; `PUT /customers/{id}` and `/suppliers/{id}` |
| Ledgers | `GET /customers/{id}/ledger`, `/suppliers/{id}/ledger`; `POST /customers/{id}/payments`, `/suppliers/{id}/payments` |
| Expenses/cash | `GET/POST /expenses`, `GET/POST /cash-movements` |
| Reporting | `GET /reports/summary?branchId=...&from=YYYY-MM-DD&to=YYYY-MM-DD` |

## Offline sales

Register a device online before queuing. The client generates the sale UUID before transmission and stores the immutable payload in IndexedDB (web) or Room (Android). Server checkout validates device, branch, prices/taxes, payments, inventory and permissions in a transaction. Retries reuse the exact UUID and payload; conflicts remain visible and require review, not overwriting the financial record. Local stock reservations are provisional. Only acknowledged responses become server receipts. Never delete a pending invoice to hide a sync error.

Money is decimal, not binary floating point on the server. Receivables are distinct from cash; purchases retain cost history; returns reverse rather than rewrite source sales. Product costs are stripped from checkout responses. Financial history and idempotency/audit records are append-only at the database layer.

## Hardware and exports

Browser camera decoding uses ZXing and requires HTTPS/camera consent. HID scanners type into the scanner/search input. WebUSB/WebBluetooth require a compatible browser and explicit user permission. Connected ESC/POS printers are session-local and must be reconnected after reload. PDF/CSV are client exports of authorized API results. Android uses Google Code Scanner and USB/classic Bluetooth SPP; device compatibility is unverified.

## Test limitations

Browser fixtures test client behavior, not Spring transport or a production database. Embedded PostgreSQL CI integration tests exercise actual server code. Full deployed cross-client acceptance, large-data pagination/performance and fiscal/report certification remain release gates.

## Release audit contract clarifications

- Idempotency replay requires the original operation actor, not merely the same business and request key.
- Cashier-created customers must have zero credit limit; a privileged credit approval is required before debt can be extended.
- `reports/summary.net_sales` now excludes collected tax after return reversals. Gross `sales`/`returned` remain tax-inclusive; `sales_tax`/`returned_tax` identify their tax portions. Gross and operating profit use tax-exclusive net revenue.
- V4 purchase `method` preserves initial tender. Historical NULL is unknown, not a synthetic CASH classification.
- Customer/supplier balances and ledgers are business-wide shared records; branch authorization on a payment controls where the payment is recorded, not invoice-level allocation. This is not a statutory general-ledger/statement reconciliation API.
