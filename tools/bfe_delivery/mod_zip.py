"""Export an installed eight-player release as a local mod-only ZIP.

Use --default-only for the six game files. Both modes support read-only --check.
--replace-verified requires the original export and its receipt. Initializer
refreshes save the prior six-file ZIP beside the installation backup. After
named.py rollback, use --restore-verified <candidate.json> to restore that ZIP.
"""
import argparse
from hashlib import file_digest
import os
from pathlib import Path
import re
import stat
import tempfile
from zipfile import BadZipFile, ZIP_STORED, ZipFile

import named
import publish as base
from pac import require


OUTPUT = base.TARGET / "BHE_BFE_Mod.zip"
R6_RUN = "run_20261213_133930_416_3a587e38"
R6_CANDIDATE_SHA256 = "803544c6779c1ef630f0815f797bea62aecf8263dc1d32e4aeaed941bc2f845f"
# Map the two exact prior archives to the layout each must contain.
R6_ZIPS = {
    "0cb2b1503f3f0d64f4f2a2fe822fb3ba34fef48002756063b73227b22238377f": False,
    "63d69bf9c03eb85d229e7b369ce4e521d87916c4b213fb753a7598e2d8d08295": True,
}
# The ZIP guide includes installation steps absent from the raw guide hash in the receipt.
R6_GUIDE = dict(size=40962, sha256="51758b5d74ad6f9cfbf67e67fea4bc930fd27a3eee7b5bfecb11889bef969dcf")
INSTALL = """## 安装到独立的 DiveX 1.08 副本

1. 关闭游戏，备份原程序、配置和存档。先将本压缩包解压到一个空目录。
2. 把原版 DiveX 1.08 的游戏文件复制到解压后的 `game` 目录，遇到同名文件选择跳过。保留原版 `Update.pac` 和 `Update2.pac`，避免混入其他 MOD 的追加包。
3. 确认 `game` 下的 `BaldrSky.exe`、`Config.pac` 和 01、02、03、05 均来自本压缩包。双击 `game/BaldrSky.exe` 启动。
4. 保留上一级的 04、备用 05 和切换脚本。更换透的语音前请关闭游戏。

"""


def layout(data, default_only, alt):
    root = base.RELEASE
    game = root / "game"
    members = {}
    for name in (base.EXE, named.CONFIG, "01ModBhe.pac", "02ModBhe.pac", "03ModBfe.pac", named.PATCH):
        source = root if alt and name == named.PATCH else game
        members["game/" + name] = (base.bounded(source / name, root), data["gameFiles"][name])
    if default_only:
        return members
    parked = game if alt else root
    members[named.VOICE] = (base.bounded(parked / named.VOICE, root), data["tooruVoice"]["alternate"])
    members[named.PATCH] = (base.bounded(parked / named.PATCH, root), data["eightUpdate"]["alternate"])
    members[base.SWITCH] = (base.bounded(root / base.SWITCH, root), data["tooruVoice"]["switch"])
    return members


def sources(default_only=False):
    """Always export the default layout, even when the player has selected bank two."""
    data = named.check_installed()
    members = layout(data, default_only, named.alternate_active())
    if default_only:
        return members
    root = base.RELEASE
    raw = base.bounded(root / base.MANUAL, root).read_bytes()
    require(base.info(raw)["sha256"] == data["manualSha256"], "Player guide changed")
    # The downloadable guide must work outside the checkout. Retain external
    # reference links and omit repository-only links to local test evidence.
    guide = raw.decode("utf-8").replace("\r\n", "\n")
    guide = re.sub(r"\[[^\]\n]+\]\(<?(?:\.\./)+[^)\n]+\)", "", guide)
    guide = re.sub(r"[ \t·]+$", "", guide, flags=re.MULTILINE)
    title, _, rest = guide.partition("\n")
    manual = base.textbytes(title + "\n\n" + INSTALL + rest.strip() + "\n")
    members[base.MANUAL] = (manual, base.info(manual))
    return members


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
        verify(path, layout(receipt, True, False))
    except BadZipFile as exc:
        raise ValueError(f"Unrecognized previous ZIP {path}") from exc
    after = independent(path)
    require(os.path.samestat(before, after) and before.st_mtime_ns == after.st_mtime_ns,
            "Previous ZIP changed during verification")
    return digest


def verified_previous(path, default_only=False):
    status = independent(path)
    previous = base.record(path)
    digest = previous["sha256"]
    if digest not in R6_ZIPS:
        require(default_only, "Refusing to replace an unknown ZIP")
        installed = base.load(base.RELEASE / base.BUILD)
        run = installed["sourceBuild"]
        require(Path(run).name == run and run not in ("", ".", ".."), "Invalid installation name")
        current, receipt, expected, backup = zip_history(named.WORK / run / "candidate.json")
        require(installed == current and previous == expected and not os.path.lexists(backup),
                "Changed ZIP, installation or occupied ZIP backup")
        verify(path, layout(receipt, True, False))
        return status, previous, backup
    candidate = base.bounded(named.WORK / R6_RUN / "candidate.json", named.WORK)
    require(base.record(candidate)["sha256"] == R6_CANDIDATE_SHA256, "Changed R6 delivery receipt")
    receipt = named.read_candidate(candidate)["release"]
    members = layout(receipt, R6_ZIPS[digest], False)
    if not R6_ZIPS[digest]:
        members[base.MANUAL] = (None, R6_GUIDE)
    verify(path, members)
    return status, previous, None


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
    named.check_installed(previous)
    path = base.bounded(OUTPUT, base.TARGET)
    status = independent(path)
    independent(backup)
    require(base.record(backup) == expected, "Changed ZIP backup")
    members = layout(previous, True, False)
    verify(backup, members)
    installed = base.record(path)
    verify(path, layout(current, True, False))
    with tempfile.TemporaryDirectory(dir=path.parent, prefix=".mod-export-") as temp:
        staged = Path(temp) / path.name
        os.link(backup, staged)
        require(base.record(staged) == expected, "ZIP backup changed during restore")
        replace_export(path, staged, members, (status, installed, None))
        require(backup.samefile(path), "Unexpected ZIP backup after restore")
        backup.unlink()
    return path


def export(*, check=False, default_only=False, replace_verified=False):
    require(not (check and replace_verified), "Cannot replace a ZIP in check mode")
    path = base.bounded(OUTPUT, base.TARGET)
    members = sources(default_only)
    if replace_verified:
        require(os.path.lexists(path), "No previous ZIP to replace")
        previous = verified_previous(path, default_only)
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
                if isinstance(source, bytes):
                    archive.writestr(name, source)
                else:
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
    parser.add_argument("--default-only", action="store_true", help="Export only six primary game files")
    mode = parser.add_mutually_exclusive_group()
    mode.add_argument("--check", action="store_true", help="Verify without writing")
    mode.add_argument("--replace-verified", action="store_true", help="Atomically replace the verified previous ZIP")
    mode.add_argument("--restore-verified", type=Path, metavar="CANDIDATE", help="Restore the prior six-file export")
    args = vars(parser.parse_args())
    candidate = args.pop("restore_verified")
    output = restore(candidate) if candidate else export(**args)
    print(output, output.stat().st_size, "bytes")
