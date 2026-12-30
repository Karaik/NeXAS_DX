"""Exercise the private 256-slot fixture through menu, save, replay and normal controls."""
from collections import defaultdict
import argparse
import hashlib
from pathlib import Path
import shutil
import struct
import sys

sys.dont_write_bytecode = True
sys.path.insert(0, str(Path(__file__).resolve().parents[1]))

import bhe_runtime_session as session
from bhe_background_test.controller import make_batch_plan, make_templates_plan, validate_template
from bhe_background_test.host.responsiveness import limited_io
from bhe_background_test.host.training import check_session, play
from bhe_background_test.initializer import SAVE, GAME, ensure_idle, overlays, encode_round, require, read
from bhe_background_test.plans.preview import make_preview_plan
from bhe_background_test.plans.preview_series import make_series_plan
from bhe_background_test.plans.training import LIMIT_GEAR
from bhe_background_test.preview_batch import validate_case
from bhe_background_test.reports.initializer import journal
from bhe_background_test.weapon_limit import verify_fixture
from bhe_replay_input_fixture import parse_replay

ACTORS = (113, 0)
TARGETS = list(LIMIT_GEAR[9:12])


def trial_plans(seed):
    menu = make_series_plan([make_preview_plan(actor, TARGETS, 85, check_columns=True) for actor in ACTORS])
    forms = make_templates_plan(seed, [dict(actor=actor, equipment=list(LIMIT_GEAR), replay=98+i,
                                             capacity_probe=True) for i, actor in enumerate(ACTORS)])
    return menu, forms


def inputs(templates, forms):
    for form in forms["templates"]:
        p = templates / SAVE / f"Replay{form['replay_slot']:03}.dat"
        validate_template(p, form)
        source = p.read_bytes()
        block = parse_replay(source).blocks[1].decoded
        actor = form["player_meka"]
        for i, button in enumerate("ABC"):
            at = 1316 + 96*(9+i)
            weapon, level = struct.unpack_from("<ii", block, at)
            require((weapon, level) == (TARGETS[i], 2 if actor == 0 else 0), "Boundary snapshot mismatch")
            yield actor, weapon, encode_round(source, [[6, 24, ["right"]], [30, 34, [button]]], frames=360)


def prepare(directory, templates, forms):
    source = templates / SAVE
    session.tree_manifest(source)
    shutil.copytree(source, directory, ignore=lambda root, names: [
        name for name in names if name.lower().startswith(("replay", "hellreplay"))])
    paths = []
    for i, (_, _, data) in enumerate(inputs(templates, forms), 1):
        p = directory / f"Replay{i:03}.dat"
        with p.open("xb") as file:
            file.write(data)
        paths.append(p)
    return make_batch_plan(paths, collect_all=True)


def report(cases):
    preview, templates, battle = cases
    first, second, last = map(check_session, cases)
    require(first["game_files"] == second["game_files"] == last["game_files"], "Mixed capacity fixtures")
    menu, forms = trial_plans(templates / "unused")
    require(menu == read(preview / "background-plan.json") and forms == read(templates / "background-plan.json"),
            "Changed capacity menu or template plan")
    passed, lingering = validate_case(preview, first, menu)
    require(passed == 6 and not lingering and first["preview_menu_exited"], "Missing capacity preview")
    for item in first["menu_previews"]:
        ids = item["grid"]["inventory"]
        require(ids[-4:] == [253, 254, 255, -1] and (item["meka"] != 113 or ids == [*range(256), -1]),
                "Missing last weapon or empty menu entry")
    recordings = list(inputs(templates, forms))
    plan = make_batch_plan([battle / SAVE / f"Replay{i:03}.dat" for i in range(1, 7)], collect_all=True)
    require(plan == last["background_plan"], "Modified capacity playback")
    events = defaultdict(list)
    for event in journal(battle):
        if event.get("roundId"):
            events[event["roundId"]].append(event)
    result = []
    for (actor, weapon, payload), job, completed in zip(recordings, plan["rounds"],
                                                       last["background_rounds"], strict=True):
        observer = completed["observer"]
        require(job["replay_sha256"] == observer["replaySha256"] == hashlib.sha256(payload).hexdigest()
                and job["player_meka"] == actor and observer["valid"] and completed["naturallyClosed"]
                and completed["lifecycleExited"], "Unconfirmed boundary replay")
        own = [e for e in events[job["round_id"]] if e.get("actor") == observer["epoch"]["player"]]
        for kind, field in (("gameplay_start", "weapon"), ("combat_use", "active"),
                            ("gameplay_release_or_cancel", "active")):
            require([e[field] for e in own if e["type"] == kind] == [weapon], f"Missing {actor}/{weapon}/{kind}")
        result.append((actor, weapon))
    return dict(previews=passed, equippedAndPlayed=result, exe=last["game_files"]["BaldrSky.exe"]["sha256"],
                fixture=last["game_files"]["05ModBfe.pac"]["sha256"])


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--label", required=True)
    parser.add_argument("--seed", type=Path)
    parser.add_argument("--exe", type=Path)
    parser.add_argument("--pac", type=Path)
    parser.add_argument("--report", action="store_true")
    args = parser.parse_args()
    cases = [session.case_path(session.RUNTIME_ROOT, f"frida-background-{args.label}-{name}")
             for name in ("series", "templates", "battle")]
    if not args.report:
        require(args.seed and args.exe and args.pac, "Supply the candidate EXE, fixture and private CPU 0 seed")
        ensure_idle()
        exe, seed = map(session.check_no_links, (args.exe, args.seed))
        root = session.PROJECT_ROOT / "target"
        require(exe.is_relative_to(root) and seed.is_relative_to(root) and not any(p.exists() for p in cases)
                and exe.name == "BaldrSky.exe" and (seed / "Config.dat").is_file(), "Invalid private trial paths")
        pacs = overlays(args.pac)
        verify_fixture(pacs[-1])
        menus, forms = trial_plans(seed)
        preview, templates, battle = cases
        with session.artifact_use_leases([GAME, exe, seed, *pacs]), session.PrivateGameBatch() as batch:
            session.prepare_case(base_dir=GAME, exe_path=exe, pac_paths=pacs, case_name=preview.name,
                                 save_dir=Path.home() / "Documents" / session.SAVE_SUFFIX,
                                 save_seed_dir=seed, game_batch=batch)
            session.write_json(preview / "background-plan.json", menus)
            ensure_idle()
            rc = session.launch_case(preview, timeout=menus["timeout_ms"]/1000+30, observe_gameplay=True,
                                     background_plan=menus, game_batch=batch)
            require(not rc, "Capacity menu did not finish")
            play(templates, exe, pacs, seed, forms, batch)
            fixture = session.check_no_links(templates / "inputs-256")
            play(battle, exe, pacs, fixture, prepare(fixture, templates, forms), batch)
    print(report(cases))
    return 0


if __name__ == "__main__":
    with limited_io():
        raise SystemExit(session.run_cli(main))
