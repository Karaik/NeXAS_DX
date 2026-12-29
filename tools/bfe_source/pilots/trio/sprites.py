"""Convert the SLPM-65904 five mech SPR/MZX pairs and shared effects into DiveX sprites.

Run with python -B tools/bfe_source/run.py trio sprites. Inputs are the local disc, the
repository's original kou.spm and the BsdxModKit tools. The intermediate SPR JSON
retains all 512 source slots, frame numbers and hit indices. DX uses 60 + slot for
the main form, 256 + slot for its other form and unshifted slots for TrioEft.
"""
import argparse
from collections import defaultdict
from contextlib import contextmanager
from copy import deepcopy
from io import BytesIO
import json
import os
from pathlib import Path
import re
import shutil
import struct
import sys
from tempfile import TemporaryDirectory

import numpy as np
from PIL import Image

from prepare import DISC, MEDIA, ROOT, SECTOR, Disc, decode_mzx, digest, json_bytes, require


TEMP = ROOT / "target/bfe-trio-tmp/sprite"
OUT = MEDIA / "trio/sprites"
KIT = Path(os.environ.get("BSDX_MOD_KIT", ROOT.parent / "BsdxModKit")) / "tools"
KOU = ROOT / "src/main/resources/game/bsdx/spm/kou.spm"
MAIN = {"GENHA": "Genha", "YAGISAWA": "Yagisawa", "BACHELOR": "Bachelor", "EFFECT": "TrioEft"}
VARIANT = {"YAGISAWA": "YAGISAWA_MOGI", "BACHELOR": "BACHELOR_BOSS"}
SKILL = 60
OTHER = 256


def split_mrg(data):
    """MRG lengths only store the low 16 bits. Offsets are relative to the table end."""
    magic, count = struct.unpack_from("<6sH", data)
    base = 8 + 8 * count
    require(magic == b"mrgd00" and 0 < count and base <= len(data), "Bad sprite MRG table")
    previous = base
    pieces = []
    for i, (sector, skip, pages, low) in enumerate(struct.iter_unpack("<4H", data[8:base])):
        start = base + sector * SECTOR + skip
        capacity = pages * SECTOR - skip
        size = capacity - ((capacity - low) & 65535)
        require(skip < SECTOR and start >= previous and 0 < size <= len(data) - start
                and size >= capacity - SECTOR, f"Bad sprite MRG member {i}")
        previous = start + size
        pieces.append(data[start:previous])
    return pieces


def parse_sprite(name, index, mzx):
    """Produce the bfe_spr and bfe2bsdx_effspr parser layout, including its shifted flags."""
    require(len(index) >= 516 and index[-515] == 0, f"Invalid {name}.SPR")
    count, = struct.unpack_from("<H", index)
    images = index[2:-515].decode("cp932").split("\0")
    require(count == len(images) and all(re.fullmatch(r"[a-z0-9_]+", n) for n in images),
            f"Bad {name} sheet names")
    frame_count, = struct.unpack_from("<H", index, len(index) - 514)
    act, chp, dat, hit, directory = split_mrg(decode_mzx(mzx))
    expected = "".join(f"{name.lower()}.{ext}\r\n" for ext in ("act", "chp", "dat", "hit", "lst"))
    require(directory == expected.encode("ascii"), f"Wrong {name} sprite directory")
    require(len(dat) == frame_count * 24 and len(act) == sum(index[-512:]) * 8, f"Bad {name} SPR counts")
    frames, anims = [], []
    parts = list(struct.iter_unpack("<H8hH", chp))
    rects = list(struct.iter_unpack("<4h", hit))
    part_pos = hit_pos = 0
    part_base = hit_base = None
    for i, row in enumerate(struct.iter_unpack("<HHIHB5sII", dat)):
        n, flag, pad, flip, hits, slots, part_ptr, hit_ptr = row
        # DAT contains build-time pointers. Only their differences are meaningful.
        if part_base is None and n:
            part_base = part_ptr
        if hit_base is None and hits:
            hit_base = hit_ptr
        require((not n or part_ptr == part_base + part_pos * 20) and
                (not hits or hit_ptr == hit_base + hit_pos * 8), f"Bad {name} DAT offsets in frame {i}")
        require(pad == 0 and flip <= 3 and hits <= 32 and (not flag or name == "EFFECT"),
                f"Bad {name} DAT fields in frame {i}")
        require(part_pos + n <= len(parts) and hit_pos + hits <= len(rects), f"Truncated {name} frame {i}")
        # Small lists name their slots explicitly. With six or more live boxes the
        # table instead runs through the highest slot, including unused zero records.
        ids = slots[:hits] if hits <= 5 else range(hits)
        require(all(s < 32 for s in ids) and len(set(ids)) == hits and not any(slots[hits:])
                and (hits <= 5 or not any(slots)), f"Invalid {name} hit indices in frame {i}")
        frame_rects = {s: rects[hit_pos + j] for j, s in enumerate(ids) if any(rects[hit_pos + j])}
        hit_pos += hits
        chips = []
        flags = 0
        for j in range(n):
            part = parts[part_pos]
            part_pos += 1
            require(part[0] < count, f"Bad image in {name} frame {i}")
            # The PC tool's true_layout reads the previous chip's flags at this
            # chip's drawAttr and the last chip's flags from the frame's attr.
            chips.append(dict(image=part[0], mirror=flip if not j else 0, drawAttr=flags,
                              unk=0x12, dst=part[1:5], src=part[5:9]))
            flags = part[9]
        frame = dict(unk=0, parts=chips, attr=flags, rects=frame_rects)
        if name == "EFFECT":
            frame["flag"] = flag
        frames.append(frame)
    require((part_pos, hit_pos) == (len(parts), len(rects)), f"Incomplete {name} DAT")
    patterns = iter(struct.iter_unpack("<HHi", act))
    for size in index[-512:]:
        slot = []
        for _ in range(size):
            page, wait, unknown = next(patterns)
            require(page + (0 if name == "EFFECT" else 7) < frame_count, f"Invalid {name} ACT base")
            slot.append(dict(frame=page, wait=wait, unk=unknown))
        anims.append(slot)
    return dict(images=images, frames=frames, anims=anims)


def decode_tile(raw, width, height, palette=None):
    """Decode a VQ 2x2 vector tile, or a shared 4-bit/8-bit indexed PS2 tile."""
    data = np.frombuffer(raw, np.uint8)
    if palette is None:
        require((width, height, len(data)) == (128, 128, 6144), "Bad VQ texture tile")
        # Several effect sheets use indices > 127, unlike the mech sheets.
        palette = data[:1024].reshape(256, 4)
        vectors = data[1024:2048].reshape(256, 4)
        pixels = vectors[data[2048:]].reshape(64, 64, 2, 2).transpose(0, 2, 1, 3).reshape(height, width)
    elif len(palette) == 16:
        require(len(data) * 2 == width * height, "Bad 4-bit texture tile")
        pixels = np.stack((data & 15, data >> 4), axis=1).reshape(height, width)
    else:
        require(len(data) == width * height and len(palette) == 256, "Bad 8-bit texture tile")
        pixels = data.reshape(height, width)
    if len(palette) == 256:
        # GS CSM1 rearranges CLUT entries in groups of 32.
        pixels = (pixels & 0xe7) | ((pixels & 8) << 1) | ((pixels & 16) >> 1)
    rgba = palette.copy()
    rgba[:, 3] = np.minimum(255, np.rint(rgba[:, 3] * (255 / 127)))
    rgba[rgba[:, 3] == 0] = 0
    return Image.fromarray(rgba[pixels])


def decode_sheet(data, *, reduced_width=False):
    header, *tiles = split_mrg(data)
    w, h, tw, th, nx, ny, kind, mode = struct.unpack_from("<8H", header)
    # QUWON001 is 688 x 5000. Allow tall sheets within the same pixel budget.
    # NEKO_EFFECT uses rectangular indexed tiles (e.g. 128×32). VQ is always 128×128.
    valid_grid = tw in (32, 64, 128, 256) and th in (32, 64, 128, 256) and (kind == 1 or tw == th == 128)
    require(0 < w <= 4096 and 0 < h <= 8192 and w * h <= 4096 ** 2 and valid_grid
            and (nx, ny) == ((w + tw - 1) // tw, (h + th - 1) // th)
            and len(tiles) == nx * ny, "Bad sprite texture grid")
    require(kind in (1, 6) and (mode & ~0x31 == 0 or reduced_width and (kind, mode) == (6, 0x51)),
            "Unsupported GRP type or reduced-width variant")
    colors = 0 if kind == 6 else (256 if mode & 1 else 16)
    require(len(header) == 16 + 4 * colors + len(tiles), "Bad GRP palette or tile count")
    palette = np.frombuffer(header[16:16 + 4 * colors], np.uint8).reshape(colors, 4) if colors else None
    result = Image.new("RGBA", (w, h))
    for i, data in enumerate(tiles):
        tile = decode_tile(decode_mzx(data), tw, th, palette)
        result.paste(tile, (tw * (i % nx), th * (i // nx)))
    # 0x51 in the four PS2 bonus actors halves only the horizontal resolution.
    if mode & 0x40:
        return result.resize((2 * w, h), Image.Resampling.NEAREST)
    # Some Effect sheets are stored at half scale on both axes. CHP uses full coordinates.
    return result.resize((2 * w, 2 * h), Image.Resampling.NEAREST) if mode & 0x20 else result


def full_sheet(disc, members):
    choices = []
    for member in members:
        data = disc.read(member)
        header = split_mrg(data)[0]
        if not struct.unpack_from("<H", header, 14)[0] & 0x40:
            choices.append((member, data))
    require(len(choices) == 1, f"Expected exactly one full-width sheet for {members}")
    return choices[0]


def write_json(path, value):
    path.write_bytes((json.dumps(value, ensure_ascii=False, separators=(",", ":")) + "\r\n").encode("utf-8"))


def extract(disc, lookup, name, directory):
    source = directory / "source"
    source.mkdir(parents=True, exist_ok=True)
    records = []

    def remember(row, data):
        records.append(dict(name=row.name, index=row.index, offset=row.offset, size=row.size, sha256=digest(data)))
        return data

    def read(ext):
        row, = lookup[name + "." + ext]
        return remember(row, disc.read(row))

    spr = parse_sprite(name, read("SPR"), read("MZX"))
    sizes = []
    for image in spr["images"]:
        member, data = full_sheet(disc, lookup[image.upper() + ".GRP"])
        sheet = decode_sheet(remember(member, data))
        sizes.append(sheet.size)
        sheet.save(source / (image + ".png"))
    for i, frame in enumerate(spr["frames"]):
        for chip in frame["parts"]:
            w, h = sizes[chip["image"]]
            left, top, right, bottom = chip["src"]
            if 0 <= left < right <= w and 0 <= top < bottom <= h:
                continue
            # Original boss frame 364 references a chip left over from the normal
            # form, outside boss007. Recover the exact matching normal-form chip.
            require((name, i, chip["image"], chip["src"], chip["dst"]) ==
                    ("BACHELOR_BOSS", 364, 6, (296, 496, 320, 528), (16, -72, 40, -40)),
                    f"Out-of-bounds {name} frame {i}: {chip}")
            base = directory.parent / "BACHELOR"
            normal = json.loads((base / "bachelor.spr.json").read_text(encoding="utf-8"))
            require(any(c["src"] == list(chip["src"]) and c["dst"] == list(chip["dst"]) and c["image"] == 6
                        for c in normal["frames"][i]["parts"]), "Missing matching normal form chip")
            with Image.open(base / "source/bachelor007.png") as original:
                patch = original.crop(chip["src"])
            require(patch.getbbox(), "Normal form chip is empty")
            # Extend only the working sheet, keeping every original CHP reference.
            path = source / "bachelor_boss007.png"
            with Image.open(path) as old:
                extended = Image.new("RGBA", (w, bottom))
                extended.paste(old, (0, 0))
            extended.paste(patch, (left, top))
            extended.save(path)
    write_json(directory / (name.lower() + ".spr.json"), spr)
    return spr, records


def spm_bytes(spm):
    """SPM VER-2.00, in the field order of BSDX SpmGenerator."""
    data = BytesIO()

    def ints(*values):
        data.write(struct.pack(f"<{len(values)}I", *(v & 0xffffffff for v in values)))

    def string(text):
        require("\0" not in text, "Unexpected embedded NUL in SPM string")
        data.write(text.encode("cp932") + b"\0")

    def rect(r):
        ints(r["left"], r["top"], r["right"], r["bottom"])

    require(spm["spmVersion"] == "SPM VER-2.00", "Unsupported SPM version")
    for key in ("Page", "Anim", "Image"):
        require(spm[f"num{key}Data"] == len(spm[key.lower() + "Data"]), f"Invalid SPM {key} count")
    string(spm["spmVersion"])
    ints(spm["numPageData"])
    for page in spm["pageData"]:
        require(page["numChipData"] == len(page["chipData"]) and
                page["hitFlag"].bit_count() == len(page["hitRects"]), "Invalid page counts")
        ints(page["numChipData"], page["pageWidth"], page["pageHeight"])
        rect(page["pageRect"])
        ints(page["pageOption"], page["rotateCenterX"], page["rotateCenterY"], page["hitFlag"])
        for area in page["hitRects"]:
            ints(area["unk0"])
            rect(area["hitRect"])
            ints(area["unk1"], area["unk2"])
        for chip in page["chipData"]:
            ints(chip["imageNo"])
            rect(chip["dstRect"])
            ints(chip["chipWidth"], chip["chipHeight"])
            rect(chip["srcRect"])
            ints(chip["drawOption"], chip["drawOptionValue"], chip["option"])
    ints(spm["numImageData"])
    for image in spm["imageData"]:
        string(image["imageName"])
    ints(spm["patPageNum"], spm["numAnimData"])
    for a in spm["animData"]:
        require(a["numPat"] & 65535 == len(a["patData"]), "Invalid pattern count")
        string(a["animName"])
        ints(a["numPat"], a["animRotateDirection"], a["animReverseDirection"])
        for pattern in a["patData"]:
            require(len(pattern["pageNo"]) == spm["patPageNum"], "Invalid pattern page count")
            ints(pattern["waitFrame"], *pattern["pageNo"])
    return data.getvalue()


def basic_animations():
    """Read only the motion names and facing modes, without a generated JSON prerequisite."""
    data = KOU.read_bytes()
    require(data.startswith(b"SPM VER-2.00\0"), "Unexpected kou.spm version")
    pages, = struct.unpack_from("<I", data, 13)
    pos = 17
    for _ in range(pages):
        chips, mask = struct.unpack_from("<I36xI", data, pos)
        pos += 44 + 28 * mask.bit_count() + 56 * chips
    images, = struct.unpack_from("<I", data, pos)
    pos += 4
    for _ in range(images):
        pos = data.index(b"\0", pos) + 1
    stride, count = struct.unpack_from("<II", data, pos)
    pos += 8
    require(count >= SKILL and stride == 1, "Missing Kou basic animations")
    motions = []
    for _ in range(SKILL):
        end = data.index(b"\0", pos)
        name = data[pos:end].decode("cp932")
        n, rotate, reverse = struct.unpack_from("<III", data, end + 1)
        motions.append(dict(animName=name, animRotateDirection=rotate, animReverseDirection=reverse))
        pos = end + 13 + 8 * (n & 65535)
    return motions


def convert_mech(converter, spr, waz, directory, name, *, workspace=None, output_dir=None):
    """Use the original DX atlas/box converter, requesting all eight PS2 facings.

    Its default Kou rules leave directions 5..7 blank except for side dashes. Yagisawa
    has distinct art there. A temporary extra list of bases marks all page groups as
    non-mirrored for the converter's page selection pass. It never becomes a DX slot.
    """
    require(converter.SKILL_BASE == SKILL and len(spr["frames"]) % 8 == 0, "Incompatible mech layout")
    last = max(i for i, slot in enumerate(spr["anims"]) if slot)
    extra = [dict(frame=f, wait=0) for f in range(0, len(spr["frames"]), 8)]
    source = dict(spr, anims=spr["anims"] + [extra])
    basic = converter.BASIC
    original_root = converter._ROOT
    try:
        converter._ROOT = (workspace or TEMP).as_posix()
        converter.BASIC = {**basic, SKILL: [len(spr["anims"])]}
        spm, report = converter.convert(source, str(directory / "source"), waz, str(output_dir or directory), name)
    finally:
        converter._ROOT = original_root
        converter.BASIC = basic
    spm["numAnimData"] = SKILL + last + 1
    del spm["animData"][spm["numAnimData"]:]
    for a in spm["animData"]:
        if a["numPat"]:
            require(a["animRotateDirection"] == 3, "Unexpected mech facing mode")
            a["animReverseDirection"] = 0
    for i, (frame, page) in enumerate(zip(spr["frames"], spm["pageData"], strict=True)):
        require(len(frame["parts"]) == len(page["chipData"]), f"Lost {name} chips in direction page {i}")
    return spm, report


def merge_variant(main, variant, parent_dir, variant_dir, *, base=OTHER, prefix="ALT_"):
    """Append the other form's native page groups and atlases without changing the main form."""
    require(main["numAnimData"] <= base and main["patPageNum"] == variant["patPageNum"] == 1,
            "Overlapping variant animations")
    images, pages, anims = main["imageData"], main["pageData"], main["animData"]
    first_page = len(pages)
    first_image = len(images)
    for image in variant["imageData"]:
        filename = image["imageName"]
        require(image not in images, f"Duplicate variant sheet {filename}")
        shutil.copyfile(variant_dir / "png" / filename, parent_dir / "png" / filename)
        images.append(image)
    for page in deepcopy(variant["pageData"]):
        for chip in page["chipData"]:
            chip["imageNo"] += first_image
        pages.append(page)
    while len(anims) < base:
        anims.append(dict(animName="\r", numPat=0, animRotateDirection=0, animReverseDirection=0, patData=[]))
    for a in deepcopy(variant["animData"][SKILL:]):
        if a["numPat"]:
            a["animName"] = prefix + a["animName"]
        for pattern in a["patData"]:
            pattern["pageNo"][0] += first_page
        anims.append(a)
    main.update(numPageData=len(pages), numImageData=len(images), numAnimData=len(anims))


def recover_missing_attacks(unit, spr, spm, events):
    """Two active mid attacks lack slot 2 in the source. Never change the PS2 dump."""
    if unit == "YAGISAWA":
        skill, phase, slot, dx, facings = 16, 1, 107, SKILL + 107, 8
        reason = "Hard Qigong: stand body plus the active hand marker in each facing"
    elif unit == "EFFECT":
        skill, phase, slot, dx, facings = 331, 5, 52, 52, 1
        reason = "Virus detonation: retain the preceding phase's mid box from slot 204"
    else:
        return []
    uses = [(s["index"], i, e["attack_rects"]) for s in events for i, p in enumerate(s["phases"])
            for e in p["events"] if e["anim"] == slot]
    require(uses == [(skill, phase, 4)], f"Unexpected consumers of {unit} slot {slot}")
    other_pages = {p["pageNo"][0] + d for i, a in enumerate(spm["animData"]) if i != dx
                   for p in a["patData"] for d in range(facings)}
    recovered = []
    for src, dst in zip(spr["anims"][slot], spm["animData"][dx]["patData"], strict=True):
        for d in range(facings):
            page_id = dst["pageNo"][0] + d
            page = spm["pageData"][page_id]
            rects = spr["frames"][src["frame"] + d]["rects"]
            require(2 not in rects and not page["hitFlag"] & 1 and page_id not in other_pages,
                    f"Unexpected shared or populated attack area on {unit} page {page_id}")
            if unit == "YAGISAWA":
                body, hand = spr["frames"][0]["rects"][0], rects[15]
                rect = (min(body[0], hand[0]), min(body[1], hand[1]),
                        max(body[2], hand[2]), max(body[3], hand[3]))
            else:
                prior = events[skill]["phases"][phase - 1]["events"][-1]
                require(prior["anim"] == 204 and prior["attack_rects"] == 4, "Unexpected virus startup")
                rect, = {spr["frames"][p["frame"]]["rects"][2] for p in spr["anims"][204]}
            hit = dict(zip(("left", "top", "right", "bottom"), rect))
            page["hitFlag"] |= 1
            page["hitRects"].insert(0, dict(unk0=2, hitRect=hit, unk1=0, unk2=0))
            recovered.append(dict(page=page_id, rect=rect))
    return [dict(skill=skill, phase=phase, sourceSlot=slot, reason=reason, hits=recovered)]


def verify_spm(spm, directory, effect):
    sizes = []
    seen = set()
    for image in spm["imageData"]:
        name = image["imageName"]
        require(re.fullmatch(r"[a-zA-Z0-9_]+\.png", name) and name.casefold() not in seen,
                f"Bad sprite filename {name}")
        seen.add(name.casefold())
        with Image.open(directory / "png" / name) as sheet:
            require(sheet.mode == "RGBA" and max(sheet.size) <= 1024, f"Unexpected atlas size {name}")
            sizes.append(sheet.size)
            sheet.verify()
    for i, page in enumerate(spm["pageData"]):
        for chip in page["chipData"]:
            require(0 <= chip["imageNo"] < len(sizes), f"Invalid image reference in page {i}")
            w, h = sizes[chip["imageNo"]]
            r = chip["srcRect"]
            require(0 <= r["left"] < r["right"] <= w and 0 <= r["top"] < r["bottom"] <= h,
                    f"Invalid source rectangle in page {i}")
    for i, a in enumerate(spm["animData"]):
        for pattern in a["patData"]:
            first, = pattern["pageNo"]
            directions = 1 if effect else 8
            require(0 <= first <= len(spm["pageData"]) - directions, f"Page index outside animation {i}")
            if not effect:
                require(all(p["numChipData"] > 0 for p in spm["pageData"][first:first + directions]),
                        f"Empty direction in animation {i}")


def read_form(disc, lookup, unit, waz, directory):
    sprite, records = extract(disc, lookup, unit, directory)
    event_source, = lookup["TAMA.DAT" if unit == "EFFECT" else unit + ".WAZ"]
    raw = disc.read(event_source)
    records.append(dict(name=event_source.name, index=event_source.index, offset=event_source.offset,
                        size=event_source.size, sha256=digest(raw)))
    return sprite, records, waz.named(raw)


def save_spm(unit, name, directory, spm, info):
    verify_spm(spm, directory, unit == "EFFECT")
    data = spm_bytes(spm)
    write_json(directory / (name + ".spm.json"), spm)
    (directory / (name + ".spm")).write_bytes(data)
    info.update(spm=name + ".spm", sha256=digest(data), pages=spm["numPageData"], images=spm["numImageData"],
                anims=spm["numAnimData"])
    (directory / "source-index.json").write_bytes(json_bytes(info))
    print(f"{unit}: {info['pages']} pages, {info['images']} images, {info['anims']} animations", flush=True)


def convert(disc, lookup, unit, kits, root):
    mech, effect, waz = kits
    directory = root / unit
    name = MAIN.get(unit, unit.lower())
    sprite, records, events = read_form(disc, lookup, unit, waz, directory)
    if unit == "EFFECT":
        spm, report = effect.build_effect_spm(sprite, str(directory / "source"), range(512), str(directory),
                                              name, upright=effect.upright_anims(events))
    else:
        spm, report = convert_mech(mech, sprite, events, directory, name)
    info = dict(files=records, frames=len(sprite["frames"]), slots=sum(bool(slot) for slot in sprite["anims"]),
                patterns=sum(map(len, sprite["anims"])), report=dict(report),
                recoveredAttacks=recover_missing_attacks(unit, sprite, spm, events))
    if unit in VARIANT:
        child = VARIANT[unit]
        extra, info["variant"] = convert(disc, lookup, child, kits, root)
        merge_variant(spm, extra, directory, root / child)
        info["variantBase"] = OTHER
    if unit == "BACHELOR_BOSS":
        info["repair"] = "Frame 364 chip 0 references the matching normal bachelor007 chip at 296,496..320,528"
    save_spm(unit, name, directory, spm, info)
    return spm, info


@contextmanager
def staged_sprites(iso, toolkit, workspace):
    original_path = sys.path.copy()
    sys.path.insert(0, str(toolkit.resolve(strict=True)))
    try:
        import bfe2bsdx_spm
        import bfe2bsdx_eft
        import bfe_waz
    finally:
        sys.path[:] = original_path
    # BsdxModKit resolves this reference beneath its private work tree. Provide
    # just the mandatory animation metadata under our own scratch directory.
    kou = basic_animations()
    kou.append(dict(animReverseDirection=0))
    path = workspace / "work/nexas_rt/json/spm/kou.spm.json"
    path.parent.mkdir(parents=True, exist_ok=True)
    write_json(path, dict(animData=kou))
    with Disc(iso) as disc, TemporaryDirectory(dir=workspace) as folder:
        stage = Path(folder)
        lookup = defaultdict(list)
        for row in disc.allpac():
            lookup[row.name].append(row)
        yield disc, lookup, (bfe2bsdx_spm, bfe2bsdx_eft, bfe_waz), stage


def publish_sprites(stage, output, check):
    # The upstream converter writes an interim JSON itself. Publish only
    # validated files with the final variant offsets and attack rectangles.
    for path in stage.rglob("*"):
        if not path.is_file():
            continue
        dest = output / path.relative_to(stage)
        require(dest.absolute() == dest.resolve() and not dest.is_symlink(), f"Redirected sprite file {dest}")
        if dest.is_file() and dest.read_bytes() == path.read_bytes():
            continue
        require(not check, f"Sprite output missing or changed: {dest}")
        dest.parent.mkdir(parents=True, exist_ok=True)
        shutil.copyfile(path, dest)


def build(iso, toolkit, units, output, check=False):
    with staged_sprites(iso, toolkit, TEMP) as (disc, lookup, kits, stage):
        for unit in units:
            convert(disc, lookup, unit, kits, stage)
        publish_sprites(stage, output, check)


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--disc", type=Path, default=DISC)
    parser.add_argument("--toolkit", type=Path, default=KIT)
    parser.add_argument("--only", choices=MAIN, nargs="+", default=list(MAIN))
    parser.add_argument("--check", action="store_true", help="Rebuild under target and compare without publishing")
    options = parser.parse_args()
    build(options.disc, options.toolkit, options.only, OUT, options.check)
