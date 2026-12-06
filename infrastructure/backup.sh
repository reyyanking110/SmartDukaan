#!/bin/sh
# Set PGHOST/PGPORT/PGDATABASE/PGUSER/PGPASSWORD via a secret manager.
set -eu
umask 077
: "${PGHOST:?PGHOST is required}"
: "${PGDATABASE:?PGDATABASE is required}"
: "${PGUSER:?PGUSER is required}"
: "${BACKUP_AGE_RECIPIENT:?Supply the approved age public recipient}"
: "${BACKUP_DIRECTORY:=/backups}"
command -v pg_dump >/dev/null
command -v age >/dev/null
mkdir -p "$BACKUP_DIRECTORY"
tmp=$(mktemp)
output="$BACKUP_DIRECTORY/smart-dukaan-$(date -u +%Y%m%dT%H%M%SZ).dump.age"
trap 'rm -f "$tmp"' EXIT HUP INT TERM
pg_dump --format=custom --no-owner --file="$tmp"
# Rename only after encryption succeeds; incomplete files never look like backups.
age --recipient "$BACKUP_AGE_RECIPIENT" --output="$output.partial" "$tmp"
mv "$output.partial" "$output"
sha256sum "$output" > "$output.sha256"
printf 'Encrypted backup created: %s\n' "$output"
