"""Pinned native replay controller; generated files belong under repository target."""
import hashlib
import json
from pathlib import Path
import re
import struct

from bhe_replay_input_fixture import bounded_read, parse_replay, parse_hell_replay, MAX_FILE_BYTES
from bhe_runtime_observer import profile_for_exe, require_menu_actor
from bhe_runtime_session import PROJECT_ROOT, check_no_links
from bhe_background_test import BFE_VOICE_GROUPS, EQUIPMENT_SLOTS, INITIALIZER_ARMS, INITIALIZER_VOICES
from bhe_background_test.preview import make_preview_plan
from bhe_background_test.preview_series import checked_menu, make_series_plan

SOURCE_ROOT = Path(__file__).resolve().parent
SCHEMA = 'nexas.bhe-background-replay/v1'
HELL_SCENARIOS = ('hell554', 'snow-pair', 'snow-group')
ADDRESSES = {'loop': 0x6FDD00, 'command': 0x7A5320, 'load': 0x44B1F0,
             'dsound': 0x6DCF22, 'practice': 0x600010, 'input': 0x728290,
             'mci_play': 0x6DF7B0, 'dshow_play': 0x6DFB60, 'message_loop': 0x75BF00, 'focus': 0x798540,
             'actor_item_state': 0x54EE00, 'info_message': 0x71F1E0,
             'ui_ready': 0x7207F0, 'ui_ready_return': 0x7AAC49, 'replay_init': 0x4492D0}
HELL_VOICE_ADDRESSES = {'voice_request': 0x60CEC0, 'voice_gate': 0x60CC20,
                        'voice_dispatch': 0x65C020, 'voice_lookup': 0x65B920}
TOORU_VOICE_ADDRESSES = {'voice_direct': 0x60CDF0, 'voice_play': 0x667F30, 'voice_clip': 0x6660E0}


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


def make_batch_plan(replay_paths, *, collect_all=False, compact_rounds=()):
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
        if item['enemy_cpu'] != 0:
            raise ValueError('Replay batch requires a stopped enemy CPU; the replay is not modified')
        if index in compact_rounds:
            item['compact_observation'] = True
        rounds.append(item)
    plan = {'schema': SCHEMA, 'mode': 'replay_batch', 'rounds': rounds,
            'timeout_ms': 120000 + sum(item['play_timeout_ms'] + 65000 for item in rounds),
            'mute': True, 'no_activate': True}
    if collect_all:
        plan['collect_all'] = True
    return plan


def _template_contract(replay_slot=23, player_meka=109, equipment_ids=None, *, enemy_meka=None, enemy_cpu=None):
    if type(replay_slot) is not int or not 1 <= replay_slot <= 100:
        raise ValueError('Template replay slot must be an integer in 1..100')
    require_menu_actor(player_meka)
    if equipment_ids is None:
        if player_meka != 109:
            raise ValueError('Non-Naoto templates require fourteen explicit equipment slots')
        equipment_ids = [0, -1, -1, -1, -1, -1, -1, -1, -1, -1, 20, 1, -1, -1]
    if not isinstance(equipment_ids, (list, tuple)) or len(equipment_ids) != 14:
        raise ValueError('Template equipment must contain fourteen slots')
    if any(type(weapon) is not int or not -1 <= weapon <= 152 for weapon in equipment_ids):
        raise ValueError('Template equipment IDs must be integers in -1..152')
    if not any(weapon >= 0 for weapon in equipment_ids[:12]):
        raise ValueError('Template requires at least one ordinary weapon in the first twelve slots')
    if player_meka in EQUIPMENT_SLOTS:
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
    expected = _template_contract(plan.get('replay_slot'), plan.get('player_meka'), plan.get('equipment_ids'), **opponent)
    if json.dumps(plan, sort_keys=True) != json.dumps(expected, sort_keys=True):
        raise ValueError('Unexpected template plan')
    return expected


def _template_path(replay_path):
    path = check_no_links(replay_path)
    match = re.fullmatch(r'Replay([0-9]{3})\.dat', path.name)
    if not match or not 1 <= int(match[1]) <= 100 or not path.is_relative_to(PROJECT_ROOT / 'target'):
        raise ValueError('Template output must be Replay001..100.dat under repository target')
    return path


def make_template_plan(replay_path, *, player_meka=109, equipment_ids=None, enemy_meka=None, enemy_cpu=None):
    path = _template_path(replay_path)
    if path.exists():
        raise ValueError(f'Template {path.name} already exists; preserve it and choose an empty slot')
    return _template_contract(int(path.stem[6:]), player_meka, equipment_ids, enemy_meka=enemy_meka, enemy_cpu=enemy_cpu)


def make_templates_plan(save_root, requests):
    if not isinstance(requests, list) or not 1 <= len(requests) <= 100:
        raise ValueError('Provide 1 to 100 normal UI template requests')
    items = []
    slots = set()
    for request in requests:
        if (not isinstance(request, dict) or set(request) != {'actor', 'equipment', 'replay'}
                or type(request['replay']) is not int or not isinstance(request['equipment'], list)):
            raise ValueError('Every template requires actor, equipment and a replay slot')
        slot = request['replay']
        if slot in slots:
            raise ValueError(f'Duplicate template replay slot {slot}')
        slots.add(slot)
        path = save_root / f'Replay{slot:03d}.dat'
        items.append(make_template_plan(path, player_meka=request['actor'], equipment_ids=request['equipment']))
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
                           player_meka=following['player_meka'], equipment_ids=following['equipment_ids'])


def _hell_contract(replay_slot, scenario='hell554', equipment_ids=None, *, player_meka=113):
    if type(replay_slot) is not int or not 1 <= replay_slot <= 100:
        raise ValueError('Hell replay slot must be an integer in 1..100')
    if type(scenario) is not str or scenario not in HELL_SCENARIOS:
        raise ValueError('Unknown verified Hell scenario')
    if type(player_meka) is not int or (player_meka != 113 and player_meka not in BFE_VOICE_GROUPS):
        raise ValueError('Hell scenario requires Sou or a registered BFE actor')
    if player_meka in BFE_VOICE_GROUPS and (scenario != 'snow-pair' or equipment_ids is None):
        raise ValueError('BFE actors require the pair scene and explicit saved equipment')
    plan = {'schema': SCHEMA, 'mode': 'hell_friendlies', 'replay_slot': replay_slot,
            'stage_row': 6, 'stage_rank': 16, 'stage_unlock_id': 157, 'map': 39,
            'player_meka': player_meka, 'equipment_ids': [-1] * 9 + [133, 0, 2, -1, -1],
            'expected_actors': [{'slot': slot, 'team': 1 if slot < 6 else 2, 'meka': meka}
                                for slot, meka in enumerate((113, 27, 29, 4, 29, 27, 0))],
            'timeout_ms': 900000, 'max_record_frames': 7200,
            'mute': True, 'no_activate': True}
    if scenario != 'hell554':
        # Original Hell250 / Hell404 deployments, verified against the current raw BINs.
        row, rank, map_id, enemies = ((2, 8, 57, (2, 3)) if scenario == 'snow-pair'
                                      else (1, 6, 27, (63,) * 8))
        plan.update(scenario=scenario, stage_row=row, stage_rank=rank, stage_unlock_id=-1, map=map_id,
                    equipment_ids=[-1] * 9 + [135, 136, 137, -1, -1],
                    expected_actors=[{'slot': 0, 'team': 1, 'meka': player_meka}] +
                                    [{'slot': i, 'team': 2, 'meka': meka} for i, meka in enumerate(enemies, 1)])
    if equipment_ids is not None:
        if scenario != 'snow-pair':
            raise ValueError('Explicit Hell equipment is supported only for the existing pair scene')
        equipment = _template_contract(replay_slot, player_meka, equipment_ids)['equipment_ids']
        if equipment[9] < 0:
            raise ValueError('Hell pair input requires an equipped ordinary Dash A weapon')
        plan.update(equipment_ids=equipment, attack_weapon=equipment[9])
    return plan


def _checked_hell_plan(plan):
    if not isinstance(plan, dict):
        raise ValueError('Unexpected Hell plan')
    expected = _hell_contract(plan.get('replay_slot'), plan.get('scenario', 'hell554'),
                              plan.get('equipment_ids') if 'attack_weapon' in plan else None,
                              player_meka=plan.get('player_meka'))
    if plan != expected or json.dumps(plan, sort_keys=True) != json.dumps(expected, sort_keys=True):
        raise ValueError('Unexpected Hell plan')
    return expected


def _hell_path(replay_path):
    path = check_no_links(replay_path)
    match = re.fullmatch(r'HellReplay([0-9]{3})\.dat', path.name)
    if (not match or not 1 <= int(match[1]) <= 100 or not path.is_relative_to(PROJECT_ROOT / 'target')
            or tuple(path.parent.parts[-4:]) != ('docs', 'GIGA', 'BALDRSKY_DIVEX', 'Save')):
        raise ValueError('Hell output must be HellReplay001..100.dat in a private Save under repository target')
    return path


def make_hell_plan(save_root, replay_slot=3, *, scenario='hell554', equipment_ids=None, player_meka=113):
    plan = _hell_contract(replay_slot, scenario, equipment_ids, player_meka=player_meka)
    path = _hell_path(Path(save_root) / ('HellReplay%03d.dat' % replay_slot))
    if path.exists():
        raise ValueError(f'Hell output {path.name} already exists; preserve it and choose an empty slot')
    return plan


def validate_hell_record(replay_path, plan):
    """Parse only what the game saved; never generate, normalize or rewrite Hell inputs."""
    plan = _checked_hell_plan(plan)
    path = _hell_path(replay_path)
    if path.name != 'HellReplay%03d.dat' % plan['replay_slot']:
        raise ValueError('Hell output basename does not match the planned replay slot')
    data = bounded_read(path, MAX_FILE_BYTES)
    replay = parse_hell_replay(data)
    seed = struct.unpack('<683I', replay.blocks[1].decoded)
    equipment = list(struct.unpack_from('<14i', replay.blocks[1].decoded, 1260))
    if seed[1] != plan['player_meka'] or seed[666] != plan['stage_row'] or equipment != plan['equipment_ids']:
        raise ValueError('Game-written Hell actor, stage or complete equipment does not match the plan')
    if not 1 <= replay.frames <= plan['max_record_frames']:
        raise ValueError('Game-written Hell recording has no inputs or exceeds the bounded scene')
    return {'path': str(path), 'header': [100, 3852], 'replay_slot': plan['replay_slot'],
            'stage_row': seed[666], 'player_meka': seed[1], 'equipment_ids': equipment,
            'frames': replay.frames,
            'hell_flag_frames': sum(bool(edge & 0xFF000000) for edge, _ in struct.iter_unpack('<II', replay.blocks[2].decoded)),
            'replay_sha256': hashlib.sha256(data).hexdigest(),
            'input_sha256': hashlib.sha256(replay.blocks[2].decoded).hexdigest(),
            'block_sha256': [hashlib.sha256(block.encoded).hexdigest() for block in replay.blocks]}


def summarize_hell_scenario(plan, result):
    """Keep requested button pulses distinct from observed native weapon activations."""
    requested = _checked_hell_plan(plan)
    scenario = requested.get('scenario')
    if scenario is None:
        return None
    result = result or {}
    attempts = (result.get('inputPlan') or {}).get('attempts') or []
    weapon = requested.get('attack_weapon', 135)
    generic_activations = result.get('observedWeaponActivations')
    activations = ([item for item in generic_activations if item.get('active') == weapon]
                   if generic_activations is not None else
                   (result.get('observed135Activations') or []) if weapon == 135 else [])
    sent = [attempt for attempt in attempts if attempt.get('sent') is True]
    outside_at_input = any(attempt.get('outsideCount', 0) > 0 for attempt in sent)
    moving_at_input = bool(sent) and all(attempt.get('movementWitness') for attempt in sent)
    return {'scenario': scenario, 'requested_weapon': weapon, 'input_attempts': attempts,
            'observed_weapon_activations': activations,
            **({'observed_135_activations': activations} if weapon == 135 else {}),
            'input_requests_without_observed_activation': max(0, len(sent) - len(activations)),
            'outside_actor_observed_at_input': outside_at_input,
            'moving_enemy_observed_before_input': moving_at_input,
            'conditions_met': (len(activations) == 2 and
                               (len(sent) >= 2 and moving_at_input if scenario == 'snow-group' else len(sent) == 2)),
            'record_end_objects': result.get('recordEndObjects'),
            'scene_exit_objects': result.get('sceneExitObjects'),
            'effect_acceptance': 'Requires review of actual per-victim HP/state and inside/outside positions at impact; input conditions alone are not effect acceptance.'}


def script_for_case(exe_path, replay_path, plan):
    template = plan.get('mode') == 'create_template'
    templates = plan.get('mode') == 'create_templates'
    batch = plan.get('mode') == 'replay_batch'
    hell = plan.get('mode') == 'hell_friendlies'
    stages = plan.get('mode') == 'hell_stages'
    survival = stages and 'survival' in plan
    upgrades = stages and 'upgrades' in plan
    preview = plan.get('mode') == 'menu_preview'
    replay_paths = []
    if stages:
        if survival:
            from bhe_background_test.survival import checked_plan
        elif upgrades:
            from bhe_background_test.upgrade import checked_plan
        else:
            from bhe_background_test.stage import checked_plan
        actual = checked_plan(plan)
        if replay_path is not None:
            raise ValueError('Hell stage verification takes no replay')
    elif preview:
        actual = make_series_plan(plan['menus']) if 'menus' in plan else checked_menu(plan)
        if replay_path is not None or json.dumps(actual, sort_keys=True) != json.dumps(plan, sort_keys=True):
            raise ValueError('Unexpected preview plan')
    elif hell:
        requested = _checked_hell_plan(plan)
        path = _hell_path(replay_path)
        save = check_no_links(Path(exe_path).parent.parent / 'docs/GIGA/BALDRSKY_DIVEX/Save')
        if path != save / ('HellReplay%03d.dat' % requested['replay_slot']):
            raise ValueError('Hell output must belong to the executable case private Save directory')
        actual = make_hell_plan(save, requested['replay_slot'], scenario=requested.get('scenario', 'hell554'),
                                player_meka=requested['player_meka'],
                                equipment_ids=requested['equipment_ids'] if 'attack_weapon' in requested else None)
    elif batch:
        save = check_no_links(Path(exe_path).parent.parent / 'docs/GIGA/BALDRSKY_DIVEX/Save')
        replay_paths = [check_no_links(save / ('Replay%03d.dat' % item['replay_slot'])) for item in plan.get('rounds', [])]
        if not replay_paths or check_no_links(replay_path) != replay_paths[0]:
            raise ValueError('Replay batch paths must belong to the executable case private Save directory')
        compact = [i for i, item in enumerate(plan['rounds'], 1) if item.get('compact_observation') is True]
        actual = make_batch_plan(replay_paths, collect_all=plan.get('collect_all', False), compact_rounds=compact)
    elif templates:
        save = check_no_links(Path(exe_path).parent.parent / 'docs/GIGA/BALDRSKY_DIVEX/Save')
        requests = [{'actor': item['player_meka'], 'equipment': item['equipment_ids'], 'replay': item['replay_slot']}
                    for item in plan['templates']]
        actual = make_templates_plan(save, requests)
        if replay_path is not None or json.dumps(actual, sort_keys=True) != json.dumps(plan, sort_keys=True):
            raise ValueError('Unexpected normal UI template batch plan')
    elif template:
        requested = _checked_template_plan(plan)
        actual = make_template_plan(replay_path, player_meka=requested['player_meka'],
                                    equipment_ids=requested['equipment_ids'], **requested.get('training_opponent', {}))
    else:
        actual = make_plan(replay_path)
    if template:
        expected = check_no_links(Path(exe_path).parent.parent / 'docs/GIGA/BALDRSKY_DIVEX/Save' /
                                  ('Replay%03d.dat' % plan['replay_slot']))
        if _template_path(replay_path) != expected:
            raise ValueError('Template output must belong to the executable case private Save directory')
    if plan != actual:
        raise ValueError('Background plan/replay identity changed')
    profile = profile_for_exe(exe_path, observe_combat=not (preview or stages))
    if stages and 'quickExit' in plan:
        from bhe_runtime_observer import LEGACY_EXIT_EXE_SHA256, PAGED_NEKO_EXE_SHA256, NX1_EXE_SHA256
        if profile['exeSha256'] not in (PAGED_NEKO_EXE_SHA256, NX1_EXE_SHA256, LEGACY_EXIT_EXE_SHA256):
            raise ValueError('Quick exit needs the matching 127-ID game')
    data = Path(exe_path).read_bytes()
    pe = struct.unpack_from('<I', data, 0x3C)[0]
    sections, optional = struct.unpack_from('<H', data, pe + 6)[0], struct.unpack_from('<H', data, pe + 20)[0]
    table = pe + 24 + optional
    hooks = {}
    participants = plan['rounds'] if batch else plan['templates'] if templates else [plan]
    if preview and 'menus' in plan:
        participants = plan['menus']
    actors = {item.get(field) for item in participants for field in ('player_meka', 'enemy_meka')}
    bfe_groups = {actor: group for actor, group in BFE_VOICE_GROUPS.items() if actor in actors}
    initializer_arms = {}
    for participant in participants:
        actor = participant.get('player_meka')
        if actor in INITIALIZER_ARMS and (preview or batch):
            initializer = INITIALIZER_ARMS[actor]
            equipment = participant.get('equipment_ids', [])
            if (preview and initializer in participant['weapon_ids']) or (
                    len(equipment) == 14 and equipment[13] == initializer):
                initializer_arms[actor] = initializer
    initializer_groups = {a: INITIALIZER_VOICES[a][1] for a in initializer_arms if a in INITIALIZER_VOICES}
    addresses = dict(ADDRESSES)
    if survival:
        addresses.update(survival_wave=0x6033A0, stage_cpu=0x6604C0, stage_start=0x620A72)
    elif stages:
        addresses.update(stage_load=0x77FBE0, stage_deploy=0x675B00, stage_cpu=0x6604C0,
                         stage_reserve=0x675960, stage_queue=0x5EF820, stage_profile=0x62CB80,
                         stage_choose=0x660120, stage_start=0x620A72,
                         stage_death=0x6225D8, stage_exit=0x621EF0, stage_spawn=0x5EF0D0,
                         stage_queue_tick=0x5EF3E0)
    if upgrades:
        addresses.update(upgrade_purchase=0x51FC30, upgrade_coin=0x452ED0)
    if stages and 'replay_slot' in plan:
        addresses.update(stage_replay_load=0x44B450)
    if initializer_arms:
        addresses.update(radial_work=0x64DE80, radial_manager=0x77E0C0, resolve_sprite=0x61C5E0)
    if hell or bfe_groups or initializer_groups:
        addresses.update(HELL_VOICE_ADDRESSES)
    if bfe_groups or initializer_groups:
        addresses.update(TOORU_VOICE_ADDRESSES)
    for name, va in addresses.items():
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
    if stages and 'replay_slot' in plan:
        from bhe_runtime_observer import PAGED_NEKO_EXE_SHA256, NX1_EXE_SHA256
        if profile['exeSha256'] not in (PAGED_NEKO_EXE_SHA256, NX1_EXE_SHA256):
            raise ValueError('This replay check requires NX v1')
        case = check_no_links(Path(exe_path).parent.parent)
        from bhe_runtime_session import RUNTIME_ROOT, SAVE_SUFFIX, case_path
        if case != case_path(RUNTIME_ROOT, case.name):
            raise ValueError('Use a private case to save a Hell replay')
        output = _hell_path(case / 'docs' / SAVE_SUFFIX / ('HellReplay%03d.dat' % plan['replay_slot']))
        if output.exists():
            raise ValueError('Replay slot is already occupied')
        config['output_path'] = str(output)
    if bfe_groups:
        config['bfe_voice_groups'] = bfe_groups
    if initializer_groups:
        config['initializer_voice_groups'] = initializer_groups
    if initializer_arms:
        config['initializer_arms'] = initializer_arms
    if batch:
        config['replay_paths'] = [str(path) for path in replay_paths]
    if template:
        config['output_path'] = str(_template_path(replay_path))
    if templates:
        config['templates'] = [{**item, 'output_path': str(save / ('Replay%03d.dat' % item['replay_slot']))}
                               for item in actual['templates']]
    if hell:
        config['output_path'] = str(_hell_path(replay_path))
    return ('(function(){\nconst backgroundPlan=' + json.dumps(config) + ';\n'
            + (SOURCE_ROOT / 'policy.js').read_text(encoding='utf-8') + '\n'
            + ((SOURCE_ROOT / 'preview.js').read_text(encoding='utf-8') + '\n' if preview else '')
            + ((SOURCE_ROOT / 'opponent.js').read_text(encoding='utf-8') + '\n' if template and 'training_opponent' in plan else '')
            + (SOURCE_ROOT / 'native.js').read_text(encoding='utf-8') + '\n'
            + ((SOURCE_ROOT / 'initializer.js').read_text(encoding='utf-8') + '\n' if initializer_arms else '')
            + ((SOURCE_ROOT / 'hell.js').read_text(encoding='utf-8') + '\n' if hell or stages else '')
            + ((SOURCE_ROOT / 'upgrade.js').read_text(encoding='utf-8') + '\n' if upgrades else '')
            + ((SOURCE_ROOT / 'stage_option.js').read_text(encoding='utf-8') + '\n'
               if stages and 'quickExit' in plan else '')
            + ((SOURCE_ROOT / 'stage_replay.js').read_text(encoding='utf-8') + '\n'
               if stages and 'replay_slot' in plan else '')
            + ((SOURCE_ROOT / 'observations' / 'opening_camera.js').read_text(encoding='utf-8') + '\n' if stages and not survival else '')
            + ((SOURCE_ROOT / 'nightmare_waves.js').read_text(encoding='utf-8') + '\n' if stages and not survival else '')
            + ((SOURCE_ROOT / 'wave_trial.js').read_text(encoding='utf-8') + '\n' if stages and (plan.get('waveTrial') or plan.get('scoreTrial')) else '')
            + ((SOURCE_ROOT / ('survival.js' if survival else 'stage.js')).read_text(encoding='utf-8') + '\n'
               if stages else '')
            + ((SOURCE_ROOT / 'voice.js').read_text(encoding='utf-8') + '\n'
               if hell or bfe_groups or initializer_groups else '') + '})();\n')
