"""Offline tests for passive condition-call observations; no game is attached."""
import sys
sys.dont_write_bytecode = True

import hashlib
from contextlib import contextmanager
import json
from pathlib import Path
import shutil
import struct
import subprocess
from types import SimpleNamespace
import unittest
from unittest.mock import patch

from test_bhe_runtime_observer import NODE_MODEL, pe_fixture
import bhe_runtime_observer as legacy

try:
    import bhe_condition_observer as observer
except ModuleNotFoundError:
    observer = None


SIGNATURES = (
    ("evaluate", 0x26EA50, "5355568bf18b46508b4e4c575033ed55"),
    ("current_hit", 0x26B0F0, "568bf18b4e5433c085c90f84ff000000"),
    ("compare", 0x26B480, "535556578bf98b774c8b46302b462c33"),
)

SETUP = r'''
const evaluator=0x100c0000, term=0x10100000, types=0x10110000;
const operands=0x10120000, vector=0x10130000, workHit=0x10140000, hitSource=0x10150000;
runtime.rpc={exports:{}};
global(0x46CDFC,evaluator);
put(base+0x46F700+0x159D,1); put(base+0x46F700+0x15A0,275);
put(unit+0x2C,107); put(player+0x18DC,22);
put(player+0x15B8,114); put(player+0x15BC,33);
put(player+0x15C0,3); put(player+0x15C4,3); put(player+0x1480,8);
put(evaluator+0x4C,term); put(evaluator+0x50,player);
put(evaluator+0x54,player); put(evaluator+0x58,enemy);
put(evaluator+0x5C,0); put(evaluator+0x60,0);
put(term+4,0); put(term+20,types); put(term+24,types+16);
[2,6,0,0].forEach((v,i)=>put(types+i*4,v));
put(term+44,operands); put(term+48,operands+4); put(operands,0); put(term+104,0);
put(player+0xC58,vector); put(player+0xC5C,vector+4); put(player+0xC60,vector+4);
put(player+0xC7C,-1); put(player+0xC88,8); put(vector,workHit);
put(workHit+4,hitSource); put(workHit+0xB4,1);
put(hitSource+0x18,1); put(hitSource+0x24,999);
function callEnter(rva,arg=0) {
  put(stack+4,arg);
  const invocation=context({ecx:evaluator,esp:stack}); invocation.threadId=7;
  hooks.get(base+rva).onEnter.call(invocation); return invocation;
}
function callLeave(rva,invocation,result=2) {
  invocation.context.ecx=ptr(0xdead0000);
  hooks.get(base+rva).onLeave.call(invocation,ptr(result));
}
function invoke(rva,arg=0,result=2) {const c=callEnter(rva,arg);callLeave(rva,c,result);}
function observations(hook) {return events.filter(x=>x.type==='condition_call'&&x.hook===hook);}
'''


class ConditionObserverTests(unittest.TestCase):
    def setUp(self):
        self.assertIsNotNone(observer, "The bounded passive condition observer is not implemented")

    def image(self):
        data=bytearray(pe_fixture())
        data.extend(b"\0"*(0x281000-len(data)))
        struct.pack_into("<I",data,0xD0,0x290000)
        struct.pack_into("<IIII",data,0x180,0x280000,0x1000,0x280000,0x200)
        for _,rva,signature in SIGNATURES:
            offset=rva-0x1000+0x200
            data[offset:offset+16]=bytes.fromhex(signature)
        return bytes(data)

    def profile(self,data=None):
        data=self.image() if data is None else bytes(data)
        with patch.object(Path,"read_bytes",return_value=data), patch.object(
                legacy,"KNOWN_EXE_SHA256",hashlib.sha256(data).hexdigest()):
            return observer.profile_for_exe(Path("memory-only.exe"))

    def run_node(self,body,*,before="",max_events=512):
        node=shutil.which("node")
        self.assertIsNotNone(node)
        profile=self.profile()
        source="const PROFILE="+json.dumps(profile)+";\n"+NODE_MODEL+SETUP+before
        source+="\nconst SOURCE="+json.dumps(observer.render_script(profile,max_events=max_events))+";\n"
        result=subprocess.run([node,"-"],input=source+body,text=True,capture_output=True,
                              cwd=Path(__file__).resolve().parents[1],timeout=15)
        self.assertEqual(result.returncode,0,result.stdout+result.stderr)

    def test_profile_pins_all_three_real_function_entries(self):
        profile=self.profile()
        self.assertEqual([(x['name'],x['rva'],x['expected']) for x in profile['hooks']],list(SIGNATURES))
        data=bytearray(self.image()); data[0x26B480-0x1000+0x200]^=1
        with self.assertRaisesRegex(ValueError,"signature"):
            self.profile(data)

    def test_unknown_image_is_rejected(self):
        with patch.object(Path,"read_bytes",return_value=self.image()):
            with self.assertRaisesRegex(ValueError,"SHA256"):
                observer.profile_for_exe(Path("unknown.exe"))

    def test_changed_image_between_profile_reads_is_rejected(self):
        original=self.image(); changed=bytearray(original); changed[0x300]^=1
        with patch.object(Path,"read_bytes",side_effect=[original,bytes(changed)]), patch.object(
                legacy,"KNOWN_EXE_SHA256",hashlib.sha256(original).hexdigest()):
            with self.assertRaisesRegex(ValueError,"changed"):
                observer.profile_for_exe(Path("changing.exe"))

    def test_cli_forwards_case_without_attaching_or_writing(self):
        with patch.object(observer,"capture",return_value=0) as capture:
            self.assertEqual(observer.main(['--case','sample','--output','read.json']),0)
            self.assertEqual(capture.call_args.kwargs.get('case_arg'),'sample')

    def test_all_runtime_signatures_precede_any_attach(self):
        self.run_node("assert.throws(()=>vm.runInNewContext(SOURCE,runtime),/signature/);assert.equal(hooks.size,0);",
                      before="signatures.set(base+0x26B480,new Array(16).fill(0));\n")

    def test_no_current_hit_observes_stale_zero_without_mutating_it(self):
        self.run_node(r'''
put(stack+4,0);const original=Array.from(memory.entries()); vm.runInNewContext(SOURCE,runtime);
invoke(0x26B0F0); invoke(0x26B480);
const a=observations('current_hit').find(x=>x.stage==='enter');
const b=observations('current_hit').find(x=>x.stage==='leave');
assert.equal(a.snapshot.hit.status,'no_current');assert.equal(a.snapshot.cacheValue,0);
assert.equal(b.snapshot.cacheValue,0);assert.equal(b.result,2);
assert.equal('hitConfirmed' in b,false);assert.deepEqual(Array.from(memory.entries()),original);
''')

    def test_valid_hit_reads_dereferenced_slot_and_decimal_source_offset(self):
        self.run_node(r'''
put(player+0xC7C,0); vm.runInNewContext(SOURCE,runtime);invoke(0x26B0F0);
const a=observations('current_hit').find(x=>x.stage==='enter').snapshot.hit;
assert.equal(a.status,'current');assert.equal(a.actor,ptr(workHit).toString());
assert.equal(a.remaining,1);assert.equal(a.originalCount,1);assert.notEqual(a.originalCount,999);
''')

    def test_invalid_current_index_is_a_gap_not_fabricated_null_hit(self):
        self.run_node(r'''
put(player+0xC7C,3);vm.runInNewContext(SOURCE,runtime);
assert.doesNotThrow(()=>invoke(0x26B0F0));
assert.ok(events.some(x=>x.type==='condition_observer_error'));
assert.equal(observations('current_hit').length,0);
''')

    def test_saved_this_and_independent_invocations_survive_clobbered_ecx(self):
        self.run_node(r'''
vm.runInNewContext(SOURCE,runtime);
const a=callEnter(0x26B0F0),b=callEnter(0x26B480);
callLeave(0x26B480,b,0);callLeave(0x26B0F0,a,2);
const left=events.filter(x=>x.type==='condition_call'&&x.stage==='leave');
assert.equal(left.length,2);assert.notEqual(left[0].callId,left[1].callId);
assert.equal(left[0].snapshot.evaluator,ptr(evaluator).toString());
assert.equal(left[0].result,0);assert.equal(left[1].result,2);
''')

    def test_foreign_owner_cache_writer_is_retained_in_bounded_history(self):
        self.run_node(r'''
put(player+0x15C0,1);put(evaluator+0x50,foreignActor);
vm.runInNewContext(SOURCE,runtime);
const a=callEnter(0x26EA50);put(evaluator+0x5C,777);callLeave(0x26EA50,a);
put(evaluator+0x50,player);put(player+0x15C0,3);invoke(0x26B0F0);
const history=events.find(x=>x.type==='condition_history').records;
assert.ok(history.some(x=>x.hook==='evaluate'&&x.stage==='leave'&&x.snapshot.owner===ptr(foreignActor).toString()&&x.snapshot.cacheValue===777));
''')

    def test_foreign_owner_during_player_window_stays_in_history_only(self):
        self.run_node(r'''
vm.runInNewContext(SOURCE,runtime);put(evaluator+0x50,foreignActor);
const a=callEnter(0x26EA50);put(evaluator+0x5C,777);callLeave(0x26EA50,a);
put(evaluator+0x50,player);invoke(0x26B0F0);
assert.equal(events.filter(x=>x.type==='condition_call'&&x.snapshot.owner===ptr(foreignActor).toString()).length,0);
assert.ok(events.filter(x=>x.type==='condition_history').some(x=>x.records.some(r=>r.snapshot.owner===ptr(foreignActor).toString())));
''')

    def test_counter_argument_one_observes_slot42_not_slot41(self):
        self.run_node(r'''
const v=0x10160000,h=0x10170000,s=0x10180000;
put(player+0xC9C,v);put(player+0xCA0,v+4);put(player+0xCA4,v+4);
put(player+0xCC0,0);put(player+0xCCC,9);put(v,h);put(h+4,s);put(h+0xB4,2);put(s+0x18,2);
vm.runInNewContext(SOURCE,runtime);invoke(0x26B0F0,1);
const hit=observations('current_hit').find(x=>x.stage==='enter').snapshot.hit;
assert.equal(hit.status,'current');assert.equal(hit.slotNumber,42);assert.equal(hit.remaining,2);
''')

    def test_zero_target_calls_cannot_be_a_complete_observation(self):
        self.assertTrue(callable(getattr(observer,'finalize_capture',None)))
        result={'complete':True,'status':'complete','events':[],
                'observerStats':{'emittedEvents':0,'droppedEvents':0,'observationErrors':0,
                                 'pendingCalls':0,'historyFlushed':False,'pairedCallsByHook':{}}}
        observer.finalize_capture(result)
        self.assertFalse(result['complete'])
        self.assertEqual(result['status'],'no_target_observations')

    def test_old_replay_calls_cannot_satisfy_the_next_replay_epoch(self):
        self.run_node(r'''
put(base+0x46F700+0x15A0,275);vm.runInNewContext(SOURCE,runtime);
invoke(0x26EA50);invoke(0x26B0F0);invoke(0x26B480);
assert.equal(events.filter(x=>x.type==='condition_call').length,0);
put(base+0x46F700+0x15A0,0);global(0x479A5C,200);
runtime.rpc.exports.arm(200,0);put(player+0x15C0,1);
invoke(0x26EA50);invoke(0x26B0F0);invoke(0x26B480);
const stats=runtime.rpc.exports.stats();
assert.equal(stats.pairedCallsByHook.evaluate,0);
assert.equal(stats.pairedCallsByHook.current_hit,0);
assert.equal(stats.pairedCallsByHook.compare,0);
''')

    def test_frida_unload_and_detach_stay_inside_case_temp_environment(self):
        inside=[False]; stored=[]; callback=[None]
        @contextmanager
        def environment(case):
            inside[0]=True
            try: yield case
            finally: inside[0]=False
        class Script:
            exports_sync=SimpleNamespace(stats=lambda:{'emittedEvents':1,'droppedEvents':0,
                'observationErrors':0,'pendingCalls':0,'historyFlushed':False,'pairedCallsByHook':{}})
            def on(self,event,handler): callback[0]=handler
            def load(self): callback[0]({'type':'send','payload':{'type':'condition_observer_ready'}},None)
            def unload(self): self_check.assertTrue(inside[0],"unload escaped case TEMP")
        class Session:
            def on(self,*args): pass
            def create_script(self,*args,**kwargs):return Script()
            def detach(self): self_check.assertTrue(inside[0],"detach escaped case TEMP")
        class Process:
            def __enter__(self):return self
            def __exit__(self,*args):pass
            def require_live_identity(self):pass
            def read(self,*args):raise AssertionError('Unexpected raw read')
        self_check=self
        from unittest.mock import MagicMock
        destination=MagicMock();destination.exists.return_value=False
        case=Path(__file__).resolve().parents[1]/'target/bhe-playable-runtime/offline'
        identity={'pid':123,'image':str(case/'game/BaldrSky.exe')}
        with patch.object(observer,'load_case',return_value=(case,identity)), \
             patch.object(observer,'output_path',return_value=destination), \
             patch.object(observer,'profile_for_exe',return_value={}), \
             patch.object(observer,'render_script',return_value='offline'), \
             patch.object(observer,'NativeProcess',return_value=Process()), \
             patch.object(observer,'case_temp_environment',side_effect=environment), \
             patch.object(observer,'markers',side_effect=[(1,0,0x10000,1),(2,800,0x10000,0)]), \
             patch.object(observer,'read_case_state',return_value={'process':identity}), \
             patch.object(observer,'require_running_state'), patch.object(observer,'verify_identity'), \
             patch.object(observer,'write_exclusive',side_effect=lambda p,v,**kw:stored.append(v)), \
             patch.dict(sys.modules,{'frida':SimpleNamespace(attach=lambda pid:Session())}):
            observer.capture('offline','offline.json',wait_seconds=1,play_seconds=1)
        self.assertNotIn('unloadError',stored[0])
        self.assertNotIn('detachError',stored[0])
        self.assertFalse(inside[0])

    def test_inactive_replay_and_outside_focus_do_not_emit_calls(self):
        self.run_node(r'''
put(base+0x46F700+0x159D,0);vm.runInNewContext(SOURCE,runtime);invoke(0x26B0F0);
put(base+0x46F700+0x159D,1);put(player+0x1480,13);invoke(0x26B0F0);
assert.equal(events.filter(x=>x.type==='condition_call').length,0);
''')

    def test_event_budget_is_bounded_and_drops_are_reported(self):
        self.run_node(r'''
vm.runInNewContext(SOURCE,runtime);for(let n=0;n<20;n++)invoke(0x26B480);
assert.ok(events.length<=4);assert.ok(runtime.rpc.exports.stats().droppedEvents>0);
''',max_events=4)

    def test_script_has_no_game_calls_writes_exception_changes_or_replacements(self):
        source=observer.render_script(self.profile())
        for token in ['NativeFunction','NativeCallback','Memory.','.write','Interceptor.replace','setExceptionHandler','retval.replace']:
            self.assertNotIn(token,source)


if __name__=='__main__':
    unittest.main()
