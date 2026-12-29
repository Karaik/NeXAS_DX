"""The isolated camera menu must distinguish radio buttons, the master and the air switch."""
import json
from pathlib import Path
import subprocess
import sys
import unittest

TOOLS = Path(__file__).resolve().parents[3]
sys.path.insert(0, str(TOOLS))
from bhe_background_test import stage
from bhe_background_test.plans.camera import MASKS, make_plan, checked_plan
from bhe_background_test.reports.combat_camera import mask, expected_scale, observation


class CameraTest(unittest.TestCase):
    def test_only_one_known_battle_with_private_inputs(self):
        for mode in MASKS:
            plan = make_plan(stage.DEFAULT_SPEC, 1, 0, 180, mode)
            self.assertEqual(plan, checked_plan(plan))
            for bad in (dict(mute=False), dict(camera="unknown"), dict(frames=0), dict(no_activate=False),
                        dict(quickExit='on'), dict(upgrades=True), dict(waveTrial=True)):
                with self.assertRaises(ValueError):
                    checked_plan({**plan, **bad})
        self.assertTrue(make_plan(None, None, 126, 180, "survival")["survival"])

    def test_menu_switches_without_mutating_the_flag_bank(self):
        driver = TOOLS / "bhe_background_test/driver"
        source = (driver / "battle/camera_menu.js").read_text(encoding="utf-8")
        probe = (driver / "observers/combat_camera.js").read_text(encoding="utf-8")
        for code in (source, probe):
            for write in ('.writeU32(', '.writeS32(', '.writePointer(', '.writeByteArray('):
                self.assertNotIn(write, code)
        test = """
const assert=require('node:assert/strict');
const flags=mask=>[1,2,4,8].map(bit=>(bit&mask)?38:42);
assert.equal(cameraNext(flags(0),'wide'),311);
assert.equal(cameraNext(flags(1),'wide'),312);
assert.equal(cameraNext(flags(3),'wider'),313);
assert.equal(cameraNext(flags(5),'wide'),312);
assert.equal(cameraNext(flags(5),'combined'),314);
assert.equal(cameraNext(flags(13),'off'),313);
assert.equal(cameraNext(flags(9),'off'),311);
assert.equal(cameraNext(flags(8),'off'),314);
assert.equal(cameraNext(flags(0),'off'),null);
assert.throws(()=>cameraNext(flags(7),'off'));
assert.throws(()=>cameraNext([32,32,32,32],'off'));
assert.equal(cameraNativeTarget(-1),256);
assert.equal(cameraNativeTarget(100),320);
assert.equal(cameraNativeTarget(800),192);
"""
        run = subprocess.run(['node', '-'], input=source + probe + test, text=True, capture_output=True, timeout=10)
        self.assertEqual(0, run.returncode, run.stderr)

    def test_target_scaling_and_mutual_exclusion(self):
        for distance in (-1, 0, 300, 640, 760, 1500):
            native = expected_scale(distance, 0)
            self.assertEqual(native, expected_scale(distance, 4))
            self.assertEqual(native, expected_scale(distance, 8))
            self.assertGreater(native, expected_scale(distance, 3))
            self.assertGreater(expected_scale(distance, 3), expected_scale(distance, 5))
            self.assertGreaterEqual(expected_scale(distance, 5), 160)
        with self.assertRaises(ValueError):
            mask([38, 38, 38, 42])

    def test_reopening_must_not_repair_a_persisted_option(self):
        plan = make_plan(stage.DEFAULT_SPEC, 1, 0, 180, 'restart')
        flags = [42] * 4
        state = dict(live=flags, saved=flags, coins=200, paid=[38] * 4, earlyExit=38)
        sample = dict(type='camera_sample', tick=200, distance=-1, target=256, temporary=0,
                      outer=4, mode=6, flags=flags, height=0, axes=[256, 256, 0, 0])
        events = [dict(type='camera_open', mode='restart', before=state), dict(type='camera_close', after=state),
                  *[dict(sample, tick=200+i*8) for i in range(8)],
                  dict(type='background_stage_result', result=dict(row=100, firstCounter=181, lastCounter=361))]
        self.assertEqual(0, observation(plan, events)['mask'])
        for index, key, value in [(0, 'before', dict(state, saved=[38, 38, 42, 42])),
                                  (1, 'after', dict(state, coins=100)), (3, 'target', 160), (5, 'outer', 3)]:
            other = json.loads(json.dumps(events))
            other[index][key] = value
            with self.assertRaises(ValueError):
                observation(plan, other)
