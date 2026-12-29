"""Verify the second menu and voice set against the original SLPM-65904 data."""
from collections import Counter
import json
from pathlib import Path
import struct
import unittest

from PIL import Image, ImageOps

from prepare import CATEGORIES, DISC, Disc, cstring, digest
from pilots.second.media import OUTPUT, ROLES, SPRITES, voices
from pilots.trio.media import afs_members, panels, pose, reader
from prepare_art import bitmap


class SecondMediaTest(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.disc = Disc(DISC).__enter__()
        cls.addClassCleanup(cls.disc.__exit__, None, None, None)
        cls.read = staticmethod(reader(cls.disc))
        cls.afs = afs_members(cls.disc, ROLES)

    def test_disc_layers_and_menu_positions(self):
        info = self.read("STANDINFO.DAT")
        for role, files, focus in zip(ROLES, [
                ("KUWO1A1_02.BMP", "STANDMEKA_QUWON01B.BMP"),
                ("AYAN2--_04.BMP", "STANDMEKA_AYANEARMY01B.BMP"),
                ("TUKI1--_02.BMP", "STANDMEKA_TUKINA01A.BMP")],
                [(306, 60), (294, 52), (170, 72)]):
            folder = OUTPUT / role.name
            meta = json.loads((folder / "media.json").read_bytes())
            for kind, last, (x, y) in zip(("stand", "meka"), files, (role.eyes[:2], focus)):
                with self.subTest(role=role.name, kind=kind):
                    image, rect, layers = pose(self.read, info, getattr(role, kind))
                    self.assertEqual(last, layers[-1])
                    self.assertEqual(layers, meta[kind + "Sources"])
                    self.assertEqual(rect, meta[kind])
                    left, top, width, height = rect
                    self.assertGreaterEqual(image.getpixel((x, y))[3], 250)
                    self.assertLessEqual(abs(left + x * width / image.width), 35)
                    self.assertTrue(-436 <= top + y * height / image.height <= -298)
                    self.assertGreaterEqual(top + height, 0)
                    self.assertAlmostEqual(width / image.width, height / image.height, delta=.01)
                    with Image.open(folder / f"{role.name.upper()}_{kind.upper()}.png") as published:
                        self.assertEqual((image.width * 2, image.height * 2), published.size)
                        alpha = image.getchannel("A").resize(published.size, Image.Resampling.BICUBIC)
                        self.assertEqual(alpha.tobytes(), published.getchannel("A").tobytes())

    def test_complete_hud_and_thumbnail_set(self):
        info = self.read("STANDINFO.DAT")
        grid = bitmap(self.read("MEKAPNL.GRP"))
        for role, panel in zip(ROLES, (68, 8, 46)):
            folder = OUTPUT / role.name
            meta = json.loads((folder / "media.json").read_bytes())
            self.assertEqual(panel, meta["panel"])
            self.assertEqual([1, 0], meta["frames"])
            self.assertEqual(8, len(meta["images"]))
            self.assertEqual({p.name for p in folder.glob("*.png")}, set(meta["images"]))
            pilot = pose(self.read, info, role.stand)[0]
            hud = panels(role, pilot, grid)
            for filename, sha in meta["images"].items():
                with self.subTest(image=filename), Image.open(folder / filename) as image:
                    self.assertEqual(sha, digest((folder / filename).read_bytes()))
                    self.assertEqual("RGBA", image.mode)
                    self.assertEqual((0, 255), image.getchannel("A").getextrema())
                    if filename in hud:
                        self.assertEqual(hud[filename].tobytes(), image.tobytes())
                        self.assertLessEqual(image.getbbox()[2], image.width - 2)
                        self.assertLessEqual(image.getbbox()[3], image.height - 2)
                    if filename.startswith("s_"):
                        self.assertEqual((72 if filename.endswith("1.png") else 80, 96), image.size)
                        self.assertEqual(91, image.getbbox()[3])
        # Reconstruct the two chips independently. The lower 8x8 piece finishes the foot.
        with Image.open(SPRITES / "TUKINA/source/tukina04.png") as atlas:
            frame = Image.new("RGBA", (64, 88))
            frame.paste(atlas.crop((80, 0, 144, 80)))
            frame.paste(atlas.crop((0, 256, 8, 264)), (40, 80))
        icon = ImageOps.contain(frame.crop(frame.getbbox()), (68, 88), Image.Resampling.LANCZOS)
        expected = Image.new("RGBA", (72, 96))
        expected.paste(icon, ((72 - icon.width) // 2, 91 - icon.height))
        with Image.open(OUTPUT / "Tukina/s_tukina_1.png") as image:
            self.assertEqual(expected.tobytes(), image.tobytes())

    def test_every_alias_and_recording(self):
        self.assertEqual(62, len(self.afs))
        for role, start, count in zip(ROLES, (213, 41, 295), (32, 32, 60)):
            folder = OUTPUT / role.name
            meta = json.loads((folder / "media.json").read_bytes())
            clips = meta["clips"]
            self.assertEqual(count, len(clips))
            self.assertEqual(set(range(start, start + count)), {c["afs"] for c in clips})
            self.assertEqual({0: count // 2, 1: count // 2}, Counter(c["variant"] for c in clips))
            self.assertEqual({p.name for p in folder.glob("*.ogg")}, {c["audio"] for c in clips})
            self.assertEqual(count, len({c["audio"].lower() for c in clips}))
            for clip in clips:
                slot = clip["category"] * 4 + clip["choice"]
                alias = cstring(self.read(clip["bank"])[32 * slot:32 * slot + 32])
                self.assertEqual(alias, clip["alias"])
                self.assertEqual(CATEGORIES[clip["category"]], clip["event"])
                source = self.afs[Path(alias).stem.upper()][clip["variant"]]
                self.assertEqual((source.index, source.name), (clip["afs"], clip["adx"]))
                self.assertEqual(digest(self.disc.read(source)), clip["sourceSha"])
                ogg = (folder / clip["audio"]).read_bytes()
                self.assertEqual(clip["oggSha"], digest(ogg))
                self.assertEqual(b"OggS", ogg[:4])
                self.assertEqual((1, 24000), struct.unpack_from("<BI", ogg, ogg.index(b"\x01vorbis") + 11))
            slots = {c["alias"]: (c["bank"], c["category"], c["choice"]) for c in clips}
            if role.name == "Quwon":
                self.assertEqual(("QUWON.DAT", 11, 0), slots["Quwon0401.wav"])
                self.assertEqual(("QUWON.DAT", 3, 0), slots["Quwon0402.wav"])
            elif role.name == "Ayane":
                self.assertEqual(("AYANE_BOSS.DAT", 7, 0), slots["Ayane0911.wav"])
                self.assertEqual(15, sum(bank == "AYANE.DAT" for bank, _, _ in slots.values()))
            else:
                self.assertEqual(("TUKINA_B.DAT", 0, 3), slots["Tukina0311.wav"])
                self.assertEqual({"TUKINA_A.DAT": "TUKINA.DAT", "TUKINA_BOSS.DAT": "TUKINA_B.DAT"},
                                 meta["equivalentBanks"])
                for other, bank in meta["equivalentBanks"].items():
                    self.assertEqual(self.read(other), self.read(bank))

    def test_reject_incomplete_pairs_and_changed_mirrors(self):
        broken = dict(self.afs, QUWON0101=self.afs["QUWON0101"][:1])
        with self.assertRaisesRegex(ValueError, "Quwon0101"):
            voices(ROLES[0], self.read, self.disc, broken)
        with self.assertRaisesRegex(ValueError, "TUKINA_A"):
            voices(ROLES[2], lambda name: b"" if name == "TUKINA_A.DAT" else self.read(name),
                   self.disc, self.afs)


if __name__ == "__main__":
    unittest.main()
