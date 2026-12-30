"""The normal menu must supply its own five-event preview chain."""
import copy
import json
from pathlib import Path
import subprocess
import sys
import unittest
from unittest.mock import patch

TOOLS = Path(__file__).resolve().parents[3]
sys.path.insert(0, str(TOOLS))
from bhe_background_test import controller


class MenuPreviewTests(unittest.TestCase):
    def setUp(self):
        fixture = TOOLS.parent / 'src/test/resources/bhe-runtime-evidence-20261105/sou-menu-000-025.json'
        self.fixture = json.loads(fixture.read_bytes())

    def module(self):
        from importlib.util import find_spec
        self.assertIsNotNone(find_spec('bhe_background_test.plans.preview'), 'Sou preview evidence is not implemented')
        from bhe_background_test.plans import preview
        return preview

    def test_plan_accepts_ordered_weapons_for_each_playable_actor_without_reserving_a_replay(self):
        make = self.module().make_preview_plan
        plan = make(113, [152, 0, 2])
        self.assertEqual(plan['weapon_ids'], [152, 0, 2])
        self.assertEqual(plan['mode'], 'menu_preview')
        self.assertNotIn('replay_slot', plan)
        self.assertGreater(plan['timeout_ms'], 3 * plan['item_timeout_ms'])
        for actor in range(103, 114):
            with self.subTest(actor=actor):
                self.assertEqual(make(actor, [0])['player_meka'], actor)
        for actor, weapons in [(102, [0]), (127, [0]), (True, [0]), (113, []), (113, [0, 0]),
                               (113, [False]), (113, [2.0]), (113, [-1]), (113, [213]), (113, [256]), (0, [152]), (0, [155])]:
            with self.subTest(actor=actor, weapons=weapons), self.assertRaises(ValueError):
                make(actor, weapons)
        with self.assertRaises(ValueError):
            make(113, [0], 0)

    def test_tooru_preview_excludes_hidden_levels_and_requires_actor_ten_throughout(self):
        make = self.module().make_preview_plan
        visible = list(range(63)) + list(range(65, 87))
        self.assertEqual(make(114, visible)['weapon_ids'], visible)
        self.assertEqual(make(114, [87])['weapon_ids'], [87])
        self.assertEqual(make(103, [16, 20, 21])['weapon_ids'], [16, 20, 21])
        with self.assertRaises(ValueError):
            make(103, [22])
        for invalid in (63, 64, 88, 152):
            with self.subTest(weapon=invalid), self.assertRaises(ValueError):
                make(114, [0, invalid])
        for invalid in (9, 11, 67, 10.0, '10'):
            with self.subTest(actor=invalid), self.assertRaises(ValueError):
                make(invalid, [0])
        for changed in (None, 0, 1, 2, 3, 4):
            tracker = self.tracker([0], 114)
            tracker.consume(self.begin(tracker, 0))
            for index, event in enumerate(self.chain(0)):
                event['type'] = event['type'].replace('sou_', 'actor_')
                event['meka'] = 113 if changed == index else 114
                tracker.consume(event)
            self.assertEqual(tracker.results[0]['status'] == 'passed', changed is None)

    def test_passive_menu_observer_accepts_only_the_same_actor_set_as_the_plan(self):
        import bhe_runtime_observer as observer
        # Isolate this offline check from the PE image. Profile verification
        # stays mandatory for a real launch.
        with patch.object(observer, 'profile_for_exe', side_effect=lambda *a, **k: {}):
            for actor in (114, 115, 116, 117, 118, 119, 120, 121, 122, 103, 104, 113):
                source = observer.observer_script(Path('unopened.exe'), menu_actor=actor)
                self.assertIn(f'"menuActor": {actor}', source)
            for invalid in (9, 11, 32, 34, 38, 40, 55, 57, 64, 66, 67, 75, 78, 102, 127, 10.0, True):
                with self.subTest(actor=invalid), self.assertRaises(ValueError):
                    observer.observer_script(Path('unopened.exe'), menu_actor=invalid)

    def chain(self, weapon):
        lines = self.fixture['previews'][weapon]['nativeChainLines'].values()
        return [copy.deepcopy(self.fixture['sourceEventObjectsByLine'][str(line)]['event']['message']['payload'])
                for line in lines]

    def tracker(self, weapons, actor=113):
        preview = self.module()
        return preview.PreviewEvidence(preview.make_preview_plan(actor, weapons))

    def begin(self, tracker, weapon, index=0):
        identity = {'index': index, 'weapon': weapon, 'meka': tracker.actor}
        source = self.chain(weapon)[0]
        tracker.consume({'type': 'background_preview_begin', **identity})
        focus = {**identity, 'command': 374, 'descriptor': source['descriptor'],
                 'preview': source['preview'], 'variant': 0}
        tracker.consume({'type': 'background_preview_focus', **focus})
        return {'type': 'background_preview_selected', **focus}

    def lingering_fixture(self, track=True, exit_only=False):
        preview = self.module()
        plan = preview.make_preview_plan(105, [16] if exit_only else [16, 17], track_lingering=track)
        tracker = preview.PreviewEvidence(plan)
        key = dict(index=0, meka=105, weapon=16)
        focus = dict(**key, command=374, descriptor="0x1", preview="0x2", variant=0)
        start = dict(meka=105, weapon=16, variant=0, actor="0x3", tick=50, startSeq=7, requestSeq=3)
        for event in (dict(type="background_preview_begin", **key), dict(type="background_preview_focus", **focus),
                      dict(type="background_preview_selected", **focus),
                      dict(type="actor_menu_request", tick=49, requestSeq=3, **focus),
                      dict(type="gameplay_start", previewMode=1, **start),
                      dict(type="actor_menu_matched_start", **start)):
            tracker.consume(event)
        release = dict(type="gameplay_release_or_cancel", tick=66, requestSeq=3, meka=105, actor="0x3",
                       active=16, previewMode=1, tama=1, script=0)
        check = dict(type="background_preview_objects", **key, tick=100, actor="0x3", enemy="0x4",
                     playerActive=-1, enemyActive=-1, script=0, tama=1, objects=[[5, 330]], since=82)
        return tracker, release, check

    def test_lingering_requires_a_real_release_and_matching_persistent_object(self):
        for mutation in ({"objects": [[5, 331]]}, {"actor": "0x12"}, {"script": 1}, {"tama": 2},
                         {"playerActive": 16}, {"enemyActive": 55}, {"since": 42}, {"tick": 90}):
            tracker, release, check = self.lingering_fixture()
            self.assertIsNone(tracker.consume(check))
            tracker.consume(release)
            self.assertIsNone(tracker.consume(dict(check, **mutation)))
        tracker, release, check = self.lingering_fixture(False)
        tracker.consume(release)
        self.assertIsNone(tracker.consume(check))
        self.assertEqual(tracker.results[0]["status"], "waiting")

    def test_released_is_not_ready_and_a_new_start_or_terminal_exit_is_required(self):
        tracker, release, check = self.lingering_fixture(exit_only=True)
        tracker.consume(release)
        self.assertEqual("released", tracker.consume(check)["status"])
        self.assertNotIn("ready", tracker.results[0]["chain"])
        tracker.consume(dict(type="background_complete", previewMenuExited=True))
        self.assertEqual("lingering", tracker.results[0]["status"])
        self.assertEqual("menu_exit", tracker.results[0]["confirmedBy"])
        tracker, release, check = self.lingering_fixture()
        tracker.consume(release)
        tracker.consume(check)
        key = dict(index=1, meka=105, weapon=17)
        focus = dict(**key, command=375, descriptor="0x5", preview="0x2", variant=0)
        start = dict(meka=105, weapon=17, variant=0, actor="0x3", tick=112, startSeq=8, requestSeq=4)
        for event in (dict(type="background_preview_begin", **key), dict(type="background_preview_focus", **focus),
                      dict(type="background_preview_selected", **focus),
                      dict(type="actor_menu_request", tick=111, requestSeq=4, **focus),
                      dict(type="gameplay_start", previewMode=1, **start)):
            tracker.consume(event)
        self.assertEqual("released", tracker.results[0]["status"])
        tracker.consume(dict(type="actor_menu_matched_start", **start))
        self.assertEqual("lingering", tracker.results[0]["status"])
        self.assertEqual("next_start", tracker.results[0]["confirmedBy"])

    def test_source_complete_chain_requires_confirmed_real_focus_and_independent_start_seq(self):
        tracker = self.tracker([14, 0])
        tracker.consume({'type': 'gameplay_observer_error', 'invalidatedRequestSeq': None})
        selected = self.begin(tracker, 14)
        chain = self.chain(14)
        self.assertNotEqual(chain[0]['requestSeq'], chain[1]['startSeq'])
        for event in chain:
            self.assertIsNone(tracker.consume(event))
        self.assertEqual(tracker.consume(selected)['status'], 'passed')
        self.assertEqual(len(tracker.results[0]['chain']), 5)
        self.assertEqual(tracker.results[1]['status'], 'pending')
        for event in chain:
            self.assertIsNone(tracker.consume(event))
        selected = self.begin(tracker, 0, 1)
        tracker.consume(selected)
        stale = self.chain(0)
        for event in stale:
            self.assertIsNone(tracker.consume(event), 'prior sequence cannot close a second item')
        self.assertEqual(tracker.consume({'type': 'background_preview_missed', 'index': 1,
                                         'weapon': 0, 'meka': 113, 'reason': 'item timeout'})['status'], 'failed')

    def test_foreign_actor_descriptor_variant_missing_start_and_unclean_ready_do_not_pass(self):
        mutations = [(0, 'descriptor', '0xdead'), (0, 'variant', 1), (0, 'meka', 105), (1, 'meka', 107),
                     (1, 'previewMode', 0), (2, 'startSeq', 999), (2, 'meka', 105),
                     (3, 'enemy', '0xdead'), (3, 'meka', 105),
                     (4, 'active', 1), (4, 'script', 1), (4, 'tick', 0)]
        for entry, key, value in mutations:
            with self.subTest(entry=entry, key=key):
                tracker = self.tracker([0])
                tracker.consume(self.begin(tracker, 0))
                chain = self.chain(0)
                chain[entry][key] = value
                for event in chain:
                    tracker.consume(event)
                self.assertNotEqual(tracker.results[0]['status'], 'passed')

    def test_same_weapon_number_cannot_join_two_mekas_or_a_legacy_sou_request(self):
        # Both characters have weapon zero. Pointers, ticks, request and START
        # sequences deliberately coincide, leaving only actor identity to check.
        fixture = self.chain(0)
        expected = [('actor_' + e['type'][4:]) if e['type'].startswith('sou_') else e['type'] for e in fixture]
        for changed_stage in (None, 0, 1, 2, 3, 4, 'missing', 'sou', 'unscoped'):
            with self.subTest(changed_stage=changed_stage):
                tracker = self.tracker([0], actor=105)
                tracker.consume(self.begin(tracker, 0))
                chain = [dict(e, type=kind, meka=105) for e, kind in zip(fixture, expected)]
                if isinstance(changed_stage, int):
                    chain[changed_stage]['meka'] = 104
                elif changed_stage == 'missing':
                    del chain[0]['meka']
                elif changed_stage == 'sou':
                    chain[0] = fixture[0]
                elif changed_stage == 'unscoped':
                    chain[0]['type'] = 'menu_request'
                    del chain[0]['meka']
                for event in chain:
                    tracker.consume(event)
                self.assertEqual(tracker.results[0]['status'] == 'passed', changed_stage is None)
                if changed_stage is None:
                    self.assertTrue(all(e['meka'] == 105 for e in tracker.results[0]['chain'].values()))

    def test_closed_gap_or_supersession_cannot_be_repaired_by_late_ready(self):
        for kind in ('sou_menu_superseded', 'gameplay_observer_error'):
            tracker = self.tracker([1, 2])
            tracker.consume(self.begin(tracker, 1))
            chain = self.chain(1)
            for event in chain[:3]:
                tracker.consume(event)
            request = chain[0]['requestSeq']
            ack = tracker.consume({'type': kind, 'requestSeq': request, 'invalidatedRequestSeq': request})
            self.assertEqual(ack['status'], 'failed')
            for event in chain[3:]:
                self.assertIsNone(tracker.consume(event))
            tracker.consume(self.begin(tracker, 2, 1))
            for event in self.chain(2):
                ack = tracker.consume(event)
            self.assertEqual(ack['status'], 'passed')
            self.assertIn(kind, tracker.results[0]['reason'])

    def test_native_fault_interrupts_active_item_and_preserves_unvisited_ids(self):
        tracker = self.tracker([0, 2])
        tracker.consume(self.begin(tracker, 0))
        tracker.consume(self.chain(0)[0])
        with self.assertRaisesRegex(ValueError, 'access-violation'):
            tracker.consume({'type': 'exception', 'exceptionType': 'access-violation'})
        self.assertEqual([row['status'] for row in tracker.results], ['failed', 'pending'])
        self.assertIn('request', tracker.results[0]['chain'])

    def test_interruption_and_completion_markers_are_checked_separately(self):
        tracker = self.tracker([0, 2])
        tracker.consume(self.begin(tracker, 0))
        for event in self.chain(0):
            tracker.consume(event)
        tracker.consume(self.begin(tracker, 2, 1))
        self.assertTrue(hasattr(tracker, 'interrupt'), 'An interrupted item must record its stop reason')
        tracker.interrupt('STOP_file')
        self.assertEqual([row['status'] for row in tracker.results], ['passed', 'interrupted'])
        self.assertEqual(tracker.results[1]['reason'], 'STOP_file')
        with self.assertRaisesRegex(ValueError, 'menu exit'):
            tracker.consume({'type': 'background_complete'})

    def test_boot_stall_stops_before_selecting_a_weapon(self):
        for report in (False, True):
            with self.subTest(report=report):
                tracker = self.tracker([0, 2])
                tracker.check_deadline(10)
                if report:
                    status = dict(type="background_status", stage="boot", foregroundSamples=103)
                    with patch("bhe_background_test.plans.preview.monotonic", return_value=10):
                        tracker.consume(status)
                    with patch("bhe_background_test.plans.preview.monotonic", return_value=22):
                        tracker.consume(status)  # Duplicate counter cannot keep a frozen boot alive.
                tracker.check_deadline(24)
                with self.assertRaisesRegex(TimeoutError, "startup"):
                    tracker.check_deadline(25)
                self.assertEqual([r["status"] for r in tracker.results], ["pending", "pending"])

    def test_advancing_reports_do_not_shorten_active_weapon_observation(self):
        tracker = self.tracker([0])
        tracker.check_deadline(0)
        for t in (1, 10, 20, 30):
            with patch("bhe_background_test.plans.preview.monotonic", return_value=t):
                tracker.consume(dict(type="background_status", stage="boot", foregroundSamples=t))
            tracker.check_deadline(t + 2)
        with patch("bhe_background_test.plans.preview.monotonic", return_value=34):
            tracker.consume(self.begin(tracker, 0))
        tracker.check_deadline(75)

    def test_unresponsive_menu_stops_this_case_while_preserving_each_item_status(self):
        tracker = self.tracker([0, 2])
        self.assertTrue(hasattr(tracker, 'check_deadline'), 'A stalled game must not consume the entire batch budget')
        with patch('bhe_background_test.plans.preview.monotonic', return_value=5):
            tracker.consume(self.begin(tracker, 0))
        tracker.check_deadline(244)
        with self.assertRaisesRegex(TimeoutError, 'unresponsive'):
            tracker.check_deadline(256)
        self.assertEqual([row['status'] for row in tracker.results], ['interrupted', 'pending'])

    def test_cli_exposes_preview_without_a_replay_and_selects_native_route(self):
        cli = TOOLS / 'bhe_background_test/run.py'
        result = subprocess.run([sys.executable, '-B', str(cli), 'prepare-preview', '--help'],
                                capture_output=True, text=True)
        self.assertEqual(result.returncode, 0, result.stderr)
        self.assertIn('--weapons', result.stdout)
        self.assertNotIn('--replay', result.stdout)
        plan = self.module().make_preview_plan(113, [0, 2])
        with self.assertRaisesRegex(ValueError, 'Unexpected preview plan'):
            controller.script_for_case(TOOLS / 'unopened.exe', None, {**plan, 'variant': 1})

    def test_scroll_reports_the_native_filtered_list_with_order_and_empty_rows_intact(self):
        source = TOOLS / 'bhe_background_test/driver/core/native.js'
        script = r'''
const assert=require('node:assert/strict'),vm=require('node:vm'),fs=require('node:fs');
const source=fs.readFileSync(process.argv[1],'utf8');
const events=[],orders=[],index=[3,0,-1,2,1,1,99],ids=[0,65,66,87];
const vector=(rows,stride)=>({add:n=>({readS32:()=>rows[n/stride]}),isNull:()=>false});
const begin=vector(index,4),records=vector(ids,96);
const end=length=>({sub:()=>({toInt32:()=>length})});
const list={isNull:()=>false,add:n=>({readPointer:()=>n===0x488?begin:end(index.length*4)})};
const ctx={bgCurrentTemplate:{player_meka:114},bgPointer:a=>a===0xBE84E4?list:a===0x875FA0?records:end(ids.length*96),
  bgU32:a=>a===0x877454?1:0,bgTemplateOpen:(_,commands)=>orders.push(Array.from(commands)),
  bgEmit:(kind,row)=>events.push({kind,...row})};
vm.createContext(ctx);
vm.runInContext(source.slice(source.indexOf('function bgTemplateScrollWeapon'),source.indexOf('function bgTemplateRequireLoadout')),ctx);
ctx.bgTemplateScrollWeapon(null,87,'preview_page');
assert.deepEqual(orders,[[1,75]]);
assert.equal(events.length,1);
assert.equal(events[0].kind,'background_menu_inventory');
assert.equal(events[0].meka,114);
assert.deepEqual(Array.from(events[0].weapons),[87,0,null,66,65,65,null]);
assert.equal(ctx.bgTemplateScrollWeapon(null,63,'preview_page'),false);
assert.equal(ctx.bgTemplateScrollWeapon(null,64,'preview_page'),false);
assert.throws(()=>ctx.bgTemplateScrollWeapon(null,63),/absent/);
'''
        result = subprocess.run(['node', '-e', script, str(source)], capture_output=True, text=True)
        self.assertEqual(result.returncode, 0, result.stderr[-2500:])

    def test_menu_holds_each_visible_weapon_until_host_ack_and_cancels_at_end(self):
        source = TOOLS / 'bhe_background_test/driver/preview/preview.js'
        self.assertTrue(source.is_file(), 'Normal preview UI is missing')
        script = r'''
const assert=require('node:assert/strict'),vm=require('node:vm'),fs=require('node:fs');
const commands=[],events=[];let selected=-1,reply,weapon=0,now=100,pageNeeded=true,menuOpen=true,lastCheck;
const desc={isNull:()=>false,toString:()=>'0x1010',readS32:()=>weapon,add:()=>({readS32:()=>0})};
const button={add:n=>n===0x3C0?{readS32:()=>weapon}:{readPointer:()=>desc}};
const menu={isNull:()=>!menuOpen,toString:()=>'0x3030',add:()=>({readS32:()=>-1})};
const ctx={backgroundPlan:{player_meka:113,weapon_ids:[0,2],variant:0,item_timeout_ms:10000},
  bgStats:{stage:'template_equipment_menu'},bgU32:a=>a===0x86CD54?113:a===0x879A10?64:1,bgU8:()=>1,
  bgGlobal:()=>({readU64:()=>32n}),
  bgPointer:a=>({isNull:()=>a!==0x86CE14,toString:()=>'0x2020'}),bgTemplateCommandId:-1,
  bgTemplateEquipmentMenu:()=>menu,bgTemplateSelected:(_,cmd)=>selected===cmd,
  bgTemplateEquipment:()=>[...Array(9).fill(-1),0,1,2,-1,-1],
  bgTemplateFindButton:(_a,_b,check)=>!pageNeeded&&check(button)?374+weapon:null,
  bgTemplateButton:()=>button,bgButtonAvailable:()=>true,bgTemplateScrollFrom:0,
  bgTemplateScrollWeapon:(_,id,stage)=>{pageNeeded=false;ctx.bgStats.stage=stage;return true;},
  bgTemplateFocus:(_,cmd,stage)=>{commands.push(cmd);selected=cmd;ctx.bgStats.stage=stage;},
  bgTemplatePulse:(mask,check,stage)=>{assert.ok(check());lastCheck=check;commands.push(mask);ctx.bgStats.stage=stage;},
  bgEmit:(type,data)=>events.push({type,...data}),recv:(_,cb)=>{reply=cb;},bgFail:m=>{throw Error(m);}};
vm.createContext(ctx);vm.runInContext(fs.readFileSync(process.argv[1],'utf8'),ctx);
const sys={add:()=>({readPointer:()=>({isNull:()=>selected<0,add:()=>({readS32:()=>selected})})})};
function step(){ctx.bgPreviewTick(sys,++now);}
for(let i=0;i<10;i++)step();
assert.deepEqual(commands,[374]);assert.equal(events.filter(e=>e.type==='background_preview_selected').length,1);
ctx.bgTemplateEquipment=()=>[...Array(9).fill(-1),2,1,0,-1,-1];
reply({payload:{index:0,weapon:0,status:'passed'}});weapon=2;
for(let i=0;i<10;i++)step();
assert.deepEqual(commands,[374,376]);
const gear=events.filter(e=>e.type==='background_menu_loadout');
assert.equal(gear.length,1);assert.equal(gear[0].meka,113);
assert.deepEqual(gear[0].equipment,[...Array(9).fill(-1),0,1,2,-1,-1]);
now+=11000;step();step();
assert.equal(events.filter(e=>e.type==='background_preview_missed').length,1);
reply({payload:{index:1,weapon:2,status:'failed'}});
for(let i=0;i<4&&commands.length===2;i++)step();
assert.deepEqual(commands,[374,376,0x200]);
const checks=events.filter(e=>e.type==='background_menu_loadout_check');
assert.deepEqual(checks.map(e=>[e.index,e.weapon,e.meka,e.status]),[[0,0,113,'passed'],[1,2,113,'failed']]);
assert.deepEqual(checks[0].equipment,[...Array(9).fill(-1),2,1,0,-1,-1]);
assert.ok(ctx.bgStats.stage.startsWith('preview_'),'keep managing the still-open equipment menu after first B');
for(let i=0;i<20;i++)step();
assert.deepEqual(commands,[374,376,0x200],'no repeated B every frame');
now+=1000;step();
assert.deepEqual(commands,[374,376,0x200,0x200],'case76 lost first B and stayed on UI64/menu32');
assert.deepEqual(events.filter(e=>e.type==='background_preview_exit_input').map(e=>e.selectedCommand),[376,376]);
menuOpen=false;assert.equal(lastCheck(),false,'a queued second B may never act on another scene');
step();assert.equal(ctx.bgStats.stage,'template_equipment_exit');
'''
        result = subprocess.run(['node', '-e', script, str(source)], capture_output=True, text=True)
        self.assertEqual(result.returncode, 0, result.stderr[-2500:])


if __name__ == '__main__':
    unittest.main()
