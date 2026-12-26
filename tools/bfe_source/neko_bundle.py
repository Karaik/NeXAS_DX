"""Prepare the four PS2 bonus pilots for the last, cumulative 05 pass.

Files in the disc directory, BsdxModKit and existing local resource trees
are read only. Cache only the verified deployable inputs below target.
"""
import argparse
from hashlib import sha256
import json
from pathlib import Path
import tempfile

from prepare import DISC, ROOT, Disc, digest, json_bytes, require
from trio_actions_io import KIT, sources
from neko_sprite import ROSTER

CACHE = ROOT / "target/bfe-neko-input"
MODEL = ROOT / "target/bfe-tmp/art/scale2.0x_model.json"
MANIFEST = "inputs.json"
FORMAT = "nexas.ps2-bonus/v1"


def plain(path, parent):
    require(path.is_relative_to(parent) and path == path.resolve() and not path.is_symlink(),
            f"Unexpected managed asset path: {path}")
    return path


def inputs(iso, tooru, eight, weights):
    disc = Disc(iso).path.resolve()
    # Rendering and event dependencies are pinned along with the actual base
    # bytes. A new build directory alone should never invalidate the cache.
    paths = sources(tooru)
    for name in ("WazaGroup.grp", "SeGroup.grp", "SpriteGroup.grp", "Tooru.mek",
                 "Tama02.waz", "Tama04.waz", "Laser.waz"):
        paths[name] = eight / name
    files = list(paths.values()) + [weights, ROOT / "src/main/resources/game/bsdx/spm/kou.spm",
                                   KIT.parent / "mods/phase3b_tooru/mech_config.py", KIT / "harness/PortTool.java"]
    for folder, patterns in [(Path(__file__).parent, ("neko_*.py", "trio_*.py", "prepare*.py", "upscale_meka.py")),
                             (KIT, ("bfe*.py", "bfe_waz_fields.json"))]:
        for pattern in patterns:
            files.extend(sorted(folder.glob(pattern)))
    stamp = sha256()
    for path in files:
        require(path.is_file(), f"Missing PS2 conversion input {path}")
        stamp.update(path.name.encode("utf-8") + b"\0")
        data = path.read_bytes()
        if path.suffix in (".py", ".java"):
            data = data.replace(b"\r\n", b"\n")
        stamp.update(sha256(data).digest())
    return dict(schema=FORMAT, disc=disc.name, size=disc.stat().st_size, modified=disc.stat().st_mtime_ns,
                inputs=stamp.hexdigest())


def inventory(root):
    result = {}
    for element in sorted(root.rglob("*")):
        path = plain(element, root)
        if path == root / MANIFEST or path.is_dir():
            continue
        require(path.is_file(), f"Invalid cache member {path}")
        result[path.relative_to(root).as_posix()] = digest(path.read_bytes())
    return result


def pack_inputs(scratch, folder):
    import shutil
    # Never retain the title video, extracted sheet copies, expanded graph JSON
    # or uncompressed action intermediates in the cache.
    for role in (*ROSTER, "EFFECT"):
        src = scratch / "sprites" / role.upper()
        dest = folder / "neko/sprites" / role.upper()
        dest.mkdir(parents=True)
        name = "NekoEft.spm" if role == "EFFECT" else role + ".spm"
        shutil.copyfile(src / name, dest / name)
        shutil.copytree(src / "png", dest / "png")


def prepare(iso, tooru, eight, weights, cache=CACHE):
    target = ROOT / "target"
    plain(target, ROOT)
    plain(cache, target)
    require(cache.parent == target and cache.name == "bfe-neko-input", "Unexpected PS2 cache root")
    stamp = inputs(iso, tooru, eight, weights)
    if cache.exists():
        manifest = plain(cache / MANIFEST, cache)
        old = json.loads(manifest.read_bytes())
        require(old["schema"] == FORMAT and old["files"] == inventory(cache) and len(old["files"]) > 300,
                "Preserving altered PS2 input cache. Inspect target/bfe-neko-input before rebuilding.")
        if all(old[key] == value for key, value in stamp.items()):
            print("PS2 bonus inputs verified:", len(old["files"]), flush=True)
            return
    import neko_actions
    import neko_media
    import neko_sprite
    with tempfile.TemporaryDirectory(dir=target, prefix="neko-convert-") as tmp:
        scratch = Path(tmp)
        stage = scratch / "prepared"
        sprites = scratch / "sprites"
        neko_sprite.build(iso, sprites, scratch / "sprite-build")
        neko_media.build(iso, stage / "neko/media", sprites, weights)
        neko_actions.build(iso, tooru, eight, sprites, stage / "neko/actions", scratch / "actions-build")
        pack_inputs(scratch, stage)
        stamp["files"] = inventory(stage)
        (stage / MANIFEST).write_bytes(json_bytes(stamp))
        if cache.exists():
            require(old["files"] == inventory(cache) and old == json.loads(manifest.read_bytes()),
                    "Cache changed during preparation")
            cache.rename(scratch / "previous")
        try:
            stage.rename(cache)
        except OSError:
            if (scratch / "previous").is_dir():
                (scratch / "previous").rename(cache)
            raise
        print("PS2 bonus inputs built:", len(stamp["files"]), flush=True)


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--disc", type=Path, default=DISC)
    parser.add_argument("--model", type=Path, default=MODEL)
    parser.add_argument("--tooru", type=Path, required=True)
    parser.add_argument("--eight", type=Path, required=True)
    args = parser.parse_args()
    prepare(args.disc, args.tooru.resolve(strict=True), args.eight.resolve(strict=True), args.model)
