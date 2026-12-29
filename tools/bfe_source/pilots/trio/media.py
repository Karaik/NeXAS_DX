"""Rebuild Genha, Yagisawa and Bachelor menu, HUD and battle audio from SLPM-65904.

Run run.py trio sprites first. Use the same upconv_7 art weights as upscale_meka.py.
The default run checks every output. --publish creates only missing, identical-set files.
"""
import argparse
from collections import defaultdict
from dataclasses import dataclass
import json
from pathlib import Path
import re
import struct

from PIL import Image, ImageFilter, ImageOps

from prepare import (CATEGORIES, DISC, MEDIA, ROOT, Disc, cstring, decode_mzx, digest,
                     json_bytes, publish, require, transcode)
from prepare_art import bitmap, png, silhouette


OUTPUT = MEDIA / "trio/media"
SPRITES = MEDIA / "trio/sprites"
WORK = ROOT / "target/bfe-trio-tmp/media"
MODEL = ROOT / "target/bfe-tmp/art/scale2.0x_model.json"
MODEL_SHA = "8e5e66b0826607d29c038d5b8399b71fe9cc23950eb5ec57be5ab1f865f1ca31"


@dataclass(frozen=True)
class Role:
    name: str
    stand: tuple  # STANDINFO.DAT row, expected ANI stem, crop height, destination x, y, scale
    meka: tuple
    eyes: tuple  # eye centre, eye-strip width in original pilot pixels
    panel: int
    banks: tuple  # canonical alias tables, expected counts, equivalent table names
    first_afs: int
    speaker: str = ""  # The Leviathan tables are named after the machine, the clips after the pilot.
    frames: tuple = (1, 0)


ROLES = (
    Role("Genha", (2762, "GENH1B1", 260, -281, -464, 1.85),
         (2975, "STANDMEKA_GENHA01A", 340, -393, -525, 1.60), (154, 34, 86), 37,
         (("GENHA.DAT", 20, None),), 145),
    Role("Yagisawa", (2085, "YAGI1A2", 275, -234, -447, 1.68),
         (None, "MEKACG032", 390, -423, -477, 1.30), (136, 51, 96), 71,
         (("YAGISAWA.DAT", 15, "YAGISAWA_MOGI.DAT"),), 355),
    Role("Bachelor", (1704, "BACH1G1", 327, -131, -448, 1.43),
         (2972, "STANDMEKA_BACHELOR05A", 240, -340, -426, 2.00), (93, 98, 93), 3,
         (("BACHELOR.DAT", 18, None), ("BACHELOR2.DAT", 18, "BACHELOR_BOSS.DAT")), 73),
)

# The brown foreground machine in MEKACG032 matches YAGISAWA001.GRP. Omit the
# purple opponent, the field and the drones behind the pilot's left shoulder.
YAGISAWA = [
    (0, 265), (12, 249), (30, 246), (39, 224), (55, 222), (64, 210),
    (69, 200), (91, 185), (115, 174), (148, 160), (174, 149), (221, 137),
    (252, 136), (255, 144), (258, 145), (272, 141),
    (289, 140), (297, 145), (305, 162), (312, 156), (313, 143), (299, 129),
    (287, 125), (295, 101), (291, 98), (296, 84), (310, 75), (335, 67),
    (359, 66), (373, 72), (381, 80), (384, 95), (394, 73), (404, 51),
    (416, 38), (432, 29), (450, 22), (474, 20), (497, 24), (508, 33),
    (528, 54), (542, 81), (548, 100), (537, 101), (541, 132), (547, 134),
    (576, 115), (590, 109), (592, 105), (614, 107), (633, 89), (640, 90),
    (640, 480), (0, 480)
]
YAGISAWA_GAPS = [
    [(256, 150), (262, 181), (258, 185), (254, 158)],
    [(261, 267), (271, 280), (263, 302), (258, 310)]
]


def parts(raw):
    """MRG lengths wrap at 65536, including those of the outer colour planes."""
    require(raw[:6] == b"mrgd00", "Missing MRG container")
    count, = struct.unpack_from("<H", raw, 6)
    base = 8 + count * 8
    require(0 < count and base <= len(raw), "Invalid MRG table")
    for i in range(count):
        sector, extra, allocated, low = struct.unpack_from("<4H", raw, 8 + 8 * i)
        start = base + sector * 2048 + extra
        size = allocated * 2048 - ((allocated * 2048 - low) % 65536)
        require(0 < size <= len(raw) - start, "Invalid MRG member extent")
        yield raw[start:start + size]


def stand_bitmap(raw, *, overlay=False):
    """Decode the separate low-nibble-first 4-bit alpha and CSM1 colour planes."""
    mask, colour = parts(raw)
    image = bitmap(colour)
    header, *tiles = parts(mask)
    width, height, tw, th, across, down, kind, mode = struct.unpack_from("<8H", header)
    require((kind, mode) == (1, 0) and len(tiles) == across * down and len(header) >= 80
            and image.width <= width <= across * tw and image.height == height <= down * th,
            "Invalid stand opacity layout")
    alpha = Image.new("L", image.size)
    palette = [min(255, round(value * 255 / 127)) for value in header[19:80:4]]
    for index, tile in enumerate(tiles):
        packed = decode_mzx(tile)
        require(len(packed) * 2 == tw * th, "Invalid stand opacity tile")
        pixels = bytes(v for byte in packed for v in (palette[byte & 15], palette[byte >> 4]))
        alpha.paste(Image.frombytes("L", (tw, th), pixels), (index % across * tw, index // across * th))
    # Some facial overlays are rectangular and fully opaque (e.g. REIK2-1_00).
    low, high = alpha.getextrema()
    require(high == 255 and (overlay or low == 0), "Empty or opaque stand plane")
    image.putalpha(alpha)
    return image


def pose(read, info, spec):
    index, name, height, left, top, scale = spec
    sources = [name + ".BMP"]
    if index is None:
        image = silhouette(bitmap(read(sources[0])), YAGISAWA, YAGISAWA_GAPS)
    else:
        record = info[index * 256:(index + 1) * 256]
        ani_name = cstring(record[64:96]).upper()
        require(ani_name == name + ".ANI", f"Unexpected pose {index}: {ani_name}")
        ani = read(ani_name)
        require(ani[:4] == b"ANI\0" and cstring(ani[8:40]).upper() == sources[0], f"Bad pose {name}")
        width, h, centre, baseline = struct.unpack_from("<4i", ani, 56)
        image = stand_bitmap(read(sources[0]))
        require(image.size == (width, h) and baseline == 0, f"Unexpected ANI dimensions {name}")
        # A pose can have four expression or limb overlays. Positions are in
        # 640x480 screen coordinates. ANI is anchored at the bottom centre.
        for offset in range(96, 256, 40):
            layer = cstring(record[offset:offset + 32]).upper()
            if layer:
                x, y = struct.unpack_from("<2i", record, offset + 32)
                image.alpha_composite(stand_bitmap(read(layer), overlay=True), (x + centre - 320, y + h - 480))
                sources.append(layer)
    require(0 < height <= image.height, "Bad pose crop")
    cropped = image.crop((0, 0, image.width, height))
    frame = [left, top, round(image.width * scale), round(height * scale)]
    return cropped, frame, sources


def panels(role, pilot, grid):
    """Preserve the two-pixel gutters and both source rectangles in C/G/M_Kou.spm."""
    x, y = role.panel % 10 * 48, role.panel // 10 * 48
    source = grid.crop((x, y, x + 48, y + 48))
    require(source.getbbox() is not None, "Missing MEKAPNL icon")
    source = source.crop(source.getbbox())
    atlas = Image.new("RGBA", (58, 36))
    for left, w, h in ((0, 30, 34), (32, 24, 27)):
        icon = Image.new("RGBA", (w, h))
        resized = ImageOps.contain(source, (w - 2, h - 2), Image.Resampling.LANCZOS)
        icon.paste(resized, ((w - resized.width) // 2, (h - resized.height) // 2))
        halo = Image.new("RGBA", icon.size, "white")
        halo.putalpha(icon.getchannel("A").filter(ImageFilter.MaxFilter(3)).point(lambda a: a // 2))
        atlas.paste(Image.alpha_composite(halo, icon), (left, 0))
    images = {"C_" + role.name.upper() + ".png": atlas}
    for prefix, w, h in (("MG", 51, 20), ("SG", 35, 15), ("M", 92, 36)):
        x, y, sw = role.eyes
        if prefix == "M":
            y += 7
            sw += 18
        sh = round(sw * h / w)
        left, top = x - sw // 2, y - sh // 2
        face = pilot.crop((left, top, left + sw, top + sh))
        if role.name != "Bachelor":
            face = ImageOps.mirror(face)
        strip = face.resize((w, h), Image.Resampling.LANCZOS)
        if prefix == "M":
            strip = strip.point([i // 2 for i in range(256)] * 3 + list(range(256)))
        page = Image.new("RGBA", (w + 2, h + 2))
        page.paste(strip)
        images[f"{prefix}_{role.name}.png"] = page
    return images


def sprite_pose(role, root, frame):
    name = role.name.lower()
    directory = root / name.upper()
    sprite = json.loads((directory / f"{name}.spr.json").read_bytes())
    chips = sprite["frames"][frame]["parts"]
    require(chips, f"Missing sprite {name}/{frame}")
    index = chips[0]["image"]
    require(0 <= index < len(sprite["images"]), f"Unexpected sheet {name}/{frame}")
    atlas_name = sprite["images"][index]
    require(re.fullmatch(r"[a-z0-9_]+", atlas_name), f"Invalid sprite sheet {atlas_name}")
    with Image.open(directory / "source" / f"{atlas_name}.png") as atlas:
        # Tukina's diagonal pose has a second 8x8 chip below the main rectangle.
        left, top, right, bottom = zip(*(c["dst"] for c in chips))
        pose = Image.new("RGBA", (max(right) - min(left), max(bottom) - min(top)))
        for chip in chips:
            l, t, r, b = chip["src"]
            x, y, x2, y2 = chip["dst"]
            require(chip["image"] == index and not chip["mirror"] and 0 <= l < r <= atlas.width
                    and 0 <= t < b <= atlas.height and (r - l, b - t) == (x2 - x, y2 - y),
                    f"Unexpected sprite {name}/{frame}")
            pose.alpha_composite(atlas.crop((l, t, r, b)).convert("RGBA"), (x - min(left), y - min(top)))
        require(pose.getbbox() is not None, f"Missing pose {name}/{frame}")
        return pose, atlas_name.upper() + ".GRP"


def thumbnails(role, root=SPRITES):
    images = {}
    for i, (frame, width) in enumerate(zip(role.frames, (72, 80), strict=True), 1):
        pose, _ = sprite_pose(role, root, frame)
        icon = ImageOps.contain(pose.crop(pose.getbbox()), (width - 4, 88), Image.Resampling.LANCZOS)
        page = Image.new("RGBA", (width, 96))
        page.paste(icon, ((width - icon.width) // 2, 91 - icon.height))
        images[f"s_{role.name.lower()}_{i}.png"] = page
    return images


def art(role, read, weights, sprites=SPRITES, *, meka_pose=None):
    from upscale_meka import upscale

    info = read("STANDINFO.DAT")
    pilot, stand_rect, stand_files = pose(read, info, role.stand)
    if meka_pose is None:
        machine, meka_rect, meka_files = pose(read, info, role.meka)
    else:
        machine, meka_rect, meka_files = meka_pose
    images = panels(role, pilot, bitmap(read("MEKAPNL.GRP")))
    images.update(thumbnails(role, sprites))
    if role.name == "Bachelor":
        pilot = ImageOps.mirror(pilot)
    images[role.name.upper() + "_STAND.png"] = upscale(pilot, weights)
    images[role.name.upper() + "_MEKA.png"] = upscale(machine, weights)
    meta = dict(stand=stand_rect, meka=meka_rect, standSources=stand_files, mekaSources=meka_files,
                panel=role.panel, frames=list(role.frames))
    return {name: png(image) for name, image in images.items()}, meta


def afs_members(disc, roles=ROLES):
    afs = disc.files["VSE.AFS"]
    sig, count = struct.unpack("<4sI", disc.read(afs.child("header", 0, 0, 8)))
    require(sig == b"AFS\0", "Expected VSE.AFS")
    table = disc.read(afs.child("offsets", 0, 8, 8 * (count + 1)))
    names = disc.read(afs.child("names", 0, *struct.unpack_from("<II", table, 8 * count)))
    aliases = disc.aliases()
    require(len(names) == count * 48 and len(aliases) >= count, "VSE alias/name count mismatch")
    by_alias = defaultdict(list)
    speakers = (re.escape((role.speaker or role.name).upper()) for role in roles)
    pattern = re.compile("(" + "|".join(speakers) + r")\d{4}")
    for i in range(count):
        if not pattern.fullmatch(aliases[i]):
            continue
        name = cstring(names[48 * i:48 * i + 32])
        member = afs.child(name, i, *struct.unpack_from("<II", table, 8 * i))
        by_alias[aliases[i]].append(member)
    return by_alias


def voices(role, read, disc, members):
    speaker = role.speaker or role.name
    clips, files, aliases, mirrors = [], {}, set(), {}
    for bank, expected, other in role.banks:
        data = read(bank)
        require(len(data) == 12 * 4 * 32, f"Unexpected alias table {bank}")
        if other:
            require(read(other) == data, f"Unmapped alternate bank {other}")
            mirrors[other] = bank
        before = len(aliases)
        for slot, (row,) in enumerate(struct.iter_unpack("32s", data)):
            if not row[0]:
                continue
            alias = cstring(row)
            key = Path(alias).stem.upper()
            require(re.fullmatch(speaker.upper() + r"\d{4}", key) and key not in aliases,
                    f"Unexpected slot {bank}/{slot}: {alias}")
            aliases.add(key)
            pair = members.get(key, [])
            require(len(pair) == 2, f"Expected two VSE recordings for {alias}")
            category, choice = divmod(slot, 4)
            # Use physical order. Both Bachelor0901 and Bachelor0911 have two
            # recordings with exactly the same AFS filename.
            for variant, member in enumerate(pair):
                suffix = r"(?:_?[AB])?" if variant else ""
                require(re.fullmatch(key + suffix + r"\.ADX", member.name.upper()),
                        f"VSE alias mismatch {key}/{member.name}")
                adx = disc.read(member)
                ogg, seconds = transcode(adx)
                audio = f"{speaker}{key[-4:]}_v{variant}.ogg"
                files[audio] = ogg
                clips.append(dict(audio=audio, bank=bank, category=category, event=CATEGORIES[category],
                                  choice=choice, variant=variant, alias=alias, adx=member.name, afs=member.index,
                                  seconds=seconds, sourceSha=digest(adx), oggSha=digest(ogg)))
        require(len(aliases) - before == expected, f"Incomplete alias bank {bank}")
    expected_afs = list(range(role.first_afs, role.first_afs + len(aliases) * 2))
    require(sorted(c["afs"] for c in clips) == expected_afs and len(files) == len(expected_afs)
            and aliases == {key for key in members if key.startswith(speaker.upper())},
            f"Incomplete VSE join {role.name}")
    return files, dict(clips=clips, equivalentBanks=mirrors)


def reader(disc):
    rows = defaultdict(list)
    for entry in disc.allpac():
        rows[entry.name].append(entry)

    def read(name):
        require(len(rows[name]) == 1, f"Missing or ambiguous ALLPAC name {name}")
        return disc.read(rows[name][0])

    return read


def gather(disc, model, *, roles=ROLES, sprites=SPRITES, voice_reader=voices, art_reader=art):
    import torch

    torch.set_num_threads(3)
    data = model.read_bytes()
    require(digest(data) == MODEL_SHA, "Expected upconv_7 art scale2.0x_model.json")
    weights = json.loads(data)
    output = {}
    read = reader(disc)
    members = afs_members(disc, roles)
    for role in roles:
        pictures, layout = art_reader(role, read, weights, sprites)
        audio, index = voice_reader(role, read, disc, members)
        require(len(pictures) == 8, f"Missing images for {role.name}")
        hashes = {name: digest(raw) for name, raw in pictures.items()}
        meta = dict(role=role.name, disc="SLPM-65904", **layout, images=hashes, **index)
        assets = {**pictures, **audio, "media.json": json_bytes(meta)}
        output.update({f"{role.name}/{name}": raw for name, raw in assets.items()})
        print(f"{role.name}: {len(pictures)} images, {len(audio)} verified Ogg Vorbis recordings", flush=True)
    return output


def main(description=__doc__, output=OUTPUT, build=gather):
    parser = argparse.ArgumentParser(description=description)
    parser.add_argument("--disc", type=Path, default=DISC)
    parser.add_argument("--model", type=Path, default=MODEL)
    operation = parser.add_mutually_exclusive_group()
    operation.add_argument("--publish", action="store_true")
    operation.add_argument("--check", action="store_true", help="Verify without writing (default)")
    args = parser.parse_args()
    with Disc(args.disc) as disc:
        files = build(disc, args.model)
    missing = publish(output, files, check=not args.publish)
    print(f"{missing} {'created' if args.publish else 'missing'} under {output}")
    return int(bool(missing) and not args.publish)


if __name__ == "__main__":
    raise SystemExit(main())
