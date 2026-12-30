"""Offline series transitions, including native callbacks simulated in Node."""
import copy
import io
import json
from pathlib import Path
import struct
import subprocess
import sys
import unittest
from unittest.mock import patch

TOOLS = Path(__file__).resolve().parents[3]
sys.path.insert(0, str(TOOLS))
import bhe_runtime_observer as observer
from bhe_background_test import BFE_VOICE_GROUPS, controller, preview_batch
from bhe_background_test.plans.preview import make_preview_plan
from bhe_background_test.plans.preview_series import SeriesEvidence, make_series_plan
from test_bhe_runtime_observer import NODE_MODEL


def menu_events(index, meka, weapon=0, persistent=False):
    """Deliberately reuse pointers, weapon numbers and ticks across menus."""
    scope = dict(menuIndex=index, meka=meka)
    target = dict(**scope, index=0, weapon=weapon)
    focus = dict(**target, command=374, descriptor='0x1', preview='0x2', variant=0)
    native = dict(**scope, requestSeq=index + 1, actor='0x3')
    start = dict(**native, weapon=weapon, variant=0, startSeq=index + 1, tick=20)
    ready = dict(**native, tick=40, enemy='0x4', enemyActive=-1, tama=0, script=0)
    prefix = 'sou_' if meka == 113 else 'actor_'
    events = [
        dict(type='background_preview_begin', **target),
        dict(type='background_preview_focus', **focus),
        dict(type='background_preview_selected', **focus),
        dict(type=prefix + 'menu_request', **focus, tick=10, requestSeq=index + 1),
        dict(type='gameplay_start', **start, previewMode=1),
        dict(type=prefix + 'menu_matched_start', **start),
    ]
    if persistent:
        events += [
            dict(type='gameplay_release_or_cancel', **native, active=weapon, tick=30, previewMode=1),
            dict(type='background_preview_objects', **target, tick=60, since=41, actor='0x3', enemy='0x4',
                 playerActive=-1, enemyActive=-1, script=0, tama=1, objects=[[5, 330]]),
        ]
    else:
        events += [
            dict(type=prefix + 'ready_candidate', **ready, requestedWeapon=weapon, actualWeapon=weapon, playerActive=-1),
            dict(type=prefix + 'menu_ready', **ready, weapon=weapon, variant=0, startSeq=index + 1, active=-1),
        ]
    return events + [
        dict(type='background_preview_exit_input', **scope, menu='0x5', attempt=1),
        dict(type='background_ui_input', **scope, stage='preview_leaving', edge=512, held=512),
        dict(type='background_preview_menu_exit', **scope, menu='0x5', attempts=1, items=1, trainingReady=True,
             previewMode=0, uiState=1),
    ]


class SeriesTests(unittest.TestCase):
    def setUp(self):
        self.plan = make_series_plan(preview_batch.plans([115, 116], False, 75, limit=1))
        self.events = menu_events(0, 115) + menu_events(1, 116)
        exits = [{k: v for k, v in e.items() if k != 'type'} for e in self.events
                 if e['type'] == 'background_preview_menu_exit']
        self.events.append(dict(type='background_complete', previewMenuExited=True, menuExits=exits))

    def records(self, state, events):
        limits = dict(jobVerified=True, belowNormal=True, exitOnJobClose=True, cpuPercentLimit=4,
                      desktopSamples=8, desktopAlarm=None)
        state['resource_budget'] = dict(limits, desktopSamples=80, firstReportSeconds=2, maxReportGapSeconds=1.1)
        return [dict(event='created_suspended', process=state['process']),
                dict(event='preview_limits_verified', limits=limits),
                dict(event='resumed', process=state['process']),
                *(dict(event='frida_message', message=dict(type='send', payload=e)) for e in events),
                dict(event='preview_limits_final', limits=state['resource_budget'])]

    def run_node(self, script):
        result = subprocess.run(['node', '-'], input=script, capture_output=True, text=True, timeout=15)
        self.assertEqual(result.returncode, 0, result.stderr[-2500:])

    def test_subsets_are_per_actor_and_do_not_reintroduce_hidden_weapons(self):
        jobs = preview_batch.plans(range(115, 127), False, 75)
        self.assertEqual(sum(len(m['weapon_ids']) for m in jobs), 549)
        subset = preview_batch.plans(range(115, 127), False, 75, skip_first=1)
        self.assertEqual([m['weapon_ids'][1:] for m in jobs], [m['weapon_ids'] for m in subset])
        self.assertEqual([65, 66], preview_batch.plans([114], False, 75, skip_first=63, limit=2)[0]['weapon_ids'])
        sample = preview_batch.plans([108], False, 75, weapons=[12, 17, 18], skip_first=1)[0]
        self.assertEqual(sample['object_checks'], {'17': [5, 496]})
        for bad in (dict(limit=0), dict(skip_first=-1), dict(weapons=[0, 0]), dict(weapons=[63])):
            with self.subTest(bad=bad), self.assertRaises(ValueError):
                preview_batch.plans([114], False, 75, **bad)

    def test_inclusive_resume_preserves_the_next_actors_and_validates_actual_slots(self):
        jobs = preview_batch.plans(list(range(103, 127)), False, 75)
        tail = preview_batch.from_slot(jobs, 123, 75)
        self.assertEqual(tail[0]['weapon_ids'], list(range(75, 86)))
        self.assertEqual(tail[1:], jobs[-3:])
        self.assertEqual(len(SeriesEvidence(make_series_plan(tail)).results), 269)
        self.assertEqual(preview_batch.from_slot(jobs, 126, 85)[0]['weapon_ids'], [85])
        self.assertEqual(preview_batch.from_slot(jobs, 105, 16)[0]['object_checks'], {'16': [5, 330]})
        for actor, weapon in ((114, 63), (114, 64), (123, -1), (127, 0), (115, True)):
            with self.assertRaises(ValueError):
                preview_batch.from_slot(jobs, actor, weapon)
        self.assertEqual(jobs[-4]['weapon_ids'][0], 0)

    def test_plans_are_strict_before_any_game_reads(self):
        menu = self.plan['menus'][0]
        for menus in ([], [menu, menu], [dict(menu, mute=1)], [dict(menu, weapon_ids=[False])],
                      [dict(menu, item_timeout_ms=99)], [dict(menu, object_checks={'0': [0, 0]})]):
            with self.subTest(menus=menus), self.assertRaises(ValueError):
                make_series_plan(menus)
        for bad in (dict(self.plan, mute=1), dict(self.plan, player_meka=115), dict(self.plan, timeout_ms=1)):
            with self.assertRaises(ValueError):
                controller.script_for_case(Path('unopened.exe'), None, bad)
        with patch.object(observer, 'profile_for_exe', return_value={}):
            for actors in ((), (115, 115), (115, 127), (115, True), [115, 116]):
                with self.assertRaises(ValueError):
                    observer.observer_script(Path('unopened.exe'), menu_actor=actors)

    def test_skip_tested_rechecks_prior_case_and_requires_identical_game_and_seed(self):
        tracker = SeriesEvidence(self.plan)
        for event in self.events:
            tracker.consume(event)
        files = {'BaldrSky.exe': {'sha256': 'exe'}, '05ModBfe.pac': {'sha256': 'patch'}}
        manifest = dict(game_files=files, save_seed_files={'Config.dat': {'sha256': 'seed'}})
        state = dict(process={'pid': 15}, menu_previews=tracker.results, game_files=files, game_files_after=files,
                     manifest_sha256='manifest', input_copy_cleanup={'removed': list(files)}, preview_menu_exited=True,
                     status='exited', exit_code=0, background_complete=True, owned_process_exit_confirmed=True,
                     guard_cleanup_complete=True, cleanup_pending=False, guard_violations=[], external_write_count=0,
                     original_save_check={'unchanged': True}, original_base_check={'unchanged': True},
                     source_files_check={'exe': True}, background=dict(self.events[-1], foregroundSamples=100,
                                                                     ownForegroundSamples=0, mutedPlays=1, plays=1))
        records = self.records(state, self.events[:-1] + [state['background']])
        case = TOOLS.parent / 'target' / 'bhe-tmp' / 'mock-preview-series'
        data = {'manifest.json': manifest, 'state.json': state, 'background-plan.json': self.plan}
        jobs = preview_batch.plans(range(115, 127), False, 75)
        with patch.object(preview_batch.session, 'case_path', return_value=case), \
                patch.object(preview_batch.session, 'file_record', return_value={'sha256': 'manifest'}), \
                patch.object(preview_batch, 'read', side_effect=lambda path: data[path.name]), \
                patch.object(preview_batch.session, 'check_no_links') as checked:
            checked.return_value.open.return_value = io.StringIO(''.join(json.dumps(r) + '\n' for r in records))
            remaining, prior, skipped = preview_batch.skip_verified(jobs, 'smoke')
            self.assertEqual(skipped, 2)
            self.assertEqual(sum(len(m['weapon_ids']) for m in remaining), 547)
            self.assertEqual([m['weapon_ids'][0] for m in remaining], [1, 1] + [0] * 10)
            preview_batch.require_same_inputs(case, prior)
            for field in ('game_files', 'save_seed_files'):
                with self.assertRaisesRegex(ValueError, field):
                    preview_batch.require_same_inputs(case, dict(prior, **{field: {'changed': 1}}))
            for field in ('guard_cleanup_complete', 'preview_menu_exited', 'background_complete'):
                data['state.json'] = dict(state, **{field: False})
                with self.assertRaisesRegex(ValueError, 'runtime or source'):
                    preview_batch.skip_verified(jobs, 'smoke')
            for field in ('ownForegroundSamples', 'mutedPlays'):
                data['state.json'] = dict(state, background=dict(state['background'], **{field: 2}))
                with self.assertRaisesRegex(ValueError, 'runtime or source'):
                    preview_batch.skip_verified(jobs, 'smoke')

    def test_all_participants_supply_hooks_and_the_complete_script_parses(self):
        plan = make_series_plan(preview_batch.plans(range(103, 127), False, 75))
        self.assertEqual(1088, len(SeriesEvidence(plan).results))
        from bhe_runtime_observer import WEAPON_BANK_EXES
        image = bytearray(0x400400)
        struct.pack_into('<I', image, 0x3C, 0x80)
        struct.pack_into('<H', image, 0x86, 1)
        struct.pack_into('<IIII', image, 0x98 + 8, 0x400000, 0, 0x400000, 0x400)
        with patch.object(controller, 'profile_for_exe', return_value={'exeSha256': next(iter(WEAPON_BANK_EXES))}), \
                patch.object(Path, 'read_bytes', return_value=image):
            source = controller.script_for_case(Path('unopened.exe'), None, plan)
        config = json.loads(source.split('const backgroundPlan=', 1)[1].split(';\n', 1)[0])
        self.assertEqual(config['bfe_voice_groups'], {str(k): v for k, v in BFE_VOICE_GROUPS.items()})
        self.assertEqual(config['initializer_arms'], {str(k): v for k, v in controller.INITIALIZER_ARMS.items() if k != 0})
        self.run_node('new Function(' + json.dumps(source) + ');')

    def test_one_ack_per_item_and_completion_only_after_the_last_verified_exit(self):
        tracker = SeriesEvidence(self.plan)
        replies = []
        for event in self.events[:-1]:
            ack = tracker.consume(event)
            if ack is not None:
                replies.append(ack)
            self.assertFalse(tracker.menu_exited)
        self.assertEqual(replies, [dict(index=0, weapon=0, meka=actor, menuIndex=i, status='passed')
                                   for i, actor in enumerate([115, 116])])
        tracker.consume(self.events[-1])
        self.assertTrue(tracker.menu_exited)
        self.assertEqual([r['menuIndex'] for r in tracker.results], [0, 1])
        with self.assertRaises(ValueError):
            tracker.consume(self.events[-1])

    def test_no_shortcuts_through_foreign_evidence_missed_fatal_or_missing_transitions(self):
        for i in range(len(self.events) - 1):
            with self.subTest(missing=i), self.assertRaises(ValueError):
                tracker = SeriesEvidence(self.plan)
                for event in self.events[:i] + self.events[i + 1:]:
                    tracker.consume(event)
        for change in (dict(menuIndex=0), dict(meka=115)):
            for i in range(11, 22):
                with self.subTest(i=i, change=change), self.assertRaises(ValueError):
                    tracker = SeriesEvidence(self.plan)
                    for j, event in enumerate(self.events):
                        tracker.consume(dict(event, **change) if i == j else event)
        for event in (dict(type='background_preview_missed', menuIndex=0, meka=115, weapon=0, index=0, reason='miss'),
                      dict(type='gameplay_observer_error'), dict(type='exception', exceptionType='access-violation')):
            tracker = SeriesEvidence(self.plan)
            tracker.consume(self.events[0])
            with self.assertRaises(ValueError):
                tracker.consume(event)
            self.assertEqual(tracker.results[-1]['status'], 'pending')

    def test_terminal_object_requires_its_own_exit_and_later_menu_has_its_own_deadline(self):
        plan = make_series_plan([make_preview_plan(105, [16], track_lingering=True), make_preview_plan(113, [0])])
        tracker = SeriesEvidence(plan)
        events = menu_events(0, 105, 16, persistent=True)
        for event in events[:-1]:
            tracker.consume(event)
        self.assertEqual(tracker.results[0]['status'], 'released')
        tracker.consume(events[-1])
        self.assertEqual(tracker.results[0]['confirmedBy'], 'menu_exit')
        tracker.check_deadline(10)
        with self.assertRaises(TimeoutError):
            tracker.check_deadline(26)
        for event in menu_events(1, 113):
            tracker.consume(event)
        self.assertEqual([row['status'] for row in tracker.results], ['lingering', 'passed'])
        with self.assertRaises(TimeoutError):
            tracker.check_deadline(float('inf'))

    def test_report_replays_raw_events_and_rejects_replaced_results_or_missing_input(self):
        tracker = SeriesEvidence(self.plan)
        for event in self.events:
            tracker.consume(event)
        state = dict(process={'pid': 15}, background=self.events[-1], menu_previews=tracker.results)
        records = self.records(state, self.events)

        def verify(rows, summary):
            stream = io.StringIO(''.join(json.dumps(row) + '\n' for row in rows))
            with patch.object(preview_batch.session, 'check_no_links') as checked:
                checked.return_value.open.return_value = stream
                return preview_batch.validate_case(Path('unopened'), summary, self.plan)

        self.assertEqual(verify(records, state), (2, []))
        for rows in (records[1:], records[:12] + records[13:], records[:-1], records[:1] + records,
                     records[:1] + records[2:], [records[0], records[2], records[1], *records[3:]]):
            with self.assertRaises(ValueError):
                verify(rows, state)
        for field, value in [('desktopAlarm', 'stalled'), ('cpuPercentLimit', 50), ('belowNormal', False),
                             ('exitOnJobClose', False), ('jobVerified', False), ('maxReportGapSeconds', 7)]:
            altered = copy.deepcopy(state)
            altered['resource_budget'][field] = value
            modified = records[:-1] + [dict(records[-1], limits=altered['resource_budget'])]
            with self.assertRaises(ValueError):
                verify(modified, altered)
        altered = copy.deepcopy(state)
        altered['menu_previews'][1]['chain']['ready']['tama'] = 1
        with self.assertRaises(ValueError):
            verify(records, altered)

    def test_native_observer_rejects_skip_and_forgets_the_previous_request(self):
        hooks = dict(request=0x1FE030, start=0x220A6C, ready=0x1FF58F, release=0x21CC30)
        profile = dict(hooks=[dict(name=k, rva=v, expected='90') for k, v in hooks.items()])
        with patch.object(observer, 'profile_for_exe', return_value=profile):
            source = observer.observer_script(Path('unopened.exe'), menu_actor=(113, 115, 116))
        self.run_node('const PROFILE=' + json.dumps(profile) + ';\n' + NODE_MODEL +
                      '\nconst SOURCE=' + json.dumps(source) + r''';
vm.runInNewContext(SOURCE, runtime);
request(); start();
assert.throws(()=>runtime.__nexasAdvancePreview(2,116));
assert.throws(()=>runtime.__nexasAdvancePreview(1,116));
runtime.__nexasAdvancePreview(1,115);
ready();
assert.equal(ofType('sou_menu_ready').length,0);
global(0x46CD54,115); put(unit+0x2C,115);
ready(); assert.equal(ofType('actor_menu_ready').length,0);
request(); start(); ready();
assert.equal(ofType('actor_menu_ready')[0].menuIndex,1);
runtime.__nexasAdvancePreview(2,116);
request(); start(); ready();
assert.equal(ofType('actor_menu_request').length,1);
global(0x46CD54,116); put(unit+0x2C,116);
request(); start(); ready();
assert.deepEqual(ofType('actor_menu_ready').map(e=>[e.menuIndex,e.meka,e.requestSeq]),[[1,115,2],[2,116,3]]);
''')

    def test_controller_reopens_actor_selection_only_after_ordinary_b_and_training(self):
        source = (Path(__file__).resolve().parents[2] / 'driver/preview/preview.js').read_text(encoding='utf-8')
        native = (Path(__file__).resolve().parents[2] / 'driver/core/native.js').read_text(encoding='utf-8')
        source += native[native.index('function bgTemplatePulse'):native.index('// 7AAB80 calls')]
        source += native[native.index('function bgTemplateTick'):native.index("bgListeners.push(Interceptor.attach(bgAddr('practice')")]
        self.run_node('const plan=' + json.dumps(self.plan) + '; const source=' + json.dumps(source) + r''';
const assert=require('node:assert/strict'), vm=require('node:vm');
const entries=[], commands=[], events=[], quits=[], moves=[];
let selected=-1, frame=0, meka=0, actorMenu=false, equipment=false, queued=0, applied=0, reply;
const button={add:n=>n===0x3C0?{readS32:()=>0}:{readPointer:()=>descriptor}};
const descriptor={isNull:()=>false,toString:()=>'0x1',readS32:()=>0,add:()=>({readS32:()=>0})};
const menu={isNull:()=>!equipment,toString:()=>'0x5',add:()=>({readS32:()=>-1})};
const sys={add:()=>({readPointer:()=>({isNull:()=>selected<0,add:()=>({readS32:()=>selected})})})};
const ctx={backgroundPlan:plan,bgCurrentTemplate:plan.menus[0],bgStats:{stage:'training'},
  bgPreviewMode:true,bgUsesTemplateUi:true,bgTemplateDecisionFrame:-1,bgTemplateCommandId:-1,
  bgTemplateInputCheck:null,bgTemplateScrollFrom:-1,bgTemplateScrollWeapon:()=>{},
  bgTemplateTrainingReady:()=>!equipment&&!actorMenu,bgButtonAvailable:()=>true,
  bgFrameCount:{readU32:()=>frame},bgNativeRunning:{readU32:()=>0},
  bgTaskSlot:{readPointer:()=>({isNull:()=>true})},bgInputSlot:{readU32:()=>queued,writeU32:v=>queued=v},
  bgPointer:n=>({isNull:()=>n!==0x86CE14,toString:()=>'0x2'}),ptr:v=>v,
  bgU32:n=>n===0x86CD54?meka:n===0x879A10?(equipment?64:1):0,bgU8:()=>equipment?1:0,
  bgGlobal:n=>({readU64:()=>32n,writeU32:v=>{if(n===0x876F78)applied=v;}}),
  bgTemplateEquipmentMenu:()=>menu,bgTemplateActorMenu:()=>({isNull:()=>!actorMenu}),
  bgTemplateEquipment:()=>Array(14).fill(-1),bgTemplateButton:()=>button,
  bgTemplateSelected:(_,command)=>selected===command,
  bgTemplateFindButton:(lo,hi,check)=>lo===697?700:check(button)?374:null,
  bgTemplateOpen:(_,ids,stage)=>{commands.push(ids[0]);selected=-1;ctx.bgStats.stage=stage;
    if(ids[0]===10){assert.equal(equipment,false);actorMenu=true;}else equipment=true;},
  bgTemplateFocus:(_,command,stage)=>{selected=command;ctx.bgTemplateCommandId=command;ctx.bgStats.stage=stage;},
  bgQueueNative:(kind,_,mask)=>{assert.equal(kind,'input');queued=mask;},
  bgEmit:(type,data)=>events.push({type,...data}),recv:(_,cb)=>reply=cb,bgQuit:code=>quits.push(code),
  bgFail:reason=>{throw Error(reason);},__nexasAdvancePreview:(i,id)=>moves.push([i,id])};
vm.createContext(ctx);vm.runInContext(source,ctx);
while(frame++<60&&!quits.length) {
  ctx.bgTemplateTick(sys,frame);ctx.bgTemplateApplyInput();
  if(applied===0x100){actorMenu=false;meka=ctx.bgCurrentTemplate.player_meka;entries.push(meka);}
  if(applied===0x200){assert.equal(equipment,true);equipment=false;}
  if(ctx.bgStats.stage==='preview_wait'&&reply){
    const ack={status:'passed',weapon:0,index:0,menuIndex:entries.length-1,meka};
    assert.throws(()=>reply({payload:{...ack,menuIndex:9}}),/unexpected/);
    reply({payload:ack});reply=null;
  }
}
assert.deepEqual(entries,[115,116]);assert.deepEqual(commands,[10,9,10,9]);assert.deepEqual(moves,[[1,116]]);
assert.deepEqual(quits,[0]);assert.equal(events.filter(e=>e.type==='background_complete').length,1);
assert.deepEqual(events.filter(e=>e.type==='background_ui_input').map(e=>e.edge),[256,512,256,512]);
const exits=events.filter(e=>e.type==='background_preview_menu_exit');
assert.deepEqual(exits.map(e=>[e.meka,e.menuIndex,e.previewMode,e.uiState]),[[115,0,0,1],[116,1,0,1]]);
assert.equal(events.at(-1).menuExits.length,2);
''')


if __name__ == '__main__':
    unittest.main()
