"""Adversarial local tests: startup tools are fakes, no PG server/crypto/network."""
import copy
from datetime import datetime, timezone
import io
import json
import os
from pathlib import Path
import subprocess
import tempfile
import unittest
import yaml

from recovery_check import check, load_inventory
import test_high_controls

ROOT = Path(__file__).resolve().parent


class AdversarialTests(unittest.TestCase):
    def test_target_mount_identity_checked_before_server_start(self):
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            for name in ('source-system-id', 'restore-system-id'):
                (root / name).write_text('7000000000000000002' if name.startswith('source') else '7000000000000000001')
            (root / 'pg_controldata').write_text('''#!/bin/sh
printf 'Database system identifier: %s\n' "$MOCK_SYSTEM"
exit "${MOCK_CONTROL_EXIT:-0}"
''')
            (root / 'postgres').write_text('#!/bin/sh\nprintf called > "$START_MARKER"\n')
            for name in ('pg_controldata', 'postgres'):
                (root / name).chmod(0o700)
            source = (ROOT / 'restore-target-entrypoint.sh').read_text().replace('/run/', str(root) + '/')
            script = root / 'guard.sh'; script.write_text(source)
            marker = root / 'server-called'
            env = dict(PATH=f'{root}:/usr/bin:/bin', START_MARKER=str(marker))
            for actual, status in [('7000000000000000002', '0'), ('7000000000000000099', '0'),
                                   ('', '0'), ('7000000000000000001', '1')]:
                with self.subTest(actual=actual, status=status):
                    result = subprocess.run(['sh', str(script)], env=dict(env, MOCK_SYSTEM=actual, MOCK_CONTROL_EXIT=status), capture_output=True)
                    self.assertNotEqual(result.returncode, 0)
                    self.assertFalse(marker.exists(), 'Server startup boundary reached on unsafe mount')
            result = subprocess.run(['sh', str(script)], env=dict(env, MOCK_SYSTEM='7000000000000000001'), capture_output=True)
            self.assertEqual(result.returncode, 0)
            self.assertTrue(marker.exists(), 'Successful fake baseline must reach fake server')

    def test_recovery_nonfinite_booleans_and_duplicate_keys_refused(self):
        for raw in ('{"free_bytes":NaN}', '{"free_bytes":Infinity}', '{"ok":true,"ok":false}'):
            with self.assertRaises(ValueError):
                load_inventory(io.StringIO(raw))
        now = datetime(2026, 12, 6, 12, tzinfo=timezone.utc)
        inventory = test_high_controls.HighControlTests().inventory()
        for key in ('free_bytes', 'minimum_free_bytes'):
            for bad in (float('nan'), float('inf'), True, '10000'):
                modified = copy.deepcopy(inventory); modified[key] = bad
                with self.subTest(key=key, bad=bad), self.assertRaises(ValueError):
                    check(modified, now)
        for bad in (True, float('nan'), 1.2):
            modified = copy.deepcopy(inventory); modified['restore_drill']['duration_seconds'] = bad
            with self.assertRaises(ValueError):
                check(modified, now)

    def test_claim_converter_runs_before_library_defaults(self):
        source = (ROOT.parents[2] / 'backend/src/main/java/com/smartdukaan/pos/OidcAdminFilter.java').read_text()
        self.assertIn('jwt.setClaimSetConverter(OidcAdminFilter::strictClaims)', source)
        method = source.split('static Map<String, Object> strictClaims')[1].split('static boolean matches')[0]
        self.assertLess(method.index('claims.containsKey'), method.index('MappedJwtClaimSetConverter.withDefaults'))

    def test_guard_is_wired_and_readonly_identity_files_are_mounted(self):
        target = yaml.safe_load((ROOT / 'compose.restore.yaml').read_text())['services']['restore-target']
        self.assertEqual(target['entrypoint'], ['/bin/sh', '/opt/operations/restore-target-entrypoint.sh'])
        mounts = {m['target']: m for m in target['volumes']}
        for path in ('/run/source-system-id', '/run/restore-system-id', '/opt/operations'):
            self.assertIs(mounts[path]['read_only'], True)
            self.assertIs(mounts[path]['bind']['create_host_path'], False)

    def test_no_image_marked_registry_or_provenance_verified(self):
        record = json.loads((ROOT / 'image-candidates.json').read_text())
        self.assertIs(record['deployment_approved'], False)
        for item in record['images'].values():
            self.assertIs(item['registry_verified'], False)
            self.assertIs(item['provenance_verified'], False)
            self.assertTrue(item['status'].startswith('blocked-'))

    def test_ci_cannot_accidentally_execute_database_test(self):
        workflow = yaml.safe_load((ROOT.parents[2] / '.github/workflows/staging-adversarial-static.yml').read_text())
        steps = workflow['jobs']['compile-and-unit-test']['steps']
        commands = [step['run'] for step in steps if 'run' in step]
        junit = next(command for command in commands if '-Dtest=' in command)
        self.assertNotIn('PlatformIntegrationTest', junit)
        self.assertIn('-Dsurefire.failIfNoSpecifiedTests=true', junit)
        self.assertIn('OidcAdminPolicyTest', junit)
        self.assertFalse(any('mvn verify' in command for command in commands))


if __name__ == '__main__':
    unittest.main()
