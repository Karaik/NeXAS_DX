"""On the private desktop, record five v3 pilots and replay ordinary buttons against a stopped target."""
import argparse
from collections import defaultdict
import hashlib
import json
from pathlib import Path
import shutil
import sys

sys.dont_write_bytecode = True
sys.path.insert(0, str(Path(__file__).resolve().parents[1]))

import bhe_runtime_session as session
from bhe_background_test.controller import make_batch_plan, make_templates_plan, validate_template
from bhe_background_test.host.responsiveness import limited_io
from bhe_background_test.host.training import check_session, play
from bhe_background_test.initializer import SAVE, GAME, ensure_idle, overlays, encode_round, require, read
from bhe_background_test.reports.initializer import journal


# Normal dash A/B/C, then FC1. A separate menu loadout is needed to exercise
# each FC. The two forms intentionally keep different physical FC numbers.
GEAR = ((103, 2, 15, 7, 18), (114, 60, 54, 52, 71), (115, 15, 13, 22, 20),
        (121, 7, 3, 5, 12), (121, 2, 8, 6, 13),
        (122, 7, 3, 5, 12), (122, 2, 8, 6, 13), (122, 15, 9, 0, 14))


def requests():
    return [dict(actor=row[0], equipment=[-1] * 9 + list(row[1:]) + [-1], replay=slot)
            for slot, row in enumerate(GEAR, 61)]


def trials():
    result = []
    for template, (actor, *ids) in enumerate(GEAR, 61):
        for weapon, buttons in zip(ids, ("A", "B", "C", "AB"), strict=True):
            # Cover both ends of the pull. A miss at range is recorded separately from activation.
            walks = (0, 21, 65) if (actor, weapon) == (122, 12) else (0,)
            for walk in walks:
                fire = max(30, 18 + walk)
                inputs = [[6, 6 + walk, ["left"]]] if walk else []
                inputs.append([fire, fire + 4, list(buttons)])
                result.append(dict(template=template, actor=actor, weapon=weapon, walk=walk, fire=fire,
                                   inputs=inputs, frames=1080 if buttons == "AB" else 720))
    return result


def recordings(folder):
    plan = read(folder / "background-plan.json")
    require(plan == make_templates_plan(folder / "unused", requests()), "Wrong v3 recording plan")
    data = {}
    for item in plan["templates"]:
        slot = item["replay_slot"]
        path = folder / SAVE / f"Replay{slot:03d}.dat"
        validate_template(path, item)
        data[slot] = path.read_bytes()
    return data


def clips(templates):
    source = recordings(templates)
    for spec in trials():
        yield encode_round(source[spec["template"]], spec["inputs"], frames=spec["frames"])


def plan(folder):
    paths = [folder / f"Replay{i:03d}.dat" for i in range(1, len(trials()) + 1)]
    return make_batch_plan(paths, collect_all=True, compact_rounds=list(range(1, len(paths) + 1)))


def prepare(folder, templates, seed):
    session.tree_manifest(seed)
    shutil.copytree(seed, folder, ignore=lambda root, names: [
        name for name in names if name.lower().startswith(("replay", "hellreplay"))])
    for n, data in enumerate(clips(templates), 1):
        with (folder / f"Replay{n:03d}.dat").open("xb") as stream:
            stream.write(data)
    return plan(folder)


def measure(spec, job, row, events):
    recorder = row["observer"]
    pilot, weapon = spec["actor"], spec["weapon"]
    player = recorder["epoch"]["player"]
    require(job["round_id"] == row["roundId"] and job["player_meka"] == pilot
            and pilot == row["initialState"]["player"]["meka"] and job["enemy_cpu"] == 0
            and job["enemy_meka"] == row["initialState"]["target"]["meka"]
            and recorder["valid"] and recorder["inputFrames"] == job["frames"]
            and recorder["inputSha256"] == job["input_sha256"] and recorder["seedSha256"] == job["seed_sha256"]
            and recorder["replaySha256"] == job["replay_sha256"] and row["lifecycleExited"]
            and row["exitState"]["flagsExited"] and row["exitState"]["trainingReady"], "Unverified playback")
    own = [e for e in events if e.get("actor") == player and e.get("meka") == pilot]
    starts = [e for e in own if e["type"] == "gameplay_start" and e["previewMode"] == 0]
    uses = [e["active"] for e in own if e["type"] == "combat_use" and e["role"] == "player"]
    ends = [e["active"] for e in own if e["type"] == "gameplay_release_or_cancel"]
    hits = [e for e in events if e["type"] == "combat_damage" and e["role"] == "enemy" and e["damage"] > 0]
    require(all(e["meka"] == job["enemy_meka"] and e["lastReplayFrame"] >= spec["fire"] for e in hits)
            and len({e["actor"] for e in hits}) <= 1, "Changed target or pre-existing damage")
    moves = [e["weapon"] for e in starts]
    triggered = moves == uses == ends == [weapon] and spec["fire"] <= starts[0]["lastReplayFrame"] <= spec["fire"] + 3
    tail = row["naturalEnd"]
    ready = tail["player"]["active"] == -1 and tail["player"]["control"] == 0
    return dict(number=job["round_id"], actor=pilot, weapon=weapon, walk=spec["walk"], moves=moves, uses=uses,
                releases=ends, activated=triggered, ready=ready, objects=tail["tama"], scripts=tail["script"],
                clear=row["naturallyClosed"], hits=len(hits), rawDamage=sum(e["damage"] for e in hits),
                firstHit=hits[0]["lastReplayFrame"] if hits else None,
                ko=any(e["hpAfter"] <= 0 for e in hits))


def report(templates, battle):
    before, state = map(check_session, (templates, battle))
    require(before["game_files"] == state["game_files"], "Mixed v3 packages")
    playback = plan(battle / SAVE)
    require(playback == state["background_plan"] == read(battle / "background-plan.json"), "Changed playback")
    native = defaultdict(list)
    for event in journal(battle):
        if event.get("roundId"):
            native[event["roundId"]].append(event)
    rows = []
    for spec, raw, job, row in zip(trials(), clips(templates), playback["rounds"], state["background_rounds"], strict=True):
        require(hashlib.sha256(raw).hexdigest() == job["replay_sha256"], "Unexpected buttons")
        rows.append(measure(spec, job, row, native[job["round_id"]]))
    missed = [r["number"] for r in rows if not r["activated"] or not r["ready"]]
    hits = sorted({r["actor"] for r in rows if r["activated"] and r["hits"]})
    return dict(passed=not missed and hits == sorted({row[0] for row in GEAR}), unconfirmed=missed,
                hitPilots=hits, rounds=rows, patch=state["game_files"]["05ModBfe.pac"]["sha256"])


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--label", required=True)
    parser.add_argument("--seed", type=Path)
    parser.add_argument("--exe", type=Path, default=GAME / "BaldrSky.exe")
    parser.add_argument("--pac", type=Path, default=GAME / "05ModBfe.pac")
    parser.add_argument("--report", action="store_true")
    args = parser.parse_args()
    base = session.PROJECT_ROOT / "target"
    templates, battle = [session.case_path(session.RUNTIME_ROOT, f"frida-background-{args.label}-{name}")
                         for name in ("templates", "battle")]
    if not args.report:
        require(args.seed, "Use a separate seed")
        ensure_idle()
        exe, seed = map(session.check_no_links, (args.exe, args.seed))
        require(exe.is_relative_to(base) and seed.is_relative_to(base) and exe.name == "BaldrSky.exe"
                and (seed / "Config.dat").is_file() and not battle.exists() and not templates.exists(),
                "Use fresh cases and a private copy under target")
        pacs = overlays(args.pac)
        with session.artifact_use_leases([GAME, exe, seed, *pacs]), session.PrivateGameBatch() as batch:
            play(templates, exe, pacs, seed, make_templates_plan(seed, requests()), batch)
            fixture = session.check_no_links(templates / "v3-inputs")
            play(battle, exe, pacs, fixture, prepare(fixture, templates, seed), batch)
    summary = report(templates, battle)
    if not args.report:
        session.write_json(battle / "mech-mods.json", summary)
    print(json.dumps({k: v for k, v in summary.items() if k != "rounds"}))
    return 0 if summary["passed"] else 2


if __name__ == "__main__":
    with limited_io():
        raise SystemExit(session.run_cli(main))
