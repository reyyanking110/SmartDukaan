#!/usr/bin/env python3
"""Offline recovery-evidence policy. No secrets, network, deletion or scheduling.
Input is a privately authenticated operator inventory, NOT self-authenticating proof.
"""
import argparse
from datetime import datetime, timezone, timedelta
import json
import re


def utc(value):
    if not isinstance(value, str):
        raise ValueError('timestamp string required')
    when = datetime.fromisoformat(value.replace('Z', '+00:00'))
    if when.tzinfo is None:
        raise ValueError('timezone required')
    return when.astimezone(timezone.utc)


def check(inventory, now):
    reasons = []
    # JSON booleans are ints in Python and NaN makes ordered comparisons false.
    # Reject both instead of allowing malformed evidence to look healthy.
    for key in ('free_bytes', 'minimum_free_bytes'):
        if type(inventory[key]) is not int or inventory[key] < 0:
            raise ValueError('integer capacity evidence required')
    duration = inventory['restore_drill']['duration_seconds']
    if type(duration) is not int:
        raise ValueError('integer drill duration required')
    backups = inventory['backups']
    if not isinstance(backups, list):
        raise ValueError('backup evidence array required')
    verified = []
    for item in backups:
        created = utc(item['completed_at'])
        recovery_point = utc(item['recovery_point_at'])
        copied = utc(item['offhost_verified_at'])
        locked = utc(item['immutable_until'])
        if not re.fullmatch(r'[a-f0-9]{64}', item['sha256']) or type(item['bytes']) is not int or item['bytes'] <= 0:
            reasons.append('invalid-artifact-evidence'); continue
        if recovery_point > created or created > copied or copied > now or created > now or item['job_success'] is not True:
            reasons.append('invalid-job-evidence'); continue
        if locked < created + timedelta(days=14):
            reasons.append('insufficient-immutable-retention'); continue
        verified.append(recovery_point)
    if not verified or now - max(verified) > timedelta(minutes=90):
        reasons.append('backup-or-offhost-copy-stale')
    drill = utc(inventory['restore_drill']['completed_at'])
    if drill > now or now - drill > timedelta(days=30):
        reasons.append('restore-drill-stale')
    result = inventory['restore_drill']
    if (result['success'] is not True or result['financial_checks_passed'] is not True or
        result['roles_checked'] is not True or not 0 < result['duration_seconds'] <= 14400):
        reasons.append('recovery-acceptance-failed')
    if inventory['free_bytes'] < inventory['minimum_free_bytes'] or inventory['minimum_free_bytes'] <= 0:
        reasons.append('backup-capacity-low')
    return sorted(set(reasons))


def load_inventory(stream):
    def unique(pairs):
        result = {}
        for key, value in pairs:
            if key in result:
                raise ValueError('duplicate evidence field')
            result[key] = value
        return result
    def invalid_constant(value):
        raise ValueError('nonfinite evidence number')
    return json.load(stream, object_pairs_hook=unique, parse_constant=invalid_constant)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('inventory', help='private independently authenticated JSON evidence')
    args = parser.parse_args()
    try:
        with open(args.inventory) as stream:
            reasons = check(load_inventory(stream), datetime.now(timezone.utc))
    except (OSError, ValueError, TypeError, KeyError):
        reasons = ['invalid-or-missing-evidence']
    # Output reason codes only: no filenames, locations, tokens, identities or data.
    print(json.dumps({'ok': not reasons, 'alerts': reasons}))
    return int(bool(reasons))


if __name__ == '__main__':
    raise SystemExit(main())
