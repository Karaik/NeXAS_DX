"""Run Sou's grouped menu weapons against a stopped target in isolated DX training."""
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
from bhe_background_test.plans.sou_fei import prepare_rounds, requests, sword_trials, trials
from bhe_background_test.reports.sou_fei import report


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--label", required=True)
    parser.add_argument("--seed", type=Path)
    parser.add_argument("--exe", type=Path, default=GAME / "BaldrSky.exe")
    parser.add_argument("--pac", type=Path, default=GAME / "05ModBfe.pac")
    parser.add_argument("--templates-label", help="Reuse complete native recordings from the same package")
    parser.add_argument("--sword-from", help="Add only the charge and distance comparison to an existing full run")
    parser.add_argument("--plan", action="store_true")
    parser.add_argument("--report", action="store_true")
    args = parser.parse_args()
    require(not (args.sword_from and args.templates_label), "Choose a single template source")
    specs = sword_trials() if args.sword_from else trials()
    if args.plan:
        print(json.dumps(dict(templates=requests(), rounds=specs)))
        return 0
    base = session.PROJECT_ROOT / "target"
    template_label = args.templates_label or args.sword_from or args.label
    templates = session.case_path(session.RUNTIME_ROOT, f"frida-background-{template_label}-templates")
    primary = session.case_path(session.RUNTIME_ROOT, f"frida-background-{args.sword_from or args.label}-battle")
    battle = session.case_path(session.RUNTIME_ROOT, f"frida-background-{args.label}-battle")
    if not args.report:
        require(args.seed, "Choose an independent seed")
        ensure_idle()
        exe, seed = map(session.check_no_links, (args.exe, args.seed))
        require(exe.is_relative_to(base) and seed.is_relative_to(base) and exe.name == "BaldrSky.exe"
                and (seed / "Config.dat").is_file() and not battle.exists(), "Use a fresh private case and managed inputs")
        pacs = overlays(args.pac)
        if args.templates_label or args.sword_from:
            saved = check_session(templates)["game_files"]
            require(all(saved[file.name] == session.file_record(file) for file in [exe, *pacs]),
                    "Template build changed")
        else:
            require(not templates.exists(), "Templates already exist")
        with session.artifact_use_leases([GAME, exe, seed, *pacs]), session.PrivateGameBatch() as batch:
            if not (args.templates_label or args.sword_from):
                play(templates, exe, pacs, seed, make_templates_plan(seed, requests()), batch)
            fixture = session.check_no_links(templates / ("inputs-" + battle.name))
            play(battle, exe, pacs, fixture, prepare_rounds(fixture, templates, specs), batch)
    summary = report(templates, primary, battle if args.sword_from else None)
    if not args.report:
        session.write_json(battle / "sou-fei.json", summary)
    print(json.dumps({k: v for k, v in summary.items() if k not in ("rounds", "swordRounds")}))
    return 0 if summary["passed"] else 2


if __name__ == "__main__":
    with limited_io():
        raise SystemExit(session.run_cli(main))
