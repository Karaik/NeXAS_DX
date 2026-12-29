"""Rebuild both combat sprites from the disc and check every direction."""
import unittest

from PIL import Image

from pilots.leviathan.sprites import DISC, KIT, MAIN, OUT, build, scaled
from pilots.second.sprites import verify_visible
from pilots.trio.codecs import read_json
from pilots.trio.sprites import SKILL, spm_bytes, verify_spm


class LeviathanSpriteTest(unittest.TestCase):
    def test_disc_rebuild(self):
        build(DISC, KIT, list(MAIN), OUT, check=True)

    def test_originals_and_scaled_player_copies(self):
        image_names = set()
        for unit, name in MAIN.items():
            directory = OUT / unit
            info = read_json(directory / "source-index.json")
            original = read_json(directory / (unit.lower() + ".spr.json"))
            spm = read_json(directory / (name + ".spm.json"))
            self.assertEqual((368, 512), (len(original["frames"]), len(original["anims"])))
            self.assertEqual((83, 260), (info["slots"], info["patterns"]))
            self.assertEqual((368, 9, 147), (info["pages"], info["images"], info["anims"]))
            self.assertEqual([unit + ".SPR", unit + ".MZX", unit + ".WAZ"],
                             [f["name"] for f in info["files"] if not f["name"].endswith(".GRP")])
            with Image.open(directory / "source/leviathan000.png") as original_sheet:
                self.assertEqual((1488, 1208), original_sheet.size)
            self.assertEqual([-96, -96, 96, 96], original["frames"][0]["rects"]["0"])
            body = spm["pageData"][0]
            self.assertEqual((108, 111), (body["pageWidth"], body["pageHeight"]))
            self.assertEqual(dict(left=-36, top=-36, right=36, bottom=36), body["hitRects"][0]["hitRect"])
            self.assertTrue(all(a["numPat"] for a in spm["animData"][:48]))
            self.assertTrue(all(a["numPat"] == 14 for a in spm["animData"][:5]))
            for n, source in enumerate(original["anims"][:87]):
                result = spm["animData"][SKILL + n]
                self.assertEqual([(p["frame"], 2 * (1 + p["wait"])) for p in source],
                                 [(p["pageNo"][0], p["waitFrame"]) for p in result["patData"]])
                if source:
                    self.assertEqual((3, 0), (result["animRotateDirection"], result["animReverseDirection"]))
            for image in spm["imageData"]:
                filename = image["imageName"]
                self.assertTrue(filename.startswith(name + "_"))
                self.assertNotIn(filename.casefold(), image_names)
                image_names.add(filename.casefold())
            self.assertEqual((directory / (name + ".spm")).read_bytes(), spm_bytes(spm))
            verify_spm(spm, directory, False)
            verify_visible(spm, directory)

    def test_teleport_and_renewed_contact_areas(self):
        for unit, name in MAIN.items():
            directory = OUT / unit
            original = read_json(directory / (unit.lower() + ".spr.json"))
            pages = read_json(directory / (name + ".spm.json"))["pageData"]
            info = read_json(directory / "source-index.json")
            second = unit == "LEVIATHAN2"
            self.assertEqual(5 if second else 3, info["attackEvents"])
            self.assertEqual(8 if second else 0, len(info["recoveredAttacks"]))
            for d in range(8):
                shell, vanish = pages[304 + d], pages[360 + d]
                self.assertEqual(shell["pageRect"], vanish["pageRect"])
                self.assertEqual(128, vanish["chipData"][0]["drawOption"])
                self.assertEqual(0, vanish["hitFlag"])
                self.assertEqual({"6", "14"}, set(original["frames"][280 + d]["rects"]))
                self.assertEqual(7 if second else 0, pages[280 + d]["hitFlag"] & 7)
                for page in (200, 208, 216, 224, 304):
                    self.assertTrue(pages[page + d]["hitFlag"] & 1)
                if second:
                    for j, slot in enumerate(("1", "2", "4")):
                        donor = original["frames"][200 + d]["rects"][slot]
                        self.assertEqual(scaled(donor), tuple(pages[280 + d]["hitRects"][j]["hitRect"].values()))


if __name__ == "__main__":
    unittest.main()
