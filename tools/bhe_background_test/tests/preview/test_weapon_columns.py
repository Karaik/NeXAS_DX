"""Only a complete last-page readback can verify the DX column selectors."""
import unittest

from bhe_background_test.plans.preview import PreviewEvidence, make_preview_plan
from bhe_background_test.plans.preview_series import checked_menu


class WeaponColumnsTest(unittest.TestCase):
    def plan(self, actor=113):
        tail = [212, 211, 210] if actor else [154, 153, 112]
        return make_preview_plan(actor, tail, 85, check_columns=True)

    def test_long_lists_and_kou_script_gap(self):
        for actor, inventory in ((113, [*range(213), -1]), (0, [*range(152), 153, 154, -1])):
            plan = checked_menu(self.plan(actor))
            self.assertEqual(plan["variant"], 0 if actor else 2)
            tracker = PreviewEvidence(plan)
            for i, row in enumerate(tracker.results):
                columns = i + 1
                tracker.index, tracker.current = i, row
                total = (len(inventory) + i) // columns
                first = total - 20
                cells = inventory[first*columns:] + [None] * (total*columns - len(inventory))
                grid = dict(columns=columns, statusRows=256, usageRows=256, first=first,
                            total=total, visible=20, inventory=inventory, cells=cells)
                tracker._verify_grid(grid)
                for drift in (dict(first=first-1), dict(statusRows=153), dict(usageRows=153),
                              dict(cells=cells[:-1]), dict(cells=cells[::-1]), dict(inventory=inventory[:-1])):
                    with self.assertRaises(ValueError):
                        tracker._verify_grid(dict(grid, **drift))

    def test_wrong_column_count_actor_or_level_fails_before_launch(self):
        for actor, ids in ((0, [151, 152, 153]), (113, [152]), (107, [1, 2, 3])):
            with self.assertRaises(ValueError):
                make_preview_plan(actor, ids, check_columns=True)
        for option in (dict(variant=2), dict(check_columns=1), dict(check_columns=0)):
            with self.assertRaises(ValueError):
                checked_menu(dict(self.plan(), **option))
