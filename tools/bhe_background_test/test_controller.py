"""Offline contracts; native game behavior is accepted separately."""
import hashlib
import json
from pathlib import Path
import struct
import sys
import tempfile
import unittest
import zlib
import subprocess

TOOLS = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(TOOLS))
from bhe_background_test import controller
from bhe_runtime_session import PROJECT_ROOT
import bhe_runtime_session as runtime_session


class PlanTests(unittest.TestCase):
    def setUp(self):
        root = PROJECT_ROOT / 'target' / 'bhe-tmp'
        root.mkdir(parents=True, exist_ok=True)
        self.directory = tempfile.TemporaryDirectory(dir=root)
        self.addCleanup(self.directory.cleanup)
        self.path = Path(self.directory.name) / 'Replay022.dat'
        seed = bytearray(2732)
        struct.pack_into('<4I', seed, 0, 0, 112, 0, 68)
        struct.pack_into('<14i', seed, 1260, 0, -1, -1, -1, -1, -1, -1, -1, -1, -1, 22, 19, -1, -1)
        inputs = bytearray(720 * 8)
        struct.pack_into('<II', inputs, 30 * 8, 0x200, 0x200)
        def block(raw):
            compressed = zlib.compress(raw)
            return struct.pack('<II', len(raw), len(compressed)) + compressed
        self.path.write_bytes(struct.pack('<II', 104, 3852) + block(bytes(1112)) + block(seed) + block(inputs))

    def test_plan_uses_the_actual_replay_identity_and_plain_input_without_patching_seed(self):
        before = self.path.read_bytes()
        plan = controller.make_plan(self.path)
        self.assertEqual(plan.get('replay_slot'), 22)
        self.assertEqual(plan['frames'], 720)
        self.assertEqual((plan['player_meka'], plan['enemy_meka'], plan['map']), (112, 0, 68))
        self.assertEqual(plan['input_sha256'], hashlib.sha256(bytes(bytearray(30 * 8)) + struct.pack('<II', 0x200, 0x200) + bytes((720 - 31) * 8)).hexdigest())
        self.assertEqual(plan['replay_sha256'], hashlib.sha256(before).hexdigest())
        self.assertEqual(self.path.read_bytes(), before)

    def test_non_replay_basename_and_invalid_format_are_rejected(self):
        other = self.path.with_name('HellReplay022.dat')
        other.write_bytes(self.path.read_bytes())
        with self.assertRaises(ValueError):
            controller.make_plan(other)
        self.path.write_bytes(b'not a training replay')
        with self.assertRaises(ValueError):
            controller.make_plan(self.path)

    def test_template_plan_reserves_an_empty_slot_without_writing_a_replay(self):
        output = self.path.with_name('Replay023.dat')
        plan = controller.make_template_plan(output)
        self.assertEqual((plan['mode'], plan['replay_slot'], plan['player_meka']),
                         ('create_template', 23, 109))
        self.assertEqual(plan['equipment_ids'], [0, -1, -1, -1, -1, -1, -1, -1, -1, -1, 20, 1, -1, -1])
        self.assertFalse(output.exists())
        with self.assertRaisesRegex(ValueError, 'private Save directory'):
            controller.script_for_case(output.parent / 'game/BaldrSky.exe', output, plan)
        output.write_bytes(b'existing private replay')
        with self.assertRaises(ValueError):
            controller.make_template_plan(output)
        self.assertEqual(output.read_bytes(), b'existing private replay')
        with self.assertRaises(ValueError):
            controller.make_template_plan(output.with_name('Replay024.dat'))

    def test_template_readback_requires_the_actual_actor_loadout_and_neutral_frames(self):
        output = self.path.with_name('Replay023.dat')
        plan = controller.make_template_plan(output)
        def save(actor=109, equipment=None, frames=30, pressed=False, enemy_cpu=0):
            seed = bytearray(2732)
            struct.pack_into('<4I', seed, 0, 0, actor, 0, 68)
            struct.pack_into('<I', seed, 24, enemy_cpu)
            struct.pack_into('<14i', seed, 1260, *(equipment or [0, -1, -1, -1, -1, -1, -1, -1, -1, -1, 20, 1, -1, -1]))
            inputs = bytearray(frames * 8)
            if pressed:
                struct.pack_into('<II', inputs, 0, 0x100, 0x100)
            def block(raw):
                compressed = zlib.compress(raw)
                return struct.pack('<II', len(raw), len(compressed)) + compressed
            output.write_bytes(struct.pack('<II', 104, 3852) + block(bytes(1112)) + block(seed) + block(inputs))
        save()
        before = output.read_bytes()
        result = controller.validate_template(output, plan)
        self.assertEqual((result['player_meka'], result['frames']), (109, 30))
        self.assertEqual((result.get('enemy_meka'), result.get('map'), result.get('enemy_cpu')), (0, 68, 0))
        self.assertEqual(output.read_bytes(), before)
        for bad in [{'actor': 112}, {'frames': 29}, {'pressed': True}, {'enemy_cpu': 1},
                    {'equipment': [0] + [-1] * 13}]:
            save(**bad)
            with self.assertRaises(ValueError, msg=str(bad)):
                controller.validate_template(output, plan)

    def test_template_ui_state_preserves_a0_pages_to_the_slot_and_requires_selected_yes(self):
        policy = Path(__file__).with_name('policy.js')
        script = r'''
const assert=require('node:assert/strict');
const {backgroundTemplateEquipmentAction:equipment,backgroundReplayRowAction:row,
       backgroundTemplateSaveConfirmAllowed:confirm}=require(process.argv[1]);
const goal=[0,-1,-1,-1,-1,-1,-1,-1,-1,-1,20,1,-1,-1];
assert.deepEqual(equipment([4,5,...Array(12).fill(-1)],goal,false),{kind:'equip',slot:0,weapon:0});
assert.deepEqual(equipment([0,5,...Array(12).fill(-1)],goal,false),{kind:'clear',slot:1});
assert.deepEqual(equipment([0,...Array(13).fill(-1)],goal,false),{kind:'cleared'});
assert.deepEqual(equipment([0,...Array(13).fill(-1)],goal,true),{kind:'equip',slot:10,weapon:20});
assert.deepEqual(equipment([0,...Array(9).fill(-1),20,-1,-1,-1],goal,true),{kind:'equip',slot:11,weapon:1});
assert.equal(equipment(goal,goal,true),null);
assert.deepEqual(row(0,22),{kind:'next'});
assert.deepEqual(row(30,22),{kind:'previous'});
assert.deepEqual(row(20,22),{kind:'row',command:78,index:22,relative:2});
assert.deepEqual(row(12,22),{kind:'next'});
assert.deepEqual(row(13,22),{kind:'row',command:85,index:22,relative:9});
assert.throws(()=>row(95,22));
const good={dialogMatches:true,dialogState:2,dialogKind:0,selectedCommand:665,slotIndex:22,relative:2,expectedRelative:2,confirmationEnabled:true};
assert.equal(confirm(good),true);
for(const change of [{dialogMatches:false},{dialogState:3},{dialogKind:2},{selectedCommand:666},{slotIndex:21},{relative:3},{confirmationEnabled:false}])
  assert.equal(confirm({...good,...change}),false,JSON.stringify(change));
'''
        result = subprocess.run(['node', '-e', script, str(policy)], capture_output=True, text=True)
        self.assertEqual(result.returncode, 0, result.stderr[-2000:])

    def test_two_replay_plan_keeps_distinct_inputs_and_rejects_mixed_or_duplicate_slots(self):
        save = Path(self.directory.name) / 'docs/GIGA/BALDRSKY_DIVEX/Save'
        save.mkdir(parents=True)
        first = save / 'Replay024.dat'
        second = save / 'Replay025.dat'
        first.write_bytes(self.path.read_bytes())
        original = controller.parse_replay(first.read_bytes())
        inputs = bytearray(original.blocks[2].decoded)
        struct.pack_into('<II', inputs, 44 * 8, 0x100, 0x100)
        def block(raw):
            compressed = zlib.compress(raw)
            return struct.pack('<II', len(raw), len(compressed)) + compressed
        second.write_bytes(first.read_bytes()[:8] + original.blocks[0].encoded + original.blocks[1].encoded + block(inputs))
        before = [first.read_bytes(), second.read_bytes()]
        plan = controller.make_batch_plan([first, second])
        self.assertEqual([r['replay_slot'] for r in plan['rounds']], [24, 25])
        self.assertNotEqual(plan['rounds'][0]['input_sha256'], plan['rounds'][1]['input_sha256'])
        self.assertEqual([first.read_bytes(), second.read_bytes()], before)
        self.assertGreaterEqual(plan['rounds'][0]['play_timeout_ms'], 720 * 1000 / 60)
        with self.assertRaises(ValueError):
            controller.make_batch_plan([first, first])
        struct.pack_into('<II', inputs, 45 * 8, 0x400, 0x400)
        second.write_bytes(first.read_bytes()[:8] + original.blocks[0].encoded + original.blocks[1].encoded + block(inputs))
        with self.assertRaisesRegex(ValueError, 'identity changed'):
            controller.script_for_case(Path(self.directory.name) / 'game/not-launched.exe', first, plan)
        seed = bytearray(original.blocks[1].decoded)
        struct.pack_into('<I', seed, 4, 109)
        second.write_bytes(first.read_bytes()[:8] + original.blocks[0].encoded + block(seed) + block(inputs))
        with self.assertRaises(ValueError):
            controller.make_batch_plan([first, second])
        struct.pack_into('<I', seed, 4, 112)
        struct.pack_into('<I', seed, 24, 3)
        second.write_bytes(first.read_bytes()[:8] + original.blocks[0].encoded + block(seed) + block(inputs))
        with self.assertRaisesRegex(ValueError, 'stopped enemy CPU'):
            controller.make_batch_plan([first, second])

    def test_batch_waits_for_seal_and_exit_and_only_completes_after_second_round(self):
        policy = Path(__file__).with_name('policy.js')
        script = r'''
const assert=require('node:assert/strict');
const {BackgroundReplayBatch:Batch}=require(process.argv[1]);
const rounds=[{round_id:1,replay_slot:24,frames:120,play_timeout_ms:17000},{round_id:2,replay_slot:25,frames:120,play_timeout_ms:17000}];
const clean={player:{active:-1,control:0,heatRaw:12},target:{active:-1,control:0},tama:0,script:0};
let frame=0;
const batch=new Batch(rounds,0);
const step=(extra={})=>batch.step({now:++frame*16,frame,nativeBusy:false,speed:1,loop:0,loopPending:0,
  trainingReady:true,canRecord:true,canExit:true,flagsExited:false,recordingReady:false,armed:false,sealed:null,...extra});
assert.equal(step({flagsExited:true}).command,155);
assert.equal(step({recordingReady:true}).loadSlot,24);
assert.equal(step({armed:true}).kind,'started');
assert.equal(step({counter:120,active:0}),null,'STOP before final simulation seal cannot finish the round');
assert.equal(step({sealed:{roundId:1},naturalEnd:clean}).kind,'terminal');
assert.equal(step().command,167);
assert.equal(step(),null,'the next replay must wait for real exit');
const first=step({flagsExited:true,exitClean:true});
assert.equal(first.kind,'round_complete');assert.equal(first.final,false);assert.equal(batch.results.length,1);
assert.equal(step({flagsExited:true}).command,155);
assert.equal(step({recordingReady:true}).loadSlot,25);
step({armed:true});step({sealed:{roundId:2},naturalEnd:clean});assert.equal(step().command,167);
const second=step({flagsExited:true,exitClean:true});
assert.equal(second.final,true);assert.equal(batch.stage,'complete');assert.equal(batch.results.length,2);
'''
        result = subprocess.run(['node','-e',script,str(policy)],capture_output=True,text=True)
        self.assertEqual(result.returncode,0,result.stderr[-2500:])

    def test_batch_keeps_unclosed_natural_state_even_when_exit_cleans_objects(self):
        policy = Path(__file__).with_name('policy.js')
        script = r'''
const assert=require('node:assert/strict');
const {BackgroundReplayBatch:Batch}=require(process.argv[1]);
const batch=new Batch([{round_id:1,replay_slot:24,frames:120,play_timeout_ms:17000},{round_id:2,replay_slot:25,frames:120,play_timeout_ms:17000}],0);
let frame=0;const step=(extra={})=>batch.step({now:++frame*16,frame,nativeBusy:false,speed:1,loop:0,loopPending:0,
 trainingReady:true,canRecord:true,canExit:true,flagsExited:false,...extra});
step({flagsExited:true});step({recordingReady:true});step({armed:true});
step({sealed:{roundId:1},naturalEnd:{player:{active:-1,control:0},target:{active:-1,control:0},tama:2,script:0}});
assert.equal(step().command,167);
const result=step({flagsExited:true,exitClean:true});
assert.equal(result.final,false);assert.equal(result.result.naturallyClosed,false);
assert.equal(result.result.naturalEnd.tama,2);assert.equal(batch.stage,'failed');
assert.throws(()=>step({flagsExited:true}),/unclosed/);
const other=new Batch(batch.rounds,0);
assert.throws(()=>other.step({now:1,frame:1,speed:2,loop:0,loopPending:0}),/1x/);
'''
        result = subprocess.run(['node','-e',script,str(policy)],capture_output=True,text=True)
        self.assertEqual(result.returncode,0,result.stderr[-2500:])

    def test_batch_arms_after_native_initialization_for_sync_and_async_map_loads(self):
        policy = Path(__file__).with_name('policy.js')
        script = r'''
const assert=require('node:assert/strict');
const {BackgroundReplayBatch:Batch}=require(process.argv[1]);
const rounds=[{round_id:1,replay_slot:24,replay_sha256:'1'.repeat(64),frames:120,play_timeout_ms:17000},
 {round_id:2,replay_slot:25,replay_sha256:'2'.repeat(64),frames:120,play_timeout_ms:17000}];
function loading() {
 const batch=new Batch(rounds,0);let frame=0;
 const step=(extra={})=>batch.step({now:++frame*16,frame,nativeBusy:false,speed:1,loop:0,loopPending:0,
   trainingReady:true,canRecord:true,canExit:true,flagsExited:false,armed:false,...extra});
 assert.equal(batch.initializationReturned({active:1,counter:0},()=>{throw Error('unplanned init armed');}),false);
 step({flagsExited:true});step({recordingReady:true});
 batch.loadEntered(24,'1'.repeat(64));return {batch,step};
}
const async=loading();let arms=0;
// A different map returns from load with no active replay; no NativeRunning remains.
assert.equal(async.step({active:0,counter:0}),null);
assert.equal(async.batch.initializationReturned({active:0,counter:0,nativeRunning:0},()=>arms++),false);
assert.equal(arms,0);assert.equal(async.batch.stage,'loading');
assert.equal(async.batch.initializationReturned({active:1,counter:0,nativeRunning:0},pending=>{
 assert.equal(pending.replaySha256,'1'.repeat(64));assert.equal(pending.roundId,1);arms++;
}),true);
assert.equal(async.step({armed:true}).kind,'started');
assert.equal(async.batch.initializationReturned({active:1,counter:0},()=>arms++),false);assert.equal(arms,1);
const sync=loading();let syncArms=0;
// Same-map initialization returns while the file can still be open in the outer load.
assert.equal(sync.batch.initializationReturned({active:1,counter:0,nativeRunning:1},pending=>{
 assert.equal(pending.replaySlot,24);assert.equal(pending.replaySha256,'1'.repeat(64));syncArms++;
}),true);
assert.equal(sync.step({armed:true}).kind,'started');assert.equal(syncArms,1);
const late=loading();
assert.throws(()=>late.batch.initializationReturned({active:1,counter:1},()=>{throw Error('late arm executed');}),/counter zero/);
const wrong=new Batch(rounds,0);wrong.stage='loading';
assert.throws(()=>wrong.loadEntered(25,'1'.repeat(64)),/identity/);
assert.throws(()=>wrong.loadEntered(24,'2'.repeat(64)),/identity/);
'''
        result = subprocess.run(['node','-e',script,str(policy)],capture_output=True,text=True)
        self.assertEqual(result.returncode,0,result.stderr[-2500:])

    def test_host_requires_both_sealed_rounds_and_does_not_accept_missing_events(self):
        rounds = [dict(round_id=i, replay_slot=23+i, frames=120, replay_sha256=str(i)*64,
                       input_sha256='a'*64, seed_sha256='b'*64) for i in (1, 2)]
        plan = {'mode': 'replay_batch', 'rounds': rounds}
        state = {}
        apply = lambda payload: runtime_session.apply_background_batch_event(state, payload, plan)
        results = []
        for item in rounds:
            number = item['round_id']
            epoch = {'startTick': number*200, 'startCounter': 0, 'player': '0x100', 'consumer': '0x200'}
            identity = dict(roundId=number, replaySlot=item['replay_slot'], replaySha256=item['replay_sha256'],
                            inputSha256=item['input_sha256'], seedSha256=item['seed_sha256'])
            apply(dict(type='replay_round_armed', epoch=epoch, **identity))
            apply(dict(type='combat_damage', roundId=number, roundEventSeq=1, damage=81))
            sealed = dict(**identity, epoch=epoch, terminal=dict(tick=number*200+120, counter=120,
                          player='0x100', consumer='0x200', active=0), inputFrames=120, eventCount=1, valid=True)
            apply(dict(type='replay_round_sealed', **sealed))
            result = dict(roundId=number, replaySlot=item['replay_slot'], observer=sealed,
                          naturalEnd={'player': {'active': -1, 'control': 0}, 'target': {'active': -1, 'control': 0},
                                      'tama': 0, 'script': 0}, naturallyClosed=True, lifecycleExited=True)
            with self.assertRaises(ValueError):
                apply(dict(type='background_round_complete', **{**result, 'replaySlot': 99}))
            results.append(result)
            apply(dict(type='background_round_complete', **result))
            if number == 1:
                self.assertFalse(state.get('background_complete', False))
                with self.assertRaises(ValueError):
                    apply(dict(type='background_complete', rounds=list(results)))
        apply(dict(type='background_complete', rounds=results))
        self.assertTrue(state['background_complete'])
        broken = {}
        runtime_session.apply_background_batch_event(broken, dict(type='replay_round_armed',
            roundId=1, replaySlot=24, replaySha256='1'*64, inputSha256='a'*64, seedSha256='b'*64,
            epoch={'startTick': 200, 'startCounter': 0, 'player': '0x100', 'consumer': '0x200'}), plan)
        with self.assertRaises(ValueError):
            runtime_session.apply_background_batch_event(broken, dict(type='combat_damage', roundId=1, roundEventSeq=2), plan)

    def test_com_alias_policy_rejects_notify_unknown_and_unregistered_objects(self):
        policy = Path(__file__).with_name('policy.js')
        script = r'''
const assert=require('node:assert/strict');
const {backgroundBufferQueryAllowed:allowed}=require(process.argv[1]);
assert.equal(allowed(true,'830721b0cd89d011af0800a0c925cd16'),false,'Notify is not a buffer');
assert.equal(allowed(true,'0000000000000000c000000000000046'),false,'IUnknown has no buffer vtable');
assert.equal(allowed(false,'49a425682475824d920f50e36ab3ab1e'),false,'shared QI address is not an object identity');
assert.equal(allowed(true,'49a425682475824d920f50e36ab3ab1e'),true);
assert.equal(allowed(true,'85fa9a278149ce11a5210020af0be560'),true);
'''
        result = subprocess.run(['node','-e',script,str(policy)],capture_output=True,text=True)
        self.assertEqual(result.returncode, 0, result.stderr[-2000:])

    def test_virtual_confirm_is_confined_to_the_normal_title_selector(self):
        policy = Path(__file__).with_name('policy.js')
        script = r'''
const assert=require('node:assert/strict');
const {backgroundTitleConfirmAllowed:allowed}=require(process.argv[1]);
const good={uiState:1,selectorMatches:true,visible:true,objectId:80,alreadyConfirmed:false};
assert.equal(allowed(good),true);
for(const change of [{uiState:128},{selectorMatches:false},{visible:false},{objectId:81},{alreadyConfirmed:true}])
  assert.equal(allowed({...good,...change}),false,JSON.stringify(change));
'''
        result = subprocess.run(['node','-e',script,str(policy)],capture_output=True,text=True)
        self.assertEqual(result.returncode, 0, result.stderr[-2000:])

    def test_failed_hook_installation_remains_retryable(self):
        policy = Path(__file__).with_name('policy.js')
        script = r'''
const assert=require('node:assert/strict');
const {backgroundAttachOnce:install}=require(process.argv[1]);
const registry=new Set(),listeners=[];let attempts=0;
assert.throws(()=>install(registry,listeners,'play',()=>{attempts++;throw Error('not installed');}));
assert.equal(registry.has('play'),false);
assert.equal(install(registry,listeners,'play',()=>{attempts++;return 'actual listener';}),true);
assert.equal(install(registry,listeners,'play',()=>{throw Error('duplicate');}),false);
assert.equal(attempts,2);assert.deepEqual(listeners,['actual listener']);
'''
        result = subprocess.run(['node','-e',script,str(policy)],capture_output=True,text=True)
        self.assertEqual(result.returncode, 0, result.stderr[-2000:])


if __name__ == '__main__':
    unittest.main()
