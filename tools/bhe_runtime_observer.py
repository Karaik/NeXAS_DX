"""Passive, profile-pinned BSDX observations recovered from preserved case09 logs.

The hooks only read registers/memory and send discrete events. Menu completion
requires the native READY site and the same accepted request; release is not READY.
"""

import hashlib
import json
from pathlib import Path
import struct

from bhe_background_test import MENU_ACTORS


KNOWN_EXE_SHA256 = "1ac677991627e60ed4095d1874733dcc490d03182c99aaa5067bf8c1b856ebae"
COOL_GAIN_EXE_SHA256 = "bc7e33c962a697c30d4c6f2684350c8a9a0a6fac16066a55dd1a1e1b2bc24ce9"
# Same game and observation sites, with the save-title length check from ExePatchProfile.
TITLE_FIXED_COOL_GAIN_EXE_SHA256 = "5e4beb9a5f33dc23b3bee6d3aaf4ea6e00d6d32009b5b2dbd458ad71a1cc1a55"
TOORU_VOICE_EXE_SHA256 = "41a12d188d90b085908833b9482abe132f265926131f4d0936ab2871feac924b"
TRIO_VOICE_EXE_SHA256 = "59153a150a8915e819860b8ec702d6e772673c1edd363159b5edc08f72917950"
TRIO_GEAR_EXE_SHA256 = "727a65a9c8694b36e2d5004b2bfc2ca8210f35cc296b34af44c3ccafb47e8ac5"
SECOND_COMPATIBILITY_EXE_SHA256 = "4f5832e6bd5b950c60538130cdf410c513b879fa5b77464a982bb1ffd27e1e3f"
LEVIATHAN_EXE_SHA256 = "4eae53c9420cf6bd79c038a884d07f2653fe20580b3bdd9cb2fe74ec3ca094ba"
# The working-slot fix changes no gameplay, voice or replay observation sites.
EIGHT_TRAINING_EXE_SHA256 = "c49d214d05a70d5182c34f2acb65c42cb7209d0adb8310be6b56d948e4741381"
APPENDED_TOORU_EXE_SHA256 = "8ed55d3147994cee785acc0680cc59971bc65d850503aea1f4c1336ff882a8c2"
APPENDED_TRIO_EXE_SHA256 = "a21574e3f73e140adf19ab7bd49c680363eab58e4be44bf73367b3c0c7ca328e"
APPENDED_SECOND_EXE_SHA256 = "d46be3aeeab30631792af707cd5dd93dca32e7e2733f44de1c31f35099810821"
PAGED_TOORU_EXE_SHA256 = "c736607db1f0e2190e061087068fac6aa7b038e56649880187b7f7e3fb34ba5d"
PAGED_TRIO_EXE_SHA256 = "0674a41f671176d05fe55d86c5ca9b670486b33262a6dcddc6200a859dc20c07"
PAGED_SECOND_EXE_SHA256 = "b70a3724603e7d37ae9c3472f784576402dd97f5c319ad835c72fe5692ace30f"
PAGED_ROSTER_EXE_SHA256 = "69aa5fc512678da31e9db639f81686e797d2283a2dedab6e33953591fc5d97a0"
NIGHTMARE_PRE_ICON_SHA256 = "512662956a194f9746ede962b5457d2f02e1adf75f56541de34ac01a9e0181fa"
PAGED_NEKO_EXE_SHA256 = "305409027d48d521f9f4cbf9c473b8609a104e64ea7b37a810560726da5ad8c0"
NX1_EXE_SHA256 = "886c0eba394bfb6cf7494cb9deb0abcbd9b9fba40df846635a652acb71a3a098"
LEGACY_EXIT_EXE_SHA256 = "d9ca5d032189d782f8900cfb085a0af98c025d360a2baf9637377efde140f28e"
PAGED_SELECTOR_EXES = {PAGED_TOORU_EXE_SHA256, PAGED_TRIO_EXE_SHA256, PAGED_SECOND_EXE_SHA256,
                       PAGED_ROSTER_EXE_SHA256, PAGED_NEKO_EXE_SHA256, NIGHTMARE_PRE_ICON_SHA256,
                       NX1_EXE_SHA256, LEGACY_EXIT_EXE_SHA256,
                       "119bc2346d0fb9206a8d7ea2c1ec1e6419a0347cee15177dfdb50eec939280cc",  # pre-option 127-unit build
                       "15a14cf8e2eb28bc627eda3e7f2338b2b5cf5907de3f36fc223b22bc07fb55be",  # first 256-row build
                       "ec18ebe10ca564681248d0e980125e7c6b8a272115b67b7d6b665d456c103da7"}  # original preview build
APPENDED_ROSTER_EXE_SHA256 = "f3a07a1d6148ac0bf819dec12faa1966bff40c15b89866620ebc620567fc6d80"
IMAGE_BASE = 0x400000
HOOKS = (("request", 0x1FE030), ("start", 0x220A6C),
         ("ready", 0x1FF58F), ("release", 0x21CC30))
COMBAT_HOOKS = (("damage", 0x223308), ("use", 0x209090), ("reset", 0x2097D0),
                ("replay", 0x0C2600), ("reaction", 0x22389C),
                ("recovery", 0x21E760), ("motion", 0x21B540), ("cancel", 0x2206E0))
# Combat sources: combo-yuri-follow-20261029-04, decoded log lines 154..159;
# motion: motoki-flight-suffix-20261029-02, decoded line 266.
# cancel: verified 6206E0 thiscall entry, no stack arguments; native return is not acceptance.
# Source: preserved case09 runtime.cdb.log.json, decoded text lines 176..179.
# START bytes also appear in input-resume combo.cdb.log.json, text line 179.


def matches_relocated_cooling_skill(data):
    # In the pinned DX image the Cool Gain adapter starts at file offset 0x3D9360.
    # SouCoolGainReturnProtocolFixer.victimHeatStub stores the end/start of one WAZ table entry here.
    end_offset = 0x3D9360 + 54
    start_offset = 0x3D9360 + 62
    if len(data) < start_offset + 4:
        return False
    end, = struct.unpack_from("<I", data, end_offset)
    start, = struct.unpack_from("<I", data, start_offset)
    if start % 4 or end != start + 4:
        return False
    reference = bytearray(data)
    # The original verified image binds slot 544. Restore only its two operands in memory for comparison.
    struct.pack_into("<I", reference, start_offset, 544 * 4)
    struct.pack_into("<I", reference, end_offset, 545 * 4)
    return hashlib.sha256(reference).hexdigest() in (COOL_GAIN_EXE_SHA256, TITLE_FIXED_COOL_GAIN_EXE_SHA256)


def profile_for_exe(exe_path, *, observe_combat=False):
    """Read the exact known image and map hook RVAs through its PE sections."""
    data = Path(exe_path).read_bytes()
    digest = hashlib.sha256(data).hexdigest()
    cool_gain_image = digest in PAGED_SELECTOR_EXES or digest in (COOL_GAIN_EXE_SHA256, TOORU_VOICE_EXE_SHA256,
                                 TRIO_VOICE_EXE_SHA256, TRIO_GEAR_EXE_SHA256, SECOND_COMPATIBILITY_EXE_SHA256,
                                 LEVIATHAN_EXE_SHA256, EIGHT_TRAINING_EXE_SHA256, APPENDED_TOORU_EXE_SHA256,
                                 APPENDED_TRIO_EXE_SHA256, APPENDED_SECOND_EXE_SHA256, APPENDED_ROSTER_EXE_SHA256) or (
        digest != KNOWN_EXE_SHA256 and matches_relocated_cooling_skill(data))
    if not cool_gain_image and digest != KNOWN_EXE_SHA256:
        raise ValueError(f"Unknown gameplay observer EXE SHA256: {digest}")

    def number(offset, fmt):
        if offset < 0 or offset + struct.calcsize(fmt) > len(data):
            raise ValueError("Truncated gameplay observer PE image")
        return struct.unpack_from(fmt, data, offset)[0]

    if data[:2] != b"MZ":
        raise ValueError("Gameplay observer requires a PE image")
    pe = number(0x3C, "<I")
    if pe < 0x40 or data[pe:pe + 4] != b"PE\0\0" or number(pe + 4, "<H") != 0x14C:
        raise ValueError("Gameplay observer requires the known x86 PE image")
    sections, optional_size = number(pe + 6, "<H"), number(pe + 20, "<H")
    optional = pe + 24
    if not 1 <= sections <= 96 or optional_size < 96:
        raise ValueError("Unsupported gameplay observer PE headers")
    if number(optional, "<H") != 0x10B or number(optional + 28, "<I") != IMAGE_BASE:
        raise ValueError("Gameplay observer PE32 image base mismatch")
    image_size = number(optional + 56, "<I")
    table = optional + optional_size
    if table + sections * 40 > len(data):
        raise ValueError("Truncated gameplay observer PE sections")
    def mapped(name, rva, size):
        candidates = []
        for index in range(sections):
            entry = table + index * 40
            virtual_size, address, raw_size, raw = struct.unpack_from("<IIII", data, entry + 8)
            if address <= rva < address + max(virtual_size, raw_size):
                delta = rva - address
                if delta + size > raw_size or raw + delta + size > len(data):
                    raise ValueError(f"Unbacked gameplay observer hook: {name}")
                candidates.append(raw + delta)
        if len(candidates) != 1 or rva + size > image_size:
            raise ValueError(f"Ambiguous or unmapped gameplay observer hook: {name}")
        return data[candidates[0]:candidates[0] + size]

    heat_enabled = observe_combat and cool_gain_image
    hooks = []
    for name, rva in HOOKS + (COMBAT_HOOKS if observe_combat else ()) + (
            (("heat", 0x221780), ("record", 0xC2820)) if heat_enabled else ()):
        expected = mapped(name, rva, 16)
        if name == "start" and expected[:6] != bytes.fromhex("89be38180000"):
            raise ValueError("Historical START instruction signature mismatch")
        if name == "replay" and expected[:10] != bytes.fromhex("568bf180be9d15000000"):
            raise ValueError("Replay active-byte instruction signature mismatch")
        if name == "heat" and expected != bytes.fromhex("8b442404568bf185c07e480186101900"):
            raise ValueError("Native heat thiscall entry signature mismatch")
        if name == "record" and expected != bytes.fromhex("83ec08568bf180be9c1500000074238b"):
            raise ValueError("Native recording thiscall entry signature mismatch")
        hooks.append({"name": name, "rva": rva, "expected": expected.hex()})
    profile = {"exeSha256": digest, "imageBase": IMAGE_BASE, "hooks": hooks,
               "observeCombat": bool(observe_combat)}
    if heat_enabled:
        stub = bytearray(mapped("Cool Gain heat stub", 0x3D9F60, 130))
        group_end, group_start, skill_end, skill_start, delta = (
            struct.unpack_from("<i", stub, offset)[0] for offset in (24, 32, 54, 62, 108))
        if (group_start < 0 or skill_start < 0 or group_start % 4 or skill_start % 4
                or group_end != group_start + 4 or skill_end != skill_start + 4):
            raise ValueError("Cool Gain heat group/skill binding mismatch")
        for offset in (24, 32, 54, 62, 108):
            stub[offset:offset + 4] = b"\0" * 4
        protocol = bytes.fromhex(
            "60a1f8cd860085c0746d8b48108b501439d1776329ca81fa0000000072598b8100000000"
            "85c0744f8b48788b507c39d1774529ca81fa00000000723b8b810000000085c07431"
            "8b48543b485873298b0185c074238b88080900008b900c09000029ca83fa0475103b19750c"
            "680000000089f1e8a977e4ff61837c241000e90999e4ff")
        jump = b"\xe9" + struct.pack("<i", 0x3D9F60 - (0x2238E6 + 5))
        if bytes(stub) != protocol or mapped("Cool Gain heat callback", 0x2238E6, 5) != jump:
            raise ValueError("Cool Gain heat callback/stub ABI mismatch")
        profile["coolGainHeat"] = {"group": group_start // 4, "skill": skill_start // 4,
                                  "delta": delta, "returnRva": 0x3D9FD7}
    return profile


def require_menu_actor(actor):
    """Keep normal UI selection and the passive observer on the same actor set."""
    if type(actor) is not int or actor not in MENU_ACTORS:
        raise ValueError(f"Menu actor must be one of {MENU_ACTORS}")


def observer_script(exe_path, *, observe_combat=False, replay_batch=False, menu_actor=None):
    """Validate before creating a process, then emit its passive Frida script."""
    profile = profile_for_exe(exe_path, observe_combat=observe_combat)
    if isinstance(menu_actor, tuple):
        for actor in menu_actor:
            require_menu_actor(actor)
        if not menu_actor or len(set(menu_actor)) != len(menu_actor):
            raise ValueError("Expected distinct actors in preview order")
        profile["menuActors"] = list(menu_actor)
        profile["menuActor"] = menu_actor[0]
    elif menu_actor is not None:
        require_menu_actor(menu_actor)
        profile["menuActor"] = menu_actor
    if replay_batch:
        if not observe_combat:
            raise ValueError("Replay batch requires combat observation")
        profile["replayBatch"] = True
    return _render(profile)


def _render(profile):
    return "(function () {\n'use strict';\nconst profile = " + json.dumps(profile) + r''';
if (Process.arch !== 'ia32' || Process.pointerSize !== 4)
  throw new Error('Gameplay observer requires the known x86 runtime');
const base = Process.mainModule.base;
const installed = [];
let sequence = 0, startSequence = 0, cancelSequence = 0, cancelPending = 0, request = null;
let menuActor = profile.menuActor === undefined ? 113 : profile.menuActor;
let menuEventPrefix = menuActor === 113 ? 'sou_' : 'actor_';
let menuIndex = 0;
if (profile.menuActors) {
  // The controller calls this only at a normal training return. A matching
  // weapon number or reused pointer must never transfer an old request.
  globalThis.__nexasAdvancePreview = (index, actor) => {
    if (index !== menuIndex + 1 || index >= profile.menuActors.length || actor !== profile.menuActors[index])
      throw new Error('Unexpected menu observer transition');
    request = null;
    menuIndex = index;
    menuActor = actor;
    menuEventPrefix = actor === 113 ? 'sou_' : 'actor_';
  };
}
let heatSequence = 0, heatPending = 0;
let replayFrame = null, replayConsumer = null, replayReadTick = null, previousInput = null;
let recordingSequence = 0, recordingState = null, recordingCache = null;
function globalPointer(rva) { return base.add(rva).readPointer(); }
function mode() { return base.add(0x46cd23).readU8(); }
function tick() { return base.add(0x479a5c).readU32(); }
function counts() {
  return {tama: base.add(0x46ce8c).readU32(), script: base.add(0x46cea8).readU32()};
}
function requireReadable(address, size) {
  if (address.isNull()) throw new Error('Null gameplay observation pointer');
  const range = Process.findRangeByAddress(address);
  if (range === null || !range.protection.includes('r') ||
      address.add(size).sub(range.base).toUInt32() > range.size)
    throw new Error('Unreadable gameplay observation span: ' + address);
  return address;
}
function actor(address) {
  requireReadable(address, 0x1940);
  const unit = requireReadable(address.add(0x158).readPointer(), 0x30);
  const result = {actor: address.toString(), meka: unit.add(0x2c).readU32(),
    active: address.add(0x18dc).readS32(), group: address.add(0x15b8).readU32(),
    skill: address.add(0x15bc).readU32(), entry: address.add(0x15c0).readU32(),
    block: address.add(0x15c4).readU32(), slot71Clock: address.add(0x1480).readU32(),
    state: address.add(0x188c).readU32(), zRaw: address.add(0xa8).readS32(),
    hp: address.add(0x161c).readS32(), maxHp: address.add(0x1618).readS32()};
  if (profile.observeCombat) Object.assign(result, {
    control: address.add(0x18ec).readS32(), nextState: address.add(0x1890).readS32(),
    pendingReaction: address.add(0x18f0).readS32(), reaction: address.add(0x18f4).readS32(),
    heatRaw: address.add(0x1910).readS32(), normalGate: address.add(0x1900).readS32(),
    sdGate: address.add(0x1904).readS32(), sdBudgetRaw: address.add(0x1928).readS32(),
    fcRaw: address.add(0x1934).readS32()
  }); // Raw gates/budget are observations, not an assertion that SD is available.
  return result;
}
const batchEnabled=profile.replayBatch===true;
let batchRound=null, batchFailure=null;
function clearReplayCache() { replayFrame=null;replayConsumer=null;replayReadTick=null;previousInput=null; }
function batchCopy(value) { return value===null?null:JSON.parse(JSON.stringify(value)); }
function failBatch(reason) {
  if(batchFailure===null) batchFailure=String(reason);
  clearReplayCache();throw new Error('Replay batch invalid: '+batchFailure);
}
function batchSettings() {
  const speed=base.add(0x474efc).readU32(),loop=base.add(0x474f04).readU32(),pending=base.add(0x470c9e).readU8();
  if(speed!==1) failBatch('expected default 1x speed, observed '+speed);
  if(loop!==0||pending!==0) failBatch('automatic loop/restart is enabled');
}
function batchMarker() {
  const consumer=ptr(batchRound.epoch.consumer);
  return {tick:tick(),counter:consumer.add(0x15a0).readU32(),active:consumer.add(0x159d).readU8(),
    player:globalPointer(0x46cf88).toString(),consumer:consumer.toString()};
}
function compactObservation() {
  return batchEnabled&&batchRound!==null&&batchRound.epoch!==null&&!batchRound.sealed&&
    batchRound.spec.compact_observation===true;
}
function validateBatch(consumer=null) {
  if(batchFailure!==null) throw new Error('Replay batch invalid: '+batchFailure);
  if(!batchRound||!batchRound.epoch||batchRound.sealed) return null;
  batchSettings();
  const marker=batchMarker(),epoch=batchRound.epoch,previous=batchRound.last;
  if(consumer!==null&&consumer.toString()!==epoch.consumer) failBatch('replay consumer changed');
  if(marker.player!==epoch.player||marker.tick<previous.tick||marker.counter<previous.counter||
     marker.counter>batchRound.spec.frames||Math.abs((marker.tick-marker.counter)-(epoch.startTick-epoch.startCounter))>1||
     (marker.active!==1&&!(marker.active===0&&marker.counter===batchRound.spec.frames)))
    failBatch('player, replay counter/activity or fixed tick-counter anchor changed');
  // arm() validated the full player and unit. Poll only the live identity of
  // that same player. A changed pointer or unreadable field fails the epoch.
  const player=ptr(marker.player);
  if(compactObservation()) {
    try {
      const current=player.add(0x158).readPointer();
      if(current.isNull()||current.toString()!==batchRound.unit||current.add(0x2c).readU32()!==batchRound.spec.player_meka)
        failBatch('player identity changed');
    } catch(error) { failBatch(error.message); }
  } else if(actor(player).meka!==batchRound.spec.player_meka) failBatch('player identity changed');
  batchRound.last=marker;return marker;
}
if(batchEnabled) globalThis.bheReplayObserver={
  prepare(spec) {
    if(batchFailure!==null) throw new Error('Replay batch failed: '+batchFailure);
    if(batchRound&&(!batchRound.sealed||!batchRound.exited)) throw new Error('Previous replay epoch is not sealed and exited');
    const next=batchRound?batchRound.spec.round_id+1:1;
    if(!spec||spec.round_id!==next||next>100||!Number.isInteger(spec.frames)||spec.frames<120||spec.frames>3600||
       ![spec.replay_sha256,spec.input_sha256,spec.seed_sha256].every(value=>typeof value==='string'&&/^[0-9a-f]{64}$/.test(value)))
      throw new Error('Invalid replay round identity');
    batchSettings();clearReplayCache();request=null;
    batchRound={spec:batchCopy(spec),epoch:null,last:null,nextFrame:0,inputFrames:0,eventCount:0,lastReadTick:null,sealed:null,exited:false};
  },
  arm(identity) {
    if(batchFailure!==null) throw new Error('Replay batch failed: '+batchFailure);
    if(!batchRound||batchRound.epoch||batchRound.sealed) throw new Error('Replay epoch missing, already armed or sealed');
    const spec=batchRound.spec;
    if(identity.roundId!==spec.round_id||identity.replaySha256!==spec.replay_sha256||
       identity.inputSha256!==spec.input_sha256||identity.seedSha256!==spec.seed_sha256)
      failBatch('loaded replay file/input/seed identity mismatch');
    batchSettings();
    const consumer=requireReadable(ptr(identity.consumer),0x15a8),player=globalPointer(0x46cf88);
    if(consumer.add(0x159d).readU8()!==1||consumer.add(0x15a0).readU32()!==0||player.isNull()||actor(player).meka!==spec.player_meka)
      failBatch('expected fresh replay active at counter zero with the requested player');
    const now=tick();
    batchRound.epoch={startTick:now,startCounter:0,player:player.toString(),consumer:consumer.toString()};
    batchRound.unit=player.add(0x158).readPointer().toString();
    batchRound.last={tick:now,counter:0,active:1,player:player.toString(),consumer:consumer.toString()};
    clearReplayCache();
    send({type:'replay_round_armed',roundId:spec.round_id,replaySlot:spec.replay_slot,
      replaySha256:spec.replay_sha256,inputSha256:spec.input_sha256,seedSha256:spec.seed_sha256,epoch:batchCopy(batchRound.epoch)});
    return batchCopy(batchRound.epoch);
  },
  sealAfterFrame() {
    if(batchFailure!==null) throw new Error('Replay batch failed: '+batchFailure);
    if(!batchRound||!batchRound.epoch||batchRound.sealed) return null;
    const marker=validateBatch();
    if(marker.active!==0) return null;
    // 4C2600 clears active before the last simulation finishes. The original
    // frame increments global tick after simulation; do not seal inside it.
    if(marker.tick===batchRound.lastReadTick) return null;
    if(cancelPending!==0) failBatch('cancel observation is still pending at the final frame');
    if(heatPending!==0) failBatch('heat observation is still pending at the final frame');
    if(batchRound.inputFrames!==batchRound.spec.frames||batchRound.nextFrame!==batchRound.spec.frames||
       marker.tick!==batchRound.lastReadTick+1) failBatch('last input/simulation frame was not fully observed');
    const spec=batchRound.spec;
    batchRound.sealed={roundId:spec.round_id,replaySlot:spec.replay_slot,
      replaySha256:spec.replay_sha256,inputSha256:spec.input_sha256,seedSha256:spec.seed_sha256,
      epoch:batchCopy(batchRound.epoch),terminal:marker,inputFrames:batchRound.inputFrames,eventCount:batchRound.eventCount,valid:true};
    clearReplayCache();send({type:'replay_round_sealed',...batchCopy(batchRound.sealed)});
    return batchCopy(batchRound.sealed);
  },
  exited() {
    if(batchFailure!==null) throw new Error('Replay batch failed: '+batchFailure);
    if(!batchRound||!batchRound.sealed||batchRound.exited) throw new Error('Replay epoch is not ready for exit acknowledgement');
    if(base.add(0x46cd28).readU8()!==0||base.add(0x470c9c).readU8()!==0||base.add(0x470c9d).readU8()!==0||
       ptr(batchRound.epoch.consumer).add(0x159d).readU8()!==0) failBatch('Replay lifecycle has not exited');
    batchRound.exited=true;clearReplayCache();
  },
  state() {
    if(batchRound&&batchRound.epoch&&!batchRound.sealed&&batchFailure===null) validateBatch();
    return {failure:batchFailure,armed:!!(batchRound&&batchRound.epoch),sealed:batchRound?batchCopy(batchRound.sealed):null};
  }
};

function emit(type, fields) {
  const metadata = {type: type, tick: tick()};
  if (profile.menuActors) metadata.menuIndex = menuIndex;
  if (profile.observeCombat) Object.assign(metadata, {lastReplayFrame: replayFrame,
    lastReplayConsumer: replayConsumer, replayReadTick: replayReadTick});
  if(batchEnabled) {
    const current=batchRound&&batchRound.epoch&&!batchRound.sealed&&batchFailure===null;
    if(current) { validateBatch();metadata.roundId=batchRound.spec.round_id;metadata.roundEventSeq=++batchRound.eventCount; }
    else { metadata.roundId=null;metadata.lastReplayFrame=null;metadata.lastReplayConsumer=null;metadata.replayReadTick=null; }
  }
  const event=Object.assign(metadata,fields);
  send(event);
  if((type==='combat_damage'||type==='combat_reaction_applied')&&event.role==='enemy'&&globalThis.bheSingleReplayEnemyHp)
    globalThis.bheSingleReplayEnemyHp(event);
}
function observationGap(name, error) {
  recordingCache=null;
  if(recordingState!==null) {recordingState.failed=true;recordingState.gap=String(error);}
  if(batchEnabled&&batchRound&&batchRound.epoch&&!batchRound.sealed&&batchFailure===null) batchFailure=String(error);
  const invalidated = request === null ? null : request.sequence;
  request = null; // An observation gap must never close a stale request later.
  clearReplayCache();
  try { send({type: 'gameplay_observer_error', hook: name,
    invalidatedRequestSeq: invalidated, ...(batchEnabled?{roundId:batchRound?batchRound.spec.round_id:null}:{}),
    ...(recordingState?{inputSource:'hell_recording',recordingEpoch:recordingState.epoch}:{}),error: String(error)});
    if(recordingState!==null) recordingState.gapReported=true;
  }
  catch (_) { /* Diagnostics must not escape into the observed game. */ }
}
function observe(name, callback) {
  const onHit = function () {
    try { callback(this.context); }
    catch (error) { observationGap(name, error); }
  };
  // Frida's instruction-probe form avoids function return-address/leave handling
  // at these four sites, where the native prologue has already changed the stack.
  return ['start', 'ready', 'damage', 'reaction'].includes(name) ? onHit : {onEnter: onHit};
}
function descriptorMatches(current) {
  requireReadable(current, 8);
  return current.equals(request.descriptor) && current.readS32() === request.weapon &&
    current.add(4).readS32() === request.variant;
}
function invalidateForeignMenuRequest(actualMeka) {
  if (profile.menuActor === undefined || request === null || request.meka === actualMeka) return;
  const previous = request;
  request = null;
  if (!previous.ready) emit(menuEventPrefix + 'menu_superseded', {requestSeq: previous.sequence,
    meka: previous.meka, weapon: previous.weapon, acceptedStarts: previous.acceptedStarts, nextMeka: actualMeka});
}
function menuRequest(context) {
  if (mode() !== 1 || !context.ecx.equals(globalPointer(0x46ce14))) return;
  const meka = base.add(0x46cd54).readU32();
  if (meka !== menuActor) { invalidateForeignMenuRequest(meka); return; }
  const preview = requireReadable(context.ecx, 0x154);
  const descriptor = requireReadable(context.esp, 8).add(4).readPointer();
  // 4B8AB0 explicitly initializes 5FE030 with NULL. Changing to an empty
  // equipment slot can also clear the descriptor while a preview is pending.
  if (descriptor.isNull()) {
    const previous = request;
    request = null;
    if (previous !== null && !previous.ready)
      emit(menuEventPrefix + 'menu_superseded', {meka: previous.meka, requestSeq: previous.sequence,
        weapon: previous.weapon, acceptedStarts: previous.acceptedStarts});
    emit(menuEventPrefix + 'menu_clear', {meka, preview: preview.toString()});
    return;
  }
  requireReadable(descriptor, 8);
  const weapon = descriptor.readS32(), variant = descriptor.add(4).readS32();
  if (weapon < 0 || weapon > 152) {
    const invalidated = request === null ? null : request.sequence;
    request = null;
    emit(menuEventPrefix + 'menu_range_alert', {meka, weapon: weapon, invalidatedRequestSeq: invalidated}); return;
  }
  if (request !== null && !request.ready)
    emit(menuEventPrefix + 'menu_superseded', {meka: request.meka, requestSeq: request.sequence, weapon: request.weapon,
      acceptedStarts: request.acceptedStarts});
  request = {sequence: ++sequence, preview: preview, descriptor: descriptor,
    meka, weapon: weapon, variant: variant, acceptedActor: null, acceptedStarts: 0,
    acceptedStartSeq: null, ready: false};
  emit(menuEventPrefix + 'menu_request', Object.assign({meka, requestSeq: request.sequence, weapon: weapon,
    variant: variant, preview: preview.toString(), descriptor: descriptor.toString(),
    oldPlayer: globalPointer(0x46cf88).toString()}, counts()));
}
function weaponStart(context) {
  if (!context.esi.equals(globalPointer(0x46cf88))) return;
  const current = actor(context.esi), weapon = context.ebx.toInt32(), currentMode = mode();
  if (profile.menuActor !== undefined && currentMode === 1 && request !== null) {
    invalidateForeignMenuRequest(base.add(0x46cd54).readU32());
    invalidateForeignMenuRequest(current.meka);
  }
  const startSeq = ++startSequence;
  emit('gameplay_start', Object.assign({startSeq: startSeq, weapon: weapon,
    previewMode: currentMode, requestSeq: request === null ? null : request.sequence}, current, counts()));
  if (currentMode !== 1 || request === null || current.meka !== request.meka || request.ready ||
      weapon !== request.weapon || !request.preview.equals(globalPointer(0x46ce14))) return;
  requireReadable(request.preview, 0x154);
  if (!descriptorMatches(request.preview.add(0x150).readPointer())) return;
  request.acceptedActor = context.esi;
  request.acceptedStarts++;
  request.acceptedStartSeq = startSeq;
  emit(menuEventPrefix + 'menu_matched_start', {meka: current.meka, requestSeq: request.sequence, startSeq: startSeq,
    weapon: weapon, variant: request.variant, actor: current.actor});
}
function menuReady(context) {
  if (mode() !== 1 || !context.esi.equals(globalPointer(0x46ce14))) return;
  if (profile.menuActor !== undefined) {
    const selectedMeka = base.add(0x46cd54).readU32();
    if (selectedMeka !== menuActor) { invalidateForeignMenuRequest(selectedMeka); return; }
  }
  const preview = requireReadable(context.esi, 0x154);
  const player = globalPointer(0x46cf88), enemy = preview.add(0x144).readPointer();
  const descriptor = requireReadable(preview.add(0x150).readPointer(), 8);
  const current = actor(player);
  if (current.meka !== menuActor) { invalidateForeignMenuRequest(current.meka); return; }
  const other = actor(enemy), objects = counts();
  emit(menuEventPrefix + 'ready_candidate', Object.assign({meka: current.meka, requestSeq: request === null ? null : request.sequence,
    requestedWeapon: request === null ? null : request.weapon, actualWeapon: descriptor.readS32(),
    actor: current.actor, enemy: other.actor, playerActive: current.active,
    enemyActive: other.active}, objects));
  if (request === null || request.ready || request.acceptedStarts < 1 ||
      !player.equals(request.acceptedActor) || !preview.equals(request.preview) ||
      !descriptorMatches(descriptor) || preview.add(0x108).readU32() !== 1 ||
      current.active !== -1 || other.active !== -1 || objects.tama !== 0 || objects.script !== 0) return;
  request.ready = true;
  emit(menuEventPrefix + 'menu_ready', Object.assign({requestSeq: request.sequence, startSeq: request.acceptedStartSeq,
    weapon: request.weapon, variant: request.variant, enemy: other.actor,
    enemyActive: other.active, enemyHp: other.hp, enemyMaxHp: other.maxHp}, current, objects));
}
function weaponRelease(context) {
  if (!context.ecx.equals(globalPointer(0x46cf88))) return;
  const current = actor(context.ecx);
  if (current.active < 0 || current.active > 152) return;
  emit('gameplay_release_or_cancel', Object.assign({previewMode: mode(),
    requestSeq: request === null ? null : request.sequence}, current, counts()));
}
function combatActor(address) {
  if (address.equals(globalPointer(0x46cf88)))
    return Object.assign({role: 'player'}, actor(address));
  const pair=globalThis.bheHellPair;
  if(pair) {
    if(recordingState===null||recordingState.failed||pair.enemies[address.toString()]===undefined) return null;
    const enemy=actor(address);
    if(enemy.meka!==pair.enemies[enemy.actor]) throw new Error('Hell pair enemy identity changed');
    return Object.assign({role:'enemy'},enemy);
  }
  const preview = globalPointer(0x46ce14);
  if (preview.isNull()) return null;
  const enemy = requireReadable(preview, 0x148).add(0x144).readPointer();
  if (!address.equals(enemy)) return null;
  return Object.assign({role: 'enemy'}, actor(address));
}
function combatDamage(context) {
  const current = combatActor(context.esi);
  if (current === null) return;
  emit('combat_damage', Object.assign({damage: context.ecx.toInt32(), hpAfter: current.hp,
    controlBeforeReaction: current.control}, current));
}
function combatManager(context, resetting) {
  const manager = requireReadable(context.ecx, 0xdc);
  if(resetting&&compactObservation()&&manager.add(0xcc).readU32()===0) return;
  const owner = manager.add(8).readPointer(), current = combatActor(owner);
  if (current === null || !owner.add(0x154).readPointer().equals(manager)) return;
  const used = manager.add(0xcc).readU32(), chain = manager.add(0xd8).readU32();
  if (resetting && used === 0) return; // The native check also runs on empty chains.
  const fields = Object.assign({manager: manager.toString(), usedBefore: used, chainBefore: chain}, current);
  if (!resetting) fields.slotRaw = requireReadable(context.esp, 8).add(4).readU32();
  emit(resetting ? 'combat_reset' : 'combat_use', fields);
}
function cancelSnapshot(address) {
  const consumer=requireReadable(ptr(replayConsumer),0x15a8);
  return Object.assign({role:'player',counter:consumer.add(0x15a0).readU32(),replayActive:consumer.add(0x159d).readU8(),
    actorEdge:address.add(0x15ac).readU32(),actorHeld:address.add(0x15b0).readU32(),
    xRaw:address.add(0xa0).readS32(),yRaw:address.add(0xa4).readS32()},actor(address));
}
function observeCancel() {
  return {
    onEnter() {
      this.cancelCall=null;
      try {
        const address=this.context.ecx;
        if(!address.equals(globalPointer(0x46cf88))||replayFrame===null||replayConsumer===null||
           replayReadTick===null||tick()!==replayReadTick) return;
        const snapshot=cancelSnapshot(address);
        this.cancelCall={actor:address,cancelSeq:++cancelSequence,tick:tick(),frame:replayFrame,consumer:replayConsumer,
          roundId:batchEnabled&&batchRound?batchRound.spec.round_id:null};
        cancelPending++;
        emit('combat_cancel',Object.assign({stage:'enter',cancelSeq:this.cancelCall.cancelSeq},snapshot));
      } catch(error) {
        if(this.cancelCall!==null) { this.cancelCall=null;cancelPending--; }
        observationGap('cancel.enter',error);
      }
    },
    onLeave() {
      const pending=this.cancelCall;
      if(pending===null) return;
      try {
        if(!pending.actor.equals(globalPointer(0x46cf88))||tick()!==pending.tick||replayReadTick!==pending.tick||
           replayFrame!==pending.frame||replayConsumer!==pending.consumer||
           (batchEnabled&&(!batchRound||batchRound.spec.round_id!==pending.roundId||batchRound.sealed||batchFailure!==null)))
          throw new Error('Cancel observation crossed player, replay input or round boundary');
        // ECX may be clobbered by native callees. Use this invocation's saved actor.
        emit('combat_cancel',Object.assign({stage:'leave',cancelSeq:pending.cancelSeq},cancelSnapshot(pending.actor)));
      } catch(error) { observationGap('cancel.leave',error); }
      finally { this.cancelCall=null;cancelPending--; }
    }
  };
}
function heatSnapshot(address) {
  requireReadable(address,4);
  if(!address.readPointer().equals(base.add(0x3f12ac))) throw new Error('Heat victim is not the known CMeka vtable');
  requireReadable(address,0x1590);
  if(address.add(0x158c).readS32()!==0) throw new Error('Heat victim is not a CMeka object type');
  requireReadable(address,0x1924);
  const unit=requireReadable(address.add(0x158).readPointer(),0x30),player=globalPointer(0x46cf88);
  let role=address.equals(player)?'player':'other_meka';
  if(role!=='player') {
    const preview=globalPointer(0x46ce14);
    if(!preview.isNull()&&address.equals(requireReadable(preview,0x148).add(0x144).readPointer())) role='enemy';
  }
  return {actor:address.toString(),unit:unit.toString(),meka:unit.add(0x2c).readU32(),role:role,
    teamRaw:address.add(0x1594).readS32(),heatRaw:address.add(0x1910).readS32(),
    reserveRaw:address.add(0x1920).readS32(),heatState:address.add(0x18e8).readS32(),
    capacityRaw:address.add(0x1914).readS32()};
}
function heatVectorItem(object,beginOffset,endOffset,index,sole=false) {
  requireReadable(object,endOffset+4);
  const begin=object.add(beginOffset).readPointer(),end=object.add(endOffset).readPointer();
  const length=end.toUInt32()-begin.toUInt32();
  if(begin.isNull()||length<(index+1)*4||(sole&&length!==4)) throw new Error('Cool Gain heat resource vector is missing or ambiguous');
  const value=requireReadable(begin.add(index*4),4).readPointer();
  return requireReadable(value,4);
}
function liveCoolingHit() {
  const binding=profile.coolGainHeat;
  const waz=heatVectorItem(globalPointer(0x46cdf8),0x10,0x14,binding.group);
  const skill=heatVectorItem(waz,0x78,0x7c,binding.skill);
  const phase=heatVectorItem(skill,0x54,0x58,0);
  return heatVectorItem(phase,0x908,0x90c,0,true);
}
function clearRecording() {recordingState=null;recordingCache=null;}
function recordingEnvironment(consumer=base.add(0x46f700)) {
  if(!consumer.equals(base.add(0x46f700))||base.add(0x46cd5c).readU32()!==4||
     base.add(0x46cd58).readU32()===2||base.add(0x46cd28).readU8()!==1) return null;
  requireReadable(consumer,0x15a8);
  if(consumer.add(0x159c).readU8()!==1||consumer.add(0x159d).readU8()!==0) return null;
  const environment={consumer:consumer.toString(),
    stageRow:base.add(0x8a7538).readU32(),stageRank:base.add(0x8a7540).readU32(),
    counter:consumer.add(0x15a0).readU32(),tick:tick()};
  const player=globalPointer(0x46cf88);
  if(player.isNull()) {
    if(recordingState===null) return null;
    if(!recordingState.playerDeathObserved) throw new Error('Hell recording lost its saved player without committed HP0');
    // This is a recorder lifetime observation, not an actor rebind. Never read
    // the former actor or unit after the game has removed its global pointer.
    recordingState.playerDepartureObserved=true;
    return {...environment,player:'0x0',unit:null,meka:null,playerPresent:false,playerHp:null,
      lastPlayerHp:recordingState.lastPlayerHp,playerDeathObserved:true,
      capturedOriginalPlayer:recordingState.capturedOriginalPlayer,capturedOriginalUnit:recordingState.capturedOriginalUnit};
  }
  if(recordingState!==null&&(recordingState.playerDepartureObserved||player.toString()!==recordingState.capturedOriginalPlayer))
    throw new Error('Hell recording player changed or returned after departure');
  const snapshot=heatSnapshot(player);
  const hp=requireReadable(player,0x1620).add(0x161c).readS32();
  return {...environment,player:player.toString(),unit:snapshot.unit,meka:snapshot.meka,
    playerPresent:true,playerHp:hp,lastPlayerHp:hp,
    playerDeathObserved:!!(recordingState&&recordingState.playerDeathObserved)||hp===0,
    capturedOriginalPlayer:recordingState?recordingState.capturedOriginalPlayer:player.toString(),
    capturedOriginalUnit:recordingState?recordingState.capturedOriginalUnit:snapshot.unit};
}
function sameRecordingIdentity(environment,state) {
  if(environment.consumer!==state.consumer||environment.stageRow!==state.stageRow||environment.stageRank!==state.stageRank)
    return false;
  if(environment.playerPresent===false)
    return state.playerDeathObserved===true&&environment.player==='0x0'&&environment.unit===null&&environment.meka===null&&
      environment.capturedOriginalPlayer===state.capturedOriginalPlayer&&environment.capturedOriginalUnit===state.capturedOriginalUnit;
  return environment.meka===state.meka&&environment.player===state.capturedOriginalPlayer&&environment.unit===state.capturedOriginalUnit;
}
function observeRecord() {
  return {
    onEnter() {
      this.recordCall=null;
      try {
        if(batchEnabled) return;
        if(recordingState!==null&&this.context.ecx.toString()!==recordingState.consumer)
          throw new Error('Hell recording consumer changed');
        const environment=recordingEnvironment(this.context.ecx);
        if(environment===null) {clearRecording();return;}
        if(recordingState!==null&&!sameRecordingIdentity(environment,recordingState))
          throw new Error('Hell recording player, consumer or stage identity changed');
        if(environment.playerPresent&&environment.meka!==113) {
          const pair=globalThis.bheHellPair;
          if(!pair||environment.stageRow!==2||environment.stageRank!==8||
             pair.meka!==environment.meka||pair.player!==environment.player) return;
        }
        if(recordingState===null) {
          clearReplayCache();
          recordingState={...environment,epoch:++recordingSequence,startCounter:environment.counter,
            nextCounter:environment.counter,failed:false,gapReported:false,
            lastPlayerHp:null,playerDeathObserved:false,playerDepartureObserved:false};
        }
        if(recordingState.failed) {
          if(!recordingState.gapReported) observationGap('record.invalid',recordingState.gap);
          return;
        }
        if(environment.counter!==recordingState.nextCounter||environment.tick<recordingState.tick)
          throw new Error('Hell recording counter skipped, repeated or moved backwards');
        const stack=requireReadable(this.context.esp,12);
        this.recordCall={...environment,epoch:recordingState.epoch,edge:stack.add(4).readU32(),held:stack.add(8).readU32()};
        recordingCache=null;
      } catch(error) {observationGap('record.enter',error);}
    },
    onLeave() {
      const pending=this.recordCall;
      if(pending===null) return;
      try {
        const environment=recordingEnvironment(ptr(pending.consumer));
        if(!recordingState||recordingState.failed||recordingState.epoch!==pending.epoch||environment===null||
           !sameRecordingIdentity(environment,pending)||environment.tick!==pending.tick||
           environment.counter!==pending.counter+1)
          throw new Error('Hell recording native counter did not advance once within the saved identity/tick');
        const fields={inputSource:'hell_recording',inputCoverage:'observed_span',recordingEpoch:pending.epoch,startCounter:recordingState.startCounter,
          counterBefore:pending.counter,counterAfter:environment.counter,recordingFrame:pending.counter,
          player:environment.player,playerUnit:environment.unit,playerPresent:environment.playerPresent,
          playerHp:environment.playerHp,lastPlayerHp:environment.lastPlayerHp,
          playerDeathObserved:recordingState.playerDeathObserved||environment.playerHp===0,
          capturedOriginalPlayer:recordingState.capturedOriginalPlayer,capturedOriginalUnit:recordingState.capturedOriginalUnit,
          capturedOriginalMeka:recordingState.meka,
          consumer:pending.consumer,stageRow:pending.stageRow,stageRank:pending.stageRank,
          lastReplayFrame:null,lastReplayConsumer:null,replayReadTick:null};
        // Publish only after the original recorder really appended this input. No native return is read.
        emit('combat_record_input',{...fields,edge:pending.edge,held:pending.held});
        recordingState.nextCounter=environment.counter;recordingState.tick=environment.tick;
        recordingState.lastPlayerHp=fields.lastPlayerHp;recordingState.playerDeathObserved=fields.playerDeathObserved;
        recordingState.playerPresent=fields.playerPresent;
        recordingCache={...fields,recordReadTick:environment.tick};
      } catch(error) {observationGap('record.leave',error);}
      finally {this.recordCall=null;}
    }
  };
}
function heatRecordingMarker() {
  if(recordingState===null) return null;
  const environment=recordingEnvironment();
  if(environment===null) {clearRecording();return null;}
  if(recordingState.failed) return null;
  if(!sameRecordingIdentity(environment,recordingState))
    throw new Error('Heat observation crossed the Hell recording identity');
  if(!environment.playerPresent) {recordingCache=null;return null;}
  if(recordingCache===null||
     environment.tick!==recordingCache.recordReadTick||environment.counter!==recordingCache.counterAfter)
    throw new Error('Heat observation requires the same fresh Hell recording input');
  return {...recordingCache};
}
function heatReplayMarker() {
  if(replayFrame===null||replayConsumer===null||replayReadTick===null||tick()!==replayReadTick)
    throw new Error('Heat observation requires a fresh replay input');
  if(batchEnabled) validateBatch();
  const consumer=requireReadable(ptr(replayConsumer),0x15a8);
  const counter=consumer.add(0x15a0).readU32(),active=consumer.add(0x159d).readU8();
  if(counter<replayFrame||counter>replayFrame+1||(active!==0&&active!==1)||(active===0&&counter!==replayFrame+1))
    throw new Error('Heat observation crossed the replay input boundary');
  return {counter:counter,replayActive:active,inputSource:'replay'};
}
function observeHeat() {
  return {
    onEnter() {
      this.heatCall=null;
      try {
        if(batchEnabled&&(!batchRound||!batchRound.epoch||batchRound.sealed||batchFailure!==null)) return;
        let marker=heatRecordingMarker();
        if(marker===null&&replayFrame===null&&!(batchEnabled&&batchRound&&batchRound.epoch)) return;
        const player=globalPointer(0x46cf88);
        if(player.isNull()||heatSnapshot(player).meka!==113) return;
        if(marker===null) marker=heatReplayMarker();
        const address=this.context.ecx,snapshot=heatSnapshot(address);
        const delta=requireReadable(this.context.esp,8).add(4).readS32();
        const caller=this.returnAddress,callerRva=caller.sub(base).toUInt32(),event=this.context.ebx;
        const fields={heatSeq:++heatSequence,delta:delta,returnAddress:caller.toString(),callerRva:callerRva,
          ebxRaw:event.toString(),threadId:this.threadId};
        if(callerRva===profile.coolGainHeat.returnRva) {
          const expected=liveCoolingHit();
          if(!event.equals(expected)||delta!==profile.coolGainHeat.delta)
            throw new Error('Cool Gain heat source Hit or delta does not match the live binding');
          Object.assign(fields,{sourceHit:event.toString(),sourceHitMatches:true,
            sourceGroup:profile.coolGainHeat.group,sourceSkill:profile.coolGainHeat.skill});
        }
        this.heatCall={actor:address,unit:snapshot.unit,meka:snapshot.meka,player:player.toString(),fields:fields,
          tick:tick(),frame:replayFrame,consumer:replayConsumer,
          recordingEpoch:marker.recordingEpoch===undefined?null:marker.recordingEpoch,recordingFrame:marker.recordingFrame,
          roundId:batchEnabled&&batchRound?batchRound.spec.round_id:null};
        heatPending++;
        emit('combat_heat',Object.assign({stage:'enter'},fields,snapshot,marker));
      } catch(error) {
        if(this.heatCall!==null) {this.heatCall=null;heatPending--;}
        observationGap('heat.enter',error);
      }
    },
    onLeave() {
      const pending=this.heatCall;
      if(pending===null) return;
      try {
        if(tick()!==pending.tick||replayFrame!==pending.frame||replayConsumer!==pending.consumer||
           globalPointer(0x46cf88).toString()!==pending.player||
           (batchEnabled&&(!batchRound||batchRound.spec.round_id!==pending.roundId||batchRound.sealed||batchFailure!==null)))
          throw new Error('Heat observation crossed player, replay input or round boundary');
        const marker=pending.recordingEpoch===null?heatReplayMarker():heatRecordingMarker();
        if(marker===null||(pending.recordingEpoch!==null&&
           (marker.recordingEpoch!==pending.recordingEpoch||marker.recordingFrame!==pending.recordingFrame)))
          throw new Error('Heat observation crossed the Hell recording span');
        const snapshot=heatSnapshot(pending.actor);
        if(snapshot.unit!==pending.unit||snapshot.meka!==pending.meka) throw new Error('Heat victim identity changed within the native call');
        // Native callees may clobber ECX. Read only this invocation's saved CMeka.
        emit('combat_heat',Object.assign({stage:'leave'},pending.fields,snapshot,marker));
      } catch(error) {observationGap('heat.leave',error);}
      finally {this.heatCall=null;heatPending--;}
    }
  };
}
function combatReplay(context) {
  const consumer = requireReadable(context.ecx, 0x15a8);
  if(batchEnabled) {
    if(!batchRound||!batchRound.epoch||batchRound.sealed||batchFailure!==null) { clearReplayCache();return; }
    const marker=validateBatch(consumer);
    if(marker.active===0) return;
    if(marker.counter!==batchRound.nextFrame) failBatch('replay input counter skipped or repeated');
    batchRound.nextFrame++;batchRound.inputFrames++;batchRound.lastReadTick=marker.tick;
  }
  if (consumer.add(0x159d).readU8() === 0) {
    replayFrame = null; replayConsumer = null; replayReadTick = null; previousInput = null;
    return; // 4C2600 consumes input only under this exact native active-byte guard.
  }
  const inputAddress = consumer.add(0x28).readPointer();
  if (inputAddress.isNull()) {
    replayFrame = null; replayConsumer = null; replayReadTick = null; previousInput = null;
    return; // The preserved CDB observer also skipped an absent input pointer.
  }
  const input = requireReadable(inputAddress, 8);
  const frame = consumer.add(0x15a0).readU32(), identity = consumer.toString();
  const edge = input.readU32(), held = input.add(4).readU32();
  replayFrame = frame; replayConsumer = identity; replayReadTick = tick();
  if (previousInput !== null && previousInput.consumer === identity &&
      previousInput.edge === edge && previousInput.held === held) return;
  previousInput = {consumer: identity, edge: edge, held: held};
  emit('combat_replay_input', {frame: frame, edge: edge, held: held});
}
function combatReaction(context) {
  const current = combatActor(context.esi);
  if (current !== null) emit('combat_reaction_applied', current);
}
function combatRecovery(context) {
  const current = combatActor(context.ecx);
  if (current !== null) emit('combat_recovery_entry', current);
}
function combatMotion(context) {
  const current = combatActor(context.ecx);
  if (current === null) return;
  const next = requireReadable(context.esp, 8).add(4).readS32();
  if (current.state !== next)
    emit('combat_motion_transition', Object.assign({fromState: current.state, toState: next}, current));
}
const callbacks = {request: menuRequest, start: weaponStart, ready: menuReady, release: weaponRelease,
  damage: combatDamage, use: context => combatManager(context, false),
  reset: context => combatManager(context, true), replay: combatReplay,
  reaction: combatReaction, recovery: combatRecovery, motion: combatMotion};
// Check every original instruction span before attaching the first hook.
for (const hook of profile.hooks) {
  const bytes = new Uint8Array(base.add(hook.rva).readByteArray(hook.expected.length / 2));
  const actual = Array.from(bytes, value => value.toString(16).padStart(2, '0')).join('');
  if (actual !== hook.expected) throw new Error('Gameplay observer runtime signature mismatch: ' + hook.name);
}
try {
  for (const hook of profile.hooks)
    installed.push(Interceptor.attach(base.add(hook.rva), hook.name==='cancel'?observeCancel():
      hook.name==='heat'?observeHeat():hook.name==='record'?observeRecord():observe(hook.name, callbacks[hook.name])));
  send({type: 'gameplay_observer_ready', exeSha256: profile.exeSha256,
    base: base.toString(), hooks: profile.hooks.map(hook => ({name: hook.name, rva: hook.rva})),
    policy: 'passive discrete observations only; no gameplay acceptance asserted'});
} catch (error) {
  for (const listener of installed.reverse()) { try { listener.detach(); } catch (_) {} }
  throw error;
}
})();
'''
