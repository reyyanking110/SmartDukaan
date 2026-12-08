#!/bin/sh
# Read-only identity guard BEFORE postgres can checkpoint/recover the mounted data.
# No source mount is needed. Never initdb, accept extra argv or run pg_resetwal.
set -eu
export LC_ALL=C
refuse() { printf '%s\n' 'Restore target startup refused: independent cluster identity required.' >&2; exit 1; }
expected=$(cat /run/restore-system-id) || refuse
source=$(cat /run/source-system-id) || refuse
for system in "$expected" "$source"; do
  case "$system" in ''|*[!0-9]*) refuse;; esac
  [ "${#system}" -ge 16 ] && [ "${#system}" -le 20 ] || refuse
done
[ "$expected" != "$source" ] || refuse
# pg_controldata reads the existing cluster without starting a server or writing it.
control=$(pg_controldata -D /var/lib/postgresql/data 2>/dev/null) || refuse
actual=$(printf '%s\n' "$control" | awk -F: '/^Database system identifier:/ {gsub(/[[:space:]]/, "", $2); print $2}') || refuse
[ "$actual" = "$expected" ] && [ "$actual" != "$source" ] || refuse
exec postgres -D /var/lib/postgresql/data -c config_file=/etc/postgresql/postgresql.conf
