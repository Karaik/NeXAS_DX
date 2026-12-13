"""Headless contracts for passive voice observations; no game or native calls."""
import json
import hashlib
from pathlib import Path
import struct
import subprocess
import sys
import tempfile
import unittest
from unittest.mock import patch

TOOLS = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(TOOLS))
from bhe_background_test import controller
from bhe_runtime_observer import (profile_for_exe, SECOND_COMPATIBILITY_EXE_SHA256,
                                  EIGHT_TRAINING_EXE_SHA256, LEVIATHAN_EXE_SHA256, TRIO_GEAR_EXE_SHA256)
from bhe_runtime_session import PROJECT_ROOT, check_no_links


HARNESS = r'''
const assert=require('node:assert/strict'),{createVoiceProbe}=require(process.argv[1]);
const memory=new Map(),reads=[],ranges=[],events=[];
class P {
 constructor(value){this.value=Number(value)>>>0;}
 add(offset){return new P(this.value+offset);}
 toUInt32(){return this.value;} toString(){return '0x'+this.value.toString(16);}
 isNull(){return this.value===0;} equals(other){return this.value===other.value;}
 readU32(){reads.push(this.value);if(!memory.has(this.value))throw Error('unmapped '+this);return memory.get(this.value)>>>0;}
 readS32(){return this.readU32()|0;} readPointer(){return new P(this.readU32());}
}
const p=value=>new P(value),put=(address,value)=>memory.set(address,value>>>0);
function range(base,size){ranges.push([base,base+size]);}
function actor(base,meka) {
 range(base,0x2000);range(base+0x4000,0x100);range(base+0x5000,0x100);range(base+0x6000,24);
 for(const [offset,value] of [[0,0x7f12ac],[0x158c,0],[0x158,base+0x4000],[0x1590,5],[0x1594,1],
  [0x15b8,120],[0x15bc,39],[0x15c0,0],[0x15c4,0],[0x18dc,-1],[0x1834,base+0x5000],
  [0x1970,4],[0x18a4,meka],[0x1558,base+0x6000]]) put(base+offset,value);
 put(base+0x402c,meka);put(base+0x50d8,0x90000);
 for(let i=0;i<6;i++) put(base+0x6000+i*4,i===5?0xabcdef80:-1);
 return p(base);
}
range(0x90000,0x100);put(0x9003c,0);put(0x90040,0);put(0x90044,0);put(0x90048,-1);
const a27=actor(0x10000,27),a29=actor(0x20000,29),a0=actor(0x30000,0);
function invocation(receiver,args,esi=receiver,caller=0x6109ac) {
 const stack=0xa0000;range(stack,0x100);put(stack,caller);
 args.forEach((value,index)=>put(stack+4+index*4,value));
 return {context:{ecx:receiver,esi,esp:p(stack)},returnAddress:p(caller),threadId:17};
}
const env={global:p,pointer:p,canRead:(address,size)=>ranges.some(([a,b])=>address.value>=a&&address.value+size<=b),
 clock:()=>({tick:31,recordCounter:23,stageRow:6,stageRank:16,gameMode:6}),
 emit:(type,fields)=>events.push({type,...fields})};
const probe=createVoiceProbe(env),ofType=type=>events.filter(event=>event.type===type);
'''


class VoiceTests(unittest.TestCase):
    def managed_image(self, builds, package):
        root = check_no_links(PROJECT_ROOT / 'target' / builds)
        receipt = root / 'latest.json'
        if not receipt.is_file():
            self.skipTest(f'No managed {package} build')
        image = check_no_links(json.loads(check_no_links(receipt).read_bytes())['exe'])
        self.assertEqual(image.parents[2], root)
        self.assertEqual(image.parts[-2:], (package, 'BaldrSky.exe'))
        return image

    def test_report_requires_matching_loaded_sample_and_muted_directsound_result(self):
        from bhe_background_test.voice_report import summarize
        clips = [{'audio': 'Tooru0101A.ogg', 'bank': 'TOORU.DAT', 'afs': 435},
                 {'audio': 'Tooru0111.ogg', 'bank': 'TOORU2.DAT', 'afs': 455}]
        event = dict(actor={'meka': 10, 'skill': 12}, group=41, voiceNo=0, playSeq=6,
                     sample='0x3000', fileName='Tooru0101A', tick=200)
        load = dict(event, type='background_voice_clip', loaded=True)
        play = dict(event, type='background_voice_audio', hresult=0, volume=-10000)
        events = [load, play, dict(play, hresult=-1), dict(play, playSeq=7),
                  dict(load, fileName='Kou_a0101', playSeq=8)]
        result = summarize(clips, [('case', events)])
        self.assertEqual(result['clips'][0]['plays'], 1)
        self.assertEqual(result['clips'][0]['failed'], 1)
        self.assertEqual(result['clips'][1]['plays'], 0)
        self.assertEqual(result['clips'][1]['status'], 'unverified')
        self.assertEqual(result['unexpectedFiles'], ['Kou_a0101'])
        self.assertEqual(result['unmatchedAudio'], 1)

    def test_second_compatibility_profile_matches_the_managed_trio_and_rejects_drift(self):
        previous = self.managed_image('bfe-trio-builds', 'trio')
        current = self.managed_image('bfe-second-builds', 'second')
        original = profile_for_exe(previous, observe_combat=True)
        actual = profile_for_exe(current, observe_combat=True)
        self.assertEqual(original['exeSha256'], TRIO_GEAR_EXE_SHA256)
        self.assertEqual(actual, dict(original, exeSha256=SECOND_COMPATIBILITY_EXE_SHA256))
        image = bytearray(current.read_bytes())
        image[0x54118] ^= 1
        with patch.object(Path, 'read_bytes', return_value=bytes(image)), self.assertRaisesRegex(ValueError, 'SHA256'):
            profile_for_exe(current, observe_combat=True)

    def test_eight_actor_profile_retains_trio_sites_and_rejects_changes(self):
        baseline = self.managed_image('bfe-trio-builds', 'trio')
        current = self.managed_image('bfe-eight-builds', 'eight')
        original = profile_for_exe(baseline, observe_combat=True)
        actual = profile_for_exe(current, observe_combat=True)
        self.assertEqual(original['exeSha256'], TRIO_GEAR_EXE_SHA256)
        self.assertIn(actual["exeSha256"], (LEVIATHAN_EXE_SHA256, EIGHT_TRAINING_EXE_SHA256))
        self.assertEqual(actual, dict(original, exeSha256=actual["exeSha256"]))
        image = bytearray(current.read_bytes())
        image[0x540A2] ^= 1
        with patch.object(Path, 'read_bytes', return_value=bytes(image)), self.assertRaisesRegex(ValueError, 'SHA256'):
            profile_for_exe(current, observe_combat=True)

    def test_exact_trio_executable_keeps_the_same_passive_observation_sites(self):
        baseline = self.managed_image('bfe-playable-builds', 'tooru')
        image = bytearray(baseline.read_bytes())
        if hashlib.sha256(image).hexdigest() != '41a12d188d90b085908833b9482abe132f265926131f4d0936ab2871feac924b':
            self.skipTest('Expected the verified Tooru build')
        original = profile_for_exe(baseline, observe_combat=True)
        # In-memory fixture mirrors TrioVoiceEligibility, never written or launched.
        image[0x3D93E4:0x3D93F0] = bytes.fromhex('83f84174078d70b4d1ee7508')
        image[0x3D93F8:0x3D9400] = bytes.fromhex('83e867e952ffffff')
        image[0x3D9352:0x3D9360] = bytes.fromhex('83f8180f831a2ee3ffe990000000')
        self.assertEqual(hashlib.sha256(image).hexdigest(), '59153a150a8915e819860b8ec702d6e772673c1edd363159b5edc08f72917950')
        with patch.object(Path, 'read_bytes', return_value=bytes(image)):
            self.assertEqual(profile_for_exe(baseline, observe_combat=True)['hooks'], original['hooks'])
        image[0x3D9351] ^= 1
        with patch.object(Path, 'read_bytes', return_value=bytes(image)), self.assertRaises(ValueError):
            profile_for_exe(baseline, observe_combat=True)

    def test_exact_tooru_executable_keeps_observer_profile_and_rejects_other_changes(self):
        baseline = self.managed_image('bfe-playable-builds', 'tooru')
        image = bytearray(baseline.read_bytes())
        struct.pack_into('<I', image, 0x20C1A8, 0x7D9FF0)
        if hashlib.sha256(image).hexdigest() != '41a12d188d90b085908833b9482abe132f265926131f4d0936ab2871feac924b':
            self.skipTest('Not the verified December BHE build')
        with patch.object(Path, 'read_bytes', return_value=bytes(image)):
            profile_for_exe(baseline, observe_combat=True)
        image[0x20C1A4] ^= 1
        with patch.object(Path, 'read_bytes', return_value=bytes(image)):
            with self.assertRaises(ValueError):
                profile_for_exe(baseline, observe_combat=True)

    def node(self, body):
        path = Path(__file__).with_name('voice.js')
        self.assertTrue(path.is_file(), 'Missing passive voice probe')
        result = subprocess.run(['node', '-e', HARNESS + body, str(path)], capture_output=True, text=True)
        self.assertEqual(result.returncode, 0, result.stderr[-3500:])

    def test_requests_keep_original_args_queue_before_after_and_rejected_gate_chain(self):
        self.node(r'''
const original=[-1,60,3,4,5,0x12340001,0xabcd0001],request=invocation(a27,original);
probe.voice_request.onEnter.call(request);
const gate=invocation(a27,[0xa0014]);probe.voice_gate.onEnter.call(gate);
gate.context.ecx=p(0);probe.voice_gate.onLeave.call(gate,p(0x12345600));
put(0x16000,7);put(0x16004,60);put(0x16008,3);put(0x1600c,4);put(0x16010,5);put(0x16014,0xabcdef01);
request.context.ecx=p(0);probe.voice_request.onLeave.call(request,p(0x16000));
const entered=ofType('background_voice_request').find(e=>e.phase==='enter');
const left=ofType('background_voice_request').find(e=>e.phase==='leave');
assert.deepEqual(entered.argsRaw,original.map(v=>v>>>0));
assert.equal(entered.actor.meka,27);assert.equal(left.actor.actor,a27.toString());
assert.equal(entered.request.wordsRaw[5],0xabcdef80);assert.equal(left.request.wordsRaw[5],0xabcdef01);
const rejected=ofType('background_voice_gate').find(e=>e.phase==='leave');
assert.equal(rejected.originalAL,0);assert.equal(rejected.requestSeq,entered.requestSeq);
assert.equal(rejected.before.defaultGroup,-1);assert.equal(left.request.wordsRaw[0],7);
for(let i=0;i<2;i++) {const call=invocation(a27,original);probe.voice_request.onEnter.call(call);probe.voice_request.onLeave.call(call,p(0));}
assert.equal(ofType('background_voice_request').filter(e=>e.phase==='enter').length,3,'do not deduplicate rejected/repeated requests');
''')

    def test_gate_resolves_owner_independently_and_retains_entry_pointers_on_leave(self):
        self.node(r'''
const child=p(0x50000);range(0x50000,0x2000);put(0x50000,0x123456);put(0x5158c,1);put(0x514c4,a29.value);
const call=invocation(child,[0xa0014]);probe.voice_gate.onEnter.call(call);
put(a29.value+0x1970,-1);call.context.ecx=a0;probe.voice_gate.onLeave.call(call,p(0xffffff01));
const pair=ofType('background_voice_gate');assert.equal(pair.length,2);
assert.equal(pair[0].owner.actor,a29.toString());assert.equal(pair[0].before.voiceChoice,4);
assert.equal(pair[1].owner.actor,a29.toString());assert.equal(pair[1].after.voiceChoice,-1);
assert.equal(pair[1].originalAL,1);assert.equal(pair[0].before.state18a4,29);
''')

    def test_dispatch_original_stack_indices_and_null_lookup_do_not_claim_table_owner(self):
        self.node(r'''
const dispatch=invocation(p(0x90000),[a29.value,0,-1,3,0,100,0],a27);
probe.voice_dispatch.onEnter.call(dispatch);
const lookup=invocation(p(0x90000),[-1,3,0],a27,0x65c03e);
probe.voice_lookup.onEnter.call(lookup);lookup.context.ecx=p(0);probe.voice_lookup.onLeave.call(lookup,p(0));
probe.voice_dispatch.onLeave.call(dispatch);
const d=ofType('background_voice_dispatch')[0],l=ofType('background_voice_lookup').find(e=>e.phase==='leave');
assert.deepEqual(d.argsRaw,[a29.value,0,0xffffffff,3,0,100,0]);
assert.equal(d.row,-1);assert.equal(d.category,3);assert.equal(d.ordinal,0);
assert.equal(d.esiActorCandidate.actor,a27.toString());assert.equal(d.arg0ActorCandidate.actor,a29.toString());
assert.equal(d.actorAssociation,'candidates_only');assert.equal(l.dispatchSeq,d.dispatchSeq);
assert.equal(l.returnedNull,true);assert.equal(l.returnedPointer,'0x0');
assert.equal(reads.includes(0),false,'NULL result must never be dereferenced');
''')

    def test_invalid_row_and_category_never_dereference_lower_table_layers(self):
        self.node(r'''
range(0x91000,4);put(0x9003c,0x91000);put(0x90040,0x91004);put(0x90044,0x91004);put(0x91000,0x92000);
range(0x92000,0x20);put(0x92014,0x93000);put(0x92018,0x93018);put(0x9201c,0x93018);
range(0x93000,24);put(0x9300c,0x94000);put(0x93010,0x94004);put(0x93014,0x94004);range(0x94000,4);put(0x94000,0x95000);
function dispatch(row,category,ordinal) {reads.length=0;const call=invocation(p(0x90000),[a27.value,0,row,category,ordinal,100,0],a27);
 probe.voice_dispatch.onEnter.call(call);probe.voice_dispatch.onLeave.call(call);return ofType('background_voice_dispatch').at(-1);}
assert.equal(dispatch(-1,0,0).table.rowValid,false);assert.equal(reads.includes(0x91000),false);
assert.equal(dispatch(1,0,0).table.rowValid,false);assert.equal(reads.includes(0x91000),false);
assert.equal(dispatch(0,-1,0).table.categoryValid,false);assert.equal(reads.includes(0x9300c),false);
assert.equal(dispatch(0,1,0).table.categoryValid,false);assert.equal(reads.includes(0x9300c),false);
assert.equal(dispatch(0,0,-1).table.ordinalValid,false);assert.equal(reads.includes(0x94000),false);
assert.equal(dispatch(0,0,9).table.ordinalValid,false);assert.equal(reads.includes(0x94000),false);
''')

    def test_heap_argument_candidate_is_cast_without_module_relocation(self):
        self.node(r'''
const strict=createVoiceProbe({...env,global:address=>{assert.equal(address,0x7f12ac);return p(address);}});
const call=invocation(p(0x90000),[a29.value,0,-1,0,0,0,0],a27);
strict.voice_dispatch.onEnter.call(call);strict.voice_dispatch.onLeave.call(call);
assert.equal(ofType('background_voice_dispatch')[0].arg0ActorCandidate.actor,a29.toString());
''')

    def test_bad_actor_diagnostic_does_not_drop_the_raw_dispatch(self):
        self.node(r'''
put(a27.value+0x158,0);
const call=invocation(p(0x90000),[0,0,-1,0,0,0,0],a27);
assert.doesNotThrow(()=>probe.voice_dispatch.onEnter.call(call));
assert.ok(ofType('background_voice_diagnostic_error').length>0);
assert.equal(ofType('background_voice_dispatch').length,1);
probe.voice_dispatch.onLeave.call(call);
''')

    def test_diagnostic_and_send_errors_never_escape_or_mutate_game_state(self):
        self.node(r'''
const bad=invocation(p(0xdead0000),[0,0,-1,0,0,0,0],p(0));
const call=invocation(a27,[0,1,2,3,4,5,6]),before=[...memory];
assert.doesNotThrow(()=>probe.voice_dispatch.onEnter.call(bad));
assert.ok(ofType('background_voice_diagnostic_error').length>0);
assert.ok(ofType('background_voice_dispatch').length>0,'retain raw call even if table diagnostics fail');
probe.voice_dispatch.onLeave.call(bad);
const failing=createVoiceProbe({...env,emit:()=>{throw Error('send failed');},clock:()=>{throw Error('clock failed');}});
assert.doesNotThrow(()=>failing.voice_request.onEnter.call(call));
assert.doesNotThrow(()=>failing.voice_request.onLeave.call(call,p(0)));
assert.deepEqual([...memory],before);
''')

    def test_direct_and_native_playback_keep_file_identity_and_directsound_result(self):
        self.node(r'''
const tooru=actor(0x60000,10), call=invocation(tooru,[8,0,41,2,0,0]);
probe.voice_direct.onEnter.call(call);
probe.voice_direct.onLeave.call(call,p(0x66000));
const enter=ofType('background_voice_request').find(e=>e.phase==='enter');
assert.equal(enter.source,'direct');
assert.equal(enter.actor.meka,10);
assert.deepEqual(enter.argsSigned,[8,0,41,2,0,0]);
const play=invocation(p(0x70000),[tooru.value,8,41,2,0,0],tooru);
put(0x64080,0);
probe.voice_play.onEnter.call(play);
const clip=p(0x72000),shared=p(0x73000),name='Tooru0103B';
range(clip.value,0x64);range(shared.value,8);
put(clip.value+0x50,name.length);put(clip.value+0x54,15);
P.prototype.readUtf8String=function(n){assert.equal(this.value,clip.value+0x40);assert.equal(n,name.length);return name;};
put(shared.value,0x74000);
const load=invocation(clip,[]);
probe.voice_clip.onEnter.call(load);
probe.voice_clip.onLeave.call(load,shared);
assert.equal(probe.playback.current(7),null);
const active=probe.playback.current(17);
assert.equal(active.fileName,'Tooru0103B');
assert.equal(active.group,41);
assert.equal(active.voiceNo,2);
probe.playback.result(active,'0x76000',0,-10000);
probe.voice_play.onLeave.call(play,p(0x77000));
assert.equal(probe.playback.current(17),null);
const event=ofType('background_voice_audio')[0];
assert.equal(event.actor.meka,10);assert.equal(event.played,true);
assert.equal(event.fileName,name);assert.equal(event.volume,-10000);
assert.equal(ofType('background_voice_play').at(-1).playSeq,event.playSeq);
const next=invocation(p(0x70000),[tooru.value,1,41,12,0,0],tooru);
put(0x64080,0x77000);
probe.voice_play.onEnter.call(next);
probe.voice_clip.onEnter.call(load);probe.voice_clip.onLeave.call(load,shared);
probe.playback.result(probe.playback.current(17),'0x77020',-1,-10000);
probe.voice_play.onLeave.call(next,p(0));
assert.equal(ofType('background_voice_audio')[1].played,false);
assert.equal(ofType('background_voice_play').at(-1).previousTask,'0x77000');
assert.equal(ofType('background_voice_diagnostic_error').length,0);
''')

    def test_actorless_menu_voice_requires_same_dispatch_and_correct_default_group(self):
        self.node(r'''
function attempt(tableGroup,playGroup,receiver=0) {
 put(0x90000,0x7f5000);
 put(0x90048,tableGroup);
 const call=invocation(p(0x90000),[0,0,6,0,0,0,0]);
 probe.voice_dispatch.onEnter.call(call);
 const play=invocation(p(0x70000),[receiver,0,playGroup,16,0,0]);
 probe.voice_play.onEnter.call(play);
 const value=probe.playback.current(17);
 probe.voice_play.onLeave.call(play,p(0x77000));
 probe.voice_dispatch.onLeave.call(call);
 return value;
}
assert.equal(attempt(0,0),null);
assert.equal(attempt(0,41),null);
assert.equal(attempt(41,0),null);
assert.equal(attempt(41,41,a0.value),null);
const matched=attempt(41,41);
assert.equal(matched.actor,null);
assert.equal(matched.association,'menu_table');
assert.equal(matched.dispatchSeq,ofType('background_voice_dispatch').at(-1).dispatchSeq);
assert.equal(matched.voiceNo,16);
const orphan=invocation(p(0x70000),[0,0,41,16,0,0]);
probe.voice_play.onEnter.call(orphan);
assert.equal(probe.playback.current(17),null);
assert.equal(ofType('background_voice_diagnostic_error').length,0);
''')

    def test_bfe_actorless_enter_voice_is_bound_to_the_planned_table(self):
        self.node(r'''
for (const [meka,group] of [[77,42],[76,43],[65,44],[56,45],[33,46],[39,47],[53,48],[35,49]]) {
 const scoped=createVoiceProbe({...env,focusMeka:[meka],menuGroups:[group]});
 for (const [tableGroup,playGroup,match] of [[group,group,true],[41,41,false],[group,41,false],[41,group,false]]) {
   put(0x90000,0x7f5000);put(0x90048,tableGroup);
   const call=invocation(p(0x90000),[0,0,6,0,0,0,0]);
   scoped.voice_dispatch.onEnter.call(call);
   const play=invocation(p(0x70000),[0,0,playGroup,16,0,0]);
   scoped.voice_play.onEnter.call(play);
   assert.equal(scoped.playback.current(17)!==null,match);
   scoped.voice_play.onLeave.call(play,p(0x77000));
   scoped.voice_dispatch.onLeave.call(call);
 }
}
assert.equal(ofType('background_voice_diagnostic_error').length,0);
''')

    def test_voice_observation_only_runs_for_hell_or_bfe(self):
        expected = {'voice_request': 0x60CEC0, 'voice_gate': 0x60CC20,
                    'voice_dispatch': 0x65C020, 'voice_lookup': 0x65B920}
        self.assertEqual(getattr(controller, 'HELL_VOICE_ADDRESSES', None), expected)
        root = PROJECT_ROOT / 'target/bfe-tmp/voice'
        root.mkdir(parents=True, exist_ok=True)
        with tempfile.TemporaryDirectory(dir=root) as temporary:
            case = Path(temporary)
            save = case / 'docs/GIGA/BALDRSKY_DIVEX/Save'
            save.mkdir(parents=True)
            exe = case / 'game/not-launched.exe'
            image = bytearray(0x400400)
            struct.pack_into('<I', image, 0x3C, 0x80)
            struct.pack_into('<H', image, 0x86, 1)
            struct.pack_into('<H', image, 0x94, 0)
            struct.pack_into('<IIII', image, 0x98 + 8, 0x400000, 0, 0x400000, 0x400)
            for address in expected.values():
                offset = address - 0x400000 + 0x400
                image[offset:offset + 16] = bytes(range(16))
            original_read = Path.read_bytes
            def read(path):
                return bytes(image) if path == exe else original_read(path)
            with patch.object(controller, 'profile_for_exe'), patch.object(Path, 'read_bytes', read):
                hell = controller.script_for_case(exe, save / 'HellReplay003.dat', controller.make_hell_plan(save))
                training = controller.script_for_case(exe, save / 'Replay023.dat', controller.make_template_plan(save / 'Replay023.dat'))
                tooru = controller.script_for_case(exe, None, controller.make_preview_plan(10, [0], 60))
                for actor, group in ((77, 42), (76, 43), (65, 44), (56, 45), (33, 46), (39, 47), (53, 48), (35, 49)):
                    script = controller.script_for_case(exe, None, controller.make_preview_plan(actor, [0], 60))
                    cfg = json.loads(script.split('const backgroundPlan=', 1)[1].split(';\n', 1)[0])
                    self.assertEqual(cfg['bfe_voice_groups'], {str(actor): group})
                    self.assertIn('voice_play', cfg['hooks'])
            config = json.loads(hell.split('const backgroundPlan=', 1)[1].split(';\n', 1)[0])
            old = json.loads(training.split('const backgroundPlan=', 1)[1].split(';\n', 1)[0])
            for name, address in expected.items():
                self.assertEqual(config['hooks'][name], {'rva': address - 0x400000, 'expected': bytes(range(16)).hex()})
                self.assertNotIn(name, old['hooks'])
            self.assertIn('createVoiceProbe', hell)
            self.assertNotIn('createVoiceProbe', training)
            self.assertIn('createVoiceProbe', tooru)
            focused = json.loads(tooru.split('const backgroundPlan=', 1)[1].split(';\n', 1)[0])
            self.assertEqual(focused['hooks']['voice_direct']['rva'], 0x60CDF0 - 0x400000)
            self.assertEqual(focused['hooks']['voice_play']['rva'], 0x667F30 - 0x400000)
            self.assertEqual(focused['hooks']['voice_clip']['rva'], 0x6660E0 - 0x400000)


if __name__ == '__main__':
    unittest.main()
