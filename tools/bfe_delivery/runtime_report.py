"""Reconcile menu previews and live combat starts on one tested release."""

import argparse
from collections import defaultdict
import json
from pathlib import Path

from publish import RUNTIME, bounded, load, require, record


def expected():
    rows = {10: [*range(63), *range(65, 88)]}
    for actor, count in enumerate([22, 25, 21, 23, 24, 27, 26, 26, 23, 23, 153], 103):
        rows[actor] = list(range(count))
    return {(actor, item) for actor, weapons in rows.items() for item in weapons}


def preview_keys(state):
    for row in state.get("menu_previews", []):
        if row["status"] != "passed":
            continue
        key = row["meka"], row["weapon"]
        start = row["chain"]["start"]
        require(start["previewMode"] == 1 and (start["meka"], start["weapon"]) == key, "Preview mismatch")
        require(state["preview_menu_exited"], "Preview did not return to menu")
        yield key


def combat(path, state, plan):
    rounds = state.get("background_rounds", [])
    if not rounds or "rounds" not in plan:
        return
    require(len(plan["rounds"]) == len(rounds), "Round count differs")
    events = defaultdict(list)
    with path.open(encoding="utf-8") as stream:
        for line in stream:
            if not any(event in line for event in ('"gameplay_start"', '"combat_damage"', '"combat_use"',
                                                   '"gameplay_release_or_cancel"')):
                continue
            data = json.loads(line).get("message", {}).get("payload", {})
            if data.get("roundId"):
                events[data["roundId"]].append(data)
    for index, (job, result) in enumerate(zip(plan["rounds"], rounds), 1):
        observation = result["observer"]
        require(result["roundId"] == job["round_id"] == index and result["lifecycleExited"]
                and observation["valid"] and observation["inputSha256"] == job["input_sha256"]
                and observation["replaySha256"] == job["replay_sha256"]
                and observation["inputFrames"] == job["frames"], "Replay identity or exit mismatch")
        actor = result["initialState"]["player"]["meka"]
        require(actor == job["player_meka"], "Unexpected player")
        player = observation["epoch"]["player"]
        active = [e for e in events[index] if e.get("actor") == player and e.get("meka") == actor]
        uses = [e["active"] for e in active if e["type"] == "combat_use" and e["role"] == "player"]
        starts = [e for e in active if e["type"] == "gameplay_start" and e["previewMode"] == 0]
        if len(starts) != 1:
            continue  # Multi-action rounds cannot assign enemy damage to a single move.
        start = starts[0]
        weapon = start["weapon"]
        require(weapon in job["equipment_ids"] and weapon in uses, "No matching equipped action")
        hits = [e for e in events[index] if e["type"] == "combat_damage" and e["role"] == "enemy"
                and e["lastReplayFrame"] >= start["lastReplayFrame"]]
        releases = [e for e in active if e["type"] == "gameplay_release_or_cancel" and e["active"] == weapon]
        yield (actor, weapon), dict(round=index, start=start["lastReplayFrame"],
                                    release=releases[-1]["lastReplayFrame"] if releases else None,
                                    damage=sum(e["damage"] for e in hits), closed=result["naturallyClosed"])


def collect(names):
    cases, previews, starts = {}, {}, {}
    identity = None
    for name in names:
        require(name == Path(name).name and name not in ("", ".", ".."), "Invalid case name")
        case = bounded(RUNTIME / name, RUNTIME)
        state = load(case / "state.json")
        manifest = load(case / "manifest.json")
        background = state["background"]
        require(state["status"] == "exited" and state["exit_code"] == 0 and state["background_complete"]
                and not state.get("failure") and not state["guard_violations"] and not state["external_write_count"]
                and state["original_base_check"]["unchanged"] and all(state["source_files_check"].values())
                and state["manifest_sha256"] == record(case / "manifest.json")["sha256"]
                and not background["ownForegroundSamples"] and background["mutedPlays"] == background["plays"],
                f"Case failed validation: {name}")
        files = {f: data["sha256"] for f, data in manifest["game_files"].items()
                 if f == "BaldrSky.exe" or f.startswith("Update")}
        identity = identity or files
        require(identity == files, "Do not combine runs from different builds or voice banks")
        cases[name] = dict(exit=0, plays=background["plays"], muted=background["mutedPlays"],
                           foreground=background["ownForegroundSamples"], manifest=state["manifest_sha256"])
        for key in preview_keys(state):
            previews.setdefault(key, name)
        for key, entry in combat(case / "events.jsonl", state, load(case / "background-plan.json")):
            if key not in starts or (entry["closed"], entry["damage"]) > (starts[key]["closed"], starts[key]["damage"]):
                starts[key] = dict(case=name, **entry)
    keys = expected()
    return dict(files=identity, cases=cases, expected=len(keys), previews=len(keys & previews.keys()),
                starts=len(keys & starts.keys()), closed=sum(starts[k]["closed"] for k in keys & starts.keys()),
                entries=[dict(meka=m, weapon=w, preview=previews.get((m, w)), combat=starts.get((m, w)))
                         for m, w in sorted(keys)])


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("cases", nargs="+")
    parser.add_argument("--out", type=Path)
    args = parser.parse_args()
    result = collect(args.cases)
    print({k: result[k] for k in ("expected", "previews", "starts", "closed")})
    if args.out:
        root = Path(__file__).resolve().parents[2] / "target"
        target = bounded(args.out, root)
        target.write_bytes((json.dumps(result, ensure_ascii=False, separators=(",", ":")) + "\r\n").encode())
