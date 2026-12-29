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
            if mode == 'edge':
                plan = make_plan(stage.DEFAULT_SPEC.with_name("nightmare.json"), 113, 0, 900, mode)
            else:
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

    def test_ordinary_input_for_the_north_edge_is_specific_to_the_arena_and_pilot(self):
        spec = stage.DEFAULT_SPEC.with_name("nightmare.json")
        for slot, meka in [(1, 0), (113, 113), (117, 0)]:
            with self.assertRaises(ValueError):
                make_plan(spec, slot, meka, 900, 'edge')
        source = (TOOLS / 'bhe_background_test/driver/battle/air_trial.js').read_text(encoding='utf-8')
        self.assertEqual(2, source.count('.writeU32('))
        self.assertIn("bgGlobal(0x876f78).writeU32(edge)", source)
        self.assertIn("bgGlobal(0x876f74).writeU32(held)", source)
        test = """
const assert=require('node:assert/strict');
assert.equal(airButtons(1,800,4000),0);
assert.equal(airButtons(4,800,0),0);
assert.equal(airButtons(5,800,4000),0x801);
assert.equal(airButtons(54,245,4000),0x801);
assert.equal(airButtons(62,280,4000),0x01);
assert.equal(airButtons(71,88,4000),0);
assert.equal(airButtons(86,228,4000),0);
assert.equal(airButtons(90,86,4000),0x800);
assert.equal(airButtons(94,86,4000),0x900);
assert.equal(airButtons(246,86,4000),0x801);
assert.equal(airButtons(250,86,4000),0xc01);
for(let f=0;f<=3600;f++) assert.equal(airButtons(f,300,0),0);
"""
        run = subprocess.run(['node', '-'], input=source + test, text=True, capture_output=True, timeout=10)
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

    def test_square_culling_box_is_not_the_screen_and_only_a_real_vertical_shift_counts(self):
        from bhe_background_test.reports.camera_geometry import summarize
        sample = dict(x=400, y=320, height=660, tick=150, target=256, axes=[256, 256, 0, -500],
                      viewport=[0, -590, 800, 210], limits=[16, 1800])
        unchanged = dict(sample, height=400, viewport=[0, -84, 800, 716], tick=149)
        report = summarize([unchanged, sample])
        self.assertEqual((2, 1, 1, 1), tuple(report[k] for k in ('highSamples', 'highInside', 'adjusted', 'recovered')))
        self.assertEqual(150, report['example']['screenY'])
        self.assertEqual(-356, report['example']['uncorrectedY'])
        self.assertEqual([dict(scale=256, width=800, samples=2)], report['settled'])

    def test_short_maps_reproduce_the_two_native_returns_and_view_edges(self):
        from bhe_background_test.reports.camera_geometry import frame
        # The map is 400 units tall and the camera spans 600 units vertically.
        item = dict(x=0, y=100, height=0, tick=185, axes=[256, 256, 0, -1],
                    viewport=[0, -300, 800, 500], limits=[0, 400])
        self.assertEqual(300, frame(item)['native'])
        self.assertEqual(100, frame(dict(item, axes=[256, 256, 0, 0]))['native'])
        self.assertTrue(frame(item)['inside'])
        self.assertFalse(frame(dict(item, x=800))['inside'])

    def test_move_closeups_are_never_evidence_of_a_settled_distance(self):
        from bhe_background_test.reports.camera_geometry import summarize
        item = dict(x=320, y=300, height=158, tick=200, target=320, temporary=3,
                    axes=[320, 320, 0, 0], viewport=[0, -60, 640, 580], limits=[0, 1200])
        view = summarize([item])
        self.assertFalse(view['settled'])
        self.assertEqual(1, view['highInside'])
        self.assertEqual(1, view['highAdjusted'])
        self.assertEqual(0, view['highRecovered'])

    def test_reopening_must_not_repair_a_persisted_option(self):
        plan = make_plan(stage.DEFAULT_SPEC, 1, 0, 180, 'restart')
        flags = [42] * 4
        state = dict(live=flags, saved=flags, coins=200, paid=[38] * 4, earlyExit=38)
        sample = dict(type='camera_sample', tick=200, distance=-1, target=256, temporary=0,
                      outer=4, mode=6, flags=flags, height=0, axes=[256, 256, 0, 0],
                      x=400, y=300, viewport=[0, -100, 800, 700], limits=[0, 1800])
        events = [dict(type='camera_open', mode='restart', before=state), dict(type='camera_close', after=state),
                  *[dict(sample, tick=200+i*8) for i in range(8)],
                  dict(type='background_stage_result', result=dict(row=100, firstCounter=181, lastCounter=361))]
        self.assertEqual(0, observation(plan, events)['mask'])
        # The menu and the target are native, but the view still spans 1280.
        stuck = [dict(e, axes=[160, 160, 0, 0], viewport=[0, -340, 1280, 940])
                 if e['type'] == 'camera_sample' else e for e in events]
        with self.assertRaisesRegex(ValueError, 'settled native viewport'):
            observation(plan, stuck)
        intro = [dict(e, phase=1) if e['type'] == 'camera_sample' else e for e in events]
        with self.assertRaisesRegex(ValueError, 'live battle camera'):
            observation(plan, intro)
        for index, key, value in [(0, 'before', dict(state, saved=[38, 38, 42, 42])),
                                  (1, 'after', dict(state, coins=100)), (3, 'target', 160), (5, 'outer', 3)]:
            other = json.loads(json.dumps(events))
            other[index][key] = value
            with self.assertRaises(ValueError):
                observation(plan, other)
