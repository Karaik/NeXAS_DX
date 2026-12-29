"""Test role tuning on the exact prepared roster and synthetic boundary cases."""
import json
import unittest

from neko_bundle import CACHE
from pilots.neko.roles import description, tune, direct_power, event_limits


class NekoRolesTest(unittest.TestCase):
    def test_distinct_playstyles_and_untouched_unrelated_attacks(self):
        for name, row in (("Shindou", 18), ("Kiyoka", 54), ("Hiyori", 60), ("Fau", 19)):
            with self.subTest(name=name):
                self.assertLess(tune(name, row, 22), 22)
                self.assertEqual(16, tune(name, 37, 16))
                self.assertEqual(100, direct_power(name, 37, 100))
                self.assertEqual(0, direct_power(name, row, 0))
        self.assertGreater(direct_power("Shindou", 18, 100), 100)
        self.assertGreater(direct_power("Kiyoka", 24, 100), 100)
        self.assertGreater(direct_power("Hiyori", 20, 100), 100)
        self.assertGreater(direct_power("Fau", 19, 100), 100)
        self.assertEqual(tune("Fau", 1, 3), 3)
        self.assertEqual(80, tune("Shindou", 64, 80))

    def test_timing_keeps_active_release_loop_and_landing_events(self):
        events = [dict(attack_rects=0, flags=0, anim_type=k) for k in (0, 0, 3, 0, 4)]
        events[1]["flags"] = 8
        events[3]["attack_rects"] = 2
        skill = {"phases": [{"events": events}]}
        result = event_limits(skill, {"name": "メス", "fc": False}, "Fau", 24)
        self.assertLessEqual(result[id(events[0])], 4)
        self.assertFalse(any(id(e) in result for e in events[1:]))

    @unittest.skipUnless((CACHE / "neko/actions/actions.json").is_file(), "PS2 assets not installed")
    def test_all_340_selectable_names_have_matching_fixed_level_descriptions(self):
        pilots = json.loads((CACHE / "neko/actions/actions.json").read_bytes())["characters"]
        for name, pilot in pilots.items():
            for i, item in enumerate(pilot["weapons"]):
                text = description(item["name"], item["description"])
                self.assertTrue(text)
                self.assertNotIn("レベル", text)
                self.assertEqual(text, text.encode("cp932").decode("cp932"))
                if i == 24:
                    self.assertNotIn("青龍刀", text)
                if i == 76:
                    self.assertNotIn("１５０", text)
                if name == "fau" and i == 20:
                    self.assertIn("注射器", text)
                    self.assertNotIn("ハンマー", text)
