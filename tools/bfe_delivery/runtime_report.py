"""Reconcile menu previews and live combat starts on one tested release."""

import argparse
from collections import defaultdict
import json
from pathlib import Path

from publish import RUNTIME, bounded, load, require, record

ROSTERS = ("original", "eight", "neko", "through-eight", "all")


def expected(roster="original"):
    require(roster in ROSTERS, "Unknown roster")
    rows = {114: [*range(63), *range(65, 88)]}
    for actor, count in enumerate([22, 25, 21, 23, 24, 27, 26, 26, 23, 23, 153], 103):
        rows[actor] = list(range(count))
    if roster in ("eight", "neko"):
        rows.clear()
    if roster in ("eight", "through-eight", "all"):
        # Equipment indices are dense for these eight actors. Include the last
        # initializer, even though its successful activation deals no damage.
        for actor, count in ((115, 25), (116, 33), (117, 30), (118, 15), (119, 25), (120, 41), (121, 17), (122, 19)):
            rows[actor] = range(count)
    if roster in ("neko", "all"):
        # The four PS2 guests have 64 ordinary weapons, 21 FCs and an
        # initializer. Include weapon 85 while keeping legacy totals usable.
        for actor in range(123, 127):
            rows[actor] = range(86)
    return {(actor, item) for actor, weapons in rows.items() for item in weapons}


def identity_of(files):
    # The same exe can load different action and voice data. Include both
    # configuration passes, all named overlays and legacy archives in the key.
    return {f: data["sha256"] for f, data in files.items()
            if f.casefold() == "baldrsky.exe" or f.casefold().endswith(".pac")}


def preview_keys(state):
    for row in state.get("menu_previews", []):
        if row["status"] != "passed":
            continue
        key = row["meka"], row["weapon"]
        start = row["chain"]["start"]
        require(start["previewMode"] == 1 and (start["meka"], start["weapon"]) == key, "Preview mismatch")
        require(state["preview_menu_exited"], "Preview did not return to menu")
        yield key


def persistent_previews(state):
    """These inputs released into a known persistent object, never the ordinary READY chain."""
    rows = state.get("menu_previews", [])
    for i, row in enumerate(rows):
        if row["status"] != "lingering":
            continue
        chain = row["chain"]
        start, release, sample = chain["start"], chain["release"], chain["objects"]
        confirm = row["confirmedBy"]
        next_row = rows[i + 1] if i + 1 < len(rows) else None
        if next_row is not None and next_row.get("menuIndex") != row.get("menuIndex"):
            # In a series the next row may belong to a different training visit.
            # Only this actor's own confirmed return can close its final object.
            next_row = None
        if next_row is None and "menuIndex" in row:
            exits = state["background"]["menuExits"]
            index = row["menuIndex"]
            require(type(index) is int and 0 <= index < len(exits) and exits[index]["menuIndex"] == index
                    and exits[index]["meka"] == row["meka"] and exits[index]["trainingReady"] is True,
                    "Unverified equipment menu return")
        if next_row is not None:
            require(next_row["meka"] == row["meka"], "Changed actor inside one equipment menu")
        following = next_row["chain"] if next_row else None
        require(state["preview_menu_exited"] and "ready" not in chain and sample["objects"]
                and start["meka"] == row["meka"] and start["weapon"] == release["active"] == row["weapon"]
                and start["previewMode"] == release["previewMode"] == 1
                and start["actor"] == release["actor"] and start["requestSeq"] == release["requestSeq"]
                and start["tick"] <= release["tick"] <= sample["tick"] - 15
                and ((following is None and confirm == "menu_exit") or
                     (following and confirm == "next_start" and following["match"]["tick"] >= sample["tick"])),
                "Unconfirmed persistent object")
        yield dict(meka=row["meka"], weapon=row["weapon"], start=start["tick"], release=release["tick"],
                   objects=sample["objects"], observed=sample["tick"], confirmed=confirm)


def open_previews(state, path):
    rows = state.get("menu_previews", [])
    for i, row in enumerate(rows):
        if row["status"] in ("passed", "lingering"):
            continue
        start = row["chain"]["start"]
        key = row["meka"], row["weapon"]
        require(start["previewMode"] == 1 and key == (start["meka"], start["weapon"])
                and state["preview_menu_exited"], "Missing preview start or menu exit")
        # A timed-out animation can still release the pilot and allow a new request.
        following = rows[i + 1]["chain"]["request"] if i + 1 < len(rows) else None
        with path.open(encoding="utf-8") as log:
            for line in log:
                if '"gameplay_release_or_cancel"' not in line:
                    continue
                event = json.loads(line).get("message", {}).get("payload", {})
                if (event.get("requestSeq") == start["requestSeq"] and event.get("previewMode") == 1
                        and event.get("actor") == start["actor"] and event.get("active") == row["weapon"]):
                    yield dict(meka=key[0], weapon=key[1], start=start["tick"], release=event["tick"],
                               objects=event["tama"], reason=row["reason"],
                               nextWeapon=following["weapon"] if following else None,
                               nextTick=following["tick"] if following else None,
                               objectsAtNext=following["tama"] if following else None)
                    break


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


def collect(names, roster="original"):
    cases, previews, starts = {}, {}, {}
    pending, persistent = [], []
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
        files = identity_of(manifest["game_files"])
        require(files == identity_of(state["game_files"]) == identity_of(state["game_files_after"]),
                f"Runtime files changed during {name}")
        identity = identity or files
        require(identity == files, "Do not combine runs from different builds or voice banks")
        cases[name] = dict(exit=0, plays=background["plays"], muted=background["mutedPlays"],
                           foreground=background["ownForegroundSamples"], manifest=state["manifest_sha256"])
        for key in preview_keys(state):
            previews.setdefault(key, name)
        pending.extend(dict(case=name, **entry) for entry in open_previews(state, case / "events.jsonl"))
        persistent.extend(dict(case=name, **entry) for entry in persistent_previews(state))
        for key, entry in combat(case / "events.jsonl", state, load(case / "background-plan.json")):
            if key not in starts or (entry["closed"], entry["damage"]) > (starts[key]["closed"], starts[key]["damage"]):
                starts[key] = dict(case=name, **entry)
    keys = expected(roster)
    released = {(e["meka"], e["weapon"]) for e in pending + persistent}
    return dict(files=identity, cases=cases, expected=len(keys), previews=len(keys & previews.keys()),
                previewStarts=len(keys & (previews.keys() | released)), openPreviews=pending,
                persistentPreviews=persistent,
                starts=len(keys & starts.keys()), closed=sum(starts[k]["closed"] for k in keys & starts.keys()),
                entries=[dict(meka=m, weapon=w, preview=previews.get((m, w)), combat=starts.get((m, w)))
                         for m, w in sorted(keys)])


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("cases", nargs="+")
    parser.add_argument("--roster", choices=ROSTERS, default="original",
                        help="Base imports, eight later BFE units, PS2 guests, the 123-ID roster, or all imports")
    parser.add_argument("--out", type=Path)
    args = parser.parse_args()
    result = collect(args.cases, args.roster)
    print({k: result[k] for k in ("expected", "previewStarts", "previews", "starts", "closed")})
    if args.out:
        root = Path(__file__).resolve().parents[2] / "target"
        target = bounded(args.out, root)
        target.write_bytes((json.dumps(result, ensure_ascii=False, separators=(",", ":")) + "\r\n").encode())
