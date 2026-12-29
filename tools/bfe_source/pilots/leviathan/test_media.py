"""Verify the original pilot layers, full-size shell poses and both VSE banks."""
from collections import Counter
import json
from pathlib import Path
import struct
import unittest

from PIL import Image, ImageOps

from pilots.leviathan.media import OUTPUT, ROLES, SPRITES
from prepare import DISC, Disc, cstring, digest
from prepare_art import bitmap
from pilots.trio.media import afs_members, panels, pose, reader, sprite_pose, stand_bitmap, voices


class LeviathanMediaTest(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.disc = Disc(DISC).__enter__()
        cls.addClassCleanup(cls.disc.__exit__, None, None, None)
        cls.read = staticmethod(reader(cls.disc))
        cls.afs = afs_members(cls.disc, ROLES)

    def test_pilots_and_hud(self):
        info, grid = self.read("STANDINFO.DAT"), bitmap(self.read("MEKAPNL.GRP"))
        self.assertIn("橘 玲佳".encode("cp932"), self.read("TSUKINA03.BIN"))
        self.assertIn("水坂 憐".encode("cp932"), self.read("REN01A.BIN"))
        with self.assertRaisesRegex(ValueError, "opaque"):
            stand_bitmap(self.read("REIK1B1_00.BMP"))
        for role, layer, panel in zip(ROLES, ("REIK1B1_00.BMP", "RENN1B-_00.BMP"), (73, 74)):
            folder = OUTPUT / role.name
            meta = json.loads((folder / "media.json").read_bytes())
            pilot, rect, sources = pose(self.read, info, role.stand)
            self.assertEqual(layer, sources[-1])
            self.assertEqual((sources, rect, panel), (meta["standSources"], meta["stand"], meta["panel"]))
            self.assertEqual(8, len(meta["images"]))
            self.assertEqual({p.name for p in folder.glob("*.png")}, set(meta["images"]))
            for name, sha in meta["images"].items():
                with self.subTest(name=name), Image.open(folder / name) as image:
                    self.assertEqual(sha, digest((folder / name).read_bytes()))
                    self.assertEqual("RGBA", image.mode)
                    self.assertEqual((0, 255), image.getchannel("A").getextrema())
                    if name.endswith("_STAND.png"):
                        self.assertEqual((pilot.width * 2, pilot.height * 2), image.size)
                        self.assertEqual(pilot.getchannel("A").resize(image.size, Image.Resampling.BICUBIC).tobytes(),
                                         image.getchannel("A").tobytes())
            for name, original in panels(role, pilot, grid).items():
                with Image.open(folder / name) as image:
                    self.assertEqual(original.tobytes(), image.tobytes())
                    self.assertLessEqual(image.getbbox()[2], image.width - 2)
                    self.assertLessEqual(image.getbbox()[3], image.height - 2)

    def test_original_shells_and_unoutlined_thumbnails(self):
        for role, pair, source, size in zip(ROLES, ([1, 16], [272, 280]),
                                            ("LEVIATHAN000.GRP", "LEVIATHAN006.GRP"), ((288, 296), (400, 360))):
            folder = OUTPUT / role.name
            meta = json.loads((folder / "media.json").read_bytes())
            self.assertEqual(pair, meta["frames"])
            self.assertEqual(pair[1], meta["mekaFrame"])
            self.assertEqual([role.name.upper() + ".SPR", source], meta["mekaSources"])
            for i, (frame, width) in enumerate(zip(pair, (72, 80)), 1):
                shell, atlas = sprite_pose(role, SPRITES, frame)
                self.assertEqual(source, atlas)
                icon = ImageOps.contain(shell.crop(shell.getbbox()), (width - 4, 88), Image.Resampling.LANCZOS)
                page = Image.new("RGBA", (width, 96))
                page.paste(icon, ((width - icon.width) // 2, 91 - icon.height))
                with Image.open(folder / f"s_{role.name.lower()}_{i}.png") as image:
                    self.assertEqual(page.tobytes(), image.tobytes())
            self.assertEqual(size, shell.size)
            with Image.open(folder / (role.name.upper() + "_MEKA.png")) as image:
                self.assertEqual((size[0] * 2, size[1] * 2), image.size)
                self.assertEqual(shell.getchannel("A").resize(image.size, Image.Resampling.BICUBIC).tobytes(),
                                 image.getchannel("A").tobytes())
                x, y, w, h = meta["meka"]
                self.assertAlmostEqual(w / image.width, h / image.height, delta=.01)
                self.assertLessEqual(abs(x + w / 2), 1)
                self.assertLessEqual(abs(y + h / 2 + 232.5), 1)

    def test_disc_order_and_silent_categories(self):
        self.assertEqual(25, len(self.afs))
        for role, speaker, first, count in zip(ROLES, ("Reika", "Renn"), (245, 275), (30, 20)):
            folder = OUTPUT / role.name
            data = json.loads((folder / "media.json").read_bytes())
            self.assertEqual(speaker, data["speaker"])
            bank = role.name.upper() + ".DAT"
            table = self.read(bank)
            clips = data["clips"]
            self.assertEqual(set(range(first, first + count)), {c["afs"] for c in clips})
            self.assertEqual({0: count // 2, 1: count // 2}, Counter(c["variant"] for c in clips))
            # The separate story index covers only Renn's four non-DAT clips.
            story = {f"RennStory{cue}.ogg" for cue in ("108472", "109682", "109196", "108491")}
            if role.name != "Leviathan2" or not (folder / "renn-story.json").exists():
                story = set()
            self.assertEqual({p.name for p in folder.glob("*.ogg")}, {c["audio"] for c in clips} | story)
            for c in clips:
                self.assertEqual(bank, c["bank"])
                slot = c["category"] * 4 + c["choice"]
                alias = cstring(table[slot * 32:slot * 32 + 32])
                self.assertEqual(alias, c["alias"])
                self.assertTrue(alias.startswith(speaker))
                member = self.afs[Path(alias).stem.upper()][c["variant"]]
                self.assertEqual((member.index, member.name), (c["afs"], c["adx"]))
                self.assertEqual(digest(self.disc.read(member)), c["sourceSha"])
                audio = (folder / c["audio"]).read_bytes()
                self.assertEqual(digest(audio), c["oggSha"])
                self.assertEqual((1, 24000), struct.unpack_from("<BI", audio, audio.index(b"\x01vorbis") + 11))
            rows = {c["alias"]: c["category"] for c in clips}
            self.assertEqual(7, rows[speaker + "0901.wav"])
            a, b = self.afs[speaker.upper() + "0901"]
            self.assertEqual(a.name, b.name)
            self.assertNotEqual(self.disc.read(a), self.disc.read(b))
            if speaker == "Renn":
                self.assertTrue({0, 1, 2}.isdisjoint(rows.values()))
                self.assertEqual(11, rows["Renn0402.wav"])
            else:
                self.assertEqual(3, rows["Reika0402.wav"])
        with self.assertRaisesRegex(ValueError, "Reika0101"):
            voices(ROLES[1], lambda _: self.read("LEVIATHAN.DAT"), self.disc, self.afs)


if __name__ == "__main__":
    unittest.main()
