"""Ordinary Survival controller contracts. Tests never start a game."""
import copy
import json
from pathlib import Path
import subprocess
import sys
import unittest

TOOLS = Path(__file__).resolve().parents[3]
sys.path.insert(0, str(TOOLS))
from bhe_background_test import controller, survival


class SurvivalTests(unittest.TestCase):
    def test_isolated_mode_and_exact_plan(self):
        plan = survival.make_plan([103, 126], 300)
        self.assertEqual(survival.checked_plan(plan), plan)
        self.assertEqual((plan['floor'], plan['mapId'], plan['enemy']), (6, 373, 103))
        for change in (dict(survival=False), dict(mute=False), dict(no_activate=False),
                       dict(floor=1), dict(mapId=9), dict(players=[1]), dict(players=[103, 103]),
                       dict(players=[]), dict(frames=True), dict(quickExit='on'), dict(replay_slot=2)):
            with self.subTest(change=change), self.assertRaises(ValueError):
                survival.checked_plan({**plan, **change})
        with self.assertRaises(ValueError):
            controller.script_for_case(Path('unopened.exe'), Path('replay.dat'), plan)

    def test_menu_selects_only_an_available_unlocked_floor_six(self):
        script = (Path(__file__).resolve().parents[2] / 'driver/battle/survival.js').read_text(encoding='utf-8')
        check = """
const assert=require('node:assert/strict');
assert.equal(survivalRow(0,1130),628);
assert.equal(survivalRow(5,1130),623);
assert.equal(survivalRow(9,1130),null);
assert.ok(survivalPageUp(1118,1118,12,370,-1));
assert.ok(!survivalPageUp(1118,900,12,370,-1));
assert.ok(!survivalPageUp(1118,1118,12,370,400));
assert.ok(!survivalPageUp(4,4,12,370,-1));
for(let page=1118;page>=0;page=Math.max(0,page-12)) {
  if(survivalPageUp(page,page,12,340,-1)) continue;
  assert.equal(623+5-page,survivalRow(page,1130));break;
}
assert.throws(()=>survivalRow(0,5));
assert.throws(()=>survivalRow(-1,6));
const enemies=[{meka:103,team:2}];
survivalScene(1,5,373,126,126,enemies);
assert.throws(()=>survivalScene(3,5,373,126,126,enemies));
assert.throws(()=>survivalScene(1,6,373,126,126,enemies));
assert.throws(()=>survivalScene(1,5,10,126,126,enemies));
assert.throws(()=>survivalScene(1,5,373,126,103,enemies));
assert.throws(()=>survivalScene(1,5,373,126,126,[{meka:18,team:2}]));
"""
        result = subprocess.run(['node', '-'], input=script + check, text=True, capture_output=True, timeout=15)
        self.assertEqual(result.returncode, 0, result.stderr)
        self.assertNotIn('.writeU32(', script)
        self.assertNotIn('.writeS32(', script)
        self.assertNotIn('.writePointer(', script)

    def test_rotation_distinguishes_generated_lineups_from_played_floors(self):
        script = (Path(__file__).resolve().parents[2] / 'driver/battle/survival.js').read_text(encoding='utf-8')
        check = """
const assert=require('node:assert/strict');
const data=new Int32Array(500);
function addr(n) {
  return {n,isNull:()=>n===0,add:k=>addr(n+k),sub:p=>({toInt32:()=>n-p.n}),
    readS32:()=>data[n/4],readPointer:()=>addr(data[n/4])};
}
function bgPointer(site) { return addr(site===0x8760A4?32:32+32*10); }
for(let i=0;i<10;i++) {
  const row=8+i*8;
  data[row]=i<5?10:373;
  data[row+5]=400+20*i;
  data[row+6]=420+20*i;
  data[100+5*i]=[65,65,65,77,77,103,103,126,126,104][i];
}
assert.deepEqual(survivalRotation(),{total:10,floors:10,maps:[10,373],
  firstSeen:{103:6,126:8,104:10},incomplete:[]});
data[8+8]=509;
data[8+8*7+6]+=1;
assert.deepEqual(survivalRotation().incomplete,[2,8]);
"""
        result = subprocess.run(['node', '-'], input=script + check, text=True, capture_output=True, timeout=15)
        self.assertEqual(result.returncode, 0, result.stderr)

    def test_published_controller_uses_survival_not_the_hell_route(self):
        exe = survival.GAME / 'BaldrSky.exe'
        if not exe.is_file():
            self.skipTest('Needs a mounted DiveX game')
        script = controller.script_for_case(exe, None, survival.make_plan([126], 180))
        self.assertIn('function survivalRow(', script)
        self.assertNotIn('function bgStageDamageObserver(', script)
        self.assertIn('survival_wave', script)
        parsed = subprocess.run(['node', '--check', '-'], input=script, text=True, capture_output=True, timeout=15)
        self.assertEqual(parsed.returncode, 0, parsed.stderr)

    def test_ordinary_input_confirmed_by_table_and_real_live_actor(self):
        plan = survival.make_plan([126], 180)
        grid = list(range(103, 127))
        events = [
            dict(type='survival_roster', actors=grid),
            dict(type='survival_selected', actor=126),
            dict(type='survival_floor', floor=6, generated=[[103, 3, 0, 0, 0]], mapId=373),
            dict(type='survival_confirm', kind=22, floor=6),
            dict(type='survival_wave', index=5),
            dict(type='survival_initial', outerMode=1, mapId=373, floor=6, player=126,
                 hpMax=2000, boosterMax=1200, plugins=[38, 42, 42, 42, 42], actors=[
                    dict(meka=126, team=1, actor='0x20'), dict(meka=103, team=2, actor='0x40')]),
            dict(type='survival_result', player=126, floor=6, mapId=373, frames=180,
                 enemy=103, enemyActor='0x40', profile=0, cpuTicks=100, starts=4),
        ]
        self.assertEqual(survival.validate(plan, events)['enemy'], 103)
        for i in range(len(events)):
            with self.assertRaises(ValueError):
                survival.validate(plan, events[:i] + events[i+1:])
        for index, field, value in [(0, 'actors', grid[:-1]), (1, 'actor', 125), (2, 'generated', [[1, 0, 0, 0, 0]]),
                                    (3, 'kind', 16), (4, 'index', 6), (5, 'plugins', [1]),
                                    (5, 'outerMode', 3), (6, 'enemyActor', '0x41'), (6, 'cpuTicks', 0),
                                    (6, 'profile', 1), (6, 'frames', 179)]:
            changed = copy.deepcopy(events)
            changed[index][field] = value
            with self.subTest(index=index, field=field), self.assertRaises(ValueError):
                survival.validate(plan, changed)


if __name__ == '__main__':
    unittest.main()
