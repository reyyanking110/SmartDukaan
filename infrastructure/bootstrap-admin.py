#!/usr/bin/env python3
"""Create bootstrap input locally; never print credential values or contact a server."""
import argparse
import getpass
import os
from pathlib import Path
import re
import secrets
import stat
import sys
import warnings

REPOSITORY = Path(__file__).resolve().parent.parent
# Deliberately conservative: unquoted env-file values, not arbitrary RFC email syntax.
EMAIL = re.compile(r"[A-Za-z0-9]+(?:[._+-][A-Za-z0-9]+)*@(?:[A-Za-z0-9](?:[A-Za-z0-9-]*[A-Za-z0-9])?\.)+[A-Za-z]{2,63}")


def create_bundle(email, output):
    if not EMAIL.fullmatch(email) or len(email) > 254 or len(email.split('@')[0]) > 64:
        raise ValueError("Enter a conventional administrator email without shell metacharacters")
    if os.name != "posix":
        raise ValueError("Use a POSIX host with owner-only file permissions")
    path = Path(output).expanduser().absolute()
    parent = path.parent.resolve(strict=True)
    if parent == REPOSITORY or REPOSITORY in parent.parents:
        raise ValueError("Store setup credentials outside the repository")
    # Hold the validated directory open so a path replacement cannot redirect creation.
    directory = os.open(parent, os.O_RDONLY | os.O_DIRECTORY | os.O_NOFOLLOW)
    try:
        info = os.fstat(directory)
        if info.st_uid != os.getuid() or stat.S_IMODE(info.st_mode) & 0o077:
            raise ValueError("Output directory must be owned by you and owner-only (chmod 700)")
        # Generate before creating a file; failures cannot leave a half-generated bundle.
        content = ("BOOTSTRAP_ADMIN_EMAIL=" + email.lower() + "\n"
                   + "BOOTSTRAP_ADMIN_PASSWORD=" + secrets.token_urlsafe(36) + "\n")
        fd = os.open(path.name, os.O_WRONLY | os.O_CREAT | os.O_EXCL | os.O_NOFOLLOW,
                     0o600, dir_fd=directory)
        try:
            with os.fdopen(fd, "w") as stream:
                stream.write(content)
                stream.flush()
                os.fsync(stream.fileno())
        except BaseException:
            os.unlink(path.name, dir_fd=directory)
            raise
    finally:
        os.close(directory)
    return parent / path.name


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--output", required=True, help="New env file in a private directory outside the repository")
    args = parser.parse_args()
    try:
        if not sys.stdin.isatty() or not sys.stderr.isatty():
            raise ValueError("Use a private interactive terminal")
        # getpass normally falls back to echoed input if terminal control fails. Refuse it.
        with warnings.catch_warnings():
            warnings.simplefilter("error", getpass.GetPassWarning)
            email = getpass.getpass("Administrator email (hidden): ").strip()
        create_bundle(email, args.output)
    except (ValueError, OSError, EOFError, getpass.GetPassWarning):
        parser.exit(1, "Setup refused: use a private terminal, valid email, owner-only external directory and unused output path. No credential values printed.\n")
    print("Private bootstrap file created with mode 0600. Import through your backend secret manager; never upload to GitHub or chat.")


if __name__ == "__main__":
    main()
