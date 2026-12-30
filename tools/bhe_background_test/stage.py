"""Verify HellStage JSON through the normal, muted Hell menu in a managed private game.

python -B tools/bhe_background_test/stage.py --label smoke --slots 1 2 --pac <candidate/05ModBfe.pac>
Select a different repository JSON with --spec. Stock fixtures can specify a script
basename per stage. A zero frame limit waits for the game's own end and allows
multiple stages per launch. No incoming replay or save edits. The optional wave
trial uses only normal gamepad inputs in the managed process and is never rated.
"""
import argparse
from contextlib import nullcontext
import json
import os
import struct
from pathlib import Path
import sys

sys.dont_write_bytecode = True
sys.path.insert(0, str(Path(__file__).resolve().parents[1]))

import bhe_runtime_session as session
from bhe_background_test import MENU_ACTORS
from bhe_background_test.initializer import GAME, ensure_idle, overlays

WORK = session.PROJECT_ROOT / 'target/stage-test'
DEFAULT_SPEC = session.PROJECT_ROOT / 'src/main/resources/stage/overdrive.json'
PREFIX = 'frida-background-stage-'


def require(ok, message):
    if not ok:
        raise ValueError(message)


def number(value, lower=0, upper=2**31 - 1):
    require(type(value) is int and lower <= value <= upper, f'Invalid stage number {value!r}')
    return value


def available_players():
    """Only entries in the original player list and the appended roster can be selected."""
    original = session.PROJECT_ROOT / "src/main/resources/game/bsdx/dat/MekaPilot.dat"
    return tuple(i for i, in struct.iter_unpack("<i", original.read_bytes()[8:])) + MENU_ACTORS


def stage_spec(source):
    """Keep the editor's one-based slot and offsets. Compute absolute deploy coordinates in the observer."""
    slot = number(source['slot'], 1, 156)
    script = source.get('script', f'HellEX{slot:03d}').removesuffix('.bin')
    require(script.startswith('Hell') and not set(script).intersection('/\\:\0')
            and len(script.encode('cp932')) < 60, 'Expected a Hell script basename')
    title = source['title']
    require(isinstance(title, str) and title and '\0' not in title, 'Expected a Hell menu title')
    opening = [dict(mekaId=number(enemy['mekaId']), x=number(enemy['x'], -2**31),
                    y=number(enemy['y'], -2**31)) for enemy in source['opening']]
    require(0 < len(opening) < 64, 'Expected 1..63 opening opponents')
    waves = [dict(remaining=number(wave['remaining']), delay=number(wave['delay']),
                  enemies=[dict(mekaId=number(enemy['mekaId'])) for enemy in wave['enemies']])
             for wave in source.get('waves', [])]
    player = source.get('player')
    require(player is None or (type(player) is int and player in available_players()), 'Unknown playable actor')
    row = number(source.get('row', slot - 1), 0, 255)
    result = dict(slot=slot, row=row, player=player, script=script, title=title, level=number(source['level']),
                  mapId=number(source['mapId']), centerX=number(source['centerX']), centerY=number(source['centerY']),
                  opening=opening, waves=waves)
    if 'bgm' in source:
        result['bgm'] = number(source['bgm'], 0, 124)
    return result


def make_plan(stages, frames=0, quick_exit=None, exit_replay=None, *, wave_trial=False, score_trial=False, strike_trial=None):
    items = [stage_spec(item) for item in stages]
    require(items and len(items) == len({item['slot'] for item in items}), 'Expected distinct Hell slots')
    require(not number(frames, 0, 7200) or len(items) == 1, 'A bounded sample takes one stage only')
    plan = dict(mode='hell_stages', stages=items, frames=frames, mute=True, no_activate=True,
                timeout_ms=120000 + len(items) * 600000)
    if quick_exit is not None:
        require(quick_exit in ('on', 'off'), 'Expected an on/off quick-exit preference')
        plan['quickExit'] = quick_exit
    if exit_replay is not None:
        require(not frames and len(items) == 1 and quick_exit is not None, "A replay check needs one complete stage and --quick-exit")
        plan["replay_slot"] = number(exit_replay, 1, 100)
        plan["timeout_ms"] += 720000
    if strike_trial is not None:
        require(strike_trial in ('ground', 'air') and not wave_trial and not score_trial and quick_exit is None
                and exit_replay is None and 300 <= frames <= 2400 and len(items) == 1
                and items[0]['player'] in (0, 113) and len(items[0]['opening']) >= 2,
                'Use a bounded multi-enemy Hell fight for the shoulder trial')
        plan['strikeTrial'] = strike_trial
    if wave_trial:
        require(wave_trial is True and not frames and quick_exit is None and exit_replay is None
                and all(101 <= i['slot'] <= 156 and i['row'] == i['slot'] + 99 and i['player'] == 122
                        and i['level'] == 101 and len(i['opening']) == 4
                        and (len(i['waves']) == 4 or (
                            i['slot'] == 113 and i['mapId'] == 510 and len(i['waves']) == 1
                            and [e['mekaId'] for e in i['opening']] == [3, 13, 120, 11]
                            and [e['mekaId'] for e in i['waves'][0]['enemies']] == [14]))
                        and all(w['remaining'] == 3 and not w['delay'] and len(w['enemies']) == 1 for w in i['waves'])
                        for i in items), 'A wave trial needs Ren and a four-reserve fight or the PS2 Hell 13 formation')
        plan['waveTrial'] = True
    if score_trial:
        require(score_trial is True and not wave_trial and not frames and quick_exit is None and exit_replay is None
                and len(items) == 1 and items[0]['slot'] == 67 and items[0]['row'] == 166 and items[0]['player'] == 122
                and items[0]['mapId'] == 495 and items[0].get('bgm') == 105 and not items[0]['waves']
                and [e['mekaId'] for e in items[0]['opening']] == [108, 108, 108], 'Expected the three Misakis')
        plan['scoreTrial'] = True
    return plan


def checked_plan(plan):
    expected = make_plan(plan['stages'], plan['frames'], plan.get('quickExit'), plan.get('replay_slot'),
                         wave_trial=plan.get('waveTrial', False), score_trial=plan.get('scoreTrial', False),
                         strike_trial=plan.get('strikeTrial'))
    require(json.dumps(plan, sort_keys=True) == json.dumps(expected, sort_keys=True), 'Unexpected Hell stage plan')
    return expected


def read(path):
    return json.loads(session.check_no_links(path).read_bytes())


def load_plan(path, slots, frames, players=None, row_offset=0, quick_exit=None, exit_replay=None):
    path = session.check_no_links(path)
    require(path.is_relative_to(session.PROJECT_ROOT), 'Use a stage pack in this repository')
    items = read(path)['stages']
    if slots:
        indexed = {item['slot']: item for item in items}
        require(len(indexed) == len(items) and set(slots) <= indexed.keys(), 'Unknown or duplicate stage slot')
        items = [indexed[slot] for slot in slots]
    items = [dict(item, row=number(row_offset) + item['slot'] - 1) for item in items]
    if players:
        require(len(players) == len(items), 'Provide exactly one player per stage')
        items = [dict(item, player=player) for item, player in zip(items, players)]
    return make_plan(items, frames, quick_exit, exit_replay)


def report(case):
    state = read(case / 'state.json')
    plan = checked_plan(read(case / 'background-plan.json'))
    results, exceptions, samples, contacts = [], [], [], []
    with session.check_no_links(case / 'events.jsonl').open(encoding='utf-8') as stream:
        for line in stream:
            event = json.loads(line).get('message', {}).get('payload', {})
            if event.get('type') == 'background_stage_result':
                results.append(event['result'])
            if event.get('type') == 'strike_hell':
                samples.append(event)
            if event.get('type') == 'strike_contact':
                contacts.append(event)
            if event.get('type') == 'exception':
                exceptions.append(event.get('exceptionType', event.get('kind')))
    status = state.get('background') or {}
    slots = [item['slot'] for item in plan['stages']]
    finished = [item['slot'] for item in results]
    sources = state.get('source_files_check') or {}
    cleanup = state.get('input_copy_cleanup') or {}
    safe = (state.get('status') == 'exited' and state.get('exit_code') == 0
            and state.get('background_complete') is True and not state.get('failure')
            and state.get('external_write_count') == 0 and not state.get('guard_violations')
            and state.get('owned_process_exit_confirmed') and state.get('guard_cleanup_complete')
            and state.get('original_save_check', {}).get('unchanged')
            and state.get('original_base_check', {}).get('unchanged') and bool(sources) and all(sources.values())
            and not cleanup.get('errors') and not cleanup.get('retained_changed_or_unique')
            and session.game_copies_reclaimed(case, state)
            and status.get('foregroundSamples', 0) > 0 and status.get('ownForegroundSamples') == 0
            and status.get('plays', 0) > 0 and status['plays'] == status.get('mutedPlays')
            and 'access-violation' not in exceptions)
    complete = bool(safe and slots == finished and status.get('stageCount') == len(slots))
    if plan.get('waveTrial'):
        complete = complete and all(
            (r.get('waveTrial') or {}).get('attempts', 0) > 0 and r['waveTrial']['activations']
            and r['nightmareWaves']['peakActive'] == 4 and not r['nightmareWaves']['violations']
            and (r['slot'] != 113 or len(r['reserves']) != 1 or
                 [i['meka'] for i in r['nightmareWaves']['refills']] == [14])
            for r in results)
    if plan.get('scoreTrial'):
        complete = complete and len(results) == 1 and results[0]['waveTrial']['attempts'] > 0 and bool(
            results[0]['waveTrial']['activations'])
        music = (results[0].get('score') or {}).get('playing', []) if results else []
        print(json.dumps(dict(observedCues=[item['cue'] for item in music],
                              allPhaseStreams=[(item['live'], item['cue']) for item in music]
                              == [(3, 105), (2, 113), (1, 114)])))
    if 'quickExit' in plan:
        check = status.get('quickExit', {})
        wanted = plan['quickExit'] == 'on'
        complete = complete and check.get('active') is wanted and check.get('saved') is wanted
    if "replay_slot" in plan:
        from hashlib import sha256
        from bhe_replay_input_fixture import parse_hell_replay, replay_exit_setting
        saved = session.check_no_links(case / "docs" / session.SAVE_SUFFIX / ("HellReplay%03d.dat" % plan["replay_slot"]))
        require(saved.stat().st_size <= 8 * 1024 * 1024, "Unexpected replay length")
        raw = saved.read_bytes()
        recording = parse_hell_replay(raw)
        seed = recording.blocks[1].decoded
        cross = status.get("exitReplay", {})
        complete = (complete and replay_exit_setting(seed) is wanted and len(results) == 1
                    and struct.unpack_from("<I", seed, 4)[0] == results[0]["playerMeka"]
                    and struct.unpack_from("<I", seed, 2664)[0] == results[0]["row"]
                    and list(struct.unpack_from("<14i", seed, 1260)) == results[0]["equipment"]
                    and cross.get("sha256") == sha256(raw).hexdigest() and cross.get("recorded") is wanted
                    and cross.get("active") is (not wanted) and cross.get("saved") is (not wanted)
                    and cross.get("exit") == results[0]["playerExitCounter"] and cross.get("loaded") is True)
    strikes = None
    if plan.get('strikeTrial'):
        from bhe_background_test.reports.strike_hell import check
        strikes = check(plan['stages'][0]['player'], plan['strikeTrial'], samples, contacts)
        print(json.dumps(strikes))
        complete = complete and strikes['passed']
    active = complete and all(item['allOpeningCpuActive'] and item['enemyStarts'] > 0 for item in results)
    out = dict(case=case.name, complete=complete, active=active, requested=slots, finished=finished,
               exceptions=exceptions, results=results, game=state['game_files']['BaldrSky.exe'],
               patch=state['game_files']['05ModBfe.pac'])
    for key in ('status', 'failure', 'exit_code', 'background', 'background_error', 'external_write_count',
                'owned_process_exit_confirmed', 'guard_cleanup_complete', 'original_base_check',
                'original_save_check', 'input_copy_cleanup', 'source_files_check'):
        out[key] = state.get(key)
    if strikes is not None:
        out['strikeTrial'] = strikes
    session.write_json(WORK / (case.name + '.json'), out)
    print(json.dumps({key: out[key] for key in ('case', 'complete', 'active', 'finished', 'background_error')}))
    return 0 if active else 2 if complete else 1


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--label', required=True, help='A fresh managed case suffix')
    parser.add_argument('--repeat', type=int, default=1, help='Repeat in fresh cases named LABEL-1, LABEL-2, ...')
    parser.add_argument('--spec', type=Path, default=DEFAULT_SPEC)
    parser.add_argument('--seed', type=Path, help='Optional private Save input under target, e.g. a migrated Config.dat folder')
    parser.add_argument('--exe', type=Path, help='Matching roster build inside target, used only in the isolated copy')
    parser.add_argument('--pac', type=Path, help='A repository candidate named 05ModBfe.pac')
    parser.add_argument('--slots', type=int, nargs='+', help='One-based menu slots in the order to play')
    parser.add_argument('--row-offset', type=int, default=0, help='Number of original Hell entries before slot 1')
    parser.add_argument('--players', type=int, nargs='+', choices=available_players(),
                        help='One actor per selected slot, chosen through the Hell equipment menu')
    parser.add_argument('--frames', type=int, default=0, help='Stop after this many observed frames in a single stage')
    parser.add_argument('--quick-exit', choices=('on', 'off'),
                        help='Operate quick exit in the private Plug-In menu, leaving the real save alone')
    parser.add_argument('--exit-replay', type=int, help='Save this one battle to an empty private slot and replay with the opposite preference')
    parser.add_argument('--score-trial', action='store_true', help='Test stage 167 music changes with ordinary Ren inputs')
    parser.add_argument('--strike-trial', choices=('ground', 'air'), help='Verify real shoulder hits and an ordinary follow-up')
    parser.add_argument('--wave-trial', action='store_true', help='Use Ren inputs to check PS2 Hell 13 or the four-reserve fights')
    parser.add_argument('--report', action='store_true', help='Read an existing case without launching')
    args = parser.parse_args()
    temporary = session.check_no_links(WORK / 'tmp')
    temporary.mkdir(parents=True, exist_ok=True)
    os.environ.update(TEMP=str(temporary), TMP=str(temporary), TMPDIR=str(temporary), PYTHONDONTWRITEBYTECODE='1')
    labels = [args.label] if args.repeat == 1 else [f"{args.label}-{i+1}" for i in range(number(args.repeat, 2, 20))]
    cases = [session.case_path(session.RUNTIME_ROOT, PREFIX + label) for label in labels]
    if args.report:
        return max(report(case) for case in cases)
    require(not any(case.exists() for case in cases), 'A case cannot be reused')
    plan = load_plan(args.spec, args.slots, args.frames, args.players, args.row_offset, args.quick_exit, args.exit_replay)
    if args.strike_trial:
        plan = checked_plan(dict(plan, strikeTrial=args.strike_trial))
    if args.wave_trial:
        plan = checked_plan(dict(plan, waveTrial=True))
    if args.score_trial:
        plan = checked_plan(dict(plan, scoreTrial=True))
    exe = session.check_no_links(args.exe or GAME / 'BaldrSky.exe')
    require(exe.name == 'BaldrSky.exe' and exe.is_relative_to(session.PROJECT_ROOT / 'target'),
            'Expected the installed or staged BaldrSky.exe under target')
    pacs = overlays(args.pac)
    from bhe_background_test.controller import script_for_case
    if args.exit_replay is None:
        script_for_case(exe, None, plan)
    else:
        from bhe_runtime_observer import PAGED_NEKO_EXE_SHA256, CAMERA_EXES, NX1_EXE_SHA256
        require(session.file_record(exe)["sha256"] in (PAGED_NEKO_EXE_SHA256, *CAMERA_EXES, NX1_EXE_SHA256),
                "Expected replay settings support")
    ensure_idle()
    seed = session.check_no_links(args.seed) if args.seed else None
    if seed is not None:
        require(seed.is_relative_to(session.PROJECT_ROOT / 'target') and (seed / 'Config.dat').is_file(),
                'Expected a separate configuration under target')
    if args.exit_replay is not None:
        original = seed or Path.home() / "Documents" / session.SAVE_SUFFIX
        require(not (original / ("HellReplay%03d.dat" % args.exit_replay)).exists(), "Choose an empty replay slot")
    completed = []
    with session.artifact_use_leases([GAME, exe, *pacs]), (session.PrivateGameBatch() if args.repeat > 1 else nullcontext()) as batch:
        for case in cases:
            ensure_idle()
            session.prepare_case(base_dir=GAME, exe_path=exe, pac_paths=pacs, case_name=case.name,
                                 save_dir=Path.home() / 'Documents' / session.SAVE_SUFFIX, save_seed_dir=seed,
                                 game_batch=batch)
            session.write_json(case / 'background-plan.json', plan)
            ensure_idle()
            result = session.launch_case(case, timeout=plan['timeout_ms'] / 1000 + 30, observe_gameplay=True,
                                         background_plan=plan, game_batch=batch)
            ensure_idle()
            completed.append(case)
            if result:
                break
    return max(report(case) for case in completed)


if __name__ == '__main__':
    from bhe_background_test.host.responsiveness import limited_io
    with limited_io():
        raise SystemExit(session.run_cli(main))
