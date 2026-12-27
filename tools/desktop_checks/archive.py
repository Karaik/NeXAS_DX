"""Create and verify the single Windows desktop ZIP from a build_image.py receipt."""
from __future__ import annotations

import argparse
import hashlib
import json
import subprocess
import zipfile
from pathlib import Path

from build_image import INPUTS, ROOT, digest
from launchers import icons

LAUNCHERS = ("NeXASConverter", "NeXASConverter-SFW", "NeXASStageStudio", "NeXASStageStudio-SFW")


def require(ok, message):
    if not ok:
        raise ValueError(message)


def desktop_files(build):
    receipt = json.loads((build / "build.json").read_text(encoding="utf-8"))
    current = subprocess.run(["git", "diff", "--quiet", receipt["source"], "HEAD", "--", *INPUTS], cwd=ROOT)
    require(current.returncode == 0, "Committed application inputs changed since the image build")
    image = build / "NeXASConverter"
    expected_app = set(receipt["jars"]) | {"LICENSE", ".jpackage.xml"} | {n + ".cfg" for n in LAUNCHERS}
    require({p.name for p in (image / "app").iterdir()} == expected_app, "Unexpected app files")
    for jar, checksum in receipt["jars"].items():
        require(digest(image / "app" / jar) == checksum, "Application JAR changed: " + jar)
    for name in LAUNCHERS:
        require(icons(image / (name + ".exe")) > 0, name)
    expected_root = {n + ".exe" for n in LAUNCHERS}
    result = {}
    for item in sorted(image.rglob("*")):
        require(item.resolve() == item, "Linked file in desktop packaging input")
        if item.is_dir():
            continue
        path = item.relative_to(image)
        # jpackage leaves one extra copy of the same icon beside each EXE. The PE resources are verified above.
        if len(path.parts) == 1 and item.name in {n + ".ico" for n in LAUNCHERS}:
            continue
        require(path.parts[0] in {"app", "runtime"} or path.as_posix() in expected_root,
                "Unexpected top-level desktop file: " + path.as_posix())
        require(item.suffix.lower() not in {".pac", ".mek", ".waz", ".ogg", ".iso", ".dmp", ".log"},
                "Unexpected resource: " + item.name)
        name = "NeXASConverter/" + path.as_posix()
        result[name] = item
    return receipt, result


def pack(build, check):
    target = ROOT / "target"
    require(target == target.resolve() and build == build.resolve() and build.is_relative_to(target),
            "Use a build beneath target/")
    receipt, entries = desktop_files(build)
    version = receipt["version"]
    require(all(p.isdecimal() for p in version.split(".")), "Unexpected version")
    out = target / f"NeXASConverter-{version}-win-x64.zip"
    require(out == out.resolve(), "Archive cannot be linked")
    if not check:
        with zipfile.ZipFile(out, "x", compression=zipfile.ZIP_DEFLATED, compresslevel=9) as archive:
            for name, file in entries.items():
                archive.write(file, name)
    with zipfile.ZipFile(out) as archive:
        require(archive.namelist() == list(entries), "Unexpected ZIP entries or duplicates")
        for name, file in entries.items():
            with archive.open(name) as stream:
                checksum = hashlib.file_digest(stream, "sha256").hexdigest()
            require(checksum == digest(file), "Archive differs: " + name)
    print(out.name, len(entries), "files", out.stat().st_size, "bytes", digest(out))


if __name__ == "__main__":
    cli = argparse.ArgumentParser(description=__doc__)
    cli.add_argument("--build", required=True, type=Path)
    cli.add_argument("--check", action="store_true")
    args = cli.parse_args()
    pack(args.build.absolute(), args.check)
