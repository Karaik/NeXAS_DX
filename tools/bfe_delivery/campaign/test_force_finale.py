"""Verify the assembled HellEX135 script without starting the game."""
import json
from pathlib import Path
import struct
import unittest

from campaign.force_finale import verify_finale


ROOT = Path(__file__).resolve().parents[3]
RECEIPT = ROOT / "target/bfe-neko-builds/latest.json"


@unittest.skipUnless(RECEIPT.is_file(), "Build the combined campaign to check the native script")
class ForceFinaleTest(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        assets = Path(json.loads(RECEIPT.read_bytes())["assetRoot"])
        cls.script = (assets.parent / "overdrive/HellEX135.bin").read_bytes()
        cls.row = json.loads((ROOT / "src/main/resources/stage/nightmare.json").read_bytes())["stages"][134]

    def test_native_finale_matches_the_scenario_and_rejects_bad_calls(self):
        self.assertEqual([122, 114, 125], [u["mekaId"] for u in self.row["opening"]])
        verify_finale(self.row, self.script)
        # Change only a single integer parameter. Avoid searching raw data for
        # an actor number, which can occur in coordinates or an unrelated bank.
        for method, args, index in ((541, [122, 127, 0, -1], 2), (542, [114, 127, 0, -1], 2),
                                    (573, [3, 3], 1), (586, [1, 7, 20], 2), (586, [2, 4, 20], 2),
                                    (553, [0, 1, -1, 16, 1552, 1616, 1000, 180], 5),
                                    (258, [100, 186, 186, 400, 300, 0], 1), (572, [3, 0], 1)):
            with self.subTest(method=method, args=args):
                encoded = b"".join(struct.pack("<4i", 0, value, 5, 0) for value in args)
                encoded += struct.pack("<ii", 7, len(args) << 16 | method)
                self.assertEqual(1, self.script.count(encoded))
                bad = bytearray(self.script)
                bad[bad.index(encoded) + index * 16 + 4] ^= 1
                with self.assertRaisesRegex(ValueError, "HellEX135"):
                    verify_finale(self.row, bad)

    def test_the_tooru_first_template_cannot_use_the_new_ai_or_camera(self):
        legacy = json.loads((ROOT / "src/test/resources/stage/legacy-235.json").read_bytes())
        with self.assertRaisesRegex(ValueError, "AI"):
            verify_finale(legacy, self.script)
        # A custom fight at the same slot must not be forced into either template.
        verify_finale(dict(self.row, mapId=510), b"")
        verify_finale(dict(self.row, opening=self.row["opening"][:2]), b"")


if __name__ == "__main__":
    unittest.main()
