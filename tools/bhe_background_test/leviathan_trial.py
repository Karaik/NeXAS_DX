"""Isolated Leviathan FC trials. Only the ordinary input block of a native replay may change."""
import argparse
from collections import defaultdict
import hashlib
import json
from math import hypot
from pathlib import Path
import shutil
import sys

sys.dont_write_bytecode = True
TOOLS = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(TOOLS))

import bhe_runtime_session as session
from bhe_background_test.controller import make_batch_plan, make_templates_plan, validate_template
from bhe_background_test.initializer import GAME, SAVE, encode_round, ensure_idle, overlays, read, require
from bhe_background_test.reports.initializer import journal
from bhe_background_test.host.responsiveness import limited_io
from bhe_background_test.specialties import play


# A+B selects the first FC. No attack, dash, or enemy input precedes it.
# Use several walk lengths because the target and arena come from the user's
# isolated training settings. Only observed coordinates establish the range.
MOVES = {(121, 12): (0, 18), (121, 13): (0, 12),
         (122, 12): (0, 9, 14, 19, 66), (122, 13): (0, 18), (122, 14): (0, 12)}
WORLD = (122, 12)


def requests():
    return [dict(actor=a, replay=i, equipment=[-1] * 9 + [7, 1, 0, w, -1])
            for i, (a, w) in enumerate(MOVES, 1)]


def trials(extended=False):
    result = []
    for template, ((actor, weapon), walks) in enumerate(MOVES.items(), 1):
        for walk in walks:
            if extended and (walk or (actor, weapon) not in ((121, 12), (122, 13))):
                continue
            fire = max(62, 18 + walk)
            inputs = [[6, 6 + walk, ["left"]]] if walk else []
            inputs.append([fire, fire + 4, ["A", "B"]])
            result.append(dict(round=len(result) + 1, actor=actor, weapon=weapon, template=template,
                               walk=walk, fire=fire, inputs=inputs, frames=1800 if extended else 600))
    return result


def read_templates(case):
    state = read(case / "state.json")
    plan = read(case / "background-plan.json")
    require(state["status"] == "exited" and state["background_complete"] and plan == state["background_plan"]
            and plan["mode"] == "create_templates", "Incomplete template session")
    result, opponents = {}, set()
    for spec, job, recorded in zip(requests(), plan["templates"], state["template_readbacks"], strict=True):
        path = case / SAVE / ("Replay%03d.dat" % spec["replay"])
        facts = validate_template(path, job)
        require(facts == recorded and facts["enemy_cpu"] == 0 and facts["player_meka"] == spec["actor"]
                and facts["equipment_ids"] == spec["equipment"], "Native template changed or opponent active")
        opponents.add((facts["enemy_meka"], facts["map"]))
        result[spec["replay"]] = path.read_bytes()
    require(len(opponents) == 1, "Changed target or map between templates")
    return result


def replay_paths(directory, extended=False):
    return [directory / ("Replay%03d.dat" % spec["round"]) for spec in trials(extended)]


def prepare_rounds(directory, case, extended=False):
    originals = read_templates(case)
    source = case / SAVE
    session.tree_manifest(source)
    shutil.copytree(source, directory, ignore=lambda root, names: [
        name for name in names if name.lower().startswith(("replay", "hellreplay"))])
    paths = replay_paths(directory, extended)
    for spec, path in zip(trials(extended), paths, strict=True):
        data = encode_round(originals[spec["template"]], spec["inputs"], frames=spec["frames"])
        with path.open("xb") as file:
            file.write(data)
    return make_batch_plan(paths, collect_all=True, compact_rounds=list(range(1, len(paths) + 1)))


def separation(sample):
    target, player = sample["target"], sample["player"]
    return hypot(target["xRaw"] - player["xRaw"], target["yRaw"] - player["yRaw"])


def world_contact(samples, damage, initial_hp):
    """Prove target movement. A moving shell alone can close the gap without a pull."""
    active = [s for s in samples if s["player"]["active"] == 12 and s["player"]["skill"] == 24]
    def phase(number):
        return [s for s in active if s["player"]["entry"] == number]

    outer, escape, center = phase(3), phase(4), phase(5)
    result = dict(outerFrames=len(outer), centerFrames=len(center), missFrames=len(escape),
                  pullKO=False, closeKO=False, farSafe=False)
    if not outer:
        return result
    begin = outer[0]
    end = center[0] if center else outer[-1]
    distance = separation(begin)
    victim = begin["target"]
    # Project only the victim's displacement onto its initial direction to the caster.
    moved = sum((end["target"][key] - victim[key]) * (begin["player"][key] - victim[key])
                for key in ("xRaw", "yRaw")) / max(1, distance)
    entered = bool(center) and min(separation(outer[-1]), separation(end)) <= 130
    killed = (entered and not escape and bool(damage) and damage[0]["hpAfter"] <= 0
              and center[0]["counter"] - 2 <= damage[0]["lastReplayFrame"] <= center[-1]["counter"] + 1
              and all(s["target"]["hp"] == initial_hp for s in outer[:-1]))
    far = (distance >= 360 and not center and bool(escape) and not damage
           and all(s["target"]["hp"] == initial_hp for s in samples)
           and all(hypot(s["target"]["xRaw"] - victim["xRaw"], s["target"]["yRaw"] - victim["yRaw"]) <= 2
                   for s in outer))
    result.update(rangeAtPull=round(distance, 2), rangeAtEnd=round(separation(end), 2),
                  victimTravelInward=round(moved, 2), firstOuter=begin["counter"],
                  firstCenter=center[0]["counter"] if center else None,
                  firstEscape=escape[0]["counter"] if escape else None,
                  pullKO=killed and distance >= 160 and moved >= 12,
                  closeKO=killed and distance <= 130, farSafe=far)
    return result


def round_result(spec, plan, row, events):
    actor, weapon, number = spec["actor"], spec["weapon"], spec["round"]
    observer = row["observer"]
    player = observer["epoch"]["player"]
    target = row["initialState"]["target"]
    require(row["roundId"] == plan["round_id"] == number == row["replaySlot"] == plan["replay_slot"]
            and plan["player_meka"] == row["initialState"]["player"]["meka"] == actor
            and plan["enemy_meka"] == target["meka"] and plan["enemy_cpu"] == 0
            and plan["equipment_ids"][12] == weapon and target["hp"] > 0
            and observer["valid"] and observer["inputFrames"] == plan["frames"]
            and observer["inputSha256"] == plan["input_sha256"]
            and observer["seedSha256"] == plan["seed_sha256"]
            and observer["replaySha256"] == plan["replay_sha256"]
            and row["lifecycleExited"] and row["exitState"]["flagsExited"] and row["exitState"]["trainingReady"],
            f"Round {number}: missing native recording identity or exit")
    numbered = [e for e in events if "roundEventSeq" in e]
    require([e["roundEventSeq"] for e in numbered] == list(range(1, observer["eventCount"] + 1))
            and all(e.get("roundId") == number for e in events), f"Round {number}: missing or mixed events")
    inputs = [e for e in numbered if e["type"] == "combat_replay_input" and e["edge"] & 0x700]
    require([(e["frame"], e["edge"], e["held"]) for e in inputs] == [(spec["fire"], 0x300, 0x300)],
            f"Round {number}: A+B input was not observed")
    starts = [e for e in numbered if e["type"] == "gameplay_start" and e["previewMode"] == 0]
    start = starts[0] if len(starts) == 1 else None
    valid = (start is not None and start["actor"] == player and start["meka"] == actor
             and start["weapon"] == weapon and spec["fire"] <= start["lastReplayFrame"] <= spec["fire"] + 3
             and any(e["type"] == "combat_use" and e["role"] == "player" and e["actor"] == player
                     and e["meka"] == actor and e["active"] == weapon
                     and e["lastReplayFrame"] >= start["lastReplayFrame"] for e in numbered))
    damage = [e for e in numbered if e["type"] == "combat_damage" and e["role"] == "enemy" and e["damage"] > 0]
    require(all(e["meka"] == target["meka"] for e in damage) and len({e["actor"] for e in damage}) <= 1,
            f"Round {number}: target identity changed")
    snapshots = [e for e in events if e["type"] == "background_combat_sample"]
    terminal = row.get("naturalEnd")
    departed = []
    for event in snapshots + ([terminal] if terminal else []):
        if event.get("target") is not None:
            require(not departed, f"Round {number}: the target returned after removal")
            continue
        ko = event.get("targetKoObservation")
        require(event.get("targetPresent") is False and ko and ko["frame"] <= event["counter"]
                and any(d["actor"] == ko["actor"] and d["meka"] == ko["meka"] and d["hpAfter"] == ko["hp"] <= 0
                        and d["lastReplayFrame"] == ko["frame"] and d["roundEventSeq"] == ko["seq"] for d in damage),
                f"Round {number}: target missing without a matching lethal hit")
        departed.append(event["counter"])
    samples = [e for e in snapshots if e["target"] is not None]
    require(all(e["player"]["meka"] == actor and e["target"]["meka"] == target["meka"] for e in samples),
            f"Round {number}: combat sample identity changed")
    if valid and any(e["lastReplayFrame"] < start["lastReplayFrame"] for e in damage):
        valid = False
    hit = valid and any(e["hpAfter"] < target["hp"] for e in damage)
    result = dict(round=number, actor=actor, weapon=weapon, walk=spec["walk"], fire=spec["fire"],
                  observedStarts=[e["weapon"] for e in starts], activated=valid, hit=hit,
                  initialHp=target["hp"], minimumHpAfter=min([target["hp"]] + [e["hpAfter"] for e in damage]),
                  firstHit=damage[0]["lastReplayFrame"] if damage else None,
                  positiveHits=len(damage), rawDamage=sum(e["damage"] for e in damage),
                  firstKO=next((e["lastReplayFrame"] for e in damage if e["hpAfter"] <= 0), None),
                  targetRemovedAtSample=departed[0] if departed else None,
                  fcRawAtStart=start.get("fcRaw") if start else None,
                  minObservedFC=min((e["player"]["fcRaw"] for e in samples), default=None),
                  naturallyClosed=row["naturallyClosed"], lifecycleExited=row["lifecycleExited"])
    if (actor, weapon) == WORLD and valid:
        result.update(world_contact(samples, damage, target["hp"]))
    return result


def assess(rows):
    missing = [list(key) for key in MOVES
               if not any((r["actor"], r["weapon"]) == key and r["hit"] for r in rows)]
    world = [r for r in rows if (r["actor"], r["weapon"]) == WORLD]
    checks = {name: any(r.get(name) for r in world) for name in ("closeKO", "pullKO", "farSafe")}
    unconfirmed = [r["round"] for r in rows if not r["activated"]]
    return dict(passed=not missing and not unconfirmed and all(checks.values()), missingHits=missing,
                unconfirmedStarts=unconfirmed, **checks, rounds=rows)


def check_session(case):
    state = read(case / "state.json")
    bg, budget = state["background"], state.get("resource_budget", {})
    require(state["status"] == "exited" and state["exit_code"] == 0 and state["background_complete"]
            and state["manifest_sha256"] == session.file_record(case / "manifest.json")["sha256"]
            and session.game_copies_reclaimed(case, state) and not state["external_write_count"]
            and not state["guard_violations"] and state["original_save_check"]["unchanged"]
            and state["original_base_check"]["unchanged"] and all(state["source_files_check"].values())
            and bg["foregroundSamples"] > 0 and not bg["ownForegroundSamples"]
            and bg["plays"] == bg["mutedPlays"] > 0 and budget.get("jobVerified") and not budget["desktopAlarm"],
            "Unverified training session: " + case.name)
    return state


def report(templates, battle, extended=False):
    source, state = map(check_session, (templates, battle))
    require(source["game_files"] == state["game_files"], "Mixed template and replay builds")
    originals = read_templates(templates)
    paths = replay_paths(battle / SAVE, extended)
    plan = read(battle / "background-plan.json")
    require(plan == state["background_plan"] == make_batch_plan(paths, collect_all=True,
            compact_rounds=list(range(1, len(paths) + 1))), "Replay plan changed")
    events = defaultdict(list)
    for e in journal(battle):
        if e.get("roundId"):
            events[e["roundId"]].append(e)
    results = []
    for spec, job, row in zip(trials(extended), plan["rounds"], state["background_rounds"], strict=True):
        replay = encode_round(originals[spec["template"]], spec["inputs"], frames=spec["frames"])
        require(hashlib.sha256(replay).hexdigest() == job["replay_sha256"], "Unexpected replay inputs")
        observed = events[spec["round"]]
        receipts = [{k: v for k, v in e.items() if k not in ("type", "line")}
                    for e in observed if e["type"] == "background_round_complete"]
        require(receipts == [row], "Changed or missing native round receipt")
        result = round_result(spec, job, row, observed)
        end = row["naturalEnd"]
        result.update(frames=job["frames"], endWeapon=end["player"]["active"], endControl=end["player"]["control"],
                      remainingProjectiles=end["tama"], remainingScripts=end["script"])
        results.append(result)
    if extended:
        complete = all(r["hit"] and r["firstKO"] is not None and r["endWeapon"] == -1
                       and r["endControl"] == r["remainingProjectiles"] == r["remainingScripts"] == 0 for r in results)
        verdict = dict(extended=True, passed=complete, rounds=results)
    else:
        verdict = assess(results)
    return dict(**verdict, templates=templates.name, battle=battle.name,
                manifest=state["manifest_sha256"], templateManifest=source["manifest_sha256"],
                exe=state["game_files"]["BaldrSky.exe"]["sha256"], patch=state["game_files"]["05ModBfe.pac"]["sha256"])


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--label", required=True, help="Fresh managed case label")
    parser.add_argument("--seed", type=Path, help="Private Save under target with a stopped opponent")
    parser.add_argument("--exe", type=Path, default=GAME / "BaldrSky.exe")
    parser.add_argument("--pac", type=Path, default=GAME / "05ModBfe.pac")
    parser.add_argument("--beam-end", action="store_true", help="Follow both beam users for 1,800 frames through recovery")
    parser.add_argument("--templates-label", help="Reuse a prior complete set of five native recordings on the same build")
    parser.add_argument("--plan", action="store_true", help="Print ordinary inputs without launching the game")
    parser.add_argument("--report", action="store_true", help="Replay existing evidence without launching the game")
    args = parser.parse_args()
    base = session.PROJECT_ROOT / "target"
    templates, battle = [session.case_path(session.RUNTIME_ROOT, f"frida-background-{args.label}-leviathan-{part}")
                         for part in ("templates", "battle")]
    if args.templates_label:
        templates = session.case_path(session.RUNTIME_ROOT, f"frida-background-{args.templates_label}-leviathan-templates")
    if args.plan:
        print(json.dumps(dict(templates=requests(), rounds=trials(args.beam_end))))
        return 0
    if not args.report:
        require(args.seed, "Choose an independent --seed with the enemy CPU stopped")
        exe, seed = map(session.check_no_links, (args.exe, args.seed))
        require(exe.is_relative_to(base) and seed.is_relative_to(base) and exe.name == "BaldrSky.exe"
                and (seed / "Config.dat").is_file(), "Expected an isolated Save and managed game")
        require((args.templates_label or not templates.exists()) and not battle.exists(), "Use a fresh case label")
        pacs = overlays(args.pac)
        plan = make_templates_plan(seed, requests())
        ensure_idle()
        with session.artifact_use_leases([GAME, exe, seed, *pacs]), session.PrivateGameBatch() as batch:
            fixture = session.check_no_links(base / "stage-test" / (args.label + "-beam-inputs") if args.beam_end
                                              else templates / "training-inputs")
            if args.templates_label:
                source = check_session(templates)
                require(source['game_files']['BaldrSky.exe'] == session.file_record(exe)
                        and source['game_files']['05ModBfe.pac'] == session.file_record(args.pac or GAME / '05ModBfe.pac')
                        and source['background_plan'] == plan, "The original template inputs changed")
            else:
                play(templates, exe, pacs, seed, plan, batch)
            if args.templates_label and not args.beam_end:
                original = read_templates(templates)
                for spec, path in zip(trials(), replay_paths(fixture), strict=True):
                    require(session.check_no_links(path).read_bytes() == encode_round(original[spec['template']], spec['inputs']),
                            "Unexpected input or seed in the template replay")
                replay = make_batch_plan(replay_paths(fixture), collect_all=True,
                                         compact_rounds=list(range(1, len(trials()) + 1)))
            else:
                replay = prepare_rounds(fixture, templates, args.beam_end)
            play(battle, exe, pacs, fixture, replay, batch)
    summary = report(templates, battle, args.beam_end)
    if not args.report:
        session.write_json(battle / "leviathan-trial.json", summary)
    print(json.dumps(summary), flush=True)
    return 0 if summary["passed"] else 2


if __name__ == "__main__":
    with limited_io():
        raise SystemExit(session.run_cli(main))
