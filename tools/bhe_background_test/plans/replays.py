"""Replay input identity and bounded batches."""
import hashlib
import re
import struct

from bhe_background_test.plans import SCHEMA
from bhe_replay_input_fixture import MAX_FILE_BYTES, bounded_read, parse_replay
from bhe_runtime_session import check_no_links


def _read_replay_plan(path):
    match = re.fullmatch(r'Replay([0-9]{3})\.dat', path.name)
    if not match or not 1 <= int(match[1]) <= 100:
        raise ValueError('Expected a training Replay001..100.dat basename')
    data = bounded_read(path, MAX_FILE_BYTES)
    replay = parse_replay(data)
    if not 120 <= replay.frames <= 3600:
        raise ValueError('Background replay must contain120..3600 frames')
    seed = replay.blocks[1].decoded
    player, enemy, map_id = struct.unpack_from('<3I', seed, 4)
    return {'replay_slot': int(match[1]), 'frames': replay.frames,
            'player_meka': player, 'enemy_meka': enemy, 'map': map_id,
            'replay_sha256': hashlib.sha256(data).hexdigest(),
            'input_sha256': hashlib.sha256(replay.blocks[2].decoded).hexdigest()}, seed


def make_plan(replay_path):
    item, _ = _read_replay_plan(check_no_links(replay_path))
    return {'schema': SCHEMA, **item, 'mute': True, 'no_activate': True}


def make_batch_plan(replay_paths, *, collect_all=False, compact_rounds=(), strike_trials=False):
    if type(strike_trials) is not bool or (strike_trials and not collect_all):
        raise ValueError('Strike trials require explicit complete observation')
    if type(collect_all) is not bool:
        raise ValueError('Replay collect_all must be a boolean')
    paths = [check_no_links(path) for path in replay_paths]
    if (not 2 <= len(paths) <= 100 or len(set(paths)) != len(paths)
            or len({path.parent for path in paths}) != 1):
        raise ValueError('Replay batch requires 2 to 100 distinct slots in one private Save directory')
    if (not isinstance(compact_rounds, (list, tuple))
            or any(type(i) is not int or not 1 <= i <= len(paths) for i in compact_rounds)
            or len(set(compact_rounds)) != len(compact_rounds)):
        raise ValueError('Expected distinct observation round numbers in this batch')
    rounds = []
    for index, path in enumerate(paths, 1):
        item, seed = _read_replay_plan(path)
        item.update(round_id=index, enemy_cpu=struct.unpack_from('<I', seed, 24)[0],
                    equipment_ids=list(struct.unpack_from('<14i', seed, 1260)),
                    seed_sha256=hashlib.sha256(seed).hexdigest(),
                    # 1x controls simulation speed, not the host's wall-clock FPS.
                    # Allow 10 native frames/s plus 30s slack; the deadline stays finite.
                    play_timeout_ms=item['frames'] * 100 + 30000)
        if strike_trials:
            # Only these two actors' recorded shoulder trials can opt into a live opponent.
            # Ordinary regressions always reject a moving enemy.
            from bhe_background_test.plans.true_strikes import AIR_GEAR, GEAR, MINE_GEAR
            pair = item['enemy_meka'], item['enemy_cpu']
            actor = item['player_meka']
            valid = []
            if actor in GEAR and pair in ((18, 0), (19, 0), (104, 3)):
                valid.append(GEAR[actor])
            if actor in AIR_GEAR and pair in ((76, 3), (86, 3)):
                valid.append(AIR_GEAR[actor])
                if actor == 0:
                    valid.append(MINE_GEAR)
            if not any(item['equipment_ids'] == [-1]*9 + list(gear) + [-1, -1] for gear in valid):
                raise ValueError('Wrong strike trial equipment or opponent')
        elif item['enemy_cpu'] != 0:
            raise ValueError('Replay batch requires a stopped enemy CPU; the replay is not modified')
        if index in compact_rounds:
            item['compact_observation'] = True
        rounds.append(item)
    plan = {'schema': SCHEMA, 'mode': 'replay_batch', 'rounds': rounds,
            'timeout_ms': 120000 + sum(item['play_timeout_ms'] + 65000 for item in rounds),
            'mute': True, 'no_activate': True}
    if strike_trials:
        plan['strike_trials'] = True
    if collect_all:
        plan['collect_all'] = True
    return plan
