"""Build Quwon, Ayane and Tukina from the seven SLPM-65904 SPR/MZX pairs.

Run python -B tools/bfe_source/run.py second sprites after run.py trio sprites. Only the
three main directories contain deployable SPM/PNG files. Every form retains its
original 512-slot SPR JSON and decoded sheets for the action and menu converters.
"""
import argparse
import json
from pathlib import Path

from PIL import Image

from prepare import DISC, MEDIA, ROOT, digest, json_bytes, require
from pilots.trio.sprites import (KIT, OTHER, OUT as TRIO, SKILL, convert_mech, merge_variant, publish_sprites,
                         read_form, save_spm, spm_bytes, staged_sprites, verify_spm)


TEMP = ROOT / "target/bfe-second-tmp/sprite"
OUT = MEDIA / "second/sprites"
MAIN = {"QUWON": "Quwon", "AYANE": "Ayane", "TUKINA": "Tukina"}
# Both Tukina A and B have their own ACT, CHP and HIT records. Their attack
# names alone cannot determine which pages and hand positions to use.
VARIANTS = {
    "QUWON": (),
    "AYANE": (("AYANE_BOSS", OTHER),),
    "TUKINA": (("TUKINA_A", OTHER), ("TUKINA_B", 384), ("TUKINA_BOSS", 512)),
}
BASE = {**dict.fromkeys(MAIN, SKILL), **dict(pair for forms in VARIANTS.values() for pair in forms)}


def verify_visible(spm, directory):
    """Read the actual atlas crops, including unused direction pages."""
    images = []
    for image in spm["imageData"]:
        with Image.open(directory / "png" / image["imageName"]) as sheet:
            images.append(sheet.getchannel("A"))
    for i, page in enumerate(spm["pageData"]):
        require(any(images[c["imageNo"]].crop(tuple(c["srcRect"][k] for k in
                    ("left", "top", "right", "bottom"))).getbbox() for c in page["chipData"]),
                f"Transparent {directory.name} page {i}")


def check_events(unit, events, spm, base, directions):
    """Every attacking event needs an active pattern in all facings.

    The source intentionally omits attack areas during startup and recovery.
    In particular, Ayane Boss slot 61 only connects on its fifth pattern.
    """
    count = 0
    for skill in events:
        for phase in skill["phases"]:
            for event in phase["events"]:
                for slot in {event["anim"], event["anim_dash"]}:
                    if slot < 0:
                        continue
                    label = f"{unit} skill {skill['index']} slot {slot}"
                    require(base + slot < len(spm["animData"]), f"Unknown animation in {label}")
                    patterns = spm["animData"][base + slot]["patData"]
                    require(patterns, f"Empty animation in {label}")
                    if event["attack_rects"]:
                        require(any(all(spm["pageData"][pat["pageNo"][0] + d]["hitFlag"] & 1
                                        for d in range(directions)) for pat in patterns),
                                f"No active attack in {label}")
                        count += 1
    return count


def shared_effects(disc, lookup, waz):
    """Check the existing slot 155 assets. The second release never republishes them."""
    folder = TRIO / "EFFECT"
    spm = json.loads((folder / "TrioEft.spm.json").read_text(encoding="utf-8"))
    data = (folder / "TrioEft.spm").read_bytes()
    require(data == spm_bytes(spm), "TrioEft.spm does not match its JSON")
    verify_spm(spm, folder, True)
    index = json.loads((folder / "source-index.json").read_text(encoding="utf-8"))
    require(digest(data) == index["sha256"], "Unexpected shared effect SPM")
    for record in index["files"]:
        row, = [r for r in lookup[record["name"]] if r.index == record["index"]]
        require(digest(disc.read(row)) == record["sha256"], f"Different effect source {row.name}")
    table, = lookup["TAMA.DAT"]
    return spm, waz.named(disc.read(table))


def check_projectiles(events, effects):
    spm, tama = effects
    pending = list(events)
    reached = set()
    while pending:
        for phase in pending.pop()["phases"]:
            target = phase["fire"]["tama"]
            if target >= 0 and target not in reached:
                require(target < len(tama), f"Invalid Tama index {target}")
                reached.add(target)
                pending.append(tama[target])
    check_events("TAMA", (tama[i] for i in sorted(reached)), spm, 0, 1)
    return sorted(reached)


def convert(disc, lookup, kits, unit, root, scratch, effects):
    mech, _, waz = kits
    main = None
    forms = {}
    for form, base in ((unit, SKILL), *VARIANTS[unit]):
        directory = root / form
        # Keep the kit's intermediate variant JSON and duplicate PNGs in scratch.
        atlas = directory if form == unit else scratch / form
        name = MAIN.get(form, form.lower())
        spr, records, events = read_form(disc, lookup, form, waz, directory)
        spm, report = convert_mech(mech, spr, events, directory, name, workspace=TEMP, output_dir=atlas)
        verify_spm(spm, atlas, False)
        require(all(a["numPat"] for a in spm["animData"][:48]), f"Missing basic motions in {form}")
        info = dict(files=records, frames=len(spr["frames"]), slots=sum(map(bool, spr["anims"])),
                    patterns=sum(map(len, spr["anims"])), report=dict(report), recoveredAttacks=[],
                    animationBase=base, pageBase=main["numPageData"] if main else 0,
                    imageBase=main["numImageData"] if main else 0, tama=check_projectiles(events, effects))
        if form == unit:
            main = spm
        else:
            prefix = form.removeprefix(unit + "_") + "_"
            merge_variant(main, spm, root / unit, atlas, base=base, prefix=prefix)
        info["attackEvents"] = check_events(form, events, main, base, 8)
        forms[form] = info
        if form != unit:
            (directory / "source-index.json").write_bytes(json_bytes(info))
    info = forms.pop(unit)
    info["variants"] = forms
    verify_visible(main, root / unit)
    save_spm(unit, MAIN[unit], root / unit, main, info)
    return {image["imageName"] for image in main["imageData"]}


def build(iso, toolkit, units, output, check=False):
    with staged_sprites(iso, toolkit, TEMP) as (disc, lookup, kits, stage):
        effects = shared_effects(disc, lookup, kits[2])
        names = {path.name.casefold() for path in TRIO.glob("*/png/*.png")}
        root = stage / "sprites"
        for unit in units:
            textures = convert(disc, lookup, kits, unit, root, stage, effects)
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
