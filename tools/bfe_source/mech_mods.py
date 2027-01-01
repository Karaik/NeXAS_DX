"""Rebuild johalon's v3 combat changes from the pinned converter and a local SLPM-65904 disc.

The final importer uses only MEK, WAZ, SPM, PNG and registration tables. The donor's
executable, menu, music, stage tables and save format never enter this workspace.
"""
import argparse
from hashlib import sha256
import os
from pathlib import Path
import shutil
import subprocess
import sys
import tempfile

from johalon import pinned
from johalon.bridge import Bridge
from prepare import ROOT, require


TARGET = ROOT / "target"
CACHE = TARGET / "bfe-mechmods-input"
# Content identity of the three locally built actor bundles (separate from the public full PAC).
# A changed source layout calls for another registry and CSV review before accepting new bytes.
EXPECTED = "20ff8c3a724046f2c9c71eef22cfcdc857dfde53f57e0a98e49beea0ce728e8f"


def inventory(folder):
    require(folder.resolve() == folder.absolute(), "Redirected v3 input directory")
    result = {}
    stamp = sha256()
    for path in sorted(folder.iterdir(), key=lambda p: p.name.lower()):
        key = path.name.lower()
        require(path.resolve() == path.absolute() and path.is_file() and path.stat().st_nlink == 1
                and key not in result and path.suffix in (".waz", ".mek", ".grp", ".spm", ".png"),
                f"Unexpected v3 input {path.name}")
        digest = sha256(path.read_bytes()).digest()
        result[key] = digest.hex()
        stamp.update(key.encode("ascii") + b"\0" + digest)
    require(len(result) == 159 and stamp.hexdigest() == EXPECTED,
            f"Unrecognized local v3 inputs ({len(result)} files, {stamp.hexdigest()})")
    return result


def collect(source, stage):
    stage.mkdir()
    for file in source.iterdir():
        name = file.name.lower()
        if name in ("akao.mek", "mekagroup.grp", "selectmekamenumeka.spm"):
            continue
        if file.suffix in (".waz", ".mek", ".grp") or (
                file.suffix in (".spm", ".png") and name.startswith(pinned.PILOTS)):
            require(file.resolve() == file.absolute() and file.is_file(), f"Unexpected donor {file}")
            shutil.copyfile(file, stage / file.name)
    return inventory(stage)


def convert(kit, eight):
    # Each actor script has its own mech_config and tune_enemy modules. Do not mix their imports.
    tool = Path(__file__).parent / "johalon/convert.py"
    env = dict(os.environ, BSDX_MOD_KIT=str(kit), OPENBLAS_NUM_THREADS="1", OMP_NUM_THREADS="1",
               TEMP=str(kit), TMP=str(kit), TMPDIR=str(kit), PYTHONDONTWRITEBYTECODE="1")
    for actor in pinned.PILOTS:
        job = [sys.executable, "-B", "-X", "utf8", tool, kit, actor, eight]
        process = subprocess.run(job, env=env, cwd=kit, encoding="utf-8", errors="replace", capture_output=True)
        require(not process.returncode, f"{actor} conversion failed\n{process.stdout[-800:]}\n{process.stderr[-2200:]}")
        print(f"v3 {actor} · conversion and binary readback complete", flush=True)


def prepare(eight, sources, rebuild=False):
    require(TARGET.resolve() == TARGET and TARGET.is_dir(), "Use the repository target directory")
    if CACHE.exists():
        inventory(CACHE)
        if not rebuild:
            print("Verified 159 local v3 inputs")
            return
    require(eight.resolve() == eight and eight.is_relative_to(TARGET / "bfe-eight-builds")
            and (eight / "Akao.mek").is_file(), "Expected an Eight-stage asset directory")
    with tempfile.TemporaryDirectory(dir=TARGET, prefix="v3-") as work:
        kit = Path(work) / "kit"
        pinned.write_sources(kit, pinned.sources(sources))
        os.environ["BSDX_MOD_KIT"] = str(kit)
        sys.path.insert(0, str(kit / "tools"))
        try:
            from johalon.disc import extract
            extract(kit / "work")
        finally:
            sys.path.pop(0)
        Bridge(kit).compile()
        convert(kit, eight)
        stage = Path(work) / "input"
        current = collect(kit / "out/leviathan/modified/files", stage)
        if CACHE.exists():
            require(inventory(CACHE) == current, "Preserving modified v3 inputs")
        else:
            stage.rename(CACHE)
        print(f"Rebuilt {len(current)} local v3 inputs")


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--kit", type=Path, default=Path(os.environ.get("BSDX_V3_KIT", pinned.SNAPSHOT)))
    parser.add_argument("--eight", type=Path, help="Verified Eight asset directory")
    action = parser.add_mutually_exclusive_group()
    action.add_argument("--rebuild-assets", action="store_true")
    action.add_argument("--fetch-kit", action="store_true", help="Download and check the pinned tool sources only")
    action.add_argument("--check", action="store_true", help="Verify existing inputs without writing")
    options = parser.parse_args()
    if options.fetch_kit:
        pinned.fetch()
    elif options.check:
        inventory(CACHE)
    else:
        require(options.eight is not None, "Provide --eight")
        prepare(options.eight.absolute(), options.kit.absolute(), options.rebuild_assets)
