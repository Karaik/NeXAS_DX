"""Stage Config.pac independently or together with four installed read-only inputs.

  python -B tools/bfe_delivery/prepare_named.py --standalone
  python -B tools/bfe_delivery/prepare_named.py --standalone --check
  python -B tools/bfe_delivery/prepare_named.py
  python -B tools/bfe_delivery/prepare_named.py --check

Standalone mode reads src/main/resources/bsdx_game/Config.pac and creates only
target/bfe-named/Config.pac. It needs no prior installation or build receipt.
01..04 share storage with the installation. Never edit them or change their
attributes. The managed build supplies its own primary and alternate 05 packs.
"""
import argparse
from contextlib import ExitStack
import os
from pathlib import Path
import re
import stat
import struct
import subprocess
import tempfile
import zlib

import named
import publish as base
from pac import Archive, require


WORK = base.TARGET / "bfe-second-tmp/config-tools"
ORIGINAL_CONFIG = base.ROOT / "src/main/resources/bsdx_game" / named.CONFIG
STANDALONE = base.TARGET / "bfe-named"
PACKER = base.ROOT / "src/main/resources/exe/NexasPack.exe"
CONFIG_HASH = "476db3c3eeee302f9598dfe8dff9304d9ca8014a75ad125d1f235e68f5ce3ef8"
MEMBERS = 67


def checked(path):
    """Reject redirected parents as well as dangling links and Windows reparse points."""
    path = base.bounded(path)
    current = base.ROOT
    for part in path.relative_to(base.ROOT).parts:
        current /= part
        try:
            status = current.lstat()
        except FileNotFoundError:
            break
        require(not stat.S_ISLNK(status.st_mode)
                and not getattr(status, "st_file_attributes", 0) & stat.FILE_ATTRIBUTE_REPARSE_POINT,
                f"Redirected path {current}")
    return path


def installed():
    root = checked(base.RELEASE)
    game = checked(root / "game")
    for folder in (root, game):
        for path in folder.iterdir():
            checked(path)
    receipt = named.installed_base()
    files = receipt["gameFiles"]
    refresh = "eightUpdate" in receipt
    if not refresh:
        require(files[named.CONFIG]["sha256"] == CONFIG_HASH, "Unrecognized original Config.pac")
    links = {}
    for old, new in named.RENAMES.items():
        # The receipt always describes the default bank, even with Update6 active.
        voice = old == base.VOICE
        name = new if refresh else old
        folder = root if voice and not (game / name).exists() else game
        expected = receipt["tooruVoice"]["alternate"] if voice else files[name]
        links[new] = (checked(folder / name), expected)
    return game / named.CONFIG, links, files[named.CONFIG], refresh


def pack_config(original):
    """Only materialize the small Config members inside a private packing session."""
    checked(WORK).mkdir(parents=True, exist_ok=True)
    with tempfile.TemporaryDirectory(dir=checked(WORK)) as temp:
        work = checked(Path(temp))
        loose = work / Path(named.CONFIG).stem
        loose.mkdir()
        with ExitStack() as stack:
            archive = Archive(checked(original), stack)
            require(len(archive.members) == MEMBERS and "system.dat" in archive.members,
                    "Unexpected Config.pac member set")
            for key, (name, *_) in archive.members.items():
                require(re.fullmatch(r"[a-zA-Z0-9_]+\.dat", name), f"Unexpected Config filename {name}")
                data = archive.read(key)
                if key == "system.dat":
                    # The 1.00 Config and 1.08 overlay share the same name table.
                    data = named.renamed_system(data)
                with (loose / name).open("xb") as target:
                    target.write(data)
        subprocess.run([checked(PACKER), loose], cwd=work, input=b"4\r\n", check=True, timeout=120,
                       stdout=subprocess.PIPE, stderr=subprocess.STDOUT,
                       env=dict(os.environ, TEMP=temp, TMP=temp, TMPDIR=temp))
        result = checked(work / (named.CONFIG + "New"))  # NexasPack appends .pacNew
        named.check_config(original, result)
        return result.read_bytes()


def validate(folder, original, links, refresh, *, complete):
    folder = checked(folder)
    present = set()
    if folder.exists():
        for path in folder.iterdir():
            require(checked(path).is_file() and path.name in {*links, named.CONFIG},
                    f"Unexpected staging entry {path}")
            present.add(path.name)
            if path.name == named.CONFIG:
                require(path.stat().st_nlink == 1, "Staged Config.pac must be independent")
                if refresh:
                    require(path.read_bytes() == original.read_bytes(), "Staged Config.pac differs from installation")
                else:
                    try:
                        named.check_config(original, path)
                    except (struct.error, zlib.error, OSError) as exc:
                        raise ValueError(f"Damaged or unreadable Config.pac: {path}") from exc
            else:
                source, expected = links[path.name]
                require(path.samefile(checked(source)), f"Expected hard link to {source}: {path}")
                require(base.record(path) == expected, f"Changed staged pack {path}")
    missing = {*links, named.CONFIG} - present
    require(not complete or not missing, f"Missing staged inputs {sorted(missing)}")
    return missing


def prepare(*, check=False, standalone=False):
    if standalone:
        folder, original = STANDALONE, checked(ORIGINAL_CONFIG)
        expected = base.record(original)
        require(expected["sha256"] == CONFIG_HASH, "Unrecognized original Config.pac")
        links, refresh = {}, False
    else:
        folder = named.NAMED
        original, links, expected, refresh = installed()
    # Check every occupied name before creating anything. A partial valid stage
    # can be resumed. Exclusive creation also protects against late arrivals.
    missing = validate(folder, original, links, refresh, complete=check)
    if missing:
        config = None
        if named.CONFIG in missing:
            config = original.read_bytes() if refresh else pack_config(original)
        checked(folder).mkdir(parents=True, exist_ok=True)
        if config is not None:
            with checked(folder / named.CONFIG).open("xb") as target:
                target.write(config)
        for name, (source, _) in links.items():
            if name in missing:
                os.link(checked(source), checked(folder / name))
        validate(folder, original, links, refresh, complete=True)
    require(base.record(checked(original)) == expected, "Original Config.pac changed")
    return base.record(checked(folder / named.CONFIG))


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--standalone", action="store_true", help="Prepare only target/bfe-named/Config.pac")
    parser.add_argument("--check", action="store_true", help="Only verify the existing stage")
    args = parser.parse_args()
    result = prepare(check=args.check, standalone=args.standalone)
    if args.standalone:
        print(f"Verified {MEMBERS} members in {STANDALONE / named.CONFIG}")
    else:
        print(f"Verified {MEMBERS} Config.pac members and four hard links in {named.NAMED}")
    print(f"Config.pac SHA-256 {result['sha256']}")


if __name__ == "__main__":
    main()
