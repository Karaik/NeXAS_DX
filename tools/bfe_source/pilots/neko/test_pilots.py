"""Disc-independent checks for the prepared PS2 bonus pack (when available)."""
import json
import struct
import unittest

from prepare import digest
from neko_bundle import CACHE, inventory, MANIFEST


@unittest.skipUnless((CACHE / MANIFEST).is_file(), "Build the PS2 bonus inputs first")
class NekoInputTest(unittest.TestCase):
    def test_exact_delivery_files_and_unique_banks(self):
        manifest = json.loads((CACHE / MANIFEST).read_bytes())
        self.assertEqual(inventory(CACHE), manifest["files"])
        self.assertFalse(any("/source/" in key or key.endswith((".adx", ".pss", ".spr.json", ".spm.json"))
                             for key in manifest["files"]))
        seen = set()
        for name, count in zip(("Shindou", "Kiyoka", "Hiyori", "Fau"), (59, 32, 37, 33)):
            folder = CACHE / "neko/media" / name
            data = json.loads((folder / "media.json").read_bytes())
            self.assertEqual(count, len(data["clips"]))
            for clip in data["clips"]:
                self.assertNotIn(clip["audio"].lower(), seen)
                seen.add(clip["audio"].lower())
                raw = (folder / clip["audio"]).read_bytes()
                self.assertTrue(raw.startswith(b"OggS"))
                self.assertGreater(clip["seconds"], 0)
                self.assertEqual(digest(raw), clip["oggSha"])
            for state in (1, 2):
                icon = (folder / f"s_{name.lower()}_{state}.png").read_bytes()
                self.assertEqual(struct.unpack_from(">II", icon, 16), (64 + state * 8, 96))
        self.assertEqual(161, len(seen))

    def test_specialties_survive_the_real_conversion(self):
        data = json.loads((CACHE / "neko/actions/actions.json").read_bytes())["characters"]
        rows = {name: actor["weapons"] for name, actor in data.items()}
        for name, slot in (("shindou", 18), ("kiyoka", 54), ("hiyori", 60), ("fau", 19)):
            self.assertLess(rows[name][slot]["heat"], max(w[slot]["heat"] for w in rows.values()))
        self.assertGreater(rows["shindou"][18]["power"], rows["kiyoka"][18]["power"])
        self.assertGreater(rows["fau"][20]["power"], rows["hiyori"][20]["power"])
        self.assertEqual(len(set(tuple(w["heat"] for w in row) for row in rows.values())), 4)
        self.assertFalse(any("レベル" in w["description"] for row in rows.values() for w in row))

    def test_complete_equipment_and_distinct_signature_actions(self):
        data = json.loads((CACHE / "neko/actions/actions.json").read_bytes())
        self.assertTrue(set(map(str, (460, 461, 462, 465, 468, 480, 481, 482, 483, 484, 485, 506, 507)))
                        <= data["projectiles"].keys())
        self.assertEqual(set(data["shared"]), {"Tama02.waz", "Tama04.waz", "Laser.waz"})
        for name, signature in {"shindou": 206, "kiyoka": 211, "hiyori": 195, "fau": 210}.items():
            actor = data["characters"][name]
            items = actor["weapons"]
            self.assertEqual([x["skill"] for x in items], list(range(12, 97)))
            self.assertEqual([x["fc"] for x in items], [False] * 64 + [True] * 21)
            self.assertEqual(97, actor["initializer"])
            self.assertEqual(len(set(actor["loadout"])), 12)
            self.assertTrue(all(i in range(64) for i in actor["loadout"]))
            self.assertEqual(signature, items[actor["fc"]]["sourceIndex"])
            self.assertTrue(all(0 < x["heat"] <= 22 for x in items[:64]))
            self.assertEqual(len(set(x["code"] for x in items)), len(items))


if __name__ == "__main__":
    unittest.main()
