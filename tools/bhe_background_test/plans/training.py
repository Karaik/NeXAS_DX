"""Training menu, loadout selection and replay template readback."""
import hashlib
import json
import re
import struct

from bhe_background_test import EQUIPMENT_SLOTS
from bhe_background_test.plans import SCHEMA
from bhe_replay_input_fixture import MAX_FILE_BYTES, bounded_read, parse_replay
from bhe_runtime_observer import require_menu_actor
from bhe_runtime_session import PROJECT_ROOT, check_no_links


LIMIT_GEAR = (-1,) * 9 + (255, 254, 253, -1, -1)


def _template_contract(replay_slot=23, player_meka=109, equipment_ids=None, *, enemy_meka=None, enemy_cpu=None,
                       capacity_probe=False):
    if type(replay_slot) is not int or not 1 <= replay_slot <= 100:
        raise ValueError('Template replay slot must be an integer in 1..100')
    require_menu_actor(player_meka)
    if equipment_ids is None:
        if player_meka != 109:
            raise ValueError('Non-Naoto templates require fourteen explicit equipment slots')
        equipment_ids = [0, -1, -1, -1, -1, -1, -1, -1, -1, -1, 20, 1, -1, -1]
    if not isinstance(equipment_ids, (list, tuple)) or len(equipment_ids) != 14:
        raise ValueError('Template equipment must contain fourteen slots')
    if any(type(weapon) is not int or not -1 <= weapon <= (255 if player_meka in (0, 113) else 152) for weapon in equipment_ids):
        raise ValueError('Template equipment IDs must be integers inside the player weapon table')
    if not any(weapon >= 0 for weapon in equipment_ids[:12]):
        raise ValueError('Template requires at least one ordinary weapon in the first twelve slots')
    if type(capacity_probe) is not bool:
        raise ValueError('Expected boolean capacity probe')
    if capacity_probe:
        if (player_meka not in (0, 113) or tuple(equipment_ids) != LIMIT_GEAR
                or enemy_cpu is not None or enemy_meka is not None):
            raise ValueError('Capacity probes require the precise private test layout')
    elif player_meka in EQUIPMENT_SLOTS:
        normal, fc, initializer = EQUIPMENT_SLOTS[player_meka]
        if any(weapon != -1 and weapon not in normal for weapon in equipment_ids[:12]):
            raise ValueError(f'Invalid ordinary slot for actor {player_meka}')
        if equipment_ids[12] != -1 and equipment_ids[12] not in fc:
            raise ValueError(f'Invalid FC weapon for actor {player_meka}')
        if equipment_ids[13] not in (-1, initializer):
            raise ValueError(f'Invalid initializer for actor {player_meka}')
    plan = {'schema': SCHEMA, 'mode': 'create_template', 'replay_slot': replay_slot,
            'player_meka': player_meka, 'equipment_ids': list(equipment_ids),
            'neutral_frames': 30, 'enemy_cpu': 0, 'mute': True, 'no_activate': True}
    if capacity_probe:
        plan['capacity_probe'] = True
    if enemy_meka is not None or enemy_cpu is not None:
        if enemy_meka is not None and (type(enemy_meka) is not int or not 0 <= enemy_meka <= 0x7fffffff):
            raise ValueError('Training enemy must be a nonnegative integer Meka ID')
        if enemy_cpu is not None and (type(enemy_cpu) is not int or not 0 <= enemy_cpu <= 3):
            raise ValueError('Training enemy CPU action must be an integer in 0..3')
        plan['enemy_cpu'] = 0 if enemy_cpu is None else enemy_cpu
        plan['training_opponent'] = {'enemy_meka': enemy_meka, 'enemy_cpu': plan['enemy_cpu']}
    return plan


def _checked_template_plan(plan):
    opponent = plan.get('training_opponent', {})
    if not isinstance(opponent, dict) or set(opponent) - {'enemy_meka', 'enemy_cpu'}:
        raise ValueError('Unexpected template opponent settings')
    expected = _template_contract(plan.get('replay_slot'), plan.get('player_meka'), plan.get('equipment_ids'),
                                  capacity_probe=plan.get('capacity_probe', False), **opponent)
    if json.dumps(plan, sort_keys=True) != json.dumps(expected, sort_keys=True):
        raise ValueError('Unexpected template plan')
    return expected


def _template_path(replay_path):
    path = check_no_links(replay_path)
    match = re.fullmatch(r'Replay([0-9]{3})\.dat', path.name)
    if not match or not 1 <= int(match[1]) <= 100 or not path.is_relative_to(PROJECT_ROOT / 'target'):
        raise ValueError('Template output must be Replay001..100.dat under repository target')
    return path


def make_template_plan(replay_path, *, player_meka=109, equipment_ids=None, enemy_meka=None, enemy_cpu=None,
                       capacity_probe=False):
    path = _template_path(replay_path)
    if path.exists():
        raise ValueError(f'Template {path.name} already exists; preserve it and choose an empty slot')
    return _template_contract(int(path.stem[6:]), player_meka, equipment_ids, enemy_meka=enemy_meka,
                              enemy_cpu=enemy_cpu, capacity_probe=capacity_probe)


def make_templates_plan(save_root, requests):
    if not isinstance(requests, list) or not 1 <= len(requests) <= 100:
        raise ValueError('Provide 1 to 100 normal UI template requests')
    items = []
    slots = set()
    for request in requests:
        if (not isinstance(request, dict) or set(request) - {'training_opponent', 'capacity_probe'} != {'actor', 'equipment', 'replay'}
                or type(request['replay']) is not int or not isinstance(request['equipment'], list)):
            raise ValueError('Every template requires actor, equipment and a replay slot')
        slot = request['replay']
        if slot in slots:
            raise ValueError(f'Duplicate template replay slot {slot}')
        slots.add(slot)
        path = save_root / f'Replay{slot:03d}.dat'
        opponent = request.get('training_opponent', {})
        if not isinstance(opponent, dict) or set(opponent) - {'enemy_meka', 'enemy_cpu'}:
            raise ValueError('Unexpected template opponent fields')
        items.append(make_template_plan(path, player_meka=request['actor'], equipment_ids=request['equipment'],
                                        capacity_probe=request.get('capacity_probe', False), **opponent))
    return {'schema': SCHEMA, 'mode': 'create_templates', 'templates': items, 'timeout_ms': 120000 * len(items),
            'mute': True, 'no_activate': True}


def validate_template(replay_path, plan):
    """Read the game-written result; this function never creates or edits a replay."""
    _checked_template_plan(plan)
    path = _template_path(replay_path)
    if int(path.stem[6:]) != plan['replay_slot']:
        raise ValueError('Template output basename does not match the planned replay slot')
    data = bounded_read(path, MAX_FILE_BYTES)
    replay = parse_replay(data)
    seed = struct.unpack('<683I', replay.blocks[1].decoded)
    actor, enemy, map_id, enemy_cpu = seed[1], seed[2], seed[3], seed[6]
    equipment = list(struct.unpack_from('<14i', replay.blocks[1].decoded, 1260))
    if actor != plan['player_meka'] or equipment != plan['equipment_ids']:
        raise ValueError('Game-written template actor/equipment does not match the requested normal UI selection')
    requested_enemy = plan.get('training_opponent', {}).get('enemy_meka')
    if requested_enemy is not None and enemy != requested_enemy:
        raise ValueError(f'Game-written template enemy {enemy} differs from requested enemy {requested_enemy}')
    if enemy_cpu != plan['enemy_cpu']:
        if 'training_opponent' not in plan:
            raise ValueError(f'Game-written template enemy CPU must be stopped: observed CPU={enemy_cpu}, enemy={enemy}, map={map_id}')
        raise ValueError(f"Game-written template enemy CPU={enemy_cpu}, expected {plan['enemy_cpu']}, enemy={enemy}, map={map_id}")
    if not plan['neutral_frames'] <= replay.frames <= 3600 or any(replay.blocks[2].decoded):
        raise ValueError('Game-written template must contain at least 30 neutral frames and no pressed input')
    return {'path': str(path), 'replay_slot': int(path.stem[6:]), 'player_meka': actor,
            'enemy_meka': enemy, 'map': map_id, 'enemy_cpu': enemy_cpu,
            'equipment_ids': equipment, 'frames': replay.frames,
            'replay_sha256': hashlib.sha256(data).hexdigest(),
            'input_sha256': hashlib.sha256(replay.blocks[2].decoded).hexdigest(),
            'block_sha256': [hashlib.sha256(block.encoded).hexdigest() for block in replay.blocks]}


def accept_template_output(save_root, plan, readbacks, payload):
    index = len(readbacks)
    if (index >= len(plan['templates']) or type(payload.get('index')) is not int
            or payload['index'] != index + 1 or payload.get('lifecycleExited') is not True):
        raise ValueError('Unexpected template completion or unconfirmed recording exit')
    item = plan['templates'][index]
    slot = item['replay_slot']
    if type(payload.get('replaySlot')) is not int or payload['replaySlot'] != slot:
        raise ValueError('Template completion belongs to a different replay slot')
    path = save_root / f'Replay{slot:03d}.dat'
    result = validate_template(path, item)
    observed = payload.get('observedFile')
    if not isinstance(observed, dict) or observed.get('sha256') != result['replay_sha256'] or observed.get('bytes') != path.stat().st_size:
        raise ValueError('Stable file observed in the game differs from the private replay readback')
    readbacks.append(result)
    if index + 1 < len(plan['templates']):
        following = plan['templates'][index + 1]
        make_template_plan(save_root / ('Replay%03d.dat' % following['replay_slot']),
                           player_meka=following['player_meka'], equipment_ids=following['equipment_ids'],
                           capacity_probe=following.get('capacity_probe', False), **following.get('training_opponent', {}))
