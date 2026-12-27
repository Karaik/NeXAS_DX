"""Check representative PS2 weapons against a stopped target using game-written practice templates."""
import argparse
import json
from pathlib import Path
import shutil
import sys

sys.dont_write_bytecode = True
TOOLS = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(TOOLS))
sys.path.insert(0, str(TOOLS / "bfe_delivery"))

import bhe_runtime_session as session
from bhe_background_test.controller import make_templates_plan, make_batch_plan, validate_template
from bhe_background_test.initializer import GAME, SAVE, ensure_idle, overlays, encode_round, require, read
from runtime_report import combat


# Two close-range actions and a third specialist action in the same three
# normal-dash slots. The fan, hammers and scalpel share slot 24, not a label.
LOADOUTS = {123: (18, 24, 34), 124: (19, 24, 54), 125: (20, 24, 60), 126: (20, 24, 19)}


def requests():
    return [dict(actor=actor, replay=i, equipment=[-1] * 9 + list(ids) + [-1, -1])
            for i, (actor, ids) in enumerate(LOADOUTS.items(), 1)]


def scripts(templates):
    return [dict(actor=t["actor"], weapon=weapon, template=t["replay"],
                 inputs=[[6, 24, ["right"]], [30, 34, [button]]])
            for t in templates for button, weapon in zip("ABC", t["equipment"][9:12], strict=True)]


def training_inputs(directory, source, plan):
    saved = source / SAVE
    session.tree_manifest(saved)
    shutil.copytree(saved, directory, ignore=lambda root, names: [
        name for name in names if name.lower().startswith(("replay", "hellreplay"))])
    origins = {}
    for job in plan["templates"]:
        path = saved / ("Replay%03d.dat" % job["replay_slot"])
        facts = validate_template(path, job)
        require(facts["enemy_cpu"] == 0, "Training opponent must be stopped")
        origins[job["replay_slot"]] = path.read_bytes()
    paths = []
    for i, job in enumerate(scripts(requests()), 1):
        output = directory / ("Replay%03d.dat" % i)
        with output.open("xb") as file:
            file.write(encode_round(origins[job["template"]], job["inputs"]))
        paths.append(output)
    return make_batch_plan(paths, collect_all=True, compact_rounds=list(range(1, len(paths) + 1)))


def play(case, exe, pacs, seed, plan, batch):
    ensure_idle()
    session.prepare_case(base_dir=GAME, exe_path=exe, pac_paths=pacs, case_name=case.name,
                         save_dir=Path.home() / "Documents" / session.SAVE_SUFFIX,
                         save_seed_dir=seed, game_batch=batch)
    session.write_json(case / "background-plan.json", plan)
    ensure_idle()
    result = session.launch_case(case, timeout=plan["timeout_ms"] / 1000 + 30, observe_gameplay=True,
                                 observe_combat=True, background_plan=plan, game_batch=batch)
    ensure_idle()
    require(result == 0, "Managed session failed: " + case.name)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--label", required=True, help="New managed case prefix")
    parser.add_argument("--seed", type=Path, required=True, help="Private Save under target with stopped opponent")
    parser.add_argument("--exe", type=Path, default=GAME / "BaldrSky.exe")
    parser.add_argument("--pac", type=Path, default=GAME / "05ModBfe.pac")
    parser.add_argument("--report", action="store_true")
    args = parser.parse_args()
    base = session.PROJECT_ROOT / "target"
    templates, battle = [session.case_path(session.RUNTIME_ROOT, f"frida-background-{args.label}-{name}")
                         for name in ("templates", "battle")]
    if not args.report:
        exe, seed = map(session.check_no_links, (args.exe, args.seed))
        require(exe.is_relative_to(base) and seed.is_relative_to(base) and exe.name == "BaldrSky.exe"
                and (seed / "Config.dat").is_file(), "Expected an isolated Save and managed game")
        require(not templates.exists() and not battle.exists(), "Use a fresh case label")
        pacs = overlays(args.pac)
        plan = make_templates_plan(seed, requests())
        with session.artifact_use_leases([GAME, exe, seed, *pacs]), session.PrivateGameBatch() as batch:
            play(templates, exe, pacs, seed, plan, batch)
            fixture = session.check_no_links(templates / "training-inputs")
            replay = training_inputs(fixture, templates, plan)
            play(battle, exe, pacs, fixture, replay, batch)
    for case in (templates, battle):
        state = read(case / "state.json")
        require(session.game_copies_reclaimed(case, state) and state["status"] == "exited"
                and state["background_complete"] and not state["external_write_count"]
                and not state["guard_violations"] and state["original_save_check"]["unchanged"]
                and state["original_base_check"]["unchanged"] and all(state["source_files_check"].values())
                and not state["background"]["ownForegroundSamples"]
                and state["background"]["plays"] == state["background"]["mutedPlays"] > 0, case.name)
    plan = read(battle / "background-plan.json")
    observations = list(combat(battle / "events.jsonl", state, plan))
    expected = [(s["actor"], s["weapon"]) for s in scripts(requests())]
    require([key for key, _ in observations] == expected, "Missing or unexpected native actions")
    result = [dict(actor=actor, weapon=weapon, **event) for (actor, weapon), event in observations]
    print(json.dumps(result))


if __name__ == "__main__":
    raise SystemExit(session.run_cli(main))
