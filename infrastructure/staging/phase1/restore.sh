#!/bin/sh
# DESTRUCTIVE writes only to a separately approved EMPTY isolated restore database.
# Never connect to production or the active staging DB. No --clean/drop/initdb.
set -eu
umask 077
# libpq service files/connection strings may override PGSSLMODE from the env.
# Refuse alternate routing/options; this job accepts only discrete connection data.
unset PGSERVICE PGSERVICEFILE PGHOSTADDR PGOPTIONS PGPASSWORD
export PGCONNECT_TIMEOUT=10
# libpq can prefer GSS encryption over SSL even when sslmode=verify-full.
# These jobs specifically require certificate-verified TLS, not GSS fallback.
export PGGSSENCMODE=disable
: "${OPERATIONS_APPROVAL:?}"
[ "$OPERATIONS_APPROVAL" = isolated-staging-restore ] || exit 1
: "${PGHOST:?}" "${PGDATABASE:?}" "${PGUSER:?}" "${PGPASSFILE:?}"
: "${PGSSLROOTCERT:?}" "${EXPECTED_DATABASE:?}" "${BACKUP_FILENAME:?}"
[ "${PGSSLMODE:-}" = verify-full ] || exit 1
[ "$PGDATABASE" = "$EXPECTED_DATABASE" ] || exit 1
# Do not let pg_restore --no-password --dbname interpret a URI/conninfo (including sslmode).
case "$PGDATABASE" in ''|[!a-zA-Z_]*|*[!a-zA-Z0-9_]*) exit 1;; esac
case "$PGUSER" in ''|[!a-zA-Z_]*|*[!a-zA-Z0-9_]*) exit 1;; esac
# Single DNS host only: no socket, multi-host fallback, whitespace or options.
case "$PGHOST" in ''|[!a-zA-Z0-9]*|*[!a-zA-Z0-9.-]*) exit 1;; esac
case "${PGPORT:-}" in ''|*[!0-9]*) exit 1;; esac
[ "$PGPORT" -ge 1 ] && [ "$PGPORT" -le 65535 ] || exit 1
[ "$PGPASSFILE" = /run/pgpass ] && [ "$PGSSLROOTCERT" = /run/db-tls/ca.crt ] || exit 1
: "${SOURCE_DATABASE_HOST:?Independent active-staging source identity required}"
: "${SOURCE_DATABASE_NAME:?Independent active-staging source identity required}"
# Require a different host AND database name. DNS aliases are not identity proof;
# independent network/credential isolation is still mandatory.
case "$SOURCE_DATABASE_HOST" in ''|[!a-zA-Z0-9]*|*[!a-zA-Z0-9.-]*) exit 1;; esac
case "$SOURCE_DATABASE_NAME" in ''|[!a-zA-Z_]*|*[!a-zA-Z0-9_]*) exit 1;; esac
# DNS names are case-insensitive; a final dot is not a separate host.
source_host=$(printf '%s' "$SOURCE_DATABASE_HOST" | tr '[:upper:]' '[:lower:]')
target_host=$(printf '%s' "$PGHOST" | tr '[:upper:]' '[:lower:]')
[ "${target_host%.}" != "${source_host%.}" ] || exit 1
[ "$PGDATABASE" != "$SOURCE_DATABASE_NAME" ] || exit 1
: "${SOURCE_RUNTIME_ROLE:?}" "${SOURCE_MIGRATION_ROLE:?}" "${SOURCE_BACKUP_ROLE:?}"
for role in "$SOURCE_RUNTIME_ROLE" "$SOURCE_MIGRATION_ROLE" "$SOURCE_BACKUP_ROLE"; do
  case "$role" in ''|[!a-zA-Z_]*|*[!a-zA-Z0-9_]*) exit 1;; esac
  [ "$PGUSER" != "$role" ] || exit 1
done
[ "$PGHOST" = restore-target ] && [ "$PGPORT" = 5432 ] || exit 1
[ -r "$PGPASSFILE" ] && [ -r "$PGSSLROOTCERT" ] || exit 1
# Independent DBA attestations, not values supplied by the contacted server itself.
expected_system=$(cat /run/restore-system-id)
source_system=$(cat /run/source-system-id)
for system in "$expected_system" "$source_system"; do
  case "$system" in ''|*[!0-9]*) exit 1;; esac
  [ "${#system}" -ge 16 ] && [ "${#system}" -le 20 ] || exit 1
done
[ "$expected_system" != "$source_system" ] || exit 1
# Basename only; checksum content is independently verified by approved operator.
case "$BACKUP_FILENAME" in ''|*[!a-zA-Z0-9_.-]*|.*) exit 1;; esac
for tool in psql pg_restore age sha256sum; do command -v "$tool" >/dev/null; done
work=$(mktemp -d /tmp/dukaan-restore.XXXXXX)
trap 'rm -rf "$work"' EXIT
trap 'exit 1' HUP INT TERM
fail() { printf '%s\n' 'Restore refused/failed. No success claimed; investigate privately without publishing raw diagnostics.' >&2; exit 1; }
actual=$(psql --no-password -X -q -A -t -v ON_ERROR_STOP=1 -c 'select current_database()' 2>"$work/error") || fail
[ "$actual" = "$EXPECTED_DATABASE" ] || fail
system=$(psql --no-password -X -q -A -t -v ON_ERROR_STOP=1 -c 'select system_identifier::text from pg_control_system()' 2>"$work/error") || fail
[ "$system" = "$expected_system" ] && [ "$system" != "$source_system" ] || fail
# Dedicated offline DB: server-enforced one-client connection limit; no competing
# non-superuser CONNECT grants, no elevated restore identity, and actual TLS.
safe=$(psql --no-password -X -q -A -t -v ON_ERROR_STOP=1 -c "select (not pg_is_in_recovery() and (select ssl from pg_stat_ssl where pid=pg_backend_pid()) and (select datconnlimit=1 and datdba=(select oid from pg_roles where rolname=session_user) from pg_database where datname=current_database()) and not exists (select 1 from pg_roles where rolname=session_user and (rolsuper or rolcreaterole or rolcreatedb or rolreplication or rolbypassrls)) and not exists (select 1 from pg_roles where rolcanlogin and not rolsuper and rolname<>session_user and has_database_privilege(oid,current_database(),'CONNECT')))::int" 2>"$work/error") || fail
[ "$safe" = 1 ] || fail
# Refuse any application relation/non-default schema. Existing public schema is
# allowed only if empty; restored dump must use the non-public application schema.
empty=$(psql --no-password -X -q -A -t -v ON_ERROR_STOP=1 -c "select (not exists (select 1 from pg_namespace where nspname not in ('public','information_schema') and left(nspname,3) <> 'pg_') and not exists (select 1 from pg_class c join pg_namespace n on n.oid=c.relnamespace where n.nspname='public') and not exists (select 1 from pg_proc p join pg_namespace n on n.oid=p.pronamespace where n.nspname='public') and not exists (select 1 from pg_type t join pg_namespace n on n.oid=t.typnamespace where n.nspname='public'))::int" 2>"$work/error") || fail
[ "$empty" = 1 ] || fail
# Check only the selected basename, not arbitrary paths listed in an untrusted
# checksum file. Custodian must authenticate the backup/checksum source separately.
# Freeze input before verification/decryption. A read-only container bind does not
# prevent the host/custodian from replacing the file between those two reads.
cp "/backups/$BACKUP_FILENAME" "$work/input.age" 2>"$work/error" || fail
expected=$(awk 'NR==1 {print $1}' "/backups/$BACKUP_FILENAME.sha256") || fail
case "$expected" in *[!a-fA-F0-9]*|'') fail;; esac
[ "${#expected}" -eq 64 ] || fail
actual=$(sha256sum "$work/input.age") || fail
[ "${actual%% *}" = "$expected" ] || fail
age --decrypt --identity /run/age-identity --output "$work/database.dump" \
  "$work/input.age" 2>"$work/error" || fail
pg_restore --list "$work/database.dump" >"$work/toc" 2>"$work/error" || fail
# Needs pre-created restore login with CREATE on this disposable database, not
# production credentials. No privileges/owners from source are applied blindly.
pg_restore --no-password --dbname="$PGDATABASE" --single-transaction --exit-on-error --no-owner \
  --no-privileges "$work/database.dump" 2>"$work/error" || fail
printf '%s\n' 'Restore transaction completed on approved isolated target; row/checksum/role/application acceptance still required.'
