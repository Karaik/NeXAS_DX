import tempfile
import unittest
from io import BytesIO
from pathlib import Path

import prepare
from PIL import Image


class PrepareTest(unittest.TestCase):
    def test_existing_asset_is_reused_and_conflict_stops_all_writes(self):
        scratch = prepare.ROOT / "target/bfe-tmp/source"
        scratch.mkdir(parents=True, exist_ok=True)
        with tempfile.TemporaryDirectory(dir=scratch) as name:
            root = Path(name)
            old, new = root / "old.ogg", root / "new.ogg"
            old.write_bytes(b"original")
            before = old.stat().st_mtime_ns
            prepare.publish(root, {"old.ogg": b"original"})
            self.assertEqual(before, old.stat().st_mtime_ns)
            with self.assertRaises(FileExistsError):
                prepare.publish(root, {"new.ogg": b"new", "old.ogg": b"changed"})
            self.assertFalse(new.exists())
            self.assertEqual(b"original", old.read_bytes())
            with self.assertRaises(ValueError):
                prepare.publish(root, {"../escape.ogg": b"no"})

    def test_slpm_65904_sector_bank_sizes_and_duplicate_grp_names(self):
        with prepare.Disc(prepare.DISC) as disc:
            table = disc.allpac()
            self.assertEqual([4336, 4337], [r.index for r in table if r.name == "TOORU001.GRP"])
            self.assertEqual(490442, table[2650].size)
            self.assertEqual(349982, table[4331].size)
            self.assertEqual("e50a2dea6d84d4e239c40038ca9a89cef5f04b9f9f0922ecef9a8a6af8afb886",
                             prepare.digest(disc.read(table[4331])))
            self.assertEqual(1536, len(disc.read(table[4335])))
            clips = list(disc.voices())
            self.assertEqual(list(range(435, 464)), [r.index for r in clips])
            self.assertEqual("Tooru0101A.adx", clips[0].name)
            self.assertEqual("0f248115dad2e128a51b0b189b2aaf8d270123cae0123d2b36c0e763b33ba5f5",
                             prepare.digest(disc.read(clips[0])))
            self.assertEqual("TOORU0911", disc.aliases()[463])

    def test_portrait_has_transparent_corners_and_a_solid_face(self):
        with prepare.Disc(prepare.DISC) as disc:
            row, png = prepare.portrait(disc)
        self.assertEqual("ST_TORU100.BMP", row.name)
        image = Image.open(BytesIO(png))
        self.assertEqual((48, 48), image.size)
        self.assertEqual(0, image.getpixel((0, 0))[3])
        self.assertEqual(255, image.getpixel((24, 33))[3])
        self.assertGreater(image.getpixel((24, 33))[0], 150)


if __name__ == "__main__":
    unittest.main()
