"""Offline contracts for the managed Hell stage observer. The game is never started."""
import json
from pathlib import Path
import subprocess
import sys
import unittest
from unittest.mock import patch

TOOLS = Path(__file__).resolve().parents[3]
sys.path.insert(0, str(TOOLS))
from bhe_background_test import stage
from bhe_background_test.controller import script_for_case
from bhe_background_test.stage_report import summarize_result


def scene(slot):
    return dict(slot=slot, title='テスト', mapId=45, level=101, centerX=800, centerY=600,
                opening=[dict(mekaId=107, x=-80, y=0), dict(mekaId=107, x=80, y=0)],
                waves=[dict(remaining=99, delay=120, enemies=[dict(mekaId=113, x=0, y=0)])])


class StageTest(unittest.TestCase):
    def test_damage_origin_keeps_team_self_and_unattributed_sources_distinct(self):
        script = r"""
const assert=require('node:assert/strict');
const {stageOrigin:kind}=require(process.argv[1]);
const victim={slot:3,team:2};
assert.equal(kind(victim,null),'unattributed');
assert.equal(kind(victim,{slot:3,team:2}),'self');
assert.equal(kind(victim,{slot:1,team:2}),'teammate');
assert.equal(kind(victim,{slot:0,team:1}),'opponent');
assert.equal(kind(victim,{slot:0,team:0}),'unattributed');
"""
        subprocess.run(["node", "-e", script, str((Path(__file__).resolve().parents[2] / 'driver/battle/stage.js'))], check=True)

    def test_native_set_twenty_addresses_skip_working_equipment_and_other_actors(self):
        script = r"""
const assert=require('node:assert/strict');
const {stagePresetRows:read}=require(process.argv[1]);
const rows=read(127,x=>x);
assert.equal(rows.length,10);
assert.equal(rows[0].actor,103);
assert.equal(rows[9].actor,112);
assert.equal(rows[0].set20.length,14);
assert.equal(rows[0].set20[0],103*4336+0x7C+19*208);
assert.equal(rows[9].set20[13],112*4336+0x7C+19*208+13*4);
assert.deepEqual(read(123,x=>x),[]);
"""
        subprocess.run(["node", "-e", script, str((Path(__file__).resolve().parents[2] / 'driver/battle/stage.js'))], check=True)

    def test_direction_route_reaches_every_button_on_a_partial_page(self):
        script = r"""
const assert=require('node:assert/strict');
const {stageRosterStep:step}=require(process.argv[1]);
assert.deepEqual(step(94,60,70),{next:70,mask:16});
assert.deepEqual(step(94,70,60),{next:60,mask:1});
assert.deepEqual(step(94,89,9),{next:9,mask:16});
assert.deepEqual(step(94,93,90),{next:90,mask:4});
assert.deepEqual(step(94,90,93),{next:93,mask:64});
for(let i=0;i<94;i++) for(let to=0;to<94;to++) {
  let current=i;
  for(let n=0;current!==to&&n<14;n++) {
    const move=step(94,current,to);
    assert.ok([1,4,16,64].includes(move.mask));
    current=move.next;
    assert.ok(current>=0&&current<94);
  }
  assert.equal(current,to);
}
assert.throws(()=>step(94,0,94));
"""
        subprocess.run(["node", "-e", script, str((Path(__file__).resolve().parents[2] / 'driver/battle/stage.js'))], check=True)

    def test_cross_option_replay_requires_a_single_complete_stage_and_an_empty_private_slot(self):
        for option in ("on", "off"):
            plan = stage.make_plan([scene(3)], quick_exit=option, exit_replay=4)
            self.assertEqual(4, plan["replay_slot"])
            self.assertEqual(plan, stage.checked_plan(plan))
        for bad in (dict(exit_replay=1), dict(quick_exit="on", exit_replay=101),
                    dict(quick_exit="off", exit_replay=1, frames=60), dict(quick_exit="on", exit_replay=True)):
            with self.assertRaises(ValueError):
                stage.make_plan([scene(3)], **bad)
        with self.assertRaises(ValueError):
            stage.make_plan([scene(3), scene(4)], quick_exit="on", exit_replay=1)
        from bhe_replay_input_fixture import replay_exit_setting
        for marker, expected in ((0x4e580100, False), (0x4e580104, True), (0, None), (0x4e580204, None)):
            raw = bytes(2728) + marker.to_bytes(4, "little")
            self.assertIs(expected, replay_exit_setting(raw))

    def test_quick_exit_is_opt_in_and_uses_physical_list_order(self):
        plan = stage.make_plan([scene(3)])
        self.assertNotIn('quickExit', plan)
        for option in ('on', 'off'):
            selected = stage.make_plan([scene(3)], quick_exit=option)
            self.assertEqual(selected, stage.checked_plan(dict(plan, quickExit=option)))
        for bad in (1, True, None, 'auto'):
            with self.assertRaises(ValueError):
                stage.checked_plan(dict(plan, quickExit=bad))
        script = r"""
const assert=require('node:assert/strict');
const {pluginChoice:move}=require(process.argv[1]);
const order=[35,36,306,37,38,53];
assert.equal(move(order,35,true,false),16);
assert.equal(move(order,53,true,false),1);
assert.equal(move(order,37,true,false),1);
assert.equal(move(order,306,true,false),0x100);
assert.equal(move(order,306,false,true),0x100);
assert.equal(move(order,306,true,true),0x200);
assert.throws(()=>move([36,37],36,true,false));
assert.throws(()=>move([...order,306],306,true,false));
assert.throws(()=>move(order,999,true,false));
"""
        subprocess.run(["node", "-e", script, str((Path(__file__).resolve().parents[2] / 'driver/battle/stage_option.js'))], check=True)

    def test_optional_wave_trial_is_separate_from_idle_and_replay_evidence(self):
        spec = stage.DEFAULT_SPEC.with_name("nightmare.json")
        standard = stage.load_plan(spec, [101], 0, [122], 100)
        self.assertNotIn("waveTrial", standard)
        trial = stage.checked_plan(dict(standard, waveTrial=True))
        self.assertNotEqual(standard, trial)
        for kwargs in (dict(quickExit="on"), dict(frames=90), dict(waveTrial=1),
                       dict(stages=stage.load_plan(spec, [101], 0, [0], 100)["stages"]),
                       dict(stages=stage.load_plan(spec, [99], 0, [122], 100)["stages"])):
            with self.assertRaises(ValueError):
                stage.checked_plan(dict(trial, **kwargs))
        exe = stage.GAME / "BaldrSky.exe"
        if exe.exists():
            self.assertNotIn("function bgWaveTrial(", script_for_case(exe, None, standard))
            self.assertIn("function bgWaveTrial(", script_for_case(exe, None, trial))
        probe = """
const assert=require("node:assert/strict");
const {waveButtons:buttons}=require(process.argv[1]);
assert.equal(buttons(24,240*240,10000,3000),0x300);
assert.equal(buttons(24,240*240,10000,0),0);
assert.equal(buttons(24,-1,10000,3000),0);
assert.equal(buttons(72,360*360,0,3000),0x800);
assert.equal(buttons(3,240*240,10000,3000),0);
assert.equal(buttons(24,240*240,0,3000),0x400);
"""
        run = subprocess.run(["node", "-e", probe, str((Path(stage.__file__).parent / 'driver/battle/wave_trial.js'))],
                             text=True, capture_output=True, timeout=15)
        self.assertEqual(0, run.returncode, run.stderr)

    def test_single_replacement_trial_is_limited_to_ps2_hell_13(self):
        spec = stage.DEFAULT_SPEC.with_name("nightmare.json")
        battle = stage.load_plan(spec, [113], 0, [122], 100)
        stage.checked_plan(dict(battle, waveTrial=True))
        for slot in (117, 129, 130, 135):
            other = stage.load_plan(spec, [slot], 0, [122], 100)
            with self.assertRaises(ValueError):
                stage.checked_plan(dict(other, waveTrial=True))
        battle['stages'][0]['waves'][0]['enemies'][0]['mekaId'] = 1
        with self.assertRaises(ValueError):
            stage.checked_plan(dict(battle, waveTrial=True))

    def test_score_trial_records_engine_requests_separately_from_open_streams(self):
        spec = stage.DEFAULT_SPEC.with_name("nightmare.json")
        idle = stage.load_plan(spec, [67], 0, [122], 100)
        self.assertNotIn("scoreTrial", idle)
        stage.checked_plan(dict(idle, scoreTrial=True))
        for bad in (dict(waveTrial=True), dict(quickExit="off"), dict(frames=1),
                    dict(stages=stage.load_plan(spec, [68], 0, [122], 100)['stages'])):
            with self.assertRaises(ValueError):
                stage.checked_plan({**idle, "scoreTrial": True, **bad})
        probe = """
const assert = require('node:assert/strict');
const r={},actors=[1,2,3].map(i=>({hp:9100,team:2}));
let cue=105,playerCue=105,stream=true;
function bgGlobal(){return {readS32:()=>cue};}
function bgStageMusic(){return {cue,playerCue,stream};}
function bgEmit(){}
bgScoreTrace(r,181,actors);
actors[0].hp=0;cue=113;bgScoreTrace(r,200,actors);
playerCue=113;stream=false;bgScoreTrace(r,201,actors);
stream=true;bgScoreTrace(r,203,actors);
actors[1].hp=0;cue=114;playerCue=114;bgScoreTrace(r,205,actors);
bgScoreTrace(r,206,actors);
assert.deepEqual(r.score.requests.map(i=>i.counter),[181,200,205]);
assert.deepEqual(r.score.playing.map(i=>i.counter),[181,203,205]);
assert.deepEqual(r.score.populations.map(i=>i.live),[3,2,1]);
"""
        code = (Path(stage.__file__).parent / 'driver/battle/wave_trial.js').read_text(encoding="utf-8")
        run = subprocess.run(["node", "-"], input=code + probe, text=True, capture_output=True, timeout=15)
        self.assertEqual(0, run.returncode, run.stderr)

    def test_first_ko_yields_the_buttons_to_the_axe_reserve_only_in_213(self):
        controller = (Path(stage.__file__).parent / 'driver/battle/wave_trial.js').read_text(encoding='utf-8')
        probe = """
const assert=require('node:assert/strict');
const state={},enemy={slot:1,team:2,hp:100};
const result={slot:113,map:510,reserves:[{meka:14}],activity:{}};
assert.equal(waitForAxe(result,state,12,[enemy]),false);
enemy.hp=0;
assert.equal(waitForAxe({...result,slot:101},state,20,[enemy]),false);
assert.equal(waitForAxe(result,state,20,[enemy]),true);
assert.equal(waitForAxe(result,state,110,[]),true);
assert.equal(waitForAxe(result,{waitAt:20},920,[]),false);
result.activity.guest={slot:100,meka:14,starts:1,firstStart:129};
assert.equal(waitForAxe(result,state,130,[]),false);
assert.equal(state.reserveStart,129);
assert.equal(waitForAxe(result,state,131,[enemy]),false);
"""
        subprocess.run(["node", "-"], input=controller+probe, text=True, timeout=15, check=True)

    def test_wave_trial_controller_produces_normal_edges_for_live_combat(self):
        controller = (Path(stage.__file__).parent / 'driver/battle/wave_trial.js').read_text(encoding='utf-8')
        probe = """
const assert=require('node:assert/strict');
const nightmareMonitor=true, log=[], inputs=[];
const result={player:'p',playerMeka:122,firstCounter:181,equipment:Array(14).fill(12)};
const own={actor:'p',team:1,hp:4000,xRaw:1760,yRaw:3272,active:-1};
const foe={actor:'e',team:2,hp:9250,xRaw:1575,yRaw:3047};
const bgHellReadActors=()=>[own,foe],bgEmit=(type,data)=>log.push({type,...data});
let charge=0;
const ptr=()=>({add:()=>({readS32:()=>charge})});
function bgGlobal(address) {
  assert.ok([0x876f78,0x876f74].includes(address));
  return {writeU32:value=>inputs.push([address,value])};
}
for(let n=0;n<40;n++) bgWaveTrial(result,181+n);
assert.equal(log[0].nearestSquared,185*185+225*225);
assert.equal(log[1].edge,0x800);
assert.ok(result.waveTrial.attempts>=3);
charge=16000;foe.xRaw=1760;
bgWaveTrial(result,181+40);
assert.equal(log.at(-1).edge,0x300);
own.active=12;bgWaveTrial(result,181+41);
assert.deepEqual(result.waveTrial.activations,[[222,12]]);
own.hp=0;const end=inputs.length;bgWaveTrial(result,181+42);assert.equal(inputs.length,end);
let state=32,dialog=false;
const bgU32=()=>state,bgU8=()=>0,bgHellMenuIs=n=>n===0x200000000;
const bgPointer=address=>({isNull:()=>!(address===0xBF2478&&dialog)});
const win={slot:101,pulses:0,after:2500};
bgWaveVictoryInput(win,2499);assert.equal(win.pulses,0);
state=64;bgWaveVictoryInput(win,2500);assert.equal(win.pulses,0);
state=32;dialog=true;bgWaveVictoryInput(win,2600);assert.equal(win.pulses,0);
dialog=false;bgWaveVictoryInput(win,2700);assert.equal(win.pulses,1);
assert.equal(inputs.at(-1)[1],0x100);
bgWaveVictoryInput(win,2701);assert.equal(win.pulses,1);
for(let i=1;i<12;i++)bgWaveVictoryInput(win,2700+1300*i);
assert.equal(win.pulses,4);
"""
        run = subprocess.run(["node", "-"], input=controller + probe, text=True, capture_output=True, timeout=15)
        self.assertEqual(0, run.returncode, run.stderr)

    def test_plan_input_validation(self):
        plan = stage.make_plan([scene(3), scene(1)])
        self.assertEqual(['HellEX003', 'HellEX001'], [s['script'] for s in plan['stages']])
        self.assertEqual(plan, stage.checked_plan(plan))
        self.assertEqual(255, stage.make_plan([dict(scene(156), row=255)])["stages"][0]["row"])
        for bad in [[], [scene(0)], [scene(157)], [dict(scene(1), row=256)], [scene(1), scene(1)], [scene(True)],
                    [dict(scene(1), script='Hell/other')], [dict(scene(1), opening=[])]]:
            with self.assertRaises(ValueError):
                stage.make_plan(bad)
        with self.assertRaises(ValueError):
            stage.make_plan([scene(1), scene(2)], 300)
        with self.assertRaises(ValueError):
            stage.checked_plan(dict(plan, mute=False))
        with self.assertRaises(ValueError):
            script_for_case(None, None, dict(plan, no_activate=False))
        with self.assertRaises(ValueError):
            script_for_case(None, 'Replay001.dat', plan)

    def test_slot_offsets_and_selected_players_are_checked_without_mutating_sources(self):
        pack = {'stages': [scene(1), scene(20)]}
        with patch.object(stage, 'read', return_value=pack):
            plan = stage.load_plan(stage.DEFAULT_SPEC, [20, 1], 0, [103, 113], row_offset=100)
            self.assertEqual([(119, 103), (100, 113)], [(p['row'], p['player']) for p in plan['stages']])
            self.assertNotIn('row', pack['stages'][0])
            self.assertNotIn('player', pack['stages'][0])
            for players in ([104], [103, 999]):
                with self.assertRaises(ValueError):
                    stage.load_plan(stage.DEFAULT_SPEC, [20, 1], 0, players)

    def test_report_distinguishes_queue_from_observed_reinforcements(self):
        expected = stage.stage_spec(scene(3))
        actors = [dict(slot=0, meka=113, actor='p', hp=2000),
                  dict(slot=1, meka=107, team=2, actor='a'), dict(slot=2, meka=107, team=2, actor='b')]
        activity = [dict(slot=i, meka=107, actor=name, cpuTicks=100, profile=2, attackChoices=1, starts=1)
                    for i, name in [(1, 'a'), (2, 'b')]]
        result = dict(slot=3, reason='returned_to_menu', player='p', playerMeka=113, initial=actors, activity=activity,
                      playerHp=0, playerDeathCounter=280, firstCounter=181, lastCounter=300, adjustedPositions=[],
                      menu=dict(row=2, rank=101, map=45, title=expected['title']), row=2, rank=101, map=45,
                      loads=[dict(entry=e, loaded=True, script='HellEX003.bin') for e in (1000, 1002)],
                      selectedProfiles={'1': 2, '2': 2}, queue=[dict(slot=100, remaining=99, delay=120)],
                      reserves=[dict(slot=100, meka=113)], reinforcements=[], allOpeningCpuActive=True, enemyStarts=2)
        summary = summarize_result(expected, result)
        self.assertEqual(1, summary['queued'])
        self.assertEqual([], summary['arrived'])
        self.assertIsNone(summary['exitCounter'])
        removed = dict(result, playerExitCounter=280, endCounter=321)
        self.assertEqual(280, summarize_result(expected, removed)['exitCounter'])
        for counter in (279, 322):
            with self.assertRaises(ValueError):
                summarize_result(expected, dict(removed, playerExitCounter=counter))
        for bad in [dict(reason='sample'), dict(row=1), dict(player='a'), dict(selectedProfiles={'1': 1}),
                    dict(reinforcements=[dict(slot=100, meka=105, counter=260)]), dict(enemyStarts=0)]:
            with self.assertRaises(ValueError):
                summarize_result(expected, dict(result, **bad))

    def test_scene_requires_matching_script_deployments_actors_and_cpu(self):
        root = TOOLS / 'bhe_background_test'
        result = subprocess.run(['node', '-e', r"""
const assert=require('node:assert/strict'),fs=require('node:fs'),vm=require('node:vm');
const env={};
vm.createContext(env);
for(const file of process.argv.slice(1,3)) vm.runInContext(fs.readFileSync(file,'utf8'),env);
const plan=JSON.parse(process.argv[3]), actors=env.stageExpectedActors(plan);
const hooks={};
Object.assign(env,{bgListeners:[],Interceptor:{attach:(name,fn)=>{hooks[name]=fn;}},bgAddr:name=>name});
env.bgStageObserve();
assert.equal(typeof hooks.stage_start,'function','A mid-function probe must not intercept returns');
assert.equal(typeof hooks.stage_choose.onLeave,'function');
assert.equal(typeof hooks.stage_death,'function');
assert.equal(typeof hooks.stage_exit.onEnter,'function');
assert.equal(env.hellStageChoice([],112,{stage_row:119,stage_unlock_id:-1},120),null);
assert.throws(()=>env.hellStageChoice([],112,{stage_row:119,stage_unlock_id:-1}));
// The last button can remain highlighted while a scroll rebinds it from 100 to 120.
const page=Array.from({length:8},(_,i)=>({row:112+i,command:668+i,available:true,unlockId:-1,unlockState:0}));
const intended={row:119,unlock:-1,count:120};
assert.equal(env.stageRefocus(page,112,intended,675,true,99),668);
assert.equal(env.stageRefocus(page,112,intended,675,false,112),675);
assert.equal(env.stageRefocus(page,112,intended,675,true,119),null);
assert.equal(env.stageRefocus(page,110,intended,675,true,99),null);
assert.equal(env.stageRefocus(page.map(r=>({...r,available:false})),112,intended,675,true,99),null);
assert.equal(actors[0].y,1000);
assert.equal(actors[1].x,720);
assert.equal(actors[2].x,880);
const deployments=actors.map(a=>({...a,accepted:true}));
const live=actors.map(a=>({...a,hp:2000,actor:'p'+a.slot,meka:a.slot===0?113:a.meka}));
const loads=[{entry:1000,loaded:true,script:'HellEX003.bin'},{entry:1002,loaded:true,script:'HellEX003.bin'}];
const reserves=[{slot:100,team:2,meka:113}],queue=[{slot:100,remaining:99,delay:120,accepted:true}];
const r={reserves,queue,row:2,rank:101,map:45,deployments,loads,initial:live,activity:{}};
function check(patch={},overrides=live) {
  env.stageCheckScene(plan,{...r,...patch},overrides,'p0',113);
}
check();
const release={entry:1003,script:'HellEX001.bin',loaded:true};
env.stageCheckLoads([release,...loads],plan,{script:'HellEX001'});
assert.throws(()=>env.stageCheckLoads([release,...loads],plan,{script:'HellEX003'}));
assert.throws(()=>env.stageCheckLoads([...loads,release],plan,{script:'HellEX001'}));
for(const patch of [{queue:[]},{queue:[{...queue[0],delay:119}]},{reserves:[]},{rank:100},{map:0},{row:3},{loads:[]},
    {loads:[{...loads[0],entry:1000}]},{loads:[{...loads[0],script:'HellEX002.bin'}]},
    {loads:[{...loads[0],loaded:false}]},
    {deployments:deployments.map(a=>({...a,x:a.x-1}))},
    {deployments:deployments.map(a=>({...a,accepted:false}))}]) assert.throws(()=>check(patch));
assert.throws(()=>check({},live.map(a=>({...a,actor:'p0'}))));
assert.throws(()=>check({},live.map(a=>({...a,meka:113}))));
assert.throws(()=>check({},live.slice(0,2)));
for(const slot of [1,2]) r.activity[slot]=env.stageActivity(slot,107,'p'+slot,181);
r.activity[1].cpuTicks=1;
r.activity[1].starts=2;
assert.equal(env.stageSummary(r).allOpeningCpuActive,false);
r.activity[2].cpuTicks=2;
assert.equal(env.stageSummary(r).allOpeningCpuActive,true);
assert.equal(env.stageSummary(r).enemyStarts,2);
""", str(root / 'driver/battle/hell.js'), str(root / 'driver/battle/stage.js'), json.dumps(stage.stage_spec(scene(3)))],
                                capture_output=True, text=True)
        self.assertEqual(result.returncode, 0, result.stderr)


if __name__ == '__main__':
    unittest.main()
