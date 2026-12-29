"""Observe ordinary Survival floor 6 in an isolated 127-unit game.

python -B tools/bhe_background_test/survival.py --label smoke --seed target/NeXAS-Recommended-SET20 --player 126
Use a save which has reached floor 6. The game's own confirmation spends 25
in-game coins in the isolated copy. The player supplies no combat inputs.
"""
import argparse
from contextlib import ExitStack
import json
import os
from pathlib import Path
import struct
import sys

sys.dont_write_bytecode = True
TOOLS = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(TOOLS))
import bhe_runtime_session as session
from bhe_background_test.initializer import GAME, ensure_idle, overlays
from bhe_background_test.host.responsiveness import limited_io
from bhe_background_test.stage import WORK, read, require

PLAYERS = list(range(103, 127))
PREFIX = 'frida-background-survival-'


def make_plan(players, frames=300):
    require(type(players) is list and players and all(type(i) is int and i in PLAYERS for i in players)
            and len(set(players)) == len(players), 'Expected distinct playable IDs 103..126')
    require(type(frames) is int and 60 <= frames <= 1800, 'Choose 60..1800 observed loops')
    return dict(mode='hell_stages', survival=True, players=players, floor=6, mapId=373, enemy=103,
                mute=True, no_activate=True, frames=frames, timeout_ms=180000 + len(players) * 20000)


def checked_plan(plan):
    expected = make_plan(plan.get('players'), plan.get('frames'))
    require(json.dumps(plan, sort_keys=True) == json.dumps(expected, sort_keys=True), 'Unexpected Survival plan')
    return expected


def validate(plan, events):
    plan = checked_plan(plan)
    trace = [e for e in events if e.get('type', '').startswith('survival_')]
    kinds = ['survival_roster'] + ['survival_selected'] * len(plan['players']) + [
        'survival_floor', 'survival_confirm', 'survival_wave', 'survival_initial', 'survival_result']
    require([e['type'] for e in trace] == kinds, 'Incomplete or duplicated Survival route')
    require(trace[0]['actors'] == PLAYERS and [e['actor'] for e in trace[1:-5]] == plan['players'],
            'Selected Survival actors do not match')
    floor, confirm, wave, scene, result = trace[-5:]
    require(floor['floor'] == 6 and floor['mapId'] == 373 and floor['generated'] == [[103, 3, 0, 0, 0]]
            and confirm['floor'] == 6 and confirm['kind'] == 22 and wave['index'] == 5,
            'Expected the original unlocked Survival floor selector and the Akao encounter')
    require(scene['outerMode'] == 1 and scene['floor'] == result['floor'] == 6
            and scene['mapId'] == result['mapId'] == 373
            and scene['player'] == result['player'] == plan['players'][-1]
            and scene['hpMax'] > 0 and scene['boosterMax'] >= 0
            and len(scene['plugins']) == 5 and all(type(v) is int and 0 <= v < 2**32 for v in scene['plugins']),
            'Invalid Survival actor, map or extension values')
    friend = [a for a in scene['actors'] if a['team'] == 1]
    enemies = [a for a in scene['actors'] if a['team'] == 2]
    require(len(friend) == len(enemies) == 1 and friend[0]['meka'] == scene['player']
            and friend[0]['actor'] != enemies[0]['actor'] == result['enemyActor']
            and enemies[0]['meka'] == result['enemy'] == 103
            and result['frames'] >= plan['frames'] and result['profile'] == 0 and result['cpuTicks'] > 0,
            'Missing real Survival opponent or CPU updates')
    return result


def preflight(seed, pac):
    # This save uses the same serialized 127-unit character block as the
    # equipment migration tool. Its prefix starts with a length DWORD.
    sys.path.insert(0, str(TOOLS / 'bfe_delivery'))
    import migrate_roster
    from campaign import survival as nightmare_survival
    from pac import Archive

    require(seed.is_relative_to(session.PROJECT_ROOT / 'target') and (seed / 'Config.dat').is_file(),
            'Choose an independent 127-ID seed under target')
    require(not (seed / 'SurvivalRenume.dat').exists(), 'Do not use a suspended run')
    config = session.check_no_links(seed / 'Config.dat')
    _, data = migrate_roster.unpack_config(config.read_bytes())
    migrate_roster.equipment_start(data, 127)
    highest, = struct.unpack_from('<I', data, migrate_roster.SELECTED + 4)
    require(highest >= 6, 'The isolated seed has not reached Survival floor 6')
    with ExitStack() as stack:
        archive = Archive(pac, stack)
        require({name.casefold() for name in nightmare_survival.MEMBERS} <= archive.members.keys(),
                'The candidate does not include ordinary Survival')
        actual = {name: archive.read(name.casefold()) for name in nightmare_survival.MEMBERS}
        gates = 'r_bhe_mapb06_hellgate02.spm' in archive.members
        require(actual == nightmare_survival.compile_tables(actual, gates, 'bfe_09_01_00.map' in archive.members),
                'Invalid Survival overlay')


def report(case):
    state = read(case / 'state.json')
    plan = checked_plan(read(case / 'background-plan.json'))
    events = []
    with session.check_no_links(case / 'events.jsonl').open(encoding='utf-8') as stream:
        for line in stream:
            event = json.loads(line).get('message', {}).get('payload', {})
            if event.get('type', '').startswith('survival_') or event.get('type') in ('exception', 'background_complete'):
                events.append(event)
    bg = state.get('background') or {}
    budget = state.get('resource_budget') or {}
    safe = (state.get('background_plan') == plan and state.get('status') == 'exited' and state.get('exit_code') == 0
            and state.get('background_complete') and not state.get('failure')
            and state.get('external_write_count') == 0 and not state.get('guard_violations')
            and state.get('owned_process_exit_confirmed') and state.get('guard_cleanup_complete')
            and not state.get('cleanup_pending') and state.get('original_save_check', {}).get('unchanged')
            and state.get('original_base_check', {}).get('unchanged') and state.get('source_files_check')
            and all(state['source_files_check'].values()) and session.game_copies_reclaimed(case, state)
            and bg.get('foregroundSamples', 0) > 0 and bg.get('ownForegroundSamples') == 0
            and bg.get('plays', 0) > 0 and bg['plays'] == bg.get('mutedPlays')
            and budget.get('jobVerified') and not budget.get('desktopAlarm')
            and not any(e.get('exceptionType') == 'access-violation' for e in events))
    require(safe, f"Survival session failed: {state.get('failure')} {state.get('background_error')}")
    result = validate(plan, events)
    require([e for e in events if e.get('type') == 'background_complete'] == [bg]
            and bg.get('survival') == {k: v for k, v in result.items() if k != 'type'}, 'Changed Survival result')
    scene = next(e for e in events if e.get('type') == 'survival_initial')
    rotation = next(e for e in events if e.get('type') == 'survival_floor').get('rotation')
    if rotation is not None:
        require(not rotation['incomplete'] and len(rotation['maps']) == (rotation['floors'] + 4) // 5,
                'Incomplete Survival rotation readback')
        require(set(map(int, rotation['firstSeen'])) <= set(PLAYERS), 'Unexpected added Survival pilot')
    print(json.dumps(dict(case=case.name, players=plan['players'], scene=scene, result=result, rotation=rotation,
                          resourceBudget=budget, muted=bg['mutedPlays'], foreground=bg['ownForegroundSamples'])))
    return 0


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--label', required=True, help='Fresh case label')
    parser.add_argument('--seed', type=Path, help='Separate Config.dat directory below target')
    parser.add_argument('--exe', type=Path, default=GAME / 'BaldrSky.exe')
    parser.add_argument('--pac', type=Path, help='Installed or staged 05ModBfe.pac')
    who = parser.add_mutually_exclusive_group()
    who.add_argument('--player', type=int, choices=PLAYERS, default=126)
    who.add_argument('--all-players', action='store_true', help='Visit each unit via the selector before starting as 126')
    parser.add_argument('--frames', type=int, default=300)
    parser.add_argument('--report', action='store_true', help='Read existing evidence only')
    args = parser.parse_args()
    case = session.case_path(session.RUNTIME_ROOT, PREFIX + args.label)
    if args.report:
        return report(case)
    require(not case.exists() and args.seed is not None, 'Choose a new case and independent --seed')
    temporary = session.check_no_links(WORK / 'tmp')
    temporary.mkdir(parents=True, exist_ok=True)
    os.environ.update(TEMP=str(temporary), TMP=str(temporary), TMPDIR=str(temporary))
    exe, seed = map(session.check_no_links, (args.exe, args.seed))
    require(exe.name == 'BaldrSky.exe' and exe.is_relative_to(session.PROJECT_ROOT / 'target'),
            'Choose a managed 127-unit executable')
    pacs = overlays(args.pac)
    plan = make_plan(PLAYERS if args.all_players else [args.player], args.frames)
    from bhe_background_test.controller import script_for_case
    script_for_case(exe, None, plan)
    ensure_idle()
    with session.artifact_use_leases([GAME, exe, seed, *pacs]):
        preflight(seed, pacs[-1])
        session.prepare_case(base_dir=GAME, exe_path=exe, pac_paths=pacs, case_name=case.name,
                             save_dir=Path.home() / 'Documents' / session.SAVE_SUFFIX, save_seed_dir=seed)
        session.write_json(case / 'background-plan.json', plan)
        ensure_idle()
        rc = session.launch_case(case, timeout=plan['timeout_ms'] / 1000 + 30,
                                 observe_gameplay=True, background_plan=plan)
    ensure_idle()
    return rc if rc else report(case)


if __name__ == '__main__':
    with limited_io():
        raise SystemExit(session.run_cli(main))
