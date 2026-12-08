#!/usr/bin/env python3
"""Control-flow simulation only: ALL DB/age/checksum commands are local fakes.

Copied scripts have fixed mount/temp paths rewritten into TemporaryDirectory.
No credential/key generation, network, real encryption, dump or restore occurs.
"""
import hashlib
import json
import os
from pathlib import Path
import subprocess
import sys
import tempfile
import unittest

ROOT = Path(__file__).resolve().parent
MOCK = r'''
import hashlib, json, os, pathlib, sys
name = pathlib.Path(sys.argv[0]).name
args = sys.argv[1:]
with open(os.environ['CALLS'], 'a') as log:
    log.write(json.dumps({'tool': name, 'args': args,
        'gss': os.environ.get('PGGSSENCMODE'),
        'overrides': any(k in os.environ for k in
                        ('PGSERVICE','PGSERVICEFILE','PGHOSTADDR','PGOPTIONS','PGPASSWORD'))}) + '\n')
failure = os.environ.get('FAILURE', '')
if name == 'psql':
    if failure == 'connect':
        print('PRIVATE_DIAGNOSTIC_SENTINEL', file=sys.stderr); sys.exit(1)
    if 'system_identifier::text' in args[-1]:
        print('7000000000000000002' if failure == 'system_id' else '7000000000000000001')
    elif 'datconnlimit=1' in args[-1]:
        print('0' if failure == 'unsafe_target' else '1')
    elif 'current_database()' in args[-1]:
        print('wrong_database' if failure == 'database' else os.environ['PGDATABASE'])
    else:
        print('0' if failure == 'nonempty' else '1')
elif name == 'pg_dump':
    path = next(a.split('=',1)[1] for a in args if a.startswith('--file='))
    pathlib.Path(path).write_bytes(b'MOCK DUMP NOT REAL DATABASE DATA')
    if failure == 'dump':
        print('PRIVATE_DIAGNOSTIC_SENTINEL', file=sys.stderr); sys.exit(1)
elif name == 'sha256sum':
    if failure == 'checksum_tool': sys.exit(1)
    path = pathlib.Path(args[0])
    print(hashlib.sha256(path.read_bytes()).hexdigest() + '  ' + str(path))
    if failure == 'replace_source':
        pathlib.Path(os.environ['SOURCE_FILE']).write_bytes(b'REPLACED AFTER CHECKSUM')
elif name == 'age':
    if failure == 'age':
        print('PRIVATE_DIAGNOSTIC_SENTINEL', file=sys.stderr); sys.exit(1)
    if '--decrypt' in args:
        # Confirms decryption uses precisely the verified private snapshot.
        assert pathlib.Path(args[-1]).read_bytes() == b'MOCK CIPHERTEXT NOT AGE'
        path = args[args.index('--output')+1]
        pathlib.Path(path).write_bytes(b'MOCK DUMP NOT REAL DATABASE DATA')
    else:
        sys.stdout.buffer.write(b'MOCK CIPHERTEXT NOT AGE')
elif name == 'pg_restore':
    if '--list' in args:
        if failure == 'archive': sys.exit(1)
        print('; mock archive listing')
    elif failure == 'restore':
        print('PRIVATE_DIAGNOSTIC_SENTINEL', file=sys.stderr); sys.exit(1)
'''


class OperationFlowTests(unittest.TestCase):
    def setUp(self):
        self.tmp = tempfile.TemporaryDirectory()
        self.addCleanup(self.tmp.cleanup)
        self.root = Path(self.tmp.name)
        self.tools = self.root / 'tools'
        self.tools.mkdir()
        for tool in ('psql', 'pg_dump', 'pg_restore', 'age', 'sha256sum'):
            path = self.tools / tool
            path.write_text(f'#!{sys.executable}\n' + MOCK)
            path.chmod(0o700)
        for directory in ('backups', 'work', 'run/db-tls'):
            (self.root / directory).mkdir(parents=True)
        for file in ('run/pgpass', 'run/db-tls/ca.crt', 'run/age-identity'):
            (self.root / file).write_text('NONSECRET TEST FILE; NEVER USED BY REAL CLIENTS')
        (self.root / 'run/restore-system-id').write_text('7000000000000000001')
        (self.root / 'run/source-system-id').write_text('7000000000000000002')
        self.calls = self.root / 'calls.jsonl'
        self.source = self.root / 'backups/fixture.dump.age'
        self.source.write_bytes(b'MOCK CIPHERTEXT NOT AGE')
        digest = hashlib.sha256(self.source.read_bytes()).hexdigest()
        self.source.with_suffix('.age.sha256').write_text(digest + '  fixture.dump.age\n')
        self.env = dict(PATH=f'{self.tools}:/usr/bin:/bin', CALLS=str(self.calls),
                        SOURCE_FILE=str(self.source), PGHOST='restore-target', PGPORT='5432',
                        PGDATABASE='restore_fixture', EXPECTED_DATABASE='restore_fixture', PGUSER='fixture_role',
                        PGPASSFILE=str(self.root / 'run/pgpass'), PGSSLMODE='verify-full',
                        PGSSLROOTCERT=str(self.root / 'run/db-tls/ca.crt'),
                        SOURCE_DATABASE_HOST='source.invalid', SOURCE_DATABASE_NAME='source_fixture',
                        SOURCE_RUNTIME_ROLE='source_runtime', SOURCE_MIGRATION_ROLE='source_migrator',
                        SOURCE_BACKUP_ROLE='source_backup',
                        BACKUP_FILENAME=self.source.name, APPLICATION_SCHEMA='fixture',
                        BACKUP_AGE_RECIPIENT='unused-no-key-no-encryption')

    def run_script(self, name, failure='', **changes):
        # Test-only path rewrites; production scripts keep fixed mount paths.
        script = (ROOT / name).read_text()
        for prefix in ('/run/', '/backups/', '/tmp/dukaan-'):
            destination = str(self.root / ('work/dukaan-' if prefix == '/tmp/dukaan-' else prefix[1:]))
            if prefix != '/tmp/dukaan-': destination += '/'
            script = script.replace(prefix, destination)
        script = script.replace('cd /backups ', f'cd {self.root / "backups"} ')
        path = self.root / name
        path.write_text(script)
        if self.calls.exists(): self.calls.unlink()
        approval = 'staging-backup' if name == 'backup.sh' else 'isolated-staging-restore'
        result = subprocess.run(['sh', str(path)], text=True, capture_output=True, timeout=10,
                                env=dict(self.env, OPERATIONS_APPROVAL=approval, FAILURE=failure, **changes))
        calls = [json.loads(line) for line in self.calls.read_text().splitlines()] if self.calls.exists() else []
        self.assertNotIn('PRIVATE_DIAGNOSTIC_SENTINEL', result.stdout + result.stderr)
        self.assertFalse(list((self.root / 'work').iterdir()), 'Private work files not cleaned')
        return result, calls

    @staticmethod
    def writes(calls):
        return [c for c in calls if c['tool'] == 'pg_restore' and '--list' not in c['args']]

    def test_restore_failures_never_reach_write(self):
        for failure in ('connect', 'database', 'nonempty', 'system_id', 'unsafe_target', 'checksum_tool', 'age', 'archive'):
            with self.subTest(failure=failure):
                result, calls = self.run_script('restore.sh', failure)
                self.assertNotEqual(result.returncode, 0)
                self.assertFalse(self.writes(calls))
                self.assertNotIn('completed', result.stdout)

    def test_identical_cluster_attestations_refused(self):
        (self.root / 'run/restore-system-id').write_text('7000000000000000002')
        result, calls = self.run_script('restore.sh')
        self.assertNotEqual(result.returncode, 0)
        self.assertFalse(calls)

    def test_connection_and_filename_guards_with_readable_mounts(self):
        cases = [dict(PGSSLMODE='require'), dict(PGSSLMODE='disable'),
                 dict(PGDATABASE='dbname=x sslmode=disable', EXPECTED_DATABASE='dbname=x sslmode=disable'),
                 dict(PGDATABASE='postgresql://host/db', EXPECTED_DATABASE='postgresql://host/db'),
                 dict(PGHOST='/tmp'), dict(PGHOST='a.invalid,b.invalid'), dict(PGPORT='0'),
                 dict(PGHOST='source.invalid'), dict(PGDATABASE='source_fixture', EXPECTED_DATABASE='source_fixture'),
                 dict(BACKUP_FILENAME='../escape.age'), dict(PGUSER='source_runtime'), dict(PGUSER='source_migrator'), dict(PGUSER='source_backup')]
        for changes in cases:
            with self.subTest(changes=changes):
                result, calls = self.run_script('restore.sh', **changes)
                self.assertNotEqual(result.returncode, 0)
                self.assertFalse(calls)
        for mode in ('require', 'disable'):
            result, calls = self.run_script('backup.sh', PGSSLMODE=mode)
            self.assertNotEqual(result.returncode, 0)
            self.assertFalse(calls)

    def test_corruption_refused_before_decryption(self):
        self.source.write_bytes(b'CORRUPTED')
        result, calls = self.run_script('restore.sh')
        self.assertNotEqual(result.returncode, 0)
        self.assertFalse(any(c['tool'] == 'age' for c in calls))
        self.assertFalse(self.writes(calls))

    def test_restore_error_not_claimed_success(self):
        result, calls = self.run_script('restore.sh', 'restore')
        self.assertNotEqual(result.returncode, 0)
        self.assertEqual(len(self.writes(calls)), 1)
        self.assertNotIn('completed', result.stdout)
        args = self.writes(calls)[0]['args']
        for flag in ('--single-transaction', '--exit-on-error', '--no-owner', '--no-privileges', '--no-password'):
            self.assertIn(flag, args)
        self.assertNotIn('--clean', args)

    def test_source_replacement_does_not_change_verified_input(self):
        result, calls = self.run_script('restore.sh', 'replace_source')
        self.assertEqual(result.returncode, 0, result.stderr)
        self.assertEqual(len(self.writes(calls)), 1)
        self.assertEqual(self.source.read_bytes(), b'REPLACED AFTER CHECKSUM')

    def test_libpq_overrides_removed_and_gss_disabled(self):
        result, calls = self.run_script('restore.sh', PGGSSENCMODE='require', PGSERVICE='untrusted',
                                        PGSERVICEFILE='unused', PGHOSTADDR='unused', PGOPTIONS='unused',
                                        PGPASSWORD='NONSECRET_TEST_SENTINEL')
        self.assertEqual(result.returncode, 0, result.stderr)
        self.assertTrue(calls)
        self.assertTrue(all(c['gss'] == 'disable' and not c['overrides'] for c in calls))
        self.assertNotIn('NONSECRET_TEST_SENTINEL', result.stdout + result.stderr)

    def test_source_identity_normalization_and_placeholders(self):
        for changes in ({'SOURCE_DATABASE_HOST': 'RESTORE-TARGET.'},
                        {'SOURCE_DATABASE_HOST': '<UNRESOLVED>'},
                        {'SOURCE_DATABASE_NAME': '<UNRESOLVED>'}):
            with self.subTest(changes=changes):
                result, calls = self.run_script('restore.sh', **changes)
                self.assertNotEqual(result.returncode, 0)
                self.assertFalse(calls)

    def test_backup_dump_and_age_failure_cleanup(self):
        for failure in ('connect', 'database', 'dump', 'age'):
            with self.subTest(failure=failure):
                result, calls = self.run_script('backup.sh', failure)
                self.assertNotEqual(result.returncode, 0)
                self.assertFalse(list((self.root / 'backups').glob('dukaan-*')))
                self.assertNotIn('created', result.stdout)

    def test_mock_backup_checksum_and_modes(self):
        result, calls = self.run_script('backup.sh', PGGSSENCMODE='prefer', PGSERVICE='untrusted')
        self.assertEqual(result.returncode, 0, result.stderr)
        self.assertTrue(all(c['gss'] == 'disable' and not c['overrides'] for c in calls))
        outputs = list((self.root / 'backups').glob('dukaan-*.dump.age'))
        self.assertEqual(len(outputs), 1)
        self.assertEqual(outputs[0].read_bytes(), b'MOCK CIPHERTEXT NOT AGE')
        checksum = Path(str(outputs[0]) + '.sha256')
        self.assertEqual(checksum.read_text().split()[0], hashlib.sha256(outputs[0].read_bytes()).hexdigest())
        self.assertEqual(outputs[0].stat().st_mode & 0o777, 0o600)
        self.assertEqual(checksum.stat().st_mode & 0o777, 0o600)


if __name__ == '__main__':
    unittest.main()
