-- Operator-only template, NOT an automatic migration. Roles must already exist
-- with externally supplied credentials; this file never creates passwords.
-- Run with psql -v migration_role=... -v runtime_role=... -v schema=dukaan
-- as the approved DBA. Do not run against a shared/unapproved schema/database.
\set ON_ERROR_STOP on
CREATE SCHEMA IF NOT EXISTS :"schema" AUTHORIZATION :"migration_role";
REVOKE ALL ON SCHEMA :"schema" FROM PUBLIC;
GRANT USAGE ON SCHEMA :"schema" TO :"runtime_role";
REVOKE CREATE ON SCHEMA :"schema" FROM :"runtime_role";
ALTER DEFAULT PRIVILEGES FOR ROLE :"migration_role" IN SCHEMA :"schema"
  GRANT SELECT, INSERT, UPDATE, DELETE ON TABLES TO :"runtime_role";
ALTER DEFAULT PRIVILEGES FOR ROLE :"migration_role" IN SCHEMA :"schema"
  GRANT USAGE, SELECT ON SEQUENCES TO :"runtime_role";
-- For existing V1–V4 tables as well as future migration-created tables:
GRANT SELECT, INSERT, UPDATE, DELETE ON ALL TABLES IN SCHEMA :"schema" TO :"runtime_role";
GRANT USAGE, SELECT ON ALL SEQUENCES IN SCHEMA :"schema" TO :"runtime_role";
-- No TRUNCATE, ownership, role membership, CREATE or trigger-disabling privileges.
-- Separately ensure runtime is NOSUPERUSER NOCREATEDB NOCREATEROLE NOBYPASSRLS
-- and has no inherited role granting those privileges. Never expose this schema
-- through Supabase's Data API; verify its grants in the approved project.
