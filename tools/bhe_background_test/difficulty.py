"""Recalculate OVERDRIVE's displayed Hell levels from comparable, completed idle runs.

This is an encounter-pressure estimate. It is not a player win probability.
No command rewrites the installed game, its save, or the input project.
"""
from __future__ import annotations

import argparse
from hashlib import sha256
import json
from pathlib import Path
import re
from statistics import median
import sys

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
import bhe_runtime_session as session
from bhe_background_test.stage import DEFAULT_SPEC, PREFIX, WORK, checked_plan, read, require


def metrics(row, samples):
    """Use the first control tick as zero. The first run had 120-frame HP samples only."""
    first = row["firstCounter"]
    require(row["playerMeka"] == 0 and type(row.get("playerDeathCounter")) is int
            and row.get("playerHp") == 0 and row.get("allOpeningCpuActive"), "Expected complete idle battle with Kou")
    own, = [a for a in row["initial"] if a["actor"] == row["player"] and a["team"] == 1]
    require(own["hp"] == 2000 and own["meka"] == 0, "Different player durability")
    duration = row["playerDeathCounter"] - first
    actions = row["activity"]
    require(len(actions) == 4 and sum(a["starts"] for a in actions) > 0
            and all(a.get("firstStart", first + 60) >= first + 60 for a in actions), "Invalid opening grace or CPU data")
    hp = 0 if duration <= 600 else row.get("hpAt600", samples.get(first + 600))
    require(type(hp) is int and 0 <= hp <= own["hp"], "Missing HP at 600 control frames")
    high_resolution = "firstDamageCounter" in row
    return dict(survival=duration, damage600=own["hp"] - hp,
                firstDamage=row["firstDamageCounter"] - first if high_resolution else None,
                starts600=sum(a.get("openingStarts", 0) for a in actions) if high_resolution else None,
                launchers=sum(a.get("distantStarts", 0) > 0 for a in actions) if high_resolution else None)


def scale(value, low, high):
    return min(1.0, max(0.0, (value - low) / (high - low)))


def score(durability, trials):
    """Fixed anchors, independent of order. 100 and 101 stay exceptional."""
    require(len(trials) >= 3, "At least three independent sessions are required")

    def value(key, lower, upper, count=2):
        data = [row[key] for row in trials if row[key] is not None]
        require(len(data) >= count and all(type(x) is int and lower <= x <= upper for x in data),
                "Missing or out-of-range observations for " + key)
        return median(data)

    seconds_to_defeat = value("survival", 1, 32400, 3) / 60
    # Damage sustained at 10 s and time to defeat together carry 33 points.
    # This leaves room for a durable team even if it takes longer to close in.
    return round(40
                 + 20 * (1 - scale(seconds_to_defeat, 12, 57))
                 + 13 * scale(value("damage600", 0, 2000, 3), 0, 1200)
                 + 5 * (1 - scale(value("firstDamage", 1, 32400), 60, 240))
                 + 4 * scale(value("starts600", 0, 2400), 6, 26)
                 + 6 * scale(value("launchers", 0, 4), 0, 4)
                 + 12 * scale(durability, 1000, 2900))


def rate(stages, trials):
    require(len(trials) >= 3, "Need three complete campaigns")
    expected = {s["slot"] for s in stages}
    require(all(set(t) == expected for t in trials), "Missing or unexpected slot")
    result = []
    for row in stages:
        observations = [t[row["slot"]] for t in trials]
        team = row["opening"]
        require(len({u["mekaId"] for u in team}) == len(team) == 4 and not row["waves"]
                and row["enemyAttackPercent"] == 70 and all(u["energy"] == 0 for u in team), "Formation drift")
        total = sum(u["health"] for u in team)
        result.append(dict(slot=row["slot"], map=row["mapId"], durability=total, previous=row["level"],
                           level=score(total, observations), trials=observations))
    return result


def campaign(label, rows):
    case = session.case_path(session.RUNTIME_ROOT, PREFIX + label)
    plan = checked_plan(read(case / "background-plan.json"))
    report = read(WORK / (case.name + ".json"))
    state, manifest = read(case / "state.json"), read(case / "manifest.json")
    bg = state["background"]
    require(report["complete"] and report["active"] and not plan["frames"] and plan.get("quickExit") == "on"
            and state["status"] == "exited" and state["exit_code"] == 0 and state["background_complete"]
            and not state["guard_violations"] and not state["external_write_count"] and not state["cleanup_pending"]
            and state["original_save_check"]["unchanged"] and state["original_base_check"]["unchanged"]
            and all(state["source_files_check"].values()) and bg["plays"] == bg["mutedPlays"] > 0
            and bg["ownForegroundSamples"] == 0 and bg["foregroundSamples"] > 0
            and session.game_copies_reclaimed(case, state)
            and state["manifest_sha256"] == session.file_record(case / "manifest.json")["sha256"]
            and state["game_files"] == manifest["game_files"] == state["game_files_after"]
            and "access-violation" not in report["exceptions"], "Unverified session " + label)
    by_slot, results, samples = {s["slot"]: s for s in rows}, {}, {}
    raw = []
    with session.check_no_links(case / "events.jsonl").open(encoding="utf-8") as file:
        for line in file:
            event = json.loads(line).get("message", {}).get("payload", {})
            if event.get("type") == "background_stage_sample":
                actors = [a for a in event["actors"] if a["team"] == 1 and a["meka"] == 0]
                if len(actors) == 1:
                    samples.setdefault(event["slot"], {})[event["counter"]] = actors[0]["hp"]
            if event.get("type") == "background_stage_result":
                raw.append(event["result"])
    require(raw == report["results"], "Stage event log differs from the report")
    for item in raw:
        slot = item["slot"]
        row = by_slot[slot]
        require(slot not in results and item["map"] == row["mapId"] and item["row"] == 99 + slot
                and item["rank"] == row["level"] and item["menu"]["title"] == row["title"]
                and item.get("replayExitTag") == 0x4e580104 and item["replayMode"] == 0
                and item["liveExitFlags"] & 4 and item.get("radar"), "Wrong scenario at slot " + str(slot))
        actors = sorted((a for a in item["initial"] if a["team"] == 2), key=lambda a: a["slot"])
        require([(a["meka"], a["hp"]) for a in actors] ==
                [(u["mekaId"], 10 * u["health"]) for u in row["opening"]], "Unit or HP drift")
        results[slot] = metrics(item, samples.get(slot, {}))
    identity = {key: value["sha256"] for key, value in state["game_files"].items()
                if key.lower().endswith((".exe", ".pac"))}
    return results, identity, manifest["save_seed_files"], state["manifest_sha256"]


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--campaign", action="append", required=True, help="Label of one complete 50-stage run")
    parser.add_argument("--source", type=Path, default=DEFAULT_SPEC)
    parser.add_argument("--output", type=Path, required=True, help="Fresh folder under target")
    args = parser.parse_args()
    require(len(set(args.campaign)) == len(args.campaign), "Repeated campaign")
    output = session.check_no_links(args.output)
    require(output.is_relative_to(session.PROJECT_ROOT / "target") and not output.exists(), "Use a fresh output folder")
    source = session.check_no_links(args.source)
    content = source.read_bytes()
    rows = json.loads(content)["stages"]
    trials, files, saves, receipts = zip(*(campaign(label, rows) for label in args.campaign), strict=True)
    require(len(set(receipts)) == len(args.campaign) and all(f == files[0] for f in files)
            and all(s == saves[0] for s in saves), "Campaigns require identical files and save seeds")
    ratings = rate(rows, trials)
    require(len(ratings) == 50, "Expected OVERDRIVE slots 1..50")
    it = iter(ratings)
    changed = re.sub(rb'("level"\s*:\s*)\d+', lambda match: match[1] + str(next(it)["level"]).encode(), content)
    expected = json.loads(content)
    for stage, record in zip(expected["stages"], ratings, strict=True):
        stage["level"] = record["level"]
    require(json.loads(changed) == expected and next(it, None) is None, "Unexpected project changes")
    evidence = dict(method="pressure-v1", player=0, initialHp=2000, playerInput="idle",
                    campaigns=args.campaign, manifests=receipts, files=files[0],
                    source=sha256(content).hexdigest(), project=sha256(changed).hexdigest(), stages=ratings)
    output.mkdir()
    (output / "overdrive.json").write_bytes(changed)
    session.write_json(output / "rating-evidence.json", evidence)
    for entry in ratings:
        print(100 + entry["slot"], entry["previous"], "->", entry["level"])


if __name__ == "__main__":
    main()
