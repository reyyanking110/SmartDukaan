# API contract — foundation

Base URL: `/api/v1`. JSON. Same-origin cookie authentication. On login or `/auth/me`, store `csrfToken` in memory and send `X-CSRF-Token` with mutations. Do not store session secrets in localStorage. Timestamps are ISO-8601 UTC; IDs are UUIDs. PostgreSQL response fields are snake_case; login/request DTOs use camelCase (see typed web API models).

| Method | Path | Access / effect |
|---|---|---|
| GET | `/health` | Public database health |
| POST | `/auth/login` | `{ email, password }`; sets HttpOnly session cookie; profile response |
| GET | `/auth/me` | Current identity, password-change requirement and CSRF token |
| POST | `/auth/password` | `{ currentPassword, newPassword }`; revokes all sessions |
| POST | `/auth/logout` | Revokes all sessions for this identity |
| GET | `/admin/overview` | Administrator, database aggregates and recent businesses |
| GET | `/admin/plans` | Administrator, persisted initial plans |
| GET | `/admin/businesses` | Administrator, `search`, `status=ALL/ACTIVE/SUSPENDED/EXPIRED`, `sort=created/name/expiry`, `page` (12/page) |
| POST | `/admin/businesses` | Administrator, creates business/owner/branch/subscription atomically; 201 with id/email/one-time temporaryPassword |
| PUT | `/admin/businesses/{id}` | Administrator, `{ name, ownerName, contact, category }`; audited |
| PATCH | `/admin/businesses/{id}/status` | Administrator, `{ status: ACTIVE/SUSPENDED }`; revokes tenant sessions on suspension |
| PUT | `/admin/businesses/{id}/subscription` | Administrator, `{ planId, expiresAt }`; audited |
| GET | `/admin/audit-logs` | Administrator, `page` (20/page) |
| GET | `/businesses/current` | Tenant identity only; profile, subscription, initial branches |

Creation body: `name`, `ownerName`, `email`, `contact`, `category`, `branchName`, `planId`, `expiresAt`. Server generates all IDs and the temporary password. No public registration endpoint exists.

Errors have `{ message }` with 400 validation, 401 unauthenticated/invalid credentials, 403 unauthorized or password-change requirement, 404 absent business, 409 conflict, 429 login throttle. Expired/suspended sessions cannot access protected data. Lists return `{ items, total, page, pageSize }`.

Java request/validation definitions are the source of truth. Springdoc is configured but disabled by default; enable `API_DOCS_ENABLED` locally and retrieve `/v3/api-docs` to generate a versioned OpenAPI artifact after the backend is running. Do not claim an exported/generated contract has been verified before doing so. No unimplemented retail endpoint is advertised as available.
