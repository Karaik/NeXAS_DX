"""Prepare the four PS2 bonus pilots for the last, cumulative 05 pass.

Files in the disc directory, BsdxModKit and existing local resource trees
are read only. Cache only the verified deployable inputs below target.
"""
import argparse
from hashlib import sha256, file_digest
from importlib.metadata import version
import shutil
import struct
from uuid import uuid4
import json
from pathlib import Path
import tempfile

from prepare import DISC, ROOT, Disc, digest, json_bytes, require
from pilots.trio.codecs import KIT, codec_libraries, sources, tooru_config
from pilots.neko.sprites import ROSTER

CACHE = ROOT / "target/bfe-neko-input"
MODEL = ROOT / "target/bfe-tmp/art/scale2.0x_model.json"
MANIFEST = "inputs.json"
FORMAT = "nexas.ps2-bonus/v1"


def plain(path, parent):
    require(path.is_relative_to(parent) and path == path.resolve() and not path.is_symlink(),
            f"Unexpected managed asset path: {path}")
    return path


def codec_digest(classes, libraries):
    # Include nested class files and package paths. UI, tests, stage projects
    # and build timestamps cannot change a PortTool conversion.
    package = classes / "com/giga/nexas"
    folders = ("dto/bsdx", "dto/bhe", "io", "exception", "util")
    files = [p for name in folders for p in (package / name).rglob("*.class")]
    for name in ("BsdxBinService", "BheBinService"):
        files.extend((package / "service").glob(name + "*.class"))
    require(files, "Compile the DX codecs before preparing the PS2 inputs")
    stamp = sha256()
    for path in sorted(files):
        stamp.update(path.relative_to(classes).as_posix().encode() + b"\0")
        stamp.update(sha256(path.read_bytes()).digest())
    for path in libraries:
        stamp.update(path.name.encode() + b"\0")
        with path.open("rb") as stream:
            stamp.update(file_digest(stream, "sha256").digest())
    return stamp.hexdigest()


def bank_digest(path, members):
    # Read only the resource banks, never extract the disc. Size and mtime
    # alone cannot detect an in-place replacement that preserved timestamps.
    stamp = sha256()
    with path.open("rb") as stream:
        for member in sorted(members, key=lambda x: x.name):
            stamp.update(member.name.encode() + b"\0" + struct.pack("<Q", member.size))
            stream.seek(member.offset)
            remaining = member.size
            while remaining:
                chunk = stream.read(min(remaining, 1024 * 1024))
                require(chunk, "Truncated PS2 bank " + member.name)
                stamp.update(chunk)
                remaining -= len(chunk)
    return stamp.hexdigest()


def source_digest(files):
    config = tooru_config(KIT)
    stamp = sha256()
    stamp.update(config.relative_to(KIT.parent).as_posix().encode("utf-8") + b"\0")
    for path in (config, *files):
        require(path.is_file(), f"Missing PS2 conversion input {path}")
        source = Path(__file__).parent
        name = path.relative_to(source).as_posix() if path.is_relative_to(source) else path.name
        stamp.update(name.encode("utf-8") + b"\0")
        data = path.read_bytes()
        if path.suffix in (".py", ".java"):
            data = data.replace(b"\r\n", b"\n")
        stamp.update(sha256(data).digest())
    return stamp.hexdigest()


def conversion_sources(source):
    """Only production dependencies participate in the final pilot cache.

    A test edit must not cause another round of PS2 image and audio conversion.
    Include both package initializers and the shared trio converter modules.
    """
    yield from (source / n for n in ("prepare.py", "prepare_art.py", "upscale_meka.py", "neko_bundle.py",
                                    "pilots/__init__.py"))
    for package in ("neko", "trio"):
        for path in sorted((source / "pilots" / package).glob("*.py")):
            if not path.name.startswith(("test_", "verify_")):
                yield path


def inputs(iso, tooru, eight, weights):
    with Disc(iso) as image:
        disc = image.path.resolve()
        banks = bank_digest(disc, [image.files[name] for name in (
            "ALLPAC.NAM", "ALLPAC.HED", "ALLPAC.MRG", "SE_NAM.MRG", "SE.MSH",
            "SE.MSB", "VSE.AFS", "BALD_NEK.PSS")])
    # Rendering and event dependencies are pinned along with the actual base
    # bytes. A new build directory alone should never invalidate the cache.
    paths = sources(tooru)
    for name in ("WazaGroup.grp", "SeGroup.grp", "SpriteGroup.grp", "Tooru.mek",
                 "Tama02.waz", "Tama04.waz", "Laser.waz"):
        paths[name] = eight / name
    files = list(paths.values()) + [weights, ROOT / "src/main/resources/game/bsdx/spm/kou.spm",
                                   KIT / "harness/PortTool.java"]
    files.extend(conversion_sources(Path(__file__).parent))
    for pattern in ("bfe*.py", "bfe_waz_fields.json"):
        files.extend(sorted(KIT.glob(pattern)))
    for folder in (tooru, eight):
        files.extend(sorted(p for p in folder.glob("*.ogg") if p.name.upper().startswith(
            ("BFE_", "BFE3_", "BFE4_", "BFE5_"))))
    fingerprint = source_digest(files)
    ffmpeg = shutil.which("ffmpeg")
    require(ffmpeg, "ffmpeg is required for PS2 media")
    with Path(ffmpeg).open("rb") as stream:
        tools = dict(ffmpeg=file_digest(stream, "sha256").hexdigest(),
                     **{name: version(name) for name in ("numpy", "pillow", "torch")})
    return dict(schema=FORMAT, disc=disc.name, size=disc.stat().st_size, banks=banks, tools=tools,
                codecs=codec_digest(ROOT / "target/classes", codec_libraries()), inputs=fingerprint)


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
    # Never retain the title video, extracted sheet copies, expanded graph JSON
    # or uncompressed action intermediates in the cache.
    for role in (*ROSTER, "EFFECT"):
        src = scratch / "sprites" / role.upper()
        dest = folder / "neko/sprites" / role.upper()
        dest.mkdir(parents=True)
        name = "NekoEft.spm" if role == "EFFECT" else role + ".spm"
        shutil.copyfile(src / name, dest / name)
        shutil.copytree(src / "png", dest / "png")


def convert(iso, tooru, eight, weights, scratch):
    from pilots.neko import actions as neko_actions
    from pilots.neko import media as neko_media
    from pilots.neko import sprites as neko_sprite

    stage = scratch / "prepared"
    sprites = scratch / "sprites"
    neko_sprite.build(iso, sprites, scratch / "sprite-build")
    neko_media.build(iso, stage / "neko/media", sprites, weights)
    neko_actions.build(iso, tooru, eight, sprites, stage / "neko/actions", scratch / "actions-build")
    pack_inputs(scratch, stage)
    return stage


def promote(stage, cache):
    # Keep the previous generation OUTSIDE TemporaryDirectory. If both moves
    # fail (e.g. a sharing violation), its cleanup must not destroy the backup.
    backup = cache.with_name(".neko-previous-" + uuid4().hex)
    had_cache = cache.exists()
    if had_cache:
        cache.rename(backup)
    try:
        stage.rename(cache)
    except OSError:
        if had_cache:
            backup.rename(cache)
        raise
    if had_cache:
        plain(backup, cache.parent)
        previous = json.loads(plain(backup / MANIFEST, backup).read_bytes())
        require(previous["files"] == inventory(backup), "Previous cache changed, retained at " + str(backup))
        shutil.rmtree(backup)


def prepare(iso, tooru, eight, weights, cache=CACHE, *, rebuild=False):
    target = ROOT / "target"
    plain(target, ROOT)
    plain(cache, target)
    require(cache.parent == target and cache.name == "bfe-neko-input", "Unexpected PS2 cache root")
    lock = target / ".neko-input.lock"
    with lock.open("xb") as guard:
        guard.write(uuid4().bytes)
    try:
        _prepare(iso, tooru, eight, weights, cache, rebuild)
    finally:
        lock.unlink()


def _prepare(iso, tooru, eight, weights, cache, rebuild):
    target = cache.parent
    stamp = inputs(iso, tooru, eight, weights)
    old = None
    if cache.exists():
        manifest = plain(cache / MANIFEST, cache)
        old = json.loads(manifest.read_bytes())
        require(isinstance(old, dict) and old.get("schema") == FORMAT
                and old.get("files") == inventory(cache) and len(old["files"]) > 300,
                "Preserving altered PS2 input cache. Inspect target/bfe-neko-input before rebuilding.")
        if not rebuild and all(old.get(key) == value for key, value in stamp.items()):
            print("PS2 bonus inputs verified:", len(old["files"]), flush=True)
            return
    with tempfile.TemporaryDirectory(dir=target, prefix="neko-convert-") as tmp:
        stage = convert(iso, tooru, eight, weights, Path(tmp))
        require(stamp == inputs(iso, tooru, eight, weights), "PS2 inputs changed during conversion")
        stamp["files"] = inventory(stage)
        require(len(stamp["files"]) > 300, "Incomplete PS2 input generation")
        (stage / MANIFEST).write_bytes(json_bytes(stamp))
        require((old is not None) == cache.exists(), "Cache changed during preparation")
        if old is not None:
            require(old["files"] == inventory(cache) and old == json.loads(manifest.read_bytes()),
                    "Cache changed during preparation")
        promote(stage, cache)
        print("PS2 bonus inputs built:", len(stamp["files"]), flush=True)


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--disc", type=Path, default=DISC)
    parser.add_argument("--model", type=Path, default=MODEL)
    parser.add_argument("--tooru", type=Path, required=True)
    parser.add_argument("--eight", type=Path, required=True)
    parser.add_argument("--rebuild-assets", action="store_true", help="Regenerate verified PS2 assets even on a cache hit")
    args = parser.parse_args()
    prepare(args.disc, args.tooru.resolve(strict=True), args.eight.resolve(strict=True), args.model,
            rebuild=args.rebuild_assets)
