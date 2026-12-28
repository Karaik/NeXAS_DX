"""Summarize completed Hell stage cases locally. No game or Frida process is started.

python -B tools/bhe_background_test/stage_report.py --row-offset 100 --labels append-02 append-03
Use all case labels covering the pack, with no duplicate stages or failed attempts.
"""
import argparse
from collections import Counter
import json
from pathlib import Path
import sys

sys.dont_write_bytecode = True
sys.path.insert(0, str(Path(__file__).resolve().parents[1]))

from bhe_background_test.stage import DEFAULT_SPEC, PREFIX, WORK, checked_plan, load_plan, read, require, session


def summarize_result(expected, result):
    menu = result['menu']
    slot = result['slot']
    require(result['reason'] == 'returned_to_menu', f'Slot {slot} was sampled without a return to the menu')
    require((result['row'], result['rank'], result['map']) ==
            (menu['row'], menu['rank'], menu['map']) ==
            (expected['row'], expected['level'], expected['mapId'])
            and menu['title'] == expected['title'], f'Unexpected menu or battle identity at slot {slot}')
    loaded = [(item['entry'], item['script']) for item in result['loads'] if item['loaded']]
    script = expected['script'] + '.bin'
    require((1000, script) in loaded and (1002, script) in loaded, f'Missing script at slot {slot}')
    player = result['playerMeka']
    actors = {a['slot']: a for a in result['initial']}
    require(actors[0]['meka'] == player and actors[0]['actor'] == result['player']
            and expected['player'] in (None, player), f'Wrong player at slot {slot}')
    require(result['allOpeningCpuActive'] and result['enemyStarts'] > 0, f'No enemy activity at slot {slot}')
    activity = {item['slot']: item for item in result['activity']}
    require(len(activity) == len(result['activity']), f'Duplicate active actor slots at slot {slot}')
    for index, enemy in enumerate(expected['opening'], 1):
        actor = actors[index]
        require(actor['meka'] == enemy['mekaId'] and actor['team'] == 2
                and activity[index]['actor'] == actor['actor'], f'Unexpected opening at slot {slot}')
    arrivals = {item['slot']: item for item in result['reinforcements']}
    reserves = {item['slot']: item['meka'] for item in result['reserves']}
    # The unmodified Neunzehn normally uses weapon 15 (デコイ). The clone
    # appears in slot 10000 without a #669 queue entry. Keep it in the CPU
    # log, but never count it as a refill or allow it on a four-unit trial.
    summons = []
    for index, actor in arrivals.items():
        if (menu['row'] < 200 and index == 10000 and actor['meka'] == 20 and actor.get('team') == 2
                and index not in reserves and any(a['meka'] == 19 and 15 in a.get('weapons', [])
                                                  for a in activity.values())):
            summons.append([index, actor['meka'], actor['counter']])
            continue
        require(reserves.get(index) == actor['meka'], f'Unexpected reinforcement at slot {slot}')
    cpu = []
    for index, item in sorted(activity.items()):
        selected = result['selectedProfiles'].get(str(index))
        require(item['cpuTicks'] > 0 and item['meka'] == (actors.get(index) or arrivals[index])['meka']
                and (selected is None or item['profile'] == selected), f'Unexpected CPU profile at slot {slot}')
        cpu.append([index, item['meka'], item['profile'], item['cpuTicks'], item['attackChoices'], item['starts']])
    zero, removed = result['playerDeathCounter'], result.get('playerExitCounter')
    if removed is not None:
        require(zero is not None and result['firstCounter'] <= zero <= removed <= result['endCounter'],
                f'Inconsistent KO timeline at slot {slot}')
    starts = [item['firstStart'] for item in activity.values() if 'firstStart' in item]
    return dict(slot=slot, menuNumber=menu['row'] + 1, title=menu['title'], script=script,
                rank=result['rank'], map=result['map'], player=player, initialHp=actors[0]['hp'],
                endHp=result['playerHp'], deathCounter=zero, exitCounter=removed,
                firstEnemyAttack=min(starts) if starts else None, radar=result.get('radar'),
                firstCounter=result['firstCounter'], lastCounter=result['lastCounter'],
                adjustedPositions=result['adjustedPositions'], cpu=cpu,
                queued=len(result['queue']), summons=summons,
                arrived=[[i, a['meka'], a['counter']] for i, a in arrivals.items() if i in reserves])


def summarize(labels, spec, offset):
    plans = {p['slot']: p for p in load_plan(spec, None, 0, row_offset=offset)['stages']}
    runs, stages, game = [], {}, None
    for label in labels:
        case = session.case_path(session.RUNTIME_ROOT, PREFIX + label)
        state = read(case / 'state.json')
        report = read(WORK / (case.name + '.json'))
        plan = checked_plan(read(case / 'background-plan.json'))
        require(state['background_plan'] == plan and report['case'] == case.name
                and report['complete'] and report['active'] and not plan['frames']
                and state['status'] == 'exited' and state['exit_code'] == 0
                and state['owned_process_exit_confirmed'] and state['guard_cleanup_complete']
                and state['original_save_check']['unchanged'] and state['original_base_check']['unchanged']
                and all(state['source_files_check'].values()) and state['external_write_count'] == 0,
                f'Incomplete session {label}')
        payload = state['game_files']
        require(game is None or game == payload, 'Cases use different game files')
        game = payload
        stats = report['background']
        slots = [item['slot'] for item in plan['stages']]
        players = [item['player'] for item in plan['stages']]
        require(stats['ownForegroundSamples'] == 0 and stats['foregroundSamples'] > 0
                and stats['plays'] == stats['mutedPlays'] > 0 and 'access-violation' not in report['exceptions']
                and slots == [item['slot'] for item in report['results']], f'Failed evidence in {label}')
        for item, result in zip(plan['stages'], report['results']):
            slot = item['slot']
            require(slot not in stages and item == dict(plans[slot], player=item['player']),
                    f'Duplicate or changed stage at slot {slot}')
            stages[slot] = summarize_result(item, result)
        runs.append(dict(label=label, slots=slots, players=players, exitCode=state['exit_code'],
                         foregroundSamples=stats['foregroundSamples'], ownForegroundSamples=stats['ownForegroundSamples'],
                         plays=stats['plays'], mutedPlays=stats['mutedPlays'], successfulPlays=stats.get('successfulPlays'),
                         exceptions=dict(Counter(report['exceptions'])), removed=len(state['input_copy_cleanup']['removed']),
                         originalSaveUnchanged=state['original_save_check']['unchanged'],
                         originalBaseUnchanged=state['original_base_check']['unchanged'],
                         sourceFilesUnchanged=all(state['source_files_check'].values()),
                         externalWrites=state['external_write_count'], guardClosed=state['guard_cleanup_complete']))
    require(plans.keys() == stages.keys(), f'Missing slots {sorted(plans.keys() - stages.keys())}')
    ordered = [stages[slot] for slot in sorted(stages)]
    activity = [item for stage in ordered for item in stage['cpu']]
    names = ('BaldrSky.exe', 'Config.pac', '01ModBhe.pac', '02ModBhe.pac', '03ModBfe.pac', '05ModBfe.pac')
    return dict(description='Normal Hell menu, real script loads and idle-player battles. '
                'Queued reserves count separately from observed arrivals. No victory or clearability claim.',
                sha256={name: game[name]['sha256'] for name in names}, rowOffset=offset,
                cpuColumns=['unitSlot', 'mekaId', 'initialProfile', 'cpuTicks', 'attackChoices', 'nativeStarts'],
                arrivedColumns=['unitSlot', 'mekaId', 'firstSampleCounter'],
                totals=dict(stages=len(ordered), playerIds=sorted({s['player'] for s in ordered}),
                            activeEnemyIds=sorted({row[1] for row in activity}),
                            attackingEnemyIds=sorted({row[1] for row in activity if row[5]}),
                            cpuActors=len(activity), starts=sum(row[5] for row in activity),
                            queued=sum(s['queued'] for s in ordered), arrivals=sum(len(s['arrived']) for s in ordered),
                            deaths=sum(s['deathCounter'] is not None for s in ordered),
                            foregroundSamples=sum(r['foregroundSamples'] for r in runs),
                            ownForegroundSamples=sum(r['ownForegroundSamples'] for r in runs),
                            mutedPlays=sum(r['mutedPlays'] for r in runs)),
                runs=runs, stages=ordered)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--labels', required=True, nargs='+')
    parser.add_argument('--spec', type=Path, default=DEFAULT_SPEC)
    parser.add_argument('--row-offset', type=int, default=0)
    args = parser.parse_args()
    evidence = summarize(args.labels, args.spec, args.row_offset)
    path = session.check_no_links(WORK / (args.spec.stem + '-runtime.json'))
    session.write_json(path, evidence)
    print(json.dumps(dict(output=str(path), totals=evidence['totals'])))


if __name__ == '__main__':
    main()
