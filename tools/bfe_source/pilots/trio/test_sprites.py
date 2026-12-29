"""Source-format and prepared-sprite checks. No extracted data is modified."""
import json
import struct
import unittest

import numpy as np
from PIL import Image

from prepare import DISC, ROOT, Disc, digest
from pilots.trio.sprites import (KOU, MAIN, OTHER, OUT, SKILL, VARIANT, basic_animations, decode_tile,
                         parse_sprite, split_mrg, spm_bytes, verify_spm)

KOU_JSON = ROOT / "src/main/resources/spmBsdxJson/kou.spm.json"


def load(path):
    return json.loads(path.read_text(encoding="utf-8"))


class SpriteFormatTest(unittest.TestCase):
    def test_vq_vectors_clut_and_transparency(self):
        tile = bytearray(6144)
        for i in (0, 8, 16, 200):
            tile[4 * i:4 * i + 4] = bytes([i, 42, 63, 127 if i else 0])
        tile[1024:1028] = bytes([0, 8, 16, 208])
        image = decode_tile(tile, 128, 128)
        self.assertEqual((0, 0, 0, 0), image.getpixel((0, 0)))
        self.assertEqual((16, 42, 63, 255), image.getpixel((1, 0)))
        self.assertEqual((8, 42, 63, 255), image.getpixel((0, 1)))
        self.assertEqual((200, 42, 63, 255), image.getpixel((1, 1)))
        with self.assertRaises(ValueError):
            decode_tile(tile[:-2], 128, 128)

    def test_shared_effect_palettes(self):
        palette = np.zeros((256, 4), dtype=np.uint8)
        palette[:, 0] = np.arange(256)
        palette[:, 3] = 127
        image = decode_tile(bytes([0x21, 0x43]), 2, 2, palette[:16])
        self.assertEqual([1, 2, 3, 4], list(image.getchannel("R").tobytes()))
        image = decode_tile(bytes([0, 8, 16, 255]), 2, 2, palette)
        self.assertEqual([0, 16, 8, 255], list(image.getchannel("R").tobytes()))

    def test_large_mrg_lengths_and_truncation(self):
        data = bytes(66000)
        mrg = struct.pack("<6s5H", b"mrgd00", 1, 0, 0, 33, len(data) & 65535) + data
        self.assertEqual([data], split_mrg(mrg))
        with self.assertRaises(ValueError):
            split_mrg(mrg[:-1])

    def test_reference_tooru_uses_both_hit_encodings(self):
        root = ROOT / "src/main/resources/game/bfe/ps2/spr"
        index = (root / "TOORU.SPR").read_bytes()
        data = (root / "TOORU.MZX").read_bytes()
        source = parse_sprite("TOORU", index, data)
        self.assertEqual(3960, len(source["frames"]))
        self.assertEqual([0, 4, 13, 14, 15], list(source["frames"][0]["rects"]))
        self.assertEqual([2, 11, 14, 15, 16, 17], list(source["frames"][1153]["rects"]))
        self.assertEqual(1, source["frames"][5]["parts"][0]["mirror"])
        with self.assertRaises(ValueError):
            parse_sprite("GENHA", index, data)
        with self.assertRaises(ValueError):
            parse_sprite("TOORU", index[:-1] + b"\x01", data)

    @unittest.skipUnless(KOU_JSON.is_file(), "Generate BSDX JSON before verifying the SPM writer")
    def test_spm_binary_matches_original_kou(self):
        kou = load(KOU_JSON)
        self.assertEqual(KOU.read_bytes(), spm_bytes(kou))
        for i, basic in enumerate(basic_animations()):
            self.assertEqual({key: kou["animData"][i][key] for key in basic}, basic)


@unittest.skipUnless(OUT.is_dir(), "Prepare the local trio sprites first")
class PreparedSpriteTest(unittest.TestCase):
    @unittest.skipUnless(DISC.exists(), "SLPM-65904 unavailable")
    def test_every_ps2_record_and_source_hash(self):
        with Disc(DISC) as disc:
            rows = disc.allpac()
            for name in [*MAIN, *VARIANT.values()]:
                with self.subTest(unit=name):
                    folder = OUT / name
                    info = load(folder / "source-index.json")
                    for record in info["files"]:
                        member = rows[record["index"]]
                        self.assertEqual(record["name"], member.name)
                        self.assertEqual(record["sha256"], digest(disc.read(member)))
                    index, data = (disc.read(rows[m["index"]]) for m in info["files"][:2])
                    sprite = parse_sprite(name, index, data)
                    self.assertEqual(json.loads(json.dumps(sprite)), load(folder / (name.lower() + ".spr.json")))

    def test_all_animations_and_pages(self):
        names = set()
        for name, target in MAIN.items():
            folder = OUT / name
            spm = load(folder / (target + ".spm.json"))
            verify_spm(spm, folder, name == "EFFECT")
            self.assertEqual(spm_bytes(spm), (folder / (target + ".spm")).read_bytes())
            textures = [image["imageName"] for image in spm["imageData"]]
            self.assertEqual(set(textures), {p.name for p in (folder / "png").glob("*.png")})
            self.assertTrue(names.isdisjoint(n.casefold() for n in textures))
            names.update(n.casefold() for n in textures)
            forms = [(name, 0 if name == "EFFECT" else SKILL)]
            if name in VARIANT:
                forms.append((VARIANT[name], OTHER))
            base = 0
            for form, shift in forms:
                source = load(OUT / form / (form.lower() + ".spr.json"))
                for slot, anim in enumerate(source["anims"]):
                    if not anim:
                        continue
                    converted = spm["animData"][shift + slot]
                    self.assertEqual(len(anim), converted["numPat"])
                    for src, dst in zip(anim, converted["patData"], strict=True):
                        wait = 0 if name == "EFFECT" and len(anim) == 1 else 2 * (1 + src["wait"])
                        self.assertEqual(wait, dst["waitFrame"])
                        if name != "EFFECT":
                            self.assertEqual([base + src["frame"]], dst["pageNo"])
                            self.assertEqual(0, converted["animReverseDirection"])
                base += len(source["frames"])
        self.assertEqual(152, len(names))

    def test_missing_boxes_recovered_only_on_target_pages(self):
        for name, anim, count in (("YAGISAWA", 167, 8), ("EFFECT", 52, 19)):
            spm = load(OUT / name / (MAIN[name] + ".spm.json"))
            recovery, = load(OUT / name / "source-index.json")["recoveredAttacks"]
            frames = {p["pageNo"][0] + d for p in spm["animData"][anim]["patData"]
                      for d in range(1 if name == "EFFECT" else 8)}
            self.assertEqual(count, len(frames))
            self.assertEqual(frames, {row["page"] for row in recovery["hits"]})
            for i in frames:
                self.assertTrue(spm["pageData"][i]["hitFlag"] & 1)
                self.assertEqual(2, spm["pageData"][i]["hitRects"][0]["unk0"])

    def test_all_mech_chips_keep_pixels_positions_and_blending(self):
        def rectangle(r):
            return tuple(r[k] for k in ("left", "top", "right", "bottom"))

        checked = 0
        for unit, name in MAIN.items():
            if unit == "EFFECT":
                continue
            spm = load(OUT / unit / (name + ".spm.json"))
            textures = [Image.open(OUT / unit / "png" / q["imageName"]).convert("RGBA") for q in spm["imageData"]]
            pages = iter(spm["pageData"])
            for form in ([unit, VARIANT[unit]] if unit in VARIANT else [unit]):
                src = load(OUT / form / (form.lower() + ".spr.json"))
                sheets = [Image.open(OUT / form / "source" / (n + ".png")).convert("RGBA") for n in src["images"]]
                for frame in src["frames"]:
                    page = next(pages)
                    flip = frame["parts"][0]["mirror"]
                    flags = [p["drawAttr"] for p in frame["parts"][1:]] + [frame["attr"]]
                    visible = False
                    for part, chip, attr in zip(frame["parts"], page["chipData"], flags, strict=True):
                        expected = sheets[part["image"]].crop(part["src"])
                        left, top, right, bottom = part["dst"]
                        if flip:
                            left, right = -right, -left
                            expected = expected.transpose(Image.Transpose.FLIP_LEFT_RIGHT)
                        self.assertEqual((left, top, right, bottom), rectangle(chip["dstRect"]))
                        if attr in (8, 1024, 2048):
                            pixels = np.array(expected).astype(np.int32)
                            rgb = pixels[:, :, :3]
                            maximum = rgb.max(axis=2)
                            pixels[:, :, :3] = rgb * 255 // np.maximum(maximum[:, :, None], 1)
                            pixels[:, :, 3] = np.rint(maximum * {8: 1, 1024: 0.5, 2048: 0.25}[attr])
                            expected = Image.fromarray(pixels.astype(np.uint8))
                            self.assertEqual(256, chip["drawOption"])
                        else:
                            self.assertEqual({0: 0, 4: 128}[attr], chip["drawOption"])
                        actual = textures[chip["imageNo"]].crop(rectangle(chip["srcRect"]))
                        self.assertEqual(expected.tobytes(), actual.tobytes())
                        visible |= bool(actual.getbbox())
                        checked += 1
                    self.assertTrue(visible)
            self.assertIsNone(next(pages, None))
        self.assertEqual(8405, checked)

    def test_boss_keeps_the_matching_bachelor_chip(self):
        rect = (296, 496, 320, 528)
        with Image.open(OUT / "BACHELOR/source/bachelor007.png") as normal, \
                Image.open(OUT / "BACHELOR_BOSS/source/bachelor_boss007.png") as boss:
            self.assertTrue(normal.crop(rect).getbbox())
            self.assertEqual(normal.crop(rect).tobytes(), boss.crop(rect).tobytes())


if __name__ == "__main__":
    unittest.main()
