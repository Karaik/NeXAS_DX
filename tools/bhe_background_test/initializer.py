"""Managed BHE initializer trials. The installed game and original Save remain read-only."""
import argparse
import json
import os
from pathlib import Path
import shutil
import struct
import sys
import zlib

TOOLS = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(TOOLS))
from bhe_background_test import INITIALIZER_ARMS, INITIALIZER_VOICES
from bhe_background_test.controller import make_batch_plan, make_templates_plan, validate_template
from bhe_background_test.preview import make_preview_plan
from bhe_replay_input_fixture import HEADER, compile_inputs, parse_replay
from bhe_runtime_observer import profile_for_exe
import bhe_runtime_session as session


WORK = session.PROJECT_ROOT / 'target/bhe-init-runtime'
GAME = session.PROJECT_ROOT / 'target/bhe-user-playable/game'
SAVE = Path('docs/GIGA/BALDRSKY_DIVEX/Save')
PREFIX = 'frida-background-init-'
ACTORS = (*INITIALIZER_VOICES, 103, 10, 77, 76, 65, 56, 33, 39, 53, 35)
SLOTS = {actor: slot for slot, actor in enumerate(ACTORS, 41)}


def require(ok, message):
    if not ok:
        raise ValueError(message)


def read(path):
    return json.loads(session.check_no_links(path).read_bytes())


def case(label):
    return session.case_path(session.RUNTIME_ROOT, PREFIX + label)


def requests(actors):
    require(actors and len(set(actors)) == len(actors) and set(actors) <= SLOTS.keys(),
            'Expected distinct supported initializer actors')
    return [dict(actor=a, replay=SLOTS[a],
                 equipment=[-1] * 9 + [0, 1, 2, -1, INITIALIZER_ARMS[a]])
            for a in actors]


def schedule(weapon, reset, trigger, repeat):
    if weapon == -1:
        ranges = [(30, 34, 'BC')]
    else:
        key = 'ABC'[weapon]
        ranges = [(6, 24, ['right']), (30, 34, [key]), (repeat, repeat + 3, [key])]
        if reset:
            ranges.append((trigger, trigger + 3, 'BC'))
    return [[start, end, list(keys)] for start, end, keys in ranges]


def scenarios(actors, solo=False):
    rows = []
    for actor in actors:
        for arm, trigger, repeat in ((-1, 30, 0), (0, 45, 70), (1, 50, 75), (2, 51, 76)):
            if arm != -1 and (solo or actor not in INITIALIZER_VOICES):
                continue
            for reset in ((True,) if arm == -1 else (True, False)):
                rows.append(dict(actor=actor, weapon=arm, reset=reset, slot=len(rows) + 1,
                                 inputs=schedule(arm, reset, trigger, repeat)))
    return rows


def encode_round(template, intervals):
    """Regenerate only the ordinary-button block, preserving both original native blocks."""
    original = parse_replay(template)
    # Leave enough idle time for lingering projectiles and the opponent's recovery.
    raw, _ = compile_inputs(dict(frames=600, tail_frames=30, ranges=[
        dict(start=start, end=end, held=list(keys)) for start, end, keys in intervals]))
    packed = zlib.compress(raw)
    output = HEADER + original.blocks[0].encoded + original.blocks[1].encoded
    output += struct.pack('<II', len(raw), len(packed)) + packed
    replay = parse_replay(output)
    require(original.blocks[:2] == replay.blocks[:2] and replay.blocks[2].decoded == raw,
            'Replay seed or ordinary input changed during encoding')
    return output


def batch_fixture(label, source, actors, solo=False):
    templates = read(source / 'background-plan.json')['templates']
    available = {item['player_meka']: item for item in templates}
    rows = scenarios(actors, solo)
    require(len(rows) >= 2, 'The managed batch requires at least two rounds')
    require(set(actors) <= available.keys(), 'Missing game-written initializer template')
    saved = source / SAVE
    session.tree_manifest(saved)
    folder = session.check_no_links(WORK / label / 'Save')
    require(folder.parent.parent == WORK, 'Fixture outside initializer directory')
    # Existing recordings are omitted only from this fresh private seed.
    shutil.copytree(saved, folder, ignore=lambda root, names: [
        name for name in names if name.lower().startswith(('replay', 'hellreplay'))])
    paths = []
    for row in rows:
        wanted = available[row['actor']]
        template = saved / ('Replay%03d.dat' % wanted['replay_slot'])
        facts = validate_template(template, wanted)
        require(facts['equipment_ids'] == requests([row['actor']])[0]['equipment'] and facts['enemy_cpu'] == 0,
                'UI template mismatch or active opponent')
        path = folder / ('Replay%03d.dat' % row['slot'])
        with path.open('xb') as stream:
            stream.write(encode_round(template.read_bytes(), row['inputs']))
        paths.append(path)
    session.write_json(folder.parent / 'index.json', rows)
    return make_batch_plan(paths, collect_all=True, compact_rounds=list(range(1, len(paths) + 1))), folder


def overlays(package, alternate):
    game = session.check_no_links(GAME)
    names = ['Config.pac', '01ModBhe.pac', '02ModBhe.pac', '03ModBfe.pac']
    files = [game / name for name in names]
    # 04 travels with the alternate 05 when switching the installed voice bank.
    banks = [folder for folder in (game, game.parent) if (folder / '04ModBfe.pac').is_file()]
    require(len(banks) == 1, 'Expected exactly one installed alternate voice bank')
    voice_root, = banks
    if alternate:
        files.append(voice_root / '04ModBfe.pac')
    selected = game if (voice_root == game) == alternate else game.parent
    patch = session.check_no_links(package or selected / '05ModBfe.pac')
    require(patch.name == '05ModBfe.pac' and patch.is_relative_to(session.PROJECT_ROOT),
            'Expected the named cumulative package in this repository')
    if package:
        require((patch.parent.name == 'alternate') == alternate, 'Select the matching main or alternate 05')
    files.append(patch)
    return files


def ensure_idle():
    require(os.name == 'nt', 'This runner requires the managed Windows game installation')
    import frida
    for process in frida.get_local_device().enumerate_processes(scope='minimal'):
        if process.name.casefold() == 'baldrsky.exe':
            raise RuntimeError('A BaldrSky game is already running. No game was started.')


def launch(args):
    actors = args.actors
    output = case(args.label)
    require(not output.exists(), 'A case cannot be reused')
    ensure_idle()
    exe = session.check_no_links(GAME / 'BaldrSky.exe')
    pacs = overlays(args.pac, args.alternate)
    profile_for_exe(exe, observe_combat=args.mode != 'preview')
    original = session.check_no_links(args.original_save)
    if args.mode == 'templates':
        plan = make_templates_plan(WORK / 'empty' / 'Save', requests(actors))
        require(all(not (original / ('Replay%03d.dat' % x['replay_slot'])).exists()
                    for x in plan['templates']), 'Occupied template slot in Save')
        seed = None
    else:
        require(args.source, 'Specify an exited initializer template case with --source')
        origin = case(args.source)
        state = read(origin / 'state.json')
        require(state['status'] == 'exited' and state['background_complete']
                and state['guard_cleanup_complete'] and state['owned_process_exit_confirmed'],
                'Source case not completed')
        if args.mode == 'preview':
            require(len(actors) == 1, 'One actor per menu session')
            actor, = actors
            plan = make_preview_plan(actor, [INITIALIZER_ARMS[actor]], 330)
            seed = origin / SAVE
        else:
            plan, seed = batch_fixture(args.label, origin, actors, args.solo)
    current = session.prepare_case(base_dir=GAME, exe_path=exe, pac_paths=pacs, save_dir=original,
                                   case_name=output.name, save_seed_dir=seed)
    session.write_json(current / 'background-plan.json', plan)
    result = session.launch_case(current, timeout=plan['timeout_ms'] / 1000 + 30,
                                 observe_gameplay=True, observe_combat=args.mode != 'preview',
                                 background_plan=plan)
    require(result == 0, 'Managed launch failed, see the case state and events')


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('mode', choices=('plan', 'templates', 'preview', 'batch', 'report'))
    parser.add_argument('--label', default='plan')
    parser.add_argument('--actors', type=int, nargs='+', choices=ACTORS, default=ACTORS)
    parser.add_argument('--pac', type=Path)
    parser.add_argument('--alternate', action='store_true')
    parser.add_argument('--solo', action='store_true', help='Only run the isolated B+C activation per actor')
    parser.add_argument('--source')
    parser.add_argument('--original-save', type=Path, default=Path.home() / 'Documents' / session.SAVE_SUFFIX)
    args = parser.parse_args()
    session.check_no_links(WORK).mkdir(exist_ok=True, parents=True)
    os.environ.update(TEMP=str(WORK), TMP=str(WORK), TMPDIR=str(WORK), PYTHONDONTWRITEBYTECODE='1')
    case(args.label)
    templates = requests(args.actors)
    require(not args.solo or args.mode in ('plan', 'batch'), '--solo is for plan or batch only')
    if args.mode == 'plan':
        session.write_json(WORK / 'plan.json', dict(templates=templates, training=scenarios(args.actors, args.solo)))
        return 0
    require(args.label != 'plan', 'Use a fresh --label for an actual case')
    if args.mode != 'report':
        launch(args)
    from bhe_background_test.initializer_report import report
    return report(case(args.label), WORK)


if __name__ == '__main__':
    raise SystemExit(session.run_cli(main))
