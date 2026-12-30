"""Run real Kou/Sou true-strike UI equipment, armor and counter checks in one private batch."""
import argparse
import json
from pathlib import Path
import sys

sys.dont_write_bytecode = True
sys.path.insert(0, str(Path(__file__).resolve().parents[1]))

import bhe_runtime_session as session
from bhe_background_test.controller import make_templates_plan
from bhe_background_test.host.responsiveness import limited_io
from bhe_background_test.host.training import check_session, play
from bhe_background_test.initializer import GAME, ensure_idle, overlays, require
from bhe_background_test.plans.true_strikes import air_requests, air_trials, prepare, requests, trials
from bhe_background_test.reports.true_strikes import report


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--label", required=True)
    parser.add_argument("--seed", type=Path)
    parser.add_argument("--exe", type=Path, default=GAME / "BaldrSky.exe")
    parser.add_argument("--pac", type=Path, default=GAME / "05ModBfe.pac")
    parser.add_argument("--templates-label", help="Reuse real templates from this exact package")
    parser.add_argument("--air", action="store_true", help="Lift, counter and try a real mid-air straight")
    parser.add_argument("--report", action="store_true")
    parser.add_argument("--plan", action="store_true")
    args = parser.parse_args()
    forms = air_requests() if args.air else requests()
    if args.plan:
        print(json.dumps(dict(templates=forms, rounds=air_trials() if args.air else trials())))
        return 0
    base = session.PROJECT_ROOT / "target"
    templates = session.case_path(session.RUNTIME_ROOT, f"frida-background-{args.templates_label or args.label}-templates")
    battle = session.case_path(session.RUNTIME_ROOT, f"frida-background-{args.label}-battle")
    if not args.report:
        require(args.seed, "Choose an independent seed")
        ensure_idle()
        exe, seed = map(session.check_no_links, (args.exe, args.seed))
        require(exe.is_relative_to(base) and seed.is_relative_to(base) and exe.name == "BaldrSky.exe"
                and (seed / "Config.dat").is_file() and not battle.exists(), "Use a fresh private case and managed inputs")
        pacs = overlays(args.pac)
        if args.templates_label:
            saved = check_session(templates)["game_files"]
            require(all(saved[file.name] == session.file_record(file) for file in [exe, *pacs]),
                    "Template build changed")
        else:
            require(not templates.exists(), "Templates already exist")
        with session.artifact_use_leases([GAME, exe, seed, *pacs]), session.PrivateGameBatch() as batch:
            if not args.templates_label:
                play(templates, exe, pacs, seed, make_templates_plan(seed, forms), batch)
            fixture = session.check_no_links(templates / ("inputs-" + battle.name))
            play(battle, exe, pacs, fixture, prepare(fixture, templates, seed, args.air), batch)
    summary = report(templates, battle, args.air)
    if not args.report:
        session.write_json(battle / "true-strikes.json", summary)
    print(json.dumps({k: v for k, v in summary.items() if k != "rounds"}))
    return 0 if summary["passed"] else 2


if __name__ == "__main__":
    with limited_io():
        raise SystemExit(session.run_cli(main))
