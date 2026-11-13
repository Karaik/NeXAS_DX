"""Pinned native replay controller; generated files belong under repository target."""
import hashlib
import json
from pathlib import Path
import re
import struct

from bhe_replay_input_fixture import bounded_read, parse_replay, MAX_FILE_BYTES
from bhe_runtime_observer import profile_for_exe
from bhe_runtime_session import PROJECT_ROOT, check_no_links

SOURCE_ROOT = Path(__file__).resolve().parent
SCHEMA = 'nexas.bhe-background-replay/v1'
ADDRESSES = {'loop': 0x6FDD00, 'command': 0x7A5320, 'load': 0x44B1F0,
             'dsound': 0x6DCF22, 'practice': 0x600010, 'input': 0x728290,
             'mci_play': 0x6DF7B0, 'dshow_play': 0x6DFB60, 'message_loop': 0x75BF00, 'focus': 0x798540,
             'actor_item_state': 0x54EE00, 'info_message': 0x71F1E0,
             'ui_ready': 0x7207F0, 'ui_ready_return': 0x7AAC49}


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


def _template_contract():
    return {'schema': SCHEMA, 'mode': 'create_template', 'replay_slot': 23,
            'player_meka': 109, 'equipment_ids': [0, -1, -1, -1, -1, -1, -1, -1, -1, -1, 20, 1, -1, -1],
            'neutral_frames': 30, 'enemy_cpu': 0, 'mute': True, 'no_activate': True}


def _template_path(replay_path):
    path = check_no_links(replay_path)
    if path.name != 'Replay023.dat' or not path.is_relative_to(PROJECT_ROOT / 'target'):
        raise ValueError('Template output must be Replay023.dat under repository target')
    return path


def make_template_plan(replay_path):
    path = _template_path(replay_path)
    if path.exists():
        raise ValueError('Template Replay023.dat already exists; preserve it and choose a fresh case seed')
    return _template_contract()


def validate_template(replay_path, plan):
    """Read the game-written result; this function never creates or edits a replay."""
    if plan != _template_contract():
        raise ValueError('Unexpected template plan')
    path = _template_path(replay_path)
    data = bounded_read(path, MAX_FILE_BYTES)
    replay = parse_replay(data)
    seed = struct.unpack('<683I', replay.blocks[1].decoded)
    actor, enemy, map_id, enemy_cpu = seed[1], seed[2], seed[3], seed[6]
    equipment = list(struct.unpack_from('<14i', replay.blocks[1].decoded, 1260))
    if actor != plan['player_meka'] or equipment != plan['equipment_ids']:
        raise ValueError('Game-written template actor/equipment does not match the requested normal UI selection')
    if enemy_cpu != plan['enemy_cpu']:
        raise ValueError(f'Game-written template enemy CPU must be stopped: observed CPU={enemy_cpu}, enemy={enemy}, map={map_id}')
    if not plan['neutral_frames'] <= replay.frames <= 3600 or any(replay.blocks[2].decoded):
        raise ValueError('Game-written template must contain at least 30 neutral frames and no pressed input')
    return {'path': str(path), 'replay_slot': 23, 'player_meka': actor,
            'enemy_meka': enemy, 'map': map_id, 'enemy_cpu': enemy_cpu,
            'equipment_ids': equipment, 'frames': replay.frames,
            'replay_sha256': hashlib.sha256(data).hexdigest(),
            'input_sha256': hashlib.sha256(replay.blocks[2].decoded).hexdigest(),
            'block_sha256': [hashlib.sha256(block.encoded).hexdigest() for block in replay.blocks]}


def script_for_case(exe_path, replay_path, plan):
    template = plan.get('mode') == 'create_template'
    actual = make_template_plan(replay_path) if template else make_plan(replay_path)
    if template:
        expected = check_no_links(Path(exe_path).parent.parent / 'docs/GIGA/BALDRSKY_DIVEX/Save/Replay023.dat')
        if _template_path(replay_path) != expected:
            raise ValueError('Template output must belong to the executable case private Save directory')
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
    if template:
        config['output_path'] = str(_template_path(replay_path))
    return '(function(){\nconst backgroundPlan=' + json.dumps(config) + ';\n' + (SOURCE_ROOT / 'policy.js').read_text(encoding='utf-8') + '\n' + (SOURCE_ROOT / 'native.js').read_text(encoding='utf-8') + '\n})();\n'
