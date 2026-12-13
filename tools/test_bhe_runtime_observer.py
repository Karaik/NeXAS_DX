"""Offline observer contracts. Node simulates memory; no game or Frida is used."""

import sys
sys.dont_write_bytecode = True

import hashlib
import inspect
import json
from pathlib import Path
import shutil
import struct
import subprocess
import unittest
from unittest.mock import patch

import bhe_runtime_session as harness

try:
    import bhe_runtime_observer as observer
except ModuleNotFoundError:
    observer = None


def pe_fixture():
    data = bytearray(0x231000)
    data[:2] = b"MZ"
    struct.pack_into("<I", data, 0x3C, 0x80)
    data[0x80:0x84] = b"PE\0\0"
    struct.pack_into("<HH", data, 0x84, 0x14C, 1)
    struct.pack_into("<H", data, 0x94, 0xE0)
    struct.pack_into("<H", data, 0x98, 0x10B)
    struct.pack_into("<I", data, 0xB4, 0x400000)
    struct.pack_into("<I", data, 0xD0, 0x240000)
    struct.pack_into("<IIII", data, 0x180, 0x230000, 0x1000, 0x230000, 0x200)
    for rva in (0x1FE030, 0x220A6C, 0x1FF58F, 0x21CC30):
        offset = rva - 0x1000 + 0x200
        data[offset:offset + 16] = b"\x90" * 16
    offset = 0x220A6C - 0x1000 + 0x200
    data[offset:offset + 6] = bytes.fromhex("89be38180000")
    offset = 0x0C2600 - 0x1000 + 0x200
    data[offset:offset + 10] = bytes.fromhex("568bf180be9d15000000")
    return bytes(data)


NODE_MODEL = r'''
const assert = require('node:assert/strict');
const vm = require('node:vm');
const events = [], hooks = new Map(), memory = new Map(), signatures = new Map();
const base = 0x400000, player = 0x10000000, enemy = 0x10010000;
const preview = 0x10020000, descriptor = 0x10030000, unit = 0x10040000, stack = 0x10050000;
const manager = 0x10060000, staleManager = 0x10070000, foreignActor = 0x10080000;
const replay = 0x10090000, input = 0x100A0000, otherReplay = 0x100B0000;
let unreadable = null, sendFails = false;
class Pointer {
  constructor(value) { this.value = Number(value); }
  add(value) { return new Pointer(this.value + Number(value)); }
  sub(value) { return new Pointer(this.value - Number(value.value ?? value)); }
  equals(value) { return this.value === value.value; }
  isNull() { return this.value === 0; }
  toString() { return '0x' + this.value.toString(16); }
  toInt32() { return this.value | 0; }
  toUInt32() { return this.value >>> 0; }
  readU8() { return this.readU32() & 255; }
  readU32() { if(this.value === unreadable) throw Error('simulated unreadable'); return (memory.get(this.value) ?? 0) >>> 0; }
  readS32() { return this.readU32() | 0; }
  readPointer() { return new Pointer(this.readU32()); }
  readByteArray(length) {
    const bytes = signatures.get(this.value);
    if (!bytes || bytes.length !== length) throw Error('missing signature memory');
    return Uint8Array.from(bytes).buffer;
  }
}
const ptr = value => new Pointer(value);
const put = (address, value) => memory.set(address, value);
const global = (rva, value) => put(base + rva, value);
function reset() {
  memory.clear();
  global(0x46CD23, 1); global(0x46CD54, 113); global(0x46CE14, preview);
  global(0x46CF88, player); global(0x479A5C, 100); global(0x46CE8C, 0); global(0x46CEA8, 0);
  put(stack + 4, descriptor); put(descriptor, 30); put(descriptor + 4, 0);
  put(preview + 0x108, 1); put(preview + 0x144, enemy); put(preview + 0x150, descriptor);
  put(player + 0x158, unit); put(unit + 0x2C, 113);
  put(enemy + 0x158, unit); put(player + 0x18DC, 30); put(enemy + 0x18DC, -1);
  put(player + 0x1618, 2000); put(player + 0x161C, 2000);
  put(enemy + 0x1618, 6000); put(enemy + 0x161C, 5900);
  put(player + 0x154, manager); put(manager + 8, player); put(staleManager + 8, player);
  put(manager + 0xCC, 2); put(manager + 0xD8, 3);
  put(replay + 0x28, input); put(otherReplay + 0x28, input);
  put(replay + 0x159D, 1); put(otherReplay + 0x159D, 1);
}
function context(registers) {
  return {context: Object.fromEntries(Object.entries(registers).map(([k,v]) => [k,ptr(v)]))};
}
function fire(rva, registers) {
  const listener = hooks.get(base + rva);
  (typeof listener === 'function' ? listener : listener.onEnter).call(context(registers));
}
function request() { fire(0x1FE030, {ecx:preview, esp:stack}); }
function start(actor=player, weapon=30) { fire(0x220A6C, {esi:actor, ebx:weapon}); }
function ready() { put(player + 0x18DC, -1); fire(0x1FF58F, {esi:preview}); }
const ofType = type => events.filter(e => e.type === type);
const runtime = {
  Process: {arch:'ia32', pointerSize:4, mainModule:{base:ptr(base), path:'fixture.exe'},
    findRangeByAddress:p => p.isNull() ? null : p.value>=base&&p.value<0x1000000 ?
      {base:ptr(base),size:0xC00000,protection:'rw-'} : {base:ptr(p.value & 0xffff0000), size:0x10000, protection:'rw-'}},
  Interceptor: {attach:(address, callbacks) => {
    const instruction = [0x220A6C,0x1FF58F,0x223308,0x22389C].includes(address.value-base);
    assert.equal(typeof callbacks, instruction ? 'function' : 'object',
      instruction ? 'Mid-instruction hooks require a direct instruction probe' : 'Function entry keeps its call-listener ABI');
    if (!instruction) assert.equal(typeof callbacks.onEnter,'function');
    hooks.set(address.value, callbacks); return {detach:()=>hooks.delete(address.value)};
  }},
  send:e => { if(sendFails) throw Error('simulated send failure'); events.push(e); },
  ptr, Uint8Array, ArrayBuffer
};
for(const hook of PROFILE.hooks) signatures.set(base + hook.rva, Array.from(Buffer.from(hook.expected, 'hex')));
reset();
'''


HEAT_MODEL = r'''
const resource=0x10100000,groups=0x10110000,waz=0x10120000,skills=0x10130000;
const skillObject=0x10140000,phases=0x10150000,phase=0x10160000,hits=0x10170000,hit=0x10180000;
function resetHeat() {
  for(const address of [player,enemy,foreignActor]) {
    put(address,base+0x3F12AC);put(address+0x158C,0);put(address+0x158,unit);
    put(address+0x1910,500);put(address+0x1920,250);put(address+0x1914,8000);
    put(address+0x18E8,3);put(address+0x1594,address===enemy?2:1);
  }
  global(0x46CDF8,resource);put(resource+0x10,groups);put(resource+0x14,groups+24);put(groups+20,waz);
  put(waz+0x78,skills);put(waz+0x7C,skills+2180);put(skills+2176,skillObject);
  put(skillObject+0x54,phases);put(skillObject+0x58,phases+4);put(phases,phase);
  put(phase+0x908,hits);put(phase+0x90C,hits+4);put(hits,hit);
}
function requireHeatHook() {
  const hook=hooks.get(base+0x221780);
  assert.ok(hook,'new-image combat profile requires the native heat hook');
  assert.equal(typeof hook.onLeave,'function','heat calls require paired entry/leave observations');
  return hook;
}
function heatCall(address=player,delta=-100,caller=base+0x3D9FD7,event=hit) {
  put(stack+4,delta);
  const call=context({ecx:address,esp:stack,ebx:event});call.returnAddress=ptr(caller);call.threadId=7;
  return call;
}
function freshHeat() { put(replay+0x15A0,44);fire(0x0C2600,{ecx:replay}); }
function armHeatBatch() {
  const api=runtime.bheReplayObserver;
  global(0x474EFC,1);global(0x474F04,0);global(0x470C9E,0);
  api.prepare({round_id:1,replay_slot:24,frames:120,player_meka:113,replay_sha256:'1'.repeat(64),input_sha256:'a'.repeat(64),seed_sha256:'b'.repeat(64)});
  api.arm({roundId:1,consumer:ptr(replay).toString(),replaySha256:'1'.repeat(64),inputSha256:'a'.repeat(64),seedSha256:'b'.repeat(64)});
  fire(0x0C2600,{ecx:replay});return api;
}
resetHeat();
'''

RECORD_MODEL = r'''
const movie=base+0x46F700;
function setupRecording(counter=0) {
  global(0x46CD5C,4);global(0x46CD58,0);global(0x46CD28,1);
  global(0x8A7538,6);global(0x8A7540,16);
  put(movie+0x159C,1);put(movie+0x159D,0);put(movie+0x15A0,counter);
}
function requireRecordHook() {
  const hook=hooks.get(base+0xC2820);
  assert.ok(hook,'new combat profile must observe native recording');
  assert.equal(typeof hook.onLeave,'function','native counter must be checked at return');return hook;
}
function recordCall(edge=0xA5000800,held=0xF0000804,consumer=movie) {
  put(stack+4,edge);put(stack+8,held);
  const call=context({ecx:consumer,esp:stack});call.threadId=7;return call;
}
function recordOne(edge=0xA5000800,held=0xF0000804) {
  const hook=requireRecordHook(),call=recordCall(edge,held);hook.onEnter.call(call);
  put(movie+0x15A0,(memory.get(movie+0x15A0)??0)+1);hook.onLeave.call(call);
}
'''


class ObserverTests(unittest.TestCase):
    def setUp(self):
        if observer is None:
            self.fail("The passive gameplay observer is missing")
        self.image = pe_fixture()

    def profile(self, data=None, *, combat=False):
        data = self.image if data is None else bytes(data)
        if combat:
            self.assertIn("observe_combat", inspect.signature(observer.profile_for_exe).parameters,
                          "The opt-in combat profile is not implemented")
        with patch.object(Path, "read_bytes", return_value=data), patch.object(
                observer, "KNOWN_EXE_SHA256", hashlib.sha256(data).hexdigest()):
            options = {"observe_combat": True} if combat else {}
            return observer.profile_for_exe(Path("synthetic-in-memory.exe"), **options)

    def run_node(self, body, *, before="", combat=False, batch=False, heat=False, record=False, menu_actor=None):
        executable = shutil.which("node")
        self.assertIsNotNone(executable, "Node is required for the offline memory model")
        profile = self.profile(combat=combat)
        if heat:
            profile["hooks"].append({"name": "heat", "rva": 0x221780,
                                      "expected": "8b442404568bf185c07e480186101900"})
            profile["coolGainHeat"] = {"group": 5, "skill": 544, "delta": -100, "returnRva": 0x3D9FD7}
        if record:
            profile["hooks"].append({"name": "record", "rva": 0xC2820,
                                      "expected": "83ec08568bf180be9c1500000074238b"})
        if batch:
            profile["replayBatch"] = True
        if menu_actor is not None:
            profile["menuActor"] = menu_actor
        source = "const PROFILE=" + json.dumps(profile) + ";\n" + NODE_MODEL + (HEAT_MODEL if heat else "") + (RECORD_MODEL if record else "") + before
        source += "\nconst SOURCE=" + json.dumps(observer._render(profile)) + ";\n"
        source += body
        result = subprocess.run([executable, "-"], input=source, text=True, capture_output=True,
                                cwd=Path(__file__).resolve().parents[1], timeout=15)
        self.assertEqual(result.returncode, 0, result.stdout + result.stderr)

    def test_exact_profile_maps_rva_through_pe_sections(self):
        profile = self.profile()
        self.assertEqual([h["rva"] for h in profile["hooks"]],
                         [0x1FE030, 0x220A6C, 0x1FF58F, 0x21CC30])
        self.assertEqual(profile["hooks"][1]["expected"], "89be38180000" + "90" * 10)

    def test_unknown_exe_hash_is_rejected_without_using_pe_claims(self):
        with patch.object(Path, "read_bytes", return_value=self.image):
            with self.assertRaisesRegex(ValueError, "SHA256"):
                observer.profile_for_exe(Path("unknown.exe"))

    def test_known_hash_does_not_bypass_start_instruction_signature(self):
        data = bytearray(self.image)
        data[0x220A6C - 0x1000 + 0x200] ^= 1
        with self.assertRaisesRegex(ValueError, "START"):
            self.profile(data)

    def test_wrong_machine_image_base_or_truncated_pe_is_rejected(self):
        for offset, value in ((0x84, b"\x64\x86"), (0xB4, b"\0\0\x50\0"), (0x80, b"NOPE")):
            data = bytearray(self.image)
            data[offset:offset + len(value)] = value
            with self.subTest(offset=offset), self.assertRaises(ValueError):
                self.profile(data)
        with self.assertRaises(ValueError):
            self.profile(self.image[:128])

    def test_unbacked_or_overlapping_hook_section_is_rejected(self):
        data = bytearray(self.image)
        struct.pack_into("<I", data, 0x188, 1)
        with self.assertRaises(ValueError):
            self.profile(data)
        data = bytearray(self.image)
        struct.pack_into("<H", data, 0x86, 2)
        data[0x1A0:0x1C8] = data[0x178:0x1A0]
        with self.assertRaises(ValueError):
            self.profile(data)

    def test_runtime_checks_all_signatures_before_attaching_any_hook(self):
        self.run_node("assert.throws(()=>vm.runInNewContext(SOURCE,runtime), /signature/); assert.equal(hooks.size,0);",
                      before="signatures.get(base+0x21CC30)[0]^=1;\n")

    def test_wrong_runtime_architecture_is_rejected(self):
        self.run_node("assert.throws(()=>vm.runInNewContext(SOURCE,runtime)); assert.equal(hooks.size,0);",
                      before="runtime.Process.arch='x64'; runtime.Process.pointerSize=8;\n")

    def test_partial_install_failure_detaches_owned_hooks(self):
        self.run_node("assert.throws(()=>vm.runInNewContext(SOURCE,runtime),/attach failure/); assert.equal(hooks.size,0); assert.equal(ofType('gameplay_observer_ready').length,0);",
                      before="const attach=runtime.Interceptor.attach; runtime.Interceptor.attach=(p,c)=>{if(hooks.size===2)throw Error('attach failure');return attach(p,c)};\n")

    def test_same_request_start_and_native_ready_form_one_closed_chain(self):
        self.run_node("vm.runInNewContext(SOURCE,runtime); request(); start(); ready(); ready(); assert.equal(ofType('sou_menu_request').length,1); assert.equal(ofType('sou_menu_matched_start').length,1); const e=ofType('sou_menu_ready'); assert.equal(e.length,1); assert.equal(e[0].requestSeq,1); assert.equal(e[0].startSeq,1); assert.equal(e[0].weapon,30); assert.equal(e[0].tama,0); assert.equal(e[0].script,0);")

    def test_planned_actor_owns_request_start_and_ready_despite_identical_weapon_and_addresses(self):
        self.run_node("""
vm.runInNewContext(SOURCE,runtime);
function switchActor(id){global(0x46CD54,id);put(unit+0x2C,id);}
switchActor(104);request();start();ready();
assert.equal(ofType('actor_menu_request').length,0);
switchActor(105);request();start();
switchActor(104);ready();switchActor(105);ready();
assert.equal(ofType('actor_menu_ready').length,0,'actor switch may not close an earlier request');
request();start();ready();
const types=['actor_menu_request','gameplay_start','actor_menu_matched_start','actor_ready_candidate','actor_menu_ready'];
for(const type of types){
  const event=ofType(type).at(-1);assert.ok(event,type);assert.equal(event.meka,105,type);
  assert.equal(event.requestSeq,2,type);
}
assert.equal(ofType('sou_menu_request').length,0);
assert.equal(hooks.size,4);
""", menu_actor=105)

    def test_unconfigured_observer_still_records_only_sou_menu_previews(self):
        self.run_node("""
vm.runInNewContext(SOURCE,runtime);
global(0x46CD54,105);put(unit+0x2C,105);request();start();ready();
assert.equal(ofType('actor_menu_request').length+ofType('sou_menu_request').length,0);
global(0x46CD54,113);put(unit+0x2C,113);request();start();ready();
assert.equal(ofType('sou_menu_ready').length,1);
""")

    def test_menu_preparation_explicitly_supplies_actor_to_generated_observer(self):
        plan = {'mode': 'menu_preview', 'player_meka': 105}
        with patch.object(observer, 'observer_script', side_effect=ValueError('captured profile')) as source:
            with self.assertRaisesRegex(ValueError, 'captured profile'):
                harness._launch_case(Path(__file__).resolve().parent, observe_gameplay=True,
                                     prepared_manifest={'exe_name': 'never-opened.exe'}, background_plan=plan)
        self.assertEqual(source.call_args.kwargs, {'observe_combat': False, 'menu_actor': 105})
        self.assertIn('menu_actor', inspect.signature(observer.observer_script).parameters)
        with patch.object(observer, 'profile_for_exe', return_value=self.profile()):
            generated = observer.observer_script(Path('never-opened.exe'), menu_actor=105)
        self.assertIn('"menuActor": 105', generated)

    def test_ready_without_accepted_start_never_closes(self):
        self.run_node("vm.runInNewContext(SOURCE,runtime); request(); ready(); assert.equal(ofType('sou_menu_ready').length,0);")

    def test_wrong_actor_weapon_descriptor_or_variant_cannot_accept_start(self):
        scenarios = ["put(preview+0x150,descriptor+0x100); start();",
                     "put(descriptor+4,1); start();", "start(enemy);", "start(player,31);"]
        for scenario in scenarios:
            with self.subTest(scenario=scenario):
                self.run_node("vm.runInNewContext(SOURCE,runtime); request();" + scenario + "ready(); assert.equal(ofType('sou_menu_matched_start').length,0); assert.equal(ofType('sou_menu_ready').length,0);")

    def test_ready_identity_phase_variant_active_and_object_gates(self):
        mutations = ["global(0x46CF88,enemy);", "global(0x46CE14,preview+0x100);",
                     "put(preview+0x150,descriptor+0x100);", "put(descriptor+4,1);",
                     "put(descriptor,31);", "put(preview+0x108,2);",
                     "put(enemy+0x18DC,2);", "global(0x46CE8C,1);", "global(0x46CEA8,1);",
                     "global(0x46CD23,0);", "put(player+0x18DC,30);"]
        for mutation in mutations:
            with self.subTest(mutation=mutation):
                self.run_node("vm.runInNewContext(SOURCE,runtime); request(); start(); put(player+0x18DC,-1);" + mutation + "fire(0x1FF58F,{esi:preview}); assert.equal(ofType('sou_menu_ready').length,0);")

    def test_explicit_null_descriptor_clears_the_preview_without_accepting_a_stale_ready(self):
        self.run_node(r'''
vm.runInNewContext(SOURCE,runtime);
put(stack+4,0);request();
assert.equal(ofType('sou_menu_clear').length,1);
assert.equal(ofType('gameplay_observer_error').length,0);
put(stack+4,descriptor);request();start();
put(stack+4,0);request();ready();
assert.equal(ofType('sou_menu_superseded').at(-1).requestSeq,1);
assert.equal(ofType('sou_menu_ready').length,0);
assert.equal(ofType('gameplay_observer_error').length,0);
put(stack+4,descriptor);request();start();ready();
assert.equal(ofType('sou_menu_ready').at(-1).requestSeq,2);
fire(0x1FE030,{ecx:preview,esp:0});
assert.equal(ofType('gameplay_observer_error').length,1);
''')

    def test_superseded_request_is_not_closed_by_next_requests_ready(self):
        self.run_node("vm.runInNewContext(SOURCE,runtime); request(); start(); request(); ready(); assert.equal(ofType('sou_menu_superseded').length,1); assert.equal(ofType('sou_menu_ready').length,0); start(); ready(); const e=ofType('sou_menu_ready'); assert.equal(e.length,1); assert.equal(e[0].requestSeq,2); assert.equal(e[0].startSeq,2);")

    def test_request_sequence_is_monotonic_and_out_of_range_is_not_accepted(self):
        self.run_node("vm.runInNewContext(SOURCE,runtime); request(); request(); put(descriptor,153); request(); put(descriptor,152); request(); assert.deepEqual(ofType('sou_menu_request').map(e=>e.requestSeq),[1,2,3]); assert.equal(ofType('sou_menu_range_alert').length,1);")
        self.run_node("vm.runInNewContext(SOURCE,runtime); request(); start(); put(descriptor,153); request(); put(descriptor,30); ready(); assert.equal(ofType('sou_menu_ready').length,0); const alert=ofType('sou_menu_range_alert'); assert.equal(alert.length,1); assert.equal(alert[0].invalidatedRequestSeq,1); request(); start(); ready(); assert.deepEqual(ofType('sou_menu_request').map(e=>e.requestSeq),[1,2]); assert.equal(ofType('sou_menu_ready').at(-1).requestSeq,2);")

    def test_release_is_an_observation_and_never_synthesizes_ready(self):
        self.run_node("vm.runInNewContext(SOURCE,runtime); request(); start(); fire(0x21CC30,{ecx:player,esp:stack}); assert.equal(ofType('gameplay_release_or_cancel').length,1); assert.equal(ofType('sou_menu_ready').length,0); put(unit+0x2C,104); start(); assert.equal(ofType('gameplay_start').at(-1).meka,104);")

    def test_bad_memory_and_failed_diagnostics_never_escape_game_callback(self):
        self.run_node("vm.runInNewContext(SOURCE,runtime); unreadable=descriptor; assert.doesNotThrow(request); assert.equal(ofType('gameplay_observer_error').length,1); sendFails=true; assert.doesNotThrow(request);")
        self.run_node("vm.runInNewContext(SOURCE,runtime); request(); start(); unreadable=descriptor; assert.doesNotThrow(request); unreadable=null; ready(); assert.equal(ofType('sou_menu_ready').length,0); assert.equal(ofType('gameplay_observer_error').length,1);")

    def test_only_passive_hooks_and_reads_are_emitted(self):
        source = observer._render(self.profile())
        for forbidden in ("NativeFunction", "NativeCallback", "Memory.", ".write", "replace(",
                          "setExceptionHandler", "setInterval", "setTimeout", "retval"):
            self.assertNotIn(forbidden, source)

    def test_launch_cli_observation_flag_is_opt_in(self):
        with patch.object(harness, "launch_case", return_value=0) as launch:
            self.assertEqual(harness.main(["launch", "--case", "offline", "--observe-gameplay"]), 0)
            self.assertTrue(launch.call_args.kwargs["observe_gameplay"])
        with patch.object(harness, "launch_case", return_value=0) as launch:
            self.assertEqual(harness.main(["launch", "--case", "offline"]), 0)
            self.assertFalse(launch.call_args.kwargs.get("observe_gameplay", False))

    def test_observer_profile_and_all_script_generation_precede_create_process(self):
        case = Path(__file__).resolve().parents[1] / "target/bhe-observer-checks/not-created"
        self.assertFalse(case.exists())
        with patch.object(harness, "isolation_script", return_value="offline isolation"), \
                patch.object(Path, "read_bytes", return_value=b"unknown EXE"), \
                patch.object(harness, "OwnedProcess") as native:
            with self.assertRaisesRegex(ValueError, "SHA256"):
                harness._launch_case(case, prepared_manifest={"exe_name": "unknown.exe"},
                                     observe_gameplay=True)
            native.assert_not_called()
        self.assertFalse(case.exists(), "Unknown profile must fail before launch.lock or process creation")

    def test_observer_installation_precedes_the_combined_scripts_hook_ready(self):
        self.run_node("vm.runInNewContext(SOURCE+\"\\nsend({type:'hook_ready'});\",runtime); assert.deepEqual(events.map(e=>e.type),['gameplay_observer_ready','hook_ready']);")
        self.run_node("assert.throws(()=>vm.runInNewContext(SOURCE+\"\\nsend({type:'hook_ready'});\",runtime)); assert.equal(ofType('hook_ready').length,0);",
                      before="signatures.get(base+0x1FE030)[0]^=1;\n")

    def test_combat_adds_only_the_eight_explicit_hooks_when_enabled(self):
        self.assertEqual(len(self.profile()["hooks"]), 4)
        profile = self.profile(combat=True)
        self.assertEqual([hook["rva"] for hook in profile["hooks"]][4:],
                         [0x223308, 0x209090, 0x2097D0, 0x0C2600, 0x22389C, 0x21E760, 0x21B540, 0x2206E0])
        self.assertTrue(all(len(hook["expected"]) == 32 for hook in profile["hooks"]))
        self.run_node("vm.runInNewContext(SOURCE,runtime); assert.equal(hooks.size,12); assert.equal(ofType('gameplay_observer_ready').length,1);",
                      combat=True)

    def test_mid_instruction_probes_are_functions_and_true_entries_keep_on_enter_objects(self):
        self.run_node("""
vm.runInNewContext(SOURCE,runtime);
for(const rva of [0x220A6C,0x1FF58F,0x223308,0x22389C])
  assert.equal(typeof hooks.get(base+rva),'function');
for(const rva of [0x1FE030,0x21CC30,0x209090,0x2097D0,0x0C2600,0x21E760,0x21B540,0x2206E0]) {
  const callback=hooks.get(base+rva);
  assert.equal(typeof callback,'object'); assert.equal(typeof callback.onEnter,'function');
}
request(); start(); ready(); assert.equal(ofType('sou_menu_ready').length,1);
fire(0x223308,{esi:enemy,ecx:17}); assert.equal(ofType('combat_damage')[0].damage,17);
""", combat=True)

    def test_each_added_signature_is_checked_before_any_install_or_isolation_ready(self):
        for rva in (0x223308, 0x209090, 0x2097D0, 0x0C2600, 0x22389C, 0x21E760, 0x21B540, 0x2206E0):
            with self.subTest(rva=hex(rva)):
                self.run_node("assert.throws(()=>vm.runInNewContext(SOURCE+\"\\nsend({type:'hook_ready'});\",runtime),/signature/); assert.equal(hooks.size,0); assert.equal(ofType('hook_ready').length,0);",
                              before=f"signatures.get(base+{rva})[0]^=1;\n", combat=True)

    def test_damage_records_register_damage_and_raw_state_only_for_current_actors(self):
        self.run_node("""
vm.runInNewContext(SOURCE,runtime);
put(enemy+0x18EC,17); put(enemy+0x188C,8); put(enemy+0x1890,10);
put(enemy+0x18F0,0); put(enemy+0x18F4,2);
put(enemy+0x1910,12345); put(enemy+0x1900,2); put(enemy+0x1904,1); put(enemy+0x1928,0);
fire(0x223308,{esi:foreignActor,ecx:999});
fire(0x223308,{esi:enemy,ecx:100}); fire(0x223308,{esi:player,ecx:7});
const e=ofType('combat_damage'); assert.equal(e.length,2);
assert.equal(e[0].actor,ptr(enemy).toString()); assert.equal(e[0].role,'enemy');
assert.equal(e[0].damage,100); assert.equal(e[0].hpAfter,5900); assert.equal(e[0].maxHp,6000);
assert.equal(e[0].controlBeforeReaction,17); assert.equal(e[0].state,8); assert.equal(e[0].nextState,10);
assert.equal(e[0].pendingReaction,0); assert.equal(e[0].reaction,2);
assert.equal(e[0].heatRaw,12345); assert.equal(e[0].normalGate,2); assert.equal(e[0].sdGate,1); assert.equal(e[0].sdBudgetRaw,0);
assert.equal('frame' in e[0],false); assert.equal(e[0].lastReplayFrame,null); assert.equal(e[0].lastReplayConsumer,null); assert.equal(e[0].tick,100);
assert.equal(e[1].role,'player'); assert.equal('sdAvailable' in e[0],false);
""", combat=True)

    def test_single_replay_target_health_receives_only_the_committed_enemy_observations(self):
        self.run_node(r'''
vm.runInNewContext(SOURCE,runtime);
const marked=[];runtime.bheSingleReplayEnemyHp=event=>marked.push([event.type,event.actor,event.hp,event.tick]);
put(enemy+0x161c,-205);fire(0x223308,{esi:enemy,ecx:385});
put(enemy+0x161c,0);fire(0x22389C,{esi:enemy});
fire(0x223308,{esi:foreignActor,ecx:191});fire(0x223308,{esi:player,ecx:2});
assert.deepEqual(marked,[['combat_damage',ptr(enemy).toString(),-205,100],
                         ['combat_reaction_applied',ptr(enemy).toString(),0,100]]);
assert.equal(hooks.size,12);
''',combat=True)

    def test_fc_raw_actor_snapshots_read_distinct_live_budgets_without_writes(self):
        self.run_node(r'''
vm.runInNewContext(SOURCE,runtime);
put(player+0x1934,9876);put(enemy+0x1934,23456);
put(player+0x1910,777);put(enemy+0x1910,888);
let before=new Map(memory);
fire(0x223308,{esi:player,ecx:1});fire(0x223308,{esi:enemy,ecx:2});
assert.deepEqual(memory,before);
let rows=ofType('combat_damage');assert.equal(rows.length,2);
assert.equal(rows[0].role,'player');assert.equal(rows[0].fcRaw,9876);assert.equal(rows[0].heatRaw,777);
assert.equal(rows[1].role,'enemy');assert.equal(rows[1].fcRaw,23456);assert.equal(rows[1].heatRaw,888);
put(player+0x1934,19876);put(enemy+0x1934,3456);before=new Map(memory);
fire(0x223308,{esi:player,ecx:3});fire(0x223308,{esi:enemy,ecx:4});
assert.deepEqual(memory,before);rows=ofType('combat_damage');
assert.deepEqual(rows.map(row=>row.fcRaw),[9876,23456,19876,3456]);
assert.equal(hooks.size,12);assert.equal(ofType('gameplay_observer_error').length,0);
''',combat=True)

    def test_combat_manager_must_match_both_owner_and_actor_current_manager(self):
        self.run_node("""
vm.runInNewContext(SOURCE,runtime); put(stack+4,7);
fire(0x209090,{ecx:staleManager,esp:stack});
put(staleManager+8,foreignActor); fire(0x2097D0,{ecx:staleManager});
fire(0x209090,{ecx:manager,esp:stack}); fire(0x2097D0,{ecx:manager});
put(manager+0xCC,0); fire(0x2097D0,{ecx:manager});
assert.equal(ofType('combat_use').length,1); assert.equal(ofType('combat_reset').length,1);
const use=ofType('combat_use')[0]; assert.equal(use.manager,ptr(manager).toString());
assert.equal(use.actor,ptr(player).toString()); assert.equal(use.usedBefore,2); assert.equal(use.chainBefore,3); assert.equal(use.slotRaw,7);
assert.equal(ofType('combat_recovery_entry').length,0); assert.equal(ofType('sou_menu_ready').length,0);
""", combat=True)

    def test_cancel_entry_leave_use_saved_actor_and_preserve_native_return(self):
        self.run_node(r'''
vm.runInNewContext(SOURCE,runtime);put(replay+0x15A0,44);fire(0x0C2600,{ecx:replay});put(replay+0x15A0,45);
put(player+0x15B8,114);put(player+0x15BC,33);put(player+0x15C4,2);put(player+0x1480,9);
put(player+0x188C,7);put(player+0x1890,11);put(player+0x1900,2);put(player+0x1904,3);put(player+0x1928,91);
put(player+0x15AC,0x800);put(player+0x15B0,0x804);put(player+0xA0,-230);put(player+0xA4,415);put(player+0xA8,28);
const hook=hooks.get(base+0x2206E0),call=context({ecx:player,esp:stack});
hook.onEnter.call(call);
put(player+0x18DC,-1);put(player+0x188C,12);put(player+0x1890,4);put(player+0x1928,77);put(player+0xA0,-195);
call.context.ecx=ptr(foreignActor);
const nativeReturn=Object.freeze({value:0x12345678,replace(){throw Error('native return was modified');}});
assert.equal(hook.onLeave.call(call,nativeReturn),undefined);assert.equal(nativeReturn.value,0x12345678);
let eventsForCall=ofType('combat_cancel');assert.equal(eventsForCall.length,2);
const before=eventsForCall[0],after=eventsForCall[1];
assert.equal(before.stage,'enter');assert.equal(after.stage,'leave');assert.equal(before.cancelSeq,after.cancelSeq);
for(const e of eventsForCall) {assert.equal(e.actor,ptr(player).toString());assert.equal(e.role,'player');assert.equal(e.tick,100);assert.equal(e.counter,45);}
assert.equal(before.active,30);assert.equal(after.active,-1);assert.equal(before.sdBudgetRaw,91);assert.equal(after.sdBudgetRaw,77);
assert.equal(before.group,114);assert.equal(before.skill,33);assert.equal(before.block,2);assert.equal(before.slot71Clock,9);
assert.equal(before.state,7);assert.equal(after.state,12);assert.equal(before.nextState,11);assert.equal(after.nextState,4);
assert.equal(before.normalGate,2);assert.equal(before.sdGate,3);assert.equal(before.actorEdge,0x800);assert.equal(before.actorHeld,0x804);
assert.deepEqual([before.xRaw,before.yRaw,before.zRaw],[-230,415,28]);assert.equal(after.xRaw,-195);
assert.equal('nativeReturn' in after,false);assert.equal(ofType('gameplay_observer_error').length,0);
const next=context({ecx:player,esp:stack});hook.onEnter.call(next);hook.onLeave.call(next,nativeReturn);
assert.notEqual(ofType('combat_cancel')[2].cancelSeq,before.cancelSeq);
''',combat=True)

    def test_cancel_requires_current_player_and_fresh_read_but_accepts_final_active_zero_frame(self):
        self.run_node(r'''
vm.runInNewContext(SOURCE,runtime);const hook=hooks.get(base+0x2206E0);
const invoke=address=>{const call=context({ecx:address,esp:stack});hook.onEnter.call(call);hook.onLeave.call(call);};
invoke(player);assert.equal(ofType('combat_cancel').length,0,'no replay read is not fresh');
put(replay+0x15A0,119);fire(0x0C2600,{ecx:replay});invoke(enemy);invoke(foreignActor);
assert.equal(ofType('combat_cancel').length,0);
global(0x479A5C,101);invoke(player);assert.equal(ofType('combat_cancel').length,0,'historical cached frame must not qualify');
global(0x479A5C,102);fire(0x0C2600,{ecx:replay});put(replay+0x15A0,120);put(replay+0x159D,0);
invoke(player);const pair=ofType('combat_cancel');assert.equal(pair.length,2);
for(const e of pair){assert.equal(e.lastReplayFrame,119);assert.equal(e.replayActive,0);assert.equal(e.counter,120);assert.equal(e.tick,e.replayReadTick);}
assert.equal(ofType('gameplay_observer_error').length,0);
''',combat=True)

    def test_cancel_pairs_follow_batch_sequence_and_observation_gap_invalidates_epoch(self):
        self.run_node(r'''
vm.runInNewContext(SOURCE,runtime);const api=runtime.bheReplayObserver;
global(0x474EFC,1);global(0x474F04,0);global(0x470C9E,0);
api.prepare({round_id:1,replay_slot:24,frames:120,player_meka:113,replay_sha256:'1'.repeat(64),input_sha256:'a'.repeat(64),seed_sha256:'b'.repeat(64)});
api.arm({roundId:1,consumer:ptr(replay).toString(),replaySha256:'1'.repeat(64),inputSha256:'a'.repeat(64),seedSha256:'b'.repeat(64)});
fire(0x0C2600,{ecx:replay});const hook=hooks.get(base+0x2206E0),first=context({ecx:player,esp:stack});
hook.onEnter.call(first);first.context.ecx=ptr(enemy);hook.onLeave.call(first);
const pair=ofType('combat_cancel');assert.equal(pair.length,2);assert.equal(pair[0].roundId,1);assert.equal(pair[1].roundId,1);
assert.equal(pair[1].roundEventSeq,pair[0].roundEventSeq+1);
const broken=context({ecx:player,esp:stack});hook.onEnter.call(broken);unreadable=player+0x1928;
assert.doesNotThrow(()=>hook.onLeave.call(broken));unreadable=null;
assert.ok(api.state().failure);assert.equal(ofType('gameplay_observer_error').at(-1).hook,'cancel.leave');
assert.equal(ofType('combat_cancel').filter(e=>e.stage==='leave').length,1);
''',combat=True,batch=True)

    def test_last_input_frame_cancel_pair_finishes_before_batch_terminal_seal(self):
        self.run_node(r'''
vm.runInNewContext(SOURCE,runtime);const api=runtime.bheReplayObserver;
global(0x474EFC,1);global(0x474F04,0);global(0x470C9E,0);
api.prepare({round_id:1,replay_slot:24,frames:120,player_meka:113,replay_sha256:'1'.repeat(64),input_sha256:'a'.repeat(64),seed_sha256:'b'.repeat(64)});
api.arm({roundId:1,consumer:ptr(replay).toString(),replaySha256:'1'.repeat(64),inputSha256:'a'.repeat(64),seedSha256:'b'.repeat(64)});
for(let frame=0;frame<120;frame++){global(0x479A5C,100+frame);put(replay+0x15A0,frame);fire(0x0C2600,{ecx:replay});put(replay+0x15A0,frame+1);}
put(replay+0x159D,0);const hook=hooks.get(base+0x2206E0),call=context({ecx:player,esp:stack});
hook.onEnter.call(call);assert.equal(api.sealAfterFrame(),null);
call.context.ecx=ptr(foreignActor);hook.onLeave.call(call);
global(0x479A5C,220);const sealed=api.sealAfterFrame();
assert.equal(sealed.valid,true);assert.equal(sealed.inputFrames,120);
const pair=ofType('combat_cancel');assert.equal(pair.length,2);
for(const e of pair){assert.equal(e.roundId,1);assert.equal(e.counter,120);assert.equal(e.replayActive,0);assert.equal(e.tick,219);}
assert.equal(pair[0].cancelSeq,pair[1].cancelSeq);assert.equal(ofType('gameplay_observer_error').length,0);
''',combat=True,batch=True)

    def test_replay_frame_comes_only_from_consumer_and_unchanged_input_does_not_accumulate(self):
        self.run_node("""
vm.runInNewContext(SOURCE,runtime);
global(0x46F700,foreignActor); put(foreignActor+0x15A0,999);
for(let frame=0;frame<60;frame++){put(replay+0x15A0,frame); fire(0x0C2600,{ecx:replay});}
assert.equal(ofType('combat_replay_input').length,1);
fire(0x223308,{esi:enemy,ecx:100}); let hit=ofType('combat_damage').at(-1);
assert.equal('frame' in hit,false); assert.equal(hit.lastReplayFrame,59); assert.equal(hit.lastReplayConsumer,ptr(replay).toString());
put(input,0x100); put(input+4,0x100); put(replay+0x15A0,60); fire(0x0C2600,{ecx:replay});
put(input,0); put(replay+0x15A0,61); fire(0x0C2600,{ecx:replay});
put(replay+0x15A0,62); fire(0x0C2600,{ecx:replay});
assert.equal(ofType('combat_replay_input').length,3);
put(otherReplay+0x15A0,4); fire(0x0C2600,{ecx:otherReplay}); fire(0x223308,{esi:enemy,ecx:20});
assert.equal(ofType('combat_replay_input').length,4); hit=ofType('combat_damage').at(-1);
assert.equal('frame' in hit,false); assert.equal(hit.lastReplayFrame,4); assert.equal(hit.lastReplayConsumer,ptr(otherReplay).toString());
assert.equal(ofType('combat_replay_input')[1].edge,0x100); assert.equal(ofType('combat_replay_input')[2].held,0x100);
""", combat=True)

    def test_reaction_recovery_and_motion_keep_the_native_actor_and_entry_semantics(self):
        self.run_node("""
vm.runInNewContext(SOURCE,runtime); put(enemy+0x188C,8); put(enemy+0x18EC,0);
fire(0x22389C,{esi:enemy}); fire(0x22389C,{esi:foreignActor});
fire(0x2097D0,{ecx:manager});
assert.equal(ofType('combat_recovery_entry').length,0);
fire(0x21E760,{ecx:foreignActor}); fire(0x21E760,{ecx:enemy});
put(stack+4,8); fire(0x21B540,{ecx:enemy,esp:stack});
put(stack+4,11); fire(0x21B540,{ecx:enemy,esp:stack}); fire(0x21B540,{ecx:foreignActor,esp:stack});
assert.equal(ofType('combat_reaction_applied').length,1); assert.equal(ofType('combat_recovery_entry').length,1);
assert.equal(ofType('combat_recovery_entry')[0].actor,ptr(enemy).toString());
const transition=ofType('combat_motion_transition'); assert.equal(transition.length,1);
assert.equal(transition[0].fromState,8); assert.equal(transition[0].toState,11);
assert.equal(ofType('sou_menu_ready').length,0); assert.equal(ofType('combat_damage').length,0);
""", combat=True)

    def test_replay_without_an_input_pointer_does_not_emit_per_frame_errors_or_break_sou(self):
        self.run_node("""
vm.runInNewContext(SOURCE,runtime); request(); start(); put(replay+0x28,0);
for(let frame=0;frame<60;frame++){put(replay+0x15A0,frame); fire(0x0C2600,{ecx:replay});}
assert.equal(ofType('combat_replay_input').length,0); assert.equal(ofType('gameplay_observer_error').length,0);
fire(0x223308,{esi:enemy,ecx:100}); assert.equal(ofType('combat_damage').at(-1).lastReplayFrame,null);
ready(); assert.equal(ofType('sou_menu_ready').length,1);
""", combat=True)

    def test_combat_memory_gap_invalidates_pending_sou_and_cached_frame_without_escaping(self):
        self.run_node("""
vm.runInNewContext(SOURCE,runtime); request(); start();
put(replay+0x15A0,77); fire(0x0C2600,{ecx:replay});
unreadable=enemy+0x161C; assert.doesNotThrow(()=>fire(0x223308,{esi:enemy,ecx:100}));
unreadable=null; ready(); fire(0x223308,{esi:enemy,ecx:20});
assert.equal(ofType('sou_menu_ready').length,0);
assert.equal(ofType('gameplay_observer_error').at(-1).invalidatedRequestSeq,1);
assert.equal(ofType('combat_damage').at(-1).lastReplayFrame,null);
sendFails=true; unreadable=enemy+0x161C; assert.doesNotThrow(()=>fire(0x223308,{esi:enemy,ecx:100}));
""", combat=True)

    def test_combat_source_remains_passive_and_never_declares_combo_acceptance(self):
        source = observer._render(self.profile(combat=True))
        for forbidden in ("NativeFunction", "NativeCallback", "Memory.", ".write", "replace(",
                          "setExceptionHandler", "setInterval", "setTimeout", "retval", "combo_passed"):
            self.assertNotIn(forbidden, source)

    def test_stopped_replay_cache_is_explicitly_historical_on_subsequent_menu_and_hit(self):
        self.run_node("""
vm.runInNewContext(SOURCE,runtime); put(replay+0x15A0,539); fire(0x0C2600,{ecx:replay});
const consumed=ofType('combat_replay_input')[0]; assert.equal(consumed.frame,539);
global(0x479A5C,900); request(); fire(0x223308,{esi:enemy,ecx:10});
for(const e of [ofType('sou_menu_request').at(-1),ofType('combat_damage').at(-1)]) {
  assert.equal('frame' in e,false); assert.equal('replayConsumer' in e,false);
  assert.equal(e.lastReplayFrame,539); assert.equal(e.lastReplayConsumer,ptr(replay).toString());
  assert.equal(e.replayReadTick,100); assert.equal(e.tick,900);
}
""", combat=True)

    def test_inactive_replay_cannot_refresh_cache_even_with_a_nonempty_input_pointer(self):
        self.run_node("""
vm.runInNewContext(SOURCE,runtime); request(); start();
put(replay+0x15A0,4); fire(0x0C2600,{ecx:replay});
put(replay+0x159D,0); put(input,0x100); put(input+4,0x100);
for(let frame=5;frame<65;frame++){put(replay+0x15A0,frame); fire(0x0C2600,{ecx:replay});}
assert.equal(ofType('combat_replay_input').length,1); assert.equal(ofType('gameplay_observer_error').length,0);
fire(0x223308,{esi:enemy,ecx:10}); const hit=ofType('combat_damage').at(-1);
assert.equal(hit.lastReplayFrame,null); assert.equal(hit.lastReplayConsumer,null); assert.equal(hit.replayReadTick,null);
ready(); assert.equal(ofType('sou_menu_ready').length,1);
put(replay+0x159D,1); put(replay+0x15A0,0); fire(0x0C2600,{ecx:replay});
assert.equal(ofType('combat_replay_input').length,2); assert.equal(ofType('combat_replay_input').at(-1).frame,0);
""", combat=True)

    def test_batch_epochs_isolate_three_rounds_and_keep_last_frame_events_until_seal(self):
        self.run_node(r'''
vm.runInNewContext(SOURCE,runtime);
const api=runtime.bheReplayObserver;
global(0x474EFC,1);global(0x474F04,0);global(0x470C9E,0);
const round=id=>({round_id:id,replay_slot:23+id,frames:120,player_meka:113,
 replay_sha256:String(id).repeat(64),input_sha256:'a'.repeat(64),seed_sha256:'b'.repeat(64)});
const arm=id=>{api.prepare(round(id));return api.arm({roundId:id,consumer:ptr(replay).toString(),
 replaySha256:String(id).repeat(64),inputSha256:'a'.repeat(64),seedSha256:'b'.repeat(64)});};
arm(1);
for(let f=0;f<120;f++){global(0x479A5C,100+f);put(replay+0x15A0,f);fire(0x0C2600,{ecx:replay});put(replay+0x15A0,f+1);}
put(replay+0x159D,0);
assert.equal(api.sealAfterFrame(),null,'consumption end still precedes last-frame simulation');
fire(0x223308,{esi:enemy,ecx:81});
global(0x479A5C,220);const one=api.sealAfterFrame();
assert.equal(one.roundId,1);assert.equal(one.inputFrames,120);
assert.equal(api.sealAfterFrame(),null);assert.equal(ofType('replay_round_sealed').length,1);
assert.equal(ofType('combat_damage').at(-1).roundId,1);
assert.equal(ofType('combat_damage').at(-1).lastReplayFrame,119);
assert.throws(()=>api.arm({}),/armed|sealed/);
api.exited();api.prepare(round(2));
fire(0x223308,{esi:enemy,ecx:5});
assert.equal(ofType('combat_damage').at(-1).roundId,null);
assert.equal(ofType('combat_damage').at(-1).lastReplayFrame,null,'old cached frame must not label round two');
global(0x479A5C,400);put(replay+0x15A0,0);put(replay+0x159D,1);
api.arm({roundId:2,consumer:ptr(replay).toString(),replaySha256:'2'.repeat(64),inputSha256:'a'.repeat(64),seedSha256:'b'.repeat(64)});
fire(0x0C2600,{ecx:replay});fire(0x223308,{esi:enemy,ecx:27});
assert.equal(ofType('combat_damage').at(-1).roundId,2);assert.equal(ofType('combat_damage').at(-1).lastReplayFrame,0);
assert.equal(one.roundId,1);assert.equal(one.epoch.startTick,100);
for(let f=1;f<120;f++){global(0x479A5C,400+f);put(replay+0x15A0,f);fire(0x0C2600,{ecx:replay});}
put(replay+0x15A0,120);put(replay+0x159D,0);global(0x479A5C,520);
assert.equal(api.sealAfterFrame().roundId,2);
assert.throws(()=>api.prepare(round(3)),/sealed and exited/);
api.exited();global(0x479A5C,600);put(replay+0x15A0,0);put(replay+0x159D,1);
const third=arm(3);assert.equal(third.startTick,600);
fire(0x0C2600,{ecx:replay});fire(0x223308,{esi:enemy,ecx:30});
assert.equal(ofType('combat_damage').at(-1).roundId,3);
assert.equal(ofType('combat_damage').at(-1).lastReplayFrame,0);
''',combat=True,batch=True)

    def test_compact_round_reads_the_bound_identity_and_rejects_replaced_meka(self):
        self.run_node(r'''
vm.runInNewContext(SOURCE,runtime);
const api=runtime.bheReplayObserver;
global(0x474EFC,1);global(0x474F04,0);global(0x470C9E,0);
api.prepare({round_id:1,replay_slot:24,frames:120,player_meka:113,compact_observation:true,
             replay_sha256:'1'.repeat(64),input_sha256:'a'.repeat(64),seed_sha256:'b'.repeat(64)});
api.arm({roundId:1,consumer:ptr(replay).toString(),replaySha256:'1'.repeat(64),
         inputSha256:'a'.repeat(64),seedSha256:'b'.repeat(64)});
let probes=0;
const find=runtime.Process.findRangeByAddress;
runtime.Process.findRangeByAddress=p=>{probes++;return find(p);};
assert.equal(api.state().failure,null);
assert.equal(probes,0,'bound identity polling should not walk all memory ranges');
fire(0x0C2600,{ecx:replay});
assert.equal(ofType('combat_replay_input').at(-1).frame,0);
fire(0x223308,{esi:enemy,ecx:27});
assert.equal(ofType('combat_damage').at(-1).damage,27);
put(unit+0x2c,105);
assert.throws(()=>api.state(),/player identity changed/);
assert.throws(()=>api.sealAfterFrame(),/player identity changed/);
''',combat=True,batch=True)

    def test_batch_counter_rollback_permanently_invalidates_the_round(self):
        self.run_node(r'''
vm.runInNewContext(SOURCE,runtime);const api=runtime.bheReplayObserver;
global(0x474EFC,1);global(0x474F04,0);global(0x470C9E,0);
api.prepare({round_id:1,replay_slot:24,frames:120,player_meka:113,replay_sha256:'1'.repeat(64),input_sha256:'a'.repeat(64),seed_sha256:'b'.repeat(64)});
api.arm({roundId:1,consumer:ptr(replay).toString(),replaySha256:'1'.repeat(64),inputSha256:'a'.repeat(64),seedSha256:'b'.repeat(64)});
fire(0x0C2600,{ecx:replay});global(0x479A5C,101);put(replay+0x15A0,1);fire(0x0C2600,{ecx:replay});
global(0x479A5C,102);put(replay+0x15A0,0);fire(0x0C2600,{ecx:replay});
assert.ok(api.state().failure);assert.throws(()=>api.prepare({round_id:2}),/invalid|failed/);
assert.equal(api.state().sealed,null);
''',combat=True,batch=True)

    def test_batch_rejects_caught_up_counter_foreign_consumer_and_wrong_loaded_identity(self):
        for mutation in ["global(0x479A5C,400);put(replay+0x15A0,1);fire(0x0C2600,{ecx:replay});",
                         "fire(0x0C2600,{ecx:otherReplay});",
                         "global(0x46CF88,foreignActor);fire(0x0C2600,{ecx:replay});"]:
            self.run_node(r'''
vm.runInNewContext(SOURCE,runtime);const api=runtime.bheReplayObserver;
global(0x474EFC,1);global(0x474F04,0);global(0x470C9E,0);
api.prepare({round_id:1,replay_slot:24,frames:120,player_meka:113,replay_sha256:'1'.repeat(64),input_sha256:'a'.repeat(64),seed_sha256:'b'.repeat(64)});
api.arm({roundId:1,consumer:ptr(replay).toString(),replaySha256:'1'.repeat(64),inputSha256:'a'.repeat(64),seedSha256:'b'.repeat(64)});
fire(0x0C2600,{ecx:replay});
'''+mutation+"assert.ok(api.state().failure);",combat=True,batch=True)
        self.run_node(r'''
vm.runInNewContext(SOURCE,runtime);const api=runtime.bheReplayObserver;
global(0x474EFC,1);global(0x474F04,0);global(0x470C9E,0);
api.prepare({round_id:1,replay_slot:24,frames:120,player_meka:113,replay_sha256:'1'.repeat(64),input_sha256:'a'.repeat(64),seed_sha256:'b'.repeat(64)});
assert.throws(()=>api.arm({roundId:1,consumer:ptr(replay).toString(),replaySha256:'2'.repeat(64),inputSha256:'a'.repeat(64),seedSha256:'b'.repeat(64)}),/identity/);
''',combat=True,batch=True)

    def test_replay_active_byte_instruction_is_part_of_the_pinned_profile(self):
        data = bytearray(self.image)
        offset = 0x0C2600 - 0x1000 + 0x200
        data[offset + 5] = 0x9E
        with self.assertRaisesRegex(ValueError, "Replay active"):
            self.profile(data, combat=True)

    def heat_image(self):
        # Keep the permanent tests independent of disposable target build artifacts.
        data = bytearray(self.image)
        data.extend(b"\0" * (0x3D9200 - len(data)))
        struct.pack_into("<I", data, 0xD0, 0x3DA000)
        struct.pack_into("<IIII", data, 0x180, 0x3D9000, 0x1000, 0x3D9000, 0x200)
        native = 0x221780 - 0x1000 + 0x200
        data[native:native + 16] = bytes.fromhex("8b442404568bf185c07e480186101900")
        native = 0xC2820 - 0x1000 + 0x200
        data[native:native + 16] = bytes.fromhex("83ec08568bf180be9c1500000074238b")
        stub = bytes.fromhex(
            "60a1f8cd860085c0746d8b48108b501439d1776329ca81fa1800000072598b8114000000"
            "85c0744f8b48788b507c39d1774529ca81fa84080000723b8b818008000085c07431"
            "8b48543b485873298b0185c074238b88080900008b900c09000029ca83fa0475103b19750c"
            "689cffffff89f1e8a977e4ff61837c241000e90999e4ff")
        offset = 0x3D9F60 - 0x1000 + 0x200
        data[offset:offset + len(stub)] = stub
        offset = 0x2238E6 - 0x1000 + 0x200
        data[offset:offset + 5] = b"\xe9" + struct.pack("<i", 0x3D9F60 - (0x2238E6 + 5))
        return bytes(data)

    def new_image_profile(self, data, *, combat=True):
        with patch.object(Path, "read_bytes", return_value=bytes(data)), patch.object(
                observer, "COOL_GAIN_EXE_SHA256", hashlib.sha256(data).hexdigest(), create=True):
            try:
                return observer.profile_for_exe(Path("memory-only-new-image.exe"), observe_combat=combat)
            except ValueError as error:
                self.fail("The exact new heat image must have a supported profile: " + str(error))

    def test_new_exact_image_adds_only_combat_heat_hook_and_preserves_legacy_profile(self):
        data = self.heat_image()
        profile = self.new_image_profile(data)
        self.assertEqual([(h["name"], h["rva"]) for h in profile["hooks"]],
                         list(observer.HOOKS + observer.COMBAT_HOOKS) + [("heat", 0x221780), ("record", 0xC2820)])
        self.assertEqual(profile["hooks"][-2]["expected"], "8b442404568bf185c07e480186101900")
        self.assertEqual(profile["coolGainHeat"], {"group": 5, "skill": 544, "delta": -100, "returnRva": 0x3D9FD7})
        self.assertEqual(len(self.new_image_profile(data, combat=False)["hooks"]), len(observer.HOOKS))
        self.assertNotIn("coolGainHeat", self.profile(combat=True))

    def test_resource_append_can_relocate_cooling_skill_without_changing_observer_code(self):
        # Match the shipped PE layout (the small fixture normally moves .text to file offset 0x200).
        image = bytearray(self.heat_image())
        image[0x200:0x200] = bytes(0x200)
        struct.pack_into("<I", image, 0x180 + 12, 0x400)
        original = hashlib.sha256(image).hexdigest()
        stub = 0x400 + (0x3D9F60 - 0x1000)
        for offset, index in ((54, 613), (62, 612)):
            struct.pack_into("<I", image, stub + offset, index * 4)
        with patch.object(observer, "COOL_GAIN_EXE_SHA256", original):
            with patch.object(Path, "read_bytes", return_value=bytes(image)):
                profile = observer.profile_for_exe(Path("resource-append.exe"), observe_combat=True)
            self.assertEqual(profile["coolGainHeat"]["skill"], 612)
            self.assertEqual(profile["exeSha256"], hashlib.sha256(image).hexdigest())
            image[stub + 60] ^= 1
            with patch.object(Path, "read_bytes", return_value=bytes(image)), self.assertRaises(ValueError):
                observer.profile_for_exe(Path("modified-code.exe"), observe_combat=True)

    def test_heat_binding_uses_pe_mapping_and_current_stub_immediates(self):
        data = bytearray(self.heat_image())
        pe = struct.unpack_from("<I", data, 0x3C)[0]
        section = pe + 24 + struct.unpack_from("<H", data, pe + 20)[0]
        address, raw_size, raw = struct.unpack_from("<III", data, section + 12)
        moved_raw = (len(data) + 511) & ~511
        text = bytearray(data[raw:raw + raw_size])
        stub = 0x3D9F60 - address
        for offset, value in ((24, 72), (32, 68), (54, 80), (62, 76), (108, -37)):
            struct.pack_into("<i", text, stub + offset, value)
        data.extend(b"\0" * (moved_raw - len(data)) + text)
        struct.pack_into("<I", data, section + 20, moved_raw)
        profile = self.new_image_profile(data)
        self.assertEqual(profile["coolGainHeat"], {"group": 17, "skill": 19, "delta": -37, "returnRva": 0x3D9FD7})

    def test_known_heat_image_still_checks_native_abi_and_stub_binding(self):
        original = self.heat_image()
        for offset in (0x220980, 0x3D9160, 0x3D9160 + 24, 0x222AE6):
            data = bytearray(original); data[offset] ^= 1
            with self.subTest(offset=hex(offset)), patch.object(Path, "read_bytes", return_value=bytes(data)), patch.object(
                    observer, "COOL_GAIN_EXE_SHA256", hashlib.sha256(data).hexdigest(), create=True):
                with self.assertRaisesRegex(ValueError, "heat|Heat|Cool Gain"):
                    observer.profile_for_exe(Path("memory-only-bad-abi.exe"), observe_combat=True)
        self.run_node("assert.throws(()=>vm.runInNewContext(SOURCE,runtime),/signature/);assert.equal(hooks.size,0);",
                      before="signatures.get(base+0x221780)[0]^=1;", combat=True, heat=True)

    def test_heat_pairs_preserve_saved_victim_and_actual_before_after_values(self):
        self.run_node(r'''
vm.runInNewContext(SOURCE,runtime);freshHeat();const hook=requireHeatHook();
for(const address of [player,enemy,foreignActor]) {
  const call=heatCall(address);const before=new Map(memory);hook.onEnter.call(call);
  assert.deepEqual(memory,before,'entry must not write game memory');
  put(address+0x1910,17);put(address+0x1920,9);put(address+0x18E8,0);
  const after=new Map(memory);call.context.ecx=ptr(0);call.context.ebx=ptr(0);
  const result=Object.freeze({replace(){throw Error('native return changed');}});
  hook.onLeave.call(call,result);assert.deepEqual(memory,after,'leave must not write game memory');
}
const rows=ofType('combat_heat');assert.equal(rows.length,6);
for(let i=0;i<6;i+=2) {
 const a=rows[i],b=rows[i+1];assert.equal(a.stage,'enter');assert.equal(b.stage,'leave');assert.equal(a.heatSeq,b.heatSeq);
 assert.equal(a.actor,b.actor);assert.equal(a.heatRaw,500);assert.equal(b.heatRaw,17);
 assert.equal(a.reserveRaw,250);assert.equal(b.reserveRaw,9);assert.equal(a.heatState,3);assert.equal(b.heatState,0);
 assert.equal(a.capacityRaw,8000);assert.equal(a.delta,-100);assert.equal(a.sourceHit,ptr(hit).toString());assert.equal(a.sourceHitMatches,true);
 assert.equal(a.callerRva,0x3D9FD7);assert.equal(a.lastReplayFrame,44);assert.equal(a.tick,a.replayReadTick);
}
assert.deepEqual(rows.filter(e=>e.stage==='enter').map(e=>e.role),['player','enemy','other_meka']);
assert.deepEqual(rows.filter(e=>e.stage==='enter').map(e=>e.teamRaw),[1,2,1]);
assert.equal(ofType('gameplay_observer_error').length,0);
''', combat=True, heat=True)

    def test_heat_nonstub_calls_keep_raw_ebx_and_zero_heat_calls_are_not_deduplicated(self):
        self.run_node(r'''
vm.runInNewContext(SOURCE,runtime);freshHeat();const hook=requireHeatHook();put(player+0x1910,0);put(player+0x1920,0);
for(let i=0;i<3;i++){const call=heatCall(player,-100,base+0x61041B-0x400000,0xDEADBEEF);hook.onEnter.call(call);hook.onLeave.call(call);}
const rows=ofType('combat_heat');assert.equal(rows.length,6);
assert.equal(new Set(rows.filter(e=>e.stage==='enter').map(e=>e.heatSeq)).size,3);
for(const row of rows){assert.equal(row.heatRaw,0);assert.equal(row.reserveRaw,0);assert.equal(row.ebxRaw,'0xdeadbeef');assert.equal('sourceHit' in row,false);}
''', combat=True, heat=True)

    def test_heat_gate_ignores_other_players_and_requires_fresh_replay(self):
        self.run_node(r'''
vm.runInNewContext(SOURCE,runtime);const hook=requireHeatHook();
const invoke=()=>{const call=heatCall();hook.onEnter.call(call);hook.onLeave.call(call);};
invoke();assert.equal(ofType('combat_heat').length,0);
unreadable=player+0x1910;invoke();unreadable=null;
assert.equal(ofType('gameplay_observer_error').length,0,'outside replay scope must not inspect actor state during setup');
freshHeat();put(unit+0x2C,109);invoke();assert.equal(ofType('combat_heat').length,0);assert.equal(ofType('gameplay_observer_error').length,0);
put(unit+0x2C,113);global(0x479A5C,101);invoke();assert.equal(ofType('combat_heat').length,0);
assert.equal(ofType('gameplay_observer_error').at(-1).hook,'heat.enter');
''', combat=True, heat=True)

    def test_heat_rejects_ctama_or_changed_live_source_before_reading_meka_heat(self):
        for mutation in ("put(foreignActor,base+0x3F163C);put(foreignActor+0x158C,1);unreadable=foreignActor+0x1910;",
                         "put(foreignActor+0x158C,1);unreadable=foreignActor+0x1910;",
                         "put(hits,hit+4);", "put(phase+0x90C,hits+8);", "global(0x46CDF8,0);"):
            self.run_node(r'''
vm.runInNewContext(SOURCE,runtime);freshHeat();const hook=requireHeatHook();
'''+mutation+r'''
const call=heatCall(foreignActor);assert.doesNotThrow(()=>hook.onEnter.call(call));hook.onLeave.call(call);
assert.equal(ofType('combat_heat').length,0);assert.equal(ofType('gameplay_observer_error').at(-1).hook,'heat.enter');
''', combat=True, heat=True)

    def test_heat_pairs_are_invocation_local_and_leave_gaps_invalidate_batch(self):
        self.run_node(r'''
vm.runInNewContext(SOURCE,runtime);const api=armHeatBatch(),hook=requireHeatHook();
const first=heatCall(player),second=heatCall(foreignActor);hook.onEnter.call(first);hook.onEnter.call(second);
second.context.ecx=ptr(0);hook.onLeave.call(second);first.context.ecx=ptr(0);hook.onLeave.call(first);
const rows=ofType('combat_heat');assert.equal(rows.length,4);
assert.deepEqual(rows.map(e=>e.heatSeq),[1,2,2,1]);assert.deepEqual(rows.map(e=>e.roundEventSeq),[2,3,4,5]);
assert.equal(rows[2].actor,ptr(foreignActor).toString());assert.equal(rows[3].actor,ptr(player).toString());
const broken=heatCall();hook.onEnter.call(broken);unreadable=player+0x1920;assert.doesNotThrow(()=>hook.onLeave.call(broken));
unreadable=null;assert.ok(api.state().failure);assert.equal(ofType('gameplay_observer_error').at(-1).hook,'heat.leave');
''', combat=True, heat=True, batch=True)

    def test_heat_send_failure_and_replay_boundary_crossing_cannot_complete_pair(self):
        for mutation in ("sendFails=true;", "global(0x479A5C,101);", "put(player,base+0x3F163C);", "fire(0x0C2600,{ecx:otherReplay});"):
            self.run_node(r'''
vm.runInNewContext(SOURCE,runtime);const api=armHeatBatch(),hook=requireHeatHook(),call=heatCall();hook.onEnter.call(call);
'''+mutation+r'''
assert.doesNotThrow(()=>hook.onLeave.call(call));sendFails=false;assert.ok(api.state().failure);
assert.equal(ofType('combat_heat').filter(e=>e.stage==='leave').length,0);
''', combat=True, heat=True, batch=True)

    def test_final_frame_heat_pair_must_finish_before_round_seals(self):
        self.run_node(r'''
vm.runInNewContext(SOURCE,runtime);const api=armHeatBatch(),hook=requireHeatHook();
for(let frame=1;frame<120;frame++){global(0x479A5C,100+frame);put(replay+0x15A0,frame);fire(0x0C2600,{ecx:replay});}
put(replay+0x15A0,120);put(replay+0x159D,0);const call=heatCall();hook.onEnter.call(call);
assert.equal(api.sealAfterFrame(),null);hook.onLeave.call(call);global(0x479A5C,220);
const sealed=api.sealAfterFrame();assert.equal(sealed.valid,true);
const pair=ofType('combat_heat');assert.equal(pair.length,2);assert.equal(pair[0].roundId,1);assert.equal(pair[1].lastReplayFrame,119);
''', combat=True, heat=True, batch=True)

    def test_unfinished_heat_call_prevents_successful_round_seal(self):
        self.run_node(r'''
vm.runInNewContext(SOURCE,runtime);const api=armHeatBatch(),hook=requireHeatHook();
for(let frame=1;frame<120;frame++){global(0x479A5C,100+frame);put(replay+0x15A0,frame);fire(0x0C2600,{ecx:replay});}
put(replay+0x15A0,120);put(replay+0x159D,0);hook.onEnter.call(heatCall());global(0x479A5C,220);
assert.throws(()=>api.sealAfterFrame(),/heat|Heat/);assert.ok(api.state().failure);
''', combat=True, heat=True, batch=True)

    def test_record_profile_checks_real_thiscall_signature_before_install(self):
        data = bytearray(self.heat_image());data[0xC1A20] ^= 1
        with patch.object(Path,"read_bytes",return_value=bytes(data)), patch.object(
                observer,"COOL_GAIN_EXE_SHA256",hashlib.sha256(data).hexdigest()):
            with self.assertRaisesRegex(ValueError,"record|Record"):
                observer.profile_for_exe(Path('bad-record-abi.exe'),observe_combat=True)
        self.run_node("assert.throws(()=>vm.runInNewContext(SOURCE,runtime),/signature/);assert.equal(hooks.size,0);",
                      before="signatures.get(base+0xC2820)[0]^=1;",combat=True,heat=True,record=True)

    def test_record_commits_actual_counter_pair_and_full_hell_input_without_prefix_fabrication(self):
        self.run_node(r'''
vm.runInNewContext(SOURCE,runtime);setupRecording(37);const hook=requireRecordHook(),call=recordCall();
const before=new Map(memory);hook.onEnter.call(call);assert.deepEqual(memory,before);assert.equal(ofType('combat_record_input').length,0);
put(movie+0x15A0,38);call.context.ecx=ptr(foreignActor);const after=new Map(memory);
hook.onLeave.call(call,Object.freeze({replace(){throw Error('native return changed');}}));assert.deepEqual(memory,after);
const row=ofType('combat_record_input')[0];assert.ok(row,'native leave must publish the verified input');
assert.equal(row.inputSource,'hell_recording');assert.equal(row.recordingEpoch,1);assert.equal(row.startCounter,37);
assert.equal(row.counterBefore,37);assert.equal(row.counterAfter,38);assert.equal(row.edge,0xA5000800);assert.equal(row.held,0xF0000804);
assert.equal(row.stageRow,6);assert.equal(row.stageRank,16);assert.equal(row.player,ptr(player).toString());assert.equal(row.consumer,ptr(movie).toString());
assert.equal(row.tick,100);assert.equal(row.lastReplayFrame,null);assert.equal('valid' in row,false);assert.equal('inputFrames' in row,false);
assert.equal(row.inputCoverage,'observed_span');
''',combat=True,heat=True,record=True)

    def test_record_filters_training_playback_wrong_movie_and_other_character(self):
        for mutation in ("global(0x46CD5C,1);","global(0x46CD58,2);","put(movie+0x159C,0);",
                         "put(movie+0x159D,1);","global(0x46CD28,0);","put(unit+0x2C,109);"):
            self.run_node(r'''
vm.runInNewContext(SOURCE,runtime);setupRecording();requireRecordHook();
'''+mutation+r'''
recordOne();assert.equal(ofType('combat_record_input').length,0);assert.equal(ofType('gameplay_observer_error').length,0);
''',combat=True,heat=True,record=True)
        self.run_node(r'''
vm.runInNewContext(SOURCE,runtime);setupRecording();const hook=requireRecordHook(),call=recordCall(1,2,replay);
hook.onEnter.call(call);hook.onLeave.call(call);assert.equal(ofType('combat_record_input').length,0);
''',combat=True,heat=True,record=True)

    def test_bfe_hell_requires_verified_pair_and_preserves_input_and_target_identity(self):
        self.run_node(r'''
vm.runInNewContext(SOURCE,runtime);setupRecording(50);put(unit+0x2C,39);
global(0x8A7538,2);global(0x8A7540,8);recordOne();
assert.equal(ofType('combat_record_input').length,0);
const opponent=ptr(foreignActor).toString();
runtime.bheHellPair={player:ptr(player).toString(),meka:39,enemies:{[opponent]:3}};
global(0x8A7540,9);recordOne();assert.equal(ofType('combat_record_input').length,0);
global(0x8A7540,8);recordOne(0x100,0x100);
const row=ofType('combat_record_input')[0];assert.equal(row.capturedOriginalMeka,39);
assert.equal(row.startCounter,52);assert.equal(row.edge,0x100);assert.equal(row.held,0x100);
put(foreignActor+0x158,0x10190000);put(0x1019002c,3);
fire(0x223308,{esi:foreignActor,ecx:19});
const damage=ofType('combat_damage')[0];assert.equal(damage.role,'enemy');assert.equal(damage.meka,3);
assert.equal(damage.actor,opponent);assert.equal(damage.damage,19);
put(unit+0x2C,56);recordOne();assert.equal(ofType('combat_record_input').length,1);
assert.equal(ofType('gameplay_observer_error').at(-1).hook,'record.enter');
''',combat=True,heat=True,record=True)

    def test_heat_uses_verified_hell_recording_without_playback_hook(self):
        self.run_node(r'''
vm.runInNewContext(SOURCE,runtime);setupRecording();recordOne();const hook=requireHeatHook(),call=heatCall(foreignActor);
hook.onEnter.call(call);put(foreignActor+0x1910,400);hook.onLeave.call(call);
const pair=ofType('combat_heat');assert.equal(pair.length,2);
for(const row of pair){assert.equal(row.inputSource,'hell_recording');assert.equal(row.recordingEpoch,1);assert.equal(row.startCounter,0);
 assert.equal(row.counterBefore,0);assert.equal(row.counterAfter,1);assert.equal(row.recordingFrame,0);assert.equal(row.stageRow,6);assert.equal(row.stageRank,16);
 assert.equal(row.lastReplayFrame,null);assert.equal(row.lastReplayConsumer,null);assert.equal(row.replayReadTick,null);}
assert.equal(pair[1].heatRaw,400);assert.equal(ofType('combat_replay_input').length,0);assert.equal(ofType('gameplay_observer_error').length,0);
''',combat=True,heat=True,record=True)

    def test_record_duplicates_skips_and_unconfirmed_native_increment_form_gaps(self):
        for counter in (0,3):
            self.run_node(r'''
vm.runInNewContext(SOURCE,runtime);setupRecording();recordOne();put(movie+0x15A0,COUNTER);recordOne();
assert.equal(ofType('combat_record_input').length,1);assert.equal(ofType('gameplay_observer_error').at(-1).hook,'record.enter');
const hook=requireHeatHook(),call=heatCall();hook.onEnter.call(call);hook.onLeave.call(call);assert.equal(ofType('combat_heat').length,0);
'''.replace('COUNTER',str(counter)),combat=True,heat=True,record=True)
        for increment in (0,2):
            self.run_node(r'''
vm.runInNewContext(SOURCE,runtime);setupRecording();const hook=requireRecordHook(),call=recordCall();hook.onEnter.call(call);
put(movie+0x15A0,INCREMENT);hook.onLeave.call(call);assert.equal(ofType('combat_record_input').length,0);
assert.equal(ofType('gameplay_observer_error').at(-1).hook,'record.leave');
'''.replace('INCREMENT',str(increment)),combat=True,heat=True,record=True)

    def test_record_identity_read_send_or_tick_failure_never_establishes_heat_source(self):
        for mutation in ("global(0x46CF88,foreignActor);","global(0x8A7538,7);","global(0x8A7540,17);",
                         "global(0x479A5C,101);","unreadable=movie+0x15A0;","sendFails=true;"):
            self.run_node(r'''
vm.runInNewContext(SOURCE,runtime);setupRecording();const hook=requireRecordHook(),call=recordCall();hook.onEnter.call(call);put(movie+0x15A0,1);
'''+mutation+r'''
hook.onLeave.call(call);sendFails=false;unreadable=null;
assert.equal(ofType('combat_record_input').length,0);
if(ofType('gameplay_observer_error').length)assert.equal(ofType('gameplay_observer_error').at(-1).hook,'record.leave');
const heat=requireHeatHook(),h=heatCall();heat.onEnter.call(h);heat.onLeave.call(h);assert.equal(ofType('combat_heat').length,0);
''',combat=True,heat=True,record=True)
        self.run_node(r'''
vm.runInNewContext(SOURCE,runtime);setupRecording();unreadable=stack+8;const hook=requireRecordHook(),call=recordCall();
hook.onEnter.call(call);unreadable=null;hook.onLeave.call(call);assert.equal(ofType('combat_record_input').length,0);
assert.equal(ofType('gameplay_observer_error').at(-1).hook,'record.enter');
''',combat=True,heat=True,record=True)

    def test_record_end_clears_heat_cache_and_next_observed_span_has_new_epoch(self):
        self.run_node(r'''
vm.runInNewContext(SOURCE,runtime);setupRecording();recordOne();const heat=requireHeatHook();put(movie+0x159C,0);
let call=heatCall();heat.onEnter.call(call);heat.onLeave.call(call);assert.equal(ofType('combat_heat').length,0);
global(0x479A5C,200);setupRecording(12);recordOne();call=heatCall();heat.onEnter.call(call);heat.onLeave.call(call);
const rows=ofType('combat_record_input');assert.equal(rows.length,2);assert.equal(rows[0].recordingEpoch,1);assert.equal(rows[1].recordingEpoch,2);
assert.equal(rows[1].startCounter,12);assert.equal(ofType('combat_heat')[0].recordingEpoch,2);
assert.equal(ofType('gameplay_observer_error').length,0);
''',combat=True,heat=True,record=True)

    def test_record_death_hp_is_read_at_actual_native_commit(self):
        self.run_node(r'''
vm.runInNewContext(SOURCE,runtime);setupRecording();const hook=requireRecordHook(),call=recordCall();
put(player+0x161C,100);hook.onEnter.call(call);put(player+0x161C,0);put(movie+0x15A0,1);
const before=new Map(memory);hook.onLeave.call(call);assert.deepEqual(memory,before);
const row=ofType('combat_record_input')[0];assert.ok(row);
assert.equal(row.lastPlayerHp,0);assert.equal(row.playerHp,0);assert.equal(row.playerPresent,true);
assert.equal(row.playerDeathObserved,true);assert.equal(row.capturedOriginalPlayer,ptr(player).toString());
assert.equal(row.capturedOriginalUnit,ptr(unit).toString());assert.equal(ofType('gameplay_observer_error').length,0);
''',combat=True,heat=True,record=True)

    def test_record_death_then_null_preserves_native_span_without_old_actor_reads(self):
        self.run_node(r'''
vm.runInNewContext(SOURCE,runtime);setupRecording();put(player+0x161C,321);recordOne();
global(0x479A5C,101);put(player+0x161C,0);recordOne();
global(0x479A5C,102);global(0x46CF88,0);
const originalRead=Pointer.prototype.readU32;
Pointer.prototype.readU32=function(){
 if(this.value>=player&&this.value<player+0x2000||this.value>=unit&&this.value<unit+0x100)
   throw Error('departed player/unit dereferenced');
 return originalRead.call(this);
};
recordOne(0xAB000000,0);global(0x479A5C,103);recordOne(0,0);
const rows=ofType('combat_record_input');assert.equal(rows.length,4);
assert.deepEqual(rows.map(row=>row.counterBefore),[0,1,2,3]);
assert.equal(rows[0].lastPlayerHp,321);assert.equal(rows[0].playerDeathObserved,false);
for(const row of rows.slice(2)) {
 assert.equal(row.player,'0x0');assert.equal(row.playerUnit,null);assert.equal(row.playerPresent,false);
 assert.equal(row.playerDeathObserved,true);assert.equal(row.lastPlayerHp,0);assert.equal(row.playerHp,null);
 assert.equal(row.capturedOriginalPlayer,ptr(player).toString());assert.equal(row.capturedOriginalUnit,ptr(unit).toString());
 assert.equal(row.recordingEpoch,1);assert.equal(row.startCounter,0);
}
assert.equal(rows[2].edge,0xAB000000);
const heat=requireHeatHook(),call=heatCall(foreignActor);heat.onEnter.call(call);heat.onLeave.call(call);
assert.equal(ofType('combat_heat').length,0);assert.equal(ofType('gameplay_observer_error').length,0);
''',combat=True,heat=True,record=True)

    def test_record_death_exception_keeps_counter_stage_consumer_and_send_guards(self):
        for mutation in ("put(movie+0x15A0,9);recordOne();", "global(0x8A7538,7);recordOne();",
                         "global(0x8A7540,17);recordOne();",
                         "const hook=requireRecordHook(),call=recordCall(1,2,replay);hook.onEnter.call(call);hook.onLeave.call(call);",
                         "sendFails=true;recordOne();sendFails=false;"):
            self.run_node(r'''
vm.runInNewContext(SOURCE,runtime);setupRecording();put(player+0x161C,0);recordOne();
global(0x46CF88,0);global(0x479A5C,101);recordOne();
assert.equal(ofType('combat_record_input').length,2);
'''+mutation+r'''
recordOne();assert.equal(ofType('combat_record_input').length,2);
assert.ok(ofType('gameplay_observer_error').length>0);
''',combat=True,heat=True,record=True)

    def test_record_death_never_rebinds_a_nonnull_player_after_departure(self):
        for replacement in ('player', 'foreignActor'):
            self.run_node(r'''
vm.runInNewContext(SOURCE,runtime);setupRecording();put(player+0x161C,0);recordOne();
global(0x46CF88,0);global(0x479A5C,101);recordOne();
assert.equal(ofType('combat_record_input').length,2);
global(0x46CF88,REPLACEMENT);global(0x479A5C,102);recordOne();
assert.equal(ofType('combat_record_input').length,2);assert.equal(ofType('gameplay_observer_error').at(-1).hook,'record.enter');
'''.replace('REPLACEMENT',replacement),combat=True,heat=True,record=True)

    def test_record_null_without_a_committed_zero_hp_remains_a_gap(self):
        for hp in (100, -1):
            self.run_node(r'''
vm.runInNewContext(SOURCE,runtime);setupRecording();put(player+0x161C,HP);recordOne();
global(0x46CF88,0);recordOne();
assert.equal(ofType('combat_record_input').length,1);assert.equal(ofType('gameplay_observer_error').at(-1).hook,'record.enter');
'''.replace('HP',str(hp)),combat=True,heat=True,record=True)
        self.run_node(r'''
vm.runInNewContext(SOURCE,runtime);setupRecording();put(player+0x161C,0);
const hook=requireRecordHook(),call=recordCall();hook.onEnter.call(call);put(movie+0x15A0,1);global(0x46CF88,0);hook.onLeave.call(call);
assert.equal(ofType('combat_record_input').length,0);assert.equal(ofType('gameplay_observer_error').at(-1).hook,'record.leave');
''',combat=True,heat=True,record=True)

    def test_record_death_metadata_clears_only_when_native_recording_has_ended(self):
        self.run_node(r'''
vm.runInNewContext(SOURCE,runtime);setupRecording();put(player+0x161C,0);recordOne();
global(0x46CF88,0);global(0x479A5C,101);recordOne();
put(movie+0x159C,0);const heat=requireHeatHook(),call=heatCall(foreignActor);heat.onEnter.call(call);heat.onLeave.call(call);
global(0x479A5C,200);global(0x46CF88,player);put(player+0x161C,700);setupRecording();recordOne();
const rows=ofType('combat_record_input');assert.equal(rows.length,3);assert.equal(rows[1].recordingEpoch,1);
assert.equal(rows[2].recordingEpoch,2);assert.equal(rows[2].startCounter,0);assert.equal(rows[2].playerPresent,true);
assert.equal(rows[2].playerDeathObserved,false);assert.equal(rows[2].lastPlayerHp,700);
assert.equal(ofType('gameplay_observer_error').length,0);
''',combat=True,heat=True,record=True)

    def test_stale_recording_input_is_a_gap_and_cannot_be_relabelled_as_playback(self):
        self.run_node(r'''
vm.runInNewContext(SOURCE,runtime);setupRecording();recordOne();global(0x479A5C,101);
const heat=requireHeatHook(),call=heatCall();heat.onEnter.call(call);heat.onLeave.call(call);
assert.equal(ofType('combat_heat').length,0);assert.equal(ofType('gameplay_observer_error').at(-1).hook,'heat.enter');
recordOne();assert.equal(ofType('combat_record_input').length,1,'a gap cannot silently resume an apparently intact span');
''',combat=True,heat=True,record=True)

    def test_record_to_playback_keeps_source_types_separate(self):
        self.run_node(r'''
vm.runInNewContext(SOURCE,runtime);setupRecording();recordOne();put(movie+0x159C,0);global(0x46CD5C,1);
freshHeat();const heat=requireHeatHook(),call=heatCall();heat.onEnter.call(call);heat.onLeave.call(call);
const rows=ofType('combat_heat');assert.equal(rows.length,2);assert.equal(rows[0].inputSource,'replay');
assert.equal(rows[0].lastReplayFrame,44);assert.equal('recordingEpoch' in rows[0],false);assert.equal(ofType('gameplay_observer_error').length,0);
''',combat=True,heat=True,record=True)

    def test_record_waits_for_initial_player_and_marks_the_actual_late_start(self):
        self.run_node(r'''
vm.runInNewContext(SOURCE,runtime);setupRecording(9);global(0x46CF88,0);recordOne();
assert.equal(ofType('combat_record_input').length,0);assert.equal(ofType('gameplay_observer_error').length,0);
global(0x46CF88,player);recordOne();const row=ofType('combat_record_input')[0];assert.equal(row.startCounter,10);assert.equal(row.counterBefore,10);
''',combat=True,heat=True,record=True)

    def test_foreign_movie_inside_an_active_recording_is_an_explicit_gap(self):
        self.run_node(r'''
vm.runInNewContext(SOURCE,runtime);setupRecording();recordOne();const hook=requireRecordHook(),call=recordCall(1,2,replay);
hook.onEnter.call(call);hook.onLeave.call(call);assert.equal(ofType('gameplay_observer_error').at(-1).hook,'record.enter');
recordOne();assert.equal(ofType('combat_record_input').length,1);
''',combat=True,heat=True,record=True)

    def test_record_send_gap_is_reported_after_transport_recovers_without_resuming_span(self):
        self.run_node(r'''
vm.runInNewContext(SOURCE,runtime);setupRecording();const hook=requireRecordHook(),call=recordCall();hook.onEnter.call(call);put(movie+0x15A0,1);
sendFails=true;hook.onLeave.call(call);sendFails=false;recordOne();
assert.equal(ofType('combat_record_input').length,0);const gap=ofType('gameplay_observer_error').at(-1);
assert.ok(gap);assert.equal(gap.inputSource,'hell_recording');assert.equal(gap.recordingEpoch,1);
''',combat=True,heat=True,record=True)

    def test_combat_launch_requires_gameplay_and_explicitly_forwards_both_options(self):
        self.assertIn("observe_combat", inspect.signature(harness.launch_case).parameters)
        with patch.object(harness, "launch_case", return_value=0) as launch:
            self.assertEqual(harness.main(["launch", "--case", "offline", "--observe-gameplay", "--observe-combat"]), 0)
            self.assertTrue(launch.call_args.kwargs["observe_gameplay"])
            self.assertTrue(launch.call_args.kwargs["observe_combat"])
        with patch.object(harness, "launch_case", return_value=0) as launch:
            self.assertEqual(harness.main(["launch", "--case", "offline", "--observe-combat"]), 1)
            launch.assert_not_called()
        case = Path(__file__).resolve().parents[1] / "target/bhe-observer-checks/not-created"
        with self.assertRaisesRegex(ValueError, "gameplay"):
            harness.launch_case(case, observe_combat=True)
        with self.assertRaisesRegex(ValueError, "gameplay"):
            harness._launch_case(case, prepared_manifest={}, observe_combat=True)

    def test_combat_profile_generation_precedes_process_creation_and_lock_file(self):
        self.assertIn("observe_combat", inspect.signature(harness._launch_case).parameters)
        case = Path(__file__).resolve().parents[1] / "target/bhe-observer-checks/not-created"
        with patch.object(observer, "observer_script", side_effect=ValueError("combat profile checked")) as source, \
                patch.object(harness, "OwnedProcess") as native:
            with self.assertRaisesRegex(ValueError, "combat profile checked"):
                harness._launch_case(case, prepared_manifest={"exe_name": "known.exe"},
                                     observe_gameplay=True, observe_combat=True)
            source.assert_called_once_with(case / "game/known.exe", observe_combat=True)
            native.assert_not_called()
        self.assertFalse(case.exists())


if __name__ == "__main__":
    unittest.main()
