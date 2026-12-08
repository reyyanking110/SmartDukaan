"""Offline control/policy regression tests. No Java runtime, keys, DB or network."""
import copy
from datetime import datetime, timezone
import json
from pathlib import Path
import tempfile
import unittest
import yaml

from deployment_preflight import validate
from recovery_check import check

ROOT = Path(__file__).resolve().parent
REPO = ROOT.parents[2]


class HighControlTests(unittest.TestCase):
    def test_restore_network_owned_internal_and_unpublished(self):
        compose = yaml.safe_load((ROOT / 'compose.restore.yaml').read_text())
        self.assertEqual(set(compose['services']), {'restore', 'restore-target'})
        self.assertIs(compose['networks']['restore']['internal'], True)
        self.assertNotIn('external', compose['networks']['restore'])
        self.assertNotIn('name', compose['networks']['restore'])
        for service in compose['services'].values():
            self.assertNotIn('ports', service)
            self.assertEqual(service['networks'], ['restore'])
            self.assertNotIn('network_mode', service)
        self.assertNotIn('depends_on', compose['services']['restore'])

    def test_oidc_verified_token_wiring_not_plain_identity(self):
        nginx = (ROOT / 'nginx.conf.template').read_text()
        for location in ('location = /api/v1/admin {', 'location /api/v1/admin/ {'):
            block = nginx.split(location)[1].split('}')[0]
            self.assertIn('auth_request_set $verified_id_token $upstream_http_authorization;', block)
        self.assertIn('proxy_set_header Authorization "";', nginx.split('location = /_mfa_check')[1].split('}')[0])
        proxy = (ROOT / 'api-proxy.conf').read_text()
        self.assertIn('proxy_set_header X-SD-OIDC $verified_id_token;', proxy)
        self.assertIn('proxy_set_header Authorization "";', proxy)
        source = (REPO / 'backend/src/main/java/com/smartdukaan/pos/OidcAdminFilter.java').read_text()
        for required in ('decoder.decode(', 'subjects.get(jwt.getSubject())', 'actor.id()',
                         'signatureAlgorithm(SignatureAlgorithm.RS256)', 'minusSeconds(300)',
                         'requiredAmr', 'headers.size() != 1', '@Profile("staging")'):
            self.assertIn(required, source)
        auth = (REPO / 'backend/src/main/java/com/smartdukaan/pos/Auth.java').read_text()
        self.assertLess(auth.index('http.addFilterBefore(filter,'), auth.index('http.addFilterAfter(f,'))

    def test_local_mount_and_attestation_preflight(self):
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            values = dict(STAGING_PROJECT='source-fixture', RESTORE_PROJECT='restore-fixture',
                          DATABASE_NETWORK_CIDR='172.25.0.0/24', RESTORE_NETWORK_CIDR='172.26.0.0/24')
            keys = ('PGDATA_DIRECTORY', 'RESTORE_PGDATA_DIRECTORY', 'DB_TLS_DIRECTORY', 'RESTORE_TLS_DIRECTORY',
                    'PRIVATE_CONFIG_DIRECTORY', 'RESTORE_CONFIG_DIRECTORY', 'BACKUP_PGPASS_FILE',
                    'RESTORE_PGPASS_FILE', 'DB_CA_FILE', 'RESTORE_CA_FILE', 'SOURCE_SYSTEM_ID_FILE', 'RESTORE_SYSTEM_ID_FILE')
            for i, key in enumerate(keys):
                path = root / key
                path.write_text(str(7000000000000000000 + i))
                values[key] = str(path)
            validate(values)
            for key, bad in [('RESTORE_PROJECT', 'source-fixture'),
                             ('RESTORE_PGDATA_DIRECTORY', values['PGDATA_DIRECTORY']),
                             ('RESTORE_NETWORK_CIDR', '172.25.0.0/24'),
                             ('RESTORE_SYSTEM_ID_FILE', values['SOURCE_SYSTEM_ID_FILE'])]:
                with self.subTest(key=key), self.assertRaises(ValueError):
                    validate(dict(values, **{key: bad}))
            symlink = root / 'alias'
            symlink.symlink_to(root / 'PGDATA_DIRECTORY')
            with self.assertRaises(ValueError):
                validate(dict(values, RESTORE_PGDATA_DIRECTORY=str(symlink)))

    def inventory(self):
        return {'backups': [{'recovery_point_at': '2026-12-06T10:55:00Z', 'completed_at': '2026-12-06T11:00:00Z',
                'offhost_verified_at': '2026-12-06T11:10:00Z',
                'immutable_until': '2026-12-21T11:00:00Z', 'sha256': 'a' * 64,
                'bytes': 100, 'job_success': True}], 'restore_drill': {
                'completed_at': '2026-12-01T12:00:00Z', 'success': True,
                'financial_checks_passed': True, 'roles_checked': True, 'duration_seconds': 300},
                'free_bytes': 10000, 'minimum_free_bytes': 1000}

    def test_recovery_stale_retention_failure_capacity_and_boolean_evidence(self):
        now = datetime(2026, 12, 6, 12, tzinfo=timezone.utc)
        good = self.inventory()
        self.assertEqual(check(good, now), [])
        variants = []
        for key, value in [('recovery_point_at', '2026-12-05T11:00:00Z'), ('completed_at', '2026-12-05T11:00:00Z'),
                           ('immutable_until', '2026-12-07T11:00:00Z'),
                           ('sha256', 'invalid'), ('job_success', 'false')]:
            bad = copy.deepcopy(good); bad['backups'][0][key] = value; variants.append(bad)
        for key, value in [('completed_at', '2026-10-01T12:00:00Z'),
                           ('success', False), ('roles_checked', False), ('financial_checks_passed', False),
                           ('duration_seconds', 14401)]:
            bad = copy.deepcopy(good); bad['restore_drill'][key] = value; variants.append(bad)
        bad = copy.deepcopy(good); bad['free_bytes'] = 0; variants.append(bad)
        for bad in variants:
            self.assertTrue(check(bad, now))

    def test_image_candidates_never_claim_complete_approval(self):
        record = json.loads((ROOT / 'image-candidates.json').read_text())
        self.assertFalse(record['deployment_approved'])
        for key in ('POSTGRES_IMAGE', 'NGINX_IMAGE', 'CURL_IMAGE'):
            self.assertRegex(record['images'][key]['candidate'], r'@sha256:[a-f0-9]{64}$')
        for key in ('OIDC_IMAGE', 'BACKEND_IMAGE', 'BACKUP_IMAGE'):
            self.assertIsNone(record['images'][key]['candidate'])


if __name__ == '__main__':
    unittest.main()
