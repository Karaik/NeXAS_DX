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
