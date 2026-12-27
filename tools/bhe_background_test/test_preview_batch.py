"""Batch coverage and evidence checks; never touches a real save."""
from pathlib import Path
import sys
import unittest

TOOLS = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(TOOLS))
from bhe_background_test import preview_batch


class BatchTest(unittest.TestCase):
    def test_all_actors_or_recheck_the_eight_persistent_objects(self):
        full = preview_batch.plans(list(range(103, 127)), False, 75)
        self.assertEqual(len(full), 24)
        self.assertEqual(sum(len(p["weapon_ids"]) for p in full), 1028)
        self.assertTrue(all(p["mute"] and p["no_activate"] for p in full))
        self.assertEqual(8, sum(len(p.get("object_checks", {})) for p in full))
        quick = preview_batch.plans(list(range(103, 127)), True, 75)
        self.assertEqual([p["player_meka"] for p in quick], [105, 107, 108, 111, 112, 113])
        self.assertEqual(8, sum(len(p["object_checks"]) for p in quick))
        self.assertEqual(15, sum(len(p["weapon_ids"]) for p in quick))
        for p in quick:
            self.assertNotIn(str(p["weapon_ids"][-1]), p["object_checks"])
        with self.assertRaises(ValueError):
            preview_batch.plans([105, 105], False, 75)
        with self.assertRaises(ValueError):
            preview_batch.plans([101], False, 75)
        with self.assertRaises(ValueError):
            preview_batch.plans([104], True, 75)

    def test_report_splits_persistent_releases_from_native_ready_and_timeouts(self):
        import runtime_report
        start = dict(meka=105, weapon=16, previewMode=1, tick=50, requestSeq=3, actor="0x1")
        release = dict(tick=75, requestSeq=3, actor="0x1", active=16, previewMode=1)
        chain = dict(start=start, release=release, objects=dict(objects=[[5, 330]], tick=95))
        row = dict(status="lingering", meka=105, weapon=16, chain=chain, confirmedBy="menu_exit")
        state = dict(menu_previews=[row], preview_menu_exited=True)
        self.assertEqual(list(runtime_report.preview_keys(state)), [])
        self.assertEqual(list(runtime_report.open_previews(state, None)), [])
        data, = runtime_report.persistent_previews(state)
        self.assertEqual(data["objects"], [[5, 330]])
        self.assertEqual(data["confirmed"], "menu_exit")
        row["confirmedBy"] = "next_start"
        with self.assertRaises(ValueError):
            list(runtime_report.persistent_previews(state))

    def test_rejects_an_unconfirmed_release_or_fabricated_ready(self):
        ident = dict(meka=105, weapon=16, variant=0)
        row = dict(**ident, status="released", chain={})
        for status in ("released", "passed", "lingering", "failed"):
            row["status"] = status
            with self.assertRaises(ValueError):
                preview_batch.validate_rows([row], dict(player_meka=105, weapon_ids=[16]))
