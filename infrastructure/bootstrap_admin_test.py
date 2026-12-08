import importlib.util
from pathlib import Path
import os
import tempfile
import unittest
from unittest.mock import patch
import subprocess
import sys

spec = importlib.util.spec_from_file_location("bootstrap_admin", Path(__file__).with_name("bootstrap-admin.py"))
module = importlib.util.module_from_spec(spec)
spec.loader.exec_module(module)


class BootstrapBundleTest(unittest.TestCase):
    def test_private_unique_credentials_and_no_overwrite(self):
        with tempfile.TemporaryDirectory() as directory:
            first, second = Path(directory)/"first.env", Path(directory)/"second.env"
            module.create_bundle("Owner@example.test", first)
            module.create_bundle("Owner@example.test", second)
            self.assertEqual(first.stat().st_mode & 0o777, 0o600)
            a, b = first.read_text(), second.read_text()
            self.assertNotEqual(a, b)
            self.assertIn("BOOTSTRAP_ADMIN_EMAIL=owner@example.test\n", a)
            self.assertGreaterEqual(len(a.split("BOOTSTRAP_ADMIN_PASSWORD=")[1].strip()), 48)
            with self.assertRaises(FileExistsError):
                module.create_bundle("Owner@example.test", first)
            self.assertEqual(first.read_text(), a)

    def test_rejects_injection_and_public_directory(self):
        with tempfile.TemporaryDirectory() as directory:
            path = Path(directory)/"setup.env"
            for email in ["bad", "owner@example.test\nINJECT=value", "a=b@example.test"]:
                with self.assertRaises(ValueError):
                    module.create_bundle(email, path)
            os.chmod(directory, 0o755)
            with self.assertRaises(ValueError):
                module.create_bundle("owner@example.test", path)
            self.assertFalse(path.exists())

    def test_rejects_shell_characters_symlinks_and_repository_paths(self):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            for email in ["$(id)@example.test", "a`id`@example.test", "a;id@example.test",
                          "a'@example.test", 'a"@example.test', "a\\b@example.test", ".a@example.test"]:
                with self.assertRaises(ValueError):
                    module.create_bundle(email, root/"setup.env")
            target = root/"untouched"
            target.write_text("sentinel")
            link = root/"setup.env"
            link.symlink_to(target)
            with self.assertRaises(FileExistsError):
                module.create_bundle("owner@example.test", link)
            self.assertEqual(target.read_text(), "sentinel")
            with self.assertRaises(ValueError):
                module.create_bundle("owner@example.test", module.REPOSITORY/"private-bootstrap.env")

    def test_cli_requires_terminal_and_never_echoes_input(self):
        with tempfile.TemporaryDirectory() as directory:
            path = Path(directory)/"setup.env"
            result = subprocess.run([sys.executable, str(Path(module.__file__)), "--output", str(path)],
                                    input="hidden@example.test\n", text=True, capture_output=True)
            self.assertNotEqual(result.returncode, 0)
            self.assertNotIn("hidden@example.test", result.stdout + result.stderr)
            self.assertFalse(path.exists())

    def test_failed_random_generation_leaves_no_partial_file(self):
        with tempfile.TemporaryDirectory() as directory:
            path = Path(directory)/"setup.env"
            with patch.object(module.secrets, "token_urlsafe", side_effect=OSError()):
                with self.assertRaises(OSError):
                    module.create_bundle("owner@example.test", path)
            self.assertFalse(path.exists())


if __name__ == "__main__":
    unittest.main()
