"""Pinned native replay controller; generated files belong under repository target."""
import hashlib
import json
from pathlib import Path
import re
import struct

from bhe_replay_input_fixture import bounded_read, parse_replay, MAX_FILE_BYTES
from bhe_runtime_observer import profile_for_exe
from bhe_runtime_session import check_no_links

SOURCE_ROOT = Path(__file__).resolve().parent
SCHEMA = 'nexas.bhe-background-replay/v1'
ADDRESSES = {'loop': 0x6FDD00, 'command': 0x7A5320, 'load': 0x44B1F0,
             'dsound': 0x6DCF22, 'practice': 0x600010, 'input': 0x728290,
             'mci_play': 0x6DF7B0, 'dshow_play': 0x6DFB60, 'message_loop': 0x75BF00}


def make_plan(replay_path):
    path = check_no_links(replay_path)
    match = re.fullmatch(r'Replay([0-9]{3})\.dat', path.name)
    if not match or not 1 <= int(match[1]) <= 100:
        raise ValueError('Expected a training Replay001..100.dat basename')
    data = bounded_read(path, MAX_FILE_BYTES)
    replay = parse_replay(data)
    if not 120 <= replay.frames <= 3600:
        raise ValueError('Background replay must contain120..3600 frames')
    seed = struct.unpack('<683I', replay.blocks[1].decoded)
    return {'schema': SCHEMA, 'replay_slot': int(match[1]), 'frames': replay.frames,
            'player_meka': seed[1], 'enemy_meka': seed[2], 'map': seed[3],
            'replay_sha256': hashlib.sha256(data).hexdigest(),
            'input_sha256': hashlib.sha256(replay.blocks[2].decoded).hexdigest(),
            'mute': True, 'no_activate': True}


def script_for_case(exe_path, replay_path, plan):
    actual = make_plan(replay_path)
    if plan != actual:
        raise ValueError('Background plan/replay identity changed')
    profile_for_exe(exe_path, observe_combat=True)
    data = Path(exe_path).read_bytes()
    pe = struct.unpack_from('<I', data, 0x3C)[0]
    sections, optional = struct.unpack_from('<H', data, pe + 6)[0], struct.unpack_from('<H', data, pe + 20)[0]
    table = pe + 24 + optional
    hooks = {}
    for name, va in ADDRESSES.items():
        rva = va - 0x400000
        matches = []
        for i in range(sections):
            virtual_size, address, raw_size, raw = struct.unpack_from('<IIII', data, table + i * 40 + 8)
            delta = rva - address
            if 0 <= delta and delta + 16 <= raw_size and delta < max(virtual_size, raw_size):
                matches.append(raw + delta)
        if len(matches) != 1:
            raise ValueError('Unmapped background hook: ' + name)
        hooks[name] = {'rva': rva, 'expected': data[matches[0]:matches[0] + 16].hex()}
    config = {**plan, 'hooks': hooks}
    return '(function(){\nconst backgroundPlan=' + json.dumps(config) + ';\n' + (SOURCE_ROOT / 'policy.js').read_text(encoding='utf-8') + '\n' + (SOURCE_ROOT / 'native.js').read_text(encoding='utf-8') + '\n})();\n'
