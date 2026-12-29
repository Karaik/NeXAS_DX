"""Bind two BHE Hell Gate arenas to DX assets, without copying or editing a game."""
from contextlib import ExitStack
from pathlib import Path
import struct

from pac import Archive, require
from prepare_named import checked
from campaign import maps
import named


GATES = {506: "bhe_mapB06_HellGate02", 507: "bhe_mapB06_HellGate03"}
ROADARK = 35
# MapObj.waz uses the same ROADARK security apparatus in both games. BHE's
# group item lost a word on conversion. The DX tuple is page, WAZ, action, flag.
BHE_ITEM = struct.pack("<5I", 1, 0, 0, 8, 148)
DX_ITEM = struct.pack("<5I", 1, 43, 8, 107, 1)


def bind_roadark(data: bytes) -> bytes:
    """Retain the arena name and geometry. Copy one native object's full preload table."""
    rows = {index: (resource, occupied, span)
            for index, resource, occupied, _, span in maps.map_rows(data, body=True)
            if index in (*GATES, ROADARK)}
    require(rows.keys() == {*GATES, ROADARK}, "Missing Hell Gate or ROADARK map")
    for index, name in GATES.items():
        require(rows[index][0] == name.casefold(), f"Unexpected resource at map {index}")
    name, occupied, (src, end) = rows[ROADARK]
    require(name == "maproadark_l01" and occupied and data.startswith(DX_ITEM, src),
            "DX map 35 no longer binds ROADARK action 107")
    require(not rows[507][1] and maps.uint(data, rows[507][2][0]) == 0, "Unexpected HellGate03 object bank")
    lo, hi = rows[506][2]
    native = data[src:end]
    if data[lo:hi] == native:
        return data
    require(data.startswith(BHE_ITEM, lo) and rows[506][1], "Unknown HellGate02 object data")
    return data[:lo] + native + data[hi:]


def verify_gate_pack(patch):
    """Legacy 112-arena packs have neither overlay. A partial upgrade is an error."""
    extra = {name.casefold() + ".map" for name in GATES.values()}
    for stem in GATES.values():
        extra.update((prefix + stem + extension).casefold()
                     for prefix, extension in (("R_", ".spm"), ("R_", ".png"), ("S_", ".png")))
    if not extra.intersection(patch.members):
        return False
    require(extra <= patch.members.keys(), "Incomplete Hell Gate map or radar overlay")
    groups = patch.read(maps.MAP_GROUP)
    require(groups == bind_roadark(groups), "Unbound HellGate02 object")
    return True


def _read(source, name):
    """Flat filenames only. A source may be outside the repository but is never written."""
    path = source / name
    require(path.parent == source and path.is_file() and path.absolute() == path.resolve(),
            f"Missing or redirected BHE resource {name}")
    return path.read_bytes()


def _radar(source, resource):
    stem = resource[4:]
    sprite = _read(source, f"R_{stem}.spm")
    require(sprite.startswith(b"SPM VER-2.00\0") and struct.unpack_from("<II", sprite, 13) == (1, 2),
            f"Unexpected radar SPM {stem}")
    width, height = struct.unpack_from("<II", sprite, 21)
    # This one-page, two-chip SPM has no hit boxes. Only its paired image names change.
    require(maps.uint(sprite, 57) == 0 and maps.uint(sprite, 173) == 2, f"Bad radar chip table {stem}")
    original = b""
    renamed = b""
    output = {}
    for prefix, inset in (("R_", 0), ("S_", 4)):
        old = f"{prefix}{stem}.png"
        new = f"{prefix}{resource}.png"
        png = _read(source, old)
        require(len(png) >= 24 and png.startswith(b"\x89PNG\r\n\x1a\n")
                and struct.unpack_from(">II", png, 16) == (width - inset, height - inset),
                f"Bad radar dimensions for {old}")
        output[new] = png
        original += old.encode("cp932") + b"\0"
        renamed += new.encode("cp932") + b"\0"
    require(sprite.startswith(original, 177), f"Unexpected radar image table for {stem}")
    output[f"R_{resource}.spm"] = sprite[:177] + renamed + sprite[177 + len(original):]
    return output


def collect(game: Path, source: Path) -> dict[str, bytes]:
    """Return only the necessary 05 overrides. Do not repair unrelated missing optional images."""
    game, source = checked(Path(game).absolute()), Path(source).absolute()
    require(source.is_dir() and source.resolve() == source, "Choose a local BHE media directory")
    with ExitStack() as stack:
        first, *later, patch = (Archive(checked(game / name), stack)
                                for name in (*named.RENAMES.values(), named.PATCH))
        members = {key: pack for pack in (first, *later, patch) for key in pack.members}
        result = {"MapGroup.grp": bind_roadark(patch.read(maps.MAP_GROUP))}
        for index, resource in GATES.items():
            name = resource + ".map"
            key = name.casefold()
            require(key in first.members and ("t_" + resource + ".bmp").casefold() in first.members,
                    f"Missing source arena or thumbnail {resource}")
            foreground, sprite, slots, fixed = maps.map_resources(first.read(key), first, lotus=index == 507)
            require(slots == [1] and foreground in first.members and fixed, f"Invalid Hell Gate layers: {name}")
            require((not sprite if index == 506 else sprite == "bhe_設置物.spm"),
                    f"Unexpected sprite layer in {resource}")
            for texture in (foreground, "bhe_背景：b06_010.png", "bhe_mapb06_hellgate_bk .png"):
                require(texture in members and members[texture].read(texture) == _read(source, texture[4:]),
                        f"Unexpected arena texture {texture}")
            if sprite:
                spm = members[sprite].read(sprite)
                require(maps.uint(spm, spm.index(0) + 1) > 367, "Missing HellGate03 object page 367")
                for image in maps.sprite_images(spm):
                    require(image in members and members[image].read(image) == _read(source, image),
                            f"Missing HellGate03 sprite image {image}")
            result[name] = bytes(fixed)
            result.update(_radar(source, resource))
        # Never silently discard a hand-edited map when updating an older installation.
        changes = {}
        for name, blob in result.items():
            key = name.casefold()
            if key in patch.members:
                old = patch.read(key)
                if old == blob:
                    continue
                require(key == maps.MAP_GROUP, f"Conflicting Hell Gate overlay: {name}")
            changes[name] = blob
        return changes
