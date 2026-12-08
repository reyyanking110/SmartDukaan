# Actionable staging implementation plan — pending approval

## 1. Baseline and scope

Remote main remains **`e73951d38d239ae5bb81e37eb9f239e7ad79628a`** (PR #5 merge), verified by fetch in this turn. [STAGING-READINESS.md](STAGING-READINESS.md) is the source acceptance checklist; this plan assigns concrete phases and decisions. Application changes are not proposed here. Work remains on the fixed session branch, not a checkout/push of main.

**No authorization to deploy, provision even free resources, generate credentials, create keys, sign, modify any database, access production, commit, push or merge.** This turn only researches public provider documentation and prepares local draft files. No connector/project inventory was accessed. All templates are unresolved, non-executable design inputs until explicitly approved and reviewed.

## 2. Provider comparison: published prices vs suitability

Prices below are USD review-time public-page snapshots, excluding taxes, exchange rates, domains, backup storage, IdP, extra seats, egress and overages unless stated. Provider offerings change: reconfirm region, account eligibility, limits and final checkout quote before approval. No signup credits are treated as a sustainable budget. Resource suitability is our engineering assessment, not a vendor guarantee.

| Component/option | Published entry price and limits | Deployment requirements and our assessment |
|---|---|---|
| **Render free Docker web + free PostgreSQL** | Web $0/512 MB; free web sleeps after 15 minutes, cold wake about one minute; 750 free instance-hours/workspace/month. Free Postgres expires after 30 days. [Pricing](https://render.com/pricing), [free limits](https://render.com/docs/free) | Builds existing backend Dockerfile; Java memory/cold-start/timeout must be measured. Persistent acceptance DB cannot rely on expiring free instance. Free private-service type is unavailable: cannot assume a separate private Spring service behind MFA at $0. Good disposable demos, not recommended secure acceptance architecture. |
| **Render paid services/Postgres** | Smallest listed service $7/month/512 MB; 2 GB service $25/month. Postgres starts $6/month/256 MB, storage billed separately ($0.30/GB). Hobby workspace $0 + compute; Pro workspace adds $25/month. [Pricing](https://render.com/pricing) | Private Spring + public gateway require separate service charges, plus reviewed auth upstream and DB. $7 + $6 is **not** an all-in secure stack quote. For illustration 2 GB Spring $25 + $7 gateway + $7 auth upstream + $6 DB = $45/month compute floor before storage/workspace/extras; smallest services may not meet measured memory needs. Need same-region private networking and verified DB TLS/CA, secrets/file mounts, artifact host and backups. Conditional managed-host alternative, not selected. |
| **Railway Free/Hobby** | Free $0 with $5 monthly usage; 0.5 GB RAM/service, sleeps, 0.5 GB volume. Hobby $5/month minimum with $5 usage included; usage above included credit adds cost, not a $5 unlimited stack. Docs list RAM $10/GB-month, CPU $20/vCPU-month, volume $0.15/GB-month and egress $0.05/GB. Public pricing also quotes per-second rates—confirm checkout arithmetic. [Plans](https://docs.railway.com/reference/pricing/plans), [pricing](https://railway.com/pricing) | Docker services/private networking/health checks suit gateway+private Spring+DB architecture. All always-on services consume memory, so budget will exceed $5 for a full stack. Example 2 GB sustained combined RAM alone is about $20/month at docs rate, before CPU/volume/egress. Database offering/backup/TLS must be explicitly checked for selected service, not assumed from a template. Good if operator prefers platform management and accepts metered spend. |
| **Neon Free / Launch PostgreSQL** | Free: 100 CU-hours/month/project, 1 GB/project, 5 GB egress/project. Launch usage-based $0.106/CU-hour + $0.35/GB-month; page's $15/month is a typical intermittent example, NOT a fixed plan cap. Private network listed under Scale. [Pricing](https://neon.com/pricing) | Does not run Spring. Can be a separate managed staging DB, but verify PG17 selection, nonprivileged roles, direct JDBC/Flyway endpoint, CA verification, cold-start/connection behavior, network restrictions and restore features for chosen plan. Free public TLS endpoint is not automatically an approved restricted DB boundary; cannot assume paid/private features on Free. Optional alternative pending security/budget approval, not default. |
| **Supabase Free / Pro PostgreSQL** | Free $0: 500 MB DB, 2 active projects, pauses after one week inactivity, 5 GB egress. Pro from $25/month, first project included, 8 GB disk/project, daily backups retained 7 days; additional project compute/overages can cost more. [Pricing](https://supabase.com/pricing) | Does not host existing Java container. Use only a new specifically approved staging project; do not reuse unrelated connected projects. Need private unexposed application schema, no Data API bypass, separate roles, verified TLS/CA and suitable direct/session connectivity (including runner IPv4/IPv6 reachability). Do not replace existing Spring login with platform auth. Paid plan reduces pause/backup constraints but does not itself prove all network controls. |
| **Vercel React web** | Hobby $0; Pro $20/month with $20 usage credit and additional consumption/seat charges possible. Hobby includes 100 GB transfer/month and 1M CDN requests; limits can pause use. [Pricing](https://vercel.com/pricing), [Hobby](https://vercel.com/docs/plans/hobby) | Repo-root build `npm ci` / `npm run build`, output apps/web/dist; existing configure-vercel.mjs writes API-first rewrites. API must still traverse approved MFA ingress; exposing Spring origin behind rewrite is not secure. Verify use eligibility/provider terms, cookie/redirect preservation and proxy quotas. Keep Spring on a container host; not a drop-in persistent JVM deployment here. Optional, not needed for minimum architecture. |
| **Cloudflare Pages Free React web** | Free plan limits: 500 builds/month, 20-minute build timeout, 20,000 files, 25 MiB per file; Functions consume Workers quotas. [Limits](https://developers.cloudflare.com/pages/platform/limits/) | Static build output fits the delivery model, but Pages-specific API proxy/Functions/routing implementation is not in this repo. Need new reviewed same-origin proxy and auth redirect/cookie tests, not merely a static upload or CORS change. This plan does not assume unlimited free proxy compute or a Java runtime. |
| **DigitalOcean Basic VM** | 1 GB $6/month; 2 GB/1 vCPU/50 GiB SSD $12/month; 4 GB/2 vCPU/80 GiB SSD $24/month. [Pricing](https://www.digitalocean.com/pricing/droplets) | Can run existing Docker backend, private PG17, nginx/static React and oauth2-proxy in one isolated host. Self-managed patching, TLS, firewall, DB storage/backups, resource limits and recovery are YOUR operational duties. No managed-DB SLA or redundancy is implied. Best small fixed-cost fit for current topology if a named Linux/DB operator is available. |

### Budget conclusions

- **No reliable $0 all-in acceptance environment is established.** Free services are useful experiments, but sleeping/expiring DBs, constrained JVM memory, extra gateway/auth services and unspecified origin/DB controls prevent claiming a free stack meets this checklist.
- **Recommended:** one dedicated **4 GB/2 vCPU VM, $24/month host cost**, with all components private except the TLS gateway. React served by nginx adds no separate hosting subscription. Add separately quoted off-host backup storage, domain/DNS, IdP subscription if required, monitoring and taxes. This is an engineering capacity starting point, not load-test evidence.
- **Lower-cost experiment:** $12/month 2 GB VM with the same topology, build artifacts off-host and strict memory monitoring; accept only if measured JVM+PG+gateway+auth memory fits without OOM. Do not cut MFA/TLS/backups to reach that price. 512 MB/1 GB is not recommended for the entire multi-service stack.
- **Managed alternative:** Railway Hobby metered or paid Render private service + gateway + database if no self-managed operator is available. Request an actual service-by-service quote first. Add-ons/IdP/backup costs mean neither starting price is an end-to-end quote.

## 3. Recommended minimum architecture

```text
Browser + Android OWNER/staff
           |
           | HTTPS, one approved staging hostname
           v
nginx gateway on dedicated staging VM (only public app ingress)
  /                    -> read-only React apps/web/dist
  /api/v1/admin/       -> MFA auth_request -> private Spring
  /api/                -> private Spring (own session/CSRF/role checks)
  /oauth2/             -> private oauth2-proxy -> approved external MFA IdP
                              |
Spring Java21, PORT8080 -- verified TLS --> PostgreSQL17 private network
  runtime role DML only                     durable staging volume
  distinct Flyway schema owner              encrypted off-host backup
```

This is one staging failure domain, not HA or production architecture. Do not publish raw Spring/PG/oauth2-proxy ports. Restrict operator SSH/VPN access and admin user membership. One public hostname provides same-origin cookie behavior for web and one compiled Android base URL; Android does NOT use SUPER_ADMIN. Android shop routes remain app-session protected without requiring a browser IdP flow.

Minimum supporting capabilities: DNS/renewable trusted TLS, externally supplied DB TLS certificates/CA, named IdP MFA policy and explicit admin allowlist, protected secret store, isolated storage, encrypted off-host backups + actual restore test, log redaction/limited retention/alerts, pinned images/artifact provenance, and protected Android build environment. No Redis/Kubernetes/microservice bus or separate web host is required by current app. Existing Spring DB sessions and transaction/idempotency logic remain authoritative.

**Repository work still needed after architecture approval:** review a runnable orchestration/firewall/backup/TLS-renewal implementation and pinned gateway/oauth2-proxy images; adapt existing nginx fixed hostnames/ports/paths; configure Postgres TLS/pg_hba/role initialization through private DBA process; verify IdP callback, allowlist/group enforcement and failed-MFA behavior. Templates alone do not complete these tasks. Keep raw origin private so a user cannot bypass edge admin MFA.

## 4. Local placeholder templates prepared

Directory: **`infrastructure/staging/planning/`**. No files contain credentials/keys/actual target IDs.

| File | Purpose / limitation |
|---|---|
| topology.yaml.template | Placeholder architecture/owner/budget/service/image/network/backup handoff; NOT a Compose/provider deployment manifest. |
| backend.env.template | Exact Spring variable names, verified TLS JDBC + currentSchema, distinct runtime/Flyway secrets; commented first-admin bootstrap only. Values must be privately rendered, not loaded from Git. |
| postgresql.conf.template | TLS fragment only; DBA must provide reviewed pg_hba, role/password/schema/storage config separately. Private network does not waive app's TLS guard. |
| oidc.cfg.template | oauth2-proxy review skeleton; private secret references and explicit email allowlist. Do not add broad domain eligibility that accidentally admits all domain users. IdP, not this file, enforces actual MFA. |
| github-staging.json.template | Human approval/variable/secret handoff, NOT GitHub API payload; keeps signed-staging workflow and protections intact. |

Reuse existing `infrastructure/staging/nginx.conf.template`, `staging-api-proxy.conf`, `permissions.sql` only after review. No credentials/SQL role passwords are generated by a template. No `docker compose up`, provider create, DNS write, workflow dispatch or DB connection was run. There is intentionally no turnkey apply command before approval.

## 5. Implementation phases and stop conditions

| Phase / owner | Exact next actions AFTER its approval | Required evidence / stop condition |
|---|---|---|
| **0 — You + release owner** | Choose self-managed 4 GB VM / smaller experiment / managed alternative, monthly total ceiling, target account/region, operator, synthetic-only scope, shutdown date, candidate main SHA. Decide review path for local documentation/templates. | Written non-secret decision packet. STOP before any account/resource access until target and scope approved. No automatic commit/push/merge. |
| **1 — Planner + security/DB operator** | Render topology design privately; prepare runnable orchestration/config and restricted operator access; select/pin images; choose existing IdP and admin allowlist/MFA/session policy; select existing secret store, backup target/RPO/RTO and trusted public/DB TLS issuance method. | Code/config review, resource-by-resource cost estimate, secret ownership and rollback/runbook approval. STOP if no named operator or no secure origin boundary. |
| **2 — Infrastructure operator** | Only with explicit spend/provision approval: create the approved isolated VM/network/storage/DNS target; apply OS/container hardening, firewall, restricted operator access and secret mounts. If managed option, provision exact approved private services/DB instead. | Sanitized resource IDs/cost controls/firewall evidence. No direct Spring/DB public ports; no production/shared target. Provisioning does not authorize migrations/deployment/signing. |
| **3 — DBA** | After DB-change approval: establish approved PG17 connection/CA, roles and schema; privately import externally supplied credentials; review permissions.sql; allow required DML but not runtime schema CREATE/superuser/inherited bypass. Confirm DATABASE_URL verify-full/currentSchema and DATABASE_SCHEMA alignment. | Verified role attributes/TLS/search paths and isolated target identity. No role-password SQL in Git. No baseline/clean/repair to bypass errors. |
| **4 — Release operator** | After candidate/deploy approval: fresh complete CI + security scans; build/pin backend image and web dist off-host; import exact runtime env; configure private API, nginx and oauth2-proxy routes; approved startup runs Flyway V1–V4 under migration identity. | Exact SHA/image digest/config review, green startup/migrations/health/HTTPS, no direct-origin admin bypass. STOP if any migration/security/MFA check fails. |
| **5 — Admin custodian** | Confirm existing-admin count through approved read-only query. Zero only: separately authorize private credential generation/import/startup per ADMIN-SETUP.md, then remove bootstrap env values after account creation. Existing account: authorized recovery, not replacement. | Web MFA + Super Admin login → password change → old-session revocation → relogin → business/owner creation. Deliver owner temp password privately; do not screenshot it. This turn generates nothing. |
| **6 — Key custodian + Android approver** | Supply existing approved signer privately; configure GitHub staging reviewer/ref rules and variables; approve exact workflow ref/version; dispatch staging-apk.yml only after explicit signing permission. | assemble/test/lint + apksigner matching expected certificate + SHA256; exact run/artifact/commit/version. No signer supplied means STOP, not debug-key substitution. |
| **7 — Test/operations owners** | Verify APK checksum/signer then physical install; OWNER/staff first login/change/logout/restart; web/Android synthetic role/financial/offline/conflict/cross-device tests, backup restore, monitoring/redaction and peripheral/browser checks. | Completed STAGING-ACCEPTANCE.md matrix with sanitized evidence, device/OS, invoice UUIDs, counts, expected/actuals. No unresolved offline invoices discarded. |
| **8 — You + reviewers** | Review outcomes/budget/security/restore readiness; allow restricted staging use or fix/retest. Approve shutdown separately when due. | Explicit GO limited to staging. Production remains NOT authorized; no main merge implied. |

### Exact application configuration decisions

- `SPRING_PROFILES_ACTIVE=staging`; `PORT` matches private proxy; `DATABASE_URL` is JDBC URL with `sslmode=verify-full`, CA and `currentSchema`; `DATABASE_USER/PASSWORD` runtime only; `MIGRATION_DATABASE_USER/PASSWORD` distinct migration owner; `DATABASE_SCHEMA` precreated/matching. Guard query allowlist must accept chosen JDBC parameters; no bypass via unsafe SSL options.
- Flyway create-schemas false/clean disabled/baseline false: roles/schema must exist before application startup. No migration SQL edits. Current staging config shares datasource URL with Flyway; using different endpoints requires separately reviewed `spring.flyway.url` configuration rather than pretending it exists.
- Main CI reference URL remains `.invalid` unless a custom Gradle property is supplied. Debug `API_BASE_URL` is not staging `STAGING_API_BASE_URL`. Neither Java env file nor frontend env changes update a previously installed APK.
- Optional Vercel choice reads `API_ORIGIN` as HTTPS backend/gateway origin **without path**, not Android's `/api/v1/` base. Keep admin traffic through MFA ingress and prove cookie/redirect preservation on the real hostname. Vite preview is not that proxy. Recommended VM-hosted web avoids introducing this extra hop.
- Staging forces secure cookies/docs disabled; leave `CREDENTIAL_RECOVERY_ENABLED` false absent separate approval. Gateway auth does not replace Spring session/role/CSRF.

## 6. Every manual approval and secret handoff

**Approvals:** budget/provider/use eligibility; account/project/region/resource IDs; architecture/network/firewall; candidate SHA/images/templates; review/commit/push/merge scope; DB/schema/roles/migration/restore; DNS/TLS issuance/renewal; IdP tenant/users/groups/MFA/callback/recovery; backend/web deployment; first-admin setup vs recovery; Android existing signer/version/ref/environment reviewers/dispatch; device install/upgrade/data-retention; acceptance/security/accounting; monitoring/retention/rotation; staging access and eventual teardown. Production is excluded. If any approved action would generate a secret/key, get a separate explicit approval or require externally supplied material—this request authorizes neither.

**Private inputs (never chat/Git):**

1. Operator/cloud credentials or scoped provider/registry tokens only if chosen workflow requires them; use protected platform/secret-store controls, not this file. Approved private operator access credentials must be supplied, not generated here.
2. DB provisioning/admin access, runtime DATABASE_PASSWORD, MIGRATION_DATABASE_PASSWORD; role IDs and full connection/CA settings delivered server-side. No public browser/mobile DB credential or platform service-role key.
3. Public HTTPS certificate/private key delivery or approved managed issuance, DB server TLS certificate/private key and CA trust; backup encryption/access credentials. Public certificate fingerprint is non-secret, private keys are not.
4. IdP OAuth client secret and oauth2-proxy cookie encryption secret, administrator email allowlist/group membership and IdP access. MFA enrollment/recovery remains private. No domain-wide allow rule as a shortcut.
5. Optional first-admin BOOTSTRAP_ADMIN_EMAIL/PASSWORD only after zero-admin confirmation and explicit generation/import approval; remove promptly. Temporary owner passwords are displayed to authorized admin after creation: private delivery only.
6. GitHub protected `staging` secrets: STAGING_KEYSTORE_BASE64, STAGING_KEYSTORE_PASSWORD, STAGING_KEY_ALIAS, STAGING_KEY_PASSWORD. Keep key off repository/build logs. Variables STAGING_API_BASE_URL and approved public STAGING_SIGNING_CERT_SHA256 are non-secret; workflow input version_code must increase. Required reviewers/ref restrictions depend on repository plan/settings—verify before enabling signing.
7. Any alert/webhook/backup/DNS/certificate-renewal token required by selected operations design, least scoped and privately stored. If an existing integration handles it without another token, do not create redundant secrets.

No template contains a default password or generated key. Exact secret count cannot be finalized until provider/IdP/backup strategy is approved; this inventory covers mandatory application/signing secrets plus each conditional integration category. Complete that inventory in Phase 1 before execution.

## 7. What you should reply with now (no secrets)

- Architecture choice: **4 GB VM recommended**, 2 GB budget experiment, or named managed alternative.
- Monthly all-in ceiling and budget owner; permitted account/provider/region, named Linux/DB operator or managed-service preference.
- Approved staging hostname/DNS owner, existing IdP/MFA option and backup/secret-store custodian.
- Candidate code SHA and whether you approve a separate commit/push/PR of these **local drafts**. No push/commit/merge is assumed.
- Current APK provenance/device targets; existing staging signer custodian and public fingerprint, or state signer not yet available (signing remains blocked).

Then approve **only Phase 1 design work** or another explicit limited phase. Resource creation, credential generation, TLS/signing key creation, deployment, migration, workflow signing and installation all remain separately gated.
