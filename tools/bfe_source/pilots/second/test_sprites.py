"""Verify the second release against the original disc and installed trio effects."""
import json
import sys
import unittest

import numpy as np
from PIL import Image

from prepare import DISC, Disc, digest
from pilots.second.sprites import BASE, MAIN, OUT, TRIO, VARIANTS, check_events
from pilots.trio.sprites import KIT, SKILL, decode_sheet, parse_sprite, spm_bytes, verify_spm


def load(path):
    return json.loads(path.read_text(encoding="utf-8"))


def rgba(path):
    with Image.open(path) as image:
        return image.convert("RGBA")


def rectangle(r):
    return tuple(r[k] for k in ("left", "top", "right", "bottom"))


def expected_pixels(image, flags, flip, effect):
    """Recreate PS2 orientation and the DX straight-alpha blend without using the converter."""
    if (flip ^ flags) & 1:
        image = image.transpose(Image.Transpose.FLIP_LEFT_RIGHT)
    if (flip ^ flags) & 2:
        image = image.transpose(Image.Transpose.FLIP_TOP_BOTTOM)
    blend = flags & ~3
    pixels = np.array(image, dtype=np.int32)
    rgb = pixels[:, :, :3]
    if effect:
        pixels[(rgb < (8, 4, 8)).all(axis=2)] = 0
    if blend in (0, 4):
        draw = (128, 128) if blend else (0, 256)
    else:
        level = {8: 1, 1024: 0.5, 2048: 0.25, 16: 1, 4096: 0.5, 8192: 0.25}[blend]
        add = blend in (8, 1024, 2048)
        maximum = rgb.max(axis=2)
        rgb[:] = rgb * 255 // np.maximum(maximum[:, :, None], 1) if add else 0
        pixels[:, :, 3] = np.rint(maximum * level)
        draw = (256 if add else 0, 256)
    return pixels.astype(np.uint8).tobytes(), draw


class EventTest(unittest.TestCase):
    def test_reject_partial_facings_and_missing_dash(self):
        event = dict(anim=0, anim_dash=-1, attack_rects=4)
        skills = [dict(index=1, phases=[dict(events=[event])])]
        patterns = [dict(pageNo=[0]), dict(pageNo=[8])]
        spm = dict(pageData=[dict(hitFlag=i >= 8) for i in range(16)], animData=[dict(patData=patterns)])
        self.assertEqual(1, check_events("SAMPLE", skills, spm, 0, 8))
        spm["pageData"][15]["hitFlag"] = 0
        with self.assertRaisesRegex(ValueError, "No active attack"):
            check_events("SAMPLE", skills, spm, 0, 8)
        event.update(anim_dash=1, attack_rects=0)
        with self.assertRaisesRegex(ValueError, "Unknown animation"):
            check_events("SAMPLE", skills, spm, 0, 8)


@unittest.skipUnless(OUT.is_dir(), "Prepare the second sprites first")
class SecondSpriteTest(unittest.TestCase):
    @unittest.skipUnless(DISC.exists() and (KIT / "bfe_waz.py").is_file(), "Disc or WAZ reader unavailable")
    def test_attack_areas_match_the_active_ps2_masks(self):
        sys.path.insert(0, str(KIT))
        try:
            import bfe_waz
        finally:
            sys.path.pop(0)
        active = boxes = 0
        with Disc(DISC) as disc:
            rows = {r.name: r for r in disc.allpac()}
            for unit, name in MAIN.items():
                spm = load(OUT / unit / (name + ".spm.json"))
                for form, shift in ((unit, SKILL), *VARIANTS[unit]):
                    spr = load(OUT / form / (form.lower() + ".spr.json"))
                    info = load(OUT / form / "source-index.json")
                    skills = bfe_waz.named(disc.read(rows[form + ".WAZ"]))
                    self.assertEqual(info["attackEvents"], check_events(form, skills, spm, shift, 8))
                    masks = [0] * len(spr["frames"])
                    for skill in skills:
                        for phase in skill["phases"]:
                            for event in phase["events"]:
                                if event["anim"] >= 0 and event["attack_rects"]:
                                    for pat in spr["anims"][event["anim"]]:
                                        for d in range(8):
                                            masks[pat["frame"] + d] |= event["attack_rects"]
                    for i, frame in enumerate(spr["frames"]):
                        page = spm["pageData"][info["pageBase"] + i]
                        wanted = sorted((int(k), v) for k, v in frame["rects"].items() if masks[i] & (1 << int(k)))
                        self.assertEqual((1 << len(wanted)) - 1, page["hitFlag"] & 0x7ff)
                        active += bool(wanted)
                        for (slot, bounds), area in zip(wanted, page["hitRects"]):
                            self.assertEqual(tuple(bounds), rectangle(area["hitRect"]))
                            self.assertEqual({1: 1, 10: 1, 4: 3}.get(slot, 2), area["unk0"])
                            boxes += 1
        self.assertEqual((536, 797), (active, boxes))

    @unittest.skipUnless(DISC.exists(), "SLPM-65904 unavailable")
    def test_original_records_and_all_decoded_sheets(self):
        with Disc(DISC) as disc:
            rows = disc.allpac()
            for unit in [*BASE, "EFFECT"]:
                folder = (TRIO if unit == "EFFECT" else OUT) / unit
                files = load(folder / "source-index.json")["files"]
                raw = {}
                for record in files:
                    row = rows[record["index"]]
                    self.assertEqual((row.name, row.offset, row.size),
                                     (record["name"], record["offset"], record["size"]))
                    raw[row.name] = disc.read(row)
                    self.assertEqual(record["sha256"], digest(raw[row.name]))
                spr = parse_sprite(unit, raw[unit + ".SPR"], raw[unit + ".MZX"])
                self.assertEqual(json.loads(json.dumps(spr)), load(folder / (unit.lower() + ".spr.json")))
                sizes = []
                for image in spr["images"]:
                    original = decode_sheet(raw[image.upper() + ".GRP"])
                    sheet = rgba(folder / "source" / (image + ".png"))
                    self.assertEqual(original.size, sheet.size)
                    self.assertTrue(original.tobytes() == sheet.tobytes(), image)
                    sizes.append(sheet.size)
                if unit == "QUWON":
                    self.assertEqual((688, 5000), sizes[0])
                for frame in spr["frames"]:
                    for part in frame["parts"]:
                        w, h = sizes[part["image"]]
                        l, t, r, b = part["src"]
                        self.assertTrue(0 <= l < r <= w and 0 <= t < b <= h, (unit, part))

    def test_merged_animations_and_flat_texture_names(self):
        self.assertEqual({"QUWON": 60, "AYANE": 60, "TUKINA": 60, "AYANE_BOSS": 256,
                          "TUKINA_A": 256, "TUKINA_B": 384, "TUKINA_BOSS": 512}, BASE)
        names = {path.name.casefold() for path in TRIO.glob("*/png/*.png")}
        delivered = set()
        attacks = patterns = 0
        for unit, name in MAIN.items():
            folder = OUT / unit
            spm = load(folder / (name + ".spm.json"))
            verify_spm(spm, folder, False)
            self.assertEqual(spm_bytes(spm), (folder / (name + ".spm")).read_bytes())
            images = {image["imageName"] for image in spm["imageData"]}
            self.assertEqual(images, {p.name for p in (folder / "png").glob("*.png")})
            self.assertTrue(names.isdisjoint(n.casefold() for n in images))
            names.update(n.casefold() for n in images)
            delivered.update(images)
            page_base = 0
            for form, shift in ((unit, SKILL), *VARIANTS[unit]):
                info = load(OUT / form / "source-index.json")
                self.assertEqual((shift, page_base), (info["animationBase"], info["pageBase"]))
                self.assertEqual([], info["recoveredAttacks"])
                attacks += info["attackEvents"]
                spr = load(OUT / form / (form.lower() + ".spr.json"))
                for slot, anim in enumerate(spr["anims"]):
                    if not anim:
                        continue
                    converted = spm["animData"][shift + slot]
                    self.assertEqual((3, 0, len(anim)), (converted["animRotateDirection"],
                                                        converted["animReverseDirection"], converted["numPat"]))
                    for src, dst in zip(anim, converted["patData"], strict=True):
                        self.assertEqual([page_base + src["frame"]], dst["pageNo"])
                        self.assertEqual(2 * (1 + src["wait"]), dst["waitFrame"])
                        patterns += 1
                page_base += len(spr["frames"])
            self.assertEqual(page_base, spm["numPageData"])
        self.assertEqual((143, 51, 1112), (len(delivered), attacks, patterns))
        self.assertEqual(143, len(list(OUT.glob("*/png/*.png"))))

    def check_frame(self, frame, page, sheets, textures, effect):
        self.assertEqual(len(frame["parts"]), page["numChipData"])
        flip = frame["parts"][0]["mirror"]
        attrs = [p["drawAttr"] for p in frame["parts"][1:]] + [frame["attr"]]
        visible = False
        for part, chip, attr in zip(frame["parts"], page["chipData"], attrs, strict=True):
            l, t, r, b = part["dst"]
            if flip & 1:
                l, r = -r, -l
            if flip & 2:
                t, b = -b, -t
            self.assertEqual((l, t, r, b), rectangle(chip["dstRect"]))
            self.assertEqual((r - l, b - t), (chip["chipWidth"], chip["chipHeight"]))
            source = sheets[part["image"]].crop(part["src"])
            expected, draw = expected_pixels(source, attr, flip, effect)
            actual = textures[chip["imageNo"]].crop(rectangle(chip["srcRect"]))
            self.assertEqual(source.size, actual.size)
            self.assertEqual(draw, (chip["drawOption"], chip["drawOptionValue"]))
            self.assertTrue(expected == actual.tobytes(), (part, chip))
            visible |= bool(actual.getbbox())
        return visible

    def test_all_mech_pages_including_both_tukina_forms_and_boss(self):
        checked = 0
        for unit, name in MAIN.items():
            spm = load(OUT / unit / (name + ".spm.json"))
            textures = [rgba(OUT / unit / "png" / q["imageName"]) for q in spm["imageData"]]
            pages = iter(spm["pageData"])
            for form, _ in ((unit, SKILL), *VARIANTS[unit]):
                spr = load(OUT / form / (form.lower() + ".spr.json"))
                sheets = [rgba(OUT / form / "source" / (n + ".png")) for n in spr["images"]]
                for frame in spr["frames"]:
                    page = next(pages)
                    self.assertTrue(self.check_frame(frame, page, sheets, textures, False))
                    checked += page["numChipData"]
            self.assertIsNone(next(pages, None))
        self.assertEqual(9689, checked)

    def test_effect_pages_including_source_transparency(self):
        folder = TRIO / "EFFECT"
        spr = load(folder / "effect.spr.json")
        spm = load(folder / "TrioEft.spm.json")
        verify_spm(spm, folder, True)
        self.assertEqual(spm_bytes(spm), (folder / "TrioEft.spm").read_bytes())
        sheets = [rgba(folder / "source" / (n + ".png")) for n in spr["images"]]
        textures = [rgba(folder / "png" / q["imageName"]) for q in spm["imageData"]]
        frames = sorted({a["frame"] for slot in spr["anims"] for a in slot})
        blank = []
        for frame, page in zip(frames, spm["pageData"], strict=True):
            if not self.check_frame(spr["frames"][frame], page, sheets, textures, True):
                blank.append(frame)
        # Invisible helper with a hit box and a delay in the unused square animation.
        self.assertEqual([376, 2259], blank)
        self.assertTrue(spm["pageData"][frames.index(376)]["hitFlag"] & 1)
        self.assertEqual(847, len(frames))
        for slot, anim in enumerate(spr["anims"]):
            if anim:
                for src, dst in zip(anim, spm["animData"][slot]["patData"], strict=True):
                    self.assertEqual(src["frame"], frames[dst["pageNo"][0]])
                    self.assertEqual(0 if len(anim) == 1 else (src["wait"] + 1) * 2, dst["waitFrame"])


if __name__ == "__main__":
    unittest.main()
