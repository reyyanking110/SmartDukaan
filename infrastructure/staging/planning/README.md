# Non-executable staging design templates

All angle-bracket values are unresolved placeholders. **Do not apply/source/import
these files directly.** They are not production secrets or provisioning automation.
Approval and operator-specific rendering/validation must happen first. Store every
resolved file outside Git, with owner-only permissions or in the approved secret
manager; never replace placeholders with real values in tracked templates.

- `topology.yaml.template`: minimum single-gateway VM architecture handoff, NOT a
  runnable orchestration manifest. A reviewed Compose/systemd/firewall/TLS/backup
  implementation is a separate deliverable after architecture approval.
- `backend.env.template`: exact Spring env names; remove commented bootstrap
  entries for normal operation; import env values as data, not shell code.
- `postgresql.conf.template`: self-managed DB TLS fragment; requires DBA-managed
  pg_hba rules, certificates, durable storage and role/schema provisioning.
- `oidc.cfg.template`: oauth2-proxy design fragment, needs version/schema/allowlist
  review and externally configured IdP MFA. No cookie/client secret generation.
- `github-staging.json.template`: human handoff schema, NOT a GitHub API payload;
  records protection/vars/secret names without secret material.

Reuse `../nginx.conf.template`, `../staging-api-proxy.conf` and `../permissions.sql`
only after operator review. Preserve nginx `$variables` when rendering only the
selected host placeholder. Existing templates hardcode service names, paths and
ports; render/adapt the deployment layout consistently, never expose raw Spring.
Private Docker networking does not replace verified Postgres TLS required by the
staging guard. No rendered configuration, OIDC/DB credential, keystore, certificate
private key, infrastructure deployment or external network probe is included.

See `docs/STAGING-IMPLEMENTATION-PLAN.md` from repository root for phases, costs,
manual approvals and acceptance evidence. Nothing in this directory is permission
to spend, deploy, initialize a database or sign/install an APK.

Phase 1 local follow-up: see `../phase1/` and
`docs/STAGING-PHASE1.md` (repository root) for the Compose-based draft, separate
isolated restore job, startup order and explicit native-validation prerequisites.
These remain uncommitted local drafts pending approval; neither planning nor Phase
1 files authorize deployment or provide actual credentials/approved hostnames.
