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
