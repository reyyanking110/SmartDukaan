# Security and architecture notes

## Trust boundary

All protected business operations must derive the business from the authenticated session. The currently implemented owner endpoint is `/businesses/current`; it ignores client tenant parameters. Administrative routes are protected by Spring Security's `SUPER_ADMIN` authority. Future employee/retail endpoints must add explicit permission and branch checks; role names in a check constraint are not a complete permissions system.

PostgreSQL is accessed only by Spring. Do not expose the application tables through a public REST API or grant anonymous/authenticated Supabase roles access to them. The current migration assumes a private, dedicated PostgreSQL database; it does not enable Supabase RLS. Before selecting Supabase as a host, use a private non-exposed schema, least-privilege JDBC role, and review all API grants/RLS. No service-role database key belongs in the browser.

## Authentication

- 256-bit random session secrets; SHA-256 hashes in the database, never raw secrets.
- Cookie: HttpOnly, SameSite=Strict, Path=/api, Secure by default, 12-hour expiry.
- CSRF: separate random token retrieved via same-origin login/session profile, required as `X-CSRF-Token` on authenticated mutations. Cross-site unsafe Fetch Metadata requests are rejected. Cross-origin credentialed access is not enabled; deploy through a same-origin reverse proxy.
- BCrypt cost 12 over a SHA-256 hex prehash. This encoding convention is part of the stored-password contract; do not replace the encoder with raw BCrypt without a migration strategy. Passwords may contain Unicode and are limited to 200 characters by API validation.
- A failed login window is counted in PostgreSQL per normalized email hash (10 attempts per 15 minutes). Generic credential rejection and a dummy password comparison prevent direct account enumeration. This is not a substitute for edge/IP controls against distributed attacks or intentional account lockout.
- First login always requires a unique password of at least 16 characters. Password change revokes every session. Logout also revokes all sessions for the user.
- Owner credentials are returned once over the authenticated administrator API, not logged or persisted in plaintext. The browser keeps them only in modal state. Deliver them through a secure out-of-band channel. A lost successful response currently requires operator intervention; implement a recovery/reset flow before production.

## Integrity

Business creation, owner/branch/subscription insertion, and its audit event are transactional. Business mutations lock the business row and append an audit entry. Login identifiers are normalized lowercase. Database UUIDs, foreign keys, role constraints, unique emails, subscription uniqueness, decimal pricing and timestamptz constrain stored data. There is no runtime sales/accounting subsystem yet.

The API validates request bodies and allowlists list sorting/filter values. Search wildcard characters are escaped. Errors do not return stack traces or raw database messages. Expiry is metadata, not payment recognition. Health probes query the database but expose only status/service name.

## Release blockers

Not production-approved: administrator MFA/passkeys, password recovery, bootstrap race handling, endpoint security review against a running JVM, retention/cleanup of sessions and login attempts, global rate limits/request size limits, security headers/TLS at the edge, least-privilege database credentials, encrypted backups and tested restores, branch permissions, full audit policy, and dependency review/CI execution are still required. Concurrent business profile edits currently use last writer wins; financial records must never adopt that strategy.

No sales or customer data is cached by a service worker. Offline checkout is not available. Do not add an optimistic “synced” indicator until a real server acknowledgement exists.
