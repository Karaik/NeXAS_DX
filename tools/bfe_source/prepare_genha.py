"""Verify and stage only Genha's johalon v2.0.0 donor data, without other characters or scripts."""
import argparse
from contextlib import ExitStack
from hashlib import file_digest
from pathlib import Path
import re
import sys

from prepare import MEDIA, ROOT, require

sys.path.insert(0, str(ROOT / "tools/bfe_delivery"))
from pac import Archive


SOURCE = ROOT.parent / "BsdxMechMods/release/v2.0.0/Update3.pac"
EXPECTED = "6197c78df546dd55a2fc39b186438c98125546afaeb420a88ae672dcbcd689ef"
DEST = MEDIA / "genha-v2"
TABLES = {"batvoice.grp", "segroup.grp", "spritegroup.grp", "wazagroup.grp",
          "mekagroup.grp", "weaponequip.dat", "tama02.waz", "tama04.waz", "laser.waz",
          "bfe_musi.ogg", "bfe_muti4.ogg"}


def prepare(source, destination, check):
    with source.open("rb") as stream:
        require(file_digest(stream, "sha256").hexdigest() == EXPECTED, "Expected BsdxMechMods v2.0.0")
    require(destination.absolute() == destination.resolve(), "Redirected Genha directory")
    with ExitStack() as stack:
        archive = Archive(source, stack)
        selected = {name: key for key, (name, *_) in archive.members.items() if key in TABLES or key.startswith("genha")}
        require(len(selected) == 63 and TABLES <= archive.members.keys()
                and all(re.fullmatch(r"[a-zA-Z0-9_]+\.(?:png|ogg|mek|waz|spm|grp|dat)", n) for n in selected),
                "Unexpected Genha file list")
        # Validate all existing files before exclusively creating missing files.
        missing = dict(selected)
        if destination.exists():
            for path in destination.iterdir():
                require(path.is_file() and not path.is_symlink() and path.name in selected
                        and path.read_bytes() == archive.read(selected[path.name]), f"Conflicting donor {path}")
                del missing[path.name]
        if missing:
            require(not check, f"Missing {len(missing)} Genha inputs")
            destination.mkdir(parents=True, exist_ok=True)
            for name, key in missing.items():
                with (destination / name).open("xb") as stream:
                    stream.write(archive.read(key))
        return len(selected)


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--pac", type=Path, default=SOURCE)
    parser.add_argument("--check", action="store_true")
    args = parser.parse_args()
    print(prepare(args.pac, DEST, args.check), "Genha inputs verified at", DEST)
