"""Verify camera presets and air tracking using the real, isolated Plug-In screen."""
import argparse
import json
from pathlib import Path
import sys

sys.dont_write_bytecode = True
sys.path.insert(0, str(Path(__file__).resolve().parents[1]))

import bhe_runtime_session as session
from bhe_background_test.host.battles import play_series
from bhe_background_test.host.responsiveness import limited_io
from bhe_background_test.initializer import GAME
from bhe_background_test.plans.camera import MASKS, make_plan
from bhe_background_test.reports.combat_camera import report
from bhe_background_test.stage import read, require


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--label', required=True)
    parser.add_argument('--seed', type=Path)
    parser.add_argument('--exe', type=Path, default=GAME / 'BaldrSky.exe')
    parser.add_argument('--pac', type=Path)
    parser.add_argument('--spec', type=Path, default=Path('src/main/resources/stage/nightmare.json'))
    parser.add_argument('--slot', type=int, default=1)
    parser.add_argument('--air-slot', type=int, default=88)
    parser.add_argument('--player', type=int, default=0)
    parser.add_argument('--survival-player', type=int, default=126)
    parser.add_argument('--frames', type=int, default=180)
    parser.add_argument('--air-frames', type=int, default=1400)
    parser.add_argument('--modes', nargs='+', choices=[*MASKS, 'survival'], required=True)
    parser.add_argument('--report', action='store_true')
    args = parser.parse_args()
    require(len(args.modes) == len(set(args.modes)), 'Use a distinct mode in each process')
    cases = [session.case_path(session.RUNTIME_ROOT, 'frida-background-camera-' + args.label + '-' + mode)
             for mode in args.modes]
    if not args.report:
        plans = [make_plan(args.spec, args.air_slot if mode == 'air' else args.slot,
                           args.survival_player if mode == 'survival' else args.player,
                           args.air_frames if mode == 'air' else args.frames, mode) for mode in args.modes]
        play_series(args.exe, args.pac, args.seed, cases, plans)
    previous = None
    for case, mode in zip(cases, args.modes, strict=True):
        result = report(case)
        require(result['mode'] == mode, 'Unexpected test order')
        if previous:
            prior, old = previous
            source = prior / 'docs' / session.SAVE_SUFFIX / 'Config.dat'
            seed = read(case / 'manifest.json')['save_seed_files']['Config.dat']
            require(session.file_record(source) == seed and old['mask'] == result['before'], 'Wrong save used on restart')
        print(json.dumps(result, ensure_ascii=False))
        previous = case, result
    return 0


if __name__ == '__main__':
    with limited_io():
        raise SystemExit(session.run_cli(main))
