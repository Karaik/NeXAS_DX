"""Convert the player SPRs and the independent NEKO_EFFECT bank in SLPM-65904."""
from collections import defaultdict
import re
import struct
import sys

from prepare import require
from pilots.trio.sprites import KIT, convert_mech, decode_sheet, save_spm, staged_sprites, write_json

# The player SPR/MZX are identical GR2-style streams. E_*.SPR is a separate
# opponent form. In particular E_KIYOKA01 lacks the satellite cannon sheets.
ROSTER = {
    "Shindou": ("SHINDOU01", "SINDOU", "やかま進藤"),
    "Kiyoka": ("KIYOKA01", "KIYOKA", "清香"),
    "Hiyori": ("M_HIYORI01", "HIYORI", "まじかるひよりん"),
    "Fau": ("FAU01", "FOU", "ファウ"),
}
COUNTS = {"Shindou": (76, 2088, 385), "Kiyoka": (79, 2160, 395),
          "Hiyori": (81, 2152, 390), "Fau": (73, 2232, 385), "NekoEft": (117, 4093, 215)}


def player_sprite(read, stem):
    import bfe_gr2
    import bfe_spr

    raw = read(stem + ".SPR")
    require(raw[:3] == b"SPR" and raw == read(stem + ".MZX"), f"Unexpected PS2 player bank {stem}")
    size, = struct.unpack_from("<I", raw, 3)
    require(0 < size < 8 * 1024 * 1024, "Invalid decoded SPR size")
    data, actual = bfe_gr2.lz_unpack(raw, 7, size)
    require(actual == len(data) == size, f"Short SPR {stem}")
    return bfe_spr.parse_unpacked(data)


def sheets(read, sprite, source):
    sizes = []
    source.mkdir(parents=True, exist_ok=True)
    for image in sprite["images"]:
        require(re.fullmatch(r"[a-zA-Z0-9_-]+", image), f"Invalid texture name {image}")
        # ALLPAC order is significant. The first copy belongs to the player.
        sheet = decode_sheet(read(image.upper() + ".GRP"), reduced_width=True)
        sizes.append(sheet.size)
        sheet.save(source / (image + ".png"), compress_level=1)
    return sizes


def check_rectangles(name, sprite, sizes, events):
    active = {event[key] for skill in events for phase in skill["phases"] for event in phase["events"]
              for key in ("anim", "anim_dash") if event[key] >= 0}
    used = defaultdict(set)
    for slot, anim in enumerate(sprite["anims"]):
        for pat in anim:
            for facing in range(1 if name == "NekoEft" else 8):
                used[pat["frame"] + facing].add(slot)
    # The donor contains stale face chips in unreferenced frames. Two Hiyori
    # poses have a second, valid chip. 928 is the downward hammer. The first
    # chip extends past the texture, the second is the complete hammer pose.
    # Preserve the frame's flip, hit boxes and all eight original directions.
    removed = []
    for i, frame in enumerate(sprite["frames"]):
        bad = []
        for j, part in enumerate(frame["parts"]):
            w, h = sizes[part["image"]]
            x, y, right, bottom = part["src"]
            if not (0 <= x < right <= w and 0 <= y < bottom <= h):
                bad.append(j)
        if not bad:
            continue
        require(name in ("Hiyori", "Fau"), f"Unexpected texture overflow {name}/{i}")
        removed.append(i)
        if not used[i]:
            frame["parts"] = []
            continue
        hammer = i == 928 and used[i] == {191, 192}
        unused = 1856 <= i < 1864 and used[i] == {392} and 392 not in active
        require(name == "Hiyori" and (hammer or unused) and bad == [0] and len(frame["parts"]) == 2,
                f"Unresolved player chip {name}/{i}: {bad}, slots {used[i]}")
        stale, valid = frame["parts"]
        valid.update(mirror=stale["mirror"], drawAttr=0)
        frame["parts"] = [valid]
    require(len(removed) == {"Hiyori": 49, "Fau": 68}.get(name, 0), f"Source revision changed {name}")
    return removed


def field_contacts(name, sprite, effects):
    """Match the visible field to its own hit area when the PS2 checks the
    projectile but the DX emitter also evaluates a contact hit at frame zero.
    Work on the new banks only. Never change an existing TrioEft pattern.
    """
    if name == "NekoEft":
        return
    for slot, effect in ((250, 130), (367, 201)):
        # Energy Field (Tama 348) and Reverse Field (Tama 246).
        first = effects["anims"][effect][0]["frame"]
        contact = effects["frames"][first]["rects"][2]
        pattern, = sprite["anims"][slot]
        for direction in range(8):
            box = sprite["frames"][pattern["frame"] + direction]["rects"]
            require(set(box) == {6, 14, 15}, "Unexpected field emitter")
            box[2] = contact


def build(iso, root, scratch):
    # staged_sprites supplies the DX facing table without writing to the toolkit.
    sys.path.insert(0, str(KIT.resolve(strict=True)))
    try:
        with staged_sprites(iso, KIT, scratch) as (disc, lookup, kits, _):
            converter, effect, waz = kits
            entries = {k.upper(): v for k, v in lookup.items()}

            def read(key):
                return disc.read(entries[key.upper()][0])

            effects = player_sprite(read, "NEKO_EFFECT")
            for name in (*ROSTER, "NekoEft"):
                common = name == "NekoEft"
                stem = "NEKO_EFFECT" if common else ROSTER[name][0]
                folder = root / ("EFFECT" if common else name.upper())
                sprite = effects if common else player_sprite(read, stem)
                stats = len(sprite["images"]), len(sprite["frames"]), sum(map(bool, sprite["anims"]))
                require(stats == COUNTS[name], f"Wrong {name} bank: {stats}")
                events = waz.named(read("NEKO_TAMA.DAT" if common else stem + ".WAZ"))
                require(len(events) == (512 if common else 213), f"Unexpected action table for {name}")
                sizes = sheets(read, sprite, folder / "source")
                removed = check_rectangles(name, sprite, sizes, events)
                field_contacts(name, sprite, effects)
                write_json(folder / (folder.name.lower() + ".spr.json"), sprite)
                if common:
                    model, report = effect.build_effect_spm(sprite, str(folder / "source"), range(512),
                                                           str(folder), name, upright=effect.upright_anims(events))
                else:
                    model, report = convert_mech(converter, sprite, events, folder, name, workspace=scratch)
                save_spm(folder.name, name, folder, model,
                         dict(source=stem, excludedChips=removed, report=dict(report)))
    finally:
        sys.path.pop(0)
