"""Selected Hell replay contracts and friendly-fire scenarios."""
import hashlib
import json
from pathlib import Path
import re
import struct

from bhe_background_test import BFE_VOICE_GROUPS
from bhe_background_test.plans import SCHEMA
from bhe_background_test.plans.training import _template_contract
from bhe_replay_input_fixture import MAX_FILE_BYTES, bounded_read, parse_hell_replay
from bhe_runtime_session import PROJECT_ROOT, check_no_links


HELL_SCENARIOS = ('hell554', 'snow-pair', 'snow-group')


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
