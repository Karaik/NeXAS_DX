"""Export an installed eight-player release as a local mod-only ZIP.

The export always contains exactly the six game files. Use --check for readback.
--replace-verified requires the original export and its receipt. Installation
refreshes save the prior six-file ZIP beside the installation backup. After
named.py rollback, use --restore-verified <candidate.json> to restore that ZIP.
"""
import argparse
from hashlib import file_digest
import os
from pathlib import Path
import stat
import tempfile
from zipfile import BadZipFile, ZIP_STORED, ZipFile

import named
import publish as base
from pac import require


OUTPUT = base.TARGET / "BHE_BFE_Mod.zip"

def layout(data):
    game = base.RELEASE / "game"
    names = (base.EXE, named.CONFIG, *named.RENAMES.values(), named.PATCH)
    return {"game/" + name: (base.bounded(game / name, game), data["gameFiles"][name]) for name in names}


def verify(path, members):
    with ZipFile(path) as archive:
        require(sorted(archive.namelist()) == sorted(members), "Unexpected, missing or duplicate mod ZIP members")
        for name, (_, expected) in members.items():
            with archive.open(name) as stream:
                require(archive.getinfo(name).file_size == expected["size"]
                        and file_digest(stream, "sha256").hexdigest() == expected["sha256"],
                        f"Unexpected mod ZIP bytes for {name}")


def zip_history(candidate):
    """The new candidate seals both the previous installation and the exact six-file ZIP."""
    candidate = base.bounded(candidate, named.WORK)
    data = named.read_candidate(candidate)
    args = data["inputs"]
    backup = base.bounded(candidate.parent / "rollback", candidate.parent)
    seal = base.bounded(backup / "candidate.sha256", backup).read_text(encoding="ascii")
    receipt = base.bounded(backup / base.BUILD, backup)
    require(seal == base.record(candidate)["sha256"] == base.info(base.jsonbytes(data))["sha256"]
            and args.get("refresh") and "previousZip" in args
            and base.record(receipt) == args["before"][base.BUILD], "Unverified ZIP rollback receipt")
    previous = base.load(receipt)
    require(previous["sourceBuild"] == data["release"]["eightUpdate"]["previousInstallationBuild"],
            "Unrelated previous ZIP installation")
    return data["release"], previous, args["previousZip"], base.bounded(backup / OUTPUT.name, backup)


def independent(path):
    """Validate the old ZIP independently of the files in the new installation."""
    status = path.lstat()
    require(stat.S_ISREG(status.st_mode) and status.st_nlink == 1
            and not getattr(status, "st_file_attributes", 0) & stat.FILE_ATTRIBUTE_REPARSE_POINT,
            "Expected an independent prior ZIP")
    return status


def pin_default(receipt):
    """Seal the six-file export against its currently installed default-bank receipt."""
    path = base.bounded(OUTPUT, base.TARGET)
    before = independent(path)
    digest = base.record(path)
    try:
        verify(path, layout(receipt))
    except BadZipFile as exc:
        raise ValueError(f"Unrecognized previous ZIP {path}") from exc
    after = independent(path)
    require(os.path.samestat(before, after) and before.st_mtime_ns == after.st_mtime_ns,
            "Previous ZIP changed during verification")
    return digest


def verified_previous(path):
    status = independent(path)
    previous = base.record(path)
    installed = base.load(base.RELEASE / base.BUILD)
    run = installed["sourceBuild"]
    require(Path(run).name == run and run not in ("", ".", ".."), "Invalid installation name")
    current, receipt, expected, backup = zip_history(named.WORK / run / "candidate.json")
    require(installed == current and previous == expected and not os.path.lexists(backup),
            "Changed ZIP, installation or occupied ZIP backup")
    verify(path, layout(receipt))
    return status, previous, backup


def replace_export(path, candidate, members, previous):
    """Keep the original inode available until the published ZIP passes readback."""
    old, expected, retain = previous
    new = candidate.stat()
    # A same-volume hard link avoids duplicating the 1.5 GB prior release.
    # Keep it outside temporary cleanup if an unrelated file prevents recovery.
    backup = retain or candidate.parent.with_name(candidate.parent.name + ".backup")
    require(os.path.samestat(old, path.lstat()) and path.stat().st_nlink == 1, "Prior ZIP changed")
    os.link(path, backup)
    keep = False
    try:
        require(base.record(backup) == expected and os.path.samestat(old, path.lstat())
                and path.samefile(backup) and path.stat().st_nlink == 2, "Prior ZIP changed during export")
        os.replace(candidate, path)
        try:
            verify(path, members)
            keep = retain is not None
        except BaseException:
            keep = True
            require(os.path.samestat(new, path.lstat()) and base.record(backup) == expected,
                    f"Unexpected change during readback. Original retained at {backup}")
            os.replace(backup, path)
            raise
    finally:
        if not keep and os.path.samestat(old, backup.lstat()):
            backup.unlink()


def restore(candidate):
    """Restore a sealed six-file export only after its installation has been rolled back."""
    current, previous, expected, backup = zip_history(candidate)
    named.check_installed(previous, allow_legacy=True)
    path = base.bounded(OUTPUT, base.TARGET)
    status = independent(path)
    independent(backup)
    require(base.record(backup) == expected, "Changed ZIP backup")
    members = layout(previous)
    verify(backup, members)
    installed = base.record(path)
    verify(path, layout(current))
    with tempfile.TemporaryDirectory(dir=path.parent, prefix=".mod-export-") as temp:
        staged = Path(temp) / path.name
        os.link(backup, staged)
        require(base.record(staged) == expected, "ZIP backup changed during restore")
        replace_export(path, staged, members, (status, installed, None))
        require(backup.samefile(path), "Unexpected ZIP backup after restore")
        backup.unlink()
    return path


def export(*, check=False, replace_verified=False):
    require(not (check and replace_verified), "Cannot replace a ZIP in check mode")
    path = base.bounded(OUTPUT, base.TARGET)
    members = layout(named.check_installed())
    if replace_verified:
        require(os.path.lexists(path), "No previous ZIP to replace")
        previous = verified_previous(path)
    elif os.path.lexists(path):
        verify(path, members)
        return path
    else:
        previous = None
    require(not check, f"Missing export {path}")
    # PACs are already compressed. Stream them directly and publish only
    # after checking every hash. Never create an uncompressed staging tree.
    with tempfile.TemporaryDirectory(dir=path.parent, prefix=".mod-export-") as temp:
        candidate = Path(temp) / path.name
        with ZipFile(candidate, "x", compression=ZIP_STORED) as archive:
            for name, (source, _) in members.items():
                archive.write(source, name)
        verify(candidate, members)
        if previous is not None:
            replace_export(path, candidate, members, previous)
        else:
            if os.name == "nt":
                candidate.rename(path)  # Win32 rejects a concurrently created destination.
            else:
                os.link(candidate, path)
            verify(path, members)
    return path


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--default-only", action="store_true", help=argparse.SUPPRESS)
    mode = parser.add_mutually_exclusive_group()
    mode.add_argument("--check", action="store_true", help="Verify without writing")
    mode.add_argument("--replace-verified", action="store_true", help="Atomically replace the verified previous ZIP")
    mode.add_argument("--restore-verified", type=Path, metavar="CANDIDATE", help="Restore the prior six-file export")
    args = vars(parser.parse_args())
    args.pop("default_only")  # Compatibility with existing six-file export commands.
    candidate = args.pop("restore_verified")
    output = restore(candidate) if candidate else export(**args)
    print(output, output.stat().st_size, "bytes")
