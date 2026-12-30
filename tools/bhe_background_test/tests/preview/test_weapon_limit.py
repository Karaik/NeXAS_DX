"""Only an isolated fixture can occupy the spare 256-row capacity."""
from pathlib import Path
import json
import struct
import unittest

from bhe_background_test.limit_trial import trial_plans
from bhe_background_test.plans.training import _checked_template_plan, _template_contract
from bhe_background_test.weapon_limit import NAMES, extend
from bhe_runtime_session import PROJECT_ROOT


class LimitTrialTest(unittest.TestCase):
    def test_limit_form_is_narrower_than_general_training(self):
        menu, forms = trial_plans(PROJECT_ROOT/'target/bhe-init-runtime/empty/Save')
        self.assertEqual(len(menu["menus"]), 2)
        for request in forms["templates"]:
            self.assertTrue(_checked_template_plan(request)["capacity_probe"])
            gear = request["equipment_ids"]
            with self.assertRaises(ValueError):
                _template_contract(92, request["player_meka"], gear)
            for actor, test in ((103, gear), (True, gear), (113, gear[:-1] + [256]), (0, gear[:-1] + [151])):
                with self.assertRaises(ValueError):
                    _template_contract(92, actor, test, capacity_probe=True)

    def test_only_the_weapon_and_preload_tails_change(self):
        receipt = PROJECT_ROOT / 'target/bfe-neko-builds/latest.json'
        if not receipt.is_file():
            self.skipTest("Requires this checkout's managed Neko assets")
        base = Path(json.loads(receipt.read_bytes())['assetRoot'])
        for key, (n, _, _) in NAMES.items():
            src = (base/key).read_bytes()
            result = extend(src, key)
            before, after = [struct.unpack_from('<6I', data) for data in (src, result)]
            self.assertEqual(before[:3], after[:3])
            self.assertEqual(struct.unpack_from('<I', result, after[2])[0], 256)
            self.assertEqual(src[before[2]+4:before[3]], result[after[2]+4:before[3]])
            self.assertEqual(src[before[3]:], result[after[3]:after[3]+len(src)-before[3]])
            self.assertEqual(result.count(b'NX_PROBE_'), 256-n)
            self.assertIn(b'NX_PROBE_255\x00', result)
            with self.assertRaises(ValueError):
                extend(result, key)
            with self.assertRaises((ValueError, struct.error)):
                extend(src[:-1], key)
