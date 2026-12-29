"""Verify paid extensions using the actual Hell Plug-In menu and an independent 127-ID seed.

--mode all buys and activates the four upgrades. --mode readback reopens a prior
private save without touching the menu. --cycle runs all/readback/half/off in
separate processes, carrying forward only the game's own private save.
"""
import argparse
import json
import os
from pathlib import Path
import struct
import sys

sys.dont_write_bytecode = True
TOOLS = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(TOOLS))
import bhe_runtime_session as session
from bhe_background_test import stage
from bhe_background_test.initializer import GAME, ensure_idle, overlays
from bhe_background_test.host.responsiveness import limited_io
from bhe_background_test.stage import require, read

PREFIX = 'frida-background-upgrade-'
PRICES = (500, 1000, 500, 1000)
MASKS = {'all': 15, 'readback': 15, 'half': 5, 'off': 0}


def _plan(stage_plan, mode):
    require(mode in MASKS, 'Choose a supported upgrade test')
    require(len(stage_plan['stages']) == 1 and 60 <= stage_plan['frames'] <= 1800,
            'Upgrade observation needs a bounded battle sample')
    item = stage_plan['stages'][0]
    require(item['row'] == item['slot'] + 99 and item['player'] is not None, 'Expected one appended stage')
    return dict(stage_plan, upgrades=True, upgradeMode=mode, upgradeMask=MASKS[mode])


def load_plan(spec, slot, player, mode, frames):
    return _plan(stage.load_plan(spec, [slot], frames, [player], 100), mode)


def checked_plan(plan):
    expected = _plan(stage.make_plan(plan['stages'], plan['frames']), plan.get('upgradeMode'))
    require(json.dumps(plan, sort_keys=True) == json.dumps(expected, sort_keys=True),
            'Unexpected paid extension plan')
    return expected


def active(flags):
    require(len(flags) == 5 and all(type(v) is int and 0 <= v < 2**32 for v in flags), 'Invalid plug-in flags')
    values = [v & 63 for v in flags[1:]]
    require(set(values) <= {26, 38, 42}, 'Expected locked, purchased-on or purchased-off upgrades')
    return sum((v == 38) << i for i, v in enumerate(values))


def validate(plan, events):
    plan = checked_plan(plan)
    menus = [e for e in events if e.get('type') == 'upgrade_menu']
    require(all(e.get('mode') == 0 and e['bank'] == '0x8750e4' and e['wallet'] == '0x8750dc' for e in menus),
            'Wrong purchase menu or plug-in bank')
    trace = [e for e in events if e.get('type', '').startswith('upgrade_') and e['type'] != 'upgrade_menu']
    require(len(trace) >= 2 and trace[0]['type'] == 'upgrade_open' and trace[0]['prices'] == list(PRICES),
            'Missing real price table')
    first = previous = trace[0]['before']
    mask = plan['upgradeMask']
    spent = 0
    purchases = []
    changes = []
    for i, action in enumerate(trace[1:], 1):
        if action['type'] == 'upgrade_close':
            break
        require(action['type'] in ('upgrade_change', 'upgrade_denied') and plan['upgradeMode'] != 'readback',
                'Unexpected upgrade input')
        before, after, item = action['before'], action['after'], action['id']
        require(307 <= item <= 310 and before == previous, 'Unaccounted change before an upgrade')
        j = item - 306
        require(before['forceSpent'] == after['forceSpent'] and before['force'] == after['force']
                and before['overKiller'] == after['overKiller'] and all(
                    v == after['live'][k] for k, v in enumerate(before['live']) if k != j),
                'A different item or wallet changed')
        price = PRICES[j-1]
        flag = before['live'][j] & 63
        wanted = bool(mask & (1 << (j - 1)))
        require((flag == 38) != wanted, 'Unnecessary or duplicate menu action')
        if action['type'] == 'upgrade_denied':
            require(i == len(trace)-1 and flag == 26 and before['coins'] < price
                    and before == after and action['message'] is True, 'Unverified refusal')
            return dict(denied=True, id=item, coins=before['coins'], price=price, debit=spent)
        buy = flag == 26
        charge = price if buy else 0
        require(action['kind'] == ('buy' if buy else 'toggle') and action['confirmed'] is buy
                and action['payment'] == -charge and before['coins'] >= charge
                and before['coins'] - after['coins'] == after['spent'] - before['spent'] == charge,
                'Wrong purchase, confirmation or debit')
        new_flag = after['live'][j] & 63
        require(new_flag in (38, 42) and (buy or (new_flag == 38) == wanted), 'Upgrade state was not applied')
        if buy:
            purchases.append(item)
        spent += charge
        changes.append(item)
        previous = after
    require(len(trace) >= 3 and trace[-2]['type'] == 'upgrade_close' and trace[-1]['type'] == 'upgrade_combat'
            and len(changes) == len(trace) - 3, 'Missing close or live combat result')
    final, combat = trace[-2]['after'], trace[-1]
    require(active(final['live']) == active(final['saved']) == mask and final['live'] == previous['live']
            and final['live'][0] == first['live'][0] and final['overKiller'] == first['overKiller']
            and first['coins'] - final['coins'] == final['spent'] - first['spent'] == spent
            and final['forceSpent'] == first['forceSpent'], 'Upgrade flags or wallet changed on close')
    require(combat['outerMode'] == 4 and combat['player'] == plan['stages'][0]['player']
            and active(combat['after']['live']) == active(combat['after']['saved']) == mask
            and combat['after']['coins'] == final['coins'], 'Unexpected combat state')
    hp = 2000 + 1000 * (mask & 3).bit_count()
    booster = 4 + (mask >> 2).bit_count()
    require((combat['hpMax'], combat['boosterMax']) == (hp, booster),
            f"Expected {hp} HP and {booster} boosters, observed {combat['hpMax']} and {combat['boosterMax']}")
    return dict(denied=False, debit=spent, purchased=purchases, changes=changes, mask=mask, hpMax=hp,
                boosterMax=booster, before=first, after=final, combat=combat['after'])


def saved_config(path):
    """7288C0 writes the coin DWORD after ten compressed chunks. The saved
    flags and total spending are in the fixed prefix of the final character chunk."""
    sys.path.insert(0, str(TOOLS / 'bfe_delivery'))
    from migrate_roster import unpack_config, equipment_start
    prefix, data = unpack_config(session.check_no_links(path).read_bytes())
    equipment_start(data, 127)
    pos = 4
    for _ in range(10):
        pos += 8 + struct.unpack_from('<I', prefix, pos + 4)[0]
    return dict(coins=struct.unpack_from('<i', prefix, pos)[0],
                spent=struct.unpack_from('<I', data, 4 + 0x873818 - 0x870ca8)[0],
                flags=list(struct.unpack_from('<5I', data, 4 + 0x872f54 - 0x870ca8)))


def report(case):
    state = read(case / 'state.json')
    plan = checked_plan(read(case / 'background-plan.json'))
    events = []
    with session.check_no_links(case / 'events.jsonl').open(encoding='utf-8') as stream:
        for line in stream:
            event = json.loads(line).get('message', {}).get('payload', {})
            if event.get('type', '').startswith('upgrade_') or event.get('type') in (
                    'exception', 'background_stage_initial', 'background_stage_result', 'background_complete'):
                events.append(event)
    bg = state.get('background') or {}
    budget = state.get('resource_budget') or {}
    require(state.get('background_plan') == plan and state.get('status') == 'exited' and state.get('exit_code') == 0
            and state.get('background_complete') and not state.get('failure')
            and state.get('external_write_count') == 0 and not state.get('guard_violations')
            and state.get('owned_process_exit_confirmed') and state.get('guard_cleanup_complete')
            and not state.get('cleanup_pending') and state.get('original_save_check', {}).get('unchanged')
            and state.get('original_base_check', {}).get('unchanged') and state.get('source_files_check')
            and all(state['source_files_check'].values()) and session.game_copies_reclaimed(case, state)
            and bg.get('foregroundSamples', 0) > 0 and bg.get('ownForegroundSamples') == 0
            and bg.get('plays', 0) > 0 and bg['plays'] == bg.get('mutedPlays')
            and budget.get('jobVerified') and not budget.get('desktopAlarm')
            and not any(e.get('exceptionType') == 'access-violation' for e in events)
            and [e for e in events if e.get('type') == 'background_complete'] == [bg],
            f"Unsafe or incomplete upgrade test: {state.get('failure')} {state.get('background_error')}")
    result = validate(plan, events)
    if not result['denied']:
        item = plan['stages'][0]
        starts = [e for e in events if e.get('type') == 'background_stage_initial']
        ends = [e['result'] for e in events if e.get('type') == 'background_stage_result']
        require(len(starts) == len(ends) == bg.get('stageCount') == 1
                and starts[0]['row'] == ends[0]['row'] == item['row']
                and starts[0]['map'] == ends[0]['map'] == item['mapId']
                and starts[0]['playerMeka'] == ends[0]['playerMeka'] == item['player']
                and starts[0]['upgrade'] == ends[0]['upgrade']
                and ends[0]['lastCounter'] - ends[0]['firstCounter'] >= plan['frames'],
                'Missing native Hell battle corroboration')
        disk = saved_config(case / 'docs' / session.SAVE_SUFFIX / 'Config.dat')
        require(active(disk['flags']) == result['mask'] and disk['coins'] == result['after']['coins']
                and disk['spent'] == result['after']['spent'], f'Private Config.dat differs: {disk}')
        result['privateSave'] = disk
    print(json.dumps(dict(case=case.name, mode=plan['upgradeMode'], **result), ensure_ascii=False))
    return result


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--label', required=True)
    parser.add_argument('--seed', type=Path, help='Independent Config.dat directory below target')
    parser.add_argument('--exe', type=Path, default=GAME / 'BaldrSky.exe')
    parser.add_argument('--pac', type=Path)
    parser.add_argument('--spec', type=Path, default=stage.DEFAULT_SPEC)
    parser.add_argument('--slot', type=int, default=1, help='Appended slot, e.g. 1 = stage 101')
    parser.add_argument('--player', type=int, default=0, choices=stage.available_players())
    parser.add_argument('--frames', type=int, default=120)
    route = parser.add_mutually_exclusive_group()
    route.add_argument('--mode', choices=MASKS, default='all')
    route.add_argument('--cycle', action='store_true', help='Run all, restart, half and off with the game-created saves')
    parser.add_argument('--report', action='store_true', help='Read an existing case without launching or writing files')
    args = parser.parse_args()
    modes = list(MASKS) if args.cycle else [args.mode]
    cases = [session.case_path(session.RUNTIME_ROOT, PREFIX + args.label + ('-' + k if args.cycle else ''))
             for k in modes]
    if not args.report:
        require(args.seed is not None and not any(c.exists() for c in cases), 'Choose a fresh case and independent seed')
        temporary = session.check_no_links(stage.WORK / 'tmp')
        temporary.mkdir(parents=True, exist_ok=True)
        os.environ.update(TEMP=str(temporary), TMP=str(temporary), TMPDIR=str(temporary))
        exe, seed = map(session.check_no_links, (args.exe, args.seed))
        require(exe.name == 'BaldrSky.exe' and exe.is_relative_to(session.PROJECT_ROOT / 'target')
                and seed.is_relative_to(session.PROJECT_ROOT / 'target'), 'Use managed inputs under target')
        pacs = overlays(args.pac)
        plans = [load_plan(args.spec, args.slot, args.player, mode, args.frames) for mode in modes]
        from bhe_background_test.controller import script_for_case
        for plan in plans:
            script_for_case(exe, None, plan)
        ensure_idle()
        with session.artifact_use_leases([GAME, exe, seed, *pacs]), session.PrivateGameBatch() as batch:
            for case, plan in zip(cases, plans, strict=True):
                ensure_idle()
                print('Seed', saved_config(seed / 'Config.dat'), flush=True)
                session.prepare_case(base_dir=GAME, exe_path=exe, pac_paths=pacs, case_name=case.name,
                                     save_dir=Path.home() / 'Documents' / session.SAVE_SUFFIX, save_seed_dir=seed,
                                     game_batch=batch)
                session.write_json(case / 'background-plan.json', plan)
                ensure_idle()
                rc = session.launch_case(case, timeout=plan['timeout_ms'] / 1000 + 30, observe_gameplay=True,
                                         background_plan=plan, game_batch=batch)
                ensure_idle()
                if rc:
                    return rc
                state = read(case / 'state.json')
                if state['background'].get('stageCount') == 0:
                    cases = cases[:cases.index(case) + 1]
                    break
                seed = case / 'docs' / session.SAVE_SUFFIX
    previous = None
    for index, case in enumerate(cases):
        result = report(case)
        if result['denied']:
            return 2
        if args.cycle:
            plan = checked_plan(read(case / 'background-plan.json'))
            require(plan['upgradeMode'] == modes[index], 'Wrong upgrade cycle order')
            if previous:
                prior, summary = previous
                source = prior / 'docs' / session.SAVE_SUFFIX / 'Config.dat'
                original = read(case / 'manifest.json')['save_seed_files']['Config.dat']
                require(original == session.file_record(source) and result['before']['coins'] == summary['after']['coins']
                        and result['before']['live'] == summary['after']['saved'], 'Wrong save used on restart')
            previous = (case, result)
    return 0


if __name__ == '__main__':
    with limited_io():
        raise SystemExit(session.run_cli(main))
