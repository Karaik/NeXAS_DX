"""Verify the PS2 source joins, the published files and overwrite protection."""
from collections import Counter
import json
from pathlib import Path
import struct
from tempfile import TemporaryDirectory
import unittest

from PIL import Image

from prepare import DISC, Disc, cstring, digest, publish
from pilots.trio.media import OUTPUT, ROLES, WORK, afs_members, parts, pose, reader, thumbnails, voices


class TrioMediaTest(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.disc = Disc(DISC).__enter__()
        cls.addClassCleanup(cls.disc.__exit__, None, None, None)
        cls.read = staticmethod(reader(cls.disc))
        cls.afs = afs_members(cls.disc)
        cls.info = cls.read("STANDINFO.DAT")

    def test_strict_planes_and_stand_layers(self):
        raw = self.read("STANDMEKA_BACHELOR05A.BMP")
        mask, color = parts(raw)
        self.assertGreater(len(color), 65535)
        self.assertTrue(mask.startswith(b"mrgd00"))
        with self.assertRaises(ValueError):
            list(parts(raw[:-32]))
        for role, expected in zip(ROLES, [
            ("GENH1B1_12.BMP", "STANDMEKA_GENHA01F.BMP", (154, 34), (248, 128)),
            ("YAGI1A2_00.BMP", "MEKACG032.BMP", (136, 51), (344, 98)),
            ("BACH1A1_12.BMP", "STANDMEKA_BACHELOR05A.BMP", (93, 98), (170, 23)),
        ]):
            for spec, label, (x, y) in zip((role.stand, role.meka), expected[:2], expected[2:]):
                with self.subTest(role=role.name, source=label):
                    image, (left, top, width, height), sources = pose(self.read, self.info, spec)
                    self.assertEqual(label, sources[-1])
                    # Near-opaque 126 and opaque 127 are both present in the PS2 CLUT.
                    self.assertIn(image.getpixel((x, y))[3], (253, 255))
                    self.assertLessEqual(abs(left + x * width / image.width), 35)
                    self.assertTrue(-436 <= top + y * height / image.height <= -298)
                    self.assertGreaterEqual(top + height, 0)
                    self.assertAlmostEqual(width / image.width, height / image.height, delta=.01)

    def test_hud_and_selection_sizes(self):
        for role, panel in zip(ROLES, [37, 71, 3]):
            name, path = role.name, OUTPUT / role.name
            meta = json.loads((path / "media.json").read_bytes())
            expected = {f"C_{name.upper()}.png": (58, 36), f"M_{name}.png": (94, 38),
                        f"MG_{name}.png": (53, 22), f"SG_{name}.png": (37, 17),
                        f"s_{name.lower()}_1.png": (72, 96), f"s_{name.lower()}_2.png": (80, 96)}
            self.assertEqual(panel, meta["panel"])
            self.assertEqual(8, len(meta["images"]))
            self.assertEqual(set(meta["images"]), {p.name for p in path.glob("*.png")})
            for key, image in thumbnails(role).items():
                with Image.open(path / key) as published:
                    self.assertEqual(image.tobytes(), published.tobytes())
            for key, sha in meta["images"].items():
                with self.subTest(name=key), Image.open(path / key) as image:
                    self.assertEqual(sha, digest((path / key).read_bytes()))
                    self.assertEqual("RGBA", image.mode)
                    self.assertEqual((0, 255), image.getchannel("A").getextrema())
                    if key in expected:
                        self.assertEqual(expected[key], image.size)
                    else:
                        self.assertGreaterEqual(image.height, 480)
                        self.assertGreaterEqual(image.width, 360)
                    if key.startswith(("C_", "M_", "MG_", "SG_")):
                        self.assertLessEqual(image.getbbox()[2], image.width - 2)
                        self.assertLessEqual(image.getbbox()[3], image.height - 2)
                    if key.startswith("C_"):
                        self.assertIsNotNone(image.crop((0, 0, 30, 34)).getbbox())
                        self.assertIsNotNone(image.crop((32, 0, 56, 27)).getbbox())
                        self.assertIsNone(image.crop((30, 0, 32, 34)).getbbox())

    def test_both_recordings_per_alias(self):
        self.assertEqual(71, len(self.afs))
        self.assertEqual(self.read("BACHELOR2.DAT"), self.read("BACHELOR_BOSS.DAT"))
        self.assertEqual(self.read("YAGISAWA.DAT"), self.read("YAGISAWA_MOGI.DAT"))
        for role, count in zip(ROLES, (40, 30, 72)):
            path = OUTPUT / role.name
            meta = json.loads((path / "media.json").read_bytes())
            clips = meta["clips"]
            self.assertEqual(count, len(clips))
            self.assertEqual(set(range(role.first_afs, role.first_afs + count)), {c["afs"] for c in clips})
            self.assertEqual({0: count // 2, 1: count // 2}, Counter(c["variant"] for c in clips))
            self.assertEqual({p.name for p in path.glob("*.ogg")}, {c["audio"] for c in clips})
            self.assertEqual(count, len({c["audio"].lower() for c in clips}))
            for clip in clips:
                slot = clip["category"] * 4 + clip["choice"]
                alias = cstring(self.read(clip["bank"])[32 * slot:32 * slot + 32])
                self.assertEqual(clip["alias"], alias)
                source = self.afs[Path(alias).stem.upper()][clip["variant"]]
                self.assertEqual(clip["adx"], source.name)
                self.assertEqual(clip["afs"], source.index)
                self.assertEqual(clip["sourceSha"], digest(self.disc.read(source)))
                ogg = (path / clip["audio"]).read_bytes()
                self.assertEqual(clip["oggSha"], digest(ogg))
                self.assertEqual(b"OggS", ogg[:4])
                self.assertEqual((1, 24000), struct.unpack_from("<BI", ogg, ogg.index(b"\x01vorbis") + 11))
        for key in ("BACHELOR0901", "BACHELOR0911"):
            first, second = self.afs[key]
            self.assertEqual(first.name, second.name)
            self.assertNotEqual(self.disc.read(first), self.disc.read(second))

    def test_missing_recording_is_an_error(self):
        broken = dict(self.afs, GENHA0101=self.afs["GENHA0101"][:1])
        with self.assertRaisesRegex(ValueError, "Genha0101"):
            voices(ROLES[0], self.read, self.disc, broken)

    def test_conflicts_are_checked_before_writes(self):
        WORK.mkdir(parents=True, exist_ok=True)
        with TemporaryDirectory(dir=WORK) as tmp:
            path = Path(tmp)
            (path / "media.json").write_bytes(b"old")
            files = {"first.png": b"picture", "media.json": b"new"}
            with self.assertRaises(FileExistsError):
                publish(path, files)
            self.assertFalse((path / "first.png").exists())
            self.assertEqual(b"old", (path / "media.json").read_bytes())


if __name__ == "__main__":
    unittest.main()
