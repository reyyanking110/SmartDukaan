#!/usr/bin/env python3
"""Offline regression tests; negative shell cases never reach database/age tools."""
import os
from pathlib import Path
import shutil
import subprocess
import sys
import tempfile
import unittest

ROOT = Path(__file__).resolve().parent


class SecurityTests(unittest.TestCase):
    def setUp(self):
        self.tmp = tempfile.TemporaryDirectory()
        self.addCleanup(self.tmp.cleanup)
        self.root = Path(self.tmp.name) / 'phase1'
        shutil.copytree(ROOT, self.root, ignore=shutil.ignore_patterns('__pycache__'))

    def validate(self, *args, optimized=False):
        return subprocess.run([sys.executable, *(['-O'] if optimized else []),
                               str(self.root / 'validate.py'), *map(str, args)],
                              text=True, capture_output=True)

    def test_baseline(self):
        self.assertEqual(self.validate().returncode, 0)

    def test_optimized_python_refused(self):
        self.assertNotEqual(self.validate(optimized=True).returncode, 0)

    def test_public_port_mutations_refused(self):
        import yaml
        for service in ('api', 'postgres', 'oidc', 'backup', 'probes'):
            with self.subTest(service=service):
                manifest = yaml.safe_load((ROOT / 'compose.yaml').read_text())
                manifest['services'][service]['ports'] = ['9999:9999']
                (self.root / 'compose.yaml').write_text(yaml.safe_dump(manifest))
                self.assertNotEqual(self.validate().returncode, 0)

    def test_mfa_and_encryption_mutations_refused(self):
        cases = [('nginx.conf.template', 'auth_request /_mfa_check;', '# removed'),
                 ('backup.sh', 'age --recipient', 'echo --recipient'),
                 ('backend.env.template', 'sslmode=verify-full', 'sslmode=require')]
        for name, old, new in cases:
            with self.subTest(name=name):
                path = self.root / name
                original = path.read_text()
                path.write_text(original.replace(old, new))
                self.assertNotEqual(self.validate().returncode, 0)
                path.write_text(original)

    def test_restore_privilege_mutation_refused(self):
        path = self.root / 'compose.restore.yaml'
        path.write_text(path.read_text().replace('    restart:', '    privileged: true\n    restart:'))
        self.assertNotEqual(self.validate().returncode, 0)

    def test_restore_mutable_image_refused(self):
        path = self.root / 'compose.restore.yaml'
        import yaml
        manifest = yaml.safe_load(path.read_text())
        manifest['services']['restore']['image'] = 'postgres:latest'
        path.write_text(yaml.safe_dump(manifest))
        self.assertNotEqual(self.validate().returncode, 0)

    def test_oidc_insecure_options_refused(self):
        path = self.root / 'oauth2-proxy.cfg.template'
        original = path.read_text()
        for option in ('ssl_insecure_skip_verify', 'insecure_oidc_skip_issuer_verification',
                       'insecure_oidc_allow_unverified_email'):
            with self.subTest(option=option):
                path.write_text(original.replace(f'{option} = false', f'{option} = true'))
                self.assertNotEqual(self.validate().returncode, 0)
        path.write_text(original)

    def test_bind_autocreate_refused(self):
        path = self.root / 'compose.yaml'
        path.write_text(path.read_text().replace('create_host_path: false', 'create_host_path: true'))
        self.assertNotEqual(self.validate().returncode, 0)

    def test_image_and_uid_assignments(self):
        import re
        keys = re.findall(r'^([A-Z_]+)=', (ROOT / 'compose.env.template').read_text(), re.M)
        values = {key: ('registry.invalid/reviewed@sha256:' + '0' * 64
                        if key.endswith('_IMAGE') else '10001:10001')
                  for key in keys if key.endswith(('_IMAGE', '_UID_GID'))}
        env = Path(self.tmp.name) / 'literal.env'
        def write():
            env.write_text(''.join(f'{k}={v}\n' for k, v in values.items()))
        write()
        self.assertEqual(self.validate('--image-env', env).returncode, 0)
        for bad in ('nginx:latest', '<PLACEHOLDER>', 'repo@sha256:123'):
            values['NGINX_IMAGE'] = bad
            write()
            self.assertNotEqual(self.validate('--image-env', env).returncode, 0)
        values['NGINX_IMAGE'] = 'repo@sha256:' + '0' * 64
        values['BACKEND_UID_GID'] = '0:0'
        write()
        self.assertNotEqual(self.validate('--image-env', env).returncode, 0)

    def test_operation_guards_before_tools(self):
        tools = Path(self.tmp.name) / 'tools'
        tools.mkdir()
        marker = Path(self.tmp.name) / 'tool-called'
        for tool in ('psql', 'pg_dump', 'pg_restore', 'age', 'sha256sum'):
            path = tools / tool
            path.write_text('#!/bin/sh\necho unexpected >> "$TEST_TOOL_MARKER"\nexit 99\n')
            path.chmod(0o700)
        base = dict(os.environ, PATH=f'{tools}:/usr/bin:/bin', TEST_TOOL_MARKER=str(marker),
                    OPERATIONS_APPROVAL='isolated-staging-restore', PGHOST='restore.invalid',
                    PGPORT='5432', PGDATABASE='restore_fixture', EXPECTED_DATABASE='restore_fixture',
                    PGUSER='restore_role', PGPASSFILE='/run/pgpass', PGSSLMODE='verify-full',
                    PGSSLROOTCERT='/run/db-tls/ca.crt', SOURCE_DATABASE_HOST='source.invalid',
                    SOURCE_DATABASE_NAME='source_fixture', BACKUP_FILENAME='fixture.dump.age')
        cases = [dict(PGSSLMODE='require'), dict(PGSSLMODE='disable'),
                 dict(PGDATABASE='dbname=x sslmode=disable', EXPECTED_DATABASE='dbname=x sslmode=disable'),
                 dict(PGDATABASE='postgresql://host/db', EXPECTED_DATABASE='postgresql://host/db'),
                 dict(PGHOST='/tmp'), dict(PGHOST='a.invalid,b.invalid'), dict(PGPORT='0'),
                 dict(PGHOST='source.invalid'), dict(PGDATABASE='source_fixture', EXPECTED_DATABASE='source_fixture'),
                 dict(OPERATIONS_APPROVAL='wrong')]
        for changes in cases:
            with self.subTest(changes=changes):
                result = subprocess.run(['sh', str(ROOT / 'restore.sh')], env=dict(base, **changes),
                                        text=True, capture_output=True)
                self.assertNotEqual(result.returncode, 0)
                self.assertFalse(marker.exists(), 'A real operation tool boundary was reached')
        for mode in ('require', 'disable'):
            result = subprocess.run(['sh', str(ROOT / 'backup.sh')],
                                    env=dict(base, OPERATIONS_APPROVAL='staging-backup',
                                             PGSSLMODE=mode, APPLICATION_SCHEMA='fixture',
                                             BACKUP_AGE_RECIPIENT='unused-test-label'), capture_output=True)
            self.assertNotEqual(result.returncode, 0)
            self.assertFalse(marker.exists())


if __name__ == '__main__':
    unittest.main()
