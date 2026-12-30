"""Assemble a validated, version-pinned native controller. Planning functions
remain importable from this module for the existing tool entry points.
"""
import json
from pathlib import Path
import struct

from bhe_background_test import BFE_VOICE_GROUPS, INITIALIZER_ARMS, INITIALIZER_VOICES
from bhe_background_test.driver import bundle
from bhe_background_test.plans.friendlies import (
    HELL_SCENARIOS, _checked_hell_plan, _hell_path, make_hell_plan, summarize_hell_scenario, validate_hell_record,
)
from bhe_background_test.plans.preview import make_preview_plan
from bhe_background_test.plans.preview_series import checked_menu, make_series_plan
from bhe_background_test.plans.replays import make_batch_plan, make_plan
from bhe_background_test.plans.training import (
    _checked_template_plan, _template_path, accept_template_output, make_template_plan, make_templates_plan,
    validate_template,
)
from bhe_replay_input_fixture import parse_replay
from bhe_runtime_observer import profile_for_exe
from bhe_runtime_session import check_no_links


ADDRESSES = {'loop': 0x6FDD00, 'command': 0x7A5320, 'load': 0x44B1F0,
             'dsound': 0x6DCF22, 'practice': 0x600010, 'input': 0x728290,
             'mci_play': 0x6DF7B0, 'dshow_play': 0x6DFB60, 'message_loop': 0x75BF00, 'focus': 0x798540,
             'actor_item_state': 0x54EE00, 'info_message': 0x71F1E0,
             'ui_ready': 0x7207F0, 'ui_ready_return': 0x7AAC49, 'replay_init': 0x4492D0}
HELL_VOICE_ADDRESSES = {'voice_request': 0x60CEC0, 'voice_gate': 0x60CC20,
                        'voice_dispatch': 0x65C020, 'voice_lookup': 0x65B920}
TOORU_VOICE_ADDRESSES = {'voice_direct': 0x60CDF0, 'voice_play': 0x667F30, 'voice_clip': 0x6660E0}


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
        if 'camera' in plan:
            from bhe_background_test.plans.camera import checked_plan
        elif survival:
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
        actual = make_batch_plan(replay_paths, collect_all=plan.get('collect_all', False), compact_rounds=compact,
                                 strike_trials=plan.get('strike_trials', False))
    elif templates:
        save = check_no_links(Path(exe_path).parent.parent / 'docs/GIGA/BALDRSKY_DIVEX/Save')
        requests = [{'actor': item['player_meka'], 'equipment': item['equipment_ids'], 'replay': item['replay_slot'],
                     'training_opponent': item.get('training_opponent', {}),
                     'capacity_probe': item.get('capacity_probe', False)} for item in plan['templates']]
        actual = make_templates_plan(save, requests)
        if replay_path is not None or json.dumps(actual, sort_keys=True) != json.dumps(plan, sort_keys=True):
            raise ValueError('Unexpected normal UI template batch plan')
    elif template:
        requested = _checked_template_plan(plan)
        actual = make_template_plan(replay_path, player_meka=requested['player_meka'],
                                    equipment_ids=requested['equipment_ids'], capacity_probe=requested.get('capacity_probe', False),
                                    **requested.get('training_opponent', {}))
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
        from bhe_runtime_observer import LEGACY_EXIT_EXE_SHA256, PAGED_NEKO_EXE_SHA256, CAMERA_EXES, NX1_EXE_SHA256
        if profile['exeSha256'] not in (PAGED_NEKO_EXE_SHA256, *CAMERA_EXES, NX1_EXE_SHA256, LEGACY_EXIT_EXE_SHA256):
            raise ValueError('Quick exit needs the matching 127-ID game')
    data = Path(exe_path).read_bytes()
    pe = struct.unpack_from('<I', data, 0x3C)[0]
    sections, optional = struct.unpack_from('<H', data, pe + 6)[0], struct.unpack_from('<H', data, pe + 20)[0]
    table = pe + 24 + optional
    hooks = {}
    participants = plan['rounds'] if batch else plan['templates'] if templates else [plan]
    if preview and 'menus' in plan:
        participants = plan['menus']
    if (preview or template or templates or batch) and any(
            t.get('check_columns') or any(w >= 153 for w in t.get('equipment_ids', t.get('weapon_ids', [])))
            for t in participants):
        from bhe_runtime_observer import WEAPON_BANK_EXES
        if profile['exeSha256'] not in WEAPON_BANK_EXES:
            raise ValueError('High weapon IDs require a verified 256-row runtime')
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
    if batch and 113 in initializer_arms:
        # Sou keeps the two native BHE variants in voice bank 40.
        initializer_groups[113] = 40
    addresses = dict(ADDRESSES)
    if batch and plan.get('strike_trials') or stages and plan.get('strikeTrial'):
        from bhe_runtime_observer import WEAPON_BANK_EXES
        if profile['exeSha256'] not in WEAPON_BANK_EXES:
            raise ValueError('Strike trials require the expanded weapon runtime')
        addresses.update(strike_contact=0x622b20)
    if survival:
        addresses.update(survival_wave=0x6033A0, stage_cpu=0x6604C0, stage_start=0x620A72)
    elif stages:
        addresses.update(stage_load=0x77FBE0, stage_deploy=0x675B00, stage_cpu=0x6604C0,
                         stage_reserve=0x675960, stage_queue=0x5EF820, stage_profile=0x62CB80,
                         stage_choose=0x660120, stage_start=0x620A72,
                         stage_death=0x6225D8, stage_exit=0x621EF0, stage_spawn=0x5EF0D0,
                         stage_queue_tick=0x5EF3E0)
    if stages and 'camera' in plan:
        from bhe_runtime_observer import CAMERA_EXES
        if profile['exeSha256'] not in CAMERA_EXES:
            raise ValueError('Camera verification requires the matching camera runtime')
        addresses.update(camera_follow=0x45CB54)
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
        from bhe_runtime_observer import PAGED_NEKO_EXE_SHA256, CAMERA_EXES, NX1_EXE_SHA256
        if profile['exeSha256'] not in (PAGED_NEKO_EXE_SHA256, *CAMERA_EXES, NX1_EXE_SHA256):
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
    return bundle.render(config)
