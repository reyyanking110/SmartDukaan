#!/usr/bin/env python3
"""Offline literal Compose interpolation-file isolation preflight; never print values."""
import argparse
import ipaddress
import os
from pathlib import Path
import re


def assignments(path):
    values = {}
    for line in Path(path).read_text().splitlines():
        if not line.strip() or line.lstrip().startswith('#'):
            continue
        key, sep, value = line.partition('=')
        if not sep or not re.fullmatch(r'[A-Z_]+', key) or key in values:
            raise ValueError('literal unique assignments required')
        values[key] = value
    return values


def validate(values):
    for key in ('STAGING_PROJECT', 'RESTORE_PROJECT'):
        if not re.fullmatch(r'[a-z0-9][a-z0-9_-]{1,62}', values[key]):
            raise ValueError('isolated project names required')
    if values['STAGING_PROJECT'] == values['RESTORE_PROJECT']:
        raise ValueError('distinct projects required')
    pairs = [('PGDATA_DIRECTORY', 'RESTORE_PGDATA_DIRECTORY'),
             ('DB_TLS_DIRECTORY', 'RESTORE_TLS_DIRECTORY'),
             ('PRIVATE_CONFIG_DIRECTORY', 'RESTORE_CONFIG_DIRECTORY'),
             ('BACKUP_PGPASS_FILE', 'RESTORE_PGPASS_FILE'),
             ('DB_CA_FILE', 'RESTORE_CA_FILE'),
             ('SOURCE_SYSTEM_ID_FILE', 'RESTORE_SYSTEM_ID_FILE')]
    for left, right in pairs:
        paths = []
        for key in (left, right):
            raw = values[key]
            if not raw.startswith('/') or any(c in raw for c in '<>$\n'):
                raise ValueError('private absolute literal paths required')
            path = Path(raw).resolve(strict=True)
            paths.append(path)
        a, b = paths
        if a == b or a in b.parents or b in a.parents or os.path.samefile(a, b):
            raise ValueError('source and restore mounts must be distinct and nonnested')
    source = ipaddress.ip_network(values['DATABASE_NETWORK_CIDR'], strict=True)
    target = ipaddress.ip_network(values['RESTORE_NETWORK_CIDR'], strict=True)
    if source.version != 4 or target.version != 4 or not source.is_private or not target.is_private or source.overlaps(target):
        raise ValueError('nonoverlapping private IPv4 networks required')
    # Source/target identity evidence must have come from distinct independent DBA review.
    source_id = Path(values['SOURCE_SYSTEM_ID_FILE']).read_text().strip()
    target_id = Path(values['RESTORE_SYSTEM_ID_FILE']).read_text().strip()
    if not all(re.fullmatch(r'[0-9]{16,20}', value) for value in (source_id, target_id)) or source_id == target_id:
        raise ValueError('distinct independently attested cluster identities required')


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('env', help='private literal Compose interpolation file; no shell evaluation')
    args = parser.parse_args()
    try:
        validate(assignments(args.env))
    except (OSError, ValueError, KeyError):
        print('FAIL: isolation preflight refused; check private projects, mounts, networks and DBA attestations')
        return 1
    print('PASS: local isolation inputs only; native network/credential/TLS/identity validation still mandatory')
    return 0


if __name__ == '__main__':
    raise SystemExit(main())
