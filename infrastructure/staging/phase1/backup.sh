#!/bin/sh
# Operator-only. Never scheduled until approval. No passwords on argv or stdout.
set -eu
umask 077
# libpq service files/connection strings may override PGSSLMODE from the env.
# Refuse alternate routing/options; this job accepts only discrete connection data.
unset PGSERVICE PGSERVICEFILE PGHOSTADDR PGOPTIONS PGPASSWORD
export PGCONNECT_TIMEOUT=10
# libpq can prefer GSS encryption over SSL even when sslmode=verify-full.
# These jobs specifically require certificate-verified TLS, not GSS fallback.
export PGGSSENCMODE=disable
: "${OPERATIONS_APPROVAL:?Set only in approved private backup job}"
[ "$OPERATIONS_APPROVAL" = staging-backup ] || exit 1
: "${PGHOST:?}" "${PGDATABASE:?}" "${PGUSER:?}" "${PGPASSFILE:?}"
: "${PGSSLROOTCERT:?}" "${EXPECTED_DATABASE:?}" "${APPLICATION_SCHEMA:?}"
: "${BACKUP_AGE_RECIPIENT:?Externally supplied public age recipient required}"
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
[ -r "$PGPASSFILE" ] && [ -r "$PGSSLROOTCERT" ] || exit 1
case "$APPLICATION_SCHEMA" in ''|public|pg_*|*[!a-zA-Z0-9_]*) exit 1;; esac
for tool in psql pg_dump age sha256sum; do command -v "$tool" >/dev/null; done
work=$(mktemp -d /tmp/dukaan-backup.XXXXXX)
partial=""
cleanup() { rm -rf "$work"; [ -z "$partial" ] || rm -f "$partial"; }
trap cleanup EXIT
trap 'exit 1' HUP INT TERM
fail() { printf '%s\n' 'Backup failed; no completed evidence claimed. Inspect privately, never upload raw diagnostics.' >&2; exit 1; }
actual=$(psql --no-password -X -q -A -t -v ON_ERROR_STOP=1 -c 'select current_database()' 2>"$work/error") || fail
[ "$actual" = "$EXPECTED_DATABASE" ] || fail
# Dump only approved application schema, including Flyway history and all financial
# records. Roles/grants are separate reviewed DBA artifacts, no password export.
pg_dump --no-password --format=custom --no-owner --no-privileges --schema="$APPLICATION_SCHEMA" \
  --file="$work/database.dump" 2>"$work/error" || fail
partial=$(mktemp /backups/dukaan-XXXXXXXX.dump.age.partial) || fail
age --recipient "$BACKUP_AGE_RECIPIENT" "$work/database.dump" >"$partial" 2>"$work/error" || fail
output=${partial%.partial}
mv "$partial" "$output" || fail
partial=""
(cd /backups && sha256sum "$(basename "$output")" > "$(basename "$output").sha256") || fail
printf '%s\n' 'Encrypted application backup and checksum created. Off-host copy/restore verification still required.'
