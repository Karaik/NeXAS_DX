"""Build a local resource override or refresh initializer pairs from the installed release.

  python -B tools/bfe_delivery/bhe_init.py prepare --actor tsukuyomi
  # Edit the exported DX files in the printed edit directory.
  python -B tools/bfe_delivery/bhe_init.py pack --actor tsukuyomi
  # For one existing media file, replace --actor tsukuyomi with --asset NAME.png.

  python -B tools/bfe_delivery/bhe_init.py prepare
  # Java reads target/bhe-init-build/inputs and writes only the 18 files in patched.
  python -B tools/bfe_delivery/bhe_init.py pack

For the twenty-actor lines pass, use --lines on both commands. It uses
lines-inputs and lines-patched, keeping the previous eighteen-file builds intact.

Pass the printed build.json to named.py inspect/generate. Both banks still need
their own isolated acceptance cases. This script never edits the installation.
"""
import argparse
from collections import Counter
from contextlib import ExitStack
from hashlib import sha256
import heapq
import os
from pathlib import Path, PureWindowsPath
import struct
import subprocess
import sys
import tempfile
import zlib

import named
import publish as base
from pac import Archive, ENTRY, require
from prepare_named import checked


ACTORS = "tsukuyomi yuri freja nagi misaki naoto katou wilhelm motoki".split()
PATCHES = {f"{actor}.{ext}" for actor in ACTORS for ext in ("mek", "waz")}
INPUTS = PATCHES | {actor + ".spm" for actor in ACTORS} | {
    "batvoice.grp", "spritegroup.grp", "segroup.grp", "weaponequip.dat"}
EXTRA = "akao sou tooru genha yagisawa bachelor quwon ayane tukina leviathan leviathan2".split()
LINE_PATCHES = PATCHES | {name + ".waz" for name in EXTRA} | {"赤緒.waz"}
LINE_INPUTS = INPUTS | LINE_PATCHES | {name + ".mek" for name in EXTRA}
SCHEMA = "nexas.bhe-initializers/v1"


def original_pair():
    root = base.RELEASE
    pair = (root / "game" / named.PATCH, root / named.PATCH)
    return pair[::-1] if named.alternate_active() else pair


def effective(required=INPUTS):
    """Read the default bank in increasing precedence, retaining original filename case."""
    assets = {}
    game = base.RELEASE / "game"
    paths = [game / name for name in named.RENAMES.values() if name != named.VOICE]
    with ExitStack() as stack:
        for path in (*paths, original_pair()[0]):
            archive = Archive(checked(path), stack)
            for key in archive.members.keys() & required:
                assets[key] = (archive.members[key][0], archive.read(key))
    require(assets.keys() == required, f"Missing installed resources {sorted(required - assets.keys())}")
    if "赤緒.waz" in required:
        require(assets["akao.waz"][1] == assets["赤緒.waz"][1], "Installed Akao.waz and 赤緒.waz differ")
    return assets


def flat(folder, allowed):
    files = {}
    for path in checked(folder).iterdir():
        key = path.name.casefold()
        require(key in allowed and key not in files and checked(path).is_file()
                and path.stat().st_nlink == 1 and path.stat().st_size, f"Unexpected initializer file {path}")
        files[key] = path.read_bytes()
    return files


def inputs(*, create, lines=False):
    folder = checked(named.INIT / ("lines-inputs" if lines else "inputs"))
    required = LINE_INPUTS if lines else INPUTS
    expected = effective(required)
    if create:
        folder.mkdir(parents=True, exist_ok=True)
    files = flat(folder, required)
    for key, data in files.items():
        require(data == expected[key][1], f"Stale initializer input {key}")
    missing = required - files.keys()
    require(create or not missing, f"Missing initializer inputs {sorted(missing)}")
    for key in sorted(missing):
        name, blob = expected[key]
        with checked(folder / name).open("xb") as stream:
            stream.write(blob)
    require(flat(folder, required) == {k: v[1] for k, v in expected.items()}, "Initializer input changed")
    return expected


def prepare(*, lines=False):
    named.check_installed()
    inputs(create=True, lines=lines)
    return named.INIT / ("lines-inputs" if lines else "inputs")


def encode_directory(data):
    """NeXAS stores an inverted, MSB-first Huffman tree followed by its bitstream."""
    heap = [(count, symbol) for symbol, count in Counter(data).items()]
    heapq.heapify(heap)
    nodes, codes = {}, {}
    while len(heap) > 1:
        a, left = heapq.heappop(heap)
        b, right = heapq.heappop(heap)
        node = 256 + len(nodes)
        nodes[node] = (left, right)
        heapq.heappush(heap, (a + b, node))

    def tree(node, prefix):
        if node < 256:
            codes[node] = prefix
            return f"0{node:08b}"
        left, right = nodes[node]
        return "1" + tree(left, prefix + "0") + tree(right, prefix + "1")

    bits = tree(heap[0][1], "") + "".join(codes[value] for value in data)
    bits += "0" * (-len(bits) % 8)
    return bytes(255 ^ int(bits[i:i + 8], 2) for i in range(0, len(bits), 8))


def stored(archive, key):
    _, offset, _, size = archive.members[key]
    archive.stream.seek(offset)
    data = archive.stream.read(size)
    require(len(data) == size, f"Truncated original {key}")
    return data


def overlay(source, destination, replacements):
    """Keep the original compressed payload for every unchanged member."""
    with ExitStack() as stack, destination.open("xb") as out:
        old = Archive(checked(source), stack)
        keys = sorted(old.members.keys() | replacements.keys())
        out.write(struct.pack("<4sII", b"PAC\0", len(keys), 4))
        directory = bytearray()
        for key in keys:
            if key in replacements and (key not in old.members or old.read(key) != replacements[key][1]):
                name, blob = replacements[key]
                size = len(blob)
                data = zlib.compress(blob)
                if len(data) >= size:
                    data = blob
            else:
                name, _, size, _ = old.members[key]
                data = stored(old, key)
            directory.extend(ENTRY.pack(name.encode("cp932"), out.tell(), size, len(data)))
            out.write(data)
        encoded = encode_directory(directory)
        out.write(encoded)
        out.write(struct.pack("<I", len(encoded)))


def local_keys(scope):
    if scope.endswith((".png", ".ogg", ".wav")):
        reserved = os.path.isreserved(scope) if hasattr(os.path, "isreserved") else PureWindowsPath(scope).is_reserved()
        require(PureWindowsPath(scope).name == scope and ":" not in scope and not reserved,
                "Expected one existing media filename")
        return {scope}
    require(scope in ACTORS + EXTRA, f"Unknown actor {scope}")
    keys = {scope + ".mek", scope + ".waz"}
    # 赤緒机体使用原版的 SPM，两个 WAZ 文件名都要覆盖。
    if scope != "akao":
        keys.add(scope + ".spm")
    return keys


def local_inputs(scope, *, create):
    keys = local_keys(scope)
    if scope == "akao":
        keys.add("赤緒.waz")
    baseline = effective(keys)
    folder = checked(named.INIT / "local" / scope)
    original, work = checked(folder / "original"), checked(folder / "edit")
    visible = local_keys(scope)
    if create and not folder.exists():
        folder.parent.mkdir(parents=True, exist_ok=True)
        with tempfile.TemporaryDirectory(dir=folder.parent) as tmp:
            staged = Path(tmp) / scope
            for name in ("original", "edit"):
                (staged / name).mkdir(parents=True)
                for key in sorted(visible):
                    (staged / name / key).write_bytes(baseline[key][1])
            staged.rename(folder)
    require(flat(original, visible) == {k: baseline[k][1] for k in visible},
            f"Installed {scope} changed. Preserve your edits before re-exporting.")
    return baseline, work


def prepare_local(scope):
    named.check_installed()
    return local_inputs(scope, create=True)[1]


def check_actor(scope):
    env = dict(os.environ, NEXAS_LOCAL_ACTOR=scope)
    subprocess.run(["pwsh", "-NoProfile", "-File", str(base.ROOT / "tools/Invoke-BheChecks.ps1"),
                    "-Test", "ActorUpdateTest#validateEdit"], env=env, cwd=base.ROOT,
                   stdout=sys.stderr, check=True)


def validate_media(name, original, edited):
    if name.endswith(".png"):
        from io import BytesIO
        from PIL import Image
        with Image.open(BytesIO(original), formats=["PNG"]) as source, Image.open(BytesIO(edited), formats=["PNG"]) as image:
            require(source.size == image.size, "Changing dimensions requires a full build")
            image.load()
    else:
        # Keep the original container and verify the whole audio stream without writing files.
        fmt = name.rsplit(".", 1)[1]
        subprocess.run(["ffmpeg", "-v", "error", "-xerror", "-protocol_whitelist", "pipe", "-f", fmt,
                        "-i", "pipe:0", "-map", "0:a:0", "-f", "null", "-"], input=edited, check=True)


def pack_local(scope, *, validate=check_actor):
    previous = named.check_installed()
    baseline, work = local_inputs(scope, create=False)
    content = flat(work, local_keys(scope))
    require(content.keys() == local_keys(scope), "Missing scope files")
    changes = {key: data for key, data in content.items() if data != baseline[key][1]}
    if not changes:
        return None
    if scope in ACTORS + EXTRA:
        validate(scope)
    else:
        validate_media(scope, baseline[scope][1], changes[scope])
    require(flat(work, local_keys(scope)) == content, "Files changed during validation")
    require(flat(work.parent / "original", local_keys(scope)) == {k: baseline[k][1] for k in content},
            "Source files changed during validation")
    if "akao.waz" in changes:
        changes["赤緒.waz"] = changes["akao.waz"]
    return write_pair(previous, baseline, changes, scope)


def verify_pair(folder, previous, patches, actor=None):
    """Constrain both archives to the prior receipt plus one exact set of hashes."""
    if actor is None:
        require(patches.keys() in (PATCHES, LINE_PATCHES), "Unexpected initializer update set")
    else:
        allowed = local_keys(actor)
        if actor == "akao" and "akao.waz" in patches:
            allowed.add("赤緒.waz")
            require("赤緒.waz" in patches, "Missing Akao alias")
        require(patches and patches.keys() <= allowed, "Unexpected local update set")
    if "赤緒.waz" in patches:
        require(patches["akao.waz"] == patches["赤緒.waz"], "Akao.waz and 赤緒.waz differ")
    update = previous["eightUpdate"]
    expected = update["members"] | patches
    require(update["alternateVoiceSha256"] != expected["batvoice.grp"], "Identical installed voice banks")
    for i, original in enumerate(original_pair()):
        target = (folder / "alternate" if i else folder) / named.PATCH
        with ExitStack() as stack:
            old = Archive(checked(original), stack)
            new = Archive(checked(target), stack)
            require(old.members.keys() == update["members"].keys() and new.members.keys() == expected.keys(),
                    "Unexpected 05 member set")
            for key, digest in expected.items():
                if i and key == "batvoice.grp":
                    digest = update["alternateVoiceSha256"]
                if key not in patches:
                    require(old.members[key][0] == new.members[key][0] and stored(old, key) == stored(new, key),
                            f"Unrelated 05 member changed: {key}")
                require(sha256(new.read(key)).hexdigest() == digest, f"Changed 05 member {key}")
    return dict(sorted(expected.items())), update["alternateVoiceSha256"]


def run_name(identity):
    prefix = "run_b2_" if identity["patched"].keys() == LINE_PATCHES else "run_b1_"
    if "actor" in identity:
        prefix = "run_local_"
    return prefix + sha256(base.jsonbytes(identity)).hexdigest()[:24]


def description(run, folder, identity):
    game = base.RELEASE / "game"
    main, alt = run / named.PATCH, run / "alternate" / named.PATCH
    kind = "bhe-init"
    if "actor" in identity:
        kind = "actor" if identity["actor"] in ACTORS + EXTRA else "media"
    return dict(schema=SCHEMA, buildRoot=str(run), packageKind=kind, identity=identity,
                exe=str(game / base.EXE), exeSha256=base.record(game / base.EXE)["sha256"],
                pac=str(main), pacSha256=base.record(folder / named.PATCH)["sha256"],
                alternateVoicePac=str(alt), alternateVoiceSha256=base.record(folder / "alternate" / named.PATCH)["sha256"])


def inspect(build, previous):
    """An independent refresh receipt requires no original Java build tree."""
    data = base.load(checked(build))
    identity = data["identity"]
    run = build.parent
    require(run == named.INIT / "runs" / run_name(identity) and build.name == base.BUILD
            and identity["previous"] == base.record(base.RELEASE / base.BUILD)
            and data == description(run, run, identity),
            "Stale or changed incremental build")
    src = {k: checked(Path(data[k])) for k in ("exe", "pac", "alternateVoicePac")}
    src["config"] = checked(base.RELEASE / "game" / named.CONFIG)
    named.check_system_pair(src["pac"], src["alternateVoicePac"])
    members, alternate = verify_pair(run, previous, identity["patched"], identity.get("actor"))
    return previous, src, members, alternate


def pack(*, lines=False):
    previous = named.check_installed()
    baseline = inputs(create=False, lines=lines)
    allowed = LINE_PATCHES if lines else PATCHES
    patched = flat(named.INIT / ("lines-patched" if lines else "patched"), allowed)
    require(patched.keys() == allowed, f"Missing patched files {sorted(allowed - patched.keys())}")
    if lines:
        require(patched["akao.waz"] == patched["赤緒.waz"], "Akao.waz and 赤緒.waz differ")
    return write_pair(previous, baseline, patched)


def write_pair(previous, baseline, patched, actor=None):
    replacements = {key: (baseline[key][0], data) for key, data in patched.items()}
    identity = dict(previous=base.record(base.RELEASE / base.BUILD),
                    patched={k: sha256(patched[k]).hexdigest() for k in sorted(patched)})
    if actor is not None:
        identity["actor"] = actor
    run = checked(named.INIT / "runs" / run_name(identity))
    build = run / base.BUILD
    if run.exists():
        inspect(build, previous)
        return build
    run.parent.mkdir(parents=True, exist_ok=True)
    with tempfile.TemporaryDirectory(dir=run.parent) as temp:
        folder = checked(Path(temp) / run.name)
        (folder / "alternate").mkdir(parents=True)
        main, alt = original_pair()
        overlay(main, folder / named.PATCH, replacements)
        overlay(alt, folder / "alternate" / named.PATCH, replacements)
        verify_pair(folder, previous, identity["patched"], actor)
        data = description(run, folder, identity)
        require(identity["previous"] == base.record(base.RELEASE / base.BUILD), "Installed receipt changed")
        base.write_once(folder / base.BUILD, base.jsonbytes(data))
        folder.rename(run)
    return build


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("action", choices=("prepare", "pack"))
    mode = parser.add_mutually_exclusive_group()
    mode.add_argument("--lines", action="store_true", help="Use the separate twenty-actor lines build")
    mode.add_argument("--actor", type=str.lower, choices=ACTORS + EXTRA)
    mode.add_argument("--asset", type=str.casefold, help="One existing PNG, OGG or WAV filename")
    args = parser.parse_args()
    if args.actor or args.asset:
        if args.asset:
            require(args.asset.endswith((".png", ".ogg", ".wav")), "Expected a PNG, OGG or WAV filename")
        scope = args.actor or args.asset
        value = prepare_local(scope) if args.action == "prepare" else pack_local(scope)
        print(value or "No differences. Both installed banks remain unchanged.")
    else:
        print(prepare(lines=args.lines) if args.action == "prepare" else pack(lines=args.lines))
