#!/usr/bin/env python3
"""Create bootstrap input locally; never print credential values or contact a server."""
import argparse
import getpass
import os
from pathlib import Path
import re
import secrets


def create_bundle(email, output):
    if not re.fullmatch(r"[^\s@=]+@[^\s@=]+\.[^\s@=]+", email) or len(email) > 254:
        raise ValueError("Enter a valid administrator email")
    path = Path(output).expanduser().absolute()
    if not path.parent.is_dir():
        raise ValueError("Create a private output directory first")
    if os.name != "posix":
        raise ValueError("Use a POSIX host with owner-only file permissions")
    if path.parent.stat().st_mode & 0o077:
        raise ValueError("Output directory must be owner-only (chmod 700)")
    # Exclusive create prevents accidental overwrite and follows no symlink.
    fd = os.open(path, os.O_WRONLY | os.O_CREAT | os.O_EXCL, 0o600)
    with os.fdopen(fd, "w") as stream:
        stream.write("BOOTSTRAP_ADMIN_EMAIL=" + email.strip().lower() + "\n")
        stream.write("BOOTSTRAP_ADMIN_PASSWORD=" + secrets.token_urlsafe(36) + "\n")
    return path


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--output", required=True, help="New env file in a private directory outside the repository")
    args = parser.parse_args()
    try:
        email = getpass.getpass("Administrator email (hidden): ").strip()
        path = Path(args.output).expanduser().resolve()
        repo = Path(__file__).resolve().parent.parent
        if path == repo or repo in path.parents:
            raise ValueError("Store setup credentials outside the repository")
        create_bundle(email, path)
    except (ValueError, OSError):
        parser.exit(1, "Setup refused: check email, private directory, and unused external output path. No credential values printed.\n")
    print("Private bootstrap file created with mode 0600. Import through your backend secret manager; never upload to GitHub or chat.")


if __name__ == "__main__":
    main()
