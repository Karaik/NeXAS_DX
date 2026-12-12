"""Verify or prepare the flat johalon v1.1.0 donor without Maven or a network connection."""
import argparse
from hashlib import sha256
import os
from pathlib import Path
import re
import shutil
import subprocess
import tempfile

ROOT = Path(__file__).resolve().parents[2]
PAC = Path(r"D:\Code\BsdxMechMods\release\v1.1.0\Update3.pac")
DEST = Path(r"D:\BDY\NeXAS_Resources\bfe_resources\dx")
EXPECTED = "a552f25283e01a6a29a94a2e5702555966268d63a9cc845777602797b9ecd729"
MANIFEST = Path(__file__).with_name("dx-v1.1.0.sha256")
UNPACKER = ROOT / "src/main/resources/exe/NexasPack.exe"


def manifest():
    entries = {}
    for line in MANIFEST.read_text(encoding="utf-8").splitlines():
        match = re.fullmatch(r"([0-9a-f]{64})  ([a-zA-Z0-9_-]+\.[a-zA-Z0-9]+)", line)
        if not match:
            raise ValueError(f"Bad manifest entry {line!r}")
        digest, name = match.groups()
        entries[name] = digest
    if len({name.casefold() for name in entries}) != 182:
        raise ValueError("Expected 182 unique donor filenames")
    return entries


def inspect(directory, entries):
    if directory.absolute() != directory.resolve() or directory.is_symlink():
        raise ValueError(f"Redirected donor directory {directory}")
    missing = set(entries)
    if directory.exists():
        for path in directory.iterdir():
            if path.name not in entries or path.is_symlink() or not path.is_file():
                raise ValueError(f"Unexpected member {path}")
            if sha256(path.read_bytes()).hexdigest() != entries[path.name]:
                raise FileExistsError(f"Conflicting donor member {path}")
            missing.remove(path.name)
    return missing


def prepare(archive, destination):
    entries = manifest()
    missing = inspect(destination, entries)
    if not missing:
        return 0
    if archive is None:
        raise FileNotFoundError(f"{len(missing)} donor members missing, first is {min(missing)}")
    scratch = ROOT / "target/bfe-tmp/source"
    scratch.mkdir(parents=True, exist_ok=True)
    with tempfile.TemporaryDirectory(dir=scratch) as name:
        work = Path(name)
        local = work / "Update3.pac"
        shutil.copyfile(archive, local)
        if sha256(local.read_bytes()).hexdigest() != EXPECTED:
            raise ValueError(f"Expected johalon v1.1.0 Update3.pac, SHA-256 {EXPECTED}")
        subprocess.run([str(UNPACKER), str(local)], cwd=work, check=True, stdin=subprocess.DEVNULL,
                       stdout=subprocess.PIPE, timeout=120, env=dict(os.environ, TEMP=name, TMP=name))
        donor = work / "Update3"
        if inspect(donor, entries):
            raise ValueError("NexasPack produced an incomplete donor")
        destination.mkdir(parents=True, exist_ok=True)
        for filename in sorted(missing):
            with (donor / filename).open("rb") as source, (destination / filename).open("xb") as target:
                shutil.copyfileobj(source, target)
    if inspect(destination, entries):
        raise ValueError("Incomplete donor after staging")
    return len(missing)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--pac", type=Path, default=PAC)
    parser.add_argument("--check", action="store_true", help="Verify the existing directory without extracting")
    options = parser.parse_args()
    count = prepare(None if options.check else options.pac, DEST)
    print(f"182 verified files in {DEST}, {count} created")


if __name__ == "__main__":
    main()
