"""Build separate DiveX sprites for the two SLPM-65904 Leviathans.

The PS2 bosses use the same seven sheets and separate SPR, MZX and WAZ files.
Retain the original 512-slot dumps and full-resolution sheets for menu art.
Only scale the combat copies. Run with python -B after run.py trio sprites.
"""
import argparse
from copy import deepcopy
from pathlib import Path
import struct

from PIL import Image

from prepare import DISC, MEDIA, ROOT, require
from pilots.second.sprites import check_events, check_projectiles, shared_effects, verify_visible
from pilots.trio.sprites import (KIT, SKILL, convert_mech, publish_sprites, read_form, save_spm,
                         split_mrg, staged_sprites)


TEMP = ROOT / "target/bfe-second-tmp/leviathan/sprite"
OUT = MEDIA / "leviathan/sprites"
MAIN = {"LEVIATHAN": "Leviathan", "LEVIATHAN2": "Leviathan2"}


def full_resolution(disc, lookup):
    # Unlike the earlier characters, both variants pass the full-width test.
    # The second member is stored at half size on BOTH axes (mode bit 0x20).
    result = dict(lookup)
    for suffix in ("000", "002", "003", "004", "005", "006", "007"):
        key = "LEVIATHAN" + suffix + ".GRP"
        choices = {}
        for row in lookup[key]:
            header = split_mrg(disc.read(row))[0]
            width, height, *_, mode = struct.unpack_from("<8H", header)
            choices[mode] = row, (width, height)
        require(len(lookup[key]) == 2 and choices.keys() == {0x11, 0x31}
                and choices[0x11][1] == tuple(2 * x for x in choices[0x31][1]), key)
        result[key] = [choices[0x11][0]]
    return result


def scaled(values):
    # 288x296 -> 108x111. All chip edges are multiples of eight. Hit and
    # muzzle markers also include four-pixel intervals, so round those.
    return tuple(round(x * 3 / 8) for x in values)


def player_sprite(original, directory, scratch, events, scale=scaled):
    spr = deepcopy(original)
    frames = spr["frames"]
    require(len(frames) == 368 and frames[0]["rects"][0] == (-96, -96, 96, 96), "Boss body")
    # The PS2 teleport hides the player behind effect 205. Keep a faint,
    # direction-correct shell visible during the playable movement window.
    for d in range(8):
        blank, = frames[360 + d]["parts"]
        require(blank["src"] == (0, 0, 16, 16), "Unexpected teleport art")
        frames[360 + d] = deepcopy(frames[304 + d])
        frames[360 + d]["attr"] = 4
        frames[360 + d]["rects"] = {}
    recovered = []
    uses = [(s["index"], i, e["attack_rects"]) for s in events for i, p in enumerate(s["phases"])
            for e in p["events"] if e["anim"] == 79 and e["attack_rects"]]
    if directory.name == "LEVIATHAN2":
        # Both 永遠の世界 contacts use the expanded 400px shell, but HIT
        # contains only its muzzle markers. Recover the low, middle and high
        # areas from the same boss's 400px 殻 pulse in the corresponding facing.
        require(uses == [(12, 3, 22), (12, 5, 22)] and spr["anims"][79][0]["frame"] == 280,
                "Unexpected 永遠の世界 contacts")
        for d in range(8):
            target, source = frames[280 + d]["rects"], frames[200 + d]["rects"]
            require(set(target) == {6, 14}, "Unexpected attack area on slot 79")
            for k in (1, 2, 4):
                target[k] = source[k]
            recovered.append(dict(page=280 + d, donor=200 + d, slots=[1, 2, 4]))
    else:
        require(not uses, "First Leviathan should not attack on slot 79")

    dest = scratch / "source"
    dest.mkdir(parents=True)
    for i, name in enumerate(spr["images"]):
        # Resample individual cuts to prevent colour bleed from adjacent rows.
        boxes = {p["src"] for frame in frames for p in frame["parts"] if p["image"] == i}
        with Image.open(directory / "source" / (name + ".png")) as sheet:
            atlas = Image.new("RGBA", scale(sheet.size))
            for rect in sorted(boxes):
                require(all(x % 8 == 0 for x in rect), f"Misaligned source chip {rect}")
                l, t, r, b = scale(rect)
                atlas.paste(sheet.crop(rect).resize((r - l, b - t), Image.Resampling.LANCZOS), (l, t))
            atlas.save(dest / (name + ".png"))
    for frame in frames:
        frame["rects"] = {k: scale(area) for k, area in frame["rects"].items()}
        for chip in frame["parts"]:
            chip.update(src=scale(chip["src"]), dst=scale(chip["dst"]))
    return spr, recovered


def convert(disc, lookup, kits, unit, root, scratch, effects):
    mech, _, waz = kits
    directory = root / unit
    name = MAIN[unit]
    original, records, events = read_form(disc, lookup, unit, waz, directory)
    spr, recovered = player_sprite(original, directory, scratch, events)
    spm, report = convert_mech(mech, spr, events, scratch, name, workspace=TEMP, output_dir=directory)
    # The PS2 hovering sphere has a 14-pattern idle and walking cycle in
    # all four directions. The inherited Tooru walk consumes patterns 0/1.
    require(all(a["numPat"] == 14 for a in spm["animData"][:5])
            and all(a["numPat"] for a in spm["animData"][:48]), f"Missing basic motions in {unit}")
    info = dict(files=records, frames=len(original["frames"]), slots=sum(map(bool, original["anims"])),
                patterns=sum(map(len, original["anims"])), animationBase=SKILL, scale=[3, 8],
                report=dict(report), recoveredAttacks=recovered, teleportShell=304,
                attackEvents=check_events(unit, events, spm, SKILL, 8),
                tama=check_projectiles(events, effects))
    verify_visible(spm, directory)
    save_spm(unit, name, directory, spm, info)
    return {image["imageName"] for image in spm["imageData"]}


def build(iso, toolkit, units, output, check=False):
    with staged_sprites(iso, toolkit, TEMP) as (disc, lookup, kits, stage):
        effects = shared_effects(disc, lookup, kits[2])
        lookup = full_resolution(disc, lookup)
        root = stage / "sprites"
        names = {path.name.casefold() for wave in ("trio", "second")
                 for path in (MEDIA / wave / "sprites").glob("*/png/*.png")}
        for unit in units:
            textures = convert(disc, lookup, kits, unit, root, stage / unit, effects)
            require(textures == {p.name for p in (root / unit / "png").glob("*.png")},
                    f"Unreferenced {unit} atlas")
            for filename in textures:
                require(filename.casefold() not in names, f"Conflicting texture {filename}")
                names.add(filename.casefold())
            existing = {p.name for p in (output / unit / "png").glob("*.png")}
            require(existing <= textures, f"Unexpected old textures in {unit}: {existing - textures}")
        publish_sprites(root, output, check)


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--disc", type=Path, default=DISC)
    parser.add_argument("--toolkit", type=Path, default=KIT)
    parser.add_argument("--only", choices=MAIN, nargs="+", default=list(MAIN))
    parser.add_argument("--check", action="store_true", help="Rebuild and compare without publishing")
    options = parser.parse_args()
    build(options.disc, options.toolkit, options.only, OUT, options.check)
