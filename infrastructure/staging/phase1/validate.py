#!/usr/bin/env python3
"""Offline structural checks ONLY. Does not interpolate, create secrets or contact hosts."""
from pathlib import Path
import re
import subprocess
import sys
import argparse
import tomllib

if not __debug__:
    raise SystemExit("FAIL: optimized Python disables checks; run without -O/PYTHONOPTIMIZE")

import yaml  # review-time dependency, not the application runtime

parser = argparse.ArgumentParser(description=__doc__)
parser.add_argument("--image-env", type=Path,
                    help="Check private literal Compose image/UID assignments, without printing values")
args = parser.parse_args()
root = Path(__file__).resolve().parent
compose = yaml.safe_load((root / "compose.yaml").read_text())
services = compose["services"]
assert set(services) == {"gateway", "api", "postgres", "oidc", "probes", "backup"}
for name, service in services.items():
    assert service["read_only"] is True
    assert service["cap_drop"] == ["ALL"]
    assert "no-new-privileges:true" in service["security_opt"]
    assert "${" in service["image"] and ":?" in service["image"]
    assert not service.get("privileged") and not service.get("network_mode")
    assert not any("docker.sock" in str(v) for v in service.get("volumes", []))
    if name != "gateway":
        assert "ports" not in service, name
    for dependency in service.get("depends_on", {}):
        assert dependency in services
assert compose["networks"]["database"]["internal"] is True
assert compose["networks"]["frontend"]["internal"] is True
assert services["postgres"]["entrypoint"] == ["postgres"]
assert services["postgres"]["volumes"][0]["bind"]["create_host_path"] is False
assert services["backup"]["profiles"] == ["operations"]
assert services["gateway"]["ports"] == ["${PUBLIC_BIND_IP:?Approved gateway bind IP}:443:8443"]
assert services["api"]["depends_on"]["postgres"]["condition"] == "service_healthy"
assert services["gateway"]["depends_on"]["probes"]["condition"] == "service_healthy"
# Required interpolation keys must all be documented in the placeholder env file.
keys = set(re.findall(r"\$\{([A-Z_]+):\?", (root / "compose.yaml").read_text()))
listed = set(re.findall(r"^([A-Z_]+)=", (root / "compose.env.template").read_text(), re.M))
assert keys <= listed, sorted(keys - listed)
for script in ("backup.sh", "restore.sh", "restore-target-entrypoint.sh"):
    subprocess.run(["sh", "-n", str(root / script)], check=True)
backup = (root / "backup.sh").read_text()
restore = (root / "restore.sh").read_text()
assert "verify-full" in backup and "verify-full" in restore
assert 'age --recipient "$BACKUP_AGE_RECIPIENT"' in backup
assert 'age --decrypt --identity /run/age-identity' in restore
assert 'sha256sum' in backup and 'sha256sum' in restore
assert "--single-transaction" in restore and "--exit-on-error" in restore
assert "--clean" not in "\n".join(l for l in restore.splitlines() if not l.startswith("#"))
nginx = (root / "nginx.conf.template").read_text()
for route in ("location = /api/v1/admin {", "location /api/v1/admin/ {"):
    assert "auth_request /_mfa_check;" in nginx.split(route)[1].split("}")[0]
assert 'if ($uri ~ ";")' in nginx
assert "request_uri" not in nginx.split("log_format")[1].split(";")[0]
assert "sslmode=verify-full" in (root / "backend.env.template").read_text()
oidc = tomllib.loads((root / "oauth2-proxy.cfg.template").read_text())
for option in ("cookie_secure", "cookie_httponly", "reverse_proxy"):
    assert oidc[option] is True
for option in ("ssl_insecure_skip_verify", "insecure_oidc_skip_issuer_verification",
               "insecure_oidc_allow_unverified_email", "request_logging", "auth_logging", "standard_logging"):
    assert oidc[option] is False
assert oidc["authenticated_emails_file"] == "/run/oidc/admin-emails"
assert oidc["cookie_name"] == "__Host-dukaan_mfa" and oidc["cookie_path"] == "/"
assert oidc["cookie_expire"] == "1h" and oidc["cookie_refresh"] == "0"
assert not re.search(r"^email_domains\s*=", (root / "oauth2-proxy.cfg.template").read_text(), re.M)
restore_compose = yaml.safe_load((root / "compose.restore.yaml").read_text())
assert set(restore_compose["services"]) == {"restore", "restore-target"}
target = restore_compose["services"]["restore-target"]
assert target["networks"] == ["restore"] and "ports" not in target
assert target["entrypoint"] == ["/bin/sh", "/opt/operations/restore-target-entrypoint.sh"]
assert "command" not in target
assert not target.get("privileged") and not target.get("network_mode")
r = restore_compose["services"]["restore"]
assert "ports" not in r and "depends_on" not in r
assert r["read_only"] and r["cap_drop"] == ["ALL"]
assert "no-new-privileges:true" in r["security_opt"]
assert not r.get("privileged") and not r.get("network_mode")
assert set(r["networks"]) == {"restore"}
assert services["postgres"]["networks"].keys() == {"database"}
assert services["api"]["networks"] == ["frontend", "database"]
assert services["oidc"]["networks"] == ["edge"]
assert services["backup"]["networks"] == ["database"]
assert services["gateway"]["networks"] == ["frontend", "edge"]
assert services["probes"]["networks"] == ["frontend", "edge"]
for manifest in (compose, restore_compose):
    for service in manifest["services"].values():
        assert service["read_only"] is True and service["cap_drop"] == ["ALL"]
        assert not service.get("privileged") and not service.get("network_mode")
        assert "${" in service["image"] and ":?" in service["image"]
        assert "${" in service["user"]
        assert not service.get("cap_add") and not service.get("devices")
        assert service["security_opt"] == ["no-new-privileges:true"]
        assert service["pids_limit"] == 256
        assert service["ulimits"]["core"] == {"soft": 0, "hard": 0}
        for mount in service.get("volumes", []):
            assert isinstance(mount, dict) and mount["type"] == "bind"
            assert mount["bind"]["create_host_path"] is False
            if mount["target"] not in ("/var/lib/postgresql/data", "/backups") or service is r:
                assert mount["read_only"] is True
        assert not any("docker.sock" in str(v) for v in service.get("volumes", []))
for text in (backup, restore):
    assert "unset PGSERVICE PGSERVICEFILE PGHOSTADDR PGOPTIONS PGPASSWORD" in text
    assert 'export PGGSSENCMODE=disable' in text
    assert 'case "$PGDATABASE"' in text and 'case "$PGHOST"' in text
assert '[ "${target_host%.}" != "${source_host%.}" ]' in restore
assert 'case "$SOURCE_DATABASE_HOST"' in restore
assert 'case "$SOURCE_DATABASE_NAME"' in restore
assert 'actual=$(sha256sum "$work/input.age")' in restore
assert '  "$work/input.age" 2>' in restore
assert '[ "$PGDATABASE" != "$SOURCE_DATABASE_NAME" ]' in restore
assert "left(nspname,3) <> 'pg_'" in restore
assert "not like 'pg_%'" not in restore
if args.image_env:
    # Intentionally not a shell/dotenv evaluator; literal assignments only.
    values = {}
    for line in args.image_env.read_text().splitlines():
        if line and not line.lstrip().startswith("#") and "=" in line:
            key, value = line.split("=", 1)
            if key in values:
                raise SystemExit("FAIL: duplicate interpolation assignment")
            values[key] = value
    image_keys = {key for key in listed if key.endswith("_IMAGE")}
    uid_keys = {key for key in listed if key.endswith("_UID_GID")}
    for key in sorted(image_keys):
        if not re.fullmatch(r"[a-z0-9][a-z0-9./:_-]*@sha256:[a-f0-9]{64}", values.get(key, "")):
            raise SystemExit(f"FAIL: {key} needs a literal immutable sha256 image reference")
    for key in sorted(uid_keys):
        if not re.fullmatch(r"[1-9][0-9]*:[1-9][0-9]*", values.get(key, "")):
            raise SystemExit(f"FAIL: {key} needs numeric nonroot uid:gid")
    print("PASS: literal image digests and nonroot uid:gid assignments (NOT compatibility/provenance)")
assert restore_compose["networks"]["restore"]["internal"] is True
assert "external" not in restore_compose["networks"]["restore"]
assert "name" not in restore_compose["networks"]["restore"]
assert '"$PGHOST" = restore-target' in restore
assert 'system_identifier::text from pg_control_system()' in restore
assert 'datconnlimit=1' in restore
assert '"$system" = "$expected_system"' in restore
for manifest in (compose, restore_compose):
    for service in manifest["services"].values():
        for entry in service.get("env_file", []):
            assert entry["format"] == "raw"
restore_keys = set(re.findall(r"\$\{([A-Z_]+):\?", (root / "compose.restore.yaml").read_text()))
assert restore_keys <= listed, sorted(restore_keys - listed)
print(f"PASS: YAML structure, covered restore variables, {len(keys)} required main interpolation keys, private ports/networks, MFA route guards, TLS markers, shell syntax.")
print("NOT VERIFIED by this script: Compose schema/interpolation, nginx/PostgreSQL/OIDC native parsing, images/tools/UIDs, runtime TLS/MFA/backup/restore. Nothing started.")
