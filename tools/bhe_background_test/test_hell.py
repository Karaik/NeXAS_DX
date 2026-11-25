"""Offline Hell554 contracts; synthetic files never prove a real game recording."""
import hashlib
from pathlib import Path
import struct
import subprocess
import sys
import tempfile
import unittest
from unittest.mock import patch
import zlib

TOOLS = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(TOOLS))
from bhe_background_test import controller
from bhe_replay_input_fixture import parse_replay
from bhe_runtime_session import PROJECT_ROOT
import bhe_runtime_session as runtime_session


DEATH_RECORDING_HARNESS = r'''
const a=require('node:assert/strict'),fs=require('node:fs'),vm=require('node:vm');
const source=fs.readFileSync(process.argv[1],'utf8');
function scene(counter=211) {
  const pointer=value=>({isNull:()=>value===0,toString:()=>value===0?'0x0':'0x'+value.toString(16)});
  const original=pointer(0x336c0cb0),nil=pointer(0),npc=pointer(0x336c1000);
  const equipment=[-1,-1,-1,-1,-1,-1,-1,-1,-1,133,0,2,-1,-1];
  const env={counter,current:original,hp:0,ready:true,record:1,outerMode:4,mode:6,replayMode:1,play:0,
    stageRow:6,stageRank:16,map:39,meka:113,equipment:[...equipment],writes:[],events:[],failures:[],
    actorReads:[],listReads:0,quits:[]};
  const context={backgroundPlan:{mode:'hell_friendlies',player_meka:113,stage_row:6,stage_rank:16,map:39,
      equipment_ids:equipment,max_record_frames:7200,timeout_ms:900000},
    bgStarted:0,bgStats:{stage:'hell_recording'},bgFailed:false,Date:{now:()=>10},
    bgU8:address=>address===0x870C9C?env.record:address===0x870C9D?env.play:address===0x86CD28?env.replayMode:0,
    bgU32:address=>address===0x870CA0?env.counter:address===0x86CD5C?env.outerMode:
      address===0x86CD58?env.mode:address===0xCA7538?env.stageRow:address===0xCA7540?env.stageRank:
      address===0x86CD54?env.meka:0,
    bgPointer:address=>address===0x86CF88?env.current:address===0x86CE00?
      {isNull:()=>false,add:offset=>({readS32:()=>{a.equal(offset,0x38);return env.map;}})}:nil,
    bgTemplateEquipment:()=>[...env.equipment],
    bgGlobal:address=>({writeU32:value=>env.writes.push({address,value})}),
    bgEmit:(type,fields)=>env.events.push({type,...fields}),
    bgFail:message=>{env.failures.push(message);context.bgFailed=true;},
    bgQuit:code=>env.quits.push(code)};
  vm.createContext(context);vm.runInContext(source,context);
  context.bgHellBattleReady=()=>env.ready;
  context.bgHellActor=address=>{
    a.equal(address,env.current,'read only the current global actor');
    a.equal(address.isNull(),false,'never dereference a removed actor');
    env.actorReads.push(address.toString());
    return {actor:address.toString(),slot:0,team:1,meka:113,hp:env.hp,xRaw:840,yRaw:1530,zRaw:0};
  };
  context.bgHellReadActors=()=>{env.listReads++;return [context.bgHellActor(env.current)];};
  context.bgHellMenuIs=()=>false;
  const state=vm.runInContext('bgHellState',context);
  state.initial={counter:181,inputStartCounter:181,player:original.toString()};
  state.player=original.toString();state.schedule=vm.runInContext('new HellInputSchedule(181)',context);
  for(let c=181;c<counter;c++) state.schedule.forCounter(c,[],state.player);
  state.lastCounter=counter-1;
  return {context,state,env,original,nil,npc};
}
function expectNeutral(env) {
  a.deepEqual(env.writes.splice(0),[{address:0x876F78,value:0},{address:0x876F74,value:0}]);
}
'''


class HellTests(unittest.TestCase):
    def setUp(self):
        temporary = PROJECT_ROOT / 'target/bhe-tmp'
        temporary.mkdir(parents=True, exist_ok=True)
        self.directory = tempfile.TemporaryDirectory(dir=temporary)
        self.addCleanup(self.directory.cleanup)
        self.save = Path(self.directory.name) / 'docs/GIGA/BALDRSKY_DIVEX/Save'
        self.save.mkdir(parents=True)
        self.path = self.save / 'HellReplay003.dat'
        self.equipment = [-1] * 9 + [133, 0, 2, -1, -1]

    def plan(self, slot=3):
        make = getattr(controller, 'make_hell_plan', None)
        self.assertTrue(callable(make), 'Missing normal Hell554 plan entry point')
        return make(self.save, replay_slot=slot)

    def validate(self, path, plan):
        validate = getattr(controller, 'validate_hell_record', None)
        self.assertTrue(callable(validate), 'Missing read-only HellReplay validator')
        return validate(path, plan)

    def synthetic_record(self, *, header=100, actor=113, stage=6, equipment=None, frames=600):
        seed = bytearray(2732)
        struct.pack_into('<I', seed, 4, actor)
        struct.pack_into('<14i', seed, 1260, *(self.equipment if equipment is None else equipment))
        struct.pack_into('<I', seed, 666 * 4, stage)
        inputs = bytearray(frames * 8)
        if frames:
            struct.pack_into('<II', inputs, 0, 0x04000200, 0x200)
        def block(raw):
            if not raw:
                return struct.pack('<I', 0)
            encoded = zlib.compress(raw)
            return struct.pack('<II', len(raw), len(encoded)) + encoded
        data = struct.pack('<II', header, 3852) + block(bytes(1112)) + block(seed) + block(inputs)
        self.path.write_bytes(data)
        return data, bytes(inputs)

    def node(self, body):
        component = Path(__file__).with_name('hell.js')
        self.assertTrue(component.is_file(), 'Missing bounded Hell scene component')
        result = subprocess.run(['node', '-e', body, str(component)], capture_output=True, text=True)
        self.assertEqual(result.returncode, 0, result.stderr[-3500:])

    def test_hell_plan_reserves_only_an_empty_private_slot_and_pins_the_scene(self):
        plan = self.plan()
        self.assertEqual((plan['mode'], plan['stage_row'], plan['stage_rank'], plan['map'], plan['player_meka']),
                         ('hell_friendlies', 6, 16, 39, 113))
        self.assertEqual(plan['equipment_ids'], self.equipment)
        self.assertEqual([a['team'] for a in plan['expected_actors']], [1, 1, 1, 1, 1, 1, 2])
        self.assertEqual([a['meka'] for a in plan['expected_actors']], [113, 27, 29, 4, 29, 27, 0])
        self.assertGreater(plan['timeout_ms'], 0)
        self.assertLessEqual(plan['timeout_ms'], 900000)
        self.assertFalse(self.path.exists())
        self.path.write_bytes(b'preserve original HellReplay')
        with self.assertRaisesRegex(ValueError, 'already exists'):
            self.plan()
        self.assertEqual(self.path.read_bytes(), b'preserve original HellReplay')
        for slot in (0, 101, True, 3.0):
            with self.subTest(slot=slot), self.assertRaises(ValueError):
                self.plan(slot)

    def test_hell_readback_preserves_seed_and_raw_input_high_byte(self):
        plan = self.plan()
        data, inputs = self.synthetic_record()
        result = self.validate(self.path, plan)
        self.assertEqual((result['header'], result['stage_row'], result['player_meka'], result['frames']),
                         ([100, 3852], 6, 113, 600))
        self.assertEqual(result['equipment_ids'], self.equipment)
        self.assertEqual(result['input_sha256'], hashlib.sha256(inputs).hexdigest())
        self.assertEqual(result['hell_flag_frames'], 1)
        self.assertEqual(self.path.read_bytes(), data)
        with self.assertRaises(ValueError):
            parse_replay(data)

    def test_hell_readback_rejects_training_identity_and_plan_drift(self):
        plan = self.plan()
        for invalid in ({'header': 104}, {'actor': 0}, {'stage': 5}, {'frames': 0},
                        {'equipment': [0] + [-1] * 13}):
            with self.subTest(invalid=invalid):
                self.synthetic_record(**invalid)
                with self.assertRaises(ValueError):
                    self.validate(self.path, plan)
        self.synthetic_record()
        for change in ({'replay_slot': True}, {'replay_slot': 4}, {'stage_row': 6.0},
                       {'timeout_ms': 1}, {'mute': 1}, {'extra': 1}):
            with self.subTest(change=change), self.assertRaises(ValueError):
                self.validate(self.path, {**plan, **change})
        other = self.path.with_name('HellReplay004.dat')
        other.write_bytes(self.path.read_bytes())
        with self.assertRaises(ValueError):
            self.validate(other, plan)

    def test_hell_launch_checks_private_prefix_plan_and_empty_slot_before_exe_io(self):
        plan = self.plan()
        exe = Path(self.directory.name) / 'game/not-launched.exe'
        with self.assertRaises(ValueError):
            controller.script_for_case(exe, self.save / 'Replay003.dat', plan)
        with self.assertRaises(ValueError):
            controller.script_for_case(exe, self.path, {**plan, 'stage_rank': 554})
        self.path.write_bytes(b'created after preparation')
        with self.assertRaisesRegex(ValueError, 'already exists'):
            controller.script_for_case(exe, self.path, plan)
        self.assertEqual(self.path.read_bytes(), b'created after preparation')

    def test_stage_choice_uses_actual_records_and_never_chooses_training(self):
        self.node(r'''
const a=require('node:assert/strict'),h=require(process.argv[1]);
a.equal(h.hellStartCommand([14,43]),null);
a.equal(h.hellStartCommand([14,32]),32);
a.deepEqual(h.hellStageChoice([{command:674,row:10,unlockId:161,unlockState:0,available:true},
 {command:670,row:6,unlockId:157,unlockState:0,available:true}],4),{kind:'row',command:670,row:6});
a.equal(h.hellStageChoice([{command:674,row:6,unlockId:157,unlockState:0,available:true}],1),null,
 'page changed before the old visible button records were rebuilt');
for(const unlockState of [1,2]) a.throws(()=>h.hellStageChoice([
 {command:674,row:6,unlockId:157,unlockState,available:true}],0),/unlock/);
a.throws(()=>h.hellStageChoice([{command:674,row:6,unlockId:163,unlockState:0,available:true}],0),/identity/);
''')

    def test_first_cycle_only_approaches_then_uses_one_early_cool_gain_hold(self):
        self.node(r'''
const a=require('node:assert/strict'),{HellInputSchedule:S}=require(process.argv[1]);
const own={actor:'0x100',team:1,hp:2000,xRaw:840,yRaw:1530,zRaw:0};
const friend={actor:'0x200',team:1,hp:150,xRaw:840,yRaw:1380,zRaw:0};
const actors=[own,friend],before=JSON.stringify(actors),s=new S(),observed=[];
for(let counter=0;counter<600;counter++) {
  const value=s.forCounter(counter,actors,own.actor);observed.push(value);
  a.deepEqual(s.forCounter(counter,actors,own.actor),value,'a repeated counter keeps its input edge');
}
a.deepEqual(observed[0],{edge:1,held:1});
for(let counter=1;counter<24;counter++) a.deepEqual(observed[counter],{edge:0,held:1});
for(let counter=24;counter<30;counter++) a.deepEqual(observed[counter],{edge:0,held:0});
a.deepEqual(observed[30],{edge:0x100,held:0x100},'Cool Gain starts without the B0 warmup');
for(let counter=31;counter<=74;counter++) a.deepEqual(observed[counter],{edge:0,held:0x100});
for(let counter=75;counter<600;counter++)
  a.deepEqual(observed[counter],{edge:0,held:0},'do not replace Cool Gain or resume approach during its first window');
a.equal(JSON.stringify(actors),before,'the schedule only chooses ordinary input');
''')

    def test_ordinary_input_caches_edge_and_held_for_each_actual_counter(self):
        self.node(r'''
const a=require('node:assert/strict'),{HellInputSchedule:S}=require(process.argv[1]);
const s=new S(),observed=new Map();
for(let counter=0;counter<=754;counter++) {
  const value=s.forCounter(counter,[],'0x100');observed.set(counter,value);
  if(counter===30) a.deepEqual(s.forCounter(counter,[],'0x100'),{edge:0x100,held:0x100});
}
for(const [counter,edge,held] of [[30,0x100,0x100],[31,0,0x100],[74,0,0x100],[75,0,0],
 [90,0,0],[150,0,0],[630,0x200,0x200],[631,0,0x200],[634,0,0],[690,0x100,0x100],
 [734,0,0x100],[735,0,0],[750,0x400,0x400],[753,0,0x400],[754,0,0]])
  a.deepEqual(observed.get(counter),{edge,held});
a.throws(()=>s.forCounter(753,[],'0x100'),/backward/);
const skipped=new S();skipped.forCounter(0,[],'0x100');
a.throws(()=>skipped.forCounter(2,[],'0x100'),/skipped/);
''')

    def test_input_timing_starts_after_actual_native_battle_readiness(self):
        self.node(r'''
const a=require('node:assert/strict'),{HellInputSchedule:S}=require(process.argv[1]);
const start=182,s=new S(start),observed=new Map();
for(let counter=start;counter<=start+754;counter++) observed.set(counter,s.forCounter(counter,[],'0x100'));
a.deepEqual(observed.get(start+30),{edge:0x100,held:0x100});
a.deepEqual(observed.get(start+90),{edge:0,held:0});
a.deepEqual(observed.get(start+150),{edge:0,held:0});
a.deepEqual(observed.get(start+630),{edge:0x200,held:0x200});
a.deepEqual(observed.get(start+690),{edge:0x100,held:0x100});
a.deepEqual(observed.get(start+750),{edge:0x400,held:0x400});
a.deepEqual(s.forCounter(start+754,[],'0x100'),{edge:0,held:0});
a.throws(()=>new S(start).forCounter(start-1,[],'0x100'),/before|start|backward/);
''')

    def test_friend_approach_uses_native_integer_world_positions(self):
        self.node(r'''
const a=require('node:assert/strict'),h=require(process.argv[1]);
// Hell554 deploys player at (840,1530), with a friend at (840,1380).
const own={actor:'0x100',team:1,hp:1000,xRaw:840,yRaw:1530,zRaw:0};
const friend={actor:'0x200',team:1,hp:100,xRaw:840,yRaw:1380,zRaw:0};
const enemy={actor:'0x300',team:2,hp:3000,xRaw:840,yRaw:1520,zRaw:0};
a.equal(h.hellApproachFriend([own,enemy,friend],own.actor),1,'approach the real friend with normal up input');
a.equal(h.hellApproachFriend([own,enemy,{...friend,yRaw:1510}],own.actor),0);
a.equal(h.hellApproachFriend([own,{...friend,zRaw:200}],own.actor),0);
a.equal(h.hellApproachFriend([own,{...friend,hp:0}],own.actor),0);
''')

    def test_record_flag_alone_does_not_allow_battle_input(self):
        self.node(r'''
const a=require('node:assert/strict'),h=require(process.argv[1]);
const ready={outerMode:4,mode:6,uiState:1,menu:'0',record:1,play:0,replayMode:1,preview:0,phase:0,managerMatches:true};
a.equal(h.hellRecordingReady(ready),true);
for(const change of [{outerMode:1},{mode:2},{uiState:32},{menu:'8'},{record:0},{play:1},
 {replayMode:0},{preview:1},{phase:1},{managerMatches:false}]) a.equal(h.hellRecordingReady({...ready,...change}),false);
''')

    def test_linked_actor_container_requires_closed_chain_and_distinct_live_identities(self):
        self.node(r'''
const a=require('node:assert/strict'),h=require(process.argv[1]);
const nodes={head:{next:'n1',previous:'n2'},n1:{next:'n2',previous:'head',actor:{actor:'0x100'}},
 n2:{next:'head',previous:'n1',actor:{actor:'0x200'}}};
a.deepEqual(h.hellWalkMekaList('head',2,key=>nodes[key]),[{actor:'0x100'},{actor:'0x200'}]);
a.throws(()=>h.hellWalkMekaList('head',3,key=>nodes[key]),/count/);
nodes.n2.previous='head';a.throws(()=>h.hellWalkMekaList('head',2,key=>nodes[key]),/link/);
const expected=[{slot:0,team:1,meka:113},{slot:1,team:1,meka:27}];
const actors=[{...expected[0],actor:'0x100',hp:100},{...expected[1],actor:'0x200',hp:100}];
h.hellVerifyActors(actors,expected,'0x100');
for(const change of [{actor:'0x100'},{team:2},{meka:0},{hp:0}])
 a.throws(()=>h.hellVerifyActors([actors[0],{...actors[1],...change}],expected,'0x100'));
''')

    def test_session_resolves_the_private_hell_prefix_before_any_process_is_created(self):
        plan = self.plan()
        observed = []
        def capture(exe, replay, requested):
            observed.append((replay, requested))
            raise ValueError('prelaunch path captured')
        with patch('bhe_runtime_observer.observer_script', return_value=''), \
                patch.object(runtime_session, 'isolation_script', return_value=''), \
                patch.object(controller, 'script_for_case', side_effect=capture):
            with self.assertRaisesRegex(ValueError, 'prelaunch path captured'):
                runtime_session._launch_case(Path(self.directory.name), observe_gameplay=True,
                    observe_combat=True, prepared_manifest={'exe_name': 'not-launched.exe'}, background_plan=plan)
        self.assertEqual(observed, [(self.path, plan)])

    def test_actual_native_dispatch_keeps_hell_out_of_training_and_runs_ui_after_ready(self):
        native = Path(__file__).with_name('native.js')
        script = r'''
const a=require('node:assert/strict'),fs=require('node:fs'),vm=require('node:vm');
const src=fs.readFileSync(process.argv[1],'utf8');
let hook,calls=0;
const nil={isNull:()=>false};
const ctx={backgroundPlan:{mode:'hell_friendlies',timeout_ms:900000},bgHellMode:true,bgBatchMode:false,bgTemplateBatchMode:false,
 bgListeners:{push:()=>{}},Interceptor:{attach:(_,h)=>{hook=h;}},bgAddr:()=>0,
 bgBusy:false,bgNativeRunning:{readU32:()=>0},bgUiCommandDepth:0,bgFailed:false,
 bgStats:{stage:'boot'},bgCheckForeground:()=>{},bgLastStatus:100,bgStarted:0,
 bgPointer:()=>nil,bgU32:()=>1,bgHellPoll:()=>{calls++;},bgFail:message=>{throw Error(message);},
 bgQuit:()=>{},Date:{now:()=>100},bgCommand:()=>{throw Error('training command dispatched');}};
vm.createContext(ctx);
const start=src.lastIndexOf("bgListeners.push(Interceptor.attach(bgAddr('input'),");
vm.runInContext(src.slice(start,src.indexOf('\n// Native x86 wrapper',start)),ctx);
hook.onLeave();a.equal(calls,1,'Hell must dispatch the bounded scene before any training branch');
let readyHook,readyCalls=0;
const ready={backgroundPlan:{mode:'hell_friendlies'},bgHellMode:true,bgListeners:{push:()=>{}},
 Interceptor:{attach:(_,h)=>{readyHook=h;}},bgAddr:()=>123,bgNativeRunning:{readU32:()=>0},
 bgUiCommandDepth:0,bgFailed:false,bgBusy:false,bgStats:{stage:'hell_start_focus'},bgPointer:()=>nil,
 bgHellUiTick:()=>{readyCalls++;},bgFail:message=>{throw Error(message);},Date:{now:()=>0}};
vm.createContext(ready);
const uiStart=src.indexOf("bgListeners.push(Interceptor.attach(bgAddr('ui_ready'),");
vm.runInContext(src.slice(uiStart,src.indexOf('\nfunction bgTemplateOpen(',uiStart)),ready);
const receiver={returnAddress:{equals:()=>true}};
readyHook.onEnter.call(receiver);readyHook.onLeave.call(receiver,{toUInt32:()=>1});a.equal(readyCalls,0);
readyHook.onEnter.call(receiver);readyHook.onLeave.call(receiver,{toUInt32:()=>0});a.equal(readyCalls,1);
'''
        result = subprocess.run(['node', '-e', script, str(native)], capture_output=True, text=True)
        self.assertEqual(result.returncode, 0, result.stderr[-3000:])

    def test_actual_hell_confirmation_requires_expected_kind_animation_yes_and_slot(self):
        component = Path(__file__).with_name('hell.js')
        script = r'''
const a=require('node:assert/strict'),fs=require('node:fs'),vm=require('node:vm');
const table={},selected={isNull:()=>false,equals:other=>other===selected,add:()=>({readS32:()=>command})};
let kind=13,animation=2,command=665,slot=2,pulses=[];
const dialog={isNull:()=>false,equals:other=>other===dialog,readPointer:()=>({equals:other=>other===table}),
 add:offset=>offset===0x100?{readPointer:()=>selected}:{readS32:()=>offset===0x90?animation:kind}};
const context={backgroundPlan:{mode:'hell_friendlies',replay_slot:3},bgStarted:0,
 bgStats:{stage:'hell_wait_prompt'},bgPointer:()=>dialog,bgGlobal:()=>table};
vm.createContext(context);vm.runInContext(fs.readFileSync(process.argv[1],'utf8'),context);
context.bgHellPulse=(mask,check,nextStage)=>{a.equal(check(),true);pulses.push({mask,nextStage});};
const sys={add:offset=>({readS32:()=>offset===0x150?slot:2})};
a.equal(context.bgHellConfirm(sys,13,'hell_save_wait',0),true);
a.deepEqual(pulses,[{mask:0x100,nextStage:'hell_save_wait'}]);
pulses=[];animation=1;a.equal(context.bgHellConfirm(sys,13,'hell_save_wait',0),false);a.equal(pulses.length,0);
animation=2;kind=1;a.throws(()=>context.bgHellConfirm(sys,13,'hell_save_wait',0),/dialog kind/);a.equal(pulses.length,0);
kind=13;command=666;a.equal(context.bgHellConfirm(sys,13,'hell_save_wait',0),false);a.equal(pulses[0].mask,0x40);
kind=0;command=665;pulses=[];vm.runInContext('bgHellState.row={relative:2}',context);
a.equal(context.bgHellConfirm(sys,0,'hell_save_confirm',0),true);a.equal(pulses[0].mask,0x100);
pulses=[];slot=3;a.throws(()=>context.bgHellConfirm(sys,0,'hell_save_confirm',0),/identity/);a.equal(pulses.length,0);
'''
        result = subprocess.run(['node', '-e', script, str(component)], capture_output=True, text=True)
        self.assertEqual(result.returncode, 0, result.stderr[-3000:])

    def test_player_hp_zero_overrides_each_attack_without_ending_the_recording(self):
        self.node(DEATH_RECORDING_HARNESS + r'''
for(const counter of [211,271,331]) {
  const {context,state,env}=scene(counter);
  context.bgHellRecordingInput();
  a.deepEqual(env.failures,[]);expectNeutral(env);
  a.equal(state.playerDeathObserved,true);a.equal(state.playerDeathCounter,counter);
  a.equal(state.lastCounter,counter);a.equal(state.schedule.counter,counter);
  a.equal(state.finalCounter,null);a.equal(context.bgStats.stage,'hell_recording');
  a.equal(env.events.filter(event=>event.type==='background_hell_player_death').length,1);
  context.bgHellRecordingInput();expectNeutral(env);
  a.equal(env.events.filter(event=>event.type==='background_hell_player_death').length,1);
}
''')

    def test_observed_death_allows_null_global_and_tracks_counter_without_old_actor_reads(self):
        self.node(DEATH_RECORDING_HARNESS + r'''
for(const ready of [true,false]) {
  const {context,state,env,nil}=scene(2760);
  context.bgHellRecordingInput();expectNeutral(env);
  for(env.counter=2761;env.counter<=3076;env.counter++) {
    context.bgHellRecordingInput();expectNeutral(env);
  }
  const reads=env.actorReads.length,lists=env.listReads;
  env.current=nil;env.ready=ready;env.counter=3077;
  context.bgHellRecordingInput();
  a.deepEqual(env.failures,[]);expectNeutral(env);
  a.equal(env.actorReads.length,reads);a.equal(env.listReads,lists);
  a.equal(state.player,'0x336c0cb0');a.equal(state.lastCounter,3077);
  a.equal(state.schedule.counter,3077);a.equal(state.finalCounter,null);
  a.equal(context.bgStats.stage,'hell_recording');
}
''')

    def test_null_without_observed_death_or_a_new_nonnull_player_still_fails(self):
        self.node(DEATH_RECORDING_HARNESS + r'''
for(const ready of [true,false]) {
  const missing=scene();missing.env.hp=100;missing.env.current=missing.nil;missing.env.ready=ready;
  missing.context.bgHellRecordingInput();
  a.equal(missing.env.failures.length,1);a.match(missing.env.failures[0],/player.*(pointer|NULL)/);
  a.equal(missing.state.player,'0x336c0cb0');a.equal(missing.env.actorReads.length,0);
  for(const died of [false,true]) {
    const changed=scene();
    if(died) {changed.context.bgHellRecordingInput();expectNeutral(changed.env);changed.env.counter++;}
    changed.env.current=changed.npc;changed.env.ready=ready;
    const reads=changed.env.actorReads.length;
    changed.context.bgHellRecordingInput();
    a.equal(changed.env.failures.length,1);a.match(changed.env.failures[0],/player pointer changed/);
    a.equal(changed.state.player,'0x336c0cb0');a.equal(changed.env.actorReads.length,reads);
  }
}
''')

    def test_death_neutral_keeps_native_record_context_and_scene_identity(self):
        self.node(DEATH_RECORDING_HARNESS + r'''
for(const mutate of [env=>env.outerMode=1,env=>env.mode=2,env=>env.replayMode=0,env=>env.play=1,
    env=>env.stageRow=7,env=>env.stageRank=15,env=>env.map=40,env=>env.meka=27,
    env=>env.equipment[9]=0]) {
  const {context,state,env,nil}=scene(2760);
  context.bgHellRecordingInput();expectNeutral(env);
  env.current=nil;env.counter=2761;env.ready=false;mutate(env);
  const reads=env.actorReads.length,lists=env.listReads;
  context.bgHellRecordingInput();
  a.equal(env.failures.length,1);a.match(env.failures[0],/recording context|stage|loadout|Sou113/);
  a.deepEqual(env.writes,[]);a.equal(state.schedule.counter,2760);
  a.equal(env.actorReads.length,reads);a.equal(env.listReads,lists);
}
''')

    def test_death_never_rebinds_any_nonnull_player_after_global_departure(self):
        self.node(DEATH_RECORDING_HARNESS + r'''
for(const replacement of ['original','npc']) {
  const active=scene(2760),{context,state,env,nil}=active;
  context.bgHellRecordingInput();expectNeutral(env);
  env.current=nil;env.counter=2761;context.bgHellRecordingInput();expectNeutral(env);
  const reads=env.actorReads.length,lists=env.listReads;
  env.current=active[replacement];env.counter=2762;context.bgHellRecordingInput();
  a.equal(env.failures.length,1);a.match(env.failures[0],/player.*(changed|returned|departure)/);
  a.deepEqual(env.writes,[]);a.equal(state.schedule.counter,2761);
  a.equal(env.actorReads.length,reads);a.equal(env.listReads,lists);
}
''')

    def test_negative_hp_is_neutral_but_does_not_authorize_a_null_player(self):
        self.node(DEATH_RECORDING_HARNESS + r'''
const {context,state,env,nil}=scene();env.hp=-1;
context.bgHellRecordingInput();expectNeutral(env);
a.equal(state.playerDeathObserved,false);a.equal(state.playerDeathCounter,null);
env.current=nil;env.counter++;context.bgHellRecordingInput();
a.equal(env.failures.length,1);a.match(env.failures[0],/player.*(pointer|NULL)/);
''')

    def test_death_waits_for_native_record_stop_and_reports_death_without_claiming_clear(self):
        self.node(DEATH_RECORDING_HARNESS + r'''
const {context,state,env,nil}=scene(2760);
context.bgHellRecordingInput();expectNeutral(env);
env.current=nil;env.counter=2761;context.bgHellRecordingInput();expectNeutral(env);
context.bgHellPoll({},20);
a.equal(state.finalCounter,null);a.equal(context.bgStats.stage,'hell_recording');
a.equal(env.events.filter(event=>event.type==='background_hell_recording_ended').length,0);
env.record=0;env.counter=2762;context.bgHellRecordingInput();
a.deepEqual(env.failures,[]);a.deepEqual(env.writes,[]);
context.bgHellPoll({},21);
a.equal(state.finalCounter,2762);a.equal(context.bgStats.stage,'hell_wait_prompt');
const ended=env.events.find(event=>event.type==='background_hell_recording_ended');
a.equal(ended.playerDeathObserved,true);a.equal(ended.playerDeathCounter,2760);
context.bgStats.stage='hell_wait_save_exit';context.bgHellPoll({},22);
a.equal(context.bgStats.result.recordCounter,2762);
a.equal(context.bgStats.result.playerDeathObserved,true);
a.equal(context.bgStats.result.playerDeathCounter,2760);
a.equal(context.bgStats.result.clear,undefined);a.deepEqual(env.quits,[0]);
''')


if __name__ == '__main__':
    unittest.main()
