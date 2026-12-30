"""Passive, profile-pinned BSDX observations recovered from preserved case09 logs.

The hooks only read registers/memory and send discrete events. Menu completion
requires the native READY site and the same accepted request; release is not READY.
"""

import hashlib
import json
from pathlib import Path
import struct

from bhe_background_test import MENU_ACTORS
from bhe_background_test.driver import driver_source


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
CAMERA_EXE_SHA256 = "aaafc2eb08cf2dc742c06b6eae99e5c17a76c16c08dc12971df8d80513ca8477"
NX1_EXE_SHA256 = "886c0eba394bfb6cf7494cb9deb0abcbd9b9fba40df846635a652acb71a3a098"
LEGACY_EXIT_EXE_SHA256 = "d9ca5d032189d782f8900cfb085a0af98c025d360a2baf9637377efde140f28e"
WEAPON_BANK_EXES = {"32b58fa71dba5b17dc5f7018c189f59d22f51d1af673f7526f254962c4250546"}
CAMERA_EXES = {CAMERA_EXE_SHA256, *WEAPON_BANK_EXES}
PAGED_SELECTOR_EXES = {*CAMERA_EXES, PAGED_TOORU_EXE_SHA256, PAGED_TRIO_EXE_SHA256, PAGED_SECOND_EXE_SHA256,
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
    return driver_source("observers/gameplay.js").replace("/*__PROFILE__*/null", json.dumps(profile), 1)
